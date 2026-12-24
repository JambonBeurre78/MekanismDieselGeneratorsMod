package com.jambonbeurre78.mdg.genset;

import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * Formation and disassembly of the genset multiblocks.
 * <p>
 * Frame: positions are in the layout frame (x, y, z) with the radiator side at z = 0. A formed
 * structure has a FACING: the direction the radiator side looks at. NORTH = no rotation.
 * world = origin + local.rotate(rotation(FACING)).
 */
public final class Multiblock {
    private Multiblock() {}

    /** Largest machines first, so a smaller pattern never steals blocks of a bigger one. */
    private static final MachineType[] ORDER = {MachineType.W50, MachineType.MARINE6, MachineType.TURBINE, MachineType.MOTOR_XL, MachineType.MOTOR, MachineType.MOTOR_M, MachineType.TDI, MachineType.PETROLUNIT, MachineType.GENSET, MachineType.GENSET12,
            MachineType.PETROL8, MachineType.GENSET8, MachineType.GENSET6, MachineType.PETROL6, MachineType.HELI, MachineType.PETROL4, MachineType.PETROL3,
            MachineType.STEAM_BOILER, MachineType.STEAM_TURBINE, MachineType.STEAM_CONDENSER, MachineType.HYDROCRACKER, MachineType.GAS_PLANT, MachineType.ISOMERISATION, MachineType.ALKYLATION, MachineType.TAIL_GAS_UNIT, MachineType.KEROSENE_HYDROTREATER, MachineType.AMINE_UNIT, MachineType.HYDROGEN_PLANT, MachineType.STEAM_PLANT, MachineType.SULFUR_GRANULATOR, MachineType.SOUR_WATER_STRIPPER, MachineType.WASTE_WATER_TREATMENT, MachineType.LOADING_ARM,
            MachineType.OFS_FRESH_WATER, MachineType.OFS_INJECTION_PUMP, MachineType.OFS_LIFT_PUMP, MachineType.OFS_DEAERATOR, MachineType.OFS_HYDROCYCLONES, MachineType.OFS_COMPRESSOR_TRAIN, MachineType.OFS_GLYCOL, MachineType.OFS_KO_DRUM, MachineType.OFS_MUD_SYSTEM, MachineType.OFS_DRAWWORKS, MachineType.OFS_MUD_PUMP, MachineType.OFS_TOPDRIVE, MachineType.OFS_BOP, MachineType.OFS_ACCUMULATOR,
            MachineType.OFS_HP_SEPARATOR, MachineType.OFS_LP_SEPARATOR, MachineType.OFS_TEST_SEPARATOR, MachineType.OFS_MANIFOLD, MachineType.OFS_CENTRIFUGE, MachineType.OFS_METERING, MachineType.OFS_PIG_LAUNCHER,
            MachineType.COLUMN, MachineType.VACUUM_COLUMN, MachineType.FCC, MachineType.FLARE, MachineType.FURNACE, MachineType.COKER,
            MachineType.HYDROTREATER, MachineType.REFORMER, MachineType.STORAGE_TANK, MachineType.RECYCLE_COMPRESSOR, MachineType.CLAUS,
            MachineType.BLENDING, MachineType.FUEL_PURIFIER, MachineType.FUEL_BOOSTER, MachineType.LUBE_SEPARATOR, MachineType.VACUUM_PUMP, MachineType.SEPARATOR, MachineType.RADIATOR, MachineType.COOLTOWER, MachineType.DIGESTER, MachineType.OFS_XMAS_TREE};
    private static final Direction[] FACINGS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private static boolean busy;

    /** Pattern symbol of the motor's drive end: that cell becomes a Create kinetic block, not a formed part. */
    public static final char DRIVE_END = 'K';
    /**
     * Formed drive end of the motor for a facing, set by the Create compat (null without Create: the
     * motor cannot be formed).
     */
    @Nullable
    public static java.util.function.BiFunction<MachineType, Direction, BlockState> driveEnd;

    /** A block of a formed structure that is not a FormedPartBlock (the motor's Create drive end). */
    public interface ExtraPart {
        MachineType partType();
    }

    public static boolean isBusy() { return busy; }

    /** Runs `r` with machines not taking themselves apart when one of their blocks is replaced (clearing a volume). */
    public static void quietly(Runnable r) {
        boolean was = busy;
        busy = true;
        try {
            r.run();
        } finally {
            busy = was;
        }
    }

    public static Rotation rotation(Direction facing) {
        return switch (facing) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    public static BlockPos toWorld(BlockPos origin, Direction facing, BlockPos local) {
        return origin.offset(local.rotate(rotation(facing)));
    }

    public static Direction toWorld(Direction facing, Direction localDir) {
        return rotation(facing).rotate(localDir);
    }

    /** Origin of the structure a formed part belongs to. */
    public static BlockPos origin(BlockPos partPos, Direction facing, BlockPos local) {
        return partPos.subtract(local.rotate(rotation(facing)));
    }

    /**
     * Wrench click on a construction block: looks for a complete pattern containing that block,
     * in the 4 horizontal orientations, and forms it.
     *
     * @return true if a structure was formed
     */
    public static boolean tryForm(Level level, BlockPos clicked, @Nullable Player player) {
        BlockState clickedState = level.getBlockState(clicked);
        if (!(clickedState.getBlock() instanceof ConstructionBlock cb)) return false;
        for (MachineType type : ORDER) {
            if (type.hasDriveEnd() && driveEnd == null) continue;
            MachineData data = MachineData.get(type);
            for (Direction facing : FACINGS) {
                for (MachineData.Cell anchor : data.cells) {
                    if (!ControllerCategory.accepts(anchor.symbol(), cb.symbol)) continue;
                    BlockPos origin = origin(clicked, facing, anchor.local());
                    if (matches(level, data, origin, facing)) {
                        form(level, data, origin, facing);
                        if (player != null) {
                            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.formed",
                                    Component.translatable("machine.mekanismdieselgenerators." + type.id())), true);
                        }
                        return true;
                    }
                }
            }
        }
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.incomplete"), true);
        }
        return false;
    }

    /** Forms one machine at a known place (machine blueprint). @return true if formed */
    public static boolean formAt(Level level, MachineType type, BlockPos origin, Direction facing, @Nullable Player player) {
        if (type.hasDriveEnd() && driveEnd == null) return false;
        MachineData data = MachineData.get(type);
        if (!matches(level, data, origin, facing)) return false;
        form(level, data, origin, facing);
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.formed",
                    Component.translatable("machine.mekanismdieselgenerators." + type.id())), true);
        }
        return true;
    }

    private static boolean matches(Level level, MachineData data, BlockPos origin, Direction facing) {
        for (MachineData.Cell c : data.cells) {
            BlockState s = level.getBlockState(toWorld(origin, facing, c.local()));
            if (c.airCell()) {
                if (!s.isAir()) return false;
            } else if (!(s.getBlock() instanceof ConstructionBlock cb) || !ControllerCategory.accepts(c.symbol(), cb.symbol)) {
                return false;
            }
        }
        return true;
    }

    private static void form(Level level, MachineData data, BlockPos origin, Direction facing) {
        // a motor taken apart and formed again in the same place gets its colour back
        int skin = data.type.isMotor() && level instanceof ServerLevel msl
                ? com.jambonbeurre78.mdg.skin.MotorSkins.get(msl).get(toWorld(origin, facing, data.controller)) : 0;
        busy = true;
        try {
            for (MachineData.Cell c : data.cells) {
                if (c.symbol() == DRIVE_END && driveEnd != null) {
                    level.setBlock(toWorld(origin, facing, c.local()),
                            com.jambonbeurre78.mdg.skin.Skins.with(driveEnd.apply(data.type, facing), skin), Block.UPDATE_ALL);
                    continue;
                }
                FormedPartBlock part = ModBlocks.part(data.type, c.module());
                BlockState st = com.jambonbeurre78.mdg.skin.Skins.with(part.defaultBlockState().setValue(part.cellProperty(), c.index())
                        .setValue(FormedPartBlock.FACING, facing), skin);
                level.setBlock(toWorld(origin, facing, c.local()), st, Block.UPDATE_ALL);
            }
        } finally {
            busy = false;
        }
        for (MachineData.Cell c : data.cells) level.invalidateCapabilities(toWorld(origin, facing, c.local()));
        if (level instanceof ServerLevel sl) {
            BlockPos center = toWorld(origin, facing, BlockPos.containing(data.cx, data.cy, data.cz));
            for (MachineData.Cell c : data.cells) {
                if (sl.random.nextInt(4) != 0) continue;
                BlockPos p = toWorld(origin, facing, c.local());
                sl.sendParticles(ParticleTypes.CLOUD, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 1, 0.3, 0.2, 0.3, 0.01);
            }
            sl.playSound(null, center, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0f, 0.8f);
            sl.playSound(null, center, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.0f, 1.0f);
        }
    }

    /**
     * A part was removed: every other part of the same structure turns back into its construction
     * block. The removed part drops its own construction block (FormedPartBlock#getDrops).
     */
    public static void disassemble(Level level, BlockPos removedPos, FormedPartBlock block, BlockState removedState) {
        if (busy || level.isClientSide) return;
        MachineData data = MachineData.get(block.type);
        MachineData.Cell removed = data.cell(block.module.name(), removedState.getValue(block.cellProperty()));
        if (removed == null) return;
        Direction facing = removedState.getValue(FormedPartBlock.FACING);
        BlockPos origin = origin(removedPos, facing, removed.local());
        // a process machine gives back the items it holds
        BlockPos ctrl = toWorld(origin, facing, data.controller);
        if (level.getBlockEntity(ctrl) instanceof com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity pbe) {
            net.minecraft.world.item.ItemStack feed = pbe.takeFeed();
            if (!feed.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, ctrl.getX() + 0.5, ctrl.getY() + 0.5, ctrl.getZ() + 0.5, feed);
        }
        disassemble(level, removedPos, data, origin, facing);
    }

    /** The motor's drive end (an ExtraPart) was removed. */
    public static void disassembleExtra(Level level, BlockPos removedPos, MachineType type, Direction facing) {
        if (busy || level.isClientSide) return;
        MachineData data = MachineData.get(type);
        for (MachineData.Cell c : data.cells) {
            if (c.symbol() != DRIVE_END) continue;
            disassemble(level, removedPos, data, origin(removedPos, facing, c.local()), facing);
            return;
        }
    }

    private static void disassemble(Level level, BlockPos removedPos, MachineData data, BlockPos origin, Direction facing) {
        busy = true;
        try {
            for (MachineData.Cell c : data.cells) {
                BlockPos p = toWorld(origin, facing, c.local());
                if (p.equals(removedPos)) continue;
                BlockState s = level.getBlockState(p);
                boolean part = s.getBlock() instanceof FormedPartBlock fp && fp.type == data.type
                        && fp.module.name().equals(c.module()) && s.getValue(fp.cellProperty()) == c.index()
                        && s.getValue(FormedPartBlock.FACING) == facing;
                if (s.getBlock() instanceof ExtraPart ep && ep.partType() == data.type && c.symbol() == DRIVE_END) part = true;
                if (part) {
                    level.setBlock(p, c.airCell() ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                            : ModBlocks.construction(c.symbol()).defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        } finally {
            busy = false;
        }
        for (MachineData.Cell c : data.cells) level.invalidateCapabilities(toWorld(origin, facing, c.local()));
    }
}
