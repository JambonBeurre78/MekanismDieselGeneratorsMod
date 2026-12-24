package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.itemtube.ItemTubeBlock;
import com.jambonbeurre78.mdg.itemtube.ItemTubeNetwork;
import com.jambonbeurre78.mdg.itemtube.ItemTubeNode;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The inline blower of an item tube line: its volute joins a tube on both ends of FACING's axis, its drive face on top
 * takes a Create shaft (or a small W22 motor standing on it) and it also runs on FE. While it is powered the whole line
 * it is in moves fast (see ItemTubeNetwork).
 */
public class ItemBlowerBlock extends DirectionalKineticBlock implements IBE<ItemBlowerBlockEntity>, ItemTubeNode {
    private static final VoxelShape[] SHAPES = new VoxelShape[2];
    static {
        SHAPES[0] = Shapes.or(Block.box(1, 0, 1, 15, 16, 15), Block.box(4, 4, 0, 12, 12, 16));      // flow along z
        SHAPES[1] = Shapes.or(Block.box(1, 0, 1, 15, 16, 15), Block.box(0, 4, 4, 16, 12, 12));      // flow along x
    }

    public ItemBlowerBlock(Properties properties) { super(properties); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public boolean connectsTube(BlockState state, Direction face) {
        return face.getAxis() == state.getValue(FACING).getAxis();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES[state.getValue(FACING).getAxis() == Direction.Axis.X ? 1 : 0];
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this)) { ItemTubeNetwork.invalidate(level); notifyTubes(level, pos); }
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, moved);
        if (gone) { ItemTubeNetwork.invalidate(level); notifyTubes(level, pos); }
    }

    private static void notifyTubes(Level level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            BlockState ns = level.getBlockState(n);
            if (ns.getBlock() instanceof ItemTubeBlock) level.neighborChanged(n, ns.getBlock(), pos);
        }
    }

    /** A wrench would turn the shaft away from the top. */
    @Override
    public InteractionResult onWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ItemBlowerBlockEntity be) player.displayClientMessage(be.status(), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) { return face == Direction.UP; }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) { return Direction.Axis.Y; }

    @Override
    public boolean hideStressImpact() { return true; }

    @Override
    public Class<ItemBlowerBlockEntity> getBlockEntityClass() { return ItemBlowerBlockEntity.class; }

    @Override
    public BlockEntityType<? extends ItemBlowerBlockEntity> getBlockEntityType() { return CreateCompat.ITEM_BLOWER_BE.get(); }
}
