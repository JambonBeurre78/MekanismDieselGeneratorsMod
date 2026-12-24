package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity;
import com.jambonbeurre78.mdg.cooling.CoolingTowerValveBlockEntity;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    private ModBlockEntities() {}

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MDG.MODID);

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GensetControllerBlockEntity>> GENSET_CONTROLLER =
            BLOCK_ENTITIES.register("genset_controller", () -> BlockEntityType.Builder.of(GensetControllerBlockEntity::new,
                    ModBlocks.allParts().toArray(new Block[0])).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity>> PROCESS_CONTROLLER =
            BLOCK_ENTITIES.register("process_controller", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity::new,
                    ModBlocks.processParts().toArray(new Block[0])).build(null));

    /** Port cells of the formed machines (empty, so that block-entity-only mods see the ports). */
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.genset.PortPartBlockEntity>> PORT_PART =
            BLOCK_ENTITIES.register("port_part", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.genset.PortPartBlockEntity::new,
                    ModBlocks.allParts().toArray(new Block[0])).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CoolingTowerControllerBlockEntity>> TOWER_CONTROLLER =
            BLOCK_ENTITIES.register("cooling_tower_controller", () -> BlockEntityType.Builder.of(CoolingTowerControllerBlockEntity::new,
                    ModBlocks.COOLING_TOWER_CONTROLLER.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.loadbank.LoadBankBlockEntity>> LOAD_BANK =
            BLOCK_ENTITIES.register("load_bank", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.loadbank.LoadBankBlockEntity::new,
                    ModBlocks.LOAD_BANK.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.mechanic.MechanicWorkbenchBlockEntity>> MECHANIC_WORKBENCH =
            BLOCK_ENTITIES.register("mechanic_workbench", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.mechanic.MechanicWorkbenchBlockEntity::new,
                    ModBlocks.MECHANIC_WORKBENCH.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.operator.ControlDeskBlockEntity>> CONTROL_DESK =
            BLOCK_ENTITIES.register("control_desk", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.operator.ControlDeskBlockEntity::new,
                    ModBlocks.CONTROL_DESK.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity>> HV_TRANSFORMER =
            BLOCK_ENTITIES.register("hv_transformer", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity::new,
                    ModBlocks.HV_TERMINALS.stream().map(b -> (Block) b.get()).toArray(Block[]::new)).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity>> POWER_CABINET =
            BLOCK_ENTITIES.register("power_cabinet", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity::new,
                    ModBlocks.DISTRIBUTION_CABINET.get(), ModBlocks.SWITCHBOARD_INCOMER.get(), ModBlocks.SWITCHBOARD_TIE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.machines.FuelPumpBlockEntity>> FUEL_DISPENSER =
            BLOCK_ENTITIES.register("fuel_dispenser", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.machines.FuelPumpBlockEntity::new,
                    ModBlocks.FUEL_DISPENSER.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity>> PORTABLE_GENSET =
            BLOCK_ENTITIES.register("portable_genset", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity::new,
                    ModBlocks.PORTABLE_GENSET.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity>> FLUID_PIPE =
            BLOCK_ENTITIES.register("fluid_pipe", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity::new,
                    ModBlocks.fluidPipes().toArray(Block[]::new)).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity>> ITEM_TUBE =
            BLOCK_ENTITIES.register("item_tube", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity::new,
                    ModBlocks.ITEM_TUBE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.itemtube.ItemFilterBlockEntity>> ITEM_FILTER =
            BLOCK_ENTITIES.register("item_filter", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.itemtube.ItemFilterBlockEntity::new,
                    ModBlocks.ITEM_FILTER.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.cable.PowerCableBlockEntity>> POWER_CABLE =
            BLOCK_ENTITIES.register("power_cable", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.cable.PowerCableBlockEntity::new,
                    ModBlocks.powerCables().toArray(Block[]::new)).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.tank.TankControllerBlockEntity>> TANK_CONTROLLER =
            BLOCK_ENTITIES.register("tank_controller", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.tank.TankControllerBlockEntity::new,
                    ModBlocks.TANK_CONTROLLER.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.tank.TankValveBlockEntity>> TANK_VALVE =
            BLOCK_ENTITIES.register("tank_valve", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.tank.TankValveBlockEntity::new,
                    ModBlocks.TANK_VALVE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CoolingTowerValveBlockEntity>> TOWER_VALVE =
            BLOCK_ENTITIES.register("cooling_tower_valve", () -> BlockEntityType.Builder.of(CoolingTowerValveBlockEntity::new,
                    ModBlocks.COOLING_TOWER_VALVE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity>> FUEL_MACHINE =
            BLOCK_ENTITIES.register("fuel_machine", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity::new,
                    ModBlocks.FUEL_MACHINES.stream().map(b -> (Block) b.get()).toArray(Block[]::new)).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.machines.FuelPortBlockEntity>> FUEL_PORT =
            BLOCK_ENTITIES.register("fuel_port", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.machines.FuelPortBlockEntity::new,
                    ModBlocks.FUEL_MACHINES.stream().map(b -> (Block) b.get()).toArray(Block[]::new)).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.community.CommunityEngineBlockEntity>> COMMUNITY_ENGINE =
            BLOCK_ENTITIES.register("community_engine", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.community.CommunityEngineBlockEntity::new,
                    ModBlocks.COMMUNITY_ENGINE.get()).build(null));
    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.community.CommunityPartBlockEntity>> COMMUNITY_PART =
            BLOCK_ENTITIES.register("community_part", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.community.CommunityPartBlockEntity::new,
                    ModBlocks.COMMUNITY_ENGINE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<com.jambonbeurre78.mdg.lights.LightBlockEntity>> LIGHT =
            BLOCK_ENTITIES.register("light", () -> BlockEntityType.Builder.of(com.jambonbeurre78.mdg.lights.LightBlockEntity::new,
                    ModBlocks.lights()).build(null));
}
