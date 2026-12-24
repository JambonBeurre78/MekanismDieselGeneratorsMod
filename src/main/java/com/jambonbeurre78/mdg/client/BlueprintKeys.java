package com.jambonbeurre78.mdg.client;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.item.BlueprintItem;
import com.jambonbeurre78.mdg.network.BuildBlueprintPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Build key of the machine blueprint (B by default, like Create's schematic keys it only acts with the item in hand). */
@EventBusSubscriber(modid = MDG.MODID, value = Dist.CLIENT)
public final class BlueprintKeys {
    private BlueprintKeys() {}

    public static final KeyMapping BUILD = new KeyMapping("key.mekanismdieselgenerators.blueprint_build",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.mekanismdieselgenerators");

    /** Engine sounds: 100 % -> 20 % -> muted -> 100 % (client option soundVolume, saved). */
    public static final KeyMapping VOLUME = new KeyMapping("key.mekanismdieselgenerators.sound_volume",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.mekanismdieselgenerators");

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(BUILD);
        event.register(VOLUME);
    }

    private static void cycleVolume(Minecraft mc) {
        double v = com.jambonbeurre78.mdg.Config.SOUND_VOLUME.get();
        double next = v > 0.5 ? 0.2 : v > 0.0 ? 0.0 : 1.0;
        com.jambonbeurre78.mdg.Config.SOUND_VOLUME.set(next);
        com.jambonbeurre78.mdg.Config.SOUND_VOLUME.save();
        mc.gui.setOverlayMessage(net.minecraft.network.chat.Component.translatable(next == 0.0
                ? "message.mekanismdieselgenerators.sound_muted" : "message.mekanismdieselgenerators.sound_volume",
                Math.round(next * 100)), false);
    }

    private static net.minecraft.network.chat.Component shown;
    private static int shownTicks;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        // name of the block that goes in the aimed ghost cell, above the hotbar (refreshed while aimed)
        var h = com.jambonbeurre78.mdg.client.render.BlueprintRenderer.hovered;
        if (h != null && (!h.equals(shown) || ++shownTicks >= 40)) {
            mc.gui.setOverlayMessage(h, false);
            shownTicks = 0;
        }
        shown = h;
        while (VOLUME.consumeClick()) cycleVolume(mc);
        while (BUILD.consumeClick()) {
            if (mc.player == null) continue;
            boolean holding = mc.player.getMainHandItem().getItem() instanceof BlueprintItem
                    || mc.player.getOffhandItem().getItem() instanceof BlueprintItem;
            if (holding) PacketDistributor.sendToServer(BuildBlueprintPayload.INSTANCE);
        }
    }
}
