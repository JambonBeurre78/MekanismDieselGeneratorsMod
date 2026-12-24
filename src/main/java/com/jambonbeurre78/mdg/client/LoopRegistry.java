package com.jambonbeurre78.mdg.client;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The live loops, one per key (level, event, block). Starting a second one for a key stops the first; the whole registry is
 * emptied when the level unloads or the player disconnects. Plain Java (no client classes) so it can be tested anywhere.
 */
public final class LoopRegistry<T> {
    private final Map<String, T> live = new HashMap<>();
    private final Consumer<T> stopper;

    public LoopRegistry(Consumer<T> stopper) { this.stopper = stopper; }

    /** Registers {@code loop} for {@code key}; the loop it replaces is stopped. */
    public void register(String key, T loop) {
        T old = live.put(key, loop);
        if (old != null && old != loop) stopper.accept(old);
    }

    public void unregister(String key, T loop) { live.remove(key, loop); }

    public int size() { return live.size(); }

    /** Stops every loop (level unload, disconnect). */
    public void clear() {
        for (T t : new java.util.ArrayList<>(live.values())) stopper.accept(t);
        live.clear();
    }

    /**
     * Whether a loop must stop by itself: its owner was removed, it lives in another level than the client's, the block
     * entity at its position is another instance (reload, sub-level copy), or its owner has not kept it alive for
     * {@code timeout} ticks (a block entity that stops ticking without being removed, e.g. on an unloaded sub-level).
     */
    public static boolean shouldStop(boolean ownerRemoved, boolean sameLevel, boolean sameInstance, long now, long lastBeat, long timeout) {
        return ownerRemoved || !sameLevel || !sameInstance || now - lastBeat > timeout;
    }
}
