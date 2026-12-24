package com.jambonbeurre78.mdg.offshore;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.registry.ModStructures;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.Optional;

/**
 * The offshore oil platform (data/.../structure/offshore_platform_<i>_<j>_<k>.nbt, tools: pack/src/offshore_v2_export.py nbt):
 * one big template cut into a grid of TILE-sized pieces, placed unpowered in deep oceans with the legs prolonged to the sea bed.
 * The machine footprints are left empty; data/.../offshore/platform.json lists their slots. Two colour variants with the same
 * layout: grey posts (offshore_platform_*) and oxide red posts (offshore_platform_red_*), one picked per platform from the
 * structure's own random (same seed, same colour; every tile of a platform carries its variant in its template name).
 */
public class OffshorePlatformStructure extends Structure {
    public static final MapCodec<OffshorePlatformStructure> CODEC = simpleCodec(OffshorePlatformStructure::new);
    public static final int TILE = 40;
    public static final int GRID_X = 3, GRID_Y = 3, GRID_Z = 2;
    /** Size of the whole template and the height of the sea level in it (platform.json). */
    public static final int SIZE_X = 105, SIZE_Y = 116, SIZE_Z = 48, SEA_Y = 34;
    /** Where the top drive stands in the platform (platform.json "topdrive" pos x, z): the drill reads the oil under it. */
    public static final int DRIVE_X = 19, DRIVE_Z = 11;

    public OffshorePlatformStructure(StructureSettings settings) { super(settings); }

    public static ResourceLocation tile(int i, int j, int k) {
        return tile(false, i, j, k);
    }

    public static ResourceLocation tile(boolean red, int i, int j, int k) {
        return ResourceLocation.fromNamespaceAndPath(MDG.MODID, (red ? "offshore_platform_red_" : "offshore_platform_") + i + "_" + j + "_" + k);
    }

    public static int placeAll(net.minecraft.server.level.ServerLevel level, BlockPos origin) {
        return placeAll(level, origin, false);
    }

    /** Places every tile with its legs' feet at origin.y (test command and game tests); returns the number of tiles placed. */
    public static int placeAll(net.minecraft.server.level.ServerLevel level, BlockPos origin, boolean red) {
        int n = 0;
        for (int i = 0; i < GRID_X; i++)
            for (int j = 0; j < GRID_Y; j++)
                for (int k = 0; k < GRID_Z; k++) {
                    Optional<StructureTemplate> t = level.getServer().getStructureManager().get(tile(red, i, j, k));
                    if (t.isEmpty()) continue;
                    BlockPos at = origin.offset(i * TILE, j * TILE, k * TILE);
                    t.get().placeInWorld(level, at, at, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings()
                            .setIgnoreEntities(true).setKnownShape(true), level.getRandom(), 2);
                    n++;
                }
        OffshoreMachines.place(level, origin, null, red);
        return n;
    }

    /** True when a platform centred on `at` would have oil under its top drive (what the drill reads). */
    public static boolean hasOil(net.minecraft.server.level.ServerLevel level, BlockPos at) {
        BlockPos o = new BlockPos(at.getX() - SIZE_X / 2, level.getSeaLevel() - SEA_Y, at.getZ() - SIZE_Z / 2);
        return com.jambonbeurre78.mdg.machines.OilDeposit.richness(level, o.offset(DRIVE_X, SEA_Y, DRIVE_Z)) > 0
                && com.jambonbeurre78.mdg.machines.OilDeposit.richness(level, o.offset(DRIVE_X + 3, SEA_Y, DRIVE_Z + 3)) > 0;
    }

    /**
     * The command's placement, by the same rule as world generation: the platform's sea line on the sea level, centred on `at`.
     * What an earlier platform (or anything of the mod) left in the volume is cleared first, quietly: overwriting formed machines
     * would take them apart and the small pipes would be dropped into the sea. Returns the number of tiles placed.
     */
    public static int spawn(net.minecraft.server.level.ServerLevel level, BlockPos at, boolean red) {
        BlockPos origin = new BlockPos(at.getX() - SIZE_X / 2, level.getSeaLevel() - SEA_Y, at.getZ() - SIZE_Z / 2);
        clear(level, origin);
        return placeAll(level, origin, red);
    }

    /** Removes every block of the mod (machines, pipes, motors) inside the platform's volume, without taking machines apart. */
    private static void clear(net.minecraft.server.level.ServerLevel level, BlockPos origin) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        com.jambonbeurre78.mdg.genset.Multiblock.quietly(() -> {
            for (int x = 0; x < SIZE_X; x++)
                for (int z = 0; z < SIZE_Z; z++)
                    for (int y = 0; y < SIZE_Y; y++) {
                        p.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
                        if (!st.isAir() && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace().equals(MDG.MODID))
                            level.setBlock(p, p.getY() < level.getSeaLevel() ? net.minecraft.world.level.block.Blocks.WATER.defaultBlockState()
                                    : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
                    }
        });
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        ChunkPos cp = ctx.chunkPos();
        int cx = cp.getMiddleBlockX(), cz = cp.getMiddleBlockZ();
        int sea = ctx.chunkGenerator().getSeaLevel();
        // cheapest first: /locate asks every candidate chunk, and a terrain height costs far more than a biome. The biome at the
        // stub is what vanilla checks after this method anyway
        if (!biomes().contains(ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(cx), QuartPos.fromBlock(sea), QuartPos.fromBlock(cz),
                ctx.randomState().sampler()))) return Optional.empty();
        // the drill reads OilDeposit: a platform over no oil produces nothing, so it needs an oil field under its footprint (1.5.1)
        // the drill reads the oil under ITS chunk: check the corners of the top drive's footprint (and the centre)
        int[][] probes = {{cx, cz}, {cx - SIZE_X / 2 + DRIVE_X, cz - SIZE_Z / 2 + DRIVE_Z}, {cx - SIZE_X / 2 + DRIVE_X + 3, cz - SIZE_Z / 2 + DRIVE_Z + 3}};
        for (int[] q : probes) {
            var biome = ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(q[0]), QuartPos.fromBlock(sea), QuartPos.fromBlock(q[1]), ctx.randomState().sampler());
            if (com.jambonbeurre78.mdg.machines.OilDeposit.richness(ctx.seed(), new ChunkPos(new BlockPos(q[0], sea, q[1])), com.jambonbeurre78.mdg.machines.OilDeposit.basin(biome)) <= 0) return Optional.empty();
        }
        // all of the footprint must be deep water: sample the corners, the edges' middles and the centre
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int floor = ctx.chunkGenerator().getBaseHeight(cx + dx * SIZE_X / 2, cz + dz * SIZE_Z / 2,
                        Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
                if (floor > sea - 14) return Optional.empty();
            }
        }
        BlockPos origin = new BlockPos(cx - SIZE_X / 2, sea - SEA_Y, cz - SIZE_Z / 2);
        boolean red = ctx.random().nextBoolean();
        return Optional.of(new GenerationStub(new BlockPos(cx, sea, cz), builder -> {
            for (int i = 0; i < GRID_X; i++)
                for (int j = 0; j < GRID_Y; j++)
                    for (int k = 0; k < GRID_Z; k++) {
                        ResourceLocation id = tile(red, i, j, k);
                        Optional<StructureTemplate> t = ctx.structureTemplateManager().get(id);
                        if (t.isEmpty()) continue;
                        builder.addPiece(new OffshorePiece(ctx.structureTemplateManager(), id,
                                origin.offset(i * TILE, j * TILE, k * TILE), j == 0));
                    }
        }));
    }

    @Override
    public StructureType<?> type() { return ModStructures.OFFSHORE_TYPE.get(); }
}
