package com.jambonbeurre78.mdg.refinery;

/**
 * The cut / fill profile round a levelled site (pure, so it can be tested). Heights are the y of the top soil block of a
 * column; `ground` is the site's ground layer, `d` the distance in blocks from the platform edge (0 = under the site,
 * 1 = the first block outside). A hill is cut back in terraces: 1:1 slopes (one up per block out, never steeper) of RISE
 * blocks, each ending in a BENCH of flat gravel; a valley is filled with an embankment of the same terraces falling away
 * until it meets the ground. No step between two neighbouring columns is taller than one block.
 */
public final class Earthworks {
    private Earthworks() {}

    /** Rise of one terrace and width of the bench at its top. */
    public static final int RISE = 4, BENCH = 2;
    /** Horizontal run of one terrace (1:1 slope up to the top, then the bench). */
    public static final int RUN = RISE + BENCH;

    /** Rise of the cut face above the platform at distance d (d >= 1). */
    public static int cutRise(int d) {
        if (d <= 0) return 0;
        int t = d - 1, c = t / RUN, r = t % RUN;
        return c * RISE + Math.min(RISE, r + 1);
    }

    /** True when column d is on a bench (the flat top of a terrace). */
    public static boolean bench(int d) {
        if (d <= 0) return false;
        return (d - 1) % RUN >= RISE;
    }

    /** Drop of the fill embankment below the platform at distance d (the same terraces as the cut). */
    public static int fillDrop(int d) {
        return cutRise(d);
    }

    /**
     * Final height of the top soil block of a column of natural height h. Under the site (d <= 0) it is ground - 1 (the
     * site's own ground layer sits on top); outside, the natural ground clipped by the cut face (above) or raised to the
     * embankment (below).
     */
    public static int target(int ground, int h, int d) {
        if (d <= 0) return ground - 1;
        if (h > ground) return Math.min(h, ground + cutRise(d));
        return Math.max(h, ground - fillDrop(d));
    }

    /**
     * Does a natural height h at distance d from the site edge meet the earthworks without a wall? Cut: h must not stand
     * above the cut face at that distance; fill: h must not be below the embankment.
     */
    public static boolean meets(int ground, int h, int d) {
        if (h >= ground) return h <= ground + cutRise(d);
        return h >= ground - fillDrop(d);
    }

    /** Distance in blocks from a point to the platform rectangle (0 inside), rounded; round corners, not square. */
    public static int distance(int dx, int dz) {
        if (dx <= 0 && dz <= 0) return 0;
        dx = Math.max(dx, 0);
        dz = Math.max(dz, 0);
        return (int) Math.round(Math.sqrt((double) dx * dx + (double) dz * dz));
    }
}
