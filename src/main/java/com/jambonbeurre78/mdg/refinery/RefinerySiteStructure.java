package com.jambonbeurre78.mdg.refinery;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.registry.ModStructures;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The inland refinery site (pack/src/refinery_site.py nbt: data/.../structure/refinery_site_<i>_<j>_<k>.nbt + refinery/site.json):
 * 320 x 284 blocks on flat plains, savanna or desert, unpowered, its machines formed (RefinerySiteMachines), the ground
 * levelled under it with a sloped skirt around (RefineryGroundPiece). A structure start only reaches 8 chunks around it, so
 * the site is four structures, one per quarter, started by four structure sets that draw the same chunk
 * (QuarterSpreadPlacement): every quarter finds the same site centre, ground level and verdict from that chunk alone.
 */
public class RefinerySiteStructure extends Structure {
    public static final MapCodec<RefinerySiteStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(settingsCodec(i),
            Codec.intRange(0, 3).fieldOf("quarter").forGetter(s -> s.quarter)).apply(i, RefinerySiteStructure::new));
    /** Where each quarter starts, in chunks from the shared chunk (the structure sets' chunk_offset must say the same). */
    public static final Vec3i[] OFFSETS = {new Vec3i(-5, 0, -4), new Vec3i(5, 0, -4), new Vec3i(-5, 0, 5), new Vec3i(5, 0, 5)};
    /** Quarter split in the site frame (multiples of the tile). */
    public static final int SPLIT_X = 160, SPLIT_Z = 160;
    private final int quarter;

    public RefinerySiteStructure(StructureSettings settings, int quarter) {
        super(settings);
        this.quarter = quarter;
    }

    public int quarter() { return quarter; }

    public static int sizeX() { return RefinerySiteMachines.site().sizeX(); }

    public static int sizeY() { return RefinerySiteMachines.site().sizeY(); }

    public static int sizeZ() { return RefinerySiteMachines.site().sizeZ(); }

    public static int tile() { return RefinerySiteMachines.site().tile(); }

    /** Template blocks below the site ground (the tiles start that far below it). */
    public static int under() { return RefinerySiteMachines.site().under(); }

    public static ResourceLocation tileId(int i, int j, int k) {
        return ResourceLocation.fromNamespaceAndPath(MDG.MODID, "refinery_site_" + i + "_" + j + "_" + k);
    }

    /** The site's quarter (0 to 3) a tile belongs to. */
    public static int quarterOf(int i, int k) {
        return (i * tile() >= SPLIT_X ? 1 : 0) + (k * tile() >= SPLIT_Z ? 2 : 0);
    }

    /** Site box (ground layer at minY) for a site whose min corner is origin. */
    public static BoundingBox siteBox(BlockPos origin) {
        return new BoundingBox(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + sizeX() - 1, origin.getY() + sizeY() - 1,
                origin.getZ() + sizeZ() - 1);
    }

    /** Places the whole site with its ground at origin.y (command and game tests): ground, tiles, machines; returns the tiles placed. */
    public static int placeAll(ServerLevel level, BlockPos origin) { return placeAll(level, origin, false); }

    /** As above; chunked: the machines (prefill, placement fixes, docks, ground, power links) written one chunk at a time, as
     *  world generation does (game tests: the site as a player finds it). */
    public static int placeAll(ServerLevel level, BlockPos origin, boolean chunked) {
        BoundingBox site = siteBox(origin);
        int margin = skirt(level, site, origin.getY());
        RefineryGroundPiece.level(level, site, origin.getY(), RefineryGroundPiece.grownBox(site, origin.getY(), margin), margin);
        int n = 0;
        int t = tile();
        for (int i = 0; i * t < sizeX(); i++)
            for (int j = 0; j * t < sizeY(); j++)
                for (int k = 0; k * t < sizeZ(); k++) {
                    Optional<StructureTemplate> tp = level.getServer().getStructureManager().get(tileId(i, j, k));
                    if (tp.isEmpty()) continue;
                    BlockPos at = origin.offset(i * t, j * t - under(), k * t);
                    tp.get().placeInWorld(level, at, at, RefinerySitePiece.settings(tileId(i, j, k)), level.getRandom(), RefinerySitePiece.FLAGS);
                    RefinerySitePiece.standIns(level, tileId(i, j, k).toString(), at, null);
                    RefineryLamps.apply(level, tileId(i, j, k).toString(), at, null);
                    if (!RefinerySiteMachines.bus()) RefinerySitePiece.stripAe2(level, tileId(i, j, k).toString(), at, null);
                    n++;
                }
        if (!chunked) RefinerySiteMachines.place(level, origin, null);
        else
            for (int cx = site.minX() >> 4; cx <= site.maxX() >> 4; cx++)
                for (int cz = site.minZ() >> 4; cz <= site.maxZ() >> 4; cz++)
                    RefinerySiteMachines.place(level, origin, new BoundingBox(cx << 4, level.getMinBuildHeight(), cz << 4, (cx << 4) + 15,
                            level.getMaxBuildHeight() - 1, (cz << 4) + 15));
        return n;
    }

    /**
     * Skirt width for a site placed by hand (the command, tests): at least MARGIN, wider when the natural ground at the platform
     * edge is so far above or below `ground` that the terraces of Earthworks need more room to meet it (worldgen does not need
     * this: it only accepts ground the margin can meet).
     */
    public static int skirt(ServerLevel level, BoundingBox site, int ground) {
        int need = RefineryGroundPiece.MARGIN;
        for (int i = 0; i < 12; i++) {
            int side = i / 3, k = (i % 3) + 1;
            int x = side < 2 ? site.minX() + k * (site.getXSpan() - 1) / 4 : (side == 2 ? site.minX() - 1 : site.maxX() + 1);
            int z = side >= 2 ? site.minZ() + k * (site.getZSpan() - 1) / 4 : (side == 0 ? site.minZ() - 1 : site.maxZ() + 1);
            int h = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
            if (h <= level.getMinBuildHeight() + 1) continue;      // void: nothing to meet
            int d = 1;
            while (d < 160 && !Earthworks.meets(ground, h, d)) d++;
            need = Math.max(need, d + 8);
        }
        return Math.min(need, 160);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        try {
            if (!Config.REFINERY_SITE.get()) return Optional.empty();
        } catch (IllegalStateException notLoaded) {
            // config not loaded yet: generate (the default)
        }
        ChunkPos own = ctx.chunkPos();
        Vec3i o = OFFSETS[quarter];
        ChunkPos shared = new ChunkPos(own.x - o.getX(), own.z - o.getZ());
        int cx = shared.getMiddleBlockX(), cz = shared.getMiddleBlockZ();
        int ox = cx - sizeX() / 2, oz = cz - sizeZ() / 2;
        int ground = groundOf(ctx, ox, oz, shared);
        if (ground == NO_GROUND) return Optional.empty();
        BlockPos origin = new BlockPos(ox, ground, oz);
        BoundingBox site = siteBox(origin);
        int qx = quarter & 1, qz = quarter >> 1;
        return Optional.of(new GenerationStub(new BlockPos(cx, ground, cz), builder -> {
            // the ground first: every chunk of the quarter is levelled before its tiles are written
            int x0 = qx == 0 ? site.minX() - RefineryGroundPiece.MARGIN : site.minX() + SPLIT_X;
            int x1 = qx == 0 ? site.minX() + SPLIT_X - 1 : site.maxX() + RefineryGroundPiece.MARGIN;
            int z0 = qz == 0 ? site.minZ() - RefineryGroundPiece.MARGIN : site.minZ() + SPLIT_Z;
            int z1 = qz == 0 ? site.minZ() + SPLIT_Z - 1 : site.maxZ() + RefineryGroundPiece.MARGIN;
            builder.addPiece(new RefineryGroundPiece(new BoundingBox(x0, ground - RefineryGroundPiece.DEPTH, z0, x1, ground + RefineryGroundPiece.HEIGHT, z1),
                    site, ground));
            int t = tile();
            for (int j = 0; j * t < sizeY(); j++)
                for (int i = 0; i * t < sizeX(); i++)
                    for (int k = 0; k * t < sizeZ(); k++) {
                        if (quarterOf(i, k) != quarter) continue;
                        ResourceLocation id = tileId(i, j, k);
                        if (ctx.structureTemplateManager().get(id).isEmpty()) continue;
                        builder.addPiece(new RefinerySitePiece(ctx.structureTemplateManager(), id, origin.offset(i * t, j * t - under(), k * t)));
                    }
        }));
    }


    private static final TagKey<Biome> CAVE = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_cave")),
            UNDERGROUND = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_underground"));
    private static final int NO_GROUND = Integer.MIN_VALUE;
    /** Verdicts by world (its RandomState: one per dimension) and site centre: the four quarters of a site ask the same
     *  question, and so does every /locate. A search evaluates thousands of sites: the cache must hold one search. */
    private static final int MAX_VERDICTS = 1 << 16;
    private static final java.util.Map<RandomState, java.util.Map<Long, Integer>> VERDICTS = new java.util.WeakHashMap<>();

    private static java.util.Map<Long, Integer> verdicts(RandomState state) {
        synchronized (VERDICTS) {
            return VERDICTS.computeIfAbsent(state, k -> java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<Long, Integer> eldest) { return size() > MAX_VERDICTS; }
            }));
        }
    }

    /**
     * The ground level of the site at (ox, oz), or NO_GROUND: dry land, flat, the right biomes all over. Terrain sampling is the
     * cost of /locate (every candidate chunk asks), so it goes cheapest first and gives up at the first sample that fails:
     * the centre (almost every candidate is sea or too high or too low), the corners, then the rest; the sea floor is only
     * sampled at the centre and the corners, and the relief is checked as the samples come.
     */
    private int groundOf(GenerationContext ctx, int ox, int oz, ChunkPos shared) {
        java.util.Map<Long, Integer> cache = verdicts(ctx.randomState());
        Integer known = cache.get(shared.toLong());
        if (known != null) return known;
        int v = sampleGround(ctx, ox, oz);
        cache.put(shared.toLong(), v);
        if (v != NO_GROUND) MDG.LOGGER.debug("refinery site accepted: min corner {} {} {}", ox, v, oz);
        return v;
    }

    /** Biome ids / #tags of a config list (empty when the config is not loaded). */
    private static List<String> configured(ModConfigSpec.ConfigValue<List<? extends String>> v) {
        try {
            return new ArrayList<>(v.get());
        } catch (IllegalStateException notLoaded) {
            return List.of();
        }
    }

    private static boolean listed(Holder<Biome> b, List<String> entries) {
        for (String e : entries) {
            if (e.isEmpty()) continue;
            if (e.startsWith("#")) {
                ResourceLocation id = ResourceLocation.tryParse(e.substring(1));
                if (id != null && b.is(TagKey.create(Registries.BIOME, id))) return true;
            } else {
                ResourceLocation id = ResourceLocation.tryParse(e);
                if (id != null && b.is(id)) return true;
            }
        }
        return false;
    }

    /** Biome of the site's tag (vanilla and common tags, so modded biomes count) or of the config list, and not an excluded one. */
    public static boolean acceptsBiome(Structure s, Holder<Biome> b, List<String> extra, List<String> excluded) {
        if (listed(b, excluded)) return false;
        return s.biomes().contains(b) || listed(b, extra);
    }

    private int sampleGround(GenerationContext ctx, int ox, int oz) {
        int r = sampleGround0(ctx, ox, oz);
        REJECT[r == NO_GROUND ? lastReason : 7]++;
        if (++EVALS % 250 == 0) MDG.LOGGER.debug("refinery site candidates {}: rejected by biome/water/relief/cutfill/ring/lake = {}, accepted {}", EVALS, java.util.Arrays.toString(REJECT), REJECT[7]);
        return r;
    }

    private static final int[] REJECT = new int[8];
    private static int EVALS, lastReason;

    /** Terrain columns sampled side by side: a height is a whole column of noise (several ms with terrain mods). */
    private static final int BATCH = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() / 2));

    /** out[i] = the surface height of column (ox + xs[i], oz + zs[i]) for i in [from, to), as world generation computes it. */
    private static void heights(GenerationContext ctx, int ox, int oz, int[] xs, int[] zs, int[] out, int from, int to) {
        java.util.stream.IntStream range = java.util.stream.IntStream.range(from, to);
        (to - from > 1 ? range.parallel() : range).forEach(i -> out[i] = ctx.chunkGenerator().getBaseHeight(ox + xs[i], oz + zs[i],
                Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState()));
    }

    private int sampleGround0(GenerationContext ctx, int ox, int oz) {
        // the same 5 x 5 grid as ever, the centre and the corners first
        int[] gx = {0, sizeX() / 4, sizeX() / 2, 3 * sizeX() / 4, sizeX() - 1}, gz = {0, sizeZ() / 4, sizeZ() / 2, 3 * sizeZ() / 4, sizeZ() - 1};
        int[] xs = new int[25], zs = new int[25];
        int[] order = {12, 0, 4, 20, 24, 2, 10, 14, 22, 6, 8, 16, 18, 1, 3, 5, 9, 15, 19, 21, 23, 7, 11, 13, 17};
        for (int i = 0; i < 25; i++) {
            xs[i] = gx[order[i] / 5];
            zs[i] = gz[order[i] % 5];
        }
        int[] h = new int[xs.length];
        int maxCut = 28, maxFill = 22;
        try {
            maxCut = Config.REFINERY_MAX_CUT.get();
            maxFill = Config.REFINERY_MAX_FILL.get();
        } catch (IllegalStateException notLoaded) {
            // defaults
        }
        List<String> extra = configured(Config.REFINERY_BIOMES_EXTRA), excluded = configured(Config.REFINERY_BIOMES_EXCLUDED);
        int wrongBiome = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        int sea = ctx.chunkGenerator().getSeaLevel();
        // the climate is far cheaper than the terrain (a height costs a column of noise): the biomes first, at about the
        // height of the surface (the exact check below stays)
        for (int i = 0; i < xs.length; i++) {
            Holder<Biome> b = ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(ox + xs[i]), QuartPos.fromBlock(sea + 16), QuartPos.fromBlock(oz + zs[i]),
                    ctx.randomState().sampler());
            if (b.is(CAVE) || b.is(UNDERGROUND)) continue;      // sampled inside a hill: says nothing about the surface (checked below)
            if (!acceptsBiome(this, b, extra, excluded)) { if (i == 0 || ++wrongBiome > 10) { lastReason = 0; return NO_GROUND; } }
        }
        wrongBiome = 0;
        int wet = 0, sampled = 0;
        int[] tops = new int[xs.length];
        for (int i = 0; i < xs.length; i++) {
            int wx = ox + xs[i], wz = oz + zs[i];
            // the centre alone (it rejects most candidates), then a few columns side by side
            if (i == sampled) {
                sampled = i == 0 ? 1 : Math.min(xs.length, i + BATCH);
                heights(ctx, ox, oz, xs, zs, tops, i, sampled);
            }
            int top = tops[i];
            if (top <= sea && (i < 5 || top < sea - 8 || ++wet > 3)) { lastReason = 1; return NO_GROUND; }   // water (a few shallow river samples are filled in)
            lo = Math.min(lo, top);
            hi = Math.max(hi, top);
            if (hi - lo > maxCut + maxFill) { lastReason = 2; return NO_GROUND; }
            if (i < 5) {                                                       // a lake under the centre or a corner
                int floor = ctx.chunkGenerator().getBaseHeight(wx, wz, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
                if (floor < top) { lastReason = 5; return NO_GROUND; }
            }
            Holder<Biome> b = ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(wx), QuartPos.fromBlock(top), QuartPos.fromBlock(wz),
                    ctx.randomState().sampler());
            if (!acceptsBiome(this, b, extra, excluded) && (i == 0 || ++wrongBiome > 10)) { lastReason = 0; return NO_GROUND; }
            h[i] = top;
        }
        int[] sorted = h.clone();
        Arrays.sort(sorted);
        int ground = sorted[sorted.length / 2] - 1;       // the site's ground layer replaces the surface block
        // earthworks budget: the platform sits at the median, so the hill to cut and the valley to fill are bounded
        for (int top : h)
            if (top - 1 - ground > maxCut || ground - (top - 1) > maxFill) { lastReason = 3; return NO_GROUND; }
        // and the terrain at the end of the earthworks must meet the cut face / embankment, or a wall is left
        int m = RefineryGroundPiece.MARGIN;
        int[] rx = new int[12], rz = new int[12], ring = new int[12];
        for (int i = 0; i < 12; i++) {
            int side = i / 3, k = i % 3;
            rx[i] = side < 2 ? (k + 1) * (sizeX() - 1) / 4 : (side == 2 ? -m : sizeX() - 1 + m);
            rz[i] = side >= 2 ? (k + 1) * (sizeZ() - 1) / 4 : (side == 0 ? -m : sizeZ() - 1 + m);
        }
        for (int i = 0; i < 12; i++) {
            if (i % BATCH == 0) heights(ctx, ox, oz, rx, rz, ring, i, Math.min(12, i + BATCH));
            if (ring[i] <= sea || !Earthworks.meets(ground, ring[i] - 1, m)) { lastReason = 4; return NO_GROUND; }
        }
        return ground;
    }

    @Override
    public StructureType<?> type() { return ModStructures.REFINERY_SITE_TYPE.get(); }
}
