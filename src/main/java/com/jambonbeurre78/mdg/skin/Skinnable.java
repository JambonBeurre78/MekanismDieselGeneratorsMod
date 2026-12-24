package com.jambonbeurre78.mdg.skin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** A block with a "skin" property (see {@link SkinSet}): sneak + right click with a wrench cycles it. */
public interface Skinnable {
    /**
     * Gives the block at pos this skin, and the other cells of the structure it is part of (both halves of a cabinet,
     * every cell of a motor). Overridden by the multi block ones.
     */
    default void paint(Level level, BlockPos pos, BlockState state, int skin) {
        if (Skins.prop(state) != null && level.hasChunkAt(pos)) level.setBlock(pos, Skins.with(state, skin), Block.UPDATE_CLIENTS);
    }
}
