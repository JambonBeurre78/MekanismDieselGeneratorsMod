package com.jambonbeurre78.mdg;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.lang.management.ManagementFactory;

/**
 * Development measure (-Dmdg.memlog=true only): heap in use after a full GC and time since the JVM started, once the
 * server is up (and on the client once it joins a world: client/ClientSetup), to compare the load of two builds.
 */
@EventBusSubscriber(modid = MDG.MODID)
public final class MemLog {
    private MemLog() {}

    public static final boolean ON = Boolean.getBoolean("mdg.memlog");

    public static void log(String when) {
        if (!ON) return;
        for (int i = 0; i < 3; i++) System.gc();
        Runtime r = Runtime.getRuntime();
        long used = r.totalMemory() - r.freeMemory();
        int states = net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.size(), ours = 0;
        for (var b : net.minecraft.core.registries.BuiltInRegistries.BLOCK)
            if (MDG.MODID.equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getNamespace()))
                ours += b.getStateDefinition().getPossibleStates().size();
        MDG.LOGGER.info("memlog {}: heap used after GC {} MB, {} s after the JVM started, {} block states ({} of the mod, compact neighbours {})",
                when, used >> 20, ManagementFactory.getRuntimeMXBean().getUptime() / 1000.0, states, ours,
                com.jambonbeurre78.mdg.state.CompactNeighbours.ENABLED);
    }

    @SubscribeEvent
    public static void serverStarted(ServerStartedEvent e) { log("server started"); }
}
