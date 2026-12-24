package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.registry.ModItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Create compat: the shaft coupling. Only class-loaded when Create is installed. */
public final class CreateCompat {
    private CreateCompat() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MDG.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MDG.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MDG.MODID);

    public static final DeferredBlock<ShaftCouplingBlock> SHAFT_COUPLING = BLOCKS.register("shaft_coupling",
            () -> new ShaftCouplingBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> SHAFT_COUPLING_ITEM = ITEMS.registerSimpleBlockItem(SHAFT_COUPLING);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShaftCouplingBlockEntity>> SHAFT_COUPLING_BE =
            BLOCK_ENTITIES.register("shaft_coupling", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new ShaftCouplingBlockEntity(CreateCompat.SHAFT_COUPLING_BE.get(), pos, state),
                    SHAFT_COUPLING.get()).build(null));

    public static final DeferredBlock<MotorDriveEndBlock> MOTOR_DRIVE_END = BLOCKS.register("motor_drive_end",
            () -> new MotorDriveEndBlock(driveEndProps(), com.jambonbeurre78.mdg.genset.MachineType.MOTOR));
    public static final DeferredBlock<MotorDriveEndBlock> MOTOR_M_DRIVE_END = BLOCKS.register("motor_m_drive_end",
            () -> new MotorDriveEndBlock(driveEndProps(), com.jambonbeurre78.mdg.genset.MachineType.MOTOR_M));
    public static final DeferredBlock<MotorDriveEndBlock> MOTOR_XL_DRIVE_END = BLOCKS.register("motor_xl_drive_end",
            () -> new MotorDriveEndBlock(driveEndProps(), com.jambonbeurre78.mdg.genset.MachineType.MOTOR_XL));

    // refinery machines turned by a Create shaft from below (separator)
    public static final java.util.Map<com.jambonbeurre78.mdg.genset.MachineType, DeferredBlock<ShaftInputBlock>> SHAFT_INPUTS = new java.util.EnumMap<>(
            com.jambonbeurre78.mdg.genset.MachineType.class);
    static {
        for (com.jambonbeurre78.mdg.genset.MachineType t : com.jambonbeurre78.mdg.genset.MachineType.values())
            if (t.shaftInput()) SHAFT_INPUTS.put(t, BLOCKS.register(t.id() + "_drive_end", () -> new ShaftInputBlock(driveEndProps(), t)));
    }
    public static final DeferredBlock<ShaftInputBlock> SEPARATOR_DRIVE_END = SHAFT_INPUTS.get(com.jambonbeurre78.mdg.genset.MachineType.SEPARATOR);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShaftInputBlockEntity>> SHAFT_INPUT_BE =
            BLOCK_ENTITIES.register("shaft_input", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new ShaftInputBlockEntity(CreateCompat.SHAFT_INPUT_BE.get(), pos, state),
                    SHAFT_INPUTS.values().stream().map(DeferredBlock::get).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));

    public static final DeferredBlock<TdiDriveEndBlock> TDI_DRIVE_END = BLOCKS.register("tdi_drive_end",
            () -> new TdiDriveEndBlock(driveEndProps(), com.jambonbeurre78.mdg.genset.MachineType.TDI));
    public static final DeferredBlock<TdiDriveEndBlock> PETROLUNIT_DRIVE_END = BLOCKS.register("petrolunit_drive_end",
            () -> new TdiDriveEndBlock(driveEndProps(), com.jambonbeurre78.mdg.genset.MachineType.PETROLUNIT));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TdiDriveEndBlockEntity>> TDI_DRIVE_END_BE =
            BLOCK_ENTITIES.register("tdi_drive_end", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new TdiDriveEndBlockEntity(CreateCompat.TDI_DRIVE_END_BE.get(), pos, state),
                    TDI_DRIVE_END.get(), PETROLUNIT_DRIVE_END.get()).build(null));

    // locomotive engine for Create trains: sounds and smoke of one of the engines while the train runs
    public static final DeferredBlock<TrainEngineBlock> TRAIN_ENGINE = BLOCKS.register("train_engine",
            () -> new TrainEngineBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> TRAIN_ENGINE_ITEM = ITEMS.registerSimpleBlockItem(TRAIN_ENGINE);
    public static final DeferredBlock<TrainExhaustBlock> TRAIN_EXHAUST = BLOCKS.register("train_exhaust",
            () -> new TrainExhaustBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5f)
                    .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> TRAIN_EXHAUST_ITEM = ITEMS.registerSimpleBlockItem(TRAIN_EXHAUST);

    // machines a Create shaft drives: centrifugal pump, starting air compressor (3 x 3 x 2, placed as one item)
    public static final DeferredBlock<AuxDriveBlock> SHAFT_PUMP = BLOCKS.register("shaft_pump",
            () -> new AuxDriveBlock(auxProps(MapColor.COLOR_BLUE), AuxMachine.PUMP, CreateCompat.SHAFT_PUMP_PART));
    public static final DeferredBlock<AuxPartBlock> SHAFT_PUMP_PART = BLOCKS.register("shaft_pump_part",
            () -> new AuxPartBlock(auxProps(MapColor.COLOR_BLUE), AuxMachine.PUMP, CreateCompat.SHAFT_PUMP));
    public static final DeferredBlock<AuxDriveBlock> AIR_COMPRESSOR = BLOCKS.register("air_compressor",
            () -> new AuxDriveBlock(auxProps(MapColor.COLOR_BLUE), AuxMachine.COMPRESSOR, CreateCompat.AIR_COMPRESSOR_PART));
    public static final DeferredBlock<AuxPartBlock> AIR_COMPRESSOR_PART = BLOCKS.register("air_compressor_part",
            () -> new AuxPartBlock(auxProps(MapColor.COLOR_BLUE), AuxMachine.COMPRESSOR, CreateCompat.AIR_COMPRESSOR));
    public static final DeferredBlock<AuxDriveBlock> INLINE_PUMP = BLOCKS.register("inline_pump",
            () -> new AuxDriveBlock(auxProps(MapColor.COLOR_BLUE).noOcclusion(), AuxMachine.INLINE_PUMP, () -> net.minecraft.world.level.block.Blocks.AIR));
    public static final DeferredItem<BlockItem> INLINE_PUMP_ITEM = ITEMS.registerSimpleBlockItem(INLINE_PUMP);
    public static final DeferredBlock<AuxDriveBlock> END_SUCTION_PUMP = BLOCKS.register("end_suction_pump",
            () -> new AuxDriveBlock(auxProps(MapColor.COLOR_BLUE).noOcclusion(), AuxMachine.END_SUCTION_PUMP, () -> net.minecraft.world.level.block.Blocks.AIR));
    public static final DeferredItem<BlockItem> END_SUCTION_PUMP_ITEM = ITEMS.registerSimpleBlockItem(END_SUCTION_PUMP);
    public static final DeferredItem<BlockItem> SHAFT_PUMP_ITEM = ITEMS.registerSimpleBlockItem(SHAFT_PUMP);
    public static final DeferredItem<BlockItem> AIR_COMPRESSOR_ITEM = ITEMS.registerSimpleBlockItem(AIR_COMPRESSOR);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AuxDriveBlockEntity>> AUX_DRIVE_BE =
            BLOCK_ENTITIES.register("aux_drive", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new AuxDriveBlockEntity(CreateCompat.AUX_DRIVE_BE.get(), pos, state),
                    SHAFT_PUMP.get(), AIR_COMPRESSOR.get(), INLINE_PUMP.get(), END_SUCTION_PUMP.get()).build(null));

    // inline blower of the item tube lines: Create shaft or FE
    public static final DeferredBlock<ItemBlowerBlock> ITEM_BLOWER = BLOCKS.register("item_blower",
            () -> new ItemBlowerBlock(auxProps(MapColor.COLOR_GRAY)));
    public static final DeferredItem<BlockItem> ITEM_BLOWER_ITEM = ITEMS.registerSimpleBlockItem(ITEM_BLOWER);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ItemBlowerBlockEntity>> ITEM_BLOWER_BE =
            BLOCK_ENTITIES.register("item_blower", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new ItemBlowerBlockEntity(CreateCompat.ITEM_BLOWER_BE.get(), pos, state),
                    ITEM_BLOWER.get()).build(null));

    private static BlockBehaviour.Properties auxProps(MapColor colour) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(3.5f, 8.0f).requiresCorrectToolForDrops()
                .sound(SoundType.METAL).noOcclusion().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK);
    }

    private static BlockBehaviour.Properties driveEndProps() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4.0f, 8.0f)
                .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
                .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK);
    }
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MotorDriveEndBlockEntity>> MOTOR_DRIVE_END_BE =
            BLOCK_ENTITIES.register("motor_drive_end", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new MotorDriveEndBlockEntity(CreateCompat.MOTOR_DRIVE_END_BE.get(), pos, state),
                    MOTOR_DRIVE_END.get(), MOTOR_M_DRIVE_END.get(), MOTOR_XL_DRIVE_END.get()).build(null));

    // small three-phase motors, 1 / 2 / 3 blocks long: a kinetic drive end, body blocks behind it
    public static final DeferredBlock<SmallMotorBlock> SMALL_MOTOR_1 = smallMotor("small_motor_1", 1);
    public static final DeferredBlock<SmallMotorBlock> SMALL_MOTOR_2 = smallMotor("small_motor_2", 2);
    public static final DeferredBlock<SmallMotorBlock> SMALL_MOTOR_3 = smallMotor("small_motor_3", 3);
    public static final DeferredItem<BlockItem> SMALL_MOTOR_1_ITEM = ITEMS.registerSimpleBlockItem(SMALL_MOTOR_1);
    public static final DeferredItem<BlockItem> SMALL_MOTOR_2_ITEM = ITEMS.registerSimpleBlockItem(SMALL_MOTOR_2);
    public static final DeferredItem<BlockItem> SMALL_MOTOR_3_ITEM = ITEMS.registerSimpleBlockItem(SMALL_MOTOR_3);
    public static final DeferredBlock<SmallMotorBodyBlock> SMALL_MOTOR_BODY = BLOCKS.register("small_motor_body",
            () -> new SmallMotorBodyBlock(driveEndProps(), false));
    // W22-format generators, 1 / 2 / 3 blocks long: Create rotation in, FE out
    public static final DeferredBlock<SmallGeneratorBlock> SMALL_GENERATOR_1 = smallGenerator("small_generator_1", 1);
    public static final DeferredBlock<SmallGeneratorBlock> SMALL_GENERATOR_2 = smallGenerator("small_generator_2", 2);
    public static final DeferredBlock<SmallGeneratorBlock> SMALL_GENERATOR_3 = smallGenerator("small_generator_3", 3);
    public static final DeferredItem<BlockItem> SMALL_GENERATOR_1_ITEM = ITEMS.registerSimpleBlockItem(SMALL_GENERATOR_1);
    public static final DeferredItem<BlockItem> SMALL_GENERATOR_2_ITEM = ITEMS.registerSimpleBlockItem(SMALL_GENERATOR_2);
    public static final DeferredItem<BlockItem> SMALL_GENERATOR_3_ITEM = ITEMS.registerSimpleBlockItem(SMALL_GENERATOR_3);
    public static final DeferredBlock<SmallMotorBodyBlock> SMALL_GENERATOR_BODY = BLOCKS.register("small_generator_body",
            () -> new SmallMotorBodyBlock(driveEndProps(), true));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmallGeneratorBlockEntity>> SMALL_GENERATOR_BE =
            BLOCK_ENTITIES.register("small_generator", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new SmallGeneratorBlockEntity(CreateCompat.SMALL_GENERATOR_BE.get(), pos, state),
                    SMALL_GENERATOR_1.get(), SMALL_GENERATOR_2.get(), SMALL_GENERATOR_3.get()).build(null));

    private static DeferredBlock<SmallGeneratorBlock> smallGenerator(String id, int length) {
        return BLOCKS.register(id, () -> new SmallGeneratorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(3.5f)
                .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion(), length));
    }

    public static DeferredBlock<SmallGeneratorBlock> smallGenerator(int length) {
        return length == 1 ? SMALL_GENERATOR_1 : length == 2 ? SMALL_GENERATOR_2 : SMALL_GENERATOR_3;
    }
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmallMotorBlockEntity>> SMALL_MOTOR_BE =
            BLOCK_ENTITIES.register("small_motor", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new SmallMotorBlockEntity(CreateCompat.SMALL_MOTOR_BE.get(), pos, state),
                    SMALL_MOTOR_1.get(), SMALL_MOTOR_2.get(), SMALL_MOTOR_3.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SmallMotorPartBlockEntity>> SMALL_MOTOR_PART_BE =
            BLOCK_ENTITIES.register("small_motor_part", () -> BlockEntityType.Builder.of(SmallMotorPartBlockEntity::new,
                    SMALL_MOTOR_BODY.get(), SMALL_GENERATOR_BODY.get()).build(null));

    private static DeferredBlock<SmallMotorBlock> smallMotor(String id, int length) {
        return BLOCKS.register(id, () -> new SmallMotorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f)
                .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion(), length));
    }

    public static DeferredBlock<SmallMotorBlock> smallMotor(int length) {
        return length == 1 ? SMALL_MOTOR_1 : length == 2 ? SMALL_MOTOR_2 : SMALL_MOTOR_3;
    }

    public static void init(IEventBus modBus) {
        com.jambonbeurre78.mdg.genset.Multiblock.driveEnd = (type, facing) -> type.shaftInput()
                ? SHAFT_INPUTS.get(type).get().defaultBlockState().setValue(ShaftInputBlock.FACING, facing)
                : type.shaftOutput()
                ? (type == com.jambonbeurre78.mdg.genset.MachineType.TDI ? TDI_DRIVE_END : PETROLUNIT_DRIVE_END).get().defaultBlockState().setValue(TdiDriveEndBlock.FACING, facing)
                : (type == com.jambonbeurre78.mdg.genset.MachineType.MOTOR_M ? MOTOR_M_DRIVE_END
                : type == com.jambonbeurre78.mdg.genset.MachineType.MOTOR_XL ? MOTOR_XL_DRIVE_END : MOTOR_DRIVE_END).get()
                .defaultBlockState().setValue(MotorDriveEndBlock.FACING, facing);
        // the loading arm fills the tanks of a Create contraption (a train's tank wagon) under its spout
        com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.contraptionFluids = (level, pos) -> {
            var box = new net.minecraft.world.phys.AABB(pos);
            for (var e : level.getEntitiesOfClass(com.simibubi.create.content.contraptions.AbstractContraptionEntity.class, box.inflate(1))) {
                var c = e.getContraption();
                if (c == null || c.getStorage() == null) continue;
                net.minecraft.core.BlockPos local = net.minecraft.core.BlockPos.containing(e.toLocalVector(net.minecraft.world.phys.Vec3.atCenterOf(pos), 1f));
                if (c.getBlocks().containsKey(local) && c.getStorage().getFluids() != null && c.getStorage().getFluids().getTanks() > 0)
                    return c.getStorage().getFluids();
            }
            return null;
        };
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ModItems.TAB.add(SHAFT_COUPLING_ITEM);
        ModItems.TAB.add(SMALL_MOTOR_1_ITEM);
        ModItems.TAB.add(SMALL_MOTOR_2_ITEM);
        ModItems.TAB.add(SMALL_MOTOR_3_ITEM);
        ModItems.TAB.add(SMALL_GENERATOR_1_ITEM);
        ModItems.TAB.add(SMALL_GENERATOR_2_ITEM);
        ModItems.TAB.add(SMALL_GENERATOR_3_ITEM);
        ModItems.TAB.add(SHAFT_PUMP_ITEM);
        ModItems.TAB.add(AIR_COMPRESSOR_ITEM);
        ModItems.TAB.add(INLINE_PUMP_ITEM);
        ModItems.TAB.add(END_SUCTION_PUMP_ITEM);
        ModItems.TAB.add(ITEM_BLOWER_ITEM);
        ModItems.TAB.add(TRAIN_ENGINE_ITEM);
        ModItems.TAB.add(TRAIN_EXHAUST_ITEM);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(() -> {
            com.simibubi.create.api.behaviour.movement.MovementBehaviour.REGISTRY.register(TRAIN_ENGINE.get(), new TrainEngineMovement());
            com.simibubi.create.api.behaviour.movement.MovementBehaviour.REGISTRY.register(TRAIN_EXHAUST.get(), new TrainExhaustMovement());
        }));
        modBus.addListener(CreateCompat::registerCapabilities);
        if (FMLEnvironment.dist.isClient()) ShaftCouplingClient.init(modBus);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        // energy in on every face but the shaft
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SHAFT_COUPLING_BE.get(),
                (be, side) -> side == null || side != be.getBlockState().getValue(ShaftCouplingBlock.FACING) ? be.energy : null);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SMALL_MOTOR_BE.get(),
                (be, side) -> be.energySide(side) ? be.energy : null);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SMALL_MOTOR_PART_BE.get(), (be, side) -> {
            var main = be.getLevel() == null ? null : SmallMotorBodyBlock.mainBe(be.getLevel(), be.getBlockPos(), be.getBlockState());
            return main instanceof SmallMotorBlockEntity m ? m.energy : SmallGeneratorBlockEntity.energyOf(main);
        });
        // pump / compressor: inlet and outlet on their port cells' outer face
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) -> {
            AuxDriveBlockEntity d = AuxPartBlock.driveBe(level, pos, state);
            if (d == null) return null;
            if (d.isInlet(pos, side)) return d.inlet;
            return d.isOutlet(pos, side) ? d.outlet : null;
        }, SHAFT_PUMP_PART.get(), AIR_COMPRESSOR_PART.get());
        // the small inline pump is one block: its own faces
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, AUX_DRIVE_BE.get(), (be, side) -> {
            if (!be.machine().single()) return null;
            if (be.isInlet(be.getBlockPos(), side)) return be.inlet;
            return be.isOutlet(be.getBlockPos(), side) ? be.outlet : null;
        });
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ITEM_BLOWER_BE.get(),
                (be, side) -> side == net.minecraft.core.Direction.UP ? null : be.energy);
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, SMALL_GENERATOR_BE.get(),
                (be, side) -> side == null || side != be.getBlockState().getValue(SmallGeneratorBlock.FACING) ? be.energy : null);
    }
}
