package com.jambonbeurre78.mdg.machines;

import com.jambonbeurre78.mdg.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** Portable genset item: shows the fuel it carries. */
public class PortableGensetItem extends BlockItem {
    public PortableGensetItem(Block block, Properties p) { super(block, p); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        var fuel = stack.get(ModDataComponents.FUEL.get());
        if (fuel == null || fuel.isEmpty()) {
            tip.add(Component.translatable("tooltip.mekanismdieselgenerators.portable.empty").withStyle(ChatFormatting.GRAY));
        } else {
            var f = fuel.copy();
            tip.add(Component.translatable("tooltip.mekanismdieselgenerators.portable.fuel", f.getHoverName(), f.getAmount(),
                    PortableGensetBlockEntity.TANK).withStyle(ChatFormatting.GRAY));
        }
    }
}
