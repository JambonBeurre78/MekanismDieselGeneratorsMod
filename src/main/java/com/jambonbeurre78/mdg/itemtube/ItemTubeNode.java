package com.jambonbeurre78.mdg.itemtube;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/** A block that is part of an item tube line: the tube itself and the inline devices (filter, blower). */
public interface ItemTubeNode {
    /** Whether this block joins a tube on its face `side`. */
    boolean connectsTube(BlockState state, Direction side);

    /**
     * Inline devices only: the way a stack that travels towards `travel` leaves the block (null = it cannot pass).
     * Tubes are not routed this way (they hold the items themselves).
     */
    @Nullable
    default Direction route(Level level, BlockPos pos, BlockState state, Direction travel, ItemStack stack) { return travel; }
}
