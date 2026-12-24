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

/** A light fixed on any face (cage lamp, bulkhead): FACING = away from the surface it is screwed on. */
public class MountedLightBlock extends LightBlock {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /** Boxes of the fitting on the floor, pixels (x0, y0, z0, x1, y1, z1 ...). */
    protected final double[] floor;

    public MountedLightBlock(Properties props, double... floor) {
        super(props);
        this.floor = floor;
        registerDefaultState(stateDefinition.any().setValue(LIT, false).setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getClickedFace());
    }

    @Override
    protected VoxelShape makeShape(BlockState state) {
        int[] r = rotationFor(state.getValue(FACING));
        return turned(r[0], r[1], floor);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /** Two more sources in front of it (away from the surface it is fixed on), 4 and 8 blocks out. */
    @Override
    public java.util.List<net.minecraft.core.BlockPos> boostCells(BlockState state, net.minecraft.core.BlockPos pos) {
        net.minecraft.core.Direction d = state.getValue(FACING);
        return java.util.List.of(pos.relative(d, 4), pos.relative(d, 8));
    }
}
