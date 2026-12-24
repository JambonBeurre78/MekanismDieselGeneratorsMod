package com.jambonbeurre78.mdg.conn;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.level.ChunkDataEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Worlds of 1.5.0: a pipe / cable / tube kept its connections in its block state (properties down..east, core). Reading the
 * chunk, the game drops the properties a block no longer has (the state codec reads the known ones and ignores the rest), so
 * they are read here first, from the chunk's raw data (ChunkDataEvent.Load comes after the sections are read but before any
 * block entity is made from its tag: the tags of the event's data are the very ones the chunk loads its block entities from):
 * each such cell's connections go into its block entity tag ("Conn"), as if 1.5.1 had saved them. Exact, sides set apart by
 * hand or by a structure included; no data fixer. A cell whose block entity tag is missing takes its connections from its
 * neighbours at its first tick (ConnectedBlockEntity).
 */
public final class LegacyConnFix {
    private LegacyConnFix() {}

    public static void onChunkLoad(ChunkDataEvent.Load event) {
        CompoundTag data = event.getData();
        if (data == null) return;
        int fixed = fix(data, event.getChunk().getPos());
        if (fixed > 0) MDG.LOGGER.debug("chunk {}: connections of {} pipes / cables / tubes of 1.5.0 kept", event.getChunk().getPos(), fixed);
    }

    /** Writes the 1.5.0 connections of the chunk's pipes / cables / tubes into their block entity tags; returns how many. */
    public static int fix(CompoundTag data, ChunkPos cp) {
        if (!data.contains("sections", Tag.TAG_LIST)) return 0;
        Map<Long, Integer> found = null;
        for (Tag t : data.getList("sections", Tag.TAG_COMPOUND)) {
            CompoundTag sec = (CompoundTag) t;
            if (!sec.contains("block_states", Tag.TAG_COMPOUND)) continue;
            CompoundTag bs = sec.getCompound("block_states");
            ListTag pal = bs.getList("palette", Tag.TAG_COMPOUND);
            if (pal.isEmpty()) continue;
            int[] conn = null;
            for (int i = 0; i < pal.size(); i++) {
                CompoundTag e = pal.getCompound(i);
                if (!e.getString("Name").startsWith(MDG.MODID + ":") || !e.getCompound("Properties").contains("north")) continue;
                int c = Conn.fromLegacy(e);
                if (c < 0) continue;
                if (conn == null) { conn = new int[pal.size()]; java.util.Arrays.fill(conn, -1); }
                conn[i] = c;
            }
            if (conn == null) continue;
            if (found == null) found = new HashMap<>();
            int sy = sec.getByte("Y");
            long[] cells = bs.getLongArray("data");
            int bits = pal.size() <= 1 ? 0 : Math.max(4, Mth.ceillog2(pal.size()));
            int perLong = bits == 0 ? 0 : 64 / bits;
            long mask = (1L << Math.max(bits, 1)) - 1;
            for (int idx = 0; idx < 4096; idx++) {
                int v;
                if (bits == 0) v = 0;
                else {
                    int cell = idx / perLong;
                    if (cell >= cells.length) break;
                    v = (int) (cells[cell] >> (idx - cell * perLong) * bits & mask);
                }
                if (v >= conn.length || conn[v] < 0) continue;
                int x = idx & 15, z = idx >> 4 & 15, y = idx >> 8;
                found.put(BlockPos.asLong(cp.getMinBlockX() + x, sy * 16 + y, cp.getMinBlockZ() + z), conn[v]);
            }
        }
        if (found == null || found.isEmpty()) return 0;
        if (!data.contains("block_entities", Tag.TAG_LIST)) return 0;
        int fixed = 0;
        for (Tag t : data.getList("block_entities", Tag.TAG_COMPOUND)) {
            CompoundTag be = (CompoundTag) t;
            Integer c = found.get(BlockPos.asLong(be.getInt("x"), be.getInt("y"), be.getInt("z")));
            if (c == null || be.contains("Conn")) continue;
            be.putInt("Conn", c);
            fixed++;
        }
        return fixed;
    }
}
