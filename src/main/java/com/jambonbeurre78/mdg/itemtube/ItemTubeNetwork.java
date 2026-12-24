package com.jambonbeurre78.mdg.itemtube;

import com.jambonbeurre78.mdg.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A set of joined item tubes and the inline devices between them (filters, blowers). Built on demand, dropped whenever
 * a tube or a neighbour of one changes. It holds no items (the tubes do); it plans the way of a stack from a pulling
 * side to an inventory that takes it (round robin between the destinations that do), and says how fast the line is:
 * slow, or fast when a blower of the network is powered.
 */
public final class ItemTubeNetwork {
    /** A planned way: the exit direction out of each cell on the way (the last one leads into the inventory). */
    public record Route(Direction[] path, BlockPos dest, Direction destSide) {}

    final Set<BlockPos> cells;
    final List<BlockPos> blowers = new ArrayList<>();
    long busyUntil = -1;
    private long fastAt = -1;
    private boolean fast;
    private int tubes;

    private ItemTubeNetwork(Set<BlockPos> cells) { this.cells = cells; }

    private static final Map<Level, Map<BlockPos, ItemTubeNetwork>> CACHE = new WeakHashMap<>();

    public static void invalidate(Level level) {
        Map<BlockPos, ItemTubeNetwork> m = CACHE.get(level);
        if (m != null) m.clear();
    }

    public static ItemTubeNetwork of(Level level, BlockPos pos) {
        Map<BlockPos, ItemTubeNetwork> m = CACHE.computeIfAbsent(level, l -> new HashMap<>());
        ItemTubeNetwork net = m.get(pos);
        if (net != null) return net;
        net = build(level, pos);
        for (BlockPos p : net.cells) m.put(p, net);
        return net;
    }

    private static ItemTubeNetwork build(Level level, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(start);
        seen.add(start);
        List<BlockPos> blowers = new ArrayList<>();
        int tubes = 0;
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof ItemTubeNode node)) continue;
            if (s.getBlock() instanceof ItemTubeBlock) tubes++;
            else if (level.getBlockEntity(p) instanceof ItemBlowerState) blowers.add(p);
            for (Direction d : Direction.values()) {
                if (!node.connectsTube(s, d)) continue;
                BlockPos n = p.relative(d);
                if (!level.hasChunkAt(n) || seen.contains(n)) continue;
                BlockState ns = level.getBlockState(n);
                if (!(ns.getBlock() instanceof ItemTubeNode nn) || !nn.connectsTube(ns, d.getOpposite())) continue;
                // a tube on either end must be open on that side
                if (s.getBlock() instanceof ItemTubeBlock && ItemTubeBlock.side(level, p, d) != ItemTubeBlock.Side.TUBE) continue;
                if (ns.getBlock() instanceof ItemTubeBlock && ItemTubeBlock.side(level, n, d.getOpposite()) != ItemTubeBlock.Side.TUBE) continue;
                seen.add(n);
                todo.add(n);
            }
        }
        ItemTubeNetwork net = new ItemTubeNetwork(seen);
        net.blowers.addAll(blowers);
        net.tubes = tubes;
        return net;
    }

    /** Whether a powered blower is in the line (checked once a tick). */
    public boolean fast(Level level) {
        long now = level.getGameTime();
        if (fastAt != now) {
            fastAt = now;
            fast = false;
            for (BlockPos b : blowers) {
                if (level.hasChunkAt(b) && level.getBlockEntity(b) instanceof ItemBlowerState s && s.blowing()) { fast = true; break; }
            }
        }
        return fast;
    }

    public void markBusy(Level level) { busyUntil = level.getGameTime() + 40; }

    public boolean busy(Level level) { return busyUntil > level.getGameTime(); }

    public int tubes() { return tubes; }

    public int ticksPerBlock(Level level) { return (fast(level) ? Config.TUBE_FAST_TICKS : Config.TUBE_SLOW_TICKS).get(); }

    @Nullable
    static IItemHandler handler(Level level, BlockPos tube, Direction side) {
        BlockPos b = tube.relative(side);
        if (!level.hasChunkAt(b)) return null;
        return level.getCapability(Capabilities.ItemHandler.BLOCK, b, side.getOpposite());
    }

    private record Key(BlockPos pos, @Nullable Direction travel) {}

    /** Tubes are visited once; an inline device once per way in (a filter routes by it). */
    private static Key key(Level level, BlockPos n, Direction d) {
        return new Key(n, level.getBlockState(n).getBlock() instanceof ItemTubeBlock ? null : d);
    }

    private static final class Step {
        final BlockPos pos;
        final Direction travel;     // direction of travel when entering this cell (null at the start)
        final Step parent;
        final Direction exit;       // the exit taken from parent to come here
        Step(BlockPos pos, Direction travel, Step parent, Direction exit) {
            this.pos = pos; this.travel = travel; this.parent = parent; this.exit = exit;
        }
    }

    private static Direction[] pathTo(Step s, Direction last) {
        ArrayList<Direction> l = new ArrayList<>();
        l.add(last);
        for (Step p = s; p.parent != null; p = p.parent) l.add(0, p.exit);
        return l.toArray(new Direction[0]);
    }

    /**
     * Plans the way of `stack` from the tube at start (which it entered by `entry`, a side it will not leave through) to
     * an inventory that takes some of it, never to `source`. The destinations that take it are used in turn: `turn` (kept by the
     * caller, which a rebuilt network cannot reset) says which one is next.
     */
    @Nullable
    public Route plan(Level level, BlockPos start, @Nullable Direction entry, ItemStack stack, @Nullable BlockPos source, int turn) {
        List<Route> found = new ArrayList<>();
        ArrayDeque<Step> todo = new ArrayDeque<>();
        Set<Key> seen = new HashSet<>();
        todo.add(new Step(start, null, null, null));
        seen.add(new Key(start, null));
        int guard = 0;
        while (!todo.isEmpty() && guard++ < 4096) {
            Step st = todo.poll();
            BlockState s = level.getBlockState(st.pos);
            if (s.getBlock() instanceof ItemTubeBlock) {
                Direction arrived = st.travel != null ? st.travel.getOpposite() : entry;
                for (Direction d : Direction.values()) {
                    if (d == arrived) continue;
                    ItemTubeBlock.Side side = ItemTubeBlock.side(level, st.pos, d);
                    BlockPos n = st.pos.relative(d);
                    if (side == ItemTubeBlock.Side.PORT) {
                        if (n.equals(source)) continue;
                        IItemHandler h = handler(level, st.pos, d);
                        if (h != null && ItemHandlerHelper.insertItem(h, stack, true).getCount() < stack.getCount())
                            found.add(new Route(pathTo(st, d), n, d.getOpposite()));
                    } else if (side == ItemTubeBlock.Side.TUBE && level.hasChunkAt(n) && seen.add(key(level, n, d))) {
                        todo.add(new Step(n, d, st, d));
                    }
                }
            } else if (s.getBlock() instanceof ItemTubeNode node) {
                Direction e = node.route(level, st.pos, s, st.travel, stack);
                if (e == null) continue;
                BlockPos n = st.pos.relative(e);
                if (!level.hasChunkAt(n) || !seen.add(key(level, n, e))) continue;
                BlockState ns = level.getBlockState(n);
                if (ns.getBlock() instanceof ItemTubeBlock && ItemTubeBlock.side(level, n, e.getOpposite()) != ItemTubeBlock.Side.TUBE) continue;
                if (ns.getBlock() instanceof ItemTubeNode) todo.add(new Step(n, e, st, e));
            }
        }
        if (found.isEmpty()) return null;
        return found.get(Math.floorMod(turn, found.size()));
    }

    /** Right click on a tube: what its network holds and moves. */
    public static Component status(Level level, BlockPos pos) {
        ItemTubeNetwork net = of(level, pos);
        int items = 0, packets = 0;
        for (BlockPos p : net.cells) {
            if (level.hasChunkAt(p) && level.getBlockEntity(p) instanceof ItemTubeBlockEntity t) {
                packets += t.packetCount();
                items += t.itemCount();
            }
        }
        return Component.translatable("message.mekanismdieselgenerators.item_tube.status", net.tubes, packets, items,
                Component.translatable("message.mekanismdieselgenerators.item_tube." + (net.fast(level) ? "fast" : "slow")));
    }
}
