package com.jambonbeurre78.mdg.machines;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * Crude oil for the oil pumpjack, found the way it is in the real world: in sedimentary basins, never under mountains.
 * Oil fields are clusters a few chunks wide (smooth noise over a grid of {@link #FIELD} chunks, from the world seed);
 * the biome above says how much of the land sits on a field and how rich it is:
 * deserts (Middle East: oil everywhere), badlands (West Texas), seas (North Sea, Gulf of Mexico), swamps (Louisiana,
 * Niger delta), plains and savannas (Oklahoma, steppes), tundra and taiga (West Siberia, Alaska), a little under forests
 * and jungles; none under mountains and windswept hills (crystalline rock), mushroom fields or outside the Overworld. A pumpjack underground
 * reads the biome at sea level above it. Each chunk gives a fixed share (0.15 .. 1), never runs dry.
 */
public final class OilDeposit {
    private OilDeposit() {}

    /** Size of an oil field cell, in chunks. */
    static final int FIELD = 4;

    /** Share of the land on an oil field (0 .. 1) and how rich the fields are (0 .. 1). */
    public record Basin(float abundance, float quality) {}

    static final Basin NONE = new Basin(0, 0);
    static final Basin DESERT = new Basin(1f, 1f);

    private static TagKey<Biome> tag(String ns, String path) {
        return TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    // checked in this order: the first tag a biome has decides
    private static final TagKey<Biome> MUSHROOM = tag("c", "is_mushroom");
    private static final TagKey<Biome> MOUNTAIN = tag("c", "is_mountain");
    private static final TagKey<Biome> MOUNTAIN_MC = tag("minecraft", "is_mountain");
    private static final TagKey<Biome> PEAK = tag("c", "is_mountain/peak");
    private static final TagKey<Biome> HILL = tag("minecraft", "is_hill");
    private static final TagKey<Biome> DESERT_TAG = tag("c", "is_desert");
    private static final TagKey<Biome> BADLANDS = tag("minecraft", "is_badlands");
    private static final TagKey<Biome> DEEP_OCEAN = tag("minecraft", "is_deep_ocean");
    private static final TagKey<Biome> OCEAN = tag("minecraft", "is_ocean");
    private static final TagKey<Biome> SWAMP = tag("c", "is_swamp");
    private static final TagKey<Biome> SNOWY = tag("c", "is_snowy");
    private static final TagKey<Biome> TAIGA = tag("minecraft", "is_taiga");
    private static final TagKey<Biome> SAVANNA = tag("minecraft", "is_savanna");
    private static final TagKey<Biome> PLAINS = tag("c", "is_plains");
    private static final TagKey<Biome> BEACH = tag("minecraft", "is_beach");
    private static final TagKey<Biome> RIVER = tag("minecraft", "is_river");
    private static final TagKey<Biome> JUNGLE = tag("minecraft", "is_jungle");
    private static final TagKey<Biome> FOREST = tag("minecraft", "is_forest");

    /** The biome has the tag in the common (c:) or the vanilla namespace: modded biomes carry one or the other. */
    static boolean is(Holder<Biome> b, TagKey<Biome> t) {
        String path = t.location().getPath();
        return b.is(t) || b.is(tag("c", path)) || b.is(tag("minecraft", path));
    }

    public static Basin basin(Holder<Biome> b) {
        if (is(b, MUSHROOM) || is(b, MOUNTAIN) || is(b, MOUNTAIN_MC) || is(b, PEAK) || is(b, HILL)) return NONE;
        if (is(b, DESERT_TAG) || b.is(net.minecraft.world.level.biome.Biomes.DESERT)) return DESERT;
        if (is(b, BADLANDS)) return new Basin(0.7f, 0.9f);
        if (is(b, DEEP_OCEAN)) return new Basin(0.55f, 1f);
        if (is(b, OCEAN)) return new Basin(0.45f, 0.85f);
        if (is(b, SWAMP)) return new Basin(0.5f, 0.8f);
        if (is(b, SNOWY) || is(b, TAIGA)) return new Basin(0.35f, 0.75f);
        if (is(b, SAVANNA) || is(b, PLAINS)) return new Basin(0.35f, 0.7f);
        if (is(b, BEACH)) return new Basin(0.3f, 0.7f);
        if (is(b, RIVER)) return new Basin(0.15f, 0.6f);
        if (is(b, JUNGLE)) return new Basin(0.2f, 0.6f);
        if (is(b, FOREST)) return new Basin(0.1f, 0.5f);
        return new Basin(0.15f, 0.5f);                          // any other (modded) biome: a few small fields
    }

    public static float richness(ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD) return 0f;
        // the land above decides, not the cave a pumpjack is built in
        BlockPos at = new BlockPos(pos.getX(), Math.max(pos.getY(), level.getSeaLevel()), pos.getZ());
        return richness(level, new ChunkPos(pos), basin(level.getBiome(at)));
    }

    /** The chunk's share of oil if it were under a desert (0.15 .. 1). */
    public static float share(ServerLevel level, ChunkPos c) {
        return richness(level, c, DESERT);
    }

    public static float richness(ServerLevel level, ChunkPos c, Basin b) {
        return richness(level.getSeed(), c, b);
    }

    /** Same from the world seed alone (structure placement has no ServerLevel yet). */
    public static float richness(long seed, ChunkPos c, Basin b) {
        if (b.abundance() <= 0) return 0f;
        float t = 1 - b.abundance();                            // the field noise must reach this
        float n = field(seed, c.x, c.z);
        if (n < t) return 0f;
        float f = t >= 1 ? 0 : (n - t) / (1 - t);                // 0 at the edge of a field, 1 at its heart
        float r = chunkJitter(seed, c);
        return Mth.clamp(b.quality() * (0.15f + 0.85f * (0.6f * f + 0.4f * r * r)), 0.15f, 1f);
    }

    /** Smooth noise (0 .. 1) over the chunk grid: oil fields a few chunks wide. */
    static float field(long seed, int cx, int cz) {
        int gx = Math.floorDiv(cx, FIELD), gz = Math.floorDiv(cz, FIELD);
        float fx = smooth((Math.floorMod(cx, FIELD) + 0.5f) / FIELD), fz = smooth((Math.floorMod(cz, FIELD) + 0.5f) / FIELD);
        float a = Mth.lerp(fx, cell(seed, gx, gz), cell(seed, gx + 1, gz));
        float b = Mth.lerp(fx, cell(seed, gx, gz + 1), cell(seed, gx + 1, gz + 1));
        return Mth.lerp(fz, a, b);
    }

    private static float smooth(float x) {
        return x * x * (3 - 2 * x);
    }

    private static float cell(long seed, int gx, int gz) {
        return RandomSource.create(seed ^ (gx * 73428767L + gz * 912931L) ^ 0x0115_EA5EL).nextFloat();
    }

    private static float chunkJitter(long seed, ChunkPos c) {
        return RandomSource.create(seed ^ (c.x * 341873128712L + c.z * 132897987541L) ^ 0x5DEECE66DL).nextFloat();
    }
}
