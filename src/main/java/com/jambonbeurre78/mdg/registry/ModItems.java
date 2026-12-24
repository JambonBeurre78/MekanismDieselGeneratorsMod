package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.ConstructionBlock;
import com.jambonbeurre78.mdg.genset.WrenchItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

public final class ModItems {
    private ModItems() {}

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MDG.MODID);

    /** Everything shown in the creative tab, in order. */
    public static final List<DeferredItem<? extends Item>> TAB = new ArrayList<>();

    public static final DeferredItem<WrenchItem> WRENCH = add(ITEMS.register("genset_wrench",
            () -> new WrenchItem(new Item.Properties().stacksTo(1))));

    public static final DeferredItem<com.jambonbeurre78.mdg.item.JerrycanItem> JERRYCAN = ITEMS.register("jerrycan",
            () -> new com.jambonbeurre78.mdg.item.JerrycanItem(new Item.Properties()));

    // shows a machine's pattern as a hologram and builds it from the inventory
    public static final DeferredItem<com.jambonbeurre78.mdg.item.BlueprintItem> BLUEPRINT = add(ITEMS.register("machine_blueprint",
            () -> new com.jambonbeurre78.mdg.item.BlueprintItem(new Item.Properties().stacksTo(1))));

    // engine components (crafting parts of the construction blocks)
    public static final DeferredItem<Item> ENGINE_PISTON = add(ITEMS.registerSimpleItem("engine_piston"));
    public static final DeferredItem<Item> CONNECTING_ROD = add(ITEMS.registerSimpleItem("connecting_rod"));
    public static final DeferredItem<Item> FUEL_PUMP = add(ITEMS.registerSimpleItem("fuel_pump"));
    public static final DeferredItem<Item> WATER_PUMP = add(ITEMS.registerSimpleItem("water_pump"));
    /** Oil can: tops up a quarter of an engine's sump. */
    public static final DeferredItem<Item> ENGINE_OIL = add(ITEMS.registerSimpleItem("engine_oil", new Item.Properties().stacksTo(16)));

    /** Press cake of the oil press: compostable, so it feeds the digester. */
    public static final DeferredItem<Item> PRESS_CAKE = add(ITEMS.registerSimpleItem("press_cake"));
    // refinery by-products: petroleum coke (coker; burns like coal coke) and sulphur (Claus unit)
    public static final DeferredItem<Item> PETROLEUM_COKE = add(ITEMS.registerSimpleItem("petroleum_coke"));
    public static final DeferredItem<Item> SULFUR = add(ITEMS.registerSimpleItem("sulfur"));
    // refinery, second lot: sulphur granules (granulator, c:dusts/sulfur for the other mods' recipes) and the oily sludge of
    // the waste water treatment (burns a little, compostable)
    public static final DeferredItem<Item> SULFUR_GRANULES = add(ITEMS.registerSimpleItem("sulfur_granules"));
    public static final DeferredItem<Item> OILY_SLUDGE = add(ITEMS.registerSimpleItem("oily_sludge"));

    public static final DeferredItem<com.jambonbeurre78.mdg.item.EarDefendersItem> EAR_DEFENDERS = add(ITEMS.register("ear_defenders",
            () -> new com.jambonbeurre78.mdg.item.EarDefendersItem(com.jambonbeurre78.mdg.item.EarDefendersItem.MATERIAL, new Item.Properties())));

    // HV overhead lines (hv/): wire, insulators, kits that place a pylon or a transformer
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvWireItem> HV_WIRE = add(ITEMS.register("hv_wire",
            () -> new com.jambonbeurre78.mdg.hv.HvWireItem(new Item.Properties())));
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvConnectorItem> HV_PIN = connector("hv_pin", com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.PIN);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvConnectorItem> HV_HANG = connector("hv_hang", com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.HANG_BOT);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvConnectorItem> HV_EARTH = connector("hv_earth", com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.EARTH);

    private static DeferredItem<com.jambonbeurre78.mdg.hv.HvConnectorItem> connector(String id, com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind k) {
        return add(ITEMS.register(id, () -> new com.jambonbeurre78.mdg.hv.HvConnectorItem(ModBlocks.HV_CONNECTOR.get(), k, new Item.Properties())));
    }

    private static DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> kit(String id, String template, int up, boolean large) {
        return add(ITEMS.register(id, () -> new com.jambonbeurre78.mdg.hv.HvKitItem(new Item.Properties().stacksTo(1), template, up, large)));
    }

    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> HV_PYLON_KIT_SMALL = kit("hv_pylon_kit_small", com.jambonbeurre78.mdg.hv.HvTemplate.SMALL, -1, false);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> HV_PYLON_KIT_MEDIUM = kit("hv_pylon_kit_medium", com.jambonbeurre78.mdg.hv.HvTemplate.MEDIUM, -1, false);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> HV_PYLON_KIT_LARGE = kit("hv_pylon_kit_large", com.jambonbeurre78.mdg.hv.HvTemplate.LARGE, -1, true);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> HV_PYLON_KIT_XL = kit("hv_pylon_kit_xl", com.jambonbeurre78.mdg.hv.HvTemplate.XL, -1, true);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> HV_TRANSFORMER_KIT_UP_SMALL = kit("hv_transformer_kit_up_small", com.jambonbeurre78.mdg.hv.HvTemplate.STEP_UP, 1, false);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> HV_TRANSFORMER_KIT_UP_LARGE = kit("hv_transformer_kit_up_large", com.jambonbeurre78.mdg.hv.HvTemplate.STEP_UP, 1, true);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> HV_TRANSFORMER_KIT_DOWN_SMALL = kit("hv_transformer_kit_down_small", com.jambonbeurre78.mdg.hv.HvTemplate.STEP_DOWN, 0, false);
    public static final DeferredItem<com.jambonbeurre78.mdg.hv.HvKitItem> HV_TRANSFORMER_KIT_DOWN_LARGE = kit("hv_transformer_kit_down_large", com.jambonbeurre78.mdg.hv.HvTemplate.STEP_DOWN, 0, true);

    static {
        for (var b : ModBlocks.HV_TERMINALS) add(ITEMS.registerSimpleBlockItem(b));
        for (DeferredBlock<ConstructionBlock> b : ModBlocks.constructionBlocks().values()) add(ITEMS.registerSimpleBlockItem(b));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.EXHAUST_PIPE));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.EXHAUST_PIPE_INSULATED));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.EXHAUST_STACK));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.EXHAUST_OUTLET));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.EXHAUST_BULKHEAD));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.EXHAUST_SILENCER));
        for (var row : ModBlocks.FLUID_PIPES) for (var b : row) add(ITEMS.registerSimpleBlockItem(b));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.ITEM_TUBE));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.ITEM_FILTER));
        for (var row : ModBlocks.POWER_CABLES) for (var b : row) add(ITEMS.registerSimpleBlockItem(b));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.LOAD_BANK));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.MECHANIC_WORKBENCH));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.CONTROL_DESK));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.INDUSTRIAL_CASING));
        for (var b : ModBlocks.cabinets()) add(ITEMS.registerSimpleBlockItem(b));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.TANK_CONTROLLER));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.TANK_VALVE));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.COOLING_TOWER_CASING));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.COOLING_TOWER_VALVE));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.COOLING_TOWER_CONTROLLER));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.COOLING_TOWER_LOUVER));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.COOLING_TOWER_FILL));
        // legacy since 1.5.1 (the compact twin-turbo multiblock replaces it): still registered so placed ones keep working,
        // no recipe, not in the creative tab
        ITEMS.register("portable_genset", () -> new com.jambonbeurre78.mdg.machines.PortableGensetItem(ModBlocks.PORTABLE_GENSET.get(),
                new Item.Properties().stacksTo(1)));
        add(ITEMS.registerSimpleBlockItem(ModBlocks.FUEL_DISPENSER));
        add(JERRYCAN);
        for (var b : ModBlocks.FUEL_MACHINES) add(ITEMS.registerSimpleBlockItem(b));
        for (var b : ModBlocks.OFFSHORE.values()) add(ITEMS.registerSimpleBlockItem(b));
        for (var b : ModBlocks.LIGHTS) add(ITEMS.registerSimpleBlockItem(b));
        for (String m : ModBlocks.ORE_METALS) {
            add(ITEMS.registerSimpleBlockItem(ModBlocks.ORE_BLOCKS.get(m + "_ore")));
            add(ITEMS.registerSimpleBlockItem(ModBlocks.ORE_BLOCKS.get("deepslate_" + m + "_ore")));
            add(ITEMS.registerSimpleItem("raw_" + m));
            add(ITEMS.registerSimpleBlockItem(ModBlocks.ORE_BLOCKS.get("block_raw_" + m)));
            add(ITEMS.registerSimpleItem("ingot_" + m));
            add(ITEMS.registerSimpleItem("nugget_" + m));
            add(ITEMS.registerSimpleBlockItem(ModBlocks.ORE_BLOCKS.get("block_" + m)));
        }
    }

    /** Community engines (not in TAB: the creative tab shows one per data pack definition). */
    public static final DeferredItem<com.jambonbeurre78.mdg.community.CommunityEngineItem> COMMUNITY_ENGINE = ITEMS.register("community_engine",
            () -> new com.jambonbeurre78.mdg.community.CommunityEngineItem(ModBlocks.COMMUNITY_ENGINE.get(), new Item.Properties().stacksTo(1)));

    private static <T extends Item> DeferredItem<T> add(DeferredItem<T> item) {
        TAB.add(item);
        return item;
    }
}
