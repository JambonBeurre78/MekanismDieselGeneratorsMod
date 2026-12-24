package com.jambonbeurre78.mdg.lights;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * Fluorescent tube in a steel channel, on any face, along either axis of that face. ROTATED = the tube runs along the
 * model's z (on a wall: upright). Placed on a floor or a ceiling it runs the way the player looks; on a wall it lies
 * flat, upright when placed sneaking.
 */
public class NeonLightBlock extends MountedLightBlock {
    public static final BooleanProperty ROTATED = BooleanProperty.create("rotated");

    public NeonLightBlock(Properties props, double... floor) {
        super(props, floor);
        registerDefaultState(defaultBlockState().setValue(ROTATED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(ROTATED);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        boolean rotated = face.getAxis().isVertical()
                ? ctx.getHorizontalDirection().getAxis() == Direction.Axis.Z
                : ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown();
        return defaultBlockState().setValue(FACING, face).setValue(ROTATED, rotated);
    }

    @Override
    protected VoxelShape makeShape(BlockState state) {
        double[] b = floor.clone();
        if (state.getValue(ROTATED))
            for (int i = 0; i + 5 < b.length; i += 6) {   // along z: swap x and z
                double x0 = b[i], x1 = b[i + 3];
                b[i] = b[i + 2];
                b[i + 3] = b[i + 5];
                b[i + 2] = x0;
                b[i + 5] = x1;
            }
        int[] r = rotationFor(state.getValue(FACING));
        return turned(r[0], r[1], b);
    }
}
