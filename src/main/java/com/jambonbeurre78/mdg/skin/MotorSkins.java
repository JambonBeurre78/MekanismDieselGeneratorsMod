package com.jambonbeurre78.mdg.skin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;

/**
 * The colour of the large motors by position of their controller: a motor taken apart (the cells go back to
 * construction blocks, which have no skin) gets its colour back when it is formed again in the same place.
 */
public final class MotorSkins extends SavedData {
    private static final String NAME = "mdg_motor_skins";
    private final Map<Long, Integer> skins = new HashMap<>();

    public static MotorSkins get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(MotorSkins::new, MotorSkins::load), NAME);
    }

    public int get(BlockPos controller) {
        return skins.getOrDefault(controller.asLong(), 0);
    }

    public void set(BlockPos controller, int skin) {
        if (skin == 0 ? skins.remove(controller.asLong()) != null : !Integer.valueOf(skin).equals(skins.put(controller.asLong(), skin))) setDirty();
    }

    private static MotorSkins load(CompoundTag tag, HolderLookup.Provider lookup) {
        MotorSkins m = new MotorSkins();
        ListTag l = tag.getList("Skins", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) m.skins.put(l.getCompound(i).getLong("Pos"), l.getCompound(i).getInt("Skin"));
        return m;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        ListTag l = new ListTag();
        for (Map.Entry<Long, Integer> e : skins.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("Pos", e.getKey());
            c.putInt("Skin", e.getValue());
            l.add(c);
        }
        tag.put("Skins", l);
        return tag;
    }
}
