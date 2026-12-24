package com.jambonbeurre78.mdg.client;

import com.jambonbeurre78.mdg.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * Start / run loop / stop sound of a machine that simply works or not (refinery units, shaft pumps): the start
 * one-shot, then the loop while it works, the stop one-shot a second after it stops. One per block entity, client only.
 */
public final class MachineHum {
    private final String base;
    private final float volume;
    private LoopSound loop, start;
    private boolean on;
    private int idle, startTicks;
    @org.jetbrains.annotations.Nullable private net.minecraft.world.level.block.entity.BlockEntity owner;

    /** @param base sound name without the part, e.g. "refinery.pump." */
    public MachineHum(String base, float volume) {
        this.base = base;
        this.volume = volume;
    }

    /** The block entity this hum belongs to: its loop stops by itself when that one is removed or replaced. */
    public MachineHum owner(net.minecraft.world.level.block.entity.BlockEntity be) {
        this.owner = be;
        return this;
    }

    public void tick(Vec3 at, boolean working) {
        var sm = Minecraft.getInstance().getSoundManager();
        idle = working ? 0 : idle + 1;
        boolean want = idle < 20;
        if (want && !on) {
            on = true;
            startTicks = 40;
            var ev = ModSounds.get(base + "start");
            if (ev != null) {
                start = new LoopSound(ev, at, volume, false, false);
                sm.play(start);
            }
        } else if (!want && on) {
            on = false;
            if (loop != null) loop.fadeOut();
            if (start != null) start.fadeOut();
            loop = start = null;
            var ev = ModSounds.get(base + "stop");
            if (ev != null) sm.play(new LoopSound(ev, at, volume, false, false));
        }
        if (!on) return;
        if (startTicks > 0) { startTicks--; return; }
        if (loop == null || !LoopSound.playing(loop)) {
            var ev = ModSounds.get(base + "run_loop");
            if (ev == null) return;
            loop = new LoopSound(ev, at, volume, true, true);
            loop.bind(owner);
            sm.play(loop);
        }
    }

    public void stop() {
        if (loop != null) loop.stopNow();
        if (start != null) start.stopNow();
        loop = start = null;
        on = false;
    }
}
