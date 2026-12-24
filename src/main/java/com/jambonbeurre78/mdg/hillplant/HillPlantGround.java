package com.jambonbeurre78.mdg.hillplant;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The ground of a station built into its mountainside: nothing is levelled. A unit's floor stands at the ground of its spot;
 * where the slope rises above it (its uphill side) the rock and earth are cut back, a 1:1 face whose edge wanders with the
 * ground (noise), so the cut line follows the contour instead of a straight edge, showing the column's own strata; where the
 * ground falls away (its downhill side) the unit stands on foundations: piers and footing walls in uneven stone courses,
 * each down to the ground under it, so their heights follow the ground line. The terrain round it stays natural. Pure parts
 * (finalTop) are shared with the routes; the writers work column by column (chunk by chunk).
 */
public final class HillPlantGround {
    private HillPlantGround() {}

    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    /** How far the cut face runs back from a unit (beyond it the slope is never above the face). */
    static final int CUT_REACH = HillPlantLayout.MARGIN - 2;

    /** Smooth value noise in [-1, 1] on a lattice of `cell` blocks. */
    static double noise(int x, int z, int cell, int salt) {
        int ix = Math.floorDiv(x, cell), iz = Math.floorDiv(z, cell);
        double fx = (x - ix * cell) / (double) cell, fz = (z - iz * cell) / (double) cell;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = hash(ix, iz, salt), b = hash(ix + 1, iz, salt), c = hash(ix, iz + 1, salt), e = hash(ix + 1, iz + 1, salt);
        return (a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + e * fx) * fz;
    }

    static double hash(int x, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return ((h >>> 11) / (double) (1L << 53)) * 2 - 1;
    }

    /** Depth of the cut face d blocks out from a unit: 1:1, its edge wandering by a few blocks. */
    static int cutRise(int d, int x, int z) {
        return Math.max(0, (int) Math.round(d + 2.5 * noise(x, z, 7, 11) + 1.2 * noise(x, z, 3, 12) - 0.5));
    }

    /** Final top block of a column whose natural top block is `nat`: cut where a unit cuts into the slope, natural elsewhere.
     *  The distance is to what the unit really holds (its buildings, machines, switchyard), not to a rectangle, so the cut line
     *  wraps round the buildings and follows the ground. */
    public static int finalTop(HillPlantLayout l, int x, int z, int nat) {
        Reach r = reach(l);
        int t = nat;
        if (x < r.x0 || z < r.z0 || x >= r.x0 + r.w || z >= r.z0 + r.d) return t;
        for (int u = 0; u < l.units(); u++) {
            int f = l.floor(u);
            if (nat <= f) continue;
            int d = r.dist[u][(x - r.x0) + (z - r.z0) * r.w];
            if (d == 0) t = Math.min(t, f);
            else if (d <= CUT_REACH) t = Math.min(t, f + cutRise(d, x, z));
        }
        return t;
    }

    /** Per unit, the distance (blocks, 8-neighbour steps) of every column round it to the nearest column it holds. */
    record Reach(int x0, int z0, int w, int d, int[][] dist) {}

    private static final Map<String, Reach> REACH = java.util.Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Reach> e) { return size() > 8; }
    });

    static Reach reach(HillPlantLayout l) {
        return REACH.computeIfAbsent(l.key(), k -> {
            int[] b = l.bounds(HillPlantLayout.MARGIN);
            int w = b[2] - b[0] + 1, d = b[3] - b[1] + 1;
            int[][] dist = new int[l.units()][];
            HillPlantData data = HillPlantData.get();
            Set<Long> mc = machineCells(l);
            for (int u = 0; u < l.units(); u++) {
                int[] dd = new int[w * d];
                java.util.Arrays.fill(dd, Integer.MAX_VALUE);
                java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
                int[] bl = data.units.get(u).blocks();
                java.util.List<Long> cols = new java.util.ArrayList<>();
                for (int i = 0; i + 3 < bl.length; i += 4) {
                    if (data.palette.get(bl[i + 3]).isAir()) continue;
                    BlockPos p = l.world(u, bl[i], bl[i + 1], bl[i + 2]);
                    cols.add(BlockPos.asLong(p.getX(), 0, p.getZ()));
                }
                int[] ub = l.box(u, 0);
                for (long m : mc) {
                    int x = BlockPos.getX(m), z = BlockPos.getZ(m);
                    if (x >= ub[0] && x <= ub[2] && z >= ub[1] && z <= ub[3]) cols.add(BlockPos.asLong(x, 0, z));
                }
                for (long c : cols) {
                    int i = (BlockPos.getX(c) - b[0]) + (BlockPos.getZ(c) - b[1]) * w;
                    if (i < 0 || i >= dd.length || dd[i] == 0) continue;
                    dd[i] = 0;
                    q.add(i);
                }
                while (!q.isEmpty()) {
                    int i = q.poll(), x = i % w, z = i / w;
                    if (dd[i] >= CUT_REACH + 1) continue;
                    for (int ox = -1; ox <= 1; ox++)
                        for (int oz = -1; oz <= 1; oz++) {
                            int nx = x + ox, nz = z + oz;
                            if ((ox == 0 && oz == 0) || nx < 0 || nz < 0 || nx >= w || nz >= d) continue;
                            int n = nx + nz * w;
                            if (dd[n] > dd[i] + 1) { dd[n] = dd[i] + 1; q.add(n); }
                        }
                }
                dist[u] = dd;
            }
            return new Reach(b[0], b[1], w, d, dist);
        });
    }

    /** A column a unit holds (a building, a machine). */
    static boolean held(HillPlantLayout l, int x, int z) {
        Reach r = reach(l);
        if (x < r.x0 || z < r.z0 || x >= r.x0 + r.w || z >= r.z0 + r.d) return false;
        for (int[] dd : r.dist) if (dd[(x - r.x0) + (z - r.z0) * r.w] == 0) return true;
        return false;
    }

    /** The unit whose box holds a column (grown by `grow`), or -1. */
    static int unitAt(HillPlantLayout l, int x, int z, int grow) {
        for (int u = 0; u < l.units(); u++) {
            int[] b = l.box(u, grow);
            if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]) return u;
        }
        return -1;
    }

    private static final Map<String, Set<Long>> OCCUPIED = java.util.Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Set<Long>> e) { return size() > 8; }
    });
    private static final Map<String, Set<Long>> MACHINES = java.util.Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Set<Long>> e) { return size() > 8; }
    });

    /** Every block of the units' content (world). */
    static Set<Long> occupied(HillPlantLayout l) {
        return OCCUPIED.computeIfAbsent(l.key(), k -> {
            HillPlantData data = HillPlantData.get();
            Set<Long> out = new HashSet<>();
            for (int u = 0; u < l.units(); u++) {
                int[] bl = data.units.get(u).blocks();
                for (int i = 0; i + 3 < bl.length; i += 4)
                    if (!data.palette.get(bl[i + 3]).isAir()) out.add(l.world(u, bl[i], bl[i + 1], bl[i + 2]).asLong());
            }
            return out;
        });
    }

    /** Every cell of the machines and the HV templates (world): no pipe goes through them. */
    static Set<Long> machineCells(HillPlantLayout l) {
        return MACHINES.computeIfAbsent(l.key(), k -> {
            HillPlantData data = HillPlantData.get();
            Set<Long> out = new HashSet<>();
            for (int u = 0; u < l.units(); u++) {
                for (int m : data.units.get(u).machines()) {
                    var t = HillPlantRoutes.type(m);
                    if (t != null) out.addAll(HillPlantRoutes.cellsOf(t, HillPlantRoutes.machineOrigin(l, u, m), HillPlantRoutes.machineFacing(l, m)));
                }
                for (String h : data.units.get(u).hv()) {
                    HillPlantPiece.HvAt at = HillPlantPiece.hvAt(l, h);
                    var tpl = com.jambonbeurre78.mdg.hv.HvTemplate.builtin(at.template());
                    if (tpl != null) for (BlockPos p : tpl.cells(at.origin(), com.jambonbeurre78.mdg.hv.HvTemplate.turn(at.heading()))) out.add(p.asLong());
                }
            }
            return out;
        });
    }

    static boolean soil(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS)
                && s.blocksMotion();
    }

    /** Natural top soil block of a column (trees, plants, snow layers above it skipped), and the highest block of the column. */
    static int[] natural(LevelAccessor level, int x, int z, int top, int bottom) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int high = bottom - 1;
        for (int y = top; y >= bottom; y--) {
            BlockState s = level.getBlockState(p.set(x, y, z));
            if (s.isAir()) continue;
            if (high < bottom) high = y;
            if (soil(s)) return new int[]{y, high};
        }
        return new int[]{bottom - 1, high};
    }

    /**
     * Cuts the slope behind every unit (columns of `in`): what stands above the face goes (the trees on it too), the face shows
     * the column's own rock and soil (an exposed thin dirt layer greens over), a few loose stones lie at its foot.
     */
    static void cut(LevelAccessor level, HillPlantLayout l, BoundingBox in, int top, int bottom) {
        int[] bb = l.bounds(HillPlantLayout.MARGIN);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = Math.max(in.minX(), bb[0]); x <= Math.min(in.maxX(), bb[2]); x++)
            for (int z = Math.max(in.minZ(), bb[1]); z <= Math.min(in.maxZ(), bb[3]); z++) {
                int[] nh = natural(level, x, z, top, bottom);
                int h = nh[0];
                if (h < bottom) continue;
                int t = finalTop(l, x, z, h);
                if (t >= h) continue;
                BlockState surface = level.getBlockState(p.set(x, h, z));
                for (int y = Math.min(top, Math.max(nh[1], h)); y > t; y--)
                    if (!level.getBlockState(p.set(x, y, z)).isAir()) level.setBlock(p, air, FLAGS);
                BlockState exposed = level.getBlockState(p.set(x, t, z));
                boolean inside = held(l, x, z);
                if (!inside && h - t <= 3 && (exposed.is(BlockTags.DIRT) || exposed.is(Blocks.GRASS_BLOCK)) && (surface.is(Blocks.GRASS_BLOCK) || surface.is(Blocks.PODZOL)))
                    level.setBlock(p, surface.is(Blocks.PODZOL) ? Blocks.PODZOL.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState(), FLAGS);
                else if (!inside && surface.is(Blocks.SNOW_BLOCK) && h - t <= 2) level.setBlock(p, surface, FLAGS);
                if (!inside && hash(x, z, 31) > 0.93 && t + 1 <= top)
                    level.setBlock(p.set(x, t + 1, z), hash(x, z, 32) > 0 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.MOSSY_COBBLESTONE.defaultBlockState(), FLAGS);
                else if (!inside && level.getBlockState(p.set(x, t, z)).is(Blocks.GRASS_BLOCK) && hash(x, z, 33) > 0.55 && t + 1 <= top)
                    level.setBlock(p.set(x, t + 1, z), Blocks.SHORT_GRASS.defaultBlockState(), FLAGS);
            }
    }

    /** A foundation block of an uneven course: stone bricks with mossy and cracked ones, cobblestone patches. */
    static BlockState course(int x, int y, int z) {
        double n = hash(x * 3 + z, y, 41);
        if (n > 0.7) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        if (n > 0.5) return Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
        if (n < -0.75) return Blocks.COBBLESTONE.defaultBlockState();
        if (Math.floorMod(y + (int) (2 * noise(x, z, 9, 42)), 5) == 0) return Blocks.POLISHED_ANDESITE.defaultBlockState();
        return Blocks.STONE_BRICKS.defaultBlockState();
    }

    /**
     * The foundations of the units on their downhill side: under every column of a unit whose lowest block stands above the
     * ground, a footing down to the ground when the column is on the outline of what the unit holds, under a machine, or on a
     * pier of the grid (every 5 blocks); open undercroft between. Their heights follow the ground line, block for block.
     */
    static void foundations(LevelAccessor level, HillPlantLayout l, BoundingBox in, int top, int bottom) {
        Map<Long, Integer> low = new HashMap<>();
        Set<Long> machineCols = new HashSet<>();
        for (long k : occupied(l)) low.merge(colOf(k), BlockPos.getY(k), Math::min);
        for (long k : machineCells(l)) {
            low.merge(colOf(k), BlockPos.getY(k), Math::min);
            machineCols.add(colOf(k));
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (var e : low.entrySet()) {
            int x = BlockPos.getX(e.getKey()), z = BlockPos.getZ(e.getKey());
            if (x < in.minX() || x > in.maxX() || z < in.minZ() || z > in.maxZ()) continue;
            int lo = e.getValue();
            int g = natural(level, x, z, lo - 1, bottom)[0];
            if (g >= lo - 1 || g < bottom) continue;
            boolean edge = false;
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                if (!low.containsKey(BlockPos.asLong(x + o[0], 0, z + o[1]))) edge = true;
            boolean pier = Math.floorMod(x, 5) == 0 && Math.floorMod(z, 5) == 0;
            if (!edge && !pier && !machineCols.contains(e.getKey())) continue;
            for (int y = g + 1; y < lo; y++) {
                BlockState s = level.getBlockState(p.set(x, y, z));
                if (!s.isAir() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS)) continue;
                level.setBlock(p, course(x, y, z), FLAGS);
            }
        }
    }

    static long colOf(long k) { return BlockPos.asLong(BlockPos.getX(k), 0, BlockPos.getZ(k)); }

    /** What trees and plants put down (RefineryGroundPiece's list). */
    static boolean vegetation(BlockState s) { return com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.vegetation(s); }

    /**
     * Clears the vegetation where the earth was disturbed (the units, their cut slopes, the road, the pipe runs) and the leaves
     * left hanging there or over the next columns (no log holds them up), never further.
     */
    static void purge(LevelAccessor level, HillPlantLayout l, HillPlantRoutes routes, BoundingBox work, int bottom) {
        Set<Long> keepOwn = occupied(l);
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int[] bb = l.bounds(HillPlantLayout.MARGIN);
        com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.scan(level, Math.max(work.minX(), bb[0]), Math.min(work.maxX(), bb[2]),
                Math.max(work.minZ(), bb[1]), Math.min(work.maxZ(), bb[3]), bottom, work.maxY(), HillPlantGround::vegetation, (p, st) -> {
                    int x = p.getX(), z = p.getZ();
                    if (keepOwn.contains(p.asLong())) return;
                    boolean disturbed = within(l, x, z, 1) || near(routes, x, z, 1);
                    if (!disturbed) {
                        // round them: only the leaves the cut left hanging (no log holds them up), natural trees stay
                        if (!st.is(BlockTags.LEAVES) || !(within(l, x, z, CUT_REACH) || near(routes, x, z, 5))) return;
                        if (logNear(level, x, p.getY(), z, q)) return;
                    }
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
                });
    }

    /** A column within `d` of what a unit holds. */
    static boolean within(HillPlantLayout l, int x, int z, int d) {
        Reach r = reach(l);
        if (x < r.x0 || z < r.z0 || x >= r.x0 + r.w || z >= r.z0 + r.d) return false;
        for (int[] dd : r.dist) if (dd[(x - r.x0) + (z - r.z0) * r.w] <= d) return true;
        return false;
    }

    private static boolean near(HillPlantRoutes r, int x, int z, int reach) {
        if (r == null) return false;
        for (int dx = -reach; dx <= reach; dx++)
            for (int dz = -reach; dz <= reach; dz++)
                if (r.road.containsKey(BlockPos.asLong(x + dx, 0, z + dz))) return true;
        return false;
    }

    private static boolean logNear(LevelAccessor level, int x, int y, int z, BlockPos.MutableBlockPos q) {
        for (int dx = -6; dx <= 6; dx++)
            for (int dz = -6; dz <= 6; dz++) {
                if (!level.hasChunk((x + dx) >> 4, (z + dz) >> 4)) return true;     // beyond the region: leave it
                for (int dy = -6; dy <= 3; dy++)
                    if (level.getBlockState(q.set(x + dx, y + dy, z + dz)).is(BlockTags.LOGS)) return true;
            }
        return false;
    }
}
