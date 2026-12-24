package com.jambonbeurre78.mdg.hillplant;

import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Puts the machine units of the design on a real mountainside, as if the station had been built into the flank: every unit
 * stands at the ground of its own spot (its floor at a low percentile of the natural heights under it: its uphill side cut
 * into the slope, its downhill side on piers), moved a little from its design place (along and across the slope) to where
 * the ground suits it best, never overlapping another unit, the high unit (boiler house and chimney) favouring high ground.
 * A beam search over the units foot first, on a coarse scan of the terrain (GRID blocks, sampled lazily). Null when a unit
 * finds no spot within the limits (too much rock to cut, too tall piers, water).
 */
public final class HillPlantSolver {
    private HillPlantSolver() {}

    /** Scan step and the shifts tried round a unit's design place (the station reaches no further than 8 chunks). */
    static final int GRID = 24, SHIFT_X = 12, SHIFT_Z = 20, STEP = 4, GAP = 3, BEAM = 6;
    /** Most rock cut behind a unit and tallest pier under it (blocks), at a sample. */
    public static final int MAX_CUT = 26, MAX_PIER = 24;
    /** The quick look: the most a unit's corners and middle may differ (steeper than that, the cut or the piers are too tall). */
    static final int QUICK_SPAN = 48;
    /** Farthest a unit's box may reach from the reference column (8 chunks less the margin and the reference's own offset). */
    static final int REACH = 104 - HillPlantLayout.MARGIN;

    private record Partial(double cost, int[] place) {}

    public static HillPlantLayout solve(HillPlantStructure.Terrain t, int cx, int cz, Rotation rot) { return solve(t, cx, cz, rot, false); }

    /** force: a spot the world generation would refuse (the spawn command's `here`): the limits and the water ignored. */
    public static HillPlantLayout solve(HillPlantStructure.Terrain t, int cx, int cz, Rotation rot, boolean force) {
        HillPlantData data = HillPlantData.get();
        if (data.units.isEmpty()) return null;
        HillPlantLayout frame = new HillPlantLayout(cx, cz, rot, new int[0]);
        Map<Long, Integer> heights = new HashMap<>();
        java.util.function.IntBinaryOperator h = (dx, dz) -> heights.computeIfAbsent(((long) dx << 32) ^ (dz & 0xffffffffL), k -> {
            var w = frame.world(dx, 0, dz);
            return t.top(w.getX(), w.getZ());
        });
        int n = data.units.size();
        // the quick look first (most mountainsides end here): every unit at its design place, its corners and middle
        if (!force)
            for (HillPlantData.Unit unit : data.units) {
                int[] b = unit.box();
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int[] q : new int[][]{{b[0], b[1]}, {b[2], b[1]}, {b[0], b[3]}, {b[2], b[3]}, {(b[0] + b[2]) / 2, (b[1] + b[3]) / 2}}) {
                    int v = h.applyAsInt(q[0], q[1]);
                    lo = Math.min(lo, v);
                    hi = Math.max(hi, v);
                }
                if (hi - lo > QUICK_SPAN) return null;
            }
        List<Partial> beam = List.of(new Partial(0, new int[0]));
        for (int u = 0; u < n; u++) {
            HillPlantData.Unit unit = data.units.get(u);
            List<Partial> next = new ArrayList<>();
            for (Partial p : beam) {
                // up the slope as a chain: a unit moves with the one below it (no room left for the next one otherwise)
                int psz = p.place.length == 0 ? 0 : p.place[p.place.length - 2];
                for (int sx = -SHIFT_X; sx <= SHIFT_X; sx += STEP)
                    for (int sz = psz - SHIFT_Z + 4; sz <= psz + 8; sz += STEP) {
                        int[] b = {unit.box()[0] + sx, unit.box()[1] + sz, unit.box()[2] + sx, unit.box()[3] + sz};
                        if (Math.max(Math.abs(b[0] - HillPlantLayout.REF_X), Math.abs(b[2] - HillPlantLayout.REF_X)) > REACH
                                || Math.max(Math.abs(b[1] - HillPlantLayout.REF_Z), Math.abs(b[3] - HillPlantLayout.REF_Z)) > REACH) continue;
                        if (overlaps(data, p.place, b)) continue;
                        double[] e = evaluate(h, b, unit, force);
                        if (e == null) continue;
                        int[] pl = Arrays.copyOf(p.place, p.place.length + 3);
                        pl[pl.length - 3] = sx;
                        pl[pl.length - 2] = sz;
                        pl[pl.length - 1] = (int) e[1];
                        next.add(new Partial(p.cost + e[0] + 0.02 * (Math.abs(sx) + Math.abs(sz)), pl));
                    }
            }
            if (next.isEmpty()) return null;
            next.sort(java.util.Comparator.comparingDouble(Partial::cost));
            // the best of each height up the slope (a beam of near twins would leave the next unit no room)
            List<Partial> keep = new ArrayList<>();
            java.util.Set<Integer> zs = new java.util.HashSet<>();
            for (Partial q : next) {
                if (!zs.add(q.place[q.place.length - 2])) continue;
                keep.add(q);
                if (keep.size() >= BEAM) break;
            }
            beam = keep;
        }
        int[] best = beam.get(0).place;
        HillPlantLayout l = new HillPlantLayout(cx, cz, rot, best);
        // nothing on water (the corners and the middle of every unit)
        for (int u = 0; u < n && !force; u++) {
            int[] b = l.box(u, 0);
            if (t.wet(b[0], b[1]) || t.wet(b[2], b[3]) || t.wet(b[0], b[3]) || t.wet(b[2], b[1]) || t.wet((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)) return null;
        }
        return l;
    }

    private static boolean overlaps(HillPlantData data, int[] place, int[] b) {
        for (int v = 0; v < place.length / 3; v++) {
            int[] o = data.units.get(v).box();
            int ox0 = o[0] + place[3 * v], oz0 = o[1] + place[3 * v + 1], ox1 = o[2] + place[3 * v], oz1 = o[3] + place[3 * v + 1];
            if (b[0] <= ox1 + GAP && b[2] >= ox0 - GAP && b[1] <= oz1 + GAP && b[3] >= oz0 - GAP) return true;
        }
        return false;
    }

    /** {cost, floor} of a unit on box b (design columns), or null beyond the limits. */
    private static double[] evaluate(java.util.function.IntBinaryOperator h, int[] b, HillPlantData.Unit unit, boolean force) {
        List<Integer> hs = new ArrayList<>();
        // the scan's own points inside the box (shared by every shift tried: the terrain is sampled once a point), the half-grid
        // points too for a small unit
        int step = Math.min(b[2] - b[0], b[3] - b[1]) < 2 * GRID ? GRID / 2 : GRID;
        int x0 = Math.floorDiv(b[0] + step - 1, step) * step, z0 = Math.floorDiv(b[1] + step - 1, step) * step;
        for (int x = x0; x <= b[2]; x += step)
            for (int z = z0; z <= b[3]; z += step)
                hs.add(h.applyAsInt(x, z));
        if (hs.isEmpty()) hs.add(h.applyAsInt((b[0] + b[2]) / 2, (b[1] + b[3]) / 2));
        int[] s = hs.stream().mapToInt(Integer::intValue).sorted().toArray();
        int floor = s[(int) Math.floor(s.length * 0.45)];
        double cut = 0, pier = 0;
        for (int v : s) {
            if (!force && (v - floor > MAX_CUT || floor - v > MAX_PIER)) return null;
            cut += Math.max(0, v - floor);
            pier += Math.max(0, floor - v);
        }
        double cost = (cut + 0.7 * pier) / s.length;
        if (unit.high()) cost -= 0.05 * floor;          // the boiler house and its chimney on high ground
        return new double[]{cost, floor};
    }
}
