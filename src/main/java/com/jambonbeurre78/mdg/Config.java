package com.jambonbeurre78.mdg;

import com.jambonbeurre78.mdg.genset.MachineType;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class Config {
    private Config() {}

    // ---------------------------------------------------------------- server (balance, gameplay)
    public static final ModConfigSpec SERVER_SPEC;
    public static final Map<MachineType, ModConfigSpec.IntValue> FE_MAX = new EnumMap<>(MachineType.class);
    public static final Map<MachineType, ModConfigSpec.DoubleValue> FUEL_MAX = new EnumMap<>(MachineType.class);
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> FUEL_TABLE;
    public static final Map<MachineType, ModConfigSpec.DoubleValue> EFFICIENCY = new EnumMap<>(MachineType.class);
    public static final Map<MachineType, ModConfigSpec.ConfigValue<List<? extends String>>> MACHINE_FUELS = new EnumMap<>(MachineType.class);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> HEAVY_FUELS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> STEAM_FLUIDS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> FUEL_TAGS;
    public static final ModConfigSpec.IntValue FUEL_TANK;
    public static final ModConfigSpec.BooleanValue STARTER_ENERGY;
    public static final ModConfigSpec.DoubleValue POWER_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue FUEL_MULTIPLIER;
    public static ModConfigSpec.IntValue PIPE_RATE;
    public static ModConfigSpec.IntValue TUBE_SLOW_TICKS, TUBE_FAST_TICKS, TUBE_SLOW_PULL, TUBE_FAST_PULL, TUBE_SLOW_INTERVAL,
            TUBE_FAST_INTERVAL, TUBE_CAPACITY, BLOWER_FE;
    public static final ModConfigSpec.BooleanValue POLLUTION;
    public static final ModConfigSpec.BooleanValue BREAKDOWNS;
    public static final ModConfigSpec.BooleanValue REFINERY_SITE, HILL_PLANT;
    public static final ModConfigSpec.IntValue LOCATE_SECONDS;
    public static final ModConfigSpec.IntValue REFINERY_MAX_CUT, REFINERY_MAX_FILL;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> REFINERY_BIOMES_EXTRA, REFINERY_BIOMES_EXCLUDED;
    public static final ModConfigSpec.BooleanValue REFINERY_AUTOMATION_BUS;
    public static final ModConfigSpec.DoubleValue OIL_MINUTES;
    public static final ModConfigSpec.IntValue MECHANIC_RADIUS, OPERATOR_RADIUS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> OIL_FLUIDS;
    public static final ModConfigSpec.DoubleValue POLLUTION_RADIUS;
    public static final ModConfigSpec.IntValue COOLANT_FLOW;
    public static final ModConfigSpec.DoubleValue TOWER_FLOW_PER_BLOCK;
    public static final ModConfigSpec.IntValue TOWER_FLOW_PER_FILL;
    public static final ModConfigSpec.IntValue TOWER_MAX_FLOW;
    public static final ModConfigSpec.DoubleValue TOWER_EVAPORATION;
    public static final ModConfigSpec.IntValue TOWER_MAX_RADIUS;
    public static final ModConfigSpec.IntValue TOWER_MAX_HEIGHT;
    public static final ModConfigSpec.IntValue LOAD_BANK_FE;
    public static final ModConfigSpec.IntValue HV_SMALL_RATING, HV_LARGE_RATING, HV_MAX_SPAN, HV_MAX_SPAN_XL;
    public static final ModConfigSpec.DoubleValue HV_WORLDGEN_LINES, HV_WORLDGEN_SHARE, HV_WORLDGEN_BACKBONE;
    public static final ModConfigSpec.BooleanValue HV_WORLDGEN_RANDOM;
    public static final ModConfigSpec.DoubleValue HV_EFFICIENCY;
    /** Generation of each ore of the cable metals (key = metal), for packs that unify with other mods' ores. */
    public static final Map<String, ModConfigSpec.BooleanValue> ORE_GENERATION = new java.util.LinkedHashMap<>();
    public static final ModConfigSpec.BooleanValue HV_WORLDGEN, HV_WORLDGEN_LARGE, HV_WORLDGEN_XL;
    public static final ModConfigSpec.IntValue POWER_FEEDER_RATED;
    public static final ModConfigSpec.IntValue POWER_INCOMER_RATED;
    public static final ModConfigSpec.IntValue TANK_MB_PER_BLOCK;
    public static final ModConfigSpec.BooleanValue LIGHT_BOOST;
    public static final ModConfigSpec.IntValue TANK_RANGE;
    public static final ModConfigSpec.DoubleValue COUPLING_SU_PER_FE;
    public static final ModConfigSpec.IntValue MOTOR_MAX_FE;
    public static final ModConfigSpec.DoubleValue MOTOR_EFFICIENCY;
    public static final ModConfigSpec.IntValue MOTOR_M_MAX_FE;
    public static final ModConfigSpec.DoubleValue MOTOR_SU_PER_FE;
    public static final ModConfigSpec.EnumValue<MotorRedstone> MOTOR_REDSTONE;

    /** What a redstone signal does to an electric motor that was not set otherwise. */
    public enum MotorRedstone { STOP, ANALOG, IGNORE;
        public MotorRedstone next() { return values()[(ordinal() + 1) % values().length]; } }
    public static final ModConfigSpec.DoubleValue MOTOR_M_EFFICIENCY;
    public static final ModConfigSpec.IntValue MOTOR_XL_MAX_FE;
    public static final ModConfigSpec.DoubleValue MOTOR_XL_EFFICIENCY;
    public static final ModConfigSpec.IntValue MOTOR_XL_STRESS;
    public static final ModConfigSpec.DoubleValue SMALL_MOTOR_SU_PER_FE;
    public static final ModConfigSpec.IntValue MOTOR_XL_COOLANT;
    public static final ModConfigSpec.IntValue SEPARATOR_FLOW;
    public static final ModConfigSpec.DoubleValue SEPARATOR_SU_PER_RPM;
    public static final ModConfigSpec.DoubleValue SEPARATOR_SLUDGE;
    public static final ModConfigSpec.IntValue COUPLING_RPM;
    public static final ModConfigSpec.IntValue COUPLING_MAX_FE;
    public static final ModConfigSpec.IntValue DIGESTER_FE;
    public static final ModConfigSpec.IntValue DIGESTER_METHANE_PER_ITEM;
    public static final ModConfigSpec.IntValue DIGESTER_WATER_PER_ITEM;
    public static final ModConfigSpec.IntValue DIGESTER_SECONDS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> METHANE_FLUIDS;
    public static final ModConfigSpec.IntValue SMALL_TOWER_FLOW;
    public static final ModConfigSpec.IntValue SMALL_TOWER_FE;
    public static final ModConfigSpec.IntValue PORTABLE_FE;
    public static final ModConfigSpec.DoubleValue PORTABLE_EFFICIENCY;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> PORTABLE_FUELS;

    // ---------------------------------------------------------------- client
    public static final ModConfigSpec CLIENT_SPEC;
    public static final ModConfigSpec.DoubleValue SOUND_VOLUME;
    public static final ModConfigSpec.BooleanValue STACK_SOUND;
    public static final ModConfigSpec.BooleanValue STARTER_SOUND;
    public static final ModConfigSpec.ConfigValue<String> MOTOR_SOUND;
    public static final ModConfigSpec.DoubleValue SMOKE_AMOUNT;
    public static final ModConfigSpec.BooleanValue MUTE_TRAIN_SOUNDS;
    public static final ModConfigSpec.IntValue SMOKE_DISTANCE;
    public static final ModConfigSpec.BooleanValue UPDATE_CHECK;
    public static final ModConfigSpec.DoubleValue ROOM_SMOKE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Diesel generators: FE/t at full load and fuel use (mB/t) at full load.").push("gensets");
        for (MachineType m : MachineType.values()) {
            if (m.isProcess()) continue;
            b.push(m.id());
            FE_MAX.put(m, b.comment("FE/t at full load").defineInRange("maxFePerTick", m.defaultFe, 1, Integer.MAX_VALUE));
            if (m.fixedFuelRate()) {
                FUEL_MAX.put(m, b.comment("Fuel use in mB/t at full load (0.15 + 0.85 x load while running)")
                        .defineInRange("maxFuelPerTick", m.defaultFuel, 0.0, 100000.0));
            } else {
                EFFICIENCY.put(m, b.comment("Efficiency: fuel use = FE/t / (fuel energy in FE/mB x efficiency) x (0.15 + 0.85 x load)")
                        .defineInRange("efficiency", m.defaultEfficiency, 0.01, 1.0));
                MACHINE_FUELS.put(m, b.comment("Accepted fuels: \"#namespace:tag\" or \"namespace:id\"")
                        .defineListAllowEmpty("fuels", m.defaultFuels(), () -> "#c:diesel", o -> o instanceof String str && str.contains(":")));
            }
            b.pop();
        }
        FUEL_TAGS = b.comment("Fluids accepted as fuel: \"#namespace:tag\" for a fluid tag, \"namespace:id\" for one fluid.",
                        "Defaults cover the Twogether pack: common tags, Modern Industrialization, PneumaticCraft, Create Diesel Generators.")
                .defineListAllowEmpty("fuels", List.of("#c:diesel", "#c:biodiesel",
                                "modern_industrialization:diesel", "modern_industrialization:boosted_diesel",
                                "pneumaticcraft:diesel", "pneumaticcraft:biodiesel",
                                "createdieselgenerators:diesel", "createdieselgenerators:biodiesel"),
                        () -> "#c:diesel", o -> o instanceof String s && s.contains(":"));
        FUEL_TABLE = b.comment("Per-fuel table: \"namespace:fluid\" or \"#namespace:tag\" = energy in FE per mB, then the combustion efficiency in",
                        "petrol engines, diesel engines, heavy fuel / marine engines, gas turbines. Fuel use = FE/t / (energy x machine efficiency x",
                        "fuel efficiency of its environment): more energy burns less fuel; 0 refuses the fuel in that environment. The first entry",
                        "that matches wins; a fluid that is not listed keeps its built-in energy and the machines' fuel lists. Engines also need the",
                        "fluid in their own fuel list (fuels) unless it is gas oil / kerosene in a diesel engine.")
                .defineListAllowEmpty("fuelTable", com.jambonbeurre78.mdg.genset.FuelTable.DEFAULTS, () -> "#c:diesel = 4000, 0, 1, 1, 1",
                        com.jambonbeurre78.mdg.genset.FuelTable::valid);
        HEAVY_FUELS = b.comment("Marine engine: heavy fuels, burnt after 60 s on light fuel")
                .defineListAllowEmpty("heavyFuels", MachineType.MARINE6.defaultHeavyFuels(), () -> "#c:heavy_fuel",
                        o -> o instanceof String str && str.contains(":"));
        STEAM_FLUIDS = b.comment("Gas turbine heat recovery boiler: steam fluid made (first one that exists)")
                .defineListAllowEmpty("steamFluids", List.of("modern_industrialization:steam", "mekanism:steam", "#c:steam"),
                        () -> "#c:steam", o -> o instanceof String str && str.contains(":"));
        STARTER_ENERGY = b.comment("Engines need energy to crank: a starter battery (starting air for the ship engine) full",
                        "when formed, three cranks, refilled while running or by FE sent into the FE port. Flat: no start")
                .define("starterEnergy", true);
        FUEL_TANK = b.comment("Smallest internal fuel tank (mB); big engines get at least one minute at full load")
                .defineInRange("minFuelTank", 16000, 1000, 10_000_000);
        POWER_MULTIPLIER = b.comment("Multiplies the FE/t of every engine (fuel use follows: same energy per mB)")
                .defineInRange("powerMultiplier", 1.0, 0.01, 1000.0);
        FUEL_MULTIPLIER = b.comment("Multiplies the fuel use of every engine on top of that (less than 1 = more FE per mB)")
                .defineInRange("fuelMultiplier", 1.0, 0.01, 1000.0);
        COOLANT_FLOW = b.comment("Max water flow through the cold -> hot ports (mB/t) per 16 384 FE/t of engine power",
                        "(at least this value). A thermostat opens it from 72 to 82 C, so the water leaves hot.")
                .defineInRange("coolantFlow", 200, 1, 100000);
        b.pop();

        b.push("maintenance");
        BREAKDOWNS = b.comment("Engines use oil; without oil or above 100 C a part breaks and the engine stops until repaired")
                .define("breakdowns", true);
        OIL_MINUTES = b.comment("Minutes of full-load running on a full sump (about 3 times longer at idle)")
                .defineInRange("oilMinutes", 120.0, 1.0, 100000.0);
        OIL_FLUIDS = b.comment("Lubricants accepted through the fuel port to top up the oil")
                .defineListAllowEmpty("oilFluids", List.of("#c:lubricant", "#c:lubricating_oil", "pneumaticcraft:lubricant",
                        "modern_industrialization:lubricant"), () -> "#c:lubricant", o -> o instanceof String str && str.contains(":"));
        MECHANIC_RADIUS = b.comment("Blocks round its workbench within which the mechanic villager looks after engines")
                .defineInRange("mechanicRadius", 32, 4, 128);
        OPERATOR_RADIUS = b.comment("Blocks round its control desk within which the refinery operator villager looks after the process units")
                .defineInRange("operatorRadius", 48, 4, 128);
        b.pop();

        b.push("fluidPipe");
        PIPE_RATE = b.comment("Fluid a pipe network moves each tick, in mB (shared by all its outlets)")
                .defineInRange("mbPerTick", 10000, 100, 1_000_000);
        b.pop();
        b.push("itemTube");
        TUBE_SLOW_TICKS = b.comment("Ticks an item takes to cross one tube cell without a blower")
                .defineInRange("slowTicksPerBlock", 10, 1, 200);
        TUBE_FAST_TICKS = b.comment("Ticks an item takes to cross one tube cell when a powered blower is on the network")
                .defineInRange("fastTicksPerBlock", 2, 1, 200);
        TUBE_SLOW_PULL = b.comment("Items a pull side takes out of its inventory per operation without a blower")
                .defineInRange("slowPullItems", 4, 1, 64);
        TUBE_FAST_PULL = b.comment("Items a pull side takes per operation with a blower").defineInRange("fastPullItems", 32, 1, 64);
        TUBE_SLOW_INTERVAL = b.comment("Ticks between two pull operations without a blower").defineInRange("slowPullInterval", 10, 1, 200);
        TUBE_FAST_INTERVAL = b.comment("Ticks between two pull operations with a blower").defineInRange("fastPullInterval", 4, 1, 200);
        TUBE_CAPACITY = b.comment("Item stacks one tube cell holds at a time (a full cell backs the line up)")
                .defineInRange("stacksPerTube", 4, 1, 16);
        BLOWER_FE = b.comment("FE per tick an item blower uses while items are moving (when no shaft turns it)")
                .defineInRange("blowerFePerTick", 20, 0, 1_000_000);
        b.pop();
        b.push("exhaust");
        POLLUTION = b.comment("Fumes (nausea, weakness, poison) when the exhaust is not led to an open stack")
                .define("pollution", true);
        POLLUTION_RADIUS = b.comment("Base radius of the fumes, + 4 blocks at full load")
                .defineInRange("pollutionRadius", 6.0, 1.0, 32.0);
        ROOM_SMOKE = b.comment("Smoke particles of an exhaust that is not led outside (engine room haze, leaks), as a share",
                        "of the full amount: lower it on a busy server, 0 = none (the fumes still hurt)")
                .defineInRange("roomSmoke", 1.0, 0.0, 1.0);
        b.pop();

        b.push("coolingTower");
        TOWER_FLOW_PER_BLOCK = b.comment("Cooling flow (mB/t) per block of inner volume, scaled by height (full at 16 blocks)")
                .defineInRange("flowPerBlock", 0.5, 0.0, 100.0);
        TOWER_FLOW_PER_FILL = b.comment("Extra cooling flow (mB/t) per fill (packing) block inside the tower")
                .defineInRange("flowPerFill", 4, 0, 1000);
        TOWER_MAX_FLOW = b.comment("Max cooling flow (mB/t)").defineInRange("maxFlow", 8000, 1, 1_000_000);
        TOWER_EVAPORATION = b.comment("Fraction of the water lost as vapour").defineInRange("evaporation", 0.005, 0.0, 1.0);
        TOWER_MAX_RADIUS = b.comment("Max inner half-width of a layer (blocks)").defineInRange("maxRadius", 15, 2, 32);
        TOWER_MAX_HEIGHT = b.comment("Max height of the shell (blocks)").defineInRange("maxHeight", 64, 4, 256);
        b.pop();
        b.push("loadBank");
        LOAD_BANK_FE = b.comment("Load bank power at 100 % (FE/t)").defineInRange("fePerTick", 1048576, 1, Integer.MAX_VALUE);
        b.pop();
        b.push("ores");
        for (String m : List.of("tin", "aluminum", "platinum")) {
            ORE_GENERATION.put(m, b.comment("Generate " + m + " ore in the world (turn off when another mod's " + m + " ore is used, e.g. with Almost Unified)"
                    + ("tin".equals(m) ? "; tin never generates when Mekanism is loaded (Mekanism's tin ore is used)" : ""))
                    .define("generate_" + m, true));
        }
        b.pop();
        b.push("highVoltage");
        HV_SMALL_RATING = b.comment("Rating of a small HV transformer (FE/t on its low-voltage side)").defineInRange("smallRatingFe", 65536, 1, 8_000_000);
        HV_LARGE_RATING = b.comment("Rating of a large HV transformer (FE/t on its low-voltage side)").defineInRange("largeRatingFe", 1_048_576, 1, 8_000_000);
        HV_EFFICIENCY = b.comment("Efficiency of one transformer, step-up and step-down each (the HV lines themselves lose nothing)")
                .defineInRange("transformerEfficiency", 0.98, 0.5, 1.0);
        HV_MAX_SPAN = b.comment("Longest span of one HV wire (blocks between its two connectors)").defineInRange("maxSpan", 48, 8, 128);
        HV_MAX_SPAN_XL = b.comment("Longest span of a wire between two extra-large towers (4-block insulator strings) or two earth wires")
                .defineInRange("maxSpanXl", 80, 8, 160);
        HV_WORLDGEN = b.comment("Generate decorative HV lines (towers with strung wires, sometimes a substation yard) in the world")
                .define("worldgen", true);
        HV_WORLDGEN_LARGE = b.comment("Generated HV lines: build the lines of large pylons (needs worldgen)").define("worldgenLarge", true);
        HV_WORLDGEN_XL = b.comment("Generated HV lines: build the lines of extra-large pylons (needs worldgen)").define("worldgenXl", true);
        HV_WORLDGEN_BACKBONE = b.comment("Generated HV lines: a grid of substations 2400 blocks apart, linked by long lines (30 to 100 pylons at the longest span): the chance of each link east / south of a substation (diagonals a third of it); about one line every 2 km at 0.7. 0 = no backbone")
                .defineInRange("worldgenBackbone", 0.7, 0.0, 1.0);
        HV_WORLDGEN_SHARE = b.comment("Generated HV lines join refinery sites and villages to the nearest substations: the share of those feeder lines that is built, 1 = all")
                .defineInRange("worldgenShare", 1.0, 0.0, 1.0);
        HV_WORLDGEN_RANDOM = b.comment("Old way: lines between random points of the world, whatever is there, instead of joining refinery sites and villages")
                .define("worldgenRandom", false);
        HV_WORLDGEN_LINES = b.comment("Random lines only: lines per 2048 x 2048 region (a fraction is a chance)")
                .defineInRange("worldgenLinesPerRegion", 2.0, 0.0, 8.0);
        b.pop();
        b.push("powerCabinets");
        POWER_FEEDER_RATED = b.comment("Default rated current of each feeder of a distribution cabinet (FE/t); above it for 3 s the breaker trips",
                "(a cabinet's automation command RATED1..RATED4 sets one feeder)").defineInRange("feederRatedFe", 65536, 1, Integer.MAX_VALUE);
        POWER_INCOMER_RATED = b.comment("Default rating of an incomer or a tie (FE/t); above it for 5 s it trips (longer than a feeder: selectivity)",
                "(automation command RATED sets it)").defineInRange("incomerRatedFe", 262144, 1, Integer.MAX_VALUE);
        b.pop();
        b.push("lights");
        LIGHT_BOOST = b.comment("Lit lights also put invisible light sources (vanilla light blocks, in air only) where they shine,",
                        "so they reach further: floodlights 32 blocks along the beam, area lamps a ring round them, the others below them")
                .define("boost", true);
        b.pop();
        b.push("tank");
        TANK_MB_PER_BLOCK = b.comment("Tank controller: capacity (mB) per enclosed air or fluid block")
                .defineInRange("mbPerBlock", 16000, 1, 100_000_000);
        TANK_RANGE = b.comment("Tank controller and valve: how far (blocks, each axis) they measure and look for each other")
                .defineInRange("range", 32, 1, 64);
        b.pop();
        b.push("digester");
        DIGESTER_FE = b.comment("Mixer and heating (FE/t) while digesting").defineInRange("fePerTick", 40, 0, 1_000_000);
        DIGESTER_METHANE_PER_ITEM = b.comment("Methane (mB) per item, times its vanilla composting chance")
                .defineInRange("methanePerItem", 25, 1, 10000);
        DIGESTER_WATER_PER_ITEM = b.comment("Water (mB) used per item").defineInRange("waterPerItem", 25, 0, 10000);
        DIGESTER_SECONDS = b.comment("Digestion time constant (s)").defineInRange("digestionSeconds", 30, 1, 3600);
        METHANE_FLUIDS = b.comment("Methane fluid made (first one that exists)")
                .defineListAllowEmpty("methaneFluids", List.of("modern_industrialization:methane", "mekanismdieselgenerators:methane"),
                        () -> "#c:methane", o -> o instanceof String str && str.contains(":"));
        b.pop();
        b.push("smallCoolingTower");
        SMALL_TOWER_FLOW = b.comment("Max flow (mB/t) with the fan running; without energy, a quarter (natural draught)")
                .defineInRange("maxFlow", 2000, 1, 1_000_000);
        SMALL_TOWER_FE = b.comment("Fan (FE/t)").defineInRange("fePerTick", 200, 0, 1_000_000);
        b.pop();
        b.push("portableGenset");
        PORTABLE_FE = b.comment("FE/t").defineInRange("maxFePerTick", 2048, 1, 1_000_000);
        PORTABLE_EFFICIENCY = b.comment("Efficiency (fuel use = FE/t / (fuel energy x efficiency))")
                .defineInRange("efficiency", 0.30, 0.01, 1.0);
        PORTABLE_FUELS = b.comment("Accepted fuels").defineListAllowEmpty("fuels", MachineType.PETROL8.defaultFuels(),
                () -> "#c:gasoline", o -> o instanceof String str && str.contains(":"));
        b.pop();
        b.push("createShaftCoupling");
        COUPLING_SU_PER_FE = b.comment("Create stress units given per FE/t taken from the engine. 80: the rate of the TDI, the",
                        "three-phase motors and the W22 generators (was 1 up to 1.4.1, which made every engine on a coupling weaker than the TDI)")
                .defineInRange("stressPerFe", 80.0, 0.001, 100000.0);
        COUPLING_RPM = b.comment("Shaft speed (rpm) while the coupling gets energy").defineInRange("rpm", 64, 1, 256);
        COUPLING_MAX_FE = b.comment("Most FE/t one coupling takes").defineInRange("maxFePerTick", 1048576, 1, Integer.MAX_VALUE);
        b.pop();
        b.push("motors");
        MOTOR_REDSTONE = b.comment("Default redstone behaviour of the electric motors: stop = a signal stops a small motor (like a Create",
                        "clutch); analog = speed = setting x signal / 15 (0 stops it); ignore = the signal does nothing. Each small",
                        "motor can be cycled in game (right click with redstone dust). The big three-phase motors keep their panel",
                        "button (ignored / on signal / no signal / analog) and only take analog from here")
                .defineEnum("redstoneMode", MotorRedstone.STOP);
        b.pop();
        b.push("threePhaseMotor");
        MOTOR_MAX_FE = b.comment("Rated input of the three-phase motor (FE/t), a WEG W22 355A/B: 370 kW on the scale of the",
                        "engines (the V16's 1400 kW = 65 536 FE/t). Stress capacity = input x efficiency x createShaftCoupling.suPerFe")
                .defineInRange("maxFePerTick", 17320, 1, Integer.MAX_VALUE);
        MOTOR_EFFICIENCY = b.comment("Share of the energy turned into rotation (the rest heats the motor); catalogue: 95.3 %")
                .defineInRange("efficiency", 0.953, 0.05, 1.0);
        MOTOR_SU_PER_FE = b.comment("Create stress units per FE of the three-phase motors (all sizes). 80: the large motor gives",
                        "about 1.3 M SU, more than a full Create boiler (18 steam engines, 1.18 M SU); the medium one about 4 steam engines")
                .defineInRange("suPerFe", 80.0, 0.001, 100000.0);
        b.pop();
        b.push("mediumThreePhaseMotor");
        MOTOR_M_MAX_FE = b.comment("Rated input of the medium three-phase motor (FE/t), a WEG W22 250S/M 4 poles: 75 kW on the",
                        "scale of the engines (the V16's 1400 kW = 65 536 FE/t)")
                .defineInRange("maxFePerTick", 3511, 1, Integer.MAX_VALUE);
        MOTOR_M_EFFICIENCY = b.comment("Share of the energy turned into rotation; IE3 class at 75 kW, 4 poles: 95.4 %")
                .defineInRange("efficiency", 0.954, 0.05, 1.0);
        b.pop();
        b.push("synchronousMotor");
        MOTOR_XL_MAX_FE = b.comment("Rated input of the very large synchronous motor (FE/t): 5 MW on the scale of the engines",
                        "(the V16's 1400 kW = 65 536 FE/t), about 18 M SU at the shaft")
                .defineInRange("maxFePerTick", 234057, 1, Integer.MAX_VALUE);
        MOTOR_XL_EFFICIENCY = b.comment("Share of the energy turned into rotation; large synchronous machines: 97.5 %")
                .defineInRange("efficiency", 0.975, 0.05, 1.0);
        MOTOR_XL_STRESS = b.comment("Stress capacity at the shaft at rated input and 256 rpm (SU). 1 000 000 (user's choice, was about",
                        "18 M): the recycle compressor takes 90 % of it, so the motor draws about 90 % of its rated input")
                .defineInRange("stressCapacity", 1_000_000, 1, Integer.MAX_VALUE);
        MOTOR_XL_COOLANT = b.comment("Cooling water through its air-to-water cooler at rated load (mB/t, cold port -> hot port).",
                        "Less water than the load asks for and the winding heats up (no water: it trips under a heavy load)")
                .defineInRange("coolantFlow", 1000, 1, 1_000_000);
        b.pop();
        b.push("smallMotor");
        SMALL_MOTOR_SU_PER_FE = b.comment("Create stress units per FE of the small motors (1, 2, 3 blocks; their capacity stays 16 384 /",
                        "32 768 / 65 536 SU). 20 (was the three-phase motors' 80 up to 1.5.0): they draw 4 times more, about",
                        "915 / 1 793 / 3 539 FE/t at full load")
                .defineInRange("suPerFe", 20.0, 0.001, 100000.0);
        b.pop();
        b.push("separator");
        SEPARATOR_FLOW = b.comment("Crude oil the refinery's centrifugal separator (desalter) washes at 256 rpm (mB/t); it follows the",
                        "shaft speed, nothing under 16 rpm")
                .defineInRange("flow", 100, 1, 1_000_000);
        SEPARATOR_SU_PER_RPM = b.comment("Torque of its bowl while it works (SU per rpm; 192 = 49 152 SU at 256 rpm, three quarters of the",
                        "3 block small motor); a tenth while idle")
                .defineInRange("suPerRpm", 192.0, 0.0, 1_000_000.0);
        SEPARATOR_SLUDGE = b.comment("Share of the crude spun out as oil sludge (water, salt, sediment)")
                .defineInRange("sludgeShare", 0.04, 0.0, 0.9);
        b.pop();
        b.push("worldgen");
        REFINERY_SITE = b.comment("Generate refinery sites in the world (very rare, on flat plains, savanna and desert; unpowered).",
                        "Takes effect for chunks generated from then on")
                .define("refinerySite", true);
        REFINERY_MAX_CUT = b.comment("Refinery sites: the most the earthworks may cut into a hill (blocks above the site platform, over the whole site;",
                        "a site is only placed where its terrain stays within this and the fill limit). The cuts are terraced 1:2 slopes")
                .defineInRange("refineryMaxCut", 28, 0, 30);
        REFINERY_MAX_FILL = b.comment("Refinery sites: the most the earthworks may fill a valley (blocks below the site platform), as an embankment falling 1:2")
                .defineInRange("refineryMaxFill", 22, 0, 30);
        REFINERY_BIOMES_EXTRA = b.comment("Refinery sites and other flat sites: extra biomes allowed, on top of the biome tags (#c:is_plains, #c:is_savanna,",
                        "#c:is_desert, #c:is_badlands and vanilla ones, so modded biomes with the common tags already count). Biome ids or #tags")
                .defineListAllowEmpty("refineryBiomes", List.of(), () -> "", o -> o instanceof String);
        REFINERY_BIOMES_EXCLUDED = b.comment("Refinery sites: biomes refused even if a tag allows them (ids or #tags), e.g. \"#c:is_mountain\"")
                .defineListAllowEmpty("refineryBiomesExcluded", List.of("#c:is_mountain", "#minecraft:is_mountain", "#c:is_swamp", "#c:is_wet/overworld", "#c:is_windswept", "#c:is_beach", "#c:is_river", "#c:is_icy"),
                        () -> "", o -> o instanceof String);
        REFINERY_AUTOMATION_BUS = b.comment("Refinery sites: lay the automation cabling (the AE2 cables of the template, the Nordlogix control room programs",
                        "and the network adapters on the machines; needs AE2 and Nordlogix). Off (default): no AE2 block and no PLC program is placed,",
                        "the cabinets and HMIs stay as decoration, to wire the site by hand (/mdg spawn refinery_site no_bus does the same once).",
                        "(Renamed from refineryAutomationBus, which was never read and defaulted to true.)")
                .define("refineryAutomationCabling", false);
        HILL_PLANT = b.comment("Generate hillside power stations in the world (rare, cut into mountain slopes rising 30 to 130 blocks over 120;",
                        "they come with a stock of heavy fuel oil and run on their own: pipe more fuel into the valve station at the foot).",
                        "Takes effect for chunks generated from then on")
                .define("hillPlant", true);
        LOCATE_SECONDS = b.comment("The most time (s) one /locate (or explorer map) may spend looking for this mod's structures on the server",
                        "thread before it gives up with \"not found\". The sites are very rare and each candidate costs terrain samples;",
                        "running the same /locate again searches farther. World generation is not affected")
                .defineInRange("locateSeconds", 10, 1, 45);
        b.pop();
        SERVER_SPEC = b.build();

        ModConfigSpec.Builder c = new ModConfigSpec.Builder();
        SOUND_VOLUME = c.comment("Engine sound volume (heard up to 32 blocks)")
                .defineInRange("soundVolume", 1.0, 0.0, 2.0);
        STACK_SOUND = c.comment("Also play a quiet copy of the engine loop at the exhaust stack")
                .define("stackSound", true);
        STARTER_SOUND = c.comment("Play <machine>.starter while cranking (4-stroke engines). The start sounds of the pack "
                + "already contain the starter, so this is off unless a separate starter sound is added")
                .define("starterSound", false);
        MOTOR_SOUND = c.comment("Sound of the three-phase motors: \"mixed\" (the A / B slider of each motor's panel), "
                + "\"drive\" (always A: dense chord and the drive's carrier whistle) or \"bundle\" (always B: tight high "
                + "whine of a big motor)")
                .define("motorSound", "mixed", o -> o instanceof String str && List.of("drive", "bundle", "mixed").contains(str));
        SMOKE_AMOUNT = c.comment("Exhaust plume at the stacks, as a share of the full amount (performance): 1 = full, "
                        + "0.25 = a light plume, 0 = no plume")
                .defineInRange("smokeAmount", 1.0, 0.0, 1.0);
        MUTE_TRAIN_SOUNDS = c.comment("A Create train with a locomotive engine block loses Create's rolling / steam chuffing sounds")
                .define("muteTrainSounds", true);
        SMOKE_DISTANCE = c.comment("Stacks farther than this (blocks) make no plume")
                .defineInRange("smokeDistance", 128, 16, 256);
        UPDATE_CHECK = c.comment("When joining a world, say in the chat if a newer version of the mod is on CurseForge "
                        + "(reads the public file list of the project once per game start)")
                .define("updateCheck", true);
        CLIENT_SPEC = c.build();
    }

    /**
     * 1.5.1: the petrol V8 and the Create petrol power unit became twin-turbo (more power, a little more efficient). A config
     * written by an older version still holds their old defaults: those exact values are moved to the new ones (a value the
     * player changed is kept). Run when the server config is loaded or reloaded.
     */
    public static void migrateDefaults(net.neoforged.fml.event.config.ModConfigEvent event) {
        if (event.getConfig().getSpec() != SERVER_SPEC || event instanceof net.neoforged.fml.event.config.ModConfigEvent.Unloading) return;
        boolean changed = false;
        Object[][] olds = {{MachineType.PETROL8, 8192, 0.35}, {MachineType.PETROLUNIT, 1280, 0.28}};
        for (Object[] o : olds) {
            MachineType t = (MachineType) o[0];
            ModConfigSpec.IntValue fe = FE_MAX.get(t);
            if (fe != null && fe.get() == (int) o[1]) { fe.set(t.defaultFe); changed = true; }
            ModConfigSpec.DoubleValue eff = EFFICIENCY.get(t);
            if (eff != null && Math.abs(eff.get() - (double) o[2]) < 1e-9) { eff.set(t.defaultEfficiency); changed = true; }
        }
        if (changed) SERVER_SPEC.save();
    }
}
