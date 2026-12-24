package com.jambonbeurre78.mdg.compat.create;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;
import java.util.List;

/** The cells of a small motor or generator behind its shaft end: model, energy port, breaks with it. */
public class SmallMotorBodyBlock extends Block implements EntityBlock, com.jambonbeurre78.mdg.skin.Skinnable {
    /** Body of a W22 generator (SmallGeneratorBlock) rather than of a motor. */
    public final boolean generator;
    public static final DirectionProperty FACING = net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
    public static final IntegerProperty SIZE = IntegerProperty.create("size", 2, 3);
    public static final IntegerProperty PART = IntegerProperty.create("part", 1, 2);

    public SmallMotorBodyBlock(Properties properties, boolean generator) {
        super(properties);
        this.generator = generator;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(SIZE, 2).setValue(PART, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, SIZE, PART, com.jambonbeurre78.mdg.skin.SkinSet.MOTOR.property);
    }

    /** The motor (a generator has no skin) takes the colour from its shaft end. */
    @Override
    public void paint(Level level, BlockPos pos, BlockState state, int skin) {
        if (generator) return;
        BlockPos m = main(pos, state);
        BlockState ms = level.getBlockState(m);
        if (ms.getBlock() instanceof SmallMotorBlock sm) sm.paint(level, m, ms, skin);
    }

    /** The drive end of this motor. */
    public static BlockPos main(BlockPos pos, BlockState state) {
        return pos.relative(state.getValue(FACING), state.getValue(PART));
    }

    @Nullable
    public static BlockEntity mainBe(BlockGetter level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(main(pos, state));
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (newState.is(this) || level.isClientSide) return;
        BlockPos m = main(pos, state);
        Block b = level.getBlockState(m).getBlock();
        if (b instanceof SmallMotorBlock || b instanceof SmallGeneratorBlock) level.destroyBlock(m, true);
    }

    /** Redstone dust in hand cycles the redstone mode (stop / analog / ignore). */
    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                                  Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(net.minecraft.world.item.Items.REDSTONE)) return super.useItemOn(stack, state, level, pos, player, hand, hit);
        if (!level.isClientSide && mainBe(level, pos, state) instanceof SmallMotorBlockEntity be) player.displayClientMessage(be.cycleRedstone(), true);
        return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            BlockEntity be = mainBe(level, pos, state);
            if (be instanceof SmallMotorBlockEntity m) player.displayClientMessage(m.use(player.isShiftKeyDown()), true);
            if (be instanceof SmallGeneratorBlockEntity g) player.displayClientMessage(g.status(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of();
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        ItemStack stack = new ItemStack(generator ? CreateCompat.smallGenerator(state.getValue(SIZE)).get()
                : CreateCompat.smallMotor(state.getValue(SIZE)).get());
        return generator ? stack : com.jambonbeurre78.mdg.skin.Skins.mark(stack, state);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SmallMotorPartBlockEntity(pos, state);
    }
}
