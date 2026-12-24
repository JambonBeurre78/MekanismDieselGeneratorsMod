package com.jambonbeurre78.mdg.compat.create;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * Shaft coupling: takes FE from an engine on its back and sides, turns a Create shaft on its front.
 * Placed against an engine's FE port, the shaft points away from the clicked face (sneak: towards it).
 */
public class ShaftCouplingBlock extends DirectionalKineticBlock implements IBE<ShaftCouplingBlockEntity> {
    /** Mounting plate and bell housing, front (shaft side) towards -Z, in pixels. */
    private static final double[][] BOXES = {{0, 0, 12, 16, 16, 16}, {1, 1, 2, 15, 15, 12}};
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction d : Direction.values()) {
            VoxelShape shape = Shapes.empty();
            for (double[] b : BOXES) {
                double[] p = turn(d, b[0], b[1], b[2]), q = turn(d, b[3], b[4], b[5]);
                shape = Shapes.or(shape, Block.box(Math.min(p[0], q[0]), Math.min(p[1], q[1]), Math.min(p[2], q[2]),
                        Math.max(p[0], q[0]), Math.max(p[1], q[1]), Math.max(p[2], q[2])));
            }
            SHAPES.put(d, shape);
        }
    }

    /** A point of the north-facing shape, for a coupling whose shaft faces {@code d}. */
    private static double[] turn(Direction d, double x, double y, double z) {
        return switch (d) {
            case NORTH -> new double[] {x, y, z};
            case SOUTH -> new double[] {16 - x, y, 16 - z};
            case WEST -> new double[] {z, y, 16 - x};
            case EAST -> new double[] {16 - z, y, x};
            case UP -> new double[] {x, 16 - z, y};
            case DOWN -> new double[] {x, z, 16 - y};
        };
    }

    public ShaftCouplingBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        if (ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown()) face = face.getOpposite();
        return defaultBlockState().setValue(FACING, face);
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
    public Class<ShaftCouplingBlockEntity> getBlockEntityClass() {
        return ShaftCouplingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ShaftCouplingBlockEntity> getBlockEntityType() {
        return CreateCompat.SHAFT_COUPLING_BE.get();
    }
}
