package com.jambonbeurre78.mdg.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

/**
 * Remote control of a one-block machine (fuel machines, shaft pumps, compressor): a PLC or a computer that watches it keeps
 * it supervised; while supervised, its RUN command can stop it. Without supervision the machine runs on its own.
 */
public final class Remote {
    private long until;
    private boolean stop;

    public void supervise(Level level, int ticks) {
        if (level != null) until = level.getGameTime() + ticks;
    }

    public boolean supervised(Level level) {
        return level != null && level.getGameTime() < until;
    }

    public boolean run() { return !stop; }

    public void setRun(boolean run) { stop = !run; }

    /** Stopped by its supervisor. */
    public boolean stopped(Level level) {
        return stop && supervised(level);
    }

    public void save(CompoundTag tag) {
        tag.putBoolean("RemoteStop", stop);
    }

    public void load(CompoundTag tag) {
        stop = tag.getBoolean("RemoteStop");
    }
}
