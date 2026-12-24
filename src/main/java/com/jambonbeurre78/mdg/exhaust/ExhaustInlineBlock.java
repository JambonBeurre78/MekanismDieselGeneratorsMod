package com.jambonbeurre78.mdg.exhaust;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A straight piece of the exhaust line along its axis (placed like a log: the axis of the clicked face).
 * Wall bulkhead: a full block that takes the place of a wall or roof block, so the room stays closed.
 * Silencer: quietens the engine and its stack (see {@link ExhaustNetwork.Result#silencers()}).
 */
public class ExhaustInlineBlock extends RotatedPillarBlock implements ExhaustConnectable {
    public enum Kind { BULKHEAD, SILENCER }

    private static final VoxelShape SILENCER_Z = Shapes.or(Block.box(1, 3, 0, 15, 13, 16), Block.box(3, 1, 0, 13, 15, 16));
    private static final VoxelShape SILENCER_X = Shapes.or(Block.box(0, 3, 1, 16, 13, 15), Block.box(0, 1, 3, 16, 15, 13));
    private static final VoxelShape SILENCER_Y = Shapes.or(Block.box(1, 0, 3, 15, 16, 13), Block.box(3, 0, 1, 13, 16, 15));

    public final Kind kind;

    public ExhaustInlineBlock(Kind kind, Properties props) {
        super(props);
        this.kind = kind;
    }

    @Override
    public MapCodec<? extends RotatedPillarBlock> codec() {
        return simpleCodec(p -> new ExhaustInlineBlock(kind, p));
    }

    @Override
    public boolean connectsExhaust(BlockGetter level, BlockPos pos, BlockState state, Direction side) {
        return side.getAxis() == state.getValue(AXIS);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (kind == Kind.BULKHEAD) return Shapes.block();
        return switch (state.getValue(AXIS)) {
            case X -> SILENCER_X;
            case Y -> SILENCER_Y;
            case Z -> SILENCER_Z;
        };
    }
}
