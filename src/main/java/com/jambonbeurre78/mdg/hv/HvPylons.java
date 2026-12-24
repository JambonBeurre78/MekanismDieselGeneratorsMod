package com.jambonbeurre78.mdg.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The pylons and transformer yards of a level (template, origin, heading), registered when a kit, a command or the world
 * generation places them, so that the HV wire can string a whole pylon from a click on any of its blocks. The connectors
 * are not stored: they come from the template, so a broken connector simply is not there any more.
 */
public final class HvPylons extends SavedData {
    private static final String NAME = "mdg_hv_pylons";

    public record Pylon(String template, BlockPos origin, Direction heading) {
        public boolean transformer() { return template.equals(HvTemplate.STEP_UP) || template.equals(HvTemplate.STEP_DOWN); }
    }

    private final Map<BlockPos, Pylon> byOrigin = new HashMap<>();
    private final Map<Long, List<Pylon>> byChunk = new HashMap<>();

    public static HvPylons get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(HvPylons::new, HvPylons::load), NAME).ready(level);
    }

    public int count() { return byOrigin.size(); }

    public void register(ServerLevel level, String template, BlockPos origin, Direction heading) {
        if (byOrigin.containsKey(origin)) return;
        HvTemplate t = HvTemplate.get(level, template);
        if (t == null) return;
        Pylon p = new Pylon(template, origin.immutable(), heading);
        byOrigin.put(p.origin(), p);
        BoundingBox box = t.bounds(origin, HvTemplate.turn(heading));
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) byChunk.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> new ArrayList<>()).add(p);
        setDirty();
    }

    /** The pylon or yard that has a block at pos (the box of its template, foundation and connectors included), or null. */
    @Nullable
    public Pylon at(ServerLevel level, BlockPos pos) {
        List<Pylon> l = byChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (l == null) return null;
        Pylon best = null;
        for (Pylon p : l) {
            HvTemplate t = HvTemplate.get(level, p.template());
            if (t == null || !t.bounds(p.origin(), HvTemplate.turn(p.heading())).isInside(pos)) continue;
            if (level.getBlockState(pos).isAir()) continue;
            if (best == null || p.origin().distSqr(pos) < best.origin().distSqr(pos)) best = p;
        }
        return best;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Pylon p : byOrigin.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("T", p.template());
            c.putLong("O", p.origin().asLong());
            c.putInt("H", p.heading().get3DDataValue());
            l.add(c);
        }
        tag.put("Pylons", l);
        return tag;
    }

    private static HvPylons load(CompoundTag tag, HolderLookup.Provider reg) {
        HvPylons h = new HvPylons();
        h.pending.addAll(tag.getList("Pylons", Tag.TAG_COMPOUND).stream().map(t -> (CompoundTag) t).toList());
        return h;
    }

    // the boxes need the templates (a level): the saved entries are indexed on the first use
    private final List<CompoundTag> pending = new ArrayList<>();

    /** Indexes what was loaded from disk; call with the level before using the registry. */
    public HvPylons ready(ServerLevel level) {
        if (!pending.isEmpty()) {
            List<CompoundTag> l = new ArrayList<>(pending);
            pending.clear();
            for (CompoundTag c : l) register(level, c.getString("T"), BlockPos.of(c.getLong("O")), Direction.from3DDataValue(c.getInt("H")));
        }
        return this;
    }
}
