package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.client.LoopSound;
import com.jambonbeurre78.mdg.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Sounds of the motors (tools/gen_motor_sounds.py), driven by the ramp phase of the drive end (synced):
 * START plays the run-up made for that ramp length at the pitch of the target speed, so it follows the shaft;
 * RUN crossfades into the loop (pitch with the shaft speed, volume with the load); STOP plays the run-down
 * of that length. Two sound sets, A ("drive") and B ("bundle"), mixed with the slider of each motor's panel
 * (equal power); the client config motorSound can force one of them.
 */
final class MotorSoundClient {
    private MotorSoundClient() {}

    private static final String[] SETS = {"drive", "bundle"};
    /** Pitch slew per tick on the loop (the shaft speed reaches the client in steps). */
    private static final float PITCH_RAMP = 0.01f;
    /** Below this weight a set is not played. */
    private static final float MIN_WEIGHT = 0.03f;

    private static final class State {
        final LoopSound[] loop = new LoopSound[2], start = new LoopSound[2], stop = new LoopSound[2];
        int phase = -1;
        float pitch = 1, gain = 1;
        float[] weight = {1, 0};
    }

    private static final Map<BlockPos, State> PLAYING = new HashMap<>();

    /** Weights of sets A and B: the motor's slider (0 = A .. 100 = B), unless the client config forces one. */
    private static float[] weights(MotorDriveEndBlockEntity be) {
        if (be.synchronous()) return new float[]{1, 0};
        String c = Config.MOTOR_SOUND.get();
        double m = "drive".equals(c) ? 0 : "bundle".equals(c) ? 1 : be.soundMix() / 100.0;
        return new float[]{(float) Math.cos(m * Math.PI / 2), (float) Math.sin(m * Math.PI / 2)};
    }

    /** Sound set of slot i: the synchronous motor plays its own set in slot 0. */
    private static String set(MotorDriveEndBlockEntity be, int i) {
        return be.synchronous() ? "sync" : SETS[i];
    }

    @Nullable
    private static LoopSound play(MotorDriveEndBlockEntity be, String name, Vec3 at, boolean loop, float pitch, float gain) {
        SoundEvent ev = ModSounds.get(name);
        if (ev == null) return null;
        LoopSound s = new LoopSound(ev, at, 1.0f, loop, loop);
        s.bind(be).setPitch(pitch);
        s.setGainNow(gain);
        Minecraft.getInstance().getSoundManager().play(s);
        return s;
    }

    private static void fade(LoopSound[] a) {
        for (int i = 0; i < a.length; i++) {
            if (a[i] != null) a[i].fadeOut();
            a[i] = null;
        }
    }

    static void tick(MotorDriveEndBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        int phase = be.isRemoved() ? MotorDriveEndBlockEntity.OFF : be.phase();
        // a locked rotor hums at standstill: the loop, low
        if (phase == MotorDriveEndBlockEntity.PRE && be.stalled()) phase = MotorDriveEndBlockEntity.RUN;
        State st = PLAYING.get(pos);
        if (st == null) {
            if (phase == MotorDriveEndBlockEntity.OFF || phase == MotorDriveEndBlockEntity.PRE) return;
            st = new State();
            PLAYING.put(pos.immutable(), st);
        }
        Vec3 at = Vec3.atCenterOf(pos);
        double load = be.feInput() / (double) Math.max(1, be.maxFe());
        float gain = (float) ((0.75 + 0.25 * Math.min(1.0, load * 4)) * be.soundGain());
        float[] w = weights(be);
        st.gain = gain;
        st.weight = w;
        int i0 = be.sample();
        if (phase != st.phase) {
            int was = st.phase;
            st.phase = phase;
            switch (phase) {
                case MotorDriveEndBlockEntity.START -> {
                    fade(st.loop);
                    fade(st.stop);
                    st.pitch = be.rampPitch();
                    int t = ModSounds.MOTOR_START_S[Math.min(i0, ModSounds.MOTOR_START_S.length - 1)];
                    for (int i = 0; i < 2; i++) {
                        if (w[i] >= MIN_WEIGHT) st.start[i] = play(be, "motor." + set(be, i) + ".start_" + t, at, false, st.pitch, gain * w[i]);
                    }
                }
                case MotorDriveEndBlockEntity.RUN -> {
                    // crossfade: the loop fades in while the end of the run-up (at speed) fades out; a motor seen
                    // already running starts straight on the loop
                    if (was != MotorDriveEndBlockEntity.START) st.pitch = be.playPitch(be.getSpeed());
                    fade(st.start);
                    for (int i = 0; i < 2; i++) {
                        if (w[i] >= MIN_WEIGHT) st.loop[i] = play(be, "motor." + set(be, i) + ".run_loop", at, true, st.pitch, gain * w[i]);
                    }
                }
                case MotorDriveEndBlockEntity.STOP -> {
                    fade(st.start);
                    fade(st.loop);
                    if (was == MotorDriveEndBlockEntity.START || was == MotorDriveEndBlockEntity.RUN) {
                        int t = ModSounds.MOTOR_STOP_S[Math.min(i0, ModSounds.MOTOR_STOP_S.length - 1)];
                        for (int i = 0; i < 2; i++) {
                            if (w[i] >= MIN_WEIGHT) st.stop[i] = play(be, "motor." + set(be, i) + ".stop_" + t, at, false, be.rampPitch(), gain * w[i]);
                        }
                    }
                }
                default -> {
                    // OFF or PRE: the run-down plays to its end
                    fade(st.start);
                    fade(st.loop);
                    PLAYING.remove(pos);
                    return;
                }
            }
        }
        if (phase == MotorDriveEndBlockEntity.RUN) {
            float target = be.stalled() ? 0.5f : be.playPitch(be.getSpeed());
            st.pitch += Math.max(-PITCH_RAMP, Math.min(PITCH_RAMP, target - st.pitch));
            var sm = Minecraft.getInstance().getSoundManager();
            for (int i = 0; i < 2; i++) {
                LoopSound l = st.loop[i];
                if (w[i] < MIN_WEIGHT) {
                    if (l != null) { l.fadeOut(); st.loop[i] = null; }
                    continue;
                }
                // a set turned on with the slider while running fades straight in
                if (l == null || !LoopSound.playing(l)) st.loop[i] = l = play(be, "motor." + set(be, i) + ".run_loop", at, true, st.pitch, gain * w[i]);
                if (l != null) {
                    l.setPitch(st.pitch);
                    l.setGain(gain * w[i]);
                }
            }
        } else {
            for (LoopSound[] a : new LoopSound[][]{st.start, st.stop}) {
                for (int i = 0; i < 2; i++) if (a[i] != null) a[i].setGain(gain * w[i]);
            }
        }
    }

    /** The drive end is gone (broken, unloaded): everything fades out. */
    static void stop(BlockPos pos, boolean ignored) {
        State st = PLAYING.remove(pos);
        if (st == null) return;
        fade(st.start);
        fade(st.loop);
        fade(st.stop);
    }
}
