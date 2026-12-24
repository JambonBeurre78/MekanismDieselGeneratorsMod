package com.jambonbeurre78.mdg.lights;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/** Head of a tall street / area lamp (sodium), set on top of a post (fence, wall, bars): its lens tilts the way it faces. */
public class AreaLampBlock extends LightBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public AreaLampBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(LIT, false).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    protected VoxelShape makeShape(BlockState state) {
        return turned(0, 0, 6, 0, 6, 10, 4, 10, 1, 2, 1, 15, 9, 15);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /** A ring of eight sources 7 blocks round it, 3 below, and one 4 below it. */
    @Override
    public java.util.List<net.minecraft.core.BlockPos> boostCells(BlockState state, net.minecraft.core.BlockPos pos) {
        java.util.List<net.minecraft.core.BlockPos> out = new java.util.ArrayList<>();
        out.add(pos.below(4));
        for (Direction d : Direction.Plane.HORIZONTAL) out.add(pos.relative(d, 3).below(4));   // the post fills the cell right under it
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            out.add(pos.offset((int) Math.round(7 * Math.cos(a)), -3, (int) Math.round(7 * Math.sin(a))));
        }
        return out;
    }
}
