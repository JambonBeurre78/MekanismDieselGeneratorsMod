package com.jambonbeurre78.mdg.datagen;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import com.jambonbeurre78.mdg.genset.ControllerCategory;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.data.recipes.ShapelessRecipeBuilder;
import net.minecraft.data.recipes.SimpleCookingRecipeBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Recipes, one per item and without conditions (Almost Unified in Twogether treats two shaped
 * recipes with the same result as duplicates and keeps only one). The keys use the common tags of
 * the Twogether mods, ingots and Mekanism items only (steel, iron and copper ingots, Mekanism circuits);
 * no plates or wires. Metals only through their c: tags (no vanilla stand-in: tin, aluminum and platinum come from this mod's ores).
 * Progression: all gensets share the frame / casing / cylinder / radiator / winding / panel blocks;
 * the bigger the engine, the more blocks it needs (6 cyl 72, V8 63 + bigger generator, V12 108,
 * V16 449 with the turbo, ventilation and tank blocks, which need elite circuits).
 */
public class ModRecipeProvider extends RecipeProvider {
    public ModRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup) {
        super(output, lookup);
    }

    /**
     * A key of a recipe: the tags of the mods, then plain items, all accepted (vanilla ingredient
     * array). One recipe per item with no conditions: Almost Unified (Twogether) merges recipes with
     * the same result and drops the others, conditions included.
     */
    private record Ingr(List<TagKey<Item>> tags, List<ItemLike> items) {
        Ingredient ingredient() {
            List<Ingredient.Value> values = new ArrayList<>();
            for (TagKey<Item> t : tags) values.add(new Ingredient.TagValue(t));
            for (ItemLike i : items) values.add(new Ingredient.ItemValue(new net.minecraft.world.item.ItemStack(i)));
            return Ingredient.fromValues(values.stream());
        }
    }

    private static TagKey<Item> c(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    /** Tag, or else a plain item for packs without the tag. */
    private static Ingr t(String path, ItemLike fallback) { return new Ingr(List.of(c(path)), List.of(fallback)); }

    /** A tag of this mod (data/<modid>/tags/item). */
    private static Ingr own(String path) {
        return new Ingr(List.of(TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(com.jambonbeurre78.mdg.MDG.MODID, path))), List.of());
    }

    /** A dye by its common tag (c:dyes/<colour>). */
    private static Ingr dye(String colour, ItemLike fallback) { return t("dyes/" + colour, fallback); }

    private static Ingr dyeNamed(String colour) {
        return dye(colour, net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(colour + "_dye")));
    }

    /** Tags only. */
    private static Ingr tags(String... paths) {
        List<TagKey<Item>> l = new ArrayList<>();
        for (String p : paths) l.add(c(p));
        return new Ingr(l, List.of());
    }

    // ingots and Mekanism items only: no plates, no wires
    // steel through the mod's own tag: c:ingots/steel (Mekanism, TFMG, MI...) or, in Create packs without a steel mod,
    // Create brass ingots; the fuel tank block takes a steel block or a Create fluid tank
    private static final Ingr STEEL = own("steel");
    private static final Ingr IRON = tags("ingots/iron");
    private static final Ingr COPPER = tags("ingots/copper");
    private static final Ingr CIRCUIT_BASIC = t("circuits/basic", Items.REDSTONE);
    private static final Ingr CIRCUIT_ADVANCED = t("circuits/advanced", Items.COMPARATOR);
    private static final Ingr CIRCUIT_ELITE = t("circuits/elite", Items.OBSERVER);
    private static final Ingr BUCKET = t("buckets/empty", Items.BUCKET);
    private static final Ingr GLASS = t("glass_blocks", Items.GLASS);
    private static final Ingr PANE = t("glass_panes", Items.GLASS_PANE);
    private static final Ingr REDSTONE = tags("dusts/redstone");
    private static final Ingr REDSTONE_BLOCK = tags("storage_blocks/redstone");
    private static final Ingr STONE = t("stones", Items.STONE);
    private static final Ingr STEEL_BLOCK = own("fuel_tank_core");

    @Override
    protected void buildRecipes(RecipeOutput out) {
        ItemLike frame = ModBlocks.construction('F');
        ItemLike piston = ModItems.ENGINE_PISTON.get(), rod = ModItems.CONNECTING_ROD.get();
        ItemLike fuelPump = ModItems.FUEL_PUMP.get(), waterPump = ModItems.WATER_PUMP.get();
        // engine components
        shaped(out, piston, 2, new String[]{"SSS", "S S", " I "}, Map.of('S', STEEL, 'I', IRON));
        shaped(out, rod, 2, new String[]{"  S", " S ", "S  "}, Map.of('S', STEEL));
        shaped(out, fuelPump, 1, new String[]{"PBP", "XCX", "PPP"},
                Map.of('P', STEEL, 'B', BUCKET, 'X', item(piston), 'C', CIRCUIT_BASIC));
        shaped(out, waterPump, 1, new String[]{"PBP", "WCW", "PPP"},
                Map.of('P', COPPER, 'B', BUCKET, 'W', COPPER, 'C', CIRCUIT_BASIC));
        shaped(out, ModItems.ENGINE_OIL.get(), 2, new String[]{" I ", "ISI", " I "},
                Map.of('I', IRON, 'S', t("fuels/bio", Items.WHEAT_SEEDS)));
        shaped(out, ModItems.EAR_DEFENDERS.get(), 1, new String[]{"III", "W W", "Y Y"},
                Map.of('I', IRON, 'W', new Ingr(List.of(net.minecraft.tags.ItemTags.WOOL), List.of()), 'Y', dye("yellow", Items.YELLOW_DYE)));
        // machine blueprint: paper and blue dye (cheap: it only helps building)
        shaped(out, ModItems.BLUEPRINT.get(), 1, new String[]{"PBP"}, Map.of('P', item(Items.PAPER), 'B', dye("blue", Items.BLUE_DYE)));
        shaped(out, ModItems.WRENCH.get(), 1, new String[]{" S ", " SS", "S  "}, Map.of('S', STEEL));
        shaped(out, frame, 4, new String[]{"SPS", "P P", "SPS"}, Map.of('S', STEEL, 'P', IRON));
        shaped(out, ModBlocks.construction('E'), 2, new String[]{"PPP", "PFP", "PUP"},
                Map.of('P', STEEL, 'F', item(frame), 'U', item(fuelPump)));
        shaped(out, ModBlocks.construction('C'), 2, new String[]{"PXP", "RFR", "PXP"},
                Map.of('P', STEEL, 'X', item(piston), 'R', item(rod), 'F', item(frame)));
        shaped(out, ModBlocks.construction('R'), 2, new String[]{"CCC", "BFB", "CUC"},
                Map.of('C', COPPER, 'B', item(Items.IRON_BARS), 'F', item(frame), 'U', item(waterPump)));
        shaped(out, ModBlocks.construction('G'), 2, new String[]{"WWW", "WFW", "WCW"},
                Map.of('W', COPPER, 'C', CIRCUIT_BASIC, 'F', item(frame)));
        shaped(out, ModBlocks.construction('P'), 1, new String[]{"GCG", "RFR", "PCP"},
                Map.of('G', PANE, 'C', CIRCUIT_ADVANCED, 'R', REDSTONE, 'P', STEEL, 'F', item(frame)));
        // controllers by machine category (genset/ControllerCategory): the generic panel dyed with the category colour
        Map<ControllerCategory, String> dyes = Map.of(ControllerCategory.POWER, "green", ControllerCategory.PROCESS, "blue",
                ControllerCategory.STORAGE, "orange", ControllerCategory.UTILITIES, "cyan",
                ControllerCategory.OFFSHORE, "yellow", ControllerCategory.MOTOR, "purple");
        for (ControllerCategory cat : ControllerCategory.values()) {
            shaped(out, ModBlocks.construction(cat.symbol), 1, new String[]{"PD"},
                    Map.of('P', item(ModBlocks.construction(ControllerCategory.GENERIC)), 'D', dyeNamed(dyes.get(cat))));
        }
        // petrol V8 cylinders: lighter, iron, red paint
        shaped(out, ModBlocks.construction('S'), 2, new String[]{"PXP", "RFR", "PDP"},
                Map.of('P', IRON, 'X', item(piston), 'R', item(rod), 'F', item(frame), 'D', dye("red", Items.RED_DYE)));
        // V16 only: the high tier
        shaped(out, ModBlocks.construction('T'), 2, new String[]{"PEP", "SFS", "PEP"},
                Map.of('P', STEEL, 'E', CIRCUIT_ELITE, 'S', STEEL, 'F', item(frame)));
        shaped(out, ModBlocks.construction('A'), 2, new String[]{"BBB", "BFB", "BEB"},
                Map.of('B', item(Items.IRON_BARS), 'E', CIRCUIT_ELITE, 'F', item(frame)));
        shaped(out, ModBlocks.construction('D'), 2, new String[]{"PGP", "GKG", "PGP"},
                Map.of('P', STEEL, 'G', GLASS, 'K', STEEL_BLOCK));
        // ports
        shaped(out, ModBlocks.construction('L'), 1, new String[]{" U ", "CFC", " P "},
                Map.of('U', item(fuelPump), 'C', CIRCUIT_BASIC, 'F', item(frame), 'P', STEEL));
        shaped(out, ModBlocks.construction('W'), 1, new String[]{"WRW", "CFC", "WRW"},
                Map.of('W', COPPER, 'R', REDSTONE_BLOCK, 'C', CIRCUIT_ADVANCED, 'F', item(frame)));
        shaped(out, ModBlocks.construction('B'), 1, new String[]{" U ", "CFC", " I "},
                Map.of('U', item(waterPump), 'C', CIRCUIT_BASIC, 'F', item(frame), 'I', item(Items.ICE)));
        shaped(out, ModBlocks.construction('H'), 1, new String[]{" B ", "CFC", " M "},
                Map.of('B', BUCKET, 'C', CIRCUIT_BASIC, 'F', item(frame), 'M', item(Items.MAGMA_BLOCK)));
        shaped(out, ModBlocks.construction('V'), 1, new String[]{" U ", "CFC", " K "},
                Map.of('U', item(waterPump), 'C', CIRCUIT_ADVANCED, 'F', item(frame), 'K', item(Items.CAULDRON)));
        // drive end of the three-phase motor: a bearing (steel, iron) on the frame
        shaped(out, ModBlocks.construction('K'), 1, new String[]{"PIP", "IFI", "PIP"},
                Map.of('P', STEEL, 'I', IRON, 'F', item(frame)));
        shaped(out, ModBlocks.construction('O'), 1, new String[]{" O ", "CFC", " P "},
                Map.of('O', item(ModItems.ENGINE_OIL.get()), 'C', CIRCUIT_BASIC, 'F', item(frame), 'P', STEEL));
        // process machine ports
        shaped(out, ModBlocks.construction('I'), 1, new String[]{" H ", "CFC", " P "},
                Map.of('H', item(Items.HOPPER), 'C', CIRCUIT_BASIC, 'F', item(frame), 'P', STEEL));
        shaped(out, ModBlocks.construction('Y'), 1, new String[]{" B ", "CFC", " K "},
                Map.of('B', BUCKET, 'C', CIRCUIT_BASIC, 'F', item(frame), 'K', COPPER));
        shaped(out, ModBlocks.construction('Q'), 1, new String[]{" B ", "CFC", " P "},
                Map.of('B', BUCKET, 'C', CIRCUIT_BASIC, 'F', item(frame), 'P', STEEL));
        shaped(out, ModBlocks.construction('N'), 1, new String[]{"WRW", "CFC", "WRW"},
                Map.of('W', COPPER, 'R', REDSTONE, 'C', CIRCUIT_BASIC, 'F', item(frame)));
        // (the one-block portable genset has no recipe since 1.5.1: the compact twin-turbo multiblock replaces it)
        // fuel production machines
        for (var b : ModBlocks.FUEL_MACHINES) {
            switch (b.getId().getPath()) {
                case "refinery" -> shaped(out, b.get(), 1, new String[]{"PTP", "CFC", "PKP"},
                        Map.of('P', STEEL, 'T', item(ModBlocks.construction('D')), 'C', CIRCUIT_ADVANCED, 'F', item(frame), 'K', item(Items.BLAST_FURNACE)));
                case "oil_press" -> shaped(out, b.get(), 1, new String[]{"PHP", "XFX", "PUP"},
                        Map.of('P', STEEL, 'H', item(Items.HOPPER), 'X', item(piston), 'F', item(frame), 'U', item(fuelPump)));
                case "biodiesel_reactor" -> shaped(out, b.get(), 1, new String[]{"PGP", "CFC", "PUP"},
                        Map.of('P', STEEL, 'G', GLASS, 'C', CIRCUIT_BASIC, 'F', item(frame), 'U', item(fuelPump)));
                case "oil_pumpjack" -> shaped(out, b.get(), 1, new String[]{"PPP", "XFX", "PUP"},
                        Map.of('P', STEEL, 'X', item(piston), 'F', item(frame), 'U', item(fuelPump)));
                default -> shaped(out, b.get(), 1, new String[]{"PBP", "CFC", "PUP"},
                        Map.of('P', STEEL, 'B', BUCKET, 'C', CIRCUIT_BASIC, 'F', item(frame), 'U', item(fuelPump)));
            }
        }
        // exhaust line
        shaped(out, ModBlocks.EXHAUST_PIPE.get(), 8, new String[]{"PPP", "   ", "PPP"}, Map.of('P', STEEL));
        shaped(out, ModBlocks.EXHAUST_PIPE_INSULATED.get(), 4, new String[]{" W ", "WPW", " W "},
                Map.of('W', item(Items.WHITE_WOOL), 'P', item(ModBlocks.EXHAUST_PIPE.get())));
        shaped(out, ModBlocks.EXHAUST_STACK.get(), 1, new String[]{"P P", "P P", "PXP"},
                Map.of('P', STEEL, 'X', item(ModBlocks.EXHAUST_PIPE.get())));
        // horizontal outlet: the stack's steel shell lying on its side
        shaped(out, ModBlocks.EXHAUST_OUTLET.get(), 1, new String[]{" P", "XP", " P"},
                Map.of('P', STEEL, 'X', item(ModBlocks.EXHAUST_PIPE.get())));
        // wall bulkhead: a pipe through a steel wall plate; silencer: a steel can with baffles (iron bars)
        shaped(out, ModBlocks.EXHAUST_BULKHEAD.get(), 2, new String[]{"PSP", "SXS", "PSP"},
                Map.of('P', STEEL, 'S', STONE, 'X', item(ModBlocks.EXHAUST_PIPE.get())));
        shaped(out, ModBlocks.EXHAUST_SILENCER.get(), 1, new String[]{"PBP", "XWX", "PBP"},
                Map.of('P', STEEL, 'B', item(Items.IRON_BARS), 'X', item(ModBlocks.EXHAUST_PIPE.get()), 'W', item(Items.WHITE_WOOL)));
        // fluid pipes: tiny ones from ingots round a glass pane, each size from two of the size below (GregTech's tiers)
        for (int j = 0; j < 3; j++) {
            Ingr ingot = j == 0 ? IRON : j == 1 ? COPPER : STEEL;
            shaped(out, ModBlocks.fluidPipe(0, j), 6, new String[]{"PGP"}, Map.of('P', ingot, 'G', PANE));
            for (int i = 1; i < 5; i++) {
                shaped(out, ModBlocks.fluidPipe(i, j), 1, new String[]{"TT"}, Map.of('T', item(ModBlocks.fluidPipe(i - 1, j))));
            }
        }
        // item tubes: steel tubes; the filter adds a hopper and a circuit, the blower (Create only) a propeller and an advanced circuit
        shaped(out, ModBlocks.ITEM_TUBE.get(), 4, new String[]{"P P", "P P"}, Map.of('P', STEEL));
        shaped(out, ModBlocks.ITEM_FILTER.get(), 1, new String[]{"PCP", "THT", "PPP"},
                Map.of('P', STEEL, 'C', CIRCUIT_BASIC, 'T', item(ModBlocks.ITEM_TUBE.get()), 'H', item(Items.HOPPER)));
        shaped(out.withConditions(new net.neoforged.neoforge.common.conditions.ModLoadedCondition("create")),
                com.jambonbeurre78.mdg.compat.create.CreateCompat.ITEM_BLOWER.get(), 1, new String[]{" F ", "TCT", "PPP"},
                Map.of('P', STEEL, 'C', CIRCUIT_ADVANCED, 'T', item(ModBlocks.ITEM_TUBE.get()),
                        'F', item(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", "propeller")))));
        // power cables: 1x = a metal ingot between two strips of insulation (dried kelp or black wool), 3 cables; each
        // thickness from two of the one below (GregTech's 2x / 4x / 8x / 16x); metal = tier: tin LV, copper MV, gold HV,
        // aluminium EV, platinum IV (all from c:ingots/<metal>; the mod has its own ores for tin, aluminium and platinum)
        Ingr rubber = new Ingr(List.of(), List.of(Items.DRIED_KELP, Items.BLACK_WOOL));
        Ingr[] metals = {tags("ingots/tin"), COPPER, tags("ingots/gold"),
                tags("ingots/aluminum"), tags("ingots/platinum")};
        for (int i = 0; i < 5; i++) {
            shaped(out, ModBlocks.powerCable(i, 0), 3, new String[]{"KMK"}, Map.of('K', rubber, 'M', metals[i]));
            for (int j = 1; j < 5; j++) {
                shaped(out, ModBlocks.powerCable(i, j), 1, new String[]{"CC"}, Map.of('C', item(ModBlocks.powerCable(i, j - 1))));
            }
        }
        oreRecipes(out);
        // load bank: resistors (iron bars, redstone) in a steel frame
        shaped(out, ModBlocks.LOAD_BANK.get(), 1, new String[]{"PBP", "RFR", "PWP"},
                Map.of('P', STEEL, 'B', item(Items.IRON_BARS), 'R', REDSTONE_BLOCK, 'F', item(frame), 'W', COPPER));
        // mechanic workbench: a crafting table on a steel top and iron legs
        shaped(out, ModBlocks.MECHANIC_WORKBENCH.get(), 1, new String[]{"SSS", "WCW", "I I"},
                Map.of('S', STEEL, 'W', new Ingr(List.of(net.minecraft.tags.ItemTags.PLANKS), List.of()), 'C', item(Items.CRAFTING_TABLE), 'I', IRON));
        // control desk: a steel desk with redstone behind its screens and buttons
        shaped(out, ModBlocks.CONTROL_DESK.get(), 1, new String[]{"SGS", "RCR", "I I"},
                Map.of('S', STEEL, 'G', PANE, 'R', REDSTONE_BLOCK, 'C', item(Items.COMPARATOR), 'I', IRON));
        // HV overhead lines: wire (aluminium strands round a steel core, insulated), insulators (fired brick on steel) and
        // kits that build a pylon or a transformer (the price of its blocks)
        Ingr alu = tags("ingots/aluminum");
        Ingr brick = item(Items.BRICK);
        shaped(out, ModItems.HV_WIRE.get(), 4, new String[]{" K ", "ASA", " K "}, Map.of('K', rubber, 'A', alu, 'S', STEEL));
        shaped(out, ModItems.HV_PIN.get(), 2, new String[]{" B ", "BBB", " S "}, Map.of('B', brick, 'S', STEEL));
        shaped(out, ModItems.HV_HANG.get(), 2, new String[]{"S", "B", "B"}, Map.of('B', brick, 'S', STEEL));
        shaped(out, ModItems.HV_EARTH.get(), 2, new String[]{" S ", "SIS"}, Map.of('S', STEEL, 'I', item(Items.IRON_BARS)));
        // kits cost real steel: blocks of steel for the legs of the bigger ones
        Ingr ironBlock = tags("storage_blocks/iron");
        shaped(out, ModItems.HV_PYLON_KIT_SMALL.get(), 1, new String[]{"SIS", "SSS", "PSP"},
                Map.of('S', STEEL, 'I', item(ModItems.HV_PIN.get()), 'P', item(Items.POLISHED_ANDESITE)));
        shaped(out, ModItems.HV_PYLON_KIT_MEDIUM.get(), 1, new String[]{"HIH", "SBS", "SXS"},
                Map.of('S', STEEL, 'I', item(ModItems.HV_PIN.get()), 'H', item(ModItems.HV_HANG.get()), 'B', item(Items.IRON_BARS), 'X', ironBlock));
        shaped(out, ModItems.HV_PYLON_KIT_LARGE.get(), 1, new String[]{"EHE", "SBS", "XMX"},
                Map.of('S', STEEL, 'E', item(ModItems.HV_EARTH.get()), 'H', item(ModItems.HV_HANG.get()), 'B', item(Items.IRON_BARS),
                        'X', STEEL_BLOCK, 'M', item(ModItems.HV_PYLON_KIT_MEDIUM.get())));
        shaped(out, ModItems.HV_PYLON_KIT_XL.get(), 1, new String[]{"EHE", "XBX", "XLX"},
                Map.of('E', item(ModItems.HV_EARTH.get()), 'H', item(ModItems.HV_HANG.get()), 'B', item(Items.IRON_BARS),
                        'X', STEEL_BLOCK, 'L', item(ModItems.HV_PYLON_KIT_LARGE.get())));
        for (int i = 0; i < 4; i++) {
            boolean up = i < 2, large = i % 2 == 1;
            var kit = new net.neoforged.neoforge.registries.DeferredItem[]{ModItems.HV_TRANSFORMER_KIT_UP_SMALL, ModItems.HV_TRANSFORMER_KIT_UP_LARGE,
                    ModItems.HV_TRANSFORMER_KIT_DOWN_SMALL, ModItems.HV_TRANSFORMER_KIT_DOWN_LARGE}[i];
            ItemLike term = ModBlocks.HV_TERMINALS.get(i).get();
            // terminal block: copper windings round an iron core in a steel case
            shaped(out, term, 1, new String[]{"SCS", "CXC", "SIS"},
                    Map.of('S', STEEL, 'C', large ? tags("storage_blocks/copper") : COPPER, 'X', up ? CIRCUIT_ADVANCED : CIRCUIT_BASIC, 'I', tags("storage_blocks/iron")));
            shaped(out, (ItemLike) kit.get(), 1, new String[]{"HHH", "STS", "PPP"},
                    Map.of('H', item(ModItems.HV_PIN.get()), 'S', STEEL, 'T', item(term), 'P', item(Items.SMOOTH_STONE)));
        }
        // low voltage switchgear: sheet steel cabinets with copper busbars and a circuit
        shaped(out, ModBlocks.DISTRIBUTION_CABINET.get(), 1, new String[]{"SLS", "CXC", "SRS"},
                Map.of('S', STEEL, 'L', item(Items.LEVER), 'C', COPPER, 'X', CIRCUIT_ADVANCED, 'R', REDSTONE_BLOCK));
        shaped(out, ModBlocks.SWITCHBOARD_INCOMER.get(), 1, new String[]{"SIS", "CXC", "SSS"},
                Map.of('S', STEEL, 'I', item(Items.IRON_BARS), 'C', COPPER, 'X', CIRCUIT_ADVANCED));
        shaped(out, ModBlocks.SWITCHBOARD_TIE.get(), 1, new String[]{"SCS", "XLX", "SSS"},
                Map.of('S', STEEL, 'C', COPPER, 'X', CIRCUIT_BASIC, 'L', item(Items.LEVER)));
        shaped(out, ModBlocks.DISTRIBUTION_GATEWAY.get(), 1, new String[]{"SGS", "CXC", "SSS"},
                Map.of('S', STEEL, 'G', PANE, 'C', COPPER, 'X', CIRCUIT_ADVANCED));
        // tank of plain blocks: valve (steel, bucket) and controller (glass window, advanced circuit)
        shaped(out, ModBlocks.TANK_VALVE.get(), 2, new String[]{" S ", "SBS", " S "}, Map.of('S', STEEL, 'B', BUCKET));
        shaped(out, ModBlocks.TANK_CONTROLLER.get(), 1, new String[]{"SGS", "SXS", "SSS"},
                Map.of('S', STEEL, 'G', PANE, 'X', CIRCUIT_ADVANCED));
        // cooling tower
        ItemLike casing = ModBlocks.COOLING_TOWER_CASING.get();
        shaped(out, casing, 8, new String[]{"CCC", "CIC", "CCC"},
                Map.of('C', item(Items.LIGHT_GRAY_CONCRETE), 'I', IRON));
        shaped(out, ModBlocks.COOLING_TOWER_VALVE.get(), 2, new String[]{" C ", "BXB", " C "},
                Map.of('C', item(casing), 'B', BUCKET, 'X', CIRCUIT_BASIC));
        shaped(out, ModBlocks.COOLING_TOWER_CONTROLLER.get(), 1, new String[]{"GXG", "CCC"},
                Map.of('G', PANE, 'X', CIRCUIT_ADVANCED, 'C', item(casing)));
        shaped(out, ModBlocks.COOLING_TOWER_LOUVER.get(), 4, new String[]{"CBC", "BBB", "CBC"},
                Map.of('C', item(casing), 'B', item(Items.IRON_BARS)));
        shaped(out, ModBlocks.COOLING_TOWER_FILL.get(), 8, new String[]{"SPS", "PSP", "SPS"},
                Map.of('S', item(Items.BAMBOO), 'P', item(Items.PAPER)));
        // offshore platform steel block (the other structure blocks are Create Deco's own)
        ItemLike steelBlock = ModBlocks.offshore("steel_block");
        shaped(out, steelBlock, 1, new String[]{"SS", "SS"}, Map.of('S', STEEL));
        // industrial casing (seven finishes, cycled with the wrench)
        shaped(out, ModBlocks.INDUSTRIAL_CASING.get(), 4, new String[]{"SIS", "I I", "SIS"}, Map.of('S', STEEL, 'I', IRON));
        // industrial lights: glowstone behind glass in an iron or steel fitting
        Ingr glow = t("dusts/glowstone", Items.GLOWSTONE_DUST);
        shaped(out, ModBlocks.NEON_LIGHT.get(), 4, new String[]{"III", "GLG"}, Map.of('I', IRON, 'G', PANE, 'L', glow));
        shaped(out, ModBlocks.CAGE_LAMP.get(), 2, new String[]{" I ", "BLB", " B "}, Map.of('I', IRON, 'B', item(Items.IRON_BARS), 'L', glow));
        shaped(out, ModBlocks.FLOODLIGHT.get(), 1, new String[]{"II ", "ILG", "II "}, Map.of('I', IRON, 'L', item(Items.GLOWSTONE), 'G', PANE));
        shaped(out, ModBlocks.BULKHEAD_LIGHT.get(), 2, new String[]{"IBI", "GLG", "III"},
                Map.of('I', IRON, 'B', item(Items.IRON_BARS), 'G', PANE, 'L', glow));
        shaped(out, ModBlocks.AREA_LAMP.get(), 1, new String[]{"SSS", "GLG", " S "}, Map.of('S', STEEL, 'G', PANE, 'L', item(Items.GLOWSTONE)));
    }

    /** Smelting / blasting of the ores and raw metal (by c: tags), and the ingot / nugget / block conversions of tin, aluminum, platinum. */
    private void oreRecipes(RecipeOutput out) {
        for (String m : ModBlocks.ORE_METALS) {
            ItemLike ingot = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MDG.id("ingot_" + m));
            ItemLike nugget = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MDG.id("nugget_" + m));
            ItemLike block = ModBlocks.ORE_BLOCKS.get("block_" + m).get();
            Ingredient smeltable = new Ingr(List.of(c("ores/" + m), c("raw_materials/" + m)), List.of()).ingredient();
            SimpleCookingRecipeBuilder.smelting(smeltable, RecipeCategory.MISC, ingot, 0.7f, 200)
                    .unlockedBy("has_ore", has(c("ores/" + m))).save(out, MDG.id("ingot_" + m + "_from_smelting"));
            SimpleCookingRecipeBuilder.blasting(smeltable, RecipeCategory.MISC, ingot, 0.7f, 100)
                    .unlockedBy("has_ore", has(c("ores/" + m))).save(out, MDG.id("ingot_" + m + "_from_blasting"));
            ItemLike rawBlock = ModBlocks.ORE_BLOCKS.get("block_raw_" + m).get();
            ItemLike raw = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MDG.id("raw_" + m));
            shaped(out, block, 1, new String[]{"III", "III", "III"}, Map.of('I', tags("ingots/" + m)));
            shaped(out, rawBlock, 1, new String[]{"III", "III", "III"}, Map.of('I', tags("raw_materials/" + m)));
            shaped(out, ingot, 1, new String[]{"NNN", "NNN", "NNN"}, Map.of('N', tags("nuggets/" + m)), "ingot_" + m + "_from_nuggets");
            shapeless(out, ingot, 9, tags("storage_blocks/" + m), "ingot_" + m + "_from_block");
            shapeless(out, raw, 9, tags("storage_blocks/raw_" + m), "raw_" + m + "_from_block");
            shapeless(out, nugget, 9, tags("ingots/" + m), "nugget_" + m + "_from_ingot");
        }
    }

    private void shapeless(RecipeOutput out, ItemLike result, int count, Ingr from, String name) {
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, result, count).requires(from.ingredient())
                .unlockedBy("has_item", has(from.tags().get(0))).save(out, MDG.id(name));
    }

    private static Ingr item(ItemLike i) { return new Ingr(List.of(), List.of(i)); }

    private void shaped(RecipeOutput out, ItemLike result, int count, String[] pattern, Map<Character, Ingr> keys) {
        shaped(out, result, count, pattern, keys, null);
    }

    private void shaped(RecipeOutput out, ItemLike result, int count, String[] pattern, Map<Character, Ingr> keys, String nameOverride) {
        String name = nameOverride != null ? nameOverride : result.asItem().builtInRegistryHolder().key().location().getPath();
        ShapedRecipeBuilder b = ShapedRecipeBuilder.shaped(RecipeCategory.MISC, result, count);
        for (String row : pattern) b.pattern(row);
        // sorted, so the generated files do not change from one run to the next
        for (Map.Entry<Character, Ingr> e : new java.util.TreeMap<>(keys).entrySet()) b.define(e.getKey(), e.getValue().ingredient());
        b.unlockedBy("has_iron", has(Items.IRON_INGOT)).save(out, MDG.id(name));
    }
}
