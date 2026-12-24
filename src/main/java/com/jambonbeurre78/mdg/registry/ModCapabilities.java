package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.cooling.CoolingTowerValveBlockEntity;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;

import javax.annotation.Nullable;

/**
 * Ports of the formed gensets: the handler is only given on the outer face of a port piece
 * (fuel, FE, cold, hot), so Mekanism pipes and cables only connect there. The V16 fuel tank
 * pieces also take fuel on every face.
 */
public final class ModCapabilities {
    private ModCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        Block[] parts = ModBlocks.allParts().toArray(new Block[0]);
        event.registerBlock(Capabilities.FluidHandler.BLOCK,
                (level, pos, state, be, side) -> fluid(level, pos, state, side), parts);
        event.registerBlock(Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> energy(level, pos, state, side), parts);
        event.registerBlock(Capabilities.ItemHandler.BLOCK,
                (level, pos, state, be, side) -> items(level, pos, state, side), parts);
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.TOWER_VALVE.get(),
                (be, side) -> be.handler());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, ModBlockEntities.TANK_VALVE.get(), (be, side) -> be.handler);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.LOAD_BANK.get(), (be, side) -> be.energy);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.MECHANIC_WORKBENCH.get(), (be, side) -> be.stock());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModBlockEntities.CONTROL_DESK.get(), (be, side) -> be.stock());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.POWER_CABLE.get(), (be, side) -> be.face(side));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.POWER_CABINET.get(), (be, side) -> be.energy(side));
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.HV_TRANSFORMER.get(), (be, side) -> be.port);
        // one-block machines
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) -> {
            BlockPos m = com.jambonbeurre78.mdg.machines.PortableGensetBlock.mainPos(state, pos);
            return level.getBlockEntity(m) instanceof com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity p ? p.fluid(pos, side) : null;
        }, ModBlocks.PORTABLE_GENSET.get());
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, be, side) -> {
            BlockPos m = com.jambonbeurre78.mdg.machines.PortableGensetBlock.mainPos(state, pos);
            return level.getBlockEntity(m) instanceof com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity p ? p.energy(pos, side) : null;
        }, ModBlocks.PORTABLE_GENSET.get());
        // fuel pump (both halves) and the jerrycan
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) -> {
            var p = com.jambonbeurre78.mdg.machines.FuelPumpBlock.be(level, pos, state);
            return p == null ? null : p.tank();
        }, ModBlocks.FUEL_DISPENSER.get());
        event.registerItem(Capabilities.FluidHandler.ITEM, (stack, ctx) -> com.jambonbeurre78.mdg.item.JerrycanItem.handler(stack),
                ModItems.JERRYCAN.get());
        // fuel production machines: handlers only on the port frames of the model
        Block[] fuel = ModBlocks.FUEL_MACHINES.stream().map(b -> (Block) b.get()).toArray(Block[]::new);
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) -> {
            var m = fuelMachine(level, pos, state);
            int p = m == null || side == null ? -1 : m.portAt(pos, side);
            return p < 0 ? null : m.portFluid(p);
        }, fuel);
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, be, side) -> {
            var m = fuelMachine(level, pos, state);
            return m == null || side == null || m.portAt(pos, side) < 0 ? null : m.energyIn;
        }, fuel);
        event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, be, side) -> {
            var m = fuelMachine(level, pos, state);
            int p = m == null || side == null ? -1 : m.portAt(pos, side);
            return p < 0 || (m.spec.itemIn() == null && m.spec.itemOut() == null) ? null : m.portItems(p);
        }, fuel);
        // community engines: the ports of their data pack definition, on their outer face
        Block community = ModBlocks.COMMUNITY_ENGINE.get();
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) -> {
            var e = com.jambonbeurre78.mdg.community.CommunityEngineBlock.engine(level, state, pos);
            MachineData.Port p = e == null ? null : com.jambonbeurre78.mdg.community.CommunityEngineBlock.port(e, pos, side);
            if (p == null) return null;
            return switch (p.kind()) {
                case FUEL -> e.fuelPort;
                case OIL -> e.oilPort;
                case COLD -> e.coldPort;
                case HOT -> e.hotPort;
                default -> null;
            };
        }, community);
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, be, side) -> {
            var e = com.jambonbeurre78.mdg.community.CommunityEngineBlock.engine(level, state, pos);
            MachineData.Port p = e == null ? null : com.jambonbeurre78.mdg.community.CommunityEngineBlock.port(e, pos, side);
            return p != null && p.kind() == MachineData.PortKind.FE ? e.energyPort : null;
        }, community);
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            com.jambonbeurre78.mdg.compat.MekanismSteam.register(event, parts, ModCapabilities::steamPort);
        }
        if (net.neoforged.fml.ModList.get().isLoaded("computercraft")) com.jambonbeurre78.mdg.compat.cc.ComputerCraftCompat.register(event);
        if (net.neoforged.fml.ModList.get().isLoaded("modern_industrialization")) com.jambonbeurre78.mdg.compat.mi.MiEnergyCompat.register(event);
    }

    /** Finds the engine whose steam port is on that face of that block. */
    @FunctionalInterface
    public interface SteamLookup {
        @Nullable GensetControllerBlockEntity find(Level level, BlockPos pos, BlockState state, @Nullable Direction side);
    }

    @Nullable
    private static GensetControllerBlockEntity steamPort(Level level, BlockPos pos, BlockState state, @Nullable Direction side) {
        MachineData.Port p = port(state, side);
        if (p == null || p.kind() != MachineData.PortKind.STEAM) return null;
        return ((FormedPartBlock) state.getBlock()).controller(level, state, pos);
    }

    @Nullable
    private static com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity fuelMachine(Level level, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof com.jambonbeurre78.mdg.machines.FuelMachineBlock b ? b.machine(level, state, pos) : null;
    }

    private static boolean isController(FormedPartBlock part, BlockState state) {
        MachineData.Cell cell = part.cellOf(state);
        return cell != null && cell.local().equals(MachineData.get(part.type).controller);
    }

    /** Port of the part on that face, or null. */
    @Nullable
    private static MachineData.Port port(BlockState state, @Nullable Direction side) {
        if (side == null || !(state.getBlock() instanceof FormedPartBlock part)) return null;
        MachineData.Cell cell = part.cellOf(state);
        if (cell == null) return null;
        MachineData.Port p = MachineData.get(part.type).portAt(cell.local());
        if (p == null) return null;
        Direction outer = Multiblock.toWorld(state.getValue(FormedPartBlock.FACING), p.face());
        return outer == side ? p : null;
    }

    @Nullable
    private static IFluidHandler fluid(Level level, BlockPos pos, BlockState state, @Nullable Direction side) {
        if (!(state.getBlock() instanceof FormedPartBlock part)) return null;
        MachineData.Port p = port(state, side);
        if (part.type.isProcess()) {
            if (p == null) return null;
            ProcessControllerBlockEntity pbe = part.processController(level, state, pos);
            if (pbe == null) return null;
            if (pbe.unit != null) return pbe.refineryFluid(MachineData.get(part.type).ports.indexOf(p));
            if (part.type == MachineType.SEPARATOR) return switch (p.kind()) {
                case HFO -> pbe.crudeIn;
                case FUEL -> pbe.desaltedOut;
                case FLUID -> pbe.sludgeOut;
                default -> null;
            };
            return switch (p.kind()) {
                case FLUID -> pbe.fluidIn;
                case GASOUT -> pbe.gasOut;
                case HOT -> pbe.hotPort();
                case COLD -> pbe.coldPort();
                default -> null;
            };
        }
        if (p == null) return null;
        GensetControllerBlockEntity be = part.controller(level, state, pos);
        if (be == null) return null;
        return switch (p.kind()) {
            case FUEL -> be.fuelPort;
            case HFO -> be.heavyPort;
            case NG -> be.gasPort;
            case AIR -> be.airPort;
            case OILOUT -> be.oilOutPort;
            case OIL -> be.oilPort;
            case COLD -> be.coldPort;
            case HOT, STEAM -> be.hotPort;
            default -> null;
        };
    }

    @Nullable
    private static IItemHandler items(Level level, BlockPos pos, BlockState state, @Nullable Direction side) {
        MachineData.Port p = port(state, side);
        if (p == null || p.kind() != MachineData.PortKind.ITEM) return null;
        ProcessControllerBlockEntity pbe = ((FormedPartBlock) state.getBlock()).processController(level, state, pos);
        if (pbe != null && pbe.unit != null)
            return pbe.refineryItems(MachineData.get(pbe.type).ports.indexOf(p));
        return pbe == null ? null : pbe.itemPort;
    }

    @Nullable
    private static IEnergyStorage energy(Level level, BlockPos pos, BlockState state, @Nullable Direction side) {
        MachineData.Port p = port(state, side);
        // refinery units on energy: any of their ports takes it, and their controller block on every face (a cable to the
        // control panel, the ports being taken by the pipes)
        if (state.getBlock() instanceof FormedPartBlock fp && fp.type.refineryUnit()
                && com.jambonbeurre78.mdg.process.RefineryUnit.of(fp.type).fe() > 0 && (p != null || isController(fp, state))) {
            ProcessControllerBlockEntity pbe = fp.processController(level, state, pos);
            return pbe == null ? null : pbe.energyIn;
        }
        if (p != null && p.kind() == MachineData.PortKind.FEIN) {
            ProcessControllerBlockEntity pbe = ((FormedPartBlock) state.getBlock()).processController(level, state, pos);
            return pbe == null ? null : pbe.energyIn;
        }
        if (p == null || p.kind() != MachineData.PortKind.FE) return null;
        if (state.getBlock() instanceof FormedPartBlock fp && fp.type.isProcess()) {
            // the steam turbine-generator set's terminal box: what it generated, out only
            ProcessControllerBlockEntity pbe = fp.processController(level, state, pos);
            return pbe == null || pbe.unit == null || pbe.unit.feOutput() <= 0 ? null : pbe.energyOut;
        }
        GensetControllerBlockEntity be = ((FormedPartBlock) state.getBlock()).controller(level, state, pos);
        return be == null ? null : be.energyPort;
    }
}
