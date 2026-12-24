package com.jambonbeurre78.mdg.client;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.FuelInfo;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.fluids.FluidUtil;

/** Item tooltip of a bucket (or any fluid container) of a fuel: energy content and efficiency per engine environment. */
@EventBusSubscriber(modid = MDG.MODID, value = Dist.CLIENT)
public final class FuelTooltips {
    private FuelTooltips() {}

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent e) {
        if (e.getItemStack().isEmpty()) return;
        FluidUtil.getFluidContained(e.getItemStack()).ifPresent(f -> {
            for (Component line : FuelInfo.lines(f)) e.getToolTip().add(line.copy().withStyle(ChatFormatting.GRAY));
        });
    }
}
