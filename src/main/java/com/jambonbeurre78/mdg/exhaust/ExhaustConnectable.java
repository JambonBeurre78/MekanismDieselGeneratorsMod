package com.jambonbeurre78.mdg.exhaust;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Anything an exhaust pipe may attach to: pipes, stacks and the genset turbo outlet cell.
 * The turbo outlet block implements this and returns true only for Direction.UP.
 */
public interface ExhaustConnectable {
    boolean connectsExhaust(BlockGetter level, BlockPos pos, BlockState state, Direction side);

    static boolean canConnect(BlockGetter level, BlockPos pos, Direction towards) {
        BlockPos other = pos.relative(towards);
        BlockState st = level.getBlockState(other);
        return st.getBlock() instanceof ExhaustConnectable c
                && c.connectsExhaust(level, other, st, towards.getOpposite());
    }
}
