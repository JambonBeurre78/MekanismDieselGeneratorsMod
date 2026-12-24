package com.jambonbeurre78.mdg.hv;

import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Plans a generated HV line between two substation yards: identical large or extra-large pylons from one yard to the other
 * along a mostly straight path with gentle bends, each pylon on the ground below it, none on water, spans within the wire
 * limit (shorter on slopes). Pure (a random source and a terrain), so it is the same for the same seed and can be tested on
 * made-up terrain. Which yards to join is HvNetwork's business.
 */
public final class HvPlanner {
    private HvPlanner() {}

    public interface Terrain {
        /** Y of the first free block above the ground (where a pylon's y 0 stands). */
        int surface(int x, int z);

        boolean water(int x, int z);
    }

    public enum Type {
        SMALL(HvTemplate.SMALL, HvTemplate.SMALL, 22), MEDIUM(HvTemplate.MEDIUM, HvTemplate.MEDIUM, 32),
        LARGE(HvTemplate.LARGE, HvTemplate.LARGE_CORNER, 38), XL(HvTemplate.XL, HvTemplate.XL_CORNER, 54);   // spacing: kit use only, generated lines go the full span

        public final String template, corner;
        public final int spacing;

        Type(String template, String corner, int spacing) {
            this.template = template;
            this.corner = corner;
            this.spacing = spacing;
        }
    }

    public record Spot(int x, int y, int z) {}

    /**
     * towers in order from the start; heading = the way the line leaves its first yard; facing = the way each pylon is
     * turned (along its run, or across the bisector for a corner pylon); yard / yardStart = the step-down transformer's
     * origin at the end / the start of the line, or null.
     */
    /** The pylon of another line a line ends on (a tap into it where they would cross): placed by that line. */
    public record Junction(Spot at, Direction facing, String template) {}

    public record Plan(Type type, Direction heading, List<Spot> towers, @Nullable Spot yard, @Nullable Spot yardStart, List<Direction> facing, List<Boolean> corner,
                       @Nullable Direction startPylon, @Nullable Junction end) {
        public Plan {
            if (facing == null) facing = java.util.Collections.nCopies(towers.size(), heading);
            if (corner == null) corner = java.util.Collections.nCopies(towers.size(), false);
        }

        public Plan(Type type, Direction heading, List<Spot> towers, @Nullable Spot yard, @Nullable Spot yardStart) { this(type, heading, towers, yard, yardStart, null, null, null, null); }

        public Plan(Type type, Direction heading, List<Spot> towers, @Nullable Spot yard, @Nullable Spot yardStart, List<Direction> facing, List<Boolean> corner) {
            this(type, heading, towers, yard, yardStart, facing, corner, null, null);
        }

        /** startPylon: yardStart is not a yard but a pylon of a structure (a power station's switchyard pylon, turned that way),
         *  placed by that structure: the line only strings its first span to it. */
        public Plan withStartPylon(Direction d) { return new Plan(type, heading, towers, yard, yardStart, facing, corner, d, end); }

        public Plan(Type type, Direction heading, List<Spot> towers, @Nullable Spot yard) { this(type, heading, towers, yard, null); }

        /** The template of pylon i (a corner pylon at a bend). */
        public String template(int i) { return corner.get(i) ? type.corner : type.template; }

        /** yard at the start, the pylons, yard at the end: the pieces of a line in order. */
        public List<Spot> nodes() {
            List<Spot> l = new ArrayList<>();
            if (yardStart != null) l.add(yardStart);
            l.addAll(towers);
            if (yard != null) l.add(yard);
            else if (end != null) l.add(end.at());
            return l;
        }
    }

    /** A run of consecutive nodes written by one structure start (the anchor node's chunk): every node within SEG_REACH of it. */
    public record Segment(int from, int to, int anchor) {}

    /** How far from its anchor a segment's nodes may stand (a structure only reaches 8 chunks round its start; a pylon's piece reaches half a span
     *  and the cleared corridor beyond it). */
    public static final int SEG_REACH = 64;

    /** Cuts a plan into segments, as long as they can be: contiguous, every node within SEG_REACH (Chebyshev) of the segment's anchor. */
    public static List<Segment> segments(Plan plan) {
        List<Spot> n = plan.nodes();
        List<Segment> out = new ArrayList<>();
        int i = 0;
        while (i < n.size()) {
            int best = i, bestAnchor = i;
            for (int j = i; j < n.size(); j++) {
                int found = -1, bestD = Integer.MAX_VALUE;
                for (int a = i; a <= j; a++) {
                    int d = 0;
                    for (int k = i; k <= j; k++) d = Math.max(d, Math.max(Math.abs(n.get(k).x() - n.get(a).x()), Math.abs(n.get(k).z() - n.get(a).z())));
                    if (d <= SEG_REACH && d < bestD) { bestD = d; found = a; }
                }
                if (found < 0) break;
                best = j;
                bestAnchor = found;
            }
            out.add(new Segment(i, best, bestAnchor));
            i = best + 1;
        }
        return out;
    }

    /** Half-width of the footprint tested for water and slope (an extra-large tower stands on 9 x 9). */
    private static final int FOOT = 3, FOOT_XL = 5;
    /** Distance from a yard's origin to the first pylon. */
    public static final int YARD_GAP = 20;
    /** Steepest ground a pylon may stand on: highest minus lowest surface under its footprint, per half-width of the foot. */
    public static final int FOOT_SLOPE = 3;
    /** A span may not cross a ridge standing more than this above its lower end (the wires hang from the crossarms, about this high). */
    public static final int RIDGE = 16;
    public static boolean dry(Terrain t, int x, int z, int r) {
        for (int dx = -r; dx <= r; dx += r) for (int dz = -r; dz <= r; dz += r) if (t.water(x + dx, z + dz)) return false;
        return true;
    }

    /** The pylon's footprint is level enough: corners and edge middles within FOOT_SLOPE per block of half-width. */
    public static boolean level(Terrain t, int x, int z, int r) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx = -r; dx <= r; dx += r) for (int dz = -r; dz <= r; dz += r) {
            int y = t.surface(x + dx, z + dz);
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        return hi - lo <= FOOT_SLOPE * r;
    }

    /** A yard at (x, z): dry, within 2 blocks of level over its fence; its origin is the highest ground. */
    @Nullable
    public static Spot yardAt(Terrain t, int x, int z) {
        if (!dry(t, x, z, 6)) return null;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx = -6; dx <= 6; dx += 6) for (int dz = -6; dz <= 6; dz += 6) {
            lo = Math.min(lo, t.surface(x + dx, z + dz));
            hi = Math.max(hi, t.surface(x + dx, z + dz));
        }
        return hi - lo <= 2 ? new Spot(x, hi, z) : null;
    }

    /** Offsets tried round a wanted yard spot, nearest first. */
    private static final int[][] NEAR = nearOffsets();

    private static int[][] nearOffsets() {
        List<int[]> l = new ArrayList<>();
        for (int dx = -16; dx <= 16; dx += 8) for (int dz = -16; dz <= 16; dz += 8) l.add(new int[]{dx, dz});
        l.sort(java.util.Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        return l.toArray(new int[0][]);
    }

    /** A yard as near as possible to (x, z), or null. */
    @Nullable
    public static Spot yardNear(Terrain t, int x, int z) {
        for (int[] o : NEAR) {
            Spot s = yardAt(t, x + o[0], z + o[1]);
            if (s != null) return s;
        }
        return null;
    }

    /** A yard near (x, z), looking further and further round when the spot itself is water or a slope (substations of the grid). */
    @Nullable
    public static Spot yardNearWide(Terrain t, int x, int z) {
        Spot s = yardNear(t, x, z);
        if (s != null) return s;
        for (int r = 40; r <= 200; r += 20) for (int k = 0; k < 12; k++) {
            double a = k * Math.PI / 6 + r;
            s = yardAt(t, x + (int) Math.round(r * Math.cos(a)), z + (int) Math.round(r * Math.sin(a)));
            if (s != null) return s;
        }
        return null;
    }

    /** Can the wire go from one pylon to the next: not too steep, within the wire length with the height difference, over no ridge. */
    public static boolean spanOk(Terrain t, int xa, int za, int xb, int zb, int span) {
        int ya = t.surface(xa, za), yb = t.surface(xb, zb);
        double run = Math.hypot(xb - xa, zb - za), dy = Math.abs(ya - yb);
        if (dy > 14 || Math.sqrt(run * run + dy * dy) > span - 3 || run < 8) return false;
        int low = Math.min(ya, yb);
        for (int i = 1; i < 4; i++) {
            if (t.surface(xa + (xb - xa) * i / 4, za + (zb - za) * i / 4) > low + RIDGE) return false;
        }
        return true;
    }

    /** A terrain that remembers what it was asked (planning asks the same corners again and again). */
    private static final class Cached implements Terrain {
        private final Terrain t;
        private final java.util.Map<Long, Integer> surf = new java.util.HashMap<>();
        private final java.util.Map<Long, Boolean> wet = new java.util.HashMap<>();

        Cached(Terrain t) { this.t = t; }

        int calls;

        public int surface(int x, int z) { return surf.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x, z), k -> { count(); return t.surface(x, z); }); }

        public boolean water(int x, int z) { return wet.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(x, z), k -> { count(); return t.water(x, z); }); }

        private void count() {
            if (++calls > BUDGET) throw new OverBudget();
        }
    }

    /** Most distinct ground samples one line may cost: past it the line is dropped (a stall of world generation is worse than a missing line). */
    private static final int BUDGET = 40000;

    private static final class OverBudget extends RuntimeException {
        OverBudget() { super(null, null, false, false); }
    }

    public static Terrain cached(Terrain t) { return t instanceof Cached ? t : new Cached(t); }

    /** Fewest pylons of a generated line: shorter ones are dropped, never left as fragments. */
    public static final int MIN_TOWERS = 30;
    private static final int CELL = 96, BAND = 672;
    /** Tower spacing is kept, then shortened to these shares of it where the ground between is too steep (mountains). */
    private static final double[] SHORTEN = {1.0, 0.75, 0.55, 0.4};
    /** Bearing changes tried, in degrees, to go round a lake or a cliff. */
    private static final int[] DEVIATE = {0, 8, -8, 16, -16, 24, -24, 32, -32, 45, -45, 60, -60, 80, -80};

    /** Lowest conductors of a pylon above its origin and how far across the line the outer ones hang; the yard's bushings. */
    static final int WIRE_Y = 27, WIRE_ACROSS = 12, YARD_WIRE_Y = 6;
    /** Least room between a wire (with its sag, span / 20 as drawn) and the ground under it. */
    public static final int CLEARANCE = 0;
    /** A bend sharper than this (degrees) takes an angle tower; a gentler one stays on a straight pylon. */
    public static final int CORNER_TURN = 35;
    /** Room kept between a rerouted line and the lines it gives way to (away from its own yards). */
    public static final int KEEP = 60;

    /** Stretches a line may not take: across or too close to other lines (a line rerouted round the lines before it). */
    public interface Avoid {
        boolean blocks(double ax, double az, double bx, double bz);

        /** Rows of the coarse grid behind the start the way may use (a station's line leaving its site backwards). */
        default int back() { return 0; }
    }

    private static Direction axisOf(double dx, double dz) {
        return Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Direction.EAST : Direction.WEST) : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
    }

    private static double ptSeg(double px, double pz, double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l2));
        return Math.hypot(px - (ax + t * dx), pz - (az + t * dz));
    }

    private static boolean segX(double ax, double az, double bx, double bz, double cx, double cz, double dx, double dz) {
        double d1 = Math.signum((dx - cx) * (az - cz) - (dz - cz) * (ax - cx)), d2 = Math.signum((dx - cx) * (bz - cz) - (dz - cz) * (bx - cx));
        double d3 = Math.signum((bx - ax) * (cz - az) - (bz - az) * (cx - ax)), d4 = Math.signum((bx - ax) * (dz - az) - (bz - az) * (dx - ax));
        return d1 * d2 < 0 && d3 * d4 < 0;
    }

    /** Avoid the given lines: never cross one, keep KEEP blocks from them except near the own yards (a shared substation). */
    public static Avoid avoiding(List<Plan> others, Spot from, Spot to) {
        List<double[]> spans = new ArrayList<>();
        for (Plan p : others) {
            List<Spot> n = p.nodes();
            for (int i = 1; i < n.size(); i++) spans.add(new double[]{n.get(i - 1).x(), n.get(i - 1).z(), n.get(i).x(), n.get(i).z()});
        }
        return (ax, az, bx, bz) -> {
            double mx = (ax + bx) / 2, mz = (az + bz) / 2;
            boolean nearYard = Math.min(Math.hypot(mx - from.x(), mz - from.z()), Math.hypot(mx - to.x(), mz - to.z())) < 160;
            for (double[] s : spans) {
                if (Math.max(ax, bx) + KEEP < Math.min(s[0], s[2]) || Math.min(ax, bx) - KEEP > Math.max(s[0], s[2])
                        || Math.max(az, bz) + KEEP < Math.min(s[1], s[3]) || Math.min(az, bz) - KEEP > Math.max(s[1], s[3])) continue;
                if (segX(ax, az, bx, bz, s[0], s[1], s[2], s[3])) return true;
                if (nearYard) continue;
                double d = Math.min(Math.min(ptSeg(ax, az, s[0], s[1], s[2], s[3]), ptSeg(bx, bz, s[0], s[1], s[2], s[3])),
                        Math.min(ptSeg(s[0], s[1], ax, az, bx, bz), ptSeg(s[2], s[3], ax, az, bx, bz)));
                if (d < KEEP) return true;
            }
            return false;
        };
    }

    /** Both: a stretch either refuses is refused (null = none). */
    @Nullable
    public static Avoid either(@Nullable Avoid a, @Nullable Avoid b) {
        if (a == null) return b;
        if (b == null) return a;
        return new Avoid() {
            public boolean blocks(double ax, double az, double bx, double bz) { return a.blocks(ax, az, bx, bz) || b.blocks(ax, az, bx, bz); }

            public int back() { return Math.max(a.back(), b.back()); }
        };
    }

    /**
     * Keep out of a structure's footprint {minX, minZ, maxX, maxZ} (grown by `margin`): a power station's line never crosses
     * its own site. Only the way out from its pylon `from` (which stands inside the footprint) is allowed in there: points
     * no further from the pylon than the pylon is from the footprint's nearest edge (plus the margin and a little).
     */
    public static Avoid keepOut(int[] box, Spot from, int margin) {
        int x0 = box[0] - margin, z0 = box[1] - margin, x1 = box[2] + margin, z1 = box[3] + margin;
        double edge = Math.min(Math.min(from.x() - x0, x1 - from.x()), Math.min(from.z() - z0, z1 - from.z()));
        double free = Math.max(0, edge) + 4;
        int back = (int) Math.ceil(Math.max(x1 - x0, z1 - z0) / (double) CELL) + 2;
        return new Avoid() {
            public boolean blocks(double ax, double az, double bx, double bz) {
                if (Math.max(ax, bx) < x0 || Math.min(ax, bx) > x1 || Math.max(az, bz) < z0 || Math.min(az, bz) > z1) return false;
                double len = Math.hypot(bx - ax, bz - az);
                int n = Math.max(1, (int) Math.ceil(len / 2));
                for (int i = 0; i <= n; i++) {
                    double x = ax + (bx - ax) * i / n, z = az + (bz - az) * i / n;
                    if (x < x0 || x > x1 || z < z0 || z > z1) continue;
                    if (Math.hypot(x - from.x(), z - from.z()) > free) return true;
                }
                return false;
            }

            public int back() { return back; }
        };
    }

    private static boolean walkable(Terrain t, double ax, double az, double bx, double bz) {
        double len = Math.hypot(bx - ax, bz - az);
        int n = Math.max(1, (int) Math.ceil(len / 24));
        int prev = t.surface((int) Math.round(ax), (int) Math.round(az));
        for (int i = 1; i <= n; i++) {
            int x = (int) Math.round(ax + (bx - ax) * i / n), z = (int) Math.round(az + (bz - az) * i / n);
            if (t.water(x, z)) return false;
            int y = t.surface(x, z);
            if (Math.abs(y - prev) > 8) return false;
            prev = y;
        }
        return true;
    }

    /**
     * Where the line goes: A* on a coarse grid laid along the straight way (cells of 96 blocks, 672 either side, water and
     * cliffs forbidden, slopes costly, the stretches `avoid` refuses forbidden), then straightened (a corner is dropped when
     * the way past it is clear). Null when there is no way (a sea across). The last point is the far yard.
     */
    @Nullable
    static List<double[]> waypoints(Terrain t, Spot from, Spot to, @Nullable Avoid avoid) {
        double len = Math.hypot(to.x() - from.x(), to.z() - from.z());
        double ux = (to.x() - from.x()) / len, uz = (to.z() - from.z()) / len;
        if (walkable(t, from.x(), from.z(), to.x(), to.z()) && (avoid == null || !avoid.blocks(from.x(), from.z(), to.x(), to.z())))
            return new ArrayList<>(List.<double[]>of(new double[]{to.x(), to.z()}));
        int nu = (int) Math.ceil(len / CELL) + 1, nv = 2 * (BAND / CELL) + 1, mid = nv / 2;
        int back = avoid == null ? 0 : avoid.back();       // rows behind the start (row = cu + back)
        int rows = nu + back;
        double[] g = new double[rows * nv];
        java.util.Arrays.fill(g, Double.MAX_VALUE);
        int[] came = new int[rows * nv], sy = new int[rows * nv];
        java.util.Arrays.fill(came, -1);
        byte[] state = new byte[rows * nv];                          // 0 not looked at, 1 open ground, 2 water
        java.util.PriorityQueue<double[]> open = new java.util.PriorityQueue<>(java.util.Comparator.<double[]>comparingDouble(o -> o[0]).thenComparingDouble(o -> o[1]));
        int start = back * nv + mid, goal = -1, visited = 0, wetN = 0, steepN = 0;
        g[start] = 0;
        open.add(new double[]{len, start});
        boolean[] done = new boolean[rows * nv];
        while (!open.isEmpty()) {
            int c = (int) open.poll()[1];
            if (done[c]) continue;
            done[c] = true;
            visited++;
            int cu = c / nv - back, cv = c % nv;
            if (cu >= nu - 2 && Math.abs(cv - mid) <= 2) { goal = c; break; }
            double cx = from.x() + (cu * CELL) * ux - (cv - mid) * CELL * uz, cz = from.z() + (cu * CELL) * uz + (cv - mid) * CELL * ux;
            for (int du = -1; du <= 1; du++) for (int dv = -1; dv <= 1; dv++) {
                int nu2 = cu + du, nv2 = cv + dv;
                if ((du == 0 && dv == 0) || nu2 < -back || nu2 >= nu || nv2 < 0 || nv2 >= nv) continue;
                int n = (nu2 + back) * nv + nv2;
                if (done[n]) continue;
                double nx = from.x() + (nu2 * CELL) * ux - (nv2 - mid) * CELL * uz, nz = from.z() + (nu2 * CELL) * uz + (nv2 - mid) * CELL * ux;
                if (state[n] == 0) {
                    int x = (int) Math.round(nx), z = (int) Math.round(nz);
                    state[n] = (byte) (t.water(x, z) ? 2 : 1);
                    if (state[n] == 2) wetN++;
                    sy[n] = t.surface(x, z);
                }
                if (state[n] != 1) continue;
                if (state[c] == 0) { state[c] = 1; sy[c] = from.y(); }
                int dy = Math.abs(sy[n] - sy[c]);
                // a station's line (back > 0) leaves its terrace on a hillside: near its start the way may climb or drop
                // more (the pylons find their own spans, route0), further on a cliff is a cliff
                int cliff = back > 0 && Math.max(Math.abs(cu), Math.abs(nu2)) <= back && Math.abs(nv2 - mid) <= back ? 56 : 20;
                if (dy > cliff) { steepN++; continue; }
                if (avoid != null && avoid.blocks(cx, cz, nx, nz)) continue;
                double cost = g[c] + Math.hypot(du * CELL, dv * CELL) * (1 + 0.08 * dy);
                if (cost < g[n]) {
                    g[n] = cost;
                    came[n] = c;
                    open.add(new double[]{cost + Math.hypot((nu - 1 - nu2) * CELL, (mid - nv2) * CELL), n});
                }
            }
        }
        if (goal < 0 || came[goal] < 0) { ENCLOSED.set(visited < 40 ? 1 : -1); why = "A* visited " + visited + "/" + rows * nv + " water " + wetN + " steep " + steepN; return null; }
        List<double[]> path = new ArrayList<>();
        for (int c = goal; c != -1; c = came[c]) {
            int cu = c / nv - back, cv = c % nv;
            path.add(0, c == goal ? new double[]{to.x(), to.z()} : new double[]{from.x() + (cu * CELL) * ux - (cv - mid) * CELL * uz, from.z() + (cu * CELL) * uz + (cv - mid) * CELL * ux});
        }
        List<double[]> out = new ArrayList<>();
        int i = 0;
        while (i < path.size() - 1) {
            int j = path.size() - 1;
            while (j > i + 1 && (j - i > 14 || !walkable(t, path.get(i)[0], path.get(i)[1], path.get(j)[0], path.get(j)[1])
                    || (avoid != null && avoid.blocks(path.get(i)[0], path.get(i)[1], path.get(j)[0], path.get(j)[1])))) j--;
            out.add(path.get(j));
            i = j;
        }
        return out;
    }

    /**
     * The wires of a span stay clear of the ground: the lowest conductors (centre and both sides) with their sag (span / 20,
     * as drawn) sampled along the span, CLEARANCE blocks at least above the surface. ha / hb = wire heights over the origins.
     */
    public static boolean clear(Terrain t, int xa, int za, int ya, int ha, int xb, int zb, int yb, int hb, int across) {
        double run = Math.hypot(xb - xa, zb - za);
        double sag = Math.hypot(run, (yb + hb) - (ya + ha)) / 20;
        double ux = (xb - xa) / Math.max(run, 1), uz = (zb - za) / Math.max(run, 1);
        int nPts = Math.max(3, (int) (run / 3));
        for (int i = 1; i < nPts; i++) {
            double f = i / (double) nPts;
            double y = ya + ha + ((yb + hb) - (ya + ha)) * f - 4 * sag * f * (1 - f);
            double x = xa + (xb - xa) * f, z = za + (zb - za) * f;
            if (t.surface((int) Math.floor(x), (int) Math.floor(z)) > y - CLEARANCE) return false;
            if (i % 3 == 0 && across > 0)
                for (int s = -1; s <= 1; s += 2)
                    if (t.surface((int) Math.floor(x - uz * across * s), (int) Math.floor(z + ux * across * s)) > y - CLEARANCE) return false;
        }
        return true;
    }

    /** A span between two nodes (wire heights ha, hb): within the wire, not too steep, the wires clear of the ground. */
    private static boolean spanGood(Terrain t, int xa, int za, int ya, int ha, int xb, int zb, int yb, int hb, int span) {
        double run = Math.hypot(xb - xa, zb - za), dy = Math.abs(ya - yb);
        if (dy > 14 || Math.sqrt(run * run + dy * dy) > span - 3 || run < 8) return false;
        if (t.surface((xa + xb) / 2, (za + zb) / 2) > Math.min(ya, yb) + RIDGE) return false;      // beta.59's ridge test, kept as it was
        return clear(t, xa, za, ya, ha, xb, zb, yb, hb, WIRE_ACROSS);
    }

    @Nullable
    public static Plan route(RandomSource rnd, Terrain terrain, Spot from, Spot to, Type type, int maxSpan, int maxSpanXl) {
        return route(rnd, terrain, from, to, type, maxSpan, maxSpanXl, null, null);
    }

    @Nullable
    public static Plan route(RandomSource rnd, Terrain terrain, Spot from, Spot to, Type type, int maxSpan, int maxSpanXl, @Nullable Direction fromPylon) {
        return route(rnd, terrain, from, to, type, maxSpan, maxSpanXl, fromPylon, null);
    }

    /**
     * The line from the yard `from` (or a station's pylon turned `fromPylon`) to the yard `to`: pylons a full span apart
     * (the longest the wires allow), each step aiming at the next corner of the way (waypoints) with a slow wobble (gentle
     * bends), turning away up to 80 degrees to go round what the coarse way missed, shorter steps on steep ground or where
     * the wires would touch the ground; every stretch refused by `avoid` is left. Null when no way is found or the line
     * would have fewer than MIN_TOWERS pylons. The pylons are then turned (orient).
     */
    @Nullable
    public static Plan route(RandomSource rnd, Terrain terrain, Spot from, Spot to, Type type, int maxSpan, int maxSpanXl, @Nullable Direction fromPylon, @Nullable Avoid avoid) {
        Terrain c = cached(terrain);
        ENCLOSED.set(0);
        try {
            return route0(rnd, c, from, to, type, maxSpan, maxSpanXl, fromPylon != null, avoid);
        } catch (OverBudget e) {
            why = "over budget";
            return null;
        } finally {
            samples = c instanceof Cached k ? k.calls : 0;
        }
    }

    /** Ground samples the last route took (debug). */
    public static volatile int samples;

    /** 1 when the last route of this thread got nowhere because the start was boxed in (another yard spot may do). */
    static final ThreadLocal<Integer> ENCLOSED = ThreadLocal.withInitial(() -> 0);

    /** Why the last route failed (debug log). */
    public static volatile String why = "";

    @Nullable
    private static Plan route0(RandomSource rnd, Terrain terrain, Spot from, Spot to, Type type, int maxSpan, int maxSpanXl, boolean fromPylon, @Nullable Avoid avoid) {
        Terrain t = cached(terrain);
        boolean xl = type == Type.XL;
        int span = xl ? maxSpanXl : maxSpan;
        int spacing = Math.max(10, span - 6);
        int endReach = Math.min(spacing, span - 8);
        double total = Math.hypot(to.x() - from.x(), to.z() - from.z());
        if (total < MIN_TOWERS * (spacing * 0.8)) { why = "too short " + (int) total; return null; }
        List<double[]> wps = waypoints(t, from, to, avoid);
        if (wps == null) return null;
        Direction h = axisOf(to.x() - from.x(), to.z() - from.z());
        double cx = from.x(), cz = from.z();
        int lastX = from.x(), lastZ = from.z(), lastY = from.y(), lastH = fromPylon ? WIRE_Y : YARD_WIRE_Y, idx = 0;
        double off = 0, wobble = 0;
        List<Spot> towers = new ArrayList<>();
        while (towers.size() < 400) {
            double dist = Math.hypot(to.x() - cx, to.z() - cz);
            boolean first = towers.isEmpty();
            if (!first && dist <= endReach && spanGood(t, lastX, lastZ, lastY, lastH, to.x(), to.z(), to.y(), YARD_WIRE_Y, span)
                    && (avoid == null || !avoid.blocks(lastX, lastZ, to.x(), to.z()))) break;
            while (idx < wps.size() - 1 && Math.hypot(wps.get(idx)[0] - cx, wps.get(idx)[1] - cz) <= spacing * 0.9) idx++;
            double[] tgt = wps.get(idx);
            double distT = Math.hypot(tgt[0] - cx, tgt[1] - cz);
            double base = Math.toDegrees(Math.atan2(tgt[1] - cz, tgt[0] - cx));
            wobble = Math.max(-8, Math.min(8, wobble + rnd.nextInt(7) - 3));
            off *= 0.6;
            boolean placed = false;
            for (double share : first && !fromPylon ? new double[]{1.0} : SHORTEN) {
                double step = first && !fromPylon ? YARD_GAP : Math.max(10, Math.round(spacing * share));
                if (dist - step < 14) step = Math.max(10, dist - 14);
                for (int dev : DEVIATE) {
                    double a = Math.toRadians(base + wobble * Math.min(1, distT / 200) + off + dev);
                    int x = (int) Math.round(cx + step * Math.cos(a)), z = (int) Math.round(cz + step * Math.sin(a));
                    if (Math.hypot(tgt[0] - x, tgt[1] - z) > distT + step * 0.3) continue;
                    if (t.water(x, z)) continue;
                    int y = t.surface(x, z);
                    if (!spanGood(t, lastX, lastZ, lastY, lastH, x, z, y, WIRE_Y, span)) continue;
                    if (avoid != null && avoid.blocks(lastX, lastZ, x, z)) continue;
                    towers.add(new Spot(x, y, z));
                    cx = x;
                    cz = z;
                    lastX = x;
                    lastZ = z;
                    lastY = y;
                    lastH = WIRE_Y;
                    off = Math.max(-60, Math.min(60, off + dev));
                    placed = true;
                    break;
                }
                if (placed) break;
            }
            if (!placed) { why = "stuck after " + towers.size() + " pylons at " + (int) cx + "," + (int) cz + " going " + (int) tgt[0] + "," + (int) tgt[1]; return null; }
        }
        if (towers.size() < MIN_TOWERS) { why = "only " + towers.size() + " pylons"; return null; }
        Plan p = new Plan(type, h, towers, to, from);
        return orient(p);
    }

    /**
     * Turns the pylons of a plan the logical way: the axis (0/90/180/270) nearest to the bisector of the spans in and out, so
     * the crossarms lie as square to the wires as blocks allow; at a bend sharper than CORNER_TURN an angle tower, whose
     * diagonal arms are turned the nearer way across the bisector.
     */
    public static Plan orient(Plan p) {
        List<Spot> n = p.nodes();
        int first = p.yardStart() != null ? 1 : 0;
        List<Direction> facing = new ArrayList<>();
        List<Boolean> corner = new ArrayList<>();
        for (int k = 0; k < p.towers().size(); k++) {
            int i = k + first;
            Spot s = n.get(i);
            double ix = 0, iz = 0, ox = 0, oz = 0;
            if (i > 0) { ix = s.x() - n.get(i - 1).x(); iz = s.z() - n.get(i - 1).z(); double l = Math.hypot(ix, iz); if (l > 0) { ix /= l; iz /= l; } }
            if (i + 1 < n.size()) { ox = n.get(i + 1).x() - s.x(); oz = n.get(i + 1).z() - s.z(); double l = Math.hypot(ox, oz); if (l > 0) { ox /= l; oz /= l; } }
            double bx = ix + ox, bz = iz + oz;
            double turn = i > 0 && i + 1 < n.size() ? Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, ix * ox + iz * oz)))) : 0;
            boolean sharp = turn > CORNER_TURN;
            corner.add(sharp);
            if (sharp) {
                // arms along (1,-1) turned east, along (1,1) turned south: the one more square to the bisector
                facing.add(Math.abs(bx * 1 + bz * -1) <= Math.abs(bx + bz) ? Direction.EAST : Direction.SOUTH);
            } else {
                facing.add(axisOf(bx, bz));
            }
        }
        return new Plan(p.type(), p.heading(), p.towers(), p.yard(), p.yardStart(), facing, corner, p.startPylon(), p.end());
    }

    /** {min x, min z, max x, max z} of the nodes. */
    public static int[] box(List<Spot> n) {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Spot s : n) {
            b[0] = Math.min(b[0], s.x());
            b[1] = Math.min(b[1], s.z());
            b[2] = Math.max(b[2], s.x());
            b[3] = Math.max(b[3], s.z());
        }
        return b;
    }

    /** Nearest a node of one line may stand to a span of another (a pylon is up to 27 wide, a yard 15). */
    public static final int NEAR_LINE = 24;
    /** Two lines run alongside when spans within PARALLEL_ANGLE degrees of each other and PARALLEL_GAP blocks apart overlap for more than PARALLEL_RUN blocks. */
    public static final int PARALLEL_ANGLE = 15, PARALLEL_GAP = 48, PARALLEL_RUN = 150;

    private static double segDist(double px, double pz, Spot a, Spot b) {
        double dx = b.x() - a.x(), dz = b.z() - a.z(), l2 = dx * dx + dz * dz;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - a.x()) * dx + (pz - a.z()) * dz) / l2));
        return Math.hypot(px - (a.x() + t * dx), pz - (a.z() + t * dz));
    }

    private static boolean crosses(Spot p1, Spot p2, Spot p3, Spot p4) {
        long d1 = orient(p3, p4, p1), d2 = orient(p3, p4, p2), d3 = orient(p1, p2, p3), d4 = orient(p1, p2, p4);
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
    }

    private static long orient(Spot a, Spot b, Spot c) {
        return Long.signum((long) (b.x() - a.x()) * (c.z() - a.z()) - (long) (b.z() - a.z()) * (c.x() - a.x()));
    }

    /**
     * Why two generated lines may not both stand, or null: their wires cross, a pylon or yard of one stands within NEAR_LINE of
     * the other's wires, or they run alongside (spans nearly parallel, close, over a long way). The rules of the network:
     * no crossing at all (whatever the types), no line squeezed against another.
     */
    @Nullable
    public static String conflict(Plan a, Plan b) {
        List<Spot> na = a.nodes(), nb = b.nodes();
        int[] ba = box(na), bb = box(nb);
        int m = PARALLEL_GAP + NEAR_LINE;
        if (ba[0] > bb[2] + m || bb[0] > ba[2] + m || ba[1] > bb[3] + m || bb[1] > ba[3] + m) return null;
        for (int i = 1; i < na.size(); i++)
            for (int j = 1; j < nb.size(); j++)
                if (crosses(na.get(i - 1), na.get(i), nb.get(j - 1), nb.get(j))) return "crossing at " + na.get(i).x() + "," + na.get(i).z();
        // round a substation both lines start from (their yards close together) they may come together
        List<Spot> hubs = new ArrayList<>();
        for (Spot ya : new Spot[]{na.get(0), na.get(na.size() - 1)})
            for (Spot yb : new Spot[]{nb.get(0), nb.get(nb.size() - 1)})
                if (Math.hypot(ya.x() - yb.x(), ya.z() - yb.z()) < 120) hubs.add(ya);
        for (Spot sa : na) for (Spot sb : nb) if (sa.x() == sb.x() && sa.z() == sb.z()) hubs.add(sa);   // a tap: one ends on the other's pylon
        java.util.function.BiPredicate<Double, Double> shared = (x, z) -> {
            for (Spot h : hubs) if (Math.hypot(x - h.x(), z - h.z()) < 200) return true;
            return false;
        };
        for (int pass = 0; pass < 2; pass++) {
            List<Spot> p = pass == 0 ? na : nb, q = pass == 0 ? nb : na;
            for (Spot s : p) {
                if (shared.test((double) s.x(), (double) s.z())) continue;
                for (int j = 1; j < q.size(); j++)
                    if (segDist(s.x(), s.z(), q.get(j - 1), q.get(j)) < NEAR_LINE) return "too near at " + s.x() + "," + s.z();
            }
        }
        double along = 0;
        for (int i = 1; i < na.size(); i++) {
            Spot a0 = na.get(i - 1), a1 = na.get(i);
            double len = Math.hypot(a1.x() - a0.x(), a1.z() - a0.z());
            if (len < 1 || shared.test((a0.x() + a1.x()) / 2.0, (a0.z() + a1.z()) / 2.0)) continue;
            double ux = (a1.x() - a0.x()) / len, uz = (a1.z() - a0.z()) / len, best = 0;
            for (int j = 1; j < nb.size(); j++) {
                Spot b0 = nb.get(j - 1), b1 = nb.get(j);
                double lb = Math.hypot(b1.x() - b0.x(), b1.z() - b0.z());
                if (lb < 1) continue;
                double cos = Math.abs(((b1.x() - b0.x()) * ux + (b1.z() - b0.z()) * uz) / lb);
                if (cos < Math.cos(Math.toRadians(PARALLEL_ANGLE))) continue;
                double mx = (b0.x() + b1.x()) / 2.0 - a0.x(), mz = (b0.z() + b1.z()) / 2.0 - a0.z();
                if (Math.abs(mx * uz - mz * ux) > PARALLEL_GAP) continue;
                double t0 = (b0.x() - a0.x()) * ux + (b0.z() - a0.z()) * uz, t1 = (b1.x() - a0.x()) * ux + (b1.z() - a0.z()) * uz;
                best = Math.max(best, Math.min(len, Math.max(t0, t1)) - Math.max(0, Math.min(t0, t1)));
            }
            along += best;
            if (along > PARALLEL_RUN) return "alongside near " + a1.x() + "," + a1.z();
        }
        return null;
    }

    /**
     * Where a line would cross another of its type with no way round, a tap: the line ends on the other line's pylon nearest
     * the crossing (a logical junction, never a mid-span X), from one of its own last pylons before it that reaches it within
     * the wire with the wires clear of the ground. Null when there is no such pylon or too little line would be left.
     */
    @Nullable
    public static Plan junction(Plan own, List<Plan> others, Terrain t, int span) {
        List<Spot> n = own.nodes();
        int first = own.yardStart() != null ? 1 : 0;
        for (int i = 1; i < n.size(); i++)
            for (Plan h : others) {
                List<Spot> hn = h.nodes();
                for (int j = 1; j < hn.size(); j++) {
                    if (!crosses(n.get(i - 1), n.get(i), hn.get(j - 1), hn.get(j))) continue;
                    if (h.type() != own.type()) return null;               // never across a line of the other kind
                    int hf = h.yardStart() != null ? 1 : 0;
                    for (int q : new int[]{j - 1, j}) {
                        int ht = q - hf;
                        if (ht < 0 || ht >= h.towers().size()) continue;      // a yard, not a pylon
                        Spot at = hn.get(q);
                        for (int k = Math.min(i - 1 - first, own.towers().size() - 1); k >= 7 && k >= i - 1 - first - 4; k--) {
                            Spot s = own.towers().get(k);
                            double run = Math.hypot(at.x() - s.x(), at.z() - s.z());
                            if (run < 8 || Math.hypot(run, at.y() - s.y()) > span - 3 || Math.abs(at.y() - s.y()) > 14) continue;
                            if (!clear(t, s.x(), s.z(), s.y(), WIRE_Y, at.x(), at.z(), at.y(), WIRE_Y, WIRE_ACROSS)) continue;
                            Plan cut = new Plan(own.type(), own.heading(), own.towers().subList(0, k + 1), null, own.yardStart(), null, null, own.startPylon(),
                                    new Junction(at, h.facing().get(ht), h.template(ht)));
                            return orient(cut);
                        }
                    }
                    return null;
                }
            }
        return null;
    }

    /** Do two routes come within d of each other (a node of one near a span of the other, or a crossing)? */
    public static boolean near(Plan a, Plan b, int d) {
        List<Spot> na = a.nodes(), nb = b.nodes();
        int[] ba = box(na), bb = box(nb);
        if (ba[0] > bb[2] + d || bb[0] > ba[2] + d || ba[1] > bb[3] + d || bb[1] > ba[3] + d) return false;
        for (int pass = 0; pass < 2; pass++) {
            List<Spot> p = pass == 0 ? na : nb, q = pass == 0 ? nb : na;
            for (Spot s : p)
                for (int j = 1; j < q.size(); j++)
                    if (segDist(s.x(), s.z(), q.get(j - 1), q.get(j)) < d) return true;
        }
        for (int i = 1; i < na.size(); i++)
            for (int j = 1; j < nb.size(); j++)
                if (crosses(na.get(i - 1), na.get(i), nb.get(j - 1), nb.get(j))) return true;
        return false;
    }
}
