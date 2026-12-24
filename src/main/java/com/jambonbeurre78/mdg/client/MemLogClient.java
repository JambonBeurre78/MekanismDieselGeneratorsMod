package com.jambonbeurre78.mdg.client;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.MemLog;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/** Development measure (MemLog): the client's heap once it joins a world. */
@EventBusSubscriber(modid = MDG.MODID, value = Dist.CLIENT)
public final class MemLogClient {
    private MemLogClient() {}

    @SubscribeEvent
    public static void joined(ClientPlayerNetworkEvent.LoggingIn e) { MemLog.log("client joined"); }
}
