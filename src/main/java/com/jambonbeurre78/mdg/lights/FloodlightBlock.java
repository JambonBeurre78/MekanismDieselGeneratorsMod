package com.jambonbeurre78.mdg.lights;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * LED floodlight on a yoke, tilted: on the floor it aims up and away from the player, on a wall or a ceiling it aims down.
 * FACE = what it is fixed on (like a lever), FACING = the way it shines.
 */
public class FloodlightBlock extends LightBlock {
    public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public FloodlightBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(LIT, false).setValue(FACE, AttachFace.FLOOR).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(FACE, FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        if (face == Direction.UP) return defaultBlockState().setValue(FACE, AttachFace.FLOOR).setValue(FACING, ctx.getHorizontalDirection());
        if (face == Direction.DOWN) return defaultBlockState().setValue(FACE, AttachFace.CEILING).setValue(FACING, ctx.getHorizontalDirection());
        return defaultBlockState().setValue(FACE, AttachFace.WALL).setValue(FACING, face);
    }

    @Override
    protected VoxelShape makeShape(BlockState state) {
        int y = switch (state.getValue(FACING)) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
        return switch (state.getValue(FACE)) {
            case FLOOR -> turned(0, y, 2, 0, 3, 14, 13, 13);
            case CEILING -> turned(0, y, 2, 3, 3, 14, 16, 13);
            case WALL -> turned(0, y, 2, 2, 2, 14, 14, 16);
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

    /** Along the beam: every 8 blocks up to 32, falling a block every 8, widened 4 blocks each side from 16 out. */
    @Override
    public java.util.List<net.minecraft.core.BlockPos> boostCells(BlockState state, net.minecraft.core.BlockPos pos) {
        net.minecraft.core.Direction d = state.getValue(FACING);
        net.minecraft.core.Direction side = d.getClockWise();
        java.util.List<net.minecraft.core.BlockPos> out = new java.util.ArrayList<>();
        for (int k = 8; k <= 32; k += 8) {
            net.minecraft.core.BlockPos c = pos.relative(d, k).below(k / 8);
            out.add(c);
            if (k >= 16) { out.add(c.relative(side, 4)); out.add(c.relative(side, -4)); }
        }
        return out;
    }
}
