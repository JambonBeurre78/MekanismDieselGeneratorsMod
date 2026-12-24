package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.client.LoopSound;
import com.jambonbeurre78.mdg.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** Hum of a spinning W22 generator: the motors' loop (set B), pitch with the shaft speed, louder under load. */
final class SmallGeneratorSoundClient {
    private SmallGeneratorSoundClient() {}

    private static final Map<BlockPos, LoopSound> PLAYING = new HashMap<>();

    static void tick(SmallGeneratorBlockEntity be) {
        BlockPos pos = be.getBlockPos();
        float rpm = Math.abs(be.getSpeed());
        LoopSound s = PLAYING.get(pos);
        if (rpm < 8 || be.isRemoved()) {
            if (s != null) {
                s.fadeOut();
                PLAYING.remove(pos);
            }
            return;
        }
        var sm = Minecraft.getInstance().getSoundManager();
        float size = new float[]{1.6f, 1.4f, 1.25f}[be.size() - 1];
        float pitch = Math.max(0.5f, Math.min(2.0f, (0.35f + 0.65f * Math.min(256f, rpm) / 256f) * size));
        float gain = (be.loaded() ? 0.55f : 0.3f) * new float[]{0.4f, 0.5f, 0.6f}[be.size() - 1];
        if (s == null || !LoopSound.playing(s)) {
            SoundEvent ev = ModSounds.get("motor.bundle.run_loop");
            if (ev == null) return;
            s = new LoopSound(ev, Vec3.atCenterOf(pos), 1.0f, true, true);
            s.bind(be).setGainNow(gain);
            sm.play(s);
            PLAYING.put(pos.immutable(), s);
        }
        s.setPitch(pitch);
        s.setGain(gain);
    }

    static void stop(BlockPos pos) {
        LoopSound s = PLAYING.remove(pos);
        if (s != null) s.fadeOut();
    }
}
