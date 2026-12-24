package com.jambonbeurre78.mdg.hv;

import net.minecraft.world.item.BlockItem;

/** An insulator in the hand: places the connector block of one kind. */
public class HvConnectorItem extends BlockItem {
    public final HvConnectorBlock.Kind kind;

    public HvConnectorItem(HvConnectorBlock block, HvConnectorBlock.Kind kind, Properties props) {
        super(block, props);
        this.kind = kind;
    }
}
