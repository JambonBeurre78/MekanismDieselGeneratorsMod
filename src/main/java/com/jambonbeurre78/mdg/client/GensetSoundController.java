package com.jambonbeurre78.mdg.client;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.EngineState;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Client side engine sounds of one genset, driven by the synced state and notch:
 * start (CRANKING + STARTING), loop per notch with a 0.5 s cross-fade, rampup / rampdown between
 * idle and the first notch, shutdown (STOPPING). A quiet copy of the loop plays at the stack.
 */
public final class GensetSoundController {
    /** Full gain (Minecraft clamps it to 1); the 32 block range comes from attenuation_distance in sounds.json. */
    private static final float VOLUME = 1.0f;
    private static final float STACK_VOLUME = 0.6f;

    private final GensetControllerBlockEntity be;
    private final MachineType type;

    private EngineState lastState;
    private int lastNotch = -1;
    @Nullable private LoopSound loop, stackLoop, oneShot, starter;
    private String loopName = "";
    /** Ticks before the loop of the new notch starts (waiting for a ramp sound). */
    private int loopDelay;

    private GensetSoundController(GensetControllerBlockEntity be) {
        this.be = be;
        this.type = be.type;
    }

    public static GensetSoundController create(GensetControllerBlockEntity be) {
        return new GensetSoundController(be);
    }

    private float volume() { return VOLUME; }   // the mod volume is applied live by LoopSound

    /** Silencers on the exhaust: the engine a little quieter (mechanical noise stays), the stack much quieter. */
    private static final float[] ENGINE_GAIN = {1.0f, 0.6f, 0.5f};
    private static final float[] STACK_GAIN = {1.0f, 0.25f, 0.12f};

    private void applyGain() {
        int n = Math.min(2, be.silencers());
        for (LoopSound s : new LoopSound[]{loop, oneShot, starter}) if (s != null) s.setGain(ENGINE_GAIN[n]);
        if (stackLoop != null) stackLoop.setGain(STACK_GAIN[n]);
    }

    private Vec3 pos() { return be.engineCenter(); }

    private void play(LoopSound s) { Minecraft.getInstance().getSoundManager().play(s); }

    private boolean active(@Nullable LoopSound s) {
        return LoopSound.playing(s);
    }

    @Nullable
    private LoopSound oneShot(String name) {
        SoundEvent ev = be.soundEvent(name);
        if (ev == null) return null;
        LoopSound s = new LoopSound(ev, pos(), volume(), false, false);
        s.setPitch(be.soundPitch());
        s.setGainNow(ENGINE_GAIN[Math.min(2, be.silencers())]);
        play(s);
        return s;
    }

    public void tick() {
        applyGain();
        EngineState state = be.engineState();
        int notch = type.soundNotch(be.notch());
        boolean firstTick = lastState == null;

        if (state != lastState) {
            switch (state) {
                case CRANKING -> {
                    stopLoops();
                    // do not replay the start sound when the chunk is loaded in the middle of a start
                    if (!firstTick || be.stateTicks() < 10) {
                        cutOneShot();
                        oneShot = oneShot("start");
                        if (type.hasStarterSound() && Config.STARTER_SOUND.get()) starter = oneShot("starter");
                    }
                }
                case STARTING -> {
                    if (starter != null) { starter.fadeOut(); starter = null; }
                }
                case IDLE, RUNNING -> {
                    if (lastState == EngineState.STARTING || lastState == EngineState.CRANKING) {
                        loopDelay = 0;
                    }
                }
                case STOPPING -> {
                    stopLoops();
                    cutOneShot();
                    if (!firstTick || be.stateTicks() < 10) oneShot = oneShot("shutdown");
                }
                case OFF -> {
                    stopLoops();
                    if (starter != null) { starter.fadeOut(); starter = null; }
                }
            }
            lastState = state;
        }

        if (state == EngineState.IDLE || state == EngineState.RUNNING) {
            if (lastNotch >= 0 && notch != lastNotch) {
                if (lastNotch == 0 && notch > 0) {
                    cutOneShot();
                    oneShot = oneShot("rampup");
                    loopDelay = Math.max(0, be.rampUpTicks() - 10);
                    fadeLoops();
                } else if (lastNotch > 0 && notch == 0) {
                    cutOneShot();
                    oneShot = oneShot("rampdown");
                    loopDelay = Math.max(0, be.rampDownTicks() - 10);
                    fadeLoops();
                }
            }
            if (loopDelay > 0) {
                loopDelay--;
            } else {
                ensureLoop(type.notches().get(notch));
            }
            lastNotch = notch;
        } else {
            lastNotch = 0;
        }
    }

    private void ensureLoop(String notchName) {
        String name = notchName + "_loop";
        if (name.equals(loopName) && active(loop)) {
            if (stackLoop != null) stackLoop.keepAlive();
            return;
        }
        fadeLoops();
        SoundEvent ev = be.soundEvent(name);
        if (ev == null) return;
        loopName = name;
        loop = new LoopSound(ev, pos(), volume(), true, true);
        loop.bind(be).setPitch(be.soundPitch());
        loop.setGainNow(ENGINE_GAIN[Math.min(2, be.silencers())]);
        play(loop);
        BlockPos stack = be.stackPos();
        if (stack != null && Config.STACK_SOUND.get()) {
            stackLoop = new LoopSound(ev, Vec3.atCenterOf(stack), (float) STACK_VOLUME, true, true);
            stackLoop.bind(be).setPitch(be.soundPitch());
            stackLoop.setGainNow(STACK_GAIN[Math.min(2, be.silencers())]);
            play(stackLoop);
        }
    }

    private void fadeLoops() {
        if (loop != null) loop.fadeOut();
        if (stackLoop != null) stackLoop.fadeOut();
        loop = null;
        stackLoop = null;
        loopName = "";
    }

    private void stopLoops() {
        fadeLoops();
        loopDelay = 0;
    }

    private void cutOneShot() {
        if (oneShot != null) oneShot.fadeOut();
        oneShot = null;
    }

    public void stopAll() {
        for (LoopSound s : new LoopSound[]{loop, stackLoop, oneShot, starter}) {
            if (s != null) Minecraft.getInstance().getSoundManager().stop(s);
        }
        loop = stackLoop = oneShot = starter = null;
        loopName = "";
    }
}
