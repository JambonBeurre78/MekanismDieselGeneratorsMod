package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.offshore.OffshorePiece;
import com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModStructures {
    private ModStructures() {}

    public static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, MDG.MODID);
    public static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, MDG.MODID);
    public static final DeferredRegister<net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType<?>> PLACEMENTS =
            DeferredRegister.create(Registries.STRUCTURE_PLACEMENT, MDG.MODID);

    public static final DeferredHolder<StructureType<?>, StructureType<OffshorePlatformStructure>> OFFSHORE_TYPE =
            TYPES.register("offshore_platform", () -> () -> OffshorePlatformStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> OFFSHORE_PIECE =
            PIECES.register("offshore_platform", () -> (StructurePieceType) OffshorePiece::new);

    // generated HV lines (hv/): the structure, its pylon / yard piece
    public static final DeferredHolder<StructureType<?>, StructureType<com.jambonbeurre78.mdg.hv.HvLineStructure>> HV_LINE_TYPE =
            TYPES.register("hv_line", () -> () -> com.jambonbeurre78.mdg.hv.HvLineStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> HV_PIECE =
            PIECES.register("hv_line", () -> (StructurePieceType) com.jambonbeurre78.mdg.hv.HvPiece::new);

    // the refinery site (refinery/): four quarter structures of one type, their tiles, their ground levelling, their placement
    public static final DeferredHolder<StructureType<?>, StructureType<com.jambonbeurre78.mdg.refinery.RefinerySiteStructure>> REFINERY_SITE_TYPE =
            TYPES.register("refinery_site", () -> () -> com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> REFINERY_SITE_PIECE =
            PIECES.register("refinery_site", () -> (StructurePieceType) com.jambonbeurre78.mdg.refinery.RefinerySitePiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> REFINERY_GROUND_PIECE =
            PIECES.register("refinery_ground", () -> (StructurePieceType) com.jambonbeurre78.mdg.refinery.RefineryGroundPiece::new);
    public static final DeferredHolder<net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType<?>,
            net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType<com.jambonbeurre78.mdg.refinery.QuarterSpreadPlacement>> QUARTER_SPREAD =
            PLACEMENTS.register("quarter_spread", () -> () -> com.jambonbeurre78.mdg.refinery.QuarterSpreadPlacement.CODEC);
    // the hillside power station (hillplant/): one structure, one piece (earthworks, content, pipeline)
    public static final DeferredHolder<StructureType<?>, StructureType<com.jambonbeurre78.mdg.hillplant.HillPlantStructure>> HILL_PLANT_TYPE =
            TYPES.register("hill_plant", () -> () -> com.jambonbeurre78.mdg.hillplant.HillPlantStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> HILL_PLANT_PIECE =
            PIECES.register("hill_plant", () -> (StructurePieceType) com.jambonbeurre78.mdg.hillplant.HillPlantPiece::new);
    // the refinery's optional Chipped / Rechiseled decoration, applied while its tiles are placed
    public static final DeferredRegister<net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType<?>> PROCESSORS =
            DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, MDG.MODID);
    public static final DeferredHolder<net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType<?>,
            net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType<com.jambonbeurre78.mdg.refinery.RefineryStyleProcessor>> REFINERY_STYLE =
            PROCESSORS.register("refinery_style", () -> () -> com.jambonbeurre78.mdg.refinery.RefineryStyleProcessor.CODEC);
}
