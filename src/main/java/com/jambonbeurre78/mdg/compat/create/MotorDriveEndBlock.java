package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/**
 * Drive end of the formed three-phase motor: a Create kinetic block in the motor's front cell, its
 * shaft pointing out of the front (FACING = the motor's facing). Breaking it takes the motor apart and
 * gives back the drive end construction block.
 */
public class MotorDriveEndBlock extends DirectionalKineticBlock implements IBE<MotorDriveEndBlockEntity>, Multiblock.ExtraPart, com.jambonbeurre78.mdg.skin.Skinnable {
    private final MachineType motor;

    public MotorDriveEndBlock(Properties properties, MachineType motor) {
        super(properties);
        this.motor = motor;
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(com.jambonbeurre78.mdg.skin.SkinSet.MOTOR.property);
    }

    /** The whole motor takes the colour (this cell is the one of the pattern symbol K). */
    @Override
    public void paint(Level level, BlockPos pos, BlockState state, int skin) {
        Direction facing = state.getValue(FACING);
        for (com.jambonbeurre78.mdg.genset.MachineData.Cell c : com.jambonbeurre78.mdg.genset.MachineData.get(motor).cells) {
            if (c.symbol() != Multiblock.DRIVE_END) continue;
            com.jambonbeurre78.mdg.skin.Skins.paintMotor(level, motor, Multiblock.origin(pos, facing, c.local()), facing, skin);
            return;
        }
    }

    @Override
    public MachineType partType() {
        return motor;
    }

    /** Part of the formed motor: a Create wrench does not turn it (its facing ties it to the machine). */
    @Override
    public InteractionResult onWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Override
    public boolean hideStressImpact() {
        return true;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, moved);
        if (gone) Multiblock.disassembleExtra(level, pos, motor, state.getValue(FACING));
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(ModBlocks.construction(Multiblock.DRIVE_END)));
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, net.minecraft.world.entity.player.Player player) {
        return new ItemStack(ModBlocks.construction(Multiblock.DRIVE_END));
    }

    @Override
    public Class<MotorDriveEndBlockEntity> getBlockEntityClass() {
        return MotorDriveEndBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends MotorDriveEndBlockEntity> getBlockEntityType() {
        return CreateCompat.MOTOR_DRIVE_END_BE.get();
    }
}
