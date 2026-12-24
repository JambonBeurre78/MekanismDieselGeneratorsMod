package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlock;
import com.jambonbeurre78.mdg.cooling.CoolingTowerValveBlock;
import com.jambonbeurre78.mdg.exhaust.ExhaustPipeBlock;
import com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock;
import com.jambonbeurre78.mdg.genset.ConstructionBlock;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ModBlocks {
    private ModBlocks() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MDG.MODID);

    // ------------------------------------------------------------ construction blocks (pattern symbol -> block)
    private static final Map<Character, DeferredBlock<ConstructionBlock>> CONSTRUCTION = new LinkedHashMap<>();

    static {
        construction('F', "genset_frame", MapColor.METAL);
        construction('E', "engine_casing", MapColor.COLOR_GRAY);
        construction('C', "cylinder_block", MapColor.COLOR_GRAY);
        construction('R', "radiator_core", MapColor.METAL);
        construction('G', "generator_winding", MapColor.COLOR_ORANGE);
        construction('T', "turbo_casing", MapColor.METAL);
        construction('A', "air_intake", MapColor.METAL);
        construction('D', "fuel_tank_block", MapColor.COLOR_GRAY);
        construction('P', "control_panel", MapColor.COLOR_LIGHT_GRAY);
        construction('L', "port_fuel", MapColor.METAL);
        construction('W', "port_fe", MapColor.METAL);
        construction('B', "port_cold", MapColor.METAL);
        construction('H', "port_hot", MapColor.METAL);
        construction('V', "port_steam", MapColor.METAL);
        construction('S', "petrol_cylinder_block", MapColor.COLOR_RED);
        // process machines (digester, small cooling tower)
        construction('I', "port_item", MapColor.METAL);
        construction('Y', "port_gasout", MapColor.METAL);
        construction('Q', "port_fluid", MapColor.METAL);
        construction('N', "port_fein", MapColor.METAL);
        construction('O', "port_oil", MapColor.METAL);
        construction('K', "drive_end", MapColor.METAL);
        // controllers by machine category (genset/ControllerCategory, pack/construction/categories.json)
        construction('1', "controller_power", MapColor.COLOR_GREEN);
        construction('2', "controller_process", MapColor.COLOR_BLUE);
        construction('3', "controller_storage", MapColor.COLOR_ORANGE);
        construction('4', "controller_utilities", MapColor.COLOR_CYAN);
        construction('5', "controller_offshore", MapColor.COLOR_YELLOW);
        construction('6', "controller_motor", MapColor.COLOR_PURPLE);
    }

    private static void construction(char symbol, String name, MapColor color) {
        CONSTRUCTION.put(symbol, BLOCKS.register(name, () -> new ConstructionBlock(symbol,
                BlockBehaviour.Properties.of().mapColor(color).strength(4.0f, 8.0f).sound(SoundType.METAL)
                        .requiresCorrectToolForDrops())));
    }

    public static Block construction(char symbol) {
        return CONSTRUCTION.get(symbol).get();
    }

    /** Block to place for a pattern symbol ("_" = air). */
    public static net.minecraft.world.level.block.state.BlockState constructionState(char symbol) {
        return symbol == com.jambonbeurre78.mdg.genset.MachineData.AIR ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                : construction(symbol).defaultBlockState();
    }

    public static Map<Character, DeferredBlock<ConstructionBlock>> constructionBlocks() {
        return Collections.unmodifiableMap(CONSTRUCTION);
    }

    // ------------------------------------------------------------ formed parts, one block per machine module
    private static final Map<String, DeferredBlock<FormedPartBlock>> PARTS = new LinkedHashMap<>();

    static {
        for (MachineType type : MachineType.values()) {
            for (MachineType.ModuleDef m : type.modules) {
                PARTS.put(type.id() + "/" + m.name(), BLOCKS.register(type.id() + "_" + m.name(),
                        () -> new FormedPartBlock(type, m, BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                                .strength(4.0f, 8.0f).sound(SoundType.METAL).noOcclusion()
                                .pushReaction(PushReaction.BLOCK).noLootTable())));
            }
        }
    }

    public static FormedPartBlock part(MachineType type, String module) {
        return PARTS.get(type.id() + "/" + module).get();
    }

    /** Formed parts of the process machines (their controller is a ProcessControllerBlockEntity). */
    public static List<Block> processParts() {
        List<Block> l = new ArrayList<>();
        for (Map.Entry<String, DeferredBlock<FormedPartBlock>> e : PARTS.entrySet()) {
            MachineType t = MachineType.byId(e.getKey().substring(0, e.getKey().indexOf('/')));
            if (t != null && t.isProcess()) l.add(e.getValue().get());
        }
        return l;
    }

    public static List<Block> allParts() {
        List<Block> l = new ArrayList<>();
        for (DeferredBlock<FormedPartBlock> b : PARTS.values()) l.add(b.get());
        return l;
    }

    // ------------------------------------------------------------ exhaust line
    public static final DeferredBlock<ExhaustPipeBlock> EXHAUST_PIPE = BLOCKS.register("exhaust_pipe",
            () -> new ExhaustPipeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(3.0f, 6.0f).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final DeferredBlock<ExhaustPipeBlock> EXHAUST_PIPE_INSULATED = BLOCKS.register("exhaust_pipe_insulated",
            () -> new ExhaustPipeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND)
                    .strength(3.0f, 6.0f).sound(SoundType.WOOL).noOcclusion()));
    public static final DeferredBlock<ExhaustStackBlock> EXHAUST_STACK = BLOCKS.register("exhaust_stack",
            () -> new ExhaustStackBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(3.0f, 6.0f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<com.jambonbeurre78.mdg.exhaust.ExhaustOutletBlock> EXHAUST_OUTLET = BLOCKS.register("exhaust_outlet",
            () -> new com.jambonbeurre78.mdg.exhaust.ExhaustOutletBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                    .strength(3.0f, 6.0f).sound(SoundType.METAL).noOcclusion()));

    public static final DeferredBlock<com.jambonbeurre78.mdg.exhaust.ExhaustInlineBlock> EXHAUST_BULKHEAD = BLOCKS.register("exhaust_bulkhead",
            () -> new com.jambonbeurre78.mdg.exhaust.ExhaustInlineBlock(com.jambonbeurre78.mdg.exhaust.ExhaustInlineBlock.Kind.BULKHEAD,
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4.0f, 8.0f).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final DeferredBlock<com.jambonbeurre78.mdg.exhaust.ExhaustInlineBlock> EXHAUST_SILENCER = BLOCKS.register("exhaust_silencer",
            () -> new com.jambonbeurre78.mdg.exhaust.ExhaustInlineBlock(com.jambonbeurre78.mdg.exhaust.ExhaustInlineBlock.Kind.SILENCER,
                    BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));

    // ------------------------------------------------------------ fluid pipe (pipe/FluidPipeBlock)
    // (pipes, tubes and cables: dynamicShape, their shape comes from the connections their block entity holds)
    /** Fluid pipes, GregTech style: 5 sizes x 3 metals ([size][metal]); throughput = metal share x size share. */
    public static final String[] PIPE_SIZES = {"tiny", "small", "normal", "large", "huge"};
    public static final String[] PIPE_METALS = {"iron", "copper", "steel"};
    /** Share of the configured rate per size (GregTech's capacity multipliers 1, 2, 6, 12, 24 out of 24) and metal. */
    private static final float[] SIZE_SHARE = {1 / 24f, 2 / 24f, 6 / 24f, 12 / 24f, 1f};
    private static final float[] METAL_SHARE = {0.25f, 0.5f, 1f};
    private static final int[] SIZE_PX = {4, 6, 8, 10, 12};
    private static final MapColor[] METAL_COLOUR = {MapColor.METAL, MapColor.COLOR_ORANGE, MapColor.COLOR_GRAY};
    @SuppressWarnings("unchecked")
    public static final DeferredBlock<com.jambonbeurre78.mdg.pipe.FluidPipeBlock>[][] FLUID_PIPES = new DeferredBlock[5][3];
    static {
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 3; j++) {
                float rate = SIZE_SHARE[i] * METAL_SHARE[j];
                int px = SIZE_PX[i];
                boolean steel = j == 2;
                MapColor colour = METAL_COLOUR[j];
                FLUID_PIPES[i][j] = BLOCKS.register(PIPE_SIZES[i] + "_" + PIPE_METALS[j] + "_fluid_pipe",
                        () -> new com.jambonbeurre78.mdg.pipe.FluidPipeBlock(BlockBehaviour.Properties.of().mapColor(colour)
                                .strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion().dynamicShape().requiresCorrectToolForDrops(), rate, px, steel));
            }
        }
    }

    /** A pipe by size (0 tiny .. 4 huge) and metal (0 iron, 1 copper, 2 steel). */
    public static com.jambonbeurre78.mdg.pipe.FluidPipeBlock fluidPipe(int size, int metal) { return FLUID_PIPES[size][metal].get(); }

    public static List<Block> fluidPipes() {
        List<Block> l = new ArrayList<>();
        for (var row : FLUID_PIPES) for (var b : row) l.add(b.get());
        return l;
    }

    // ------------------------------------------------------------ item tubes (itemtube/ItemTubeBlock)
    public static final DeferredBlock<com.jambonbeurre78.mdg.itemtube.ItemTubeBlock> ITEM_TUBE = BLOCKS.register("item_tube",
            () -> new com.jambonbeurre78.mdg.itemtube.ItemTubeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
                    .strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion().dynamicShape().requiresCorrectToolForDrops()));
    public static final DeferredBlock<com.jambonbeurre78.mdg.itemtube.ItemFilterBlock> ITEM_FILTER = BLOCKS.register("item_filter",
            () -> new com.jambonbeurre78.mdg.itemtube.ItemFilterBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
                    .strength(2.5f, 6.0f).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));

    // ------------------------------------------------------------ power cables (cable/PowerCableBlock)
    /** Power cables, GregTech style: 5 metals (tiers) x 5 thicknesses ([metal][size]); capacity = voltage x amps x 4 FE. */
    public static final String[] CABLE_METALS = {"tin", "copper", "gold", "aluminium", "platinum"};
    public static final String[] CABLE_SIZES = {"1x", "2x", "4x", "8x", "16x"};
    /** EU per amp of each metal (GregTech LV, MV, HV, EV, IV), amps and cross section (px) of each thickness. */
    public static final int[] CABLE_VOLTS = {32, 128, 512, 2048, 8192};
    public static final int[] CABLE_AMPS = {1, 2, 4, 8, 16};
    private static final int[] CABLE_PX = {4, 6, 8, 10, 12};
    @SuppressWarnings("unchecked")
    public static final DeferredBlock<com.jambonbeurre78.mdg.cable.PowerCableBlock>[][] POWER_CABLES = new DeferredBlock[5][5];
    static {
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++) {
                int v = CABLE_VOLTS[i], a = CABLE_AMPS[j], px = CABLE_PX[j];
                POWER_CABLES[i][j] = BLOCKS.register("power_cable_" + CABLE_METALS[i] + "_" + CABLE_SIZES[j],
                        () -> new com.jambonbeurre78.mdg.cable.PowerCableBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                                .strength(1.0f, 6.0f).sound(SoundType.WOOL).noOcclusion().dynamicShape().requiresCorrectToolForDrops(), v, a, px));
            }
        }
    }

    /** A cable by metal (0 tin .. 4 platinum) and thickness (0 = 1x .. 4 = 16x). */
    public static com.jambonbeurre78.mdg.cable.PowerCableBlock powerCable(int metal, int size) { return POWER_CABLES[metal][size].get(); }

    public static List<Block> powerCables() {
        List<Block> l = new ArrayList<>();
        for (var row : POWER_CABLES) for (var b : row) l.add(b.get());
        return l;
    }

    // ------------------------------------------------------------ cooling tower (blocks keep their look once formed)
    private static BlockBehaviour.Properties concrete() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(3.5f, 12.0f)
                .sound(SoundType.STONE).requiresCorrectToolForDrops();
    }

    public static final DeferredBlock<Block> COOLING_TOWER_CASING = BLOCKS.register("cooling_tower_casing",
            () -> new Block(concrete()));
    public static final DeferredBlock<CoolingTowerValveBlock> COOLING_TOWER_VALVE = BLOCKS.register("cooling_tower_valve",
            () -> new CoolingTowerValveBlock(concrete()));
    public static final DeferredBlock<CoolingTowerControllerBlock> COOLING_TOWER_CONTROLLER = BLOCKS.register("cooling_tower_controller",
            () -> new CoolingTowerControllerBlock(concrete()));
    public static final DeferredBlock<Block> COOLING_TOWER_LOUVER = BLOCKS.register("cooling_tower_louver",
            () -> new Block(concrete()));
    /** Workstation of the mechanic villager; holds the parts and oil cans it repairs engines with. */
    public static final DeferredBlock<com.jambonbeurre78.mdg.mechanic.MechanicWorkbenchBlock> MECHANIC_WORKBENCH = BLOCKS.register("mechanic_workbench",
            () -> new com.jambonbeurre78.mdg.mechanic.MechanicWorkbenchBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(3.5f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    /** Workstation of the refinery operator villager; holds what it collects from the units. */
    public static final DeferredBlock<com.jambonbeurre78.mdg.operator.ControlDeskBlock> CONTROL_DESK = BLOCKS.register("control_desk",
            () -> new com.jambonbeurre78.mdg.operator.ControlDeskBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(3.5f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final DeferredBlock<com.jambonbeurre78.mdg.loadbank.LoadBankBlock> LOAD_BANK = BLOCKS.register("load_bank",
            () -> new com.jambonbeurre78.mdg.loadbank.LoadBankBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(3.5f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    /** Full cube with seven finishes cycled with the wrench (skin/, pack/src/skins.py). */
    public static final DeferredBlock<com.jambonbeurre78.mdg.skin.IndustrialCasingBlock> INDUSTRIAL_CASING = BLOCKS.register("industrial_casing",
            () -> new com.jambonbeurre78.mdg.skin.IndustrialCasingBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(3.0f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    // ------------------------------------------------------------ low voltage switchgear (1 x 2 x 1, pack/src/power_cabinet.py)
    private static DeferredBlock<com.jambonbeurre78.mdg.power.CabinetBlock> cabinet(String id, com.jambonbeurre78.mdg.power.CabinetBlock.Kind k) {
        return BLOCKS.register(id, () -> new com.jambonbeurre78.mdg.power.CabinetBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY)
                .strength(3.5f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion(), k));
    }

    public static final DeferredBlock<com.jambonbeurre78.mdg.power.CabinetBlock> DISTRIBUTION_CABINET =
            cabinet("distribution_cabinet", com.jambonbeurre78.mdg.power.CabinetBlock.Kind.FEEDER);
    public static final DeferredBlock<com.jambonbeurre78.mdg.power.CabinetBlock> SWITCHBOARD_INCOMER =
            cabinet("switchboard_incomer", com.jambonbeurre78.mdg.power.CabinetBlock.Kind.INCOMER);
    public static final DeferredBlock<com.jambonbeurre78.mdg.power.CabinetBlock> SWITCHBOARD_TIE =
            cabinet("switchboard_tie", com.jambonbeurre78.mdg.power.CabinetBlock.Kind.TIE);
    public static final DeferredBlock<com.jambonbeurre78.mdg.power.CabinetBlock> DISTRIBUTION_GATEWAY =
            cabinet("distribution_gateway", com.jambonbeurre78.mdg.power.CabinetBlock.Kind.GATEWAY);

    public static List<DeferredBlock<com.jambonbeurre78.mdg.power.CabinetBlock>> cabinets() {
        return List.of(DISTRIBUTION_CABINET, SWITCHBOARD_INCOMER, SWITCHBOARD_TIE, DISTRIBUTION_GATEWAY);
    }

    public static final DeferredBlock<com.jambonbeurre78.mdg.tank.TankControllerBlock> TANK_CONTROLLER = BLOCKS.register("tank_controller",
            () -> new com.jambonbeurre78.mdg.tank.TankControllerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(4.0f, 8.0f).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final DeferredBlock<com.jambonbeurre78.mdg.tank.TankValveBlock> TANK_VALVE = BLOCKS.register("tank_valve",
            () -> new com.jambonbeurre78.mdg.tank.TankValveBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                    .strength(4.0f, 8.0f).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    // ------------------------------------------------------------ one-block machines
    private static BlockBehaviour.Properties machine() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f, 6.0f).sound(SoundType.METAL)
                .requiresCorrectToolForDrops().noOcclusion();
    }

    public static final DeferredBlock<com.jambonbeurre78.mdg.machines.PortableGensetBlock> PORTABLE_GENSET =
            BLOCKS.register("portable_genset", () -> new com.jambonbeurre78.mdg.machines.PortableGensetBlock(
                    machine().mapColor(MapColor.COLOR_RED).pushReaction(PushReaction.DESTROY)));

    public static final DeferredBlock<com.jambonbeurre78.mdg.machines.FuelPumpBlock> FUEL_DISPENSER =
            BLOCKS.register("fuel_dispenser", () -> new com.jambonbeurre78.mdg.machines.FuelPumpBlock(
                    machine().mapColor(MapColor.COLOR_RED).pushReaction(PushReaction.DESTROY)));

    // ------------------------------------------------------------ fuel production machines (3 x 3, MMM look)
    public static final List<DeferredBlock<com.jambonbeurre78.mdg.machines.FuelMachineBlock>> FUEL_MACHINES = new ArrayList<>();

    static {
        for (String id : new String[]{"refinery", "oil_press", "biodiesel_reactor", "oil_blender", "oil_pumpjack"})
            FUEL_MACHINES.add(BLOCKS.register(id, () -> new com.jambonbeurre78.mdg.machines.FuelMachineBlock(id,
                    machine().mapColor(MapColor.COLOR_GRAY).pushReaction(PushReaction.BLOCK).noLootTable())));
    }

    /** Community engines (data packs): one block for all of them, placed at once. */
    public static final DeferredBlock<com.jambonbeurre78.mdg.community.CommunityEngineBlock> COMMUNITY_ENGINE =
            BLOCKS.register("community_engine", () -> new com.jambonbeurre78.mdg.community.CommunityEngineBlock(
                    machine().mapColor(MapColor.METAL).pushReaction(PushReaction.BLOCK).noLootTable()));

    public static final DeferredBlock<Block> COOLING_TOWER_FILL = BLOCKS.register("cooling_tower_fill",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).strength(1.5f, 3.0f)
                    .sound(SoundType.SCAFFOLDING)));

    // ------------------------------------------------------------ offshore platform structure blocks
    // Steel block of our own; the rest of the structures are real Create Deco (required dependency) and vanilla blocks.
    public static final Map<String, DeferredBlock<? extends Block>> OFFSHORE = new LinkedHashMap<>();

    static {
        OFFSHORE.put("offshore_steel_block", BLOCKS.register("offshore_steel_block", () -> new Block(
                BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL)
                        .requiresCorrectToolForDrops())));
    }

    public static Block offshore(String id) { return OFFSHORE.get("offshore_" + id).get(); }

    // ------------------------------------------------------------ ores of the cable metals (tin, aluminum, platinum)
    // None of them is provided by a required dependency; worldgen in data/.../worldgen, switched off by Config.ORE_GENERATION.
    public static final List<String> ORE_METALS = List.of("tin", "aluminum", "platinum"); // same list as Config.ORE_GENERATION
    public static final Map<String, DeferredBlock<Block>> ORE_BLOCKS = new LinkedHashMap<>();

    static {
        for (String m : ORE_METALS) {
            float hard = m.equals("platinum") ? 4.0f : 3.0f;
            ORE_BLOCKS.put(m + "_ore", BLOCKS.register(m + "_ore", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .strength(hard, 3.0f).sound(SoundType.STONE).requiresCorrectToolForDrops())));
            ORE_BLOCKS.put("deepslate_" + m + "_ore", BLOCKS.register("deepslate_" + m + "_ore", () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DEEPSLATE).strength(hard + 1.5f, 3.0f).sound(SoundType.DEEPSLATE).requiresCorrectToolForDrops())));
            ORE_BLOCKS.put("block_raw_" + m, BLOCKS.register("block_raw_" + m, () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.RAW_IRON).strength(5.0f, 6.0f).sound(SoundType.STONE).requiresCorrectToolForDrops())));
            ORE_BLOCKS.put("block_" + m, BLOCKS.register("block_" + m, () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(5.0f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops())));
        }
    }

    // ------------------------------------------------------------ HV overhead lines (hv/)
    public static final DeferredBlock<com.jambonbeurre78.mdg.hv.HvConnectorBlock> HV_CONNECTOR = BLOCKS.register("hv_line_connector",
            () -> new com.jambonbeurre78.mdg.hv.HvConnectorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_ORANGE)
                    .strength(2.0f, 6.0f).sound(SoundType.GLASS).noOcclusion().isViewBlocking((s, l, p) -> false)));
    /** Transformer terminals: step-up small, step-up large, step-down small, step-down large. */
    public static final List<DeferredBlock<com.jambonbeurre78.mdg.hv.HvTransformerBlock>> HV_TERMINALS = new ArrayList<>();

    static {
        for (String dir : new String[]{"up", "down"})
            for (String size : new String[]{"small", "large"})
                HV_TERMINALS.add(BLOCKS.register("hv_step_" + dir + "_" + size, () -> new com.jambonbeurre78.mdg.hv.HvTransformerBlock(
                        BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL).requiresCorrectToolForDrops(),
                        dir.equals("up"), size.equals("large"))));
    }

    public static Block hvTerminal(boolean up, boolean large) { return HV_TERMINALS.get((up ? 0 : 2) + (large ? 1 : 0)).get(); }

    // ------------------------------------------------------------ industrial lights (lights/, wireless channels: api/LightChannels)
    public static final List<DeferredBlock<? extends com.jambonbeurre78.mdg.lights.LightBlock>> LIGHTS = new ArrayList<>();

    private static BlockBehaviour.Properties lightProps() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.0f, 4.0f).sound(SoundType.LANTERN)
                .noOcclusion().isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false);
    }

    private static <T extends com.jambonbeurre78.mdg.lights.LightBlock> DeferredBlock<T> light(String id, java.util.function.Supplier<T> b) {
        DeferredBlock<T> d = BLOCKS.register(id, b);
        LIGHTS.add(d);
        return d;
    }

    public static final DeferredBlock<com.jambonbeurre78.mdg.lights.NeonLightBlock> NEON_LIGHT = light("neon_light",
            () -> new com.jambonbeurre78.mdg.lights.NeonLightBlock(lightProps(), 0, 0, 5, 16, 5.5, 11));
    public static final DeferredBlock<com.jambonbeurre78.mdg.lights.MountedLightBlock> CAGE_LAMP = light("cage_lamp",
            () -> new com.jambonbeurre78.mdg.lights.MountedLightBlock(lightProps(), 5, 0, 5, 11, 11, 11));
    public static final DeferredBlock<com.jambonbeurre78.mdg.lights.FloodlightBlock> FLOODLIGHT = light("floodlight",
            () -> new com.jambonbeurre78.mdg.lights.FloodlightBlock(lightProps()));
    public static final DeferredBlock<com.jambonbeurre78.mdg.lights.MountedLightBlock> BULKHEAD_LIGHT = light("bulkhead_light",
            () -> new com.jambonbeurre78.mdg.lights.MountedLightBlock(lightProps(), 3, 0, 4, 13, 4, 12));
    public static final DeferredBlock<com.jambonbeurre78.mdg.lights.AreaLampBlock> AREA_LAMP = light("area_lamp",
            () -> new com.jambonbeurre78.mdg.lights.AreaLampBlock(lightProps()));

    public static Block[] lights() {
        return LIGHTS.stream().map(b -> (Block) b.get()).toArray(Block[]::new);
    }
}
