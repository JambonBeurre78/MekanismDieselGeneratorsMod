package com.jambonbeurre78.mdg.compat.ponder;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.registry.ModItems;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.createmod.ponder.api.registration.SharedTextRegistrationHelper;
import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/** Ponder scenes (Create's Ponder library). Loaded only when the "ponder" mod is present. */
public class MdgPonderPlugin implements PonderPlugin {
    public static void register() {
        PonderIndex.addPlugin(new MdgPonderPlugin());
    }

    @Override
    public String getModId() { return MDG.MODID; }

    private static ResourceLocation id(String path) { return MDG.id(path); }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        // every machine: its scene on the wrench, the control panel and each construction block it uses
        for (MachineType type : MachineType.values()) {
            java.util.Set<ResourceLocation> items = new java.util.LinkedHashSet<>(List.of(id("genset_wrench"), id("control_panel")));
            for (com.jambonbeurre78.mdg.genset.MachineData.Cell c : com.jambonbeurre78.mdg.genset.MachineData.get(type).cells) {
                if (c.symbol() != '_') items.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                        com.jambonbeurre78.mdg.registry.ModBlocks.construction(c.symbol())));
            }
            helper.forComponents(List.copyOf(items)).addStoryBoard(type.id(), (scene, util) -> MdgPonderScenes.genset(scene, util, type));
        }
        helper.forComponents(id("exhaust_pipe"), id("exhaust_pipe_insulated"), id("exhaust_stack"), id("exhaust_outlet"), id("engine_oil"),
                        id("engine_piston"), id("connecting_rod"), id("fuel_pump"), id("water_pump"))
                .addStoryBoard("genset6", (scene, util) -> MdgPonderScenes.genset(scene, util, MachineType.GENSET6));
        helper.forComponents(id("load_bank")).addStoryBoard("load_bank",
                (scene, util) -> MdgPonderScenes.single(scene, util, "load_bank", "Testing an engine with the load bank", "loadbank_1", "loadbank_2"));
        helper.forComponents(id("portable_genset")).addStoryBoard("portable_genset",
                (scene, util) -> MdgPonderScenes.single(scene, util, "portable_genset", "The portable petrol genset", "portable_1", "portable_2"));
        helper.forComponents(id("jerrycan")).addStoryBoard("portable_genset",
                (scene, util) -> MdgPonderScenes.single(scene, util, "jerrycan", "The jerrycan", "jerry_1", "jerry_2"));
        helper.forComponents(id("fuel_dispenser")).addStoryBoard("fuel_dispenser",
                (scene, util) -> MdgPonderScenes.single(scene, util, "fuel_dispenser", "The fuel dispenser", "dispenser_1", "dispenser_2"));
        helper.forComponents(id("tank_controller"), id("controller_process")).addStoryBoard("dump_modes",
                (scene, util) -> MdgPonderScenes.single(scene, util, "dump_modes", "Dump modes of the refinery outputs", "dump_1", "dump_2", "dump_3"));
        helper.forComponents(id("cooling_tower_controller"), id("cooling_tower_casing"), id("cooling_tower_valve"),
                        id("cooling_tower_louver"), id("cooling_tower_fill"))
                .addStoryBoard("cooling_tower", MdgPonderScenes::coolingTower);
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        ResourceLocation tag = id("diesel_generators");
        helper.registerTag(tag).addToIndex().item(ModItems.WRENCH.get())
                .title("Diesel Generators").description("Diesel gensets and cooling towers").register();
        helper.addToTag(tag).add(id("control_panel")).add(id("genset_wrench")).add(id("exhaust_stack"))
                .add(id("cooling_tower_controller")).add(id("petrol_cylinder_block")).add(id("turbo_casing"))
                .add(id("port_item")).add(id("load_bank"))
                .add(id("portable_genset")).add(id("engine_oil")).add(id("jerrycan")).add(id("fuel_dispenser")).add(id("community_engine"));
    }

    /** Ponder text, English only (lang key <modid>.ponder.shared.<key>). */
    public static final Map<String, String> TEXT = Map.ofEntries(
            Map.entry("build", "Build the structure with the construction blocks, layer by layer"),
            Map.entry("layer", "Layer %1$s of %2$s: %3$s"),
            Map.entry("tower_run", "Hot water in, cooled water out: the steam leaves through the top"),
            Map.entry("port_fe", "Energy port: FE output, pushed into the cable"),
            Map.entry("wrench", "Right click a construction block with the wrench (or a Create wrench)"),
            Map.entry("formed", "The blocks turn into the engine. Breaking any piece takes it apart again"),
            Map.entry("exhaust", "Lead the exhaust from the outlet to a stack in the open air, or the fumes stay inside"),
            Map.entry("start", "Start it with a redstone signal or by clicking the control panel"),
            Map.entry("tower_build", "Build closed rings of shell blocks on a closed basin floor. Any shape works"),
            Map.entry("tower_top", "The top stays open: the steam leaves here"),
            Map.entry("tower_controller", "The controller sits in the wall of the first level, screen outwards"),
            Map.entry("tower_valve_in", "Red valve: takes hot water, and water to make up for the evaporation"),
            Map.entry("tower_valve_out", "Blue valve: gives the cooled water. Use the wrench to switch a valve"),
            Map.entry("tower_louver", "Air inlets around the base give the full natural draught"),
            Map.entry("about_w50", "Wartsila 18V50DF: 524 288 FE/t. Starts on compressed air (air port), runs on natural gas with a little diesel to light it, or on heavy fuel. Its oil goes round an external loop: oil out, lube oil separator, pump, back to the oil port"),
            Map.entry("about_motor", "Three-phase motor (WEG W22, 370 kW): energy into the terminal box, a Create shaft out of the drive end. Scroll the drive end to set the speed; heavy loads start slowly, too heavy a load stalls it"),
            Map.entry("about_motor_m", "Medium three-phase motor (75 kW): energy in, a Create shaft out. Speed on the drive end; a PLC can set it from any block of the motor"),
            Map.entry("about_motor_xl", "5 MW synchronous motor for the big compressors. It needs cooling water: cold water in, hot water out, or its winding overheats"),
            Map.entry("about_separator", "Desalter: crude oil in, desalted crude out, a little sludge for the coker. Turned by a Create shaft from below"),
            Map.entry("about_radiator", "Air cooler: hot water in, cold water out. Its fan turns on a Create shaft"),
            Map.entry("about_furnace", "Furnace: desalted crude and fuel gas in, hot crude out for the distillation column"),
            Map.entry("about_column", "Distillation column: hot crude in; gas, naphtha, kerosene, diesel, gas oil, heavy fuel and residue out of its draw-offs. Runs on energy"),
            Map.entry("about_vacuum_column", "Vacuum column: atmospheric residue in; gas oil, vacuum gas oil, heavy fuel and vacuum residue out. Its gas outlet must be drawn by the vacuum pump"),
            Map.entry("about_vacuum_pump", "Vacuum pump: draws the gas of the vacuum column through its west port"),
            Map.entry("about_flare", "Flare: burns the refinery gases you do not use"),
            Map.entry("about_coker", "Coker: residue and sludge in, gas oil and petroleum coke out. Two shafts from the top"),
            Map.entry("about_hydrotreater", "Hydrotreater: gas oil and compressed hydrogen in, clean diesel and sour gas out. Runs on energy"),
            Map.entry("about_reformer", "Reformer: naphtha in, reformate and hydrogen out. Runs on energy"),
            Map.entry("about_recycle_compressor", "Recycle compressor: hydrogen in, compressed hydrogen out. Needs a big shaft: the 5 MW motor"),
            Map.entry("about_claus", "Claus unit: sour gas in, sulphur and tail gas out"),
            Map.entry("about_storage_tank", "Storage tank: 256 buckets of any fluid. In on one side, out on the other"),
            Map.entry("about_blending", "Blending: reformate and naphtha stirred into gasoline. The agitator turns on a small motor on top"),
            Map.entry("about_fcc", "Fluid catalytic cracker: vacuum gas oil in, gasoline and gas out. Air blower on a Create shaft"),
            Map.entry("about_lube_separator", "Lube oil separator: used engine oil from the engine's oil outlet in, clean engine oil and sludge out. Turned by a Create shaft"),
            Map.entry("about_fuel_purifier", "Heavy fuel purifier: heavy fuel in, cleaned heavy fuel and sludge out"),
            Map.entry("about_fuel_booster", "Fuel booster: feeds the engine its fuel at pressure"),
            Map.entry("about_genset6", "Inline-6 four-stroke: 8 192 FE/t at full load. Its radiator fan keeps it cool on its own; a water loop holds it at 72-75 °C and gives hot water"),
            Map.entry("about_genset8", "V8 four-stroke: 16 384 FE/t. Radiator fan, or a water loop for hot water"),
            Map.entry("about_genset12", "V12 two-stroke: 32 768 FE/t, six throttle notches like a locomotive"),
            Map.entry("about_genset", "V16 two-stroke: 65 536 FE/t, turbocharged. It drinks 24 mB/t of diesel at full load"),
            Map.entry("about_petrol8", "Petrol V8 twin-turbo: 15 360 FE/t (300 kW) on petrol, ethanol, LPG or naphtha. One turbo per bank, the two T blocks"),
            Map.entry("about_petrol6", "Petrol V6 twin-turbo: 10 240 FE/t (200 kW). One turbo per bank, a top-mount intercooler"),
            Map.entry("about_petrol4", "Petrol I4 twin-turbo: 7 680 FE/t (150 kW). Two small turbos side by side, a side-mount intercooler"),
            Map.entry("about_petrol3", "Compact twin-turbo petrol genset: 3 072 FE/t (60 kW) in 2 x 2 x 3 blocks. It replaces the portable genset"),
            Map.entry("about_heli", "Turboshaft: 16 384 FE/t from kerosene, methane or LPG. Listen for the igniter at start"),
            Map.entry("about_turbine", "Gas turbine: 131 072 FE/t. Water in the cold port comes back as steam from the boiler"),
            Map.entry("about_marine6", "Marine two-stroke: 262 144 FE/t. Starts on diesel, then burns heavy fuel. No radiator: it needs a water loop"),
            Map.entry("about_digester", "Compostable items and water in, 40 FE/t, and after a slow digestion methane comes out of the gas port"),
            Map.entry("about_cooltower", "Hot water in, cold water out: up to 2 000 mB/t with its fan, a quarter of that without power"),
            Map.entry("port_cold", "Cold water in: the thermostat opens at 72 °C"),
            Map.entry("port_hot", "Hot water out, to a cooling tower"),
            Map.entry("port_cold_marine", "Cold water in: required, the marine engine has no radiator"),
            Map.entry("port_hot_marine", "Hot water out, to a cooling tower"),
            Map.entry("port_cold_tower", "Cold water out, back to the engines"),
            Map.entry("port_hot_tower", "Hot water in, from the engines"),
            Map.entry("port_steam", "Steam out, from the heat recovery boiler"),
            Map.entry("port_item", "Item port: compostable items in"),
            Map.entry("port_fluid", "Fluid port: water in"),
            Map.entry("port_fein", "Energy in: FE from a cable"),
            Map.entry("port_gasout", "Gas port: methane out"),
            Map.entry("port_fuel", "Fuel port: fuel from any pipe (Mekanism pipes included). Lubricant here tops up the oil"),
            Map.entry("port_oil", "Lubrication port: lubricant from a pipe tops up the engine oil"),
            Map.entry("port_hfo", "Heavy fuel oil port: burnt once the engine has run a minute on light fuel"),
            Map.entry("port_ng", "Natural gas port (methane, LNG): burnt once warm, with a little diesel as pilot fuel"),
            Map.entry("port_air", "Starting air port: compressed air from the shaft-driven compressor. No air, no start"),
            Map.entry("port_oilout", "Oil out: the lube oil goes round an external loop. Pump it back into the oil port"),
            Map.entry("starter_air_only", "Cranking takes starting air from the compressor through the starting air port"),
            Map.entry("oil", "Engines use oil, faster under load. Right click with an oil can, or shift-click cans in the panel"),
            Map.entry("repair", "Without oil or above 100 °C a part breaks and the engine stops: give it the new part the panel asks for"),
            Map.entry("loadbank_1", "Load bank: put it against an energy port to test an engine under load"),
            Map.entry("loadbank_2", "Right click to change the load step. The energy turns into heat"),
            Map.entry("portable_1", "Portable petrol genset: placed like a bed, fuel in on one side, energy out on the other"),
            Map.entry("portable_2", "Sneak + right click starts and stops it. Pick it up: it keeps its fuel"),
            Map.entry("about_petrolunit", "Twin-turbo petrol power unit for Create (120 kW): fuel in through the fuel port, a Create shaft out of the bell housing. Air cooled, no energy port"),
            Map.entry("jerry_1", "Jerrycan: carries 20 000 mB of fuel and works like a bucket. Fill it at a fuel dispenser, or right click a tank"),
            Map.entry("jerry_2", "Right click an engine fuel port to pour the fuel in, or a full tank to fill the can. Sneak forces filling"),
            Map.entry("dispenser_1", "Fuel dispenser: two blocks tall, 32 000 mB. Fuel comes in from any pipe"),
            Map.entry("dispenser_2", "Right click it with a bucket or a jerrycan to fill that from the tank"),
            Map.entry("dump_1", "Every refinery unit output has a dump mode, changed with the button under its gauge"),
            Map.entry("dump_2", "Idle: the unit stops when the tank is full. Dump excess: above 90% the surplus is destroyed, the unit keeps running"),
            Map.entry("dump_3", "Dump: the tank drains slowly through a small valve (a full tank in about 10 minutes). Storage tanks have the same button"),
            Map.entry("tower_fill", "Fill blocks inside add cooling flow"),
            Map.entry("about_tdi", "1.9 TDI PD 130 power unit: 96 kW, sound taken from a real ASZ engine. No energy port: it turns a Create shaft"),
            Map.entry("shaft_out", "The drive end is a Create shaft output. The clutch engages once the engine idles"),
            Map.entry("shaft_speed", "Scroll on the drive end to set the shaft speed. The throttle follows the stress of the network"),
            Map.entry("shaft_stall", "Ask for more than its torque and it stalls: lighten the load, then start it again"),
            Map.entry("starter", "Cranking takes energy from the starter battery. It refills while running, or from FE sent into the energy port"),
            Map.entry("starter_air", "Cranking takes starting air. The bottles refill while running, or from FE sent into the energy port"));

    @Override
    public void registerSharedText(SharedTextRegistrationHelper helper) {
        TEXT.forEach(helper::registerSharedText);
    }
}
