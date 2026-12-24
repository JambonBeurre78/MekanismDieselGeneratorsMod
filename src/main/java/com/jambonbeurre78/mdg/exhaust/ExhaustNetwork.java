package com.jambonbeurre78.mdg.exhaust;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

/**
 * Traces the exhaust line from the turbo outlet to the stack(s) (vertical stacks or horizontal wall outlets).
 * Result is cached by the controller and refreshed every ~2 s or on neighbour change.
 */
public final class ExhaustNetwork {
    public static final int MAX_PIPES = 96;

    public record Result(boolean connected,      // at least one stack reached
                         boolean stackOutside,   // a reached stack has open sky above
                         List<BlockPos> stacks,
                         List<BlockPos> leaks,    // open pipe ends (dead ends) or missing first pipe
                         int length, int bends, int silencers) {

        /** Output multiplier from back-pressure: long lines and many bends cost a little power. */
        public double efficiency() {
            if (!connected) return 0.7;
            double e = 1.0 - 0.003 * Math.max(0, length - 16) - 0.008 * bends - 0.015 * silencers;
            return Math.max(0.8, e);
        }

        /** Fumes escape inside: no stack, a leak, or the stack is under a roof. */
        public boolean polluting() {
            return !connected || !leaks.isEmpty() || !stackOutside;
        }
    }

    private ExhaustNetwork() {}

    /** @param outlet world position of the turbo outlet cell (pipes start at outlet.above()). */
    public static Result trace(Level level, BlockPos outlet) {
        return trace(level, outlet, Direction.UP, MAX_PIPES);
    }

    /** Longest flue a fired unit's port may feed (a power station's boiler to the top of its chimney). */
    public static final int MAX_FLUE = 1024;

    /**
     * @param outlet the outlet cell (a machine's port), its pipes starting on its `out` side; at most `maxPipes` pipes
     *               (a boiler's flue up a power station's chimney is long).
     */
    public static Result trace(Level level, BlockPos outlet, Direction out, int maxPipes) {
        BlockPos start = outlet.relative(out);
        BlockState first = level.getBlockState(start);
        if (!(first.getBlock() instanceof ExhaustConnectable)) {
            return new Result(false, false, List.of(), List.of(outlet), 0, 0, 0);
        }
        List<BlockPos> stacks = new ArrayList<>();
        List<BlockPos> leaks = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        int length = 0, bends = 0, silencers = 0;
        while (!queue.isEmpty() && length < maxPipes) {
            BlockPos p = queue.poll();
            if (!level.hasChunkAt(p)) continue;          // never loads a chunk (a long flue)
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof ExhaustStackBlock || s.getBlock() instanceof ExhaustOutletBlock) {
                stacks.add(p);
                continue;
            }
            if (s.getBlock() instanceof ExhaustInlineBlock inline) {
                // straight through along its axis; an end with nothing to take the gas leaks
                length++;
                if (inline.kind == ExhaustInlineBlock.Kind.SILENCER) silencers++;
                Direction.Axis axis = s.getValue(ExhaustInlineBlock.AXIS);
                for (Direction d : Direction.values()) {
                    if (d.getAxis() != axis) continue;
                    BlockPos n = p.relative(d);
                    if (n.equals(outlet)) continue;
                    if (!ExhaustConnectable.canConnect(level, p, d)) { leaks.add(p); continue; }
                    if (seen.add(n)) queue.add(n);
                }
                continue;
            }
            if (!(s.getBlock() instanceof ExhaustPipeBlock)) continue;
            length++;
            int conns = ExhaustPipeBlock.connections(s);
            if (conns <= 1) leaks.add(p);                       // dead end: gas escapes here
            if (conns == 2 && !ExhaustPipeBlock.isStraight(s)) bends++;
            for (Direction d : Direction.values()) {
                if (!s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d))) continue;
                BlockPos n = p.relative(d);
                if (n.equals(outlet)) continue;
                if (seen.add(n)) queue.add(n);
            }
        }
        boolean outside = false;
        for (BlockPos st : stacks) {
            if (!level.hasChunkAt(st)) continue;
            BlockState ss = level.getBlockState(st);
            if (ss.getBlock() instanceof ExhaustOutletBlock) {
                if (ExhaustOutletBlock.outside(level, st, ss)) { outside = true; break; }
                continue;
            }
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, st.getX(), st.getZ());
            if (top <= st.getY() + 1) { outside = true; break; }
        }
        return new Result(!stacks.isEmpty(), outside, stacks, leaks, length, bends, silencers);
    }
}
