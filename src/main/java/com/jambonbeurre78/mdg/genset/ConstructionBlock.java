package com.jambonbeurre78.mdg.genset;

import net.minecraft.world.level.block.Block;

/**
 * Plain full block the player builds a genset with (cube_bottom_top model). The symbol is the
 * character used in construction/patterns.json (F, E, C, R, G, T, A, D, P, L, W, B, H).
 */
public class ConstructionBlock extends Block {
    public final char symbol;

    public ConstructionBlock(char symbol, Properties props) {
        super(props);
        this.symbol = symbol;
    }
}
