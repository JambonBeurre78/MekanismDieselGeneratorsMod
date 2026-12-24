package com.jambonbeurre78.mdg.client;

import com.jambonbeurre78.mdg.MDG;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Stops every machine loop when the client level goes away (disconnect, dimension change, world unload). */
@EventBusSubscriber(modid = MDG.MODID, value = Dist.CLIENT)
public final class LoopSoundEvents {
    private LoopSoundEvents() {}

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) { LoopSound.stopAllLoops(); }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) LoopSound.stopAllLoops();
    }
}
