package com.jambonbeurre78.mdg.client;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Engine sound with a volume fade (0.5 s by default). Used for the loops (looping = true)
 * and for the one-shots (start, ramps, shutdown) so they can be cut cleanly.
 */
public class LoopSound extends AbstractTickableSoundInstance {
    private final float maxVolume;
    private final float step;
    private float level;
    private float target;
    /** Extra gain (silencers on the exhaust line), changes smoothly. */
    private float gain = 1.0f;
    private float gainTarget = 1.0f;
    /** Game time of the last tick the sound engine gave this sound (see {@link #playing}). */
    private long lastTick = Long.MIN_VALUE;
    /** The block this sound belongs to (loops only) and the level it was started in: it stops by itself when they are gone. */
    private final net.minecraft.core.BlockPos block;
    private final net.minecraft.world.level.Level startLevel;
    private final String key;
    /** The loops playing now, one per level, event and block: a second one for the same machine (a restart after a reload, a
     * moving sub-level that kept the old instance alive) takes over and stops the first. Client thread only. */
    private static final LoopRegistry<LoopSound> LOOPS = new LoopRegistry<>(LoopSound::stop);
    /** Ticks without a sign of life from the owner before a loop stops (see {@link #keepAlive()}). */
    private static final int HEARTBEAT_TIMEOUT = 10;
    private long beat = Long.MIN_VALUE;
    @org.jetbrains.annotations.Nullable private net.minecraft.world.level.block.entity.BlockEntity owner;

    public LoopSound(SoundEvent event, Vec3 pos, float maxVolume, boolean loop, boolean fadeIn) {
        super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.x = pos.x;
        this.y = pos.y;
        this.z = pos.z;
        this.looping = loop;
        this.delay = 0;
        this.attenuation = SoundInstance.Attenuation.LINEAR;
        this.relative = false;
        this.maxVolume = maxVolume;
        this.step = 1.0f / 10.0f;
        this.level = fadeIn ? 0.0f : 1.0f;
        this.target = 1.0f;
        this.volume = Math.max(0.001f, level * maxVolume * muffle());
        this.startLevel = net.minecraft.client.Minecraft.getInstance().level;
        this.block = net.minecraft.core.BlockPos.containing(pos);
        if (loop && startLevel != null) {
            this.key = startLevel.dimension().location() + "|" + event.getLocation() + "|" + block.asLong();
            LOOPS.register(key, this);
            beat = startLevel.getGameTime();
        } else {
            this.key = null;
        }
    }

    /** A looping sound outlives its machine when the block entity is dropped without a stop (a sub-level that unloads, a
     * level change): it stops when the level changed, or the chunk is gone. */
    private boolean orphan() {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != startLevel || startLevel == null) return true;
        return !startLevel.hasChunkAt(block);
    }


    private boolean ownerGone() {
        long t = now();
        boolean removed = false, sameInstance = true;
        if (owner != null) {
            removed = owner.isRemoved();
            sameInstance = owner.getLevel() == startLevel;
            if (!removed && sameInstance && t % 10 == 0 && startLevel.hasChunkAt(owner.getBlockPos()))
                sameInstance = startLevel.getBlockEntity(owner.getBlockPos()) == owner;
        }
        return LoopRegistry.shouldStop(removed, net.minecraft.client.Minecraft.getInstance().level == startLevel, sameInstance,
                t, beat, HEARTBEAT_TIMEOUT);
    }

    /** Ear defenders on the local player's head muffle every machine sound of the mod; the client option
     * soundVolume (key M: 100 %, 20 %, muted) applies live to the sounds already playing. */
    private static float muffle() {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        float v = (float) com.jambonbeurre78.mdg.Config.SOUND_VOLUME.get().doubleValue();
        return v * (com.jambonbeurre78.mdg.item.EarDefendersItem.worn(p) ? com.jambonbeurre78.mdg.item.EarDefendersItem.MUFFLE : 1.0f);
    }

    /** Pitch of the machines that reuse the sounds of another one (marine engine, community engines, portable genset). */
    public void setPitch(float pitch) { this.pitch = pitch; }

    public void fadeOut() { target = 0.0f; }

    public void setGain(float g) {
        gainTarget = g;
    }

    /** Gain from the first tick on (sounds just created). */
    public void setGainNow(float g) {
        gain = gainTarget = g;
        volume = Math.max(0.001f, level * maxVolume * gain * muffle());
    }

    public boolean fadingOut() { return target == 0.0f; }

    public void stopNow() {
        stop();
        if (key != null) LOOPS.unregister(key, this);
    }

    /** Ties the loop to its block entity: it stops by itself when that one is removed, replaced or in another level. */
    public LoopSound bind(@org.jetbrains.annotations.Nullable net.minecraft.world.level.block.entity.BlockEntity be) {
        this.owner = be;
        return this;
    }

    /** Called by the owner every client tick it is alive: a loop whose owner stops ticking (sub-level that unloaded) stops. */
    public void keepAlive() { beat = now(); }

    /** Stops every loop (level unload, disconnect). */
    public static void stopAllLoops() { LOOPS.clear(); }

    /**
     * Whether a sound handed to the sound manager is still playing. The sound engine only knows the instance it was
     * given, and some mods hand it a wrapper instead (Sable / Create Aeronautics wraps every sound that starts on a
     * moving sub-level), so asked about our instance it answers no and the loops restarted every tick (stacked,
     * stuck in their fade-in). A wrapper still ticks the sound it carries: a sound ticked in the last game ticks
     * and not stopped is playing too.
     */
    public static boolean playing(@org.jetbrains.annotations.Nullable SoundInstance s) {
        if (s == null) return false;
        if (s instanceof LoopSound l) l.keepAlive();
        if (net.minecraft.client.Minecraft.getInstance().getSoundManager().isActive(s)) return true;
        return s instanceof LoopSound l && !l.isStopped() && now() - l.lastTick <= 2;
    }

    private static long now() {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level == null ? 0 : level.getGameTime();
    }

    @Override
    public void tick() {
        lastTick = now();
        if (key != null && (lastTick % 10 == 0 && orphan() || ownerGone())) {
            stopNow();
            return;
        }
        if (level < target) level = Math.min(target, level + step);
        else if (level > target) level = Math.max(target, level - step);
        gain += (gainTarget - gain) * 0.1f;
        volume = Math.max(0.001f, level * maxVolume * gain * muffle());
        if (target == 0.0f && level <= 0.0f) stopNow();
    }

    @Override
    public boolean canStartSilent() { return true; }
}
