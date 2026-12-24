package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTab {
    private ModCreativeTab() {}

    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MDG.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + MDG.MODID))
                    .icon(() -> new ItemStack(ModBlocks.construction('C')))
                    .displayItems((params, out) -> {
                        ModItems.TAB.forEach(i -> out.accept(i.get()));
                        // community engines of the data packs (the client's copy, sent at login and /reload), legacy ones left out
                        for (var e : com.jambonbeurre78.mdg.community.EngineDefs.all(true).entrySet())
                            if (!e.getValue().legacy()) out.accept(com.jambonbeurre78.mdg.community.CommunityEngineItem.stack(e.getKey()));
                    })
                    .build());
}
