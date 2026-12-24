package com.jambonbeurre78.mdg.itemtube;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * Inline item filter: items arrive at its back (FACING is the way they travel) and go straight on, except those on its
 * list (up to 9 kinds), which leave by the side output (to the right of the flow). With INVERT (red lamp) it is the
 * other way round: only the listed items go straight on, the rest leaves by the side. Right click with an item adds
 * it to the list or takes it off; empty hand shows the list; sneaking with an empty hand flips the mode.
 */
public class ItemFilterBlock extends Block implements EntityBlock, ItemTubeNode {
    public static final MapCodec<ItemFilterBlock> CODEC = simpleCodec(ItemFilterBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty INVERT = BooleanProperty.create("invert");
    public static final int MAX = 9;
    private final Map<BlockState, VoxelShape> shapes = new java.util.concurrent.ConcurrentHashMap<>();

    public ItemFilterBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(INVERT, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, INVERT);
    }

    /** The way the side output leaves. */
    public static Direction side(BlockState s) { return s.getValue(FACING).getClockWise(); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public boolean connectsTube(BlockState state, Direction face) {
        Direction f = state.getValue(FACING);
        return face == f || face == f.getOpposite() || face == side(state);
    }

    @Nullable
    @Override
    public Direction route(Level level, BlockPos pos, BlockState state, Direction travel, ItemStack stack) {
        Direction f = state.getValue(FACING);
        if (travel == f.getOpposite()) return travel;             // against the flow: straight through
        if (travel != f) return null;                             // from the side output: no way in
        boolean listed = level.getBlockEntity(pos) instanceof ItemFilterBlockEntity be && be.matches(stack);
        return listed != state.getValue(INVERT) ? side(state) : f;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes.computeIfAbsent(state, s -> {
            VoxelShape sh = Block.box(2, 2, 2, 14, 14, 14);
            Direction f = s.getValue(FACING);
            for (Direction d : new Direction[]{f, f.getOpposite(), side(s)}) {
                sh = Shapes.or(sh, switch (d) {
                    case NORTH -> Block.box(4, 4, 0, 12, 12, 2);
                    case SOUTH -> Block.box(4, 4, 14, 12, 12, 16);
                    case WEST -> Block.box(0, 4, 4, 2, 12, 12);
                    default -> Block.box(14, 4, 4, 16, 12, 12);
                });
            }
            return sh;
        });
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this)) ItemTubeNetwork.invalidate(level);
        notifyTubes(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (!newState.is(this)) { ItemTubeNetwork.invalidate(level); notifyTubes(level, pos); }
    }

    /** Tubes next to the filter take or lose their arm. */
    private static void notifyTubes(Level level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            ItemTubeBlock.reshapeAt(level, n);
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty() || !(level.getBlockEntity(pos) instanceof ItemFilterBlockEntity be)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            boolean added = be.toggle(stack);
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.item_filter." + (added ? "added" : "removed"),
                    stack.getHoverName(), be.size(), MAX), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ItemFilterBlockEntity be) {
            if (player.isShiftKeyDown()) {
                BlockState s = state.cycle(INVERT);
                level.setBlock(pos, s, Block.UPDATE_ALL);
                ItemTubeNetwork.invalidate(level);
                player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.item_filter." + (s.getValue(INVERT) ? "invert" : "normal")), true);
            } else {
                player.displayClientMessage(be.describe(state.getValue(INVERT)), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ItemFilterBlockEntity(pos, state);
    }
}
