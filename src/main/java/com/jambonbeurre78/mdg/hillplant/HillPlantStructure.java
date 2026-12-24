package com.jambonbeurre78.mdg.hillplant;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.registry.ModStructures;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Arrays;
import java.util.Optional;

/**
 * The hillside oil-fired power station (after Chavalon / Vouvry above the Rhone valley; the user's factory modules, design
 * pack/user_builds/additions/chavalon/hill_plant_v2.py, split into machine units by hill_plant_units.py), built into the flank of a
 * real mountain as an engineer would: every unit at the ground of its own spot, cut into the slope behind and on foundations below
 * (HillPlantSolver, HillPlantGround), joined by pipes, cables and a road over the real ground (HillPlantRoutes), boiler house and
 * chimney on the highest practical ground. It comes with its fuel stock and runs on its own (HillPlantSite). One structure (it
 * reaches less than 8 chunks round its centre), turned so the design's north is uphill.
 */
public class HillPlantStructure extends Structure {
    public static final MapCodec<HillPlantStructure> CODEC = simpleCodec(HillPlantStructure::new);

    /** Natural ground rise across the site (design z REF_Z -/+ PROBE, 120 blocks for v2): between these. */
    public static final int MIN_SLOPE_RISE = 30, MAX_SLOPE_RISE = 130, PROBE = 60;
    /** The chimney may be shortened under a low sky, by this much at most. */
    public static final int MAX_CHIMNEY_CUT = 80;


    /** Reference columns tried round a candidate chunk's middle (a slope a little off the middle counts too). */
    static final int SHIFT = 24;


    public HillPlantStructure(StructureSettings settings) {
        super(settings);
    }

    /** What a site finder needs to know of the terrain: the natural top block, water there, a biome refused there. */
    public interface Terrain {
        int top(int x, int z);

        boolean wet(int x, int z);

        boolean refused(int x, int y, int z);

        int maxY();
    }

    private static final TagKey<Biome> C_OCEAN = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_ocean")),
            C_RIVER = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_river")),
            C_BEACH = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_beach"));

    public static boolean refusedBiome(Holder<Biome> b) {
        return b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_DEEP_OCEAN) || b.is(BiomeTags.IS_RIVER) || b.is(BiomeTags.IS_BEACH)
                || b.is(C_OCEAN) || b.is(C_RIVER) || b.is(C_BEACH);
    }

    /** Rejection counters (biome, slope, foot, top, terraces, accepted) for the debug log. */
    static final int[] REJECT = new int[6];
    /** Why the last fit of this thread said no (an index of REJECT), -1 none. */
    static final ThreadLocal<Integer> LAST = ThreadLocal.withInitial(() -> -1);

    /** A copy of the rejection counters (biome, slope, foot, top, terraces, accepted): /mdg spawn tells why no spot fits. */
    public static int[] rejections() { synchronized (REJECT) { return REJECT.clone(); } }
    private static int evals;

    private static int median(int[] v) {
        int[] s = v.clone();
        Arrays.sort(s);
        return s[s.length / 2];
    }

    /**
     * The station's layout with its reference point on column (cx, cz), or null: the natural slope must rise 40 to 80 blocks
     * over the site in one of the four directions (that becomes the design's north), with dry land at the foot, the top
     * terraces not in ocean / river, and every terrace within the earthworks budget. Cheapest first (one biome, five
     * heights decide almost every candidate), about 25 terrain samples for a site that passes.
     */
    public static HillPlantLayout fit(Terrain t, int cx, int cz) { return fit(t, cx, cz, -1); }

    /** fit, the slope only looked for along one axis (0 north-south, 1 east-west) or both (-1). */
    public static HillPlantLayout fit(Terrain t, int cx, int cz, int axis) {
        HillPlantLayout r = fit0(t, cx, cz, axis);
        if (++evals % 500 == 0) MDG.LOGGER.debug("hill plant candidates {}: rejected biome/slope/foot/top/terraces/accepted = {}", evals, Arrays.toString(REJECT));
        return r;
    }

    private static HillPlantLayout fit0(Terrain t, int cx, int cz, int axis) {
        HillPlantData data = HillPlantData.get();
        int hc = t.top(cx, cz);
        if (t.refused(cx, hc, cz)) { REJECT[0]++; LAST.set(0); return null; }
        int no = Integer.MIN_VALUE;
        int[] probe = {axis != 1 ? t.top(cx, cz - PROBE) : no, axis != 0 ? t.top(cx + PROBE, cz) : no,
                axis != 1 ? t.top(cx, cz + PROBE) : no, axis != 0 ? t.top(cx - PROBE, cz) : no};   // N E S W
        Rotation best = null;
        int bestScore = Integer.MAX_VALUE;
        Rotation[] rots = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
        for (int i = 0; i < 4; i++) {
            int up = probe[i], down = probe[(i + 2) % 4];
            if (up == no || down == no) continue;
            int rise = up - down;
            if (rise < MIN_SLOPE_RISE || rise > MAX_SLOPE_RISE) continue;
            double mid = (hc - down) / (double) rise;
            if (mid < 0.1 || mid > 0.95) continue;
            int score = Math.abs(rise - (MIN_SLOPE_RISE + MAX_SLOPE_RISE) / 2);
            if (score < bestScore) { bestScore = score; best = rots[i]; }
        }
        if (best == null) { REJECT[1]++; LAST.set(1); return null; }
        HillPlantLayout frame = new HillPlantLayout(cx, cz, best, new int[0]);
        // the foot: dry land
        for (int[] f : data.fitFoot) {
            var w = frame.world(f[0], 0, f[1]);
            if (t.wet(w.getX(), w.getZ())) { REJECT[2]++; LAST.set(2); return null; }
        }
        // every unit on its own spot of the slope (HillPlantSolver)
        HillPlantLayout l = HillPlantSolver.solve(t, cx, cz, best);
        if (l == null) { REJECT[4]++; LAST.set(4); return null; }
        // the chimney under the sky: shortened by MAX_CHIMNEY_CUT at most
        int cu = HillPlantPiece.chimneyUnit();
        if (cu >= 0 && l.world(cu, data.chimney[0], data.chimneyTop, data.chimney[1]).getY() - MAX_CHIMNEY_CUT > t.maxY()) { REJECT[3]++; LAST.set(3); return null; }
        REJECT[5]++; LAST.set(5);
        return l;
    }

    /** The terrain of a structure context, from the noise alone (nothing generated). */
    public static Terrain terrain(GenerationContext ctx) {
        return new Terrain() {
            public int top(int x, int z) {
                return ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState()) - 1;
            }

            public boolean wet(int x, int z) {
                int sea = ctx.chunkGenerator().getSeaLevel();
                int s = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
                return s <= sea || ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState()) < s;
            }

            public boolean refused(int x, int y, int z) {
                return refusedBiome(ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), ctx.randomState().sampler()));
            }

            public int maxY() { return ctx.heightAccessor().getMaxBuildHeight() - 1; }
        };
    }

    /** The natural terrain from the noise of a chunk generator (a station's routes, worked out once in world generation). */
    public static Terrain terrain(net.minecraft.world.level.chunk.ChunkGenerator gen, net.minecraft.world.level.levelgen.RandomState rs, net.minecraft.world.level.LevelHeightAccessor h) {
        return new Terrain() {
            public int top(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, h, rs) - 1; }

            public boolean wet(int x, int z) {
                int sea = gen.getSeaLevel();
                int s = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, h, rs);
                return s <= sea || gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, h, rs) < s;
            }

            public boolean refused(int x, int y, int z) { return false; }

            public int maxY() { return h.getMaxBuildHeight() - 1; }
        };
    }

    /** The terrain of a live level (command, tests): its blocks as they are now. */
    public static Terrain terrain(ServerLevel level) {
        return new Terrain() {
            public int top(int x, int z) { return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1; }

            public boolean wet(int x, int z) {
                return !level.getFluidState(new BlockPos(x, top(x, z), z)).isEmpty() || !level.getFluidState(new BlockPos(x, top(x, z) + 1, z)).isEmpty();
            }

            public boolean refused(int x, int y, int z) { return refusedBiome(level.getBiome(new BlockPos(x, y, z))); }

            public int maxY() { return level.getMaxBuildHeight() - 1; }
        };
    }

    private static final java.util.Map<String, Optional<HillPlantLayout>> VERDICTS = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, Optional<HillPlantLayout>> eldest) { return size() > 512; }
    });

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        try {
            if (!Config.HILL_PLANT.get()) return Optional.empty();
        } catch (IllegalStateException notLoaded) {
            // config not loaded yet: generate (the default)
        }
        HillPlantLayout found = layoutAt(ctx);
        if (found == null) return Optional.empty();
        HillPlantLayout l = found;
        BoundingBox box = HillPlantPiece.box(l, ctx.heightAccessor().getMinBuildHeight(), ctx.heightAccessor().getMaxBuildHeight() - 1);
        return Optional.of(new GenerationStub(new BlockPos(l.cx(), l.top(), l.cz()), b -> b.addPiece(new HillPlantPiece(l, box))));
    }

    /** The station's layout for a candidate chunk (verdict cached), or null; also asked by the HV grid (HvSources). */
    @javax.annotation.Nullable
    public static HillPlantLayout layoutAt(GenerationContext ctx) {
        ChunkPos c = ctx.chunkPos();
        String key = ctx.seed() + "/" + c.x + "/" + c.z;
        Optional<HillPlantLayout> known = VERDICTS.get(key);
        if (known == null) {
            Terrain base = terrain(ctx);
            int[] range = {Integer.MAX_VALUE, Integer.MIN_VALUE};
            Terrain t = new Terrain() {       // the same columns are asked again by the shifted tries; and the relief seen so far
                private final java.util.Map<Long, Integer> tops = new java.util.HashMap<>();

                public int top(int x, int z) {
                    int v = tops.computeIfAbsent(ChunkPos.asLong(x, z), k -> base.top(x, z));
                    range[0] = Math.min(range[0], v);
                    range[1] = Math.max(range[1], v);
                    return v;
                }

                public boolean wet(int x, int z) { return base.wet(x, z); }

                public boolean refused(int x, int y, int z) { return base.refused(x, y, z); }

                public int maxY() { return base.maxY(); }
            };
            HillPlantLayout fitted = null;
            // the chunk's middle, then (in a mountain: the middle's own probes show relief) four columns SHIFT blocks away
            // (the station still reaches no further than 8 chunks from its start)
            int mx = c.getMiddleBlockX(), mz = c.getMiddleBlockZ();
            LAST.set(-1);
            fitted = fit(t, mx, mz, -1);
            boolean scanned = LAST.get() == 4;               // the middle got as far as the solver: the shifted tries would find the same
            if (fitted == null && !scanned && range[0] != Integer.MAX_VALUE && range[1] - range[0] >= MIN_SLOPE_RISE * 2 / 3) {
                // shifted along the steeper axis of the middle's probes only (two more tries, three heights each)
                int ns = Math.abs(t.top(mx, mz - PROBE) - t.top(mx, mz + PROBE)), ew = Math.abs(t.top(mx + PROBE, mz) - t.top(mx - PROBE, mz));
                int axis = ns >= ew ? 0 : 1;
                for (int sgn = -1; sgn <= 1 && fitted == null; sgn += 2)
                    fitted = fit(t, mx + (axis == 1 ? sgn * SHIFT : 0), mz + (axis == 0 ? sgn * SHIFT : 0), axis);
            }
            known = Optional.ofNullable(fitted);
            VERDICTS.put(key, known);
            known.ifPresent(l -> MDG.LOGGER.debug("hill plant accepted at {} {} {} ({}, floors {})", l.cx(), l.foot(), l.cz(), l.rotation(), java.util.Arrays.toString(l.place())));
        }
        return known.orElse(null);
    }

    /** Places a whole station in a live level (command, tests): its routes from the terrain as it is, then everything. */
    public static HillPlantPiece placeAll(ServerLevel level, HillPlantLayout l) {
        BoundingBox box = HillPlantPiece.box(l, level.getMinBuildHeight(), level.getMaxBuildHeight() - 1);
        HillPlantPiece piece = new HillPlantPiece(l, box);
        HillPlantRoutes routes = HillPlantRoutes.of(l, terrain(level));
        piece.place(level, box, routes);
        piece.purge(level, box);
        return piece;
    }

    @Override
    public StructureType<?> type() { return ModStructures.HILL_PLANT_TYPE.get(); }
}
