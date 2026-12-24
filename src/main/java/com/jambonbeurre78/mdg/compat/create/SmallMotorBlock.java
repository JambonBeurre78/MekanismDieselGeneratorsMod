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
 * Small three-phase motor (1, 2 or 3 blocks long): this block is its drive end, a Create kinetic block with the
 * shaft towards FACING (towards the player who placed it); the body blocks (SmallMotorBodyBlock) go behind it.
 */
public class SmallMotorBlock extends DirectionalKineticBlock implements IBE<SmallMotorBlockEntity>, com.jambonbeurre78.mdg.skin.Skinnable {
    public final int length;

    public SmallMotorBlock(Properties properties, int length) {
        super(properties);
        this.length = length;
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(com.jambonbeurre78.mdg.skin.SkinSet.MOTOR.property);
    }

    /** The shaft end and the body cells behind it take the colour. */
    @Override
    public void paint(Level level, BlockPos pos, BlockState state, int skin) {
        Direction facing = state.getValue(FACING);
        for (int k = 0; k < length; k++) {
            BlockPos p = cell(pos, facing, k);
            if (!level.hasChunkAt(p)) continue;
            BlockState s = level.getBlockState(p);
            if (k == 0 || s.getBlock() instanceof SmallMotorBodyBlock b && !b.generator)
                level.setBlock(p, com.jambonbeurre78.mdg.skin.Skins.with(s, skin), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected java.util.List<ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        return com.jambonbeurre78.mdg.skin.Skins.markDrops(super.getDrops(state, params), this, state);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, net.minecraft.world.phys.HitResult target, LevelReader level, BlockPos pos, Player player) {
        return com.jambonbeurre78.mdg.skin.Skins.mark(new ItemStack(this), state);
    }

    /** Cell k (1 .. length - 1) of the motor whose drive end is at pos. */
    public static BlockPos cell(BlockPos pos, Direction facing, int k) {
        return pos.relative(facing.getOpposite(), k);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = placementFacing(ctx);
        BlockPos pos = ctx.getClickedPos();
        if (!fits(ctx.getLevel(), pos, facing.getOpposite(), length) && !fits(ctx.getLevel(), pos, facing, length)) return null;
        return defaultBlockState().setValue(FACING, facing);
    }

    /**
     * Shaft towards the player, in any of the 6 directions like Create's motors (looking down at the floor: shaft up);
     * sneaking turns it the other way.
     */
    static Direction placementFacing(BlockPlaceContext ctx) {
        Direction look = ctx.getNearestLookingDirection();
        return ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown() ? look : look.getOpposite();
    }

    /** Whether the length - 1 cells after pos towards dir are free. */
    static boolean fits(LevelReader level, BlockPos pos, Direction dir, int length) {
        for (int k = 1; k < length; k++) {
            if (!level.getBlockState(pos.relative(dir, k)).canBeReplaced()) return false;
        }
        return true;
    }

    /**
     * Lays the body behind the shaft end placed at pos; when there is no room behind (a motor set on the floor with its
     * shaft up, against a wall with its shaft towards the player), the whole motor moves forward: its back is at pos.
     */
    static void layOut(Level level, BlockPos pos, BlockState state, int length, Block body) {
        Direction facing = state.getValue(FACING);
        BlockPos drive = pos;
        if (length > 1 && !fits(level, pos, facing.getOpposite(), length)) {
            drive = pos.relative(facing, length - 1);
            level.setBlock(drive, state, Block.UPDATE_ALL);
        }
        for (int k = 1; k < length; k++) {
            level.setBlock(cell(drive, facing, k), body.defaultBlockState()
                    .setValue(SmallMotorBodyBlock.FACING, facing).setValue(SmallMotorBodyBlock.SIZE, length)
                    .setValue(SmallMotorBodyBlock.PART, k).setValue(com.jambonbeurre78.mdg.skin.SkinSet.MOTOR.property,
                            com.jambonbeurre78.mdg.skin.Skins.get(state)), Block.UPDATE_ALL);
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) layOut(level, pos, state, length, body());
    }

    /** The body block placed behind it. */
    protected Block body() {
        return CreateCompat.SMALL_MOTOR_BODY.get();
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, moved);
        if (!gone || level.isClientSide) return;
        Direction facing = state.getValue(FACING);
        for (int k = 1; k < length; k++) {
            BlockPos p = cell(pos, facing, k);
            if (level.getBlockState(p).getBlock() instanceof SmallMotorBodyBlock) level.removeBlock(p, false);
        }
    }

    /** Redstone dust in hand cycles the redstone mode (stop / analog / ignore). */
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                                  Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(net.minecraft.world.item.Items.REDSTONE)) return super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof SmallMotorBlockEntity be) player.displayClientMessage(be.cycleRedstone(), true);
        return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof SmallMotorBlockEntity be) {
            player.displayClientMessage(be.use(player.isShiftKeyDown()), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A Create wrench would turn the shaft end away from its body: only the one-block motor turns. */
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
    public boolean hideStressImpact() {
        return true;
    }

    @Override
    public Class<SmallMotorBlockEntity> getBlockEntityClass() {
        return SmallMotorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SmallMotorBlockEntity> getBlockEntityType() {
        return CreateCompat.SMALL_MOTOR_BE.get();
    }
}
