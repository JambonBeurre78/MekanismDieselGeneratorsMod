package com.jambonbeurre78.mdg.process;

import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.registry.ModFluids;
import net.minecraft.core.Direction;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * The refinery units (pack/src/plant_v5.py, one multiblock each). A unit works continuously: per tick it takes up to
 * `flow` mB of its first input (its feed) and every other input in its ratio to it, and makes each output in its ratio
 * to the feed (an item output: one item per `ratio` worth of 1 / ratio mB of feed). Throughput follows the shaft speed for
 * the units a Create shaft turns (`suPerRpm` > 0: what turns in real life, user's rule: pumps, compressors, fans,
 * blowers, the separator's bowl, the coker's drills, the agitator), else it needs `fe` per tick at full flow (taken by
 * any of its ports). Each slot is one port of the machine data (index in its ports list).
 */
public record RefineryUnit(MachineType type, int flow, float suPerRpm, int fe, @Nullable Direction driveSide, List<Slot> slots,
                           Special special) {

    /** PUMP: one tank, moves what it is given from its suction to its discharge at the shaft's speed. DRILL: crude from the oil
     *  deposit below the sea (see ProcessControllerBlockEntity.drillGate). BOP: no flow, "working" while its accumulator is charged.
     *  LOAD: the loading arm, fills the tank under its spout (a block or a Create contraption: a train's tank wagon).
     *  BOILER: the steam station's boiler: its fan turns on its shaft OR on FE, its fuel use follows the fuel's energy.
     *  TURBINE: the steam turbine-generator set: superheated steam in, FE out of its energy port, exhaust steam to the condenser
     *  (full output only while its exhaust is drained, else it vents and gives BACK_PRESSURE of it). */
    public enum Special { NONE, PULL_GAS, FLARE, STORE, PUMP, DRILL, BOP, LIFT, LOAD, BOILER, TURBINE }

    // ---- steam power station (pack/src/steamplant.py). One boiler feeds two turbine-generator sets, each with its condenser.
    /** Superheated steam one turbine set takes at full load (mB/t); the boiler makes twice that. */
    public static final int TURBINE_STEAM = 4096;
    /** FE per mB of superheated steam in the turbine set (condensing): 4096 x 192 = 786 432 FE/t, 1.5 x the W50. */
    public static final int TURBINE_FE_PER_MB = 192;
    /** Share of that the set still gives without a condenser (its exhaust vented against the atmosphere). */
    public static final double BACK_PRESSURE = 0.6;
    /** Fuel energy the boiler burns per mB of steam (FE): 240 -> 192 / 240 = 0.80 from fuel to FE for the whole chain
     *  (diesel gensets 0.51 .. 0.68, marine engine 0.75); heavy fuel oil (2400 FE/mB): 0.1 mB per mB of steam. */
    public static final int BOILER_FE_PER_MB = 240;
    /** Exhaust steam out of the turbine per mB in (the rest leaks at the glands): the boiler needs 2 % make-up water. */
    public static final double TURBINE_EXHAUST = 0.98;

    /** FE a unit gives at full load (the turbine set), 0 for the others. */
    public int feOutput() { return special == Special.TURBINE ? flow * TURBINE_FE_PER_MB : 0; }

    /** One port: input (fluids it takes: "#tag" or "namespace:id"; empty = any; an item input: the items it takes) or output
     *  (fluid or item) and its ratio. An optional output never holds the unit up: what does not fit is vented. */
    public record Slot(int port, boolean input, List<String> accepts, @Nullable Supplier<Fluid> fluid, @Nullable String item,
                       double ratio, int capacity, String key, boolean optional) {
        public Slot(int port, boolean input, List<String> accepts, @Nullable Supplier<Fluid> fluid, @Nullable String item,
                    double ratio, int capacity, String key) {
            this(port, input, accepts, fluid, item, ratio, capacity, key, false);
        }

        public boolean isItem() { return item != null; }
    }

    static Slot in(int port, String key, double ratio, String... accepts) {
        return new Slot(port, true, List.of(accepts), null, null, ratio, 16000, key);
    }

    static Slot out(int port, String key, double ratio, Supplier<Fluid> fluid) {
        return new Slot(port, false, List.of(), fluid, null, ratio, 16000, key);
    }

    /** An output that never stops the unit when it is not drained (added to units that already existed). */
    static Slot vent(int port, String key, double ratio, Supplier<Fluid> fluid) {
        return new Slot(port, false, List.of(), fluid, null, ratio, 16000, key, true);
    }

    static Slot item(int port, String key, double ratio, String item) {
        return new Slot(port, false, List.of(), null, item, ratio, 0, key);
    }

    /** Item input: items as "#tag" or "namespace:id" (the first one is the item shown), ratio = items per unit of feed. */
    static Slot itemIn(int port, String key, double ratio, String... accepts) {
        return new Slot(port, true, List.of(accepts), null, accepts[0], ratio, 0, key);
    }

    private static Supplier<Fluid> f(ModFluids.Fuel fuel) { return () -> fuel.source().get(); }

    private static Slot tank(int port, boolean input, String key, int capacity, String... accepts) {
        return new Slot(port, input, List.of(accepts), null, null, 1, capacity, key);
    }

    /** A pass-through unit (well tree, manifold, metering, pig launcher): takes at its first port, gives on at its second. */
    private static RefineryUnit pass(MachineType type, int flow, String... accepts) {
        return new RefineryUnit(type, flow, 0, 0, null, List.of(tank(0, true, "in", 4000, accepts), tank(1, false, "out", 4000)), Special.STORE);
    }

    /** A three-phase separator: crude in, oil / gas / produced water out, heated and controlled with a little FE. */
    private static RefineryUnit separator(MachineType type, int flow, int fe, double oil, double gas, double water) {
        return new RefineryUnit(type, flow, 0, fe, null, List.of(
                in(0, "crude", 1, "mekanismdieselgenerators:crude_oil"),
                out(1, "oil", oil, f(ModFluids.CRUDE_OIL)),
                out(2, "gas", gas, f(ModFluids.WET_GAS)),
                out(3, "water", water, f(ModFluids.PRODUCED_WATER))), Special.NONE);
    }

    private static final String[] GASES = {"mekanismdieselgenerators:refinery_gas", "mekanismdieselgenerators:sour_gas",
            "mekanismdieselgenerators:hydrogen", "mekanismdieselgenerators:compressed_hydrogen", "mekanismdieselgenerators:methane",
            "mekanismdieselgenerators:wet_gas", "mekanismdieselgenerators:dry_gas", "mekanismdieselgenerators:compressed_gas",
            "mekanismdieselgenerators:fuel_gas", "mekanismdieselgenerators:acid_gas",
            "#c:methane", "#c:natural_gas", "#c:lpg", "#c:hydrogen"};

    /** What the steam plant's burners take: the refinery's gases and the fuel oils. */
    private static final String[] STEAM_FUELS = java.util.stream.Stream.concat(java.util.Arrays.stream(GASES),
            java.util.stream.Stream.of("mekanismdieselgenerators:heavy_fuel", "#c:heavy_fuel", "#c:fuel_oil")).toArray(String[]::new);

    /** What the steam station's boiler burns: the steam plant's fuels plus the light fuel oils and diesel, and the plant's waste oils (sludge, used engine oil: low energy, see FuelEnergy). */
    private static final String[] BOILER_FUELS = java.util.stream.Stream.concat(java.util.Arrays.stream(STEAM_FUELS),
            java.util.stream.Stream.of("#c:light_fuel", "#c:diesel", "mekanismdieselgenerators:diesel",
                    "mekanismdieselgenerators:oil_sludge", "mekanismdieselgenerators:used_engine_oil")).toArray(String[]::new);

    public static final List<RefineryUnit> ALL = List.of(
            // air cooler: hot water through the tube bundle, the fan on top (motor standing on it, shaft down)
            new RefineryUnit(MachineType.RADIATOR, 2000, 64f, 0, Direction.UP, List.of(
                    in(0, "hot", 1, "#mekanismdieselgenerators:hot_water"),
                    out(1, "cold", 1, () -> Fluids.WATER)), Special.NONE),
            // crude furnace: desalted crude heated by burning gas, the burners' air fan on a lying motor
            new RefineryUnit(MachineType.FURNACE, 100, 128f, 0, Direction.EAST, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:desalted_crude"),
                    in(1, "fuel_gas", 0.05, GASES),
                    out(2, "hot_crude", 1, f(ModFluids.HOT_CRUDE))), Special.NONE),
            // atmospheric distillation column: draw-offs from the top down, gas at the head, residue at the bottom
            new RefineryUnit(MachineType.COLUMN, 100, 0, 8000, null, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:hot_crude"),
                    out(1, "residue", 0.20, f(ModFluids.ATMOSPHERIC_RESIDUE)),
                    out(2, "naphtha", 0.15, f(ModFluids.NAPHTHA)),
                    out(3, "kerosene", 0.12, f(ModFluids.KEROSENE)),
                    out(4, "diesel", 0.25, f(ModFluids.DIESEL)),
                    out(5, "gas_oil", 0.15, f(ModFluids.GAS_OIL)),
                    out(6, "heavy_fuel", 0.08, f(ModFluids.HEAVY_FUEL)),
                    out(7, "gas", 0.05, f(ModFluids.REFINERY_GAS))), Special.NONE),
            // vacuum column: the residue again, under vacuum (its gas head must be drawn off by the vacuum pump)
            new RefineryUnit(MachineType.VACUUM_COLUMN, 50, 0, 6000, null, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:atmospheric_residue"),
                    out(1, "vacuum_residue", 0.25, f(ModFluids.VACUUM_RESIDUE)),
                    out(2, "gas_oil", 0.25, f(ModFluids.GAS_OIL)),
                    out(3, "vgo", 0.30, f(ModFluids.VACUUM_GAS_OIL)),
                    out(4, "heavy_fuel", 0.15, f(ModFluids.HEAVY_FUEL)),
                    out(5, "gas", 0.05, f(ModFluids.REFINERY_GAS))), Special.NONE),
            // vacuum pump: draws the gas out of the block at its suction port, pushes it out of the other one
            new RefineryUnit(MachineType.VACUUM_PUMP, 500, 64f, 0, Direction.DOWN, List.of(
                    in(0, "suction", 1),
                    out(1, "discharge", 1, null)), Special.PULL_GAS),
            // flare: burns any gas it gets, a little condensate out of its knock-out drum
            new RefineryUnit(MachineType.FLARE, 200, 0, 0, null, List.of(
                    in(0, "gas", 1, GASES),
                    out(1, "condensate", 0.02, f(ModFluids.NAPHTHA))), Special.FLARE),
            // delayed coker: the heaviest residue cracked into gas oil and petroleum coke, the drills on two standing motors
            new RefineryUnit(MachineType.COKER, 50, 256f, 0, Direction.UP, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:vacuum_residue", "mekanismdieselgenerators:atmospheric_residue",
                            "mekanismdieselgenerators:oil_sludge"),
                    out(1, "gas_oil", 0.6, f(ModFluids.GAS_OIL)),
                    item(2, "coke", 1 / 200.0, "mekanismdieselgenerators:petroleum_coke")), Special.NONE),
            // hydrotreater: gas oil + compressed hydrogen -> diesel, the sulphur leaves as sour gas
            new RefineryUnit(MachineType.HYDROTREATER, 50, 0, 6000, null, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:gas_oil", "#c:gas_oil"),
                    in(1, "hydrogen", 0.1, "mekanismdieselgenerators:compressed_hydrogen"),
                    out(2, "diesel", 0.95, f(ModFluids.DIESEL)),
                    out(3, "sour_gas", 0.15, f(ModFluids.SOUR_GAS)),
                    // its wash water (to the sour water stripper); vented when nothing drains it, as before it had this port
                    vent(4, "sour_water", 0.1, f(ModFluids.SOUR_WATER))), Special.NONE),
            // catalytic reformer: naphtha -> reformate (gasoline base) + hydrogen
            new RefineryUnit(MachineType.REFORMER, 50, 0, 8000, null, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:naphtha", "#c:naphtha"),
                    out(1, "reformate", 0.85, f(ModFluids.REFORMATE)),
                    out(2, "hydrogen", 0.15, f(ModFluids.HYDROGEN))), Special.NONE),
            // recycle compressor on the 5 MW motor: hydrogen up to the hydrotreater's pressure; 3515 SU/rpm = 90 % of the
            // motor's 1 M SU at 256 rpm (user's rule: 10 % left)
            new RefineryUnit(MachineType.RECYCLE_COMPRESSOR, 100, 3515f, 0, Direction.SOUTH, List.of(
                    in(0, "hydrogen", 1, "mekanismdieselgenerators:hydrogen", "#c:hydrogen"),
                    out(1, "compressed", 1, f(ModFluids.COMPRESSED_HYDROGEN))), Special.NONE),
            // Claus unit: sour gas burnt to sulphur, the tail gas to the flare; the air blower on a lying motor
            new RefineryUnit(MachineType.CLAUS, 50, 128f, 0, Direction.EAST, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:sour_gas", "mekanismdieselgenerators:acid_gas"),
                    item(1, "sulfur", 1 / 100.0, "mekanismdieselgenerators:sulfur"),
                    out(2, "tail_gas", 0.5, f(ModFluids.REFINERY_GAS))), Special.NONE),
            // storage tank: 512 buckets of one fluid, in at one side, out at the other
            new RefineryUnit(MachineType.STORAGE_TANK, 2000, 0, 0, null, List.of(
                    new Slot(0, true, List.of(), null, null, 1, 256000, "stored"),
                    new Slot(1, false, List.of(), null, null, 1, 256000, "out")), Special.STORE),
            // blending: reformate + naphtha stirred into gasoline, the agitator on a standing motor
            new RefineryUnit(MachineType.BLENDING, 100, 64f, 0, Direction.UP, List.of(
                    in(0, "reformate", 1, "mekanismdieselgenerators:reformate"),
                    in(1, "naphtha", 0.5, "mekanismdieselgenerators:naphtha", "#c:naphtha", "mekanismdieselgenerators:isomerate", "mekanismdieselgenerators:alkylate"),
                    out(2, "gasoline", 1.5, f(ModFluids.GASOLINE))), Special.NONE),
            // fluid catalytic cracker: vacuum gas oil cracked into gasoline, gas at the regenerator; air blower on a lying motor
            new RefineryUnit(MachineType.FCC, 100, 256f, 0, Direction.EAST, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:vacuum_gas_oil", "mekanismdieselgenerators:gas_oil"),
                    out(1, "gasoline", 0.6, f(ModFluids.GASOLINE)),
                    out(2, "gas", 0.3, f(ModFluids.REFINERY_GAS))), Special.NONE),
            // W50 plant: lube oil separator (the engine's oil out -> clean oil back; the oil recirculates, so only 0.01 % of used oil is sludge and clean oil passes whole), motor standing on the skid, shaft down
            new RefineryUnit(MachineType.LUBE_SEPARATOR, 400, 32f, 0, Direction.UP, List.of(
                    in(0, "dirty_oil", 1, "mekanismdieselgenerators:used_engine_oil", "mekanismdieselgenerators:engine_oil", "#mekanismdieselgenerators:lubricants"),
                    out(1, "clean_oil", 0.9999, f(ModFluids.ENGINE_OIL)),
                    out(2, "sludge", 0.0001, f(ModFluids.OIL_SLUDGE))), Special.NONE),
            // heavy fuel purifier pair
            new RefineryUnit(MachineType.FUEL_PURIFIER, 200, 64f, 0, Direction.UP, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:heavy_fuel", "#c:heavy_fuel", "#c:fuel_oil"),
                    out(1, "heavy_fuel", 0.97, f(ModFluids.HEAVY_FUEL)),
                    out(2, "sludge", 0.03, f(ModFluids.OIL_SLUDGE))), Special.NONE),
            // fuel booster: pumps the heavy fuel on to the engine's fuel port (heated to injection viscosity)
            new RefineryUnit(MachineType.FUEL_BOOSTER, 200, 32f, 0, Direction.EAST, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:heavy_fuel", "#c:heavy_fuel", "#c:fuel_oil"),
                    out(1, "heavy_fuel", 1, f(ModFluids.HEAVY_FUEL))), Special.NONE),
            // ---- offshore platform (pack/src/offshore_v2_game.py): drilling
            // top drive: turns the drill string on its W22; the oil comes up while mud circulates, the drawworks hoists and the BOP is armed
            new RefineryUnit(MachineType.OFS_TOPDRIVE, 100, 128f, 0, Direction.UP, List.of(
                    in(0, "mud", 1, "mekanismdieselgenerators:drilling_mud"),
                    out(1, "crude", 1, f(ModFluids.CRUDE_OIL))), Special.DRILL),
            // drawworks: the winch of the rig, two W22 on its gearboxes (one each end, 96 SU/rpm each: 75% of a 2-block W22, no overheating)
            new RefineryUnit(MachineType.OFS_DRAWWORKS, 16, 96f, 0, Direction.WEST, List.of(), Special.NONE),
            // triplex mud pump on a W22: drilling mud from the mud system up to the top drive
            new RefineryUnit(MachineType.OFS_MUD_PUMP, 300, 200f, 0, Direction.SOUTH, List.of(
                    tank(0, true, "suction", 4000, "mekanismdieselgenerators:drilling_mud"),
                    tank(1, false, "discharge", 4000)), Special.PUMP),
            // mud system: mixes drilling mud from water, the two agitators on W22
            new RefineryUnit(MachineType.OFS_MUD_SYSTEM, 300, 64f, 0, Direction.UP, List.of(
                    in(0, "water", 1, "minecraft:water"),
                    out(1, "mud", 1, f(ModFluids.DRILLING_MUD))), Special.NONE),
            // blowout preventer: nothing flows through it here, it is armed while the accumulator nearby holds its pressure
            new RefineryUnit(MachineType.OFS_BOP, 1, 0, 0, null, List.of(), Special.BOP),
            // BOP accumulator: a hydraulic pump on a W22 charges the bottles with hydraulic fluid
            new RefineryUnit(MachineType.OFS_ACCUMULATOR, 50, 32f, 0, Direction.EAST, List.of(
                    out(0, "pressure", 1, f(ModFluids.HYDRAULIC_FLUID))), Special.NONE),
            // ---- production
            pass(MachineType.OFS_XMAS_TREE, 100, "mekanismdieselgenerators:crude_oil"),
            pass(MachineType.OFS_MANIFOLD, 400, "mekanismdieselgenerators:crude_oil"),
            separator(MachineType.OFS_HP_SEPARATOR, 400, 600, 0.84, 0.20, 0.06),
            separator(MachineType.OFS_LP_SEPARATOR, 400, 400, 0.93, 0.06, 0.04),
            separator(MachineType.OFS_TEST_SEPARATOR, 100, 200, 0.85, 0.20, 0.05),
            // crude polishing centrifuge: its bowl on a W22 standing in the frame
            new RefineryUnit(MachineType.OFS_CENTRIFUGE, 150, 64f, 0, Direction.DOWN, List.of(
                    in(0, "crude", 1, "mekanismdieselgenerators:crude_oil"),
                    // the platform exports plain (stabilised, dewatered) crude: desalting is the refinery's job
                    out(1, "crude", 0.98, f(ModFluids.CRUDE_OIL)),
                    out(2, "water", 0.02, f(ModFluids.PRODUCED_WATER))), Special.NONE),
            // fiscal metering skid and pig launcher: any fluid passes (the pipe flow shows in the meters)
            pass(MachineType.OFS_METERING, 2000),
            pass(MachineType.OFS_PIG_LAUNCHER, 1000),
            // ---- gas
            // compression train: the gas turbine on the same shaft burns 4 % of the gas it compresses
            new RefineryUnit(MachineType.OFS_COMPRESSOR_TRAIN, 400, 0, 0, null, List.of(
                    in(0, "gas", 1.04, "mekanismdieselgenerators:dry_gas", "mekanismdieselgenerators:wet_gas"),
                    out(1, "compressed", 1, f(ModFluids.COMPRESSED_GAS))), Special.NONE),
            // glycol dehydration: wet gas dried (FE for the reboiler burner and the pumps)
            new RefineryUnit(MachineType.OFS_GLYCOL, 200, 0, 1000, null, List.of(
                    in(0, "wet", 1, "mekanismdieselgenerators:wet_gas"),
                    out(1, "dry", 0.995, f(ModFluids.DRY_GAS))), Special.NONE),
            // flare knock-out drum: the liquids drop out, the gas goes on to the flare
            new RefineryUnit(MachineType.OFS_KO_DRUM, 400, 0, 0, null, List.of(
                    in(0, "gas", 1, GASES),
                    out(1, "gas_out", 0.98, f(ModFluids.REFINERY_GAS)),
                    out(2, "drain", 0.02, f(ModFluids.PRODUCED_WATER))), Special.NONE),
            // ---- water
            // seawater lift pump: a caisson hanging in the sea, W22 on its head; it only draws while the sea is under it
            new RefineryUnit(MachineType.OFS_LIFT_PUMP, 1000, 128f, 0, Direction.UP, List.of(
                    out(0, "seawater", 1, f(ModFluids.SEAWATER))), Special.LIFT),
            // deaeration tower: seawater stripped of its oxygen under the vacuum pump's draw (W22 standing in the frame)
            new RefineryUnit(MachineType.OFS_DEAERATOR, 500, 64f, 0, Direction.DOWN, List.of(
                    in(0, "seawater", 1, "mekanismdieselgenerators:seawater"),
                    out(1, "injection", 1, f(ModFluids.INJECTION_WATER))), Special.NONE),
            // water injection pump on the medium W22: injection water down into the reservoir (it keeps the pressure: more oil)
            new RefineryUnit(MachineType.OFS_INJECTION_PUMP, 400, 1000f, 0, Direction.SOUTH, List.of(
                    in(0, "water", 1, "mekanismdieselgenerators:injection_water")), Special.NONE),
            // produced water hydrocyclones: the oil spun out of the water (nothing turns, a little FE for the controls)
            new RefineryUnit(MachineType.OFS_HYDROCYCLONES, 400, 0, 200, null, List.of(
                    in(0, "produced", 1, "mekanismdieselgenerators:produced_water"),
                    out(1, "clean", 0.98, () -> Fluids.WATER),
                    out(2, "oil", 0.02, f(ModFluids.CRUDE_OIL))), Special.NONE),
            // fresh water maker: reverse osmosis, the high pressure pump on a W22; the brine goes back to the sea
            new RefineryUnit(MachineType.OFS_FRESH_WATER, 300, 128f, 0, Direction.EAST, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:seawater"),
                    out(1, "brine", 0.6, f(ModFluids.SEAWATER)),
                    out(2, "fresh", 0.4, () -> Fluids.WATER)), Special.NONE),
            // ---- refinery, second lot (pack/src/refinery_new.py): gas treating
            // amine unit: the absorber washes the H2S out of the sour gas (sweet fuel gas out of its top), the regenerator boils it
            // out of the amine again (acid gas, to the Claus unit); the amine pump on a W22 in the gap, the reboiler on FE
            new RefineryUnit(MachineType.AMINE_UNIT, 200, 64f, 2000, Direction.UP, List.of(
                    in(0, "sour_gas", 1, "mekanismdieselgenerators:sour_gas", "mekanismdieselgenerators:refinery_gas",
                            "mekanismdieselgenerators:wet_gas"),
                    out(1, "fuel_gas", 0.85, f(ModFluids.FUEL_GAS)),
                    out(2, "acid_gas", 0.15, f(ModFluids.ACID_GAS))), Special.NONE),
            // sour water stripper: H2S and ammonia boiled out of the sour water (FE reboiler); the stripped water goes on to the
            // waste water treatment
            new RefineryUnit(MachineType.SOUR_WATER_STRIPPER, 200, 0, 1500, null, List.of(
                    in(0, "sour_water", 1, "mekanismdieselgenerators:sour_water"),
                    out(1, "waste_water", 0.95, f(ModFluids.WASTE_WATER)),
                    out(2, "acid_gas", 0.05, f(ModFluids.ACID_GAS))), Special.NONE),
            // gas plant: the debutaniser stabilises the naphtha and takes the LPG out of it and of the refinery gas, the C3 / C4
            // splitter parts it into propane and butane; the reflux pump on a W22 in the gap, the reboilers on FE
            new RefineryUnit(MachineType.GAS_PLANT, 100, 64f, 4000, Direction.UP, List.of(
                    in(0, "naphtha", 1, "mekanismdieselgenerators:naphtha", "#c:naphtha"),
                    in(1, "gas", 0.5, "mekanismdieselgenerators:refinery_gas", "mekanismdieselgenerators:wet_gas",
                            "mekanismdieselgenerators:dry_gas"),
                    out(2, "light_naphtha", 0.75, f(ModFluids.LIGHT_NAPHTHA)),
                    out(3, "fuel_gas", 0.1, f(ModFluids.FUEL_GAS)),
                    out(4, "propane", 0.3, f(ModFluids.PROPANE)),
                    out(5, "butane", 0.35, f(ModFluids.BUTANE))), Special.NONE),
            // ---- hydrogen and isomerisation
            // hydrogen plant: methane reformed with steam over the catalyst tubes of the FE-fired box (CH4 + 2 H2O -> CO2 + 4 H2, the
            // CO2 leaves by the stack), the PSA gives pure hydrogen; the feed gas compressor on a W22 standing in the corner
            new RefineryUnit(MachineType.HYDROGEN_PLANT, 100, 64f, 6000, Direction.UP, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:methane", "#c:methane", "#c:natural_gas",
                            "mekanismdieselgenerators:fuel_gas", "mekanismdieselgenerators:dry_gas"),
                    in(1, "water", 1.5, "minecraft:water"),
                    out(2, "hydrogen", 3.0, f(ModFluids.HYDROGEN))), Special.NONE),
            // isomerisation: light naphtha + a little hydrogen over the two reactors -> isomerate (high octane, for the blending),
            // the deisohexaniser's light gas out of its top
            new RefineryUnit(MachineType.ISOMERISATION, 100, 0, 4000, null, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:light_naphtha", "#c:naphtha"),
                    in(1, "hydrogen", 0.05, "mekanismdieselgenerators:hydrogen", "mekanismdieselgenerators:compressed_hydrogen", "#c:hydrogen"),
                    out(2, "isomerate", 0.95, f(ModFluids.ISOMERATE)),
                    out(3, "gas", 0.1, f(ModFluids.REFINERY_GAS))), Special.NONE),
            // ---- utilities and offsites
            // sulphur pit + granulator: the Claus units' sulphur melted in the pit, dropped down the tower onto the rotary drum
            // (turned by a W22 standing in the corner) and set into granules by the cooling water
            new RefineryUnit(MachineType.SULFUR_GRANULATOR, 10, 128f, 0, Direction.UP, List.of(
                    itemIn(0, "sulfur", 1 / 50.0, "mekanismdieselgenerators:sulfur", "#c:sulfur"),
                    in(1, "water", 1, "minecraft:water"),
                    item(2, "granules", 1 / 50.0, "mekanismdieselgenerators:sulfur_granules")), Special.NONE),
            // steam plant: two package boilers burning fuel gas or fuel oil, their feed pumps on two W22, the forced draught fans
            // on FE; the steam (Modern Industrialization's, c:steam or ours) goes out of the header, also into Mekanism's pipes
            new RefineryUnit(MachineType.STEAM_PLANT, 400, 64f, 1000, Direction.UP, List.of(
                    in(1, "water", 1, "minecraft:water"),
                    in(0, "fuel", 0.04, STEAM_FUELS),
                    out(2, "steam", 1, ProcessControllerBlockEntity::steamFluid)), Special.NONE),
            // rail loading arm: what comes in at its foot goes down the drop pipe into the tank under the spout (a block or a Create
            // contraption: a train's tank wagon); the swivel and the loading pump on a W22
            new RefineryUnit(MachineType.LOADING_ARM, 500, 32f, 0, Direction.UP, List.of(
                    tank(0, true, "product", 16000)), Special.LOAD),
            // waste water treatment: the oil skimmed and the water aerated (compressed air in, the blower on a W22), the sludge
            // settled in the clarifier (its scraper on a W22) and the water polished by the sand filters; FE for the rest
            new RefineryUnit(MachineType.WASTE_WATER_TREATMENT, 400, 64f, 500, Direction.UP, List.of(
                    in(0, "waste_water", 1, "mekanismdieselgenerators:waste_water", "mekanismdieselgenerators:produced_water"),
                    in(1, "air", 0.05, "mekanismdieselgenerators:compressed_air"),
                    out(2, "water", 0.98, () -> Fluids.WATER),
                    item(3, "sludge", 1 / 400.0, "mekanismdieselgenerators:oily_sludge")), Special.NONE),
            // ---- third lot (pack/src/refinery_new2.py)
            // hydrocracker: vacuum gas oil cracked under hydrogen pressure into naphtha, kerosene and diesel (volume swells), the
            // off-gas out of the fractionator's top; the recycle gas compressor on a W22 in the corner, the charge heater on FE
            new RefineryUnit(MachineType.HYDROCRACKER, 50, 128f, 6000, Direction.UP, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:vacuum_gas_oil", "#c:gas_oil"),
                    in(1, "hydrogen", 0.2, "mekanismdieselgenerators:compressed_hydrogen", "mekanismdieselgenerators:hydrogen", "#c:hydrogen"),
                    out(2, "naphtha", 0.25, f(ModFluids.NAPHTHA)),
                    out(3, "kerosene", 0.3, f(ModFluids.KEROSENE)),
                    out(4, "diesel", 0.45, f(ModFluids.DIESEL)),
                    vent(5, "off_gas", 0.1, f(ModFluids.FUEL_GAS))), Special.NONE),
            // alkylation: light olefins (the gas plant's propane / butane) and isobutane (butane) joined over the acid into
            // alkylate (high octane, blended into gasoline) with a little LPG; the spent acid is drawn off the settler
            // (vented when nothing drains it); the contactor's agitator on a W22, the refrigeration on FE
            new RefineryUnit(MachineType.ALKYLATION, 60, 64f, 3000, Direction.UP, List.of(
                    in(0, "olefins", 1, "mekanismdieselgenerators:propane", "mekanismdieselgenerators:butane"),
                    in(1, "isobutane", 1.1, "mekanismdieselgenerators:butane"),
                    out(2, "alkylate", 1.7, f(ModFluids.ALKYLATE)),
                    out(3, "lpg", 0.2, f(ModFluids.PROPANE)),
                    vent(4, "spent_acid", 0.02, f(ModFluids.SPENT_ACID))), Special.NONE),
            // kerosene hydrotreater: kerosene + a little hydrogen over the reactor, the stripper takes the off-gas off the jet fuel (FE)
            new RefineryUnit(MachineType.KEROSENE_HYDROTREATER, 80, 0, 3000, null, List.of(
                    in(0, "feed", 1, "mekanismdieselgenerators:kerosene", "#c:kerosene"),
                    in(1, "hydrogen", 0.02, "mekanismdieselgenerators:compressed_hydrogen", "mekanismdieselgenerators:hydrogen", "#c:hydrogen"),
                    out(2, "jet_fuel", 0.97, f(ModFluids.JET_FUEL)),
                    vent(3, "off_gas", 0.05, f(ModFluids.FUEL_GAS))), Special.NONE),
            // Claus tail gas unit (SCOT type): the Claus tail gas reheated and hydrogenated, quenched (sour water out of the foot),
            // scrubbed by the amine (treated gas to the incinerator, vented when not drained), the regenerator's acid gas back
            // to the Claus unit (FE for the reheater and the reboiler)
            new RefineryUnit(MachineType.TAIL_GAS_UNIT, 100, 0, 2500, null, List.of(
                    in(0, "tail_gas", 1, "mekanismdieselgenerators:refinery_gas", "mekanismdieselgenerators:sour_gas"),
                    vent(1, "treated_gas", 0.85, f(ModFluids.TREATED_GAS)),
                    out(2, "sour_water", 0.12, f(ModFluids.SOUR_WATER)),
                    out(3, "acid_gas", 0.08, f(ModFluids.ACID_GAS))), Special.NONE),
            // ---- steam power station (pack/src/steamplant.py)
            // tower boiler: feedwater (the condensate back + make-up) into superheated steam, burning heavy fuel oil (or fuel oil,
            // diesel, fuel gas: the fuel ratio is for heavy fuel oil, the tick scales it by the fuel's energy); the forced
            // draught fan turns on the W22 lying east of it (128 SU/rpm) or, without a shaft, on 4 000 FE/t
            new RefineryUnit(MachineType.STEAM_BOILER, 2 * TURBINE_STEAM, 128f, 4000, Direction.EAST, List.of(
                    new Slot(1, true, List.of("minecraft:water"), null, null, 1, 64000, "feedwater"),
                    new Slot(0, true, List.of(BOILER_FUELS), null, null, BOILER_FE_PER_MB / 2400.0, 16000, "fuel"),
                    new Slot(2, false, List.of(), f(ModFluids.SUPERHEATED_STEAM), null, 1, 32000, "steam")), Special.BOILER),
            // turbine-generator set: superheated steam in at the valve chest, FE out of the generator's terminal box, exhaust
            // steam out of the LP hood to its condenser
            new RefineryUnit(MachineType.STEAM_TURBINE, TURBINE_STEAM, 0, 0, null, List.of(
                    new Slot(0, true, List.of("mekanismdieselgenerators:superheated_steam"), null, null, 1, 32000, "steam"),
                    new Slot(1, false, List.of(), ProcessControllerBlockEntity::steamFluid, null, TURBINE_EXHAUST, 8192, "exhaust")),
                    Special.TURBINE),
            // surface condenser: the turbine's exhaust steam condensed on the tubes (condensate back to the boiler), the
            // cooling water warmed through them (to the cooling towers / air coolers)
            new RefineryUnit(MachineType.STEAM_CONDENSER, TURBINE_STEAM + 64, 0, 0, null, List.of(
                    new Slot(0, true, List.of("#c:steam", "mekanismdieselgenerators:steam"), null, null, 1, 16000, "exhaust"),
                    new Slot(2, true, List.of("minecraft:water"), null, null, 1, 16000, "cooling"),
                    new Slot(1, false, List.of(), () -> Fluids.WATER, null, 1, 16000, "condensate"),
                    new Slot(3, false, List.of(), () -> ModFluids.HOT_WATER.get(), null, 1, 16000, "warm")), Special.NONE)
    );


    @Nullable
    public static RefineryUnit of(MachineType t) {
        for (RefineryUnit u : ALL) if (u.type == t) return u;
        return null;
    }

    public boolean shaft() { return suPerRpm > 0; }

    /** Drive ends on both sides of the machine (the drawworks has a motor at each end): the shaft may come in from either. */
    public boolean driveBoth() { return type == MachineType.OFS_DRAWWORKS; }

    @Nullable
    public Slot slotAt(int port) {
        for (Slot s : slots) if (s.port == port) return s;
        return null;
    }
}
