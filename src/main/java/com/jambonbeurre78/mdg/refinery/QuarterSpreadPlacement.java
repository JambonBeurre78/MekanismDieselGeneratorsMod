package com.jambonbeurre78.mdg.refinery;

import com.jambonbeurre78.mdg.registry.ModStructures;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

import java.util.Optional;

/**
 * A random spread placement moved by a fixed number of chunks. A structure start only reaches the chunks within 8 chunks of
 * it (ChunkGenerator.createReferences): the 320 x 284 refinery site is cut into four quarters, each a structure of its own
 * started near its own centre. Their four structure sets share spacing, separation and salt, so they draw the same chunk in
 * every region of the grid (linear spread); each one then starts `chunk_offset` chunks away from it. Frequency and exclusion zone are
 * tested on that shared chunk, so the four quarters always agree.
 */
public class QuarterSpreadPlacement extends RandomSpreadStructurePlacement {
    public static final MapCodec<QuarterSpreadPlacement> CODEC = RecordCodecBuilder.<QuarterSpreadPlacement>mapCodec(i -> placementCodec(i)
            .and(i.group(
                    Codec.intRange(0, 4096).fieldOf("spacing").forGetter(RandomSpreadStructurePlacement::spacing),
                    Codec.intRange(0, 4096).fieldOf("separation").forGetter(RandomSpreadStructurePlacement::separation),
                    Vec3i.offsetCodec(16).fieldOf("chunk_offset").forGetter(QuarterSpreadPlacement::chunkOffset)))
            .apply(i, QuarterSpreadPlacement::new))
            .validate(p -> p.spacing() <= p.separation() ? com.mojang.serialization.DataResult.error(() -> "Spacing has to be larger than separation")
                    : com.mojang.serialization.DataResult.success(p));

    private final Vec3i chunkOffset;

    public QuarterSpreadPlacement(Vec3i locateOffset, FrequencyReductionMethod reduction, float frequency, int salt,
                                  Optional<ExclusionZone> exclusion, int spacing, int separation, Vec3i chunkOffset) {
        super(locateOffset, reduction, frequency, salt, exclusion, spacing, separation, RandomSpreadType.LINEAR);
        this.chunkOffset = chunkOffset;
    }

    public Vec3i chunkOffset() { return chunkOffset; }

    /** The chunk the four quarters share (the plain random spread's chunk). */
    public ChunkPos sharedChunk(long seed, int x, int z) {
        return super.getPotentialStructureChunk(seed, x - chunkOffset.getX(), z - chunkOffset.getZ());
    }

    @Override
    public ChunkPos getPotentialStructureChunk(long seed, int x, int z) {
        ChunkPos c = sharedChunk(seed, x, z);
        return new ChunkPos(c.x + chunkOffset.getX(), c.z + chunkOffset.getZ());
    }

    @Override
    public boolean isStructureChunk(ChunkGeneratorStructureState state, int x, int z) {
        int sx = x - chunkOffset.getX(), sz = z - chunkOffset.getZ();
        return isPlacementChunk(state, x, z) && applyAdditionalChunkRestrictions(sx, sz, state.getLevelSeed())
                && applyInteractionsWithOtherStructures(state, sx, sz);
    }

    @Override
    public StructurePlacementType<?> type() { return ModStructures.QUARTER_SPREAD.get(); }
}
