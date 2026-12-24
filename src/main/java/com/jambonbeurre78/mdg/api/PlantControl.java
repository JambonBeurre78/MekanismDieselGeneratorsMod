package com.jambonbeurre78.mdg.api;

import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * For automation mods: a PLC that watches a machine of this mod (any of its blocks) keeps it "supervised", which runs it
 * better: process units (refinery, W50 auxiliaries...) work 40 % faster, engines burn their fuel 40 % better (capped at
 * 95 % efficiency). The PLC renews it every scan; it lapses a few seconds after the PLC stops. Called by reflection.
 */
public final class PlantControl {
    private PlantControl() {}

    public static final double BONUS = 1.4;

    /** Supervises the machine the block at pos belongs to for the given ticks; false if it is no machine of this mod. */
    public static boolean supervise(Level level, BlockPos pos, int ticks) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof FormedPartBlock fp)) {
            // one-block machines (fuel machines, shaft pumps), data pack engines, the TDI: supervised too, for their commands
            var f = MachineInfo.Others.fuel(level, pos, st);
            if (f != null) { f.remote.supervise(level, ticks); return true; }
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.lights.LightBlock) {
                com.jambonbeurre78.mdg.lights.LightBlock.supervise(level, pos, ticks);
                return true;
            }
            var c = MachineInfo.Others.community(level, pos);
            if (c != null) { c.supervise(ticks); return true; }
            return net.neoforged.fml.ModList.get().isLoaded("create") && MachineInfo.CreateParts.supervise(level, pos, ticks);
        }
        var g = fp.controller(level, st, pos);
        if (g != null) { g.supervise(ticks); return true; }
        var p = fp.processController(level, st, pos);
        if (p != null) { p.supervise(ticks); return true; }
        return false;
    }

    /** Whether the machine the block at pos belongs to is supervised now. */
    public static boolean supervised(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof FormedPartBlock fp)) {
            var f = MachineInfo.Others.fuel(level, pos, st);
            if (f != null) return f.remote.supervised(level);
            var l = MachineInfo.Others.light(level, pos, st);
            if (l != null) return l.remote.supervised(level);
            var c = MachineInfo.Others.community(level, pos);
            if (c != null) return c.supervised();
            return net.neoforged.fml.ModList.get().isLoaded("create") && MachineInfo.CreateParts.supervised(level, pos);
        }
        var g = fp.controller(level, st, pos);
        if (g != null) return g.supervised();
        var p = fp.processController(level, st, pos);
        return p != null && p.supervised();
    }
}
