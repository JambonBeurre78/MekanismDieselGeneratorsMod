package com.jambonbeurre78.mdg.compat.cc;

import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * ComputerCraft (CC: Tweaked) peripherals, registered only when CC is installed:
 * "mdg_engine" on every block of a formed engine, "mdg_process" on the digester and the small tower,
 * "mdg_cooling_tower" on the big tower controller, "mdg_machine" on every other machine (fuel machines, pumps, small
 * motors and generators, portable genset, load bank, data pack engines, lights). All have read() / write(name, value) / getKind(),
 * the signals and commands of api/MachineInfo. Never loads a chunk (same rule as the ports).
 */
public final class ComputerCraftCompat {
    private ComputerCraftCompat() {}

    public static void register(RegisterCapabilitiesEvent event) {
        Block[] parts = ModBlocks.allParts().toArray(new Block[0]);
        event.registerBlock(PeripheralCapability.get(), (level, pos, state, be, side) -> {
            if (!(state.getBlock() instanceof FormedPartBlock part)) return null;
            if (part.type.isProcess()) {
                ProcessControllerBlockEntity p = part.processController(level, state, pos);
                return p == null ? null : new ProcessPeripheral(p);
            }
            GensetControllerBlockEntity g = part.controller(level, state, pos);
            return g == null ? null : new EnginePeripheral(g);
        }, parts);
        event.registerBlockEntity(PeripheralCapability.get(), com.jambonbeurre78.mdg.registry.ModBlockEntities.TOWER_CONTROLLER.get(),
                (be, side) -> new TowerPeripheral(be));
        // every other machine: the generic "mdg_machine" (api/MachineInfo signals and commands)
        java.util.List<Block> others = new java.util.ArrayList<>();
        for (var b : ModBlocks.FUEL_MACHINES) others.add(b.get());
        others.add(ModBlocks.PORTABLE_GENSET.get());
        others.add(ModBlocks.FUEL_DISPENSER.get());
        others.add(ModBlocks.LOAD_BANK.get());
        for (var h : ModBlocks.HV_TERMINALS) others.add(h.get());
        others.add(ModBlocks.HV_CONNECTOR.get());
        for (var c : ModBlocks.cabinets()) others.add(c.get());
        others.add(ModBlocks.TANK_CONTROLLER.get());
        others.add(ModBlocks.TANK_VALVE.get());
        others.add(ModBlocks.COOLING_TOWER_VALVE.get());
        others.add(ModBlocks.COMMUNITY_ENGINE.get());
        others.addAll(java.util.List.of(ModBlocks.lights()));
        if (net.neoforged.fml.ModList.get().isLoaded("create")) CreateBlocks.add(others);
        event.registerBlock(PeripheralCapability.get(), (level, pos, state, be, side) ->
                com.jambonbeurre78.mdg.api.MachineInfo.kind(level, pos) == null ? null : new MachinePeripheral(level, pos), others.toArray(new Block[0]));
    }

    /** Create-only machines, apart so this class loads without Create. */
    static final class CreateBlocks {
        static void add(java.util.List<Block> l) {
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SHAFT_PUMP.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SHAFT_PUMP_PART.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.AIR_COMPRESSOR.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.AIR_COMPRESSOR_PART.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.INLINE_PUMP.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.END_SUCTION_PUMP.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.TDI_DRIVE_END.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.PETROLUNIT_DRIVE_END.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_1.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_2.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_3.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_BODY.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_GENERATOR_1.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_GENERATOR_2.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_GENERATOR_3.get());
            l.add(com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_GENERATOR_BODY.get());
        }
    }
}
