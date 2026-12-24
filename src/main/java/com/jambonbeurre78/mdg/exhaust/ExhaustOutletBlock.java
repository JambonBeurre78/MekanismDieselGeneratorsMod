package com.jambonbeurre78.mdg.exhaust;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Horizontal exhaust outlet: the end of a line that leaves through a wall, the stack lying on its side. FACING is the
 * way the gas goes out; the pipe comes in from the back only. Same SMOKE as the stack ({@link ExhaustStackBlock#SMOKE}),
 * set by the engine; the plume leaves sideways (client {@code ExhaustSmoke}). Open air = the block in front of it has
 * nothing above.
 */
public class ExhaustOutletBlock extends HorizontalDirectionalBlock implements ExhaustConnectable {
    public static final MapCodec<ExhaustOutletBlock> CODEC = simpleCodec(ExhaustOutletBlock::new);
    // the stack's shape (1..15 wide, 0..14 long) turned to lie along FACING, base at the back
    private static final VoxelShape NORTH = Block.box(1, 1, 2, 15, 15, 16);
    private static final VoxelShape SOUTH = Block.box(1, 1, 0, 15, 15, 14);
    private static final VoxelShape WEST = Block.box(2, 1, 1, 16, 15, 15);
    private static final VoxelShape EAST = Block.box(0, 1, 1, 14, 15, 15);

    public ExhaustOutletBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ExhaustStackBlock.SMOKE, 0));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, ExhaustStackBlock.SMOKE);
    }

    /** Points away from the face clicked (out of the wall), or away from the player when placed on a floor. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        Direction out = face.getAxis().isHorizontal() ? face : ctx.getHorizontalDirection();
        // placed against nothing useful but next to a pipe end: turn the back to that pipe
        if (!ExhaustConnectable.canConnect(ctx.getLevel(), ctx.getClickedPos(), out.getOpposite())) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (ExhaustConnectable.canConnect(ctx.getLevel(), ctx.getClickedPos(), d)) { out = d.getOpposite(); break; }
            }
        }
        return defaultBlockState().setValue(FACING, out);
    }

    @Override
    public boolean connectsExhaust(BlockGetter level, BlockPos pos, BlockState state, Direction side) {
        return side == state.getValue(FACING).getOpposite();
    }

    /** The gas leaves into open air: the block in front of the outlet has no block above it. */
    public static boolean outside(Level level, BlockPos pos, BlockState state) {
        BlockPos front = pos.relative(state.getValue(FACING));
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, front.getX(), front.getZ()) <= front.getY();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> NORTH;
        };
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
