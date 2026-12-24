package com.jambonbeurre78.mdg.compat.create;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * W22-format generator (1, 2 or 3 blocks long): Create rotation in at the shaft end (FACING, towards the player who
 * placed it), FE out through every other face, body blocks behind it.
 */
public class SmallGeneratorBlock extends DirectionalKineticBlock implements IBE<SmallGeneratorBlockEntity> {
    public final int length;

    public SmallGeneratorBlock(Properties properties, int length) {
        super(properties);
        this.length = length;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = SmallMotorBlock.placementFacing(ctx);
        BlockPos pos = ctx.getClickedPos();
        if (!SmallMotorBlock.fits(ctx.getLevel(), pos, facing.getOpposite(), length)
                && !SmallMotorBlock.fits(ctx.getLevel(), pos, facing, length)) return null;
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) SmallMotorBlock.layOut(level, pos, state, length, CreateCompat.SMALL_GENERATOR_BODY.get());
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, moved);
        if (!gone || level.isClientSide) return;
        Direction facing = state.getValue(FACING);
        for (int k = 1; k < length; k++) {
            BlockPos p = SmallMotorBlock.cell(pos, facing, k);
            if (level.getBlockState(p).getBlock() instanceof SmallMotorBodyBlock) level.removeBlock(p, false);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof SmallGeneratorBlockEntity be) {
            player.displayClientMessage(be.status(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A Create wrench would turn the shaft end away from its body: only the one-block generator turns. */
    @Override
    public InteractionResult onWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
        return length == 1 ? super.onWrenched(state, context) : InteractionResult.PASS;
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
    public Class<SmallGeneratorBlockEntity> getBlockEntityClass() {
        return SmallGeneratorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SmallGeneratorBlockEntity> getBlockEntityType() {
        return CreateCompat.SMALL_GENERATOR_BE.get();
    }
}
