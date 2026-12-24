package com.jambonbeurre78.mdg.cable;

import com.jambonbeurre78.mdg.compat.gt.GtEnergy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A set of joined power cables. Built on demand and dropped whenever a cable or a neighbour of one changes (the energy
 * in its buffer goes to the networks rebuilt on the same cables: nothing is lost). The network carries up to its
 * strongest cable's capacity per tick (FE) and its buffer holds exactly that, one tick; a thinner cable only limits the
 * flow through itself: every block the network touches gets (or gives) at most the widest-path rating between it and
 * the feeding points (or the fed blocks), and the blocks behind one same thin cable share its rating (a group per cable
 * where the widest path narrows). FE pushed into any cable face (engines, generators) fills the buffer; each tick it
 * also draws from the blocks that only give energy (a battery's output face) and shares the buffer out between all the
 * other blocks it touches, every one an even part, what one does not take going to the next. A block that pushed
 * energy in during the last tick is not fed back (no ping-pong with another network or an engine's starter). GregTech
 * EU containers are fed through compat/gt/GtEnergy at no more than the weakest cable's voltage. Never loads a chunk:
 * ends in unloaded chunks are skipped. The paths are worked out again only when the feeding or fed cables change.
 */
public final class PowerCableNetwork {
    /** A block the network touches: the cable (and its index) and the side of the cable it is on. */
    record End(BlockPos cable, int node, Direction side) {
        BlockPos block() { return cable.relative(side); }
    }

    final Set<BlockPos> cables;
    final List<End> ends;
    /** Cable index by position, rating (FE/t) and neighbours of every cable. */
    private final Map<BlockPos, Integer> index;
    private final int[] rating;
    private final int[][] adj;
    /** One tick of the strongest cable (FE), and the weakest voltage (EU per amp: the tier toward GregTech machines). */
    final int capacity;
    final long voltage;
    int stored;
    long lastTick = -1;
    int moved;
    long movedTotal;
    int turn;
    /** Blocks that pushed energy in, and the tick they last did. */
    private final Map<BlockPos, Long> senders = new HashMap<>();

    /** Feeding cables (where energy came in since the build) and fed cables (where a block takes energy). */
    private final BitSet sources = new BitSet(), sinks = new BitSet();
    private boolean dirty = true, sinksKnown;
    /** Widest path from the feeding cables to each cable, and the cables where it narrows (groups) on the way. */
    private int[] outWidth, inWidth;
    private int[][] outChain, inChain;
    /** Energy moved this tick out to each group / end cable and in from each one. */
    private final Map<Integer, Integer> outUsed = new HashMap<>(), inUsed = new HashMap<>(), inUsedEnd = new HashMap<>();
    private long inTick = -1;

    private PowerCableNetwork(Set<BlockPos> cables, List<End> ends, Map<BlockPos, Integer> index, int[] rating, int[][] adj,
                              int capacity, long voltage) {
        this.cables = cables;
        this.ends = ends;
        this.index = index;
        this.rating = rating;
        this.adj = adj;
        this.capacity = capacity;
        this.voltage = voltage;
    }

    private static final Map<Level, Map<BlockPos, PowerCableNetwork>> CACHE = new WeakHashMap<>();
    /** Networks dropped since: their buffers go to the new networks on their cables. */
    private static final Map<Level, Map<BlockPos, PowerCableNetwork>> STALE = new WeakHashMap<>();

    public static void invalidate(Level level) {
        Map<BlockPos, PowerCableNetwork> m = CACHE.get(level);
        if (m == null || m.isEmpty()) return;
        Map<BlockPos, PowerCableNetwork> stale = STALE.computeIfAbsent(level, l -> new HashMap<>());
        for (Map.Entry<BlockPos, PowerCableNetwork> e : m.entrySet()) if (e.getValue().stored > 0) stale.putIfAbsent(e.getKey(), e.getValue());
        m.clear();
    }

    /** The network of the cable at pos (built if needed). */
    public static PowerCableNetwork of(Level level, BlockPos pos) {
        Map<BlockPos, PowerCableNetwork> m = CACHE.computeIfAbsent(level, l -> new HashMap<>());
        PowerCableNetwork net = m.get(pos);
        if (net != null) return net;
        net = build(level, pos);
        for (BlockPos p : net.cables) m.put(p, net);
        Map<BlockPos, PowerCableNetwork> stale = STALE.get(level);
        if (stale != null && !stale.isEmpty()) {
            Set<PowerCableNetwork> taken = new HashSet<>();
            for (BlockPos p : net.cables) {
                PowerCableNetwork old = stale.remove(p);
                if (old != null && taken.add(old)) {
                    net.stored += old.stored;
                    old.stored = 0;
                }
            }
            net.stored = Math.min(net.stored, net.capacity);
            stale.values().removeIf(o -> o.stored <= 0);
        }
        return net;
    }

    private static PowerCableNetwork build(Level level, BlockPos start) {
        Map<BlockPos, Integer> index = new HashMap<>();
        List<BlockPos> order = new ArrayList<>();
        List<Integer> ratings = new ArrayList<>();
        List<int[]> links = new ArrayList<>();
        List<End> ends = new ArrayList<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(start);
        index.put(start, 0);
        order.add(start);
        int cap = 0;
        long volts = Long.MAX_VALUE;
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            int i = index.get(p);
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof PowerCableBlock cb)) { ratings.add(0); continue; }
            ratings.add(cb.fePerTick());
            cap = Math.max(cap, cb.fePerTick());
            volts = Math.min(volts, cb.voltage);
            PowerCableBlockEntity be = level.getBlockEntity(p) instanceof PowerCableBlockEntity b ? b : null;
            for (Direction d : Direction.values()) {
                if (be != null && be.closed(d)) continue;
                BlockPos n = p.relative(d);
                if (!level.hasChunkAt(n)) continue;
                if (level.getBlockState(n).getBlock() instanceof PowerCableBlock) {
                    if (level.getBlockEntity(n) instanceof PowerCableBlockEntity nb && nb.closed(d.getOpposite())) continue;
                    Integer j = index.get(n);
                    if (j == null) {
                        j = order.size();
                        index.put(n, j);
                        order.add(n);
                        todo.add(n);
                    }
                    links.add(new int[]{i, j});
                } else if (PowerCableBlock.powered(level, n, d.getOpposite())) {
                    ends.add(new End(p, i, d));
                }
            }
        }
        // the queue is first in first out: ratings were added in index order
        int n = order.size();
        int[] rating = new int[n];
        for (int i = 0; i < n; i++) rating[i] = ratings.get(i);
        int[] deg = new int[n];
        for (int[] l : links) deg[l[0]]++;
        int[][] adj = new int[n][];
        for (int i = 0; i < n; i++) adj[i] = new int[deg[i]];
        for (int[] l : links) adj[l[0]][--deg[l[0]]] = l[1];
        if (cap == 0) volts = 0;
        return new PowerCableNetwork(new HashSet<>(order), ends, index, rating, adj, cap, volts);
    }

    /**
     * Widest paths (the path whose thinnest cable is the widest) from the cables in `from` to every cable: Dijkstra
     * maximising the minimum rating. chain[v] lists the cables where the best path to v narrows (each one a group: what
     * goes past it shares its rating); width 0 = out of reach.
     */
    private void widest(BitSet from, int[] width, int[][] chain) {
        java.util.Arrays.fill(width, 0);
        java.util.Arrays.fill(chain, NO_CHAIN);
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> Integer.compare(b[1], a[1]));
        for (int s = from.nextSetBit(0); s >= 0; s = from.nextSetBit(s + 1)) {
            width[s] = rating[s];
            pq.add(new int[]{s, rating[s]});
        }
        while (!pq.isEmpty()) {
            int[] top = pq.poll();
            int u = top[0];
            if (top[1] < width[u]) continue;
            for (int v : adj[u]) {
                int w = Math.min(width[u], rating[v]);
                if (w <= width[v]) continue;
                width[v] = w;
                if (rating[v] < width[u]) {
                    int[] c = java.util.Arrays.copyOf(chain[u], chain[u].length + 1);
                    c[c.length - 1] = v;
                    chain[v] = c;
                } else chain[v] = chain[u];
                pq.add(new int[]{v, w});
            }
        }
    }

    private static final int[] NO_CHAIN = new int[0];

    /** The widest paths again if the feeding or fed cables changed (never every tick). */
    private void paths(Level level) {
        if (!sinksKnown) {
            sinksKnown = true;
            for (End e : ends) {
                IEnergyStorage h = handler(level, e);
                if (h == null) continue;
                if (sourceOnly(h)) sources.set(e.node());
                else if (h.canReceive()) sinks.set(e.node());
            }
            dirty = true;
        }
        if (!dirty) return;
        dirty = false;
        int n = rating.length;
        outWidth = new int[n];
        inWidth = new int[n];
        outChain = new int[n][];
        inChain = new int[n][];
        if (sources.isEmpty()) {
            // nothing has fed the network yet: each cable carries its own rating
            System.arraycopy(rating, 0, outWidth, 0, n);
            java.util.Arrays.fill(outChain, NO_CHAIN);
        } else widest(sources, outWidth, outChain);
        if (sinks.isEmpty()) {
            System.arraycopy(rating, 0, inWidth, 0, n);
            java.util.Arrays.fill(inChain, NO_CHAIN);
        } else widest(sinks, inWidth, inChain);
    }

    /** What the cable at `node` may still take in this tick from a feeding block (its widest path and groups). */
    private int inRoom(int node) {
        int room = inWidth[node] - inUsedEnd.getOrDefault(node, 0);
        for (int g : inChain[node]) room = Math.min(room, rating[g] - inUsed.getOrDefault(g, 0));
        return Math.max(0, room);
    }

    private void tookIn(int node, int fe) {
        if (fe <= 0) return;
        inUsedEnd.merge(node, fe, Integer::sum);
        for (int g : inChain[node]) inUsed.merge(g, fe, Integer::sum);
    }

    private void newInTick(long now) {
        if (inTick == now) return;
        inTick = now;
        inUsed.clear();
        inUsedEnd.clear();
    }

    /** Most a block on the cable at `node` gets in one tick (its section's limit), the groups apart. */
    private int outRoom(int node, int got) {
        int room = outWidth[node] - got;
        for (int g : outChain[node]) room = Math.min(room, rating[g] - outUsed.getOrDefault(g, 0));
        return Math.max(0, room);
    }

    public int capacity() { return capacity; }
    public int stored() { return stored; }
    /** FE handed out last tick. */
    public int moved() { return moved; }
    /** FE handed out since the network was built (tests). */
    public long movedTotal() { return movedTotal; }
    public int size() { return cables.size(); }

    /** FE per tick that can reach the cable at pos from where the network is fed (the limit of its section). */
    public int sectionLimit(Level level, BlockPos pos) {
        Integer i = index.get(pos);
        if (i == null) return 0;
        paths(level);
        return outWidth[i];
    }

    /** FE pushed into the face of the cable at `cable`, from the block at `from` (null: unknown). */
    int receive(Level level, BlockPos cable, @Nullable BlockPos from, int max, boolean simulate) {
        Integer node = index.get(cable);
        if (node == null) return 0;
        newInTick(level.getGameTime());
        if (!simulate && !sources.get(node)) {
            // a new feeding point: the paths change
            sources.set(node);
            dirty = true;
        }
        paths(level);
        int r = Math.max(0, Math.min(Math.min(max, capacity - stored), inRoom(node)));
        if (!simulate && r > 0) {
            stored += r;
            tookIn(node, r);
            if (from != null) senders.put(from.immutable(), level.getGameTime());
        }
        return r;
    }

    @Nullable
    private IEnergyStorage handler(Level level, End e) {
        BlockPos b = e.block();
        if (!level.hasChunkAt(b)) return null;
        return GtEnergy.target(level, b, e.side().getOpposite(), voltage);
    }

    /** Gives energy and takes none back: the network draws from it. */
    private static boolean sourceOnly(IEnergyStorage h) { return h.canExtract() && !h.canReceive(); }

    /** Once per tick, from whichever of its cables ticks first. */
    static void tick(Level level, BlockPos pos) {
        PowerCableNetwork net = of(level, pos);
        long now = level.getGameTime();
        if (net.lastTick == now) return;
        net.lastTick = now;
        net.transfer(level, now);
    }

    private void transfer(Level level, long now) {
        moved = 0;
        if (ends.isEmpty()) return;
        senders.values().removeIf(t -> now - t > 1);
        newInTick(now);
        List<IEnergyStorage> src = new ArrayList<>(), dst = new ArrayList<>();
        List<Integer> srcNode = new ArrayList<>(), dstNode = new ArrayList<>();
        Set<BlockPos> fed = new HashSet<>();
        BitSet sinkNow = new BitSet();
        for (End e : ends) {
            IEnergyStorage h = handler(level, e);
            if (h == null) continue;
            if (sourceOnly(h)) {
                src.add(h);
                srcNode.add(e.node());
                if (!sources.get(e.node())) { sources.set(e.node()); dirty = true; }
            } else if (h.canReceive()) {
                sinkNow.set(e.node());
                if (!senders.containsKey(e.block()) && fed.add(e.block())) {
                    dst.add(h);
                    dstNode.add(e.node());
                }
            }
        }
        if (!sinkNow.equals(sinks) || !sinksKnown) {
            sinks.clear();
            sinks.or(sinkNow);
            sinksKnown = true;
            dirty = true;
        }
        paths(level);
        turn++;
        for (int i = 0; i < src.size() && stored < capacity; i++) {
            int k = (i + turn) % src.size(), node = srcNode.get(k);
            int want = Math.min(capacity - stored, inRoom(node));
            if (want <= 0) continue;
            int got = Math.max(0, Math.min(want, src.get(k).extractEnergy(want, false)));
            stored += got;
            tookIn(node, got);
        }
        stored = Math.min(stored, capacity);
        if (dst.isEmpty() || stored <= 0) return;
        // even shares, again between those still taking (a block behind a thin cable leaves the rest to the others)
        outUsed.clear();
        int n = dst.size(), left = stored;
        int[] got = new int[n];
        boolean[] done = new boolean[n];
        for (int pass = 0; pass < 4 && left > 0; pass++) {
            int open = 0;
            for (boolean d : done) if (!d) open++;
            if (open == 0) break;
            for (int k = 0; k < n && left > 0; k++) {
                int i = (k + turn) % n;
                if (done[i]) continue;
                int node = dstNode.get(i);
                int share = Math.max(1, left / open--);
                int offer = Math.min(share, outRoom(node, got[i]));
                int t = offer <= 0 ? 0 : Math.max(0, Math.min(offer, dst.get(i).receiveEnergy(offer, false)));
                if (t < share) done[i] = true;
                got[i] += t;
                left -= t;
                for (int g : outChain[node]) outUsed.merge(g, t, Integer::sum);
            }
        }
        moved = stored - left;
        movedTotal += moved;
        stored = left;
    }

    /** Right click on a cable: its network's capacity, what it touches and moves, and its section's limit. */
    public static Component status(Level level, BlockPos pos) {
        PowerCableNetwork net = of(level, pos);
        int gives = 0, fed = 0;
        for (End e : net.ends) {
            IEnergyStorage h = net.handler(level, e);
            if (h == null) continue;
            if (sourceOnly(h)) gives++; else fed++;
        }
        return Component.translatable("message.mekanismdieselgenerators.cable.status", net.cables.size(), gives, fed,
                fmt(level.getGameTime() - net.lastTick <= 2 ? net.moved : 0), fmt(net.capacity), fmt(net.capacity / PowerCableBlock.FE_PER_EU),
                fmt(net.sectionLimit(level, pos)));
    }

    static String fmt(long v) { return String.format(java.util.Locale.ROOT, "%,d", v).replace(',', ' '); }
}
