package com.jambonbeurre78.mdg.pipe;

import com.jambonbeurre78.mdg.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A set of joined fluid pipes. Built on demand and dropped whenever a pipe or a neighbour of one changes. Each tick
 * its first pipe moves up to [fluidPipe] mbPerTick from its sources (blocks that only give fluid: outlet ports, pump
 * outlets) to its outlets (every other block it touches), in turn so that each outlet gets its share. A pump's inlet
 * on a pipe draws from the blocks the network reaches (drainFor).
 */
public final class FluidPipeNetwork {
    /** A block the network touches: the pipe and the side of the pipe it is on. */
    record End(BlockPos pipe, Direction side) {
        BlockPos block() { return pipe.relative(side); }
    }

    final BlockPos first;
    final Set<BlockPos> pipes;
    final List<End> ends;
    long lastTick = -1;
    /** Share of the configured rate: the weakest pipe of the network. */
    float rate = 1.0f;
    int moved;
    int turn;
    /** What the glass windows of this network show: the fluid last moved, the fill 0..8 (-1: not pushed yet). */
    FluidStack movedType = FluidStack.EMPTY;
    FluidStack shownFluid = FluidStack.EMPTY;
    int shownLevel = -1;
    int idle;
    /** The ends the last transfer drew from: the flow in the pipes goes away from them. */
    List<End> sources = List.of();

    private FluidPipeNetwork(BlockPos first, Set<BlockPos> pipes, List<End> ends) {
        this.first = first;
        this.pipes = pipes;
        this.ends = ends;
    }

    private static final Map<Level, Map<BlockPos, FluidPipeNetwork>> CACHE = new WeakHashMap<>();

    public static void invalidate(Level level) {
        Map<BlockPos, FluidPipeNetwork> m = CACHE.get(level);
        if (m != null) m.clear();
    }

    static FluidPipeNetwork of(Level level, BlockPos pos) {
        Map<BlockPos, FluidPipeNetwork> m = CACHE.computeIfAbsent(level, l -> new HashMap<>());
        FluidPipeNetwork net = m.get(pos);
        if (net != null) return net;
        net = build(level, pos);
        for (BlockPos p : net.pipes) m.put(p, net);
        return net;
    }

    private static FluidPipeNetwork build(Level level, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        List<End> ends = new ArrayList<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(start);
        seen.add(start);
        BlockPos first = start;
        float minRate = 1.0f;
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            if (p.asLong() < first.asLong()) first = p;
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof FluidPipeBlock fp)) continue;
            minRate = Math.min(minRate, fp.rate);
            for (Direction d : Direction.values()) {
                FluidPipeBlock.Side side = FluidPipeBlock.side(level, p, d);
                if (side == FluidPipeBlock.Side.PIPE) {
                    BlockPos n = p.relative(d);
                    if (level.isLoaded(n) && seen.add(n)) todo.add(n);
                } else if (side != FluidPipeBlock.Side.NONE) {
                    ends.add(new End(p, d));
                }
            }
        }
        FluidPipeNetwork net = new FluidPipeNetwork(first, seen, ends);
        net.rate = minRate;
        return net;
    }

    private static IFluidHandler handler(Level level, End e) {
        BlockPos b = e.block();
        if (!level.isLoaded(b)) return null;
        return level.getCapability(Capabilities.FluidHandler.BLOCK, b, e.side().getOpposite());
    }

    /** A block that gives fluid and takes none of it back (an outlet port): the network pulls from it. */
    private static boolean outletOnly(IFluidHandler h) {
        FluidStack f = h.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE);
        return !f.isEmpty() && h.fill(f.copyWithAmount(1), IFluidHandler.FluidAction.SIMULATE) == 0;
    }

    static void tick(Level level, BlockPos pos, FluidPipeBlockEntity be) {
        FluidPipeNetwork net = of(level, pos);
        if (!net.first.equals(pos) || net.lastTick == level.getGameTime()) return;
        net.lastTick = level.getGameTime();
        int budget = Math.max(1, Math.round(Config.PIPE_RATE.get() * net.rate));
        net.moved = net.transfer(level, budget);
        net.updateWindows(level, budget);
    }

    /** The windows follow the flow: fluid of the last transfer, filled by the square root of its share of the budget; empty after a second of nothing. */
    private void updateWindows(Level level, int budget) {
        FluidStack f = shownFluid;
        int lvl = Math.max(shownLevel, 0);
        if (moved > 0 && !movedType.isEmpty()) {
            idle = 0;
            f = movedType;
            lvl = Math.max(2, Math.min(8, Math.round(8f * (float) Math.sqrt((float) moved / budget))));   // sqrt: a trickle is still a visible column
        } else if (++idle > 20) {
            f = FluidStack.EMPTY;
            lvl = 0;
        }
        if (lvl == shownLevel && FluidStack.isSameFluidSameComponents(f, shownFluid)) return;
        pushWindows(level, f, lvl);
    }

    private void pushWindows(Level level, FluidStack f, int lvl) {
        shownFluid = f;
        shownLevel = lvl;
        Map<BlockPos, Direction> dirs = flowDirections(level);
        for (BlockPos p : pipes) {
            if (!level.hasChunkAt(p)) continue;
            BlockState s = level.getBlockState(p);
            if (s.hasProperty(FluidPipeBlock.GLASS) && s.getValue(FluidPipeBlock.GLASS)
                    && level.getBlockEntity(p) instanceof FluidPipeBlockEntity be) be.setShown(f, lvl, dirs.get(p));
        }
    }

    /** Which way the fluid goes in each pipe: away from the sources it was last drawn from (what the glass scrolls along). */
    private Map<BlockPos, Direction> flowDirections(Level level) {
        Map<BlockPos, Direction> dirs = new HashMap<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        for (End e : sources) if (dirs.putIfAbsent(e.pipe(), e.side().getOpposite()) == null) todo.add(e.pipe());
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            if (!level.hasChunkAt(p)) continue;
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof FluidPipeBlock)) continue;
            for (Direction d : Direction.values()) {
                if (FluidPipeBlock.side(level, p, d) != FluidPipeBlock.Side.PIPE) continue;
                BlockPos n = p.relative(d);
                if (pipes.contains(n) && dirs.putIfAbsent(n, d) == null) todo.add(n);
            }
        }
        return dirs;
    }

    /** A pipe just got glass: the network shows its windows again. */
    public static void refreshWindows(Level level, BlockPos pos) {
        FluidPipeNetwork net = of(level, pos);
        net.pushWindows(level, net.shownFluid, Math.max(net.shownLevel, 0));
    }

    /** Sets what the windows of the network at pos show (what the tick does from the flow). */
    public static void showContents(Level level, BlockPos pos, FluidStack f, int lvl) {
        FluidPipeNetwork net = of(level, pos);
        net.idle = 0;
        net.pushWindows(level, f, lvl);
    }

    int transfer(Level level, int budget) {
        if (ends.isEmpty()) return 0;
        List<End> from = new ArrayList<>();
        List<IFluidHandler> src = new ArrayList<>();
        List<End> to = new ArrayList<>();
        List<IFluidHandler> dst = new ArrayList<>();
        for (End e : ends) {
            IFluidHandler h = handler(level, e);
            if (h == null) continue;
            if (outletOnly(h)) { from.add(e); src.add(h); }
            else { to.add(e); dst.add(h); }
        }
        if (src.isEmpty() || dst.isEmpty()) return 0;
        sources = from;
        int left = budget;
        turn++;
        for (int i = 0; i < src.size() && left > 0; i++) {
            int si = (i + turn) % src.size();
            IFluidHandler s = src.get(si);
            FluidStack avail = s.drain(left, IFluidHandler.FluidAction.SIMULATE);
            if (avail.isEmpty()) continue;
            // shares: every outlet that takes this fluid gets an even part, what one cannot take goes to the next; the
            // surplus sinks (flares, an engine on a refinery's surplus gas: SurplusSink) share what the others leave
            int n = dst.size();
            List<Integer> order = new ArrayList<>(n), last = new ArrayList<>();
            for (int k = 0; k < n; k++) {
                int di = (k + turn) % n;
                (dst.get(di) instanceof SurplusSink ss && ss.surplusOnly() ? last : order).add(di);
            }
            int firsts = order.size();
            order.addAll(last);
            for (int k = 0; k < n && left > 0 && !avail.isEmpty(); k++) {
                int di = order.get(k);
                if (dst.get(di) == s || to.get(di).block().equals(from.get(si).block()) || samePump(s, dst.get(di))) continue;
                int group = k < firsts ? firsts - k : n - k;
                int share = Math.max(1, Math.min(avail.getAmount(), left) / Math.max(1, group));
                IFluidHandler d = dst.get(di);
                int can = d.fill(avail.copyWithAmount(share), IFluidHandler.FluidAction.SIMULATE);
                if (can <= 0) continue;
                FluidStack got = s.drain(avail.copyWithAmount(can), IFluidHandler.FluidAction.EXECUTE);
                if (got.isEmpty()) break;
                int put = d.fill(got, IFluidHandler.FluidAction.EXECUTE);
                if (put < got.getAmount()) s.fill(got.copyWithAmount(got.getAmount() - put), IFluidHandler.FluidAction.EXECUTE);
                left -= put;
                if (put > 0) movedType = got;
                avail = s.drain(left, IFluidHandler.FluidAction.SIMULATE);
            }
        }
        return budget - left;
    }

    /** A pump's outlet and its own inlet: never fed one into the other (it would only turn the pump's buffer round). */
    private static boolean samePump(IFluidHandler a, IFluidHandler b) {
        return a instanceof PumpPort pa && b instanceof PumpPort pb && pa.pumpPos().equals(pb.pumpPos());
    }

    /**
     * A pump's inlet on the pipe at pos (inlet = the pump's cell next to that pipe): draws up to max mB of one fluid (of
     * want's fluid, if any) from the blocks the network reaches (tanks; not the pump), as a pump draws through a suction
     * line.
     */
    public static FluidStack drainFor(Level level, BlockPos pos, BlockPos pumpDrive, BlockPos inlet, int max, FluidStack want,
                                      IFluidHandler.FluidAction action) {
        return drainFor(level, pos, pumpDrive, inlet, max, want, action, f -> true);
    }

    /** As above, taking only fluids `accept` allows (a pump primes only with what its delivery side takes). */
    public static FluidStack drainFor(Level level, BlockPos pos, BlockPos pumpDrive, BlockPos inlet, int max, FluidStack want,
                                      IFluidHandler.FluidAction action, java.util.function.Predicate<FluidStack> accept) {
        FluidPipeNetwork net = of(level, pos);
        FluidStack got = FluidStack.EMPTY;
        for (End e : net.ends) {
            int left = max - got.getAmount();
            if (left <= 0) break;
            if (e.block().equals(inlet) || e.block().equals(pumpDrive)) continue;
            IFluidHandler h = handler(level, e);
            if (h == null || (h instanceof PumpPort pp && pp.pumpPos().equals(pumpDrive))) continue;     // its own outlet
            FluidStack kind = got.isEmpty() ? want : got;
            if (kind.isEmpty()) {
                FluidStack sim = h.drain(left, IFluidHandler.FluidAction.SIMULATE);
                if (sim.isEmpty() || !accept.test(sim)) continue;
            }
            FluidStack d = kind.isEmpty() ? h.drain(left, action) : h.drain(kind.copyWithAmount(left), action);
            if (d.isEmpty()) continue;
            if (got.isEmpty()) got = d.copy(); else got.grow(d.getAmount());
        }
        return got;
    }

    /** Whether something the network at pos reaches (other than `exclude`) would take this fluid. */
    public static boolean accepts(Level level, BlockPos pos, BlockPos exclude, FluidStack f) {
        for (End e : of(level, pos).ends) {
            if (e.block().equals(exclude)) continue;
            IFluidHandler h = handler(level, e);
            if (h == null) continue;
            if (h instanceof PumpPort) {
                // the inlet of the next pump of a chain (pump -> header -> pump, the refinery's draw-offs to its tank pumps):
                // it takes the fluid if its own delivery side does (a few pumps deep, never round a loop)
                if (PUMP_DEPTH.get()[0] >= 4) continue;
                PUMP_DEPTH.get()[0]++;
                try {
                    if (h.fill(f.copyWithAmount(1), IFluidHandler.FluidAction.SIMULATE) > 0) return true;
                } finally {
                    PUMP_DEPTH.get()[0]--;
                }
                continue;
            }
            if (takes(h, f)) return true;
        }
        return false;
    }

    /** How deep accepts() is in a chain of pumps (each pump's inlet asks its own delivery side). */
    private static final ThreadLocal<int[]> PUMP_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    /** Whether a handler takes this kind of fluid (now, or once it has room: a full sump still takes oil). */
    public static boolean takes(IFluidHandler h, FluidStack f) {
        if (h.fill(f.copyWithAmount(1), IFluidHandler.FluidAction.SIMULATE) > 0) return true;
        for (int i = 0; i < h.getTanks(); i++) {
            FluidStack in = h.getFluidInTank(i);
            if (FluidStack.isSameFluidSameComponents(in, f) || in.isEmpty() && h.isFluidValid(i, f)) return true;   // holds it already, or could
        }
        return false;
    }

    /** Right click on a pipe: what its network touches and moves. */
    public static Component status(Level level, BlockPos pos) {
        FluidPipeNetwork net = of(level, pos);
        int pulls = 0, outs = 0;
        for (End e : net.ends) {
            IFluidHandler h = handler(level, e);
            if (h == null) continue;
            if (outletOnly(h)) pulls++; else outs++;
        }
        return Component.translatable("message.mekanismdieselgenerators.pipe.status", net.pipes.size(), pulls, outs,
                level.getGameTime() - net.lastTick <= 2 ? net.moved : 0);
    }
}
