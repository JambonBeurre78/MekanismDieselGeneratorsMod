package com.jambonbeurre78.mdg.community;

import com.jambonbeurre78.mdg.registry.ModDataComponents;
import com.jambonbeurre78.mdg.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** Item of a community engine: one item for all of them, the engine id in a data component. */
public class CommunityEngineItem extends BlockItem {
    public CommunityEngineItem(Block block, Properties p) { super(block, p); }

    public static ItemStack stack(ResourceLocation engine) {
        ItemStack s = new ItemStack(ModItems.COMMUNITY_ENGINE.get());
        s.set(ModDataComponents.ENGINE.get(), engine);
        return s;
    }

    private static EngineDef def(ItemStack stack) {
        return EngineDefs.get(net.neoforged.fml.loading.FMLEnvironment.dist.isClient(), stack.get(ModDataComponents.ENGINE.get()));
    }

    @Override
    public Component getName(ItemStack stack) {
        EngineDef d = def(stack);
        return d != null ? Component.literal(d.name()) : super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        EngineDef d = def(stack);
        ResourceLocation id = stack.get(ModDataComponents.ENGINE.get());
        if (d == null) {
            tip.add(Component.translatable("block.mekanismdieselgenerators.community_engine.unknown", String.valueOf(id))
                    .withStyle(ChatFormatting.RED));
            return;
        }
        if (!d.subtitle().isEmpty()) tip.add(Component.literal(d.subtitle()).withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("block.mekanismdieselgenerators.community_engine.stats", d.fe(), d.ratedKw(),
                d.sx(), d.sy(), d.sz()).withStyle(ChatFormatting.DARK_GRAY));
        tip.add(Component.translatable("block.mekanismdieselgenerators.community_engine.source", id.getNamespace())
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
