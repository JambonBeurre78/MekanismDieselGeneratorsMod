package com.jambonbeurre78.mdg.conn;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;

/** A pipe, cable or tube: its connections (Conn) are computed from its neighbours and kept in its ConnectedBlockEntity. */
public interface ConnectedBlock {
    /** What side d of the block at pos does (Conn.NONE .. PULL), from its neighbour and the side's wrench setting. */
    int sideFor(BlockGetter level, BlockPos pos, Direction d);

    /** Its connections changed (the networks are built again). */
    void connChanged(Level level, BlockPos pos);

    /** All six sides. */
    default int compute(BlockGetter level, BlockPos pos) {
        int c = 0;
        for (Direction d : Direction.values()) c = Conn.with(c, d, sideFor(level, pos, d));
        return c;
    }

    /**
     * Takes the connections of what is round it again; when they change, the neighbours are told (as the block state change
     * of 1.5.0 did: a neighbour pipe looks again too).
     */
    default void reshape(LevelAccessor level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ConnectedBlockEntity be)) return;
        int c = compute(level, pos);
        if (be.connKnown() && be.conn() == c) return;
        be.setConn(c);
        if (level instanceof Level l) l.updateNeighborsAt(pos, (Block) this);
    }

    /** One neighbour changed (a block state update toward side d): that side again, no neighbour told (as updateShape did). */
    default void reshapeSide(LevelAccessor level, BlockPos pos, Direction d) {
        if (!(level.getBlockEntity(pos) instanceof ConnectedBlockEntity be)) return;
        if (be.connKnown()) be.setConn(Conn.with(be.conn(), d, sideFor(level, pos, d)));
        // (no sides yet, placed without them: all of them, in a level; world generation leaves it to the first tick)
        else if (level instanceof Level) be.setConn(compute(level, pos));
    }
}
