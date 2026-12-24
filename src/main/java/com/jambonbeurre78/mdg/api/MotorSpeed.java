package com.jambonbeurre78.mdg.api;

import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.Multiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

import javax.annotation.Nullable;

/**
 * For other mods (automation, drives): the speed setting of an electric motor from any of its blocks. Big three-phase
 * motors (any cell of the multiblock), the 5 MW synchronous motor and the small motors all answer. Called by reflection,
 * so the signatures stay plain.
 */
public final class MotorSpeed {
    private MotorSpeed() {}

    /** The drive end (the block with the speed setting) of the motor the block at pos belongs to, or null. */
    @Nullable
    public static BlockPos driveEnd(Level level, BlockPos pos) {
        if (!ModList.get().isLoaded("create") || !level.hasChunkAt(pos)) return null;
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof FormedPartBlock fp && fp.type.hasDriveEnd()) {
            MachineData.Cell c = fp.cellOf(st);
            if (c == null) return null;
            Direction facing = st.getValue(FormedPartBlock.FACING);
            BlockPos origin = Multiblock.origin(pos, facing, c.local());
            for (MachineData.Cell k : MachineData.get(fp.type).cells)
                if (k.symbol() == Multiblock.DRIVE_END) return Multiblock.toWorld(origin, facing, k.local());
            return null;
        }
        return CreateMotors.driveEnd(level, pos, st);
    }

    /** Sets the speed of the motor the block at pos belongs to; false if it is not a motor of this mod. */
    public static boolean set(Level level, BlockPos pos, int rpm) {
        BlockPos d = driveEnd(level, pos);
        if (d == null || !level.hasChunkAt(d)) return false;
        return CreateMotors.set(level, d, rpm);
    }

    /** Create-only part (kept apart so this class loads without Create). */
    static final class CreateMotors {
        @Nullable
        static BlockPos driveEnd(Level level, BlockPos pos, BlockState st) {
            if (level.getBlockEntity(pos) instanceof com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity) return pos;
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock) {
                var be = com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock.mainBe(level, pos, st);
                return be instanceof com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity ? be.getBlockPos() : null;
            }
            return null;
        }

        static boolean set(Level level, BlockPos d, int rpm) {
            if (!(level.getBlockEntity(d) instanceof com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity m)) return false;
            m.setSpeedSetting(rpm);
            return true;
        }
    }
}
