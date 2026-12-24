package com.jambonbeurre78.mdg.offshore;

import com.jambonbeurre78.mdg.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** One tile of the platform template. The bottom row prolongs its legs down to the real sea bed. */
public class OffshorePiece extends TemplateStructurePiece {
    private static StructurePlaceSettings settings() {
        return new StructurePlaceSettings().setIgnoreEntities(true).setKnownShape(true);
    }

    public OffshorePiece(StructureTemplateManager manager, ResourceLocation id, BlockPos pos, boolean bottom) {
        super(ModStructures.OFFSHORE_PIECE.get(), 0, manager, id, id.toString(), settings(), pos);
    }

    public OffshorePiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModStructures.OFFSHORE_PIECE.get(), tag, ctx.structureTemplateManager(), id -> settings());
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, net.minecraft.world.level.ServerLevelAccessor level, RandomSource random, BoundingBox box) {}

    private boolean bottomRow() {
        String[] p = templateName.split("_");      // ...offshore_platform_<i>_<j>_<k>
        return p.length >= 4 && p[p.length - 2].equals("0");
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox box,
                            ChunkPos chunkPos, BlockPos pivot) {
        super.postProcess(level, sm, gen, random, box, chunkPos, pivot);
        // the platform's machines, formed: each block written once, by the tile it lies in
        String[] n = templateName.split("_");
        if (n.length >= 4) {
            int ti = Integer.parseInt(n[n.length - 3]), tj = Integer.parseInt(n[n.length - 2]), tk = Integer.parseInt(n[n.length - 1]);
            BlockPos platform = templatePosition.offset(-ti * OffshorePlatformStructure.TILE, -tj * OffshorePlatformStructure.TILE, -tk * OffshorePlatformStructure.TILE);
            BoundingBox inTile = new BoundingBox(Math.max(box.minX(), boundingBox.minX()), Math.max(box.minY(), boundingBox.minY()), Math.max(box.minZ(), boundingBox.minZ()),
                    Math.min(box.maxX(), boundingBox.maxX()), Math.min(box.maxY(), boundingBox.maxY()), Math.min(box.maxZ(), boundingBox.maxZ()));
            if (inTile.maxX() >= inTile.minX() && inTile.maxZ() >= inTile.minZ() && inTile.maxY() >= inTile.minY())
                OffshoreMachines.place(level, platform, inTile, templateName.contains("offshore_platform_red_"));
        }
        // pipes and tubes below the sea line sit in the sea (no air pockets): waterlogged
        {
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            int top = Math.min(Math.min(box.maxY(), boundingBox.maxY()), level.getSeaLevel() - 1);
            for (int x = Math.max(box.minX(), boundingBox.minX()); x <= Math.min(box.maxX(), boundingBox.maxX()); x++)
                for (int z = Math.max(box.minZ(), boundingBox.minZ()); z <= Math.min(box.maxZ(), boundingBox.maxZ()); z++)
                    for (int y = Math.max(box.minY(), boundingBox.minY()); y <= top; y++) {
                        BlockState st = level.getBlockState(q.set(x, y, z));
                        if (st.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
                                && !st.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
                                && (st.getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock
                                    || st.getBlock() instanceof com.jambonbeurre78.mdg.itemtube.ItemTubeBlock
                                    || st.getBlock() instanceof com.jambonbeurre78.mdg.exhaust.ExhaustPipeBlock))
                            // (the block entity kept: a world generation region would replace it, sides and wrench settings lost)
                            com.jambonbeurre78.mdg.conn.Conn.restate(level, q, st.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true), Block.UPDATE_CLIENTS);
                    }
        }
        if (!bottomRow()) return;
        int y0 = boundingBox.minY();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = Math.max(box.minX(), boundingBox.minX()); x <= Math.min(box.maxX(), boundingBox.maxX()); x++) {
            for (int z = Math.max(box.minZ(), boundingBox.minZ()); z <= Math.min(box.maxZ(), boundingBox.maxZ()); z++) {
                BlockState leg = level.getBlockState(p.set(x, y0, z));
                if (leg.isAir() || !leg.getFluidState().isEmpty() && leg.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) continue;
                for (int y = y0 - 1; y > level.getMinBuildHeight(); y--) {
                    BlockState s = level.getBlockState(p.set(x, y, z));
                    if (!s.isAir() && !(s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) && s.getFluidState().isEmpty()
                            && !s.canBeReplaced()) break;
                    level.setBlock(p, leg, Block.UPDATE_CLIENTS);
                }
            }
        }
    }
}
