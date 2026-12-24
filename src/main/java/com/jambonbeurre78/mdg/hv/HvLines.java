package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The HV wires of a level and the HtFE network they form. A wire joins two connectors (HvConnectorBlock); connectors
 * joined by wires, and the bushings of one transformer, are one network. Nothing is searched per tick: the networks are
 * labelled again only after a wire, a connector or a transformer changed (dirty flag). Each tick the transformers of a
 * network trade energy without loss on the wires: the step-ups offer what their buffer holds (times their efficiency), the
 * step-downs ask for what their buffer lacks, and as much as both agree on moves (HtFE is never stored in the lines).
 * Wires are saved with the level and sent to the clients around (HvSyncPayload) for the renderer.
 */
public final class HvLines extends SavedData {
    private static final String NAME = "mdg_hv_lines";
    private static final WeakHashMap<ServerLevel, HvLines> ACTIVE = new WeakHashMap<>();

    private final Map<BlockPos, Set<BlockPos>> adj = new HashMap<>();
    private final Set<HvTransformerBlockEntity> transformers = new LinkedHashSet<>();
    private ServerLevel level;
    private int links;
    private boolean dirty = true;
    private Map<BlockPos, Integer> comp = new HashMap<>();
    private int[] uf = new int[0];
    private final Map<Integer, List<HvTransformerBlockEntity>> groups = new HashMap<>();

    public static HvLines get(ServerLevel level) {
        HvLines h = level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(HvLines::new, HvLines::load), NAME);
        h.level = level;
        ACTIVE.put(level, h);
        return h;
    }

    // ------------------------------------------------------------------------------------------------ wires
    public boolean linked(BlockPos a, BlockPos b) {
        Set<BlockPos> s = adj.get(a);
        return s != null && s.contains(b);
    }

    public int degree(BlockPos a) {
        Set<BlockPos> s = adj.get(a);
        return s == null ? 0 : s.size();
    }

    public Set<BlockPos> neighbours(BlockPos a) {
        Set<BlockPos> s = adj.get(a);
        return s == null ? Set.of() : s;
    }

    public int linkCount() { return links; }

    public boolean link(BlockPos a, BlockPos b) {
        a = a.immutable();
        b = b.immutable();
        if (a.equals(b) || linked(a, b)) return false;
        adj.computeIfAbsent(a, k -> new LinkedHashSet<>()).add(b);
        adj.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a);
        links++;
        changed(a, b, 1);
        return true;
    }

    public boolean unlink(BlockPos a, BlockPos b) {
        if (!linked(a, b)) return false;
        drop(a, b);
        links--;
        changed(a, b, 2);
        return true;
    }

    /** Cuts every wire at a (broken connector); returns how many were cut. */
    public int removeAll(BlockPos a) {
        Set<BlockPos> s = adj.get(a);
        if (s == null) return 0;
        List<BlockPos> others = new ArrayList<>(s);
        for (BlockPos o : others) {
            drop(a, o);
            links--;
            changed(a, o, 2);
        }
        return others.size();
    }

    private void drop(BlockPos a, BlockPos b) {
        Set<BlockPos> sa = adj.get(a), sb = adj.get(b);
        if (sa != null) {
            sa.remove(b);
            if (sa.isEmpty()) adj.remove(a);
        }
        if (sb != null) {
            sb.remove(a);
            if (sb.isEmpty()) adj.remove(b);
        }
    }

    private void changed(BlockPos a, BlockPos b, int mode) {
        dirty = true;
        setDirty();
        if (level != null)
            PacketDistributor.sendToPlayersNear(level, null, a.getX(), a.getY(), a.getZ(), 320, new HvSyncPayload(mode, List.of(a, b)));
    }

    /** The wires with an end within r blocks of pos, as flat pairs (a0, b0, a1, b1...). */
    public List<BlockPos> near(BlockPos pos, int r) {
        List<BlockPos> out = new ArrayList<>();
        long r2 = (long) r * r;
        for (var e : adj.entrySet()) {
            BlockPos a = e.getKey();
            if (a.distSqr(pos) > r2) continue;
            for (BlockPos b : e.getValue())
                if (a.asLong() < b.asLong() || b.distSqr(pos) > r2) {
                    out.add(a);
                    out.add(b);
                }
        }
        return out;
    }

    // ----------------------------------------------------------------------------------------- networks
    void register(HvTransformerBlockEntity t) {
        transformers.add(t);
        dirty = true;
    }

    void unregister(HvTransformerBlockEntity t) {
        transformers.remove(t);
        dirty = true;
    }

    public void invalidate() { dirty = true; }

    public Set<HvTransformerBlockEntity> transformers() { return transformers; }

    private int find(int i) {
        while (uf[i] != i) {
            uf[i] = uf[uf[i]];
            i = uf[i];
        }
        return i;
    }

    private void rebuild() {
        dirty = false;
        comp = new HashMap<>();
        int n = 0;
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        for (BlockPos start : adj.keySet()) {
            if (comp.containsKey(start)) continue;
            comp.put(start, n);
            queue.add(start);
            while (!queue.isEmpty()) for (BlockPos o : adj.get(queue.poll()))
                if (comp.putIfAbsent(o, n) == null) queue.add(o);
            n++;
        }
        uf = new int[n];
        for (int i = 0; i < n; i++) uf[i] = i;
        // the bushings of one transformer are one node
        for (HvTransformerBlockEntity t : transformers) {
            int first = -1;
            for (BlockPos b : t.bushings()) {
                Integer c = comp.get(b);
                if (c == null) continue;
                if (first < 0) first = c;
                else uf[find(c)] = find(first);
            }
            t.group = first < 0 ? -1 : first;
        }
        for (HvTransformerBlockEntity t : transformers) if (t.group >= 0) t.group = find(t.group);
    }

    /** Network number of a connector (-1 when it has no wire); numbers are only valid until the next change. */
    public int network(BlockPos connector) {
        if (dirty) rebuild();
        Integer c = comp.get(connector);
        return c == null ? -1 : find(c);
    }

    /** The transformers of the network a connector belongs to (loaded ones). */
    public List<HvTransformerBlockEntity> members(BlockPos connector) {
        int g = network(connector);
        List<HvTransformerBlockEntity> out = new ArrayList<>();
        if (g < 0) return out;
        for (HvTransformerBlockEntity t : transformers) if (t.group == g) out.add(t);
        return out;
    }

    /** The network number of a transformer (-1 when none of its bushings has a wire). */
    int group(HvTransformerBlockEntity t) {
        if (dirty) rebuild();
        return t.group;
    }

    private void balance() {
        if (transformers.isEmpty()) return;
        if (dirty) rebuild();
        for (var l : groups.values()) l.clear();
        for (HvTransformerBlockEntity t : transformers) {
            t.moved = 0;
            if (t.group >= 0 && t.enabled()) groups.computeIfAbsent(t.group, k -> new ArrayList<>()).add(t);
        }
        for (List<HvTransformerBlockEntity> g : groups.values()) {
            double supply = 0, demand = 0;
            for (HvTransformerBlockEntity t : g) {
                if (t.stepUp()) supply += t.offer();
                else demand += t.want();
            }
            double moved = Math.min(supply, demand);
            if (moved <= 0) continue;
            double taken = 0;
            for (HvTransformerBlockEntity t : g) if (t.stepUp()) taken += t.take(t.offer() * moved / supply);
            double share = Math.min(1.0, taken / demand);
            for (HvTransformerBlockEntity t : g) if (!t.stepUp()) t.give(t.want() * share);
        }
    }

    // -------------------------------------------------------------------------------------------- saved data
    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag list = new ListTag();
        for (var e : adj.entrySet())
            for (BlockPos b : e.getValue())
                if (e.getKey().asLong() < b.asLong()) {
                    CompoundTag c = new CompoundTag();
                    c.putLong("A", e.getKey().asLong());
                    c.putLong("B", b.asLong());
                    list.add(c);
                }
        tag.put("Links", list);
        return tag;
    }

    public static HvLines load(CompoundTag tag, HolderLookup.Provider reg) {
        HvLines h = new HvLines();
        for (Tag t : tag.getList("Links", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            BlockPos a = BlockPos.of(c.getLong("A")), b = BlockPos.of(c.getLong("B"));
            h.adj.computeIfAbsent(a, k -> new LinkedHashSet<>()).add(b);
            h.adj.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a);
            h.links++;
        }
        return h;
    }

    // --------------------------------------------------------------------------------------- events, sync
    private static final Map<UUID, long[]> SYNCED = new HashMap<>();

    @EventBusSubscriber(modid = MDG.MODID)
    public static final class Events {
        @SubscribeEvent
        public static void levelTick(LevelTickEvent.Post e) {
            if (e.getLevel() instanceof ServerLevel sl) {
                HvLines h = ACTIVE.get(sl);
                if (h != null) h.balance();
            }
        }

        /** Each second: a player who moved far since the last sync (or joined, or changed dimension) gets the wires round them. */
        @SubscribeEvent
        public static void serverTick(ServerTickEvent.Post e) {
            if (e.getServer().getTickCount() % 20 != 0) return;
            for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
                long[] last = SYNCED.get(p.getUUID());
                BlockPos at = p.blockPosition();
                if (last != null && last[0] == p.level().dimension().location().hashCode()
                        && BlockPos.of(last[1]).distSqr(at) < 96 * 96) continue;
                SYNCED.put(p.getUUID(), new long[]{p.level().dimension().location().hashCode(), at.asLong()});
                HvLines h = get(p.serverLevel());
                PacketDistributor.sendToPlayer(p, new HvSyncPayload(0, h.near(at, 320)));
            }
        }

        @SubscribeEvent
        public static void stopped(ServerStoppedEvent e) {
            ACTIVE.clear();
            SYNCED.clear();
        }
    }
}
