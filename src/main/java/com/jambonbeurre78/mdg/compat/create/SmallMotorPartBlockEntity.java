package com.jambonbeurre78.mdg.compat.create;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Empty block entity of a small motor's body cell: some cable mods only connect to a neighbour that has one. */
public class SmallMotorPartBlockEntity extends BlockEntity {
    public SmallMotorPartBlockEntity(BlockPos pos, BlockState state) {
        super(CreateCompat.SMALL_MOTOR_PART_BE.get(), pos, state);
    }
}
