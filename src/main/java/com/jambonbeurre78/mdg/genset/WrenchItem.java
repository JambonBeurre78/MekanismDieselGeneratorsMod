package com.jambonbeurre78.mdg.genset;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Genset wrench. The actual work is done in WrenchHandler, for every item of the wrenches tag. */
public class WrenchItem extends Item {
    public WrenchItem(Properties props) {
        super(props);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.mekanismdieselgenerators.genset_wrench.tooltip"));
    }
}
