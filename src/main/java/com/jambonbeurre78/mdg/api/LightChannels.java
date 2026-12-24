package com.jambonbeurre78.mdg.api;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.lights.LightBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Wireless light channels, for automation mods (a PLC output switches every light of a channel) and for players. Each
 * dimension has its channels 1..{@link #MAX}, on or off, kept in its saved data; channel 0 = none (the light follows
 * redstone). A light on a channel follows it at once when it is loaded; lights in unloaded chunks are never loaded for
 * this, they read the channel when their chunk loads. Called by reflection: {@link #setChannel}, {@link #isOn}.
 */
@EventBusSubscriber(modid = MDG.MODID)
public final class LightChannels {
    private LightChannels() {}

    public static final int MAX = 64;
    private static final String NAME = MDG.MODID + "_light_channels";

    /** Switches a channel of the level's dimension; true when it changed. Server side only. */
    public static boolean setChannel(Level level, int channel, boolean on) {
        if (!(level instanceof ServerLevel sl) || channel < 1 || channel > MAX) return false;
        Data d = data(sl);
        if (d.on.get(channel) == on) return false;
        d.on.set(channel, on);
        d.setDirty();
        for (BlockPos p : new ArrayList<>(tracked(sl, channel))) {
            if (sl.isLoaded(p) && sl.getBlockEntity(p) instanceof LightBlockEntity be) be.refresh();
        }
        return true;
    }

    /** Whether a channel of the level's dimension is on (false on the client and for channel 0). */
    public static boolean isOn(Level level, int channel) {
        return level instanceof ServerLevel sl && channel >= 1 && channel <= MAX && data(sl).on.get(channel);
    }

    /** Number of loaded lights on a channel (for the tests and the automation screens). */
    public static int lights(Level level, int channel) {
        return level instanceof ServerLevel sl ? tracked(sl, channel).size() : 0;
    }

    // ------------------------------------------------------------ saved data: the channels that are on
    public static final class Data extends SavedData {
        final BitSet on = new BitSet(MAX + 1);

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            tag.putLongArray("On", on.toLongArray());
            return tag;
        }

        public static Data load(CompoundTag tag, HolderLookup.Provider reg) {
            Data d = new Data();
            d.on.or(BitSet.valueOf(tag.getLongArray("On")));
            return d;
        }

        public boolean isOn(int channel) { return on.get(channel); }
    }

    public static Data data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load), NAME);
    }

    // ------------------------------------------------------------ loaded lights per dimension and channel
    private static final Map<ResourceKey<Level>, Map<Integer, Set<BlockPos>>> LIGHTS = new HashMap<>();
    /** Lights that just loaded: they take the channel state on the next server tick (never while their chunk loads). */
    private static final Map<ResourceKey<Level>, Set<BlockPos>> PENDING = new HashMap<>();

    private static Set<BlockPos> tracked(ServerLevel level, int channel) {
        Map<Integer, Set<BlockPos>> m = LIGHTS.get(level.dimension());
        Set<BlockPos> s = m == null ? null : m.get(channel);
        return s == null ? Set.of() : s;
    }

    public static void track(Level level, BlockPos pos, int channel, boolean justLoaded) {
        if (!(level instanceof ServerLevel)) return;
        if (channel > 0) LIGHTS.computeIfAbsent(level.dimension(), k -> new HashMap<>()).computeIfAbsent(channel, k -> new HashSet<>()).add(pos.immutable());
        if (justLoaded) PENDING.computeIfAbsent(level.dimension(), k -> new HashSet<>()).add(pos.immutable());
    }

    public static void untrack(Level level, BlockPos pos, int channel) {
        if (!(level instanceof ServerLevel)) return;
        Map<Integer, Set<BlockPos>> m = LIGHTS.get(level.dimension());
        if (m == null) return;
        Set<BlockPos> s = m.get(channel);
        if (s != null && s.remove(pos) && s.isEmpty()) m.remove(channel);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) return;
        List<Map.Entry<ResourceKey<Level>, Set<BlockPos>>> todo = new ArrayList<>(PENDING.entrySet());
        PENDING.clear();
        for (var e : todo) {
            ServerLevel level = event.getServer().getLevel(e.getKey());
            if (level == null) continue;
            for (BlockPos p : e.getValue())
                if (level.isLoaded(p) && level.getBlockEntity(p) instanceof LightBlockEntity be) be.refresh();
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        LIGHTS.clear();
        PENDING.clear();
    }
}
