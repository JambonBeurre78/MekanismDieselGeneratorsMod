package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Wires of generated lines. The pieces are written on world generation threads, which must not touch the saved data: they
 * queue the wires here and the server thread strings them each tick (the connectors need not exist yet: a wire is two
 * positions, drawn once both ends are loaded). Stringing twice is harmless.
 */
@EventBusSubscriber(modid = MDG.MODID)
public final class HvGen {
    private HvGen() {}

    private record Pending(ServerLevel level, BlockPos a, BlockPos b) {}

    private static final ConcurrentLinkedQueue<Pending> QUEUE = new ConcurrentLinkedQueue<>();

    private record Reg(ServerLevel level, String template, BlockPos origin, net.minecraft.core.Direction heading) {}

    private static final ConcurrentLinkedQueue<Reg> REGS = new ConcurrentLinkedQueue<>();

    /** A generated pylon or yard, to be registered (HvPylons) on the server thread; the same one twice is harmless. */
    public static void register(ServerLevel level, String template, BlockPos origin, net.minecraft.core.Direction heading) {
        REGS.add(new Reg(level, template, origin.immutable(), heading));
    }

    public static void enqueue(ServerLevel level, BlockPos a, BlockPos b) {
        QUEUE.add(new Pending(level, a.immutable(), b.immutable()));
    }

    public static int pending() { return QUEUE.size() + REGS.size(); }

    private static void drain(int max) {
        Pending p;
        Reg r;
        while (max-- > 0 && (r = REGS.poll()) != null) HvPylons.get(r.level()).register(r.level(), r.template(), r.origin(), r.heading());
        while (max-- > 0 && (p = QUEUE.poll()) != null) HvLines.get(p.level()).link(p.a(), p.b());
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        drain(256);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        drain(Integer.MAX_VALUE);
    }
}
