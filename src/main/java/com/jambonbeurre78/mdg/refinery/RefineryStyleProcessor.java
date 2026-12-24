package com.jambonbeurre78.mdg.refinery;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * Optional decoration of the refinery site with Chipped / Rechiseled blocks (soft: only when the mod is loaded, the
 * templates keep their vanilla blocks otherwise). Rules by block and height above the site ground: the gallery walls and
 * floor, the pads, the walls above the ground, the building facades. Rechiseled wins over Chipped where both apply.
 */
public class RefineryStyleProcessor extends StructureProcessor {
    public static final MapCodec<RefineryStyleProcessor> CODEC = MapCodec.unit(() -> new RefineryStyleProcessor(0));

    /** Site height of the template's local y 0 (tile j * tile size - blocks under the ground). */
    private final int yOffset;

    public RefineryStyleProcessor(int yOffset) {
        this.yOffset = yOffset;
    }

    private static Block block(String mod, String id) {
        if (!ModList.get().isLoaded(mod)) return null;
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(mod, id)).orElse(null);
    }

    /** The replacement for a block at site height y, or null to keep it. */
    @Nullable
    public static Block styled(Block b, int y) {
        Block r = null;
        if (b == Blocks.LIGHT_GRAY_CONCRETE) {
            if (y <= -7) r = block("chipped", "light_gray_concrete_tiles");           // gallery floor
            else if (y < 0) r = block("chipped", "sanded_deepslate");                 // gallery walls and roof (the user's pick)
            else if (y == 0) {
                r = block("chipped", "sanded_andesite");                              // pads under the units (the user's pick)
                if (r == null) r = block("rechiseled", "stone_big_tiles");
            } else r = block("chipped", "light_gray_concrete_bricks");                // walls, bunds, plinths
        } else if (b == Blocks.WHITE_CONCRETE && y > 0) {
            r = block("chipped", "bordered_bricks");                                  // building facades: bricks
            if (r == null) r = Blocks.BRICKS;                                         // (vanilla bricks without Chipped)
        } else if (b == Blocks.POLISHED_DEEPSLATE && y == 0) {
            r = block("chipped", "sanded_deepslate");                                 // building plots and site roads
        } else if (b == Blocks.SMOOTH_STONE) {
            r = block("chipped", "smooth_stone_mini_tiles");
        }
        return r;
    }

    @Nullable
    @Override
    public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos,
                                                             StructureTemplate.StructureBlockInfo original,
                                                             StructureTemplate.StructureBlockInfo current,
                                                             StructurePlaceSettings settings) {
        Block r = styled(current.state().getBlock(), original.pos().getY() + yOffset);
        if (r == null) return current;
        return new StructureTemplate.StructureBlockInfo(current.pos(), r.defaultBlockState(), current.nbt());
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return com.jambonbeurre78.mdg.registry.ModStructures.REFINERY_STYLE.get();
    }
}
