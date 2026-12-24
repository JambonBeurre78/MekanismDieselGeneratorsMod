package com.jambonbeurre78.mdg.hillplant;

import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * The flue gas lines of the station (design frame, absolute design y): exhaust pipes from the flue gas port of every fired unit
 * (FormedPartBlock.flueOutlet: the steam boilers) to an exhaust stack at the top of the chimney, so the chimney smokes when the
 * boilers burn (ProcessControllerBlockEntity.tickFlue traces the line).
 *
 * Taken from plant.json `flue` when the design gives it ({"cells": [[x, y, z], ...], "stacks": [[x, y, z], ...]}, absolute design
 * y); else worked out from the design: the stack on the chimney's rim, in the free column nearest its axis (nothing of the design
 * above it, open sky), a pipe down that column inside the chimney, and from each boiler's port an A* way to that column (through
 * the air first; through building blocks, which the pipe replaces, at a cost; never through a machine, a pipe or a cable).
 */
public final class HillPlantFlue {
    /** Pipe cells and stacks, design frame (absolute design y). */
    public final List<BlockPos> cells, stacks;
    /** The fired units' flue ports (design cell of the port, its outward face): the pipes join them. */
    public final Map<BlockPos, Direction> ports;
    /** The unit holding the fired units and the chimney (the design frame of the cells), -1 none. */
    public final int unit;

    private HillPlantFlue(List<BlockPos> cells, List<BlockPos> stacks, Map<BlockPos, Direction> ports, int unit) {
        this.cells = cells;
        this.stacks = stacks;
        this.ports = ports;
        this.unit = unit;
    }

    private static HillPlantFlue flue;

    public static synchronized HillPlantFlue get() {
        if (flue == null) flue = build(HillPlantData.get());
        return flue;
    }

    /** The flue ports of the design's fired units: port cell (design, absolute y) -> outward face. */
    static Map<BlockPos, Direction> ports(HillPlantData d, int unit) {
        Map<BlockPos, Direction> out = new java.util.LinkedHashMap<>();
        for (int mi : d.units.get(unit).machines()) {
            HillPlantData.Machine m = d.machines.get(mi);
            MachineType t = MachineType.byId(m.id());
            if (t == null || !FormedPartBlock.flueOutlet(t)) continue;
            BlockPos o = new BlockPos(m.x(), m.pad().y() + m.y(), m.z());
            for (MachineData.Port p : MachineData.get(t).ports)
                if (p.kind() == MachineData.PortKind.GASOUT) out.put(Multiblock.toWorld(o, m.facing(), p.local()), Multiblock.toWorld(m.facing(), p.face()));
        }
        return out;
    }

    static HillPlantFlue build(HillPlantData d) {
        int unit = HillPlantPiece.chimneyUnit();
        if (unit < 0) return new HillPlantFlue(List.of(), List.of(), Map.of(), -1);
        Map<BlockPos, Direction> ports = ports(d, unit);
        if (d.flueCells != null) return new HillPlantFlue(d.flueCells, d.flueStacks, ports, unit);
        if (ports.isEmpty() || d.chimney == null) return new HillPlantFlue(List.of(), List.of(), ports, unit);
        // what the design holds: building blocks (crossable), machines / pipes / cables (not)
        Set<Long> solid = new HashSet<>(), hard = new HashSet<>();
        Map<Long, Integer> topOf = new HashMap<>();            // column -> highest design block
        {
            int[] b = d.units.get(unit).blocks();
            for (int i = 0; i + 3 < b.length; i += 4) {
                var s = d.palette.get(b[i + 3]);
                if (s.isAir()) continue;
                int y = b[i + 1];
                long k = BlockPos.asLong(b[i], y, b[i + 2]);
                solid.add(k);
                if (d.paletteConn.get(b[i + 3]) >= 0 || s.getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock) hard.add(k);
                topOf.merge(BlockPos.asLong(b[i], 0, b[i + 2]), y, Math::max);
            }
        }
        for (int mi : d.units.get(unit).machines()) {
            HillPlantData.Machine m = d.machines.get(mi);
            MachineType t = MachineType.byId(m.id());
            if (t == null) continue;
            BlockPos o = new BlockPos(m.x(), m.pad().y() + m.y(), m.z());
            for (MachineData.Cell c : MachineData.get(t).cells) {
                long k = Multiblock.toWorld(o, m.facing(), c.local()).asLong();
                solid.add(k);
                hard.add(k);
            }
        }
        // the chimney: its rim (highest block within 13 of the axis), the stack in the free column nearest the axis
        int cx = d.chimney[0], cz = d.chimney[1];
        int rim = Integer.MIN_VALUE;
        for (int dx = -13; dx <= 13; dx++)
            for (int dz = -13; dz <= 13; dz++) {
                if (dx * dx + dz * dz > 13 * 13) continue;
                Integer t = topOf.get(BlockPos.asLong(cx + dx, 0, cz + dz));
                if (t != null && dx * dx + dz * dz >= 25) rim = Math.max(rim, t);     // the wall (a crown light on the axis is not the rim)
            }
        BlockPos stack = null;
        int bestR = Integer.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) {
                int r = dx * dx + dz * dz;
                if (r > 9 || r >= bestR) continue;
                Integer t = topOf.get(BlockPos.asLong(cx + dx, 0, cz + dz));
                // nothing above the stack: the column's design blocks all stay below the rim (the plinth at its foot)
                if (t != null && t >= rim) continue;
                if (solid.contains(BlockPos.asLong(cx + dx, rim, cz + dz))) continue;
                bestR = r;
                stack = new BlockPos(cx + dx, rim, cz + dz);
            }
        if (stack == null || rim == Integer.MIN_VALUE) return new HillPlantFlue(List.of(), List.of(), ports, unit);
        // the flue up the chimney: from the stack down to the first block of the column (the plinth)
        int low = rim - 1;
        while (low > d.top - 4 && !solid.contains(BlockPos.asLong(stack.getX(), low - 1, stack.getZ()))) low--;
        Set<Long> column = new HashSet<>();
        for (int y = low; y < rim; y++) column.add(BlockPos.asLong(stack.getX(), y, stack.getZ()));
        Set<Long> laid = new java.util.LinkedHashSet<>(column);
        int yMin = Integer.MAX_VALUE, yMax = rim - 1;
        for (BlockPos p : ports.keySet()) yMin = Math.min(yMin, p.getY());
        yMin = Math.min(yMin, low) - 4;
        int joined = rim;
        for (var e : ports.entrySet()) {
            BlockPos start = e.getKey().relative(e.getValue());
            List<BlockPos> path = route(start, laid, column, stack, low, solid, hard, ports.keySet(), d.units.get(unit).box(), yMin, yMax);
            if (path == null) {
                com.jambonbeurre78.mdg.MDG.LOGGER.warn("hill plant: no flue route from the port at {} to the chimney", e.getKey());
                continue;
            }
            for (BlockPos p : path) laid.add(p.asLong());
            BlockPos end = path.get(path.size() - 1);
            if (column.contains(end.asLong())) joined = Math.min(joined, end.getY());
        }
        // the column starts where the lowest line joins it (no dead end below: gas would leak there)
        for (int y = low; y < joined && y < rim; y++) laid.remove(BlockPos.asLong(stack.getX(), y, stack.getZ()));
        List<BlockPos> cells = new ArrayList<>();
        for (long k : laid) cells.add(BlockPos.of(k));
        return new HillPlantFlue(List.copyOf(cells), List.of(stack), ports, unit);
    }

    /** A* from `start` to any cell already laid (the chimney column or another boiler's line). */
    private static List<BlockPos> route(BlockPos start, Set<Long> goals, Set<Long> column, BlockPos stack, int low, Set<Long> solid, Set<Long> hard,
                                        Set<BlockPos> portCells, int[] box, int yMin, int yMax) {
        if (hard.contains(start.asLong())) return null;
        Set<Long> portKeys = new HashSet<>();
        for (BlockPos p : portCells) portKeys.add(p.asLong());
        Map<Long, Integer> g = new HashMap<>();
        Map<Long, Long> came = new HashMap<>();
        Map<Long, Integer> dirOf = new HashMap<>();
        PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        long s = start.asLong();
        g.put(s, 0);
        dirOf.put(s, -1);
        open.add(new long[]{h(start, stack, low), s});
        int n = 0;
        while (!open.isEmpty() && n++ < 2_000_000) {
            long[] top = open.poll();
            long c = top[1];
            int gc = g.get(c);
            if (top[0] > gc + h(BlockPos.of(c), stack, low)) continue;
            if (goals.contains(c)) {
                List<BlockPos> path = new ArrayList<>();
                for (Long k = c; k != null; k = came.get(k)) path.add(0, BlockPos.of(k));
                return path;
            }
            BlockPos p = BlockPos.of(c);
            int dc = dirOf.get(c);
            for (Direction dir : Direction.values()) {
                BlockPos q = p.relative(dir);
                long k = q.asLong();
                if (q.getX() < box[0] || q.getZ() < box[1] || q.getX() > box[2] || q.getZ() > box[3] || q.getY() < yMin || q.getY() > yMax) continue;
                if (!goals.contains(k) && (hard.contains(k) || portKeys.contains(k))) continue;
                int step = solid.contains(k) ? 9 : 1;
                if (dc >= 0 && dc != dir.ordinal()) step += 2;
                int ng = gc + step;
                Integer old = g.get(k);
                if (old != null && old <= ng) continue;
                g.put(k, ng);
                came.put(k, c);
                dirOf.put(k, dir.ordinal());
                open.add(new long[]{ng + h(q, stack, low), k});
            }
        }
        return null;
    }

    private static long h(BlockPos p, BlockPos stack, int low) {
        int dy = p.getY() < low ? low - p.getY() : p.getY() >= stack.getY() ? p.getY() - stack.getY() + 1 : 0;
        return Math.abs(p.getX() - stack.getX()) + Math.abs(p.getZ() - stack.getZ()) + dy;
    }
}
