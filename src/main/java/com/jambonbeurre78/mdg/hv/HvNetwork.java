package com.jambonbeurre78.mdg.hv;

import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Which substations a generated HV line joins: a grid of substations over the whole world (one per cell of CELL blocks at a
 * hashed spot, so the same everywhere) linked to their east, south and (sometimes) diagonal neighbours by long lines, the
 * backbone, whatever is there; plus the producers (refinery sites) and consumers (villages), found from the structure
 * placements without generating anything (Sources), each linked to its nearest substations. A line is only drawn when it is
 * long enough for MIN_TOWERS pylons at the longest span (large pylons from 1300 blocks, extra-large from 2250), so there
 * are no fragments. A line is owned by the region of its source node and a chunk looks at the regions within two of it, so
 * the lines come out the same whichever region or chunk is asked first. Pure, so it can be tested with made-up sources.
 */
public final class HvNetwork {
    private HvNetwork() {}

    public static final int REGION = 2048;
    /** Substation grid cell, and how far from the cell's border a substation stands. */
    public static final int CELL = 2400, BORDER = 350;
    /** Shortest and longest line, per pylon type, in blocks between the two yards. */
    public static final int MIN_LARGE = 1350, MIN_XL = 2300, MAX_LINE = 4200;
    public static final int VILLAGE_YARD = 95, HUB_YARD = 26, PRODUCER_MARGIN = 40;
    /** A station's line keeps this far out of its footprint (keepOut), except right at its own pylon. */
    public static final int KEEP_OUT_MARGIN = 8;

    public enum Kind { VILLAGE, HUB, PRODUCER, POINT, PYLON }

    /** One end of a line: where its node stands and, for a producer, the half-size of its footprint. PYLON: a power station's
     *  own switchyard pylon the line starts from (x, z its origin, halfX its y, halfZ its heading's 2D value). */
    public record End(Kind kind, int x, int z, int halfX, int halfZ, @Nullable int[] keepOut, @Nullable int[] alternatives) {
        public End(Kind kind, int x, int z, int halfX, int halfZ) { this(kind, x, z, halfX, halfZ, null, null); }

        public End(Kind kind, int x, int z, int halfX, int halfZ, @Nullable int[] keepOut) { this(kind, x, z, halfX, halfZ, keepOut, null); }
    }

    /** A power station's line tries this many substations (nearest first) until one gives a way: its only line.
     *  End.alternatives: the substations tried before this edge's (x, z pairs). */
    public static final int PYLON_TRIES = 4;

    public record Edge(long id, HvPlanner.Type type, End a, End b) {}

    public interface Sources {
        /** {x, z} of the villages whose centre is inside the window (inclusive), those that really would generate. */
        List<int[]> villages(int minX, int minZ, int maxX, int maxZ);

        /** {x, z, halfX, halfZ} of the producers (centre and half footprint) inside the window; {x, y, z, heading, -1} for a
         *  power station's own switchyard pylon (the line starts on it), optionally followed by the station's footprint
         *  {minX, minZ, maxX, maxZ} that its line keeps out of. */
        List<int[]> producers(int minX, int minZ, int maxX, int maxZ);
    }

    public static long key(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31;
        h *= 0xD6E8FEB86659FD93L;
        return h ^ (h >>> 32);
    }

    private static double unit(long k) { return (k >>> 11) / (double) (1L << 53); }

    private static boolean in(int rx, int rz, int x, int z) {
        return Math.floorDiv(x, REGION) == rx && Math.floorDiv(z, REGION) == rz;
    }

    private static double dist(int ax, int az, int bx, int bz) { return Math.hypot(ax - bx, az - bz); }

    /** The substation of grid cell (i, j). */
    public static int[] node(long seed, int i, int j) {
        long k = key(seed ^ 0x5B57A71L, i, j);
        return new int[]{i * CELL + BORDER + (int) (unit(k) * (CELL - 2 * BORDER)), j * CELL + BORDER + (int) (unit(k * 31 + 7) * (CELL - 2 * BORDER))};
    }

    private static Edge edge(long seed, HvPlanner.Type type, End a, End b) {
        return new Edge(key(seed ^ type.ordinal(), a.x * 31 + b.x, a.z * 37 + b.z), type, a, b);
    }

    /** The type of a line of that length, or null when it is too short for either (chosen by a hash among those that fit). */
    @Nullable
    private static HvPlanner.Type typeFor(double len, double pickXl, boolean xlOnly) {
        if (len > MAX_LINE) return null;
        if (len >= MIN_XL && (xlOnly || pickXl < 0.55)) return HvPlanner.Type.XL;
        return !xlOnly && len >= MIN_LARGE ? HvPlanner.Type.LARGE : null;
    }

    private static void backbone(long seed, int i, int j, int ti, int tj, double chance, List<Edge> out) {
        long k = key(seed ^ 0xBACB0E, i * 8 + ti, j * 8 + tj);
        if (unit(k) >= chance) return;
        int[] a = node(seed, i, j), b = node(seed, i + ti, j + tj);
        HvPlanner.Type type = typeFor(dist(a[0], a[1], b[0], b[1]), unit(k * 17 + 3), false);
        if (type != null) out.add(edge(seed, type, new End(Kind.HUB, a[0], a[1], 0, 0), new End(Kind.HUB, b[0], b[1], 0, 0)));
    }

    /** Lines from a village or a producer to its nearest substations (the first `n` far enough for a line). */
    private static void feeders(long seed, Kind kind, int x, int z, int hx, int hz, @Nullable int[] keepOut, boolean xlOnly, int n, List<Edge> out) {
        int ci = Math.floorDiv(x, CELL), cj = Math.floorDiv(z, CELL);
        List<int[]> nodes = new ArrayList<>();
        for (int i = ci - 2; i <= ci + 2; i++) for (int j = cj - 2; j <= cj + 2; j++) nodes.add(node(seed, i, j));
        nodes.sort(java.util.Comparator.<int[]>comparingDouble(o -> dist(x, z, o[0], o[1])).thenComparingInt(o -> o[0]).thenComparingInt(o -> o[1]));
        if (kind == Kind.PYLON) {
            // one line, to the nearest substation it can reach: an edge per substation (nearest first), each carrying the
            // substations before it (End.alternatives); HvLineStructure builds an edge only when none of those gave a way
            List<int[]> ok = new ArrayList<>();
            for (int[] o : nodes) if (typeFor(dist(x, z, o[0], o[1]), 1, true) != null && ok.size() < PYLON_TRIES) ok.add(o);
            for (int k = 0; k < ok.size(); k++) {
                int[] before = new int[2 * k];
                for (int i = 0; i < k; i++) { before[2 * i] = ok.get(i)[0]; before[2 * i + 1] = ok.get(i)[1]; }
                out.add(edge(seed, HvPlanner.Type.XL, new End(kind, x, z, hx, hz, keepOut, k == 0 ? null : before), new End(Kind.HUB, ok.get(k)[0], ok.get(k)[1], 0, 0)));
            }
            return;
        }
        for (int[] o : nodes) {
            if (n == 0) break;
            HvPlanner.Type type = typeFor(dist(x, z, o[0], o[1]), 1, xlOnly);
            if (type == null) continue;
            out.add(edge(seed, type, new End(kind, x, z, hx, hz, keepOut), new End(Kind.HUB, o[0], o[1], 0, 0)));
            n--;
        }
    }

    /**
     * The lines owned by region (rx, rz): the backbone from the substations standing in it, and the feeders of the villages
     * and producers in it. `backbone` = the chance of each possible grid line (east, south, diagonal at a third of it).
     */
    public static List<Edge> edges(long seed, int rx, int rz, Sources src, double backbone) {
        int x0 = rx * REGION, z0 = rz * REGION, x1 = x0 + REGION - 1, z1 = z0 + REGION - 1;
        List<Edge> out = new ArrayList<>();
        for (int i = Math.floorDiv(x0, CELL) - 1; i <= Math.floorDiv(x1, CELL) + 1; i++)
            for (int j = Math.floorDiv(z0, CELL) - 1; j <= Math.floorDiv(z1, CELL) + 1; j++) {
                int[] n = node(seed, i, j);
                if (!in(rx, rz, n[0], n[1])) continue;
                backbone(seed, i, j, 1, 0, backbone, out);
                backbone(seed, i, j, 0, 1, backbone, out);
                backbone(seed, i, j, 1, 1, backbone / 3, out);
                backbone(seed, i + 1, j, -1, 1, backbone / 3, out);
            }
        for (int[] v : src.villages(x0, z0, x1, z1)) feeders(seed, Kind.VILLAGE, v[0], v[1], 0, 0, null, false, 2, out);
        for (int[] p : src.producers(x0, z0, x1, z1)) {
            if (p.length > 4 && p[4] == -1) feeders(seed, Kind.PYLON, p[0], p[2], p[1], p[3], p.length >= 9 ? new int[]{p[5], p[6], p[7], p[8]} : null, true, 1, out);
            else feeders(seed, Kind.PRODUCER, p[0], p[1], p[2], p[3], null, true, 2, out);
        }
        out.sort(java.util.Comparator.comparingLong(Edge::id));
        return out;
    }

    /** The old way, for the config: lines between random points, no matter what is there (about `perRegion` per region). */
    public static List<Edge> randomEdges(long seed, int rx, int rz, double perRegion) {
        RandomSource rnd = RandomSource.create(key(seed, rx, rz) ^ 0x51ED270BL);
        int n = (int) perRegion + (rnd.nextDouble() < perRegion - Math.floor(perRegion) ? 1 : 0);
        int x0 = rx * REGION, z0 = rz * REGION;
        List<Edge> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int ax = x0 + rnd.nextInt(REGION), az = z0 + rnd.nextInt(REGION);
            double ang = rnd.nextDouble() * Math.PI * 2, len = MIN_LARGE + rnd.nextInt(MAX_LINE - 1500 - MIN_LARGE);
            int bx = (int) (ax + Math.cos(ang) * len), bz = (int) (az + Math.sin(ang) * len);
            HvPlanner.Type type = typeFor(dist(ax, az, bx, bz), rnd.nextDouble(), false);
            if (type != null) out.add(edge(seed, type, new End(Kind.POINT, ax, az, 0, 0), new End(Kind.POINT, bx, bz, 0, 0)));
        }
        return out;
    }

    /** Where the yard of `self` wants to stand for a line to `other`: round a village or hub, at the edge of a producer's site. */
    public static int[] yardWanted(End self, End other) {
        double dx = other.x - self.x, dz = other.z - self.z;
        switch (self.kind) {
            case VILLAGE, HUB -> {
                double a = Math.round(Math.atan2(dz, dx) / (Math.PI / 4)) * (Math.PI / 4), r = self.kind == Kind.VILLAGE ? VILLAGE_YARD : HUB_YARD;
                return new int[]{(int) Math.round(self.x + r * Math.cos(a)), (int) Math.round(self.z + r * Math.sin(a))};
            }
            case PRODUCER -> {
                double t = Math.min((self.halfX + PRODUCER_MARGIN) / Math.max(Math.abs(dx), 1e-9), (self.halfZ + PRODUCER_MARGIN) / Math.max(Math.abs(dz), 1e-9));
                return new int[]{(int) Math.round(self.x + dx * t), (int) Math.round(self.z + dz * t)};
            }
            default -> {
                return new int[]{self.x, self.z};
            }
        }
    }

    /** Yard spots to try for one end: the wanted one, then spots round it (a yard on a spit of land has nowhere to go from). */
    private static List<HvPlanner.Spot> yards(HvPlanner.Terrain t, End self, End other) {
        if (self.kind == Kind.PYLON) return List.of(new HvPlanner.Spot(self.x, self.halfX, self.z));
        int[] w = yardWanted(self, other);
        List<HvPlanner.Spot> out = new ArrayList<>();
        HvPlanner.Spot s = HvPlanner.yardNearWide(t, w[0], w[1]);
        if (s != null) out.add(s);
        double a0 = Math.atan2(other.z - self.z, other.x - self.x);
        for (double da : new double[]{0, 0.9, -0.9}) {
            HvPlanner.Spot o = HvPlanner.yardAt(t, (int) Math.round(w[0] + 160 * Math.cos(a0 + da)), (int) Math.round(w[1] + 160 * Math.sin(a0 + da)));
            if (o != null && (s == null || Math.hypot(o.x() - s.x(), o.z() - s.z()) > 24)) out.add(o);
        }
        return out;
    }

    /** The line itself, between the yards of both ends (the first pair of yard spots that gives a way); null when none does. */
    @Nullable
    public static HvPlanner.Plan plan(Edge e, HvPlanner.Terrain terrain, int maxSpan, int maxSpanXl) {
        return plan(e, terrain, maxSpan, maxSpanXl, null);
    }

    /** As above, going round the lines `others` (never across them, not alongside them): a line rerouted round the lines before it. */
    @Nullable
    public static HvPlanner.Plan plan(Edge e, HvPlanner.Terrain terrain, int maxSpan, int maxSpanXl, @Nullable List<HvPlanner.Plan> others) {
        HvPlanner.Terrain t = HvPlanner.cached(terrain);
        return plan(e, e.b, t, maxSpan, maxSpanXl, others);
    }

    /** A power station's line to an earlier substation (End.alternatives of e: the k-th pair), as feeders() made it. */
    public static Edge earlier(long seed, Edge e, int k) {
        int[] alt = e.a.alternatives;
        int[] before = new int[2 * k];
        System.arraycopy(alt, 0, before, 0, 2 * k);
        return edge(seed, e.type, new End(e.a.kind, e.a.x, e.a.z, e.a.halfX, e.a.halfZ, e.a.keepOut, k == 0 ? null : before),
                new End(Kind.HUB, alt[2 * k], alt[2 * k + 1], 0, 0));
    }

    @Nullable
    private static HvPlanner.Plan plan(Edge e, End b, HvPlanner.Terrain t, int maxSpan, int maxSpanXl, @Nullable List<HvPlanner.Plan> others) {
        List<HvPlanner.Spot> as = yards(t, e.a, b), bs = yards(t, b, e.a);
        if (as.isEmpty() || bs.isEmpty()) { HvPlanner.why = "no yard spot"; return null; }
        for (int k = 0; k < 3; k++) {
            HvPlanner.Spot ya = as.get(Math.min(k, as.size() - 1)), yb = bs.get(Math.min(k, bs.size() - 1));
            if (k > 0 && k >= as.size() && k >= bs.size()) break;
            Direction pylon = e.a.kind == Kind.PYLON ? Direction.from2DDataValue(e.a.halfZ) : null;
            HvPlanner.Avoid avoid = others == null ? null : HvPlanner.avoiding(others, ya, yb);
            if (e.a.keepOut != null) avoid = HvPlanner.either(avoid, HvPlanner.keepOut(e.a.keepOut, ya, KEEP_OUT_MARGIN));
            HvPlanner.Plan p = HvPlanner.route(RandomSource.create(e.id), t, ya, yb, e.type, maxSpan, maxSpanXl, pylon, avoid);
            if (p != null) return pylon != null ? p.withStartPylon(pylon) : p;
            if (HvPlanner.ENCLOSED.get() != 1) break;
        }
        return null;
    }
}
