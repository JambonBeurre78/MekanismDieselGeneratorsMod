package com.jambonbeurre78.mdg.compat.gt;

import com.jambonbeurre78.mdg.MDG;
import java.lang.reflect.Method;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * GregTech CEu (and the packs built on it: TerraFirmaGreg, ...) speaks EU with a voltage and an amperage, and its cables
 * take no FE. Where an energy output of this mod (engine FE port, W22 generator, portable genset...) faces a GregTech
 * cable or machine, this pushes EU into it like a GregTech generator: at the highest GregTech voltage tier the energy
 * allows, never above what the block takes (no explosion), as many amps as fit, at GregTech's own FE / EU ratio
 * (euToFeRatio, 4 by default). By reflection: no dependency, only active when GregTech is loaded.
 */
public final class GtEnergy {
    private GtEnergy() {}

    private static final long[] V = {8, 32, 128, 512, 2048, 8192, 32768, 131072, 524288, 2097152, 8388608, 33554432, 134217728, 536870912};
    private static boolean tried;
    private static Method getContainer, accept, inputs, inV, inA, canInsert;
    private static long ratio = 4;

    private static boolean ready() {
        if (!tried) {
            tried = true;
            if (ModList.get().isLoaded("gtceu")) try {
                Class<?> h = Class.forName("com.gregtechceu.gtceu.api.capability.GTCapabilityHelper");
                getContainer = h.getMethod("getEnergyContainer", Level.class, BlockPos.class, Direction.class);
                Class<?> c = Class.forName("com.gregtechceu.gtceu.api.capability.IEnergyContainer");
                accept = c.getMethod("acceptEnergyFromNetwork", Direction.class, long.class, long.class);
                inputs = c.getMethod("inputsEnergy", Direction.class);
                inV = c.getMethod("getInputVoltage");
                inA = c.getMethod("getInputAmperage");
                canInsert = c.getMethod("getEnergyCanBeInserted");
                try {
                    Class<?> cfg = Class.forName("com.gregtechceu.gtceu.config.ConfigHolder");
                    Object inst = cfg.getField("INSTANCE").get(null);
                    Object compat = inst.getClass().getField("compat").get(inst);
                    Object energy = compat.getClass().getField("energy").get(compat);
                    ratio = Math.max(1, ((Number) energy.getClass().getField("euToFeRatio").get(energy)).longValue());
                } catch (ReflectiveOperationException | RuntimeException e) {
                    ratio = 4;
                }
                MDG.LOGGER.info("GregTech EU output on, {} FE = 1 EU", ratio);
            } catch (ReflectiveOperationException | RuntimeException e) {
                MDG.LOGGER.warn("GregTech energy compat not loaded", e);
                getContainer = null;
            }
        }
        return getContainer != null;
    }

    /**
     * The energy handler of the block at pos seen from `side` (its face toward us): its FE storage when it has one, else
     * a GregTech EU container dressed as an FE storage, else null.
     */
    @Nullable
    public static IEnergyStorage target(Level level, BlockPos pos, Direction side) {
        return target(level, pos, side, Long.MAX_VALUE);
    }

    /** As above, never above maxVoltage EU per amp in EU (a power cable: its tier). */
    @Nullable
    public static IEnergyStorage target(Level level, BlockPos pos, Direction side, long maxVoltage) {
        IEnergyStorage fe = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side);
        if (fe != null || !ready() || !level.hasChunkAt(pos)) return fe;
        try {
            Object c = getContainer.invoke(null, level, pos, side);
            if (c == null || !(Boolean) inputs.invoke(c, side)) return null;
            return new Eu(c, side, maxVoltage);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Whether the block at pos (loaded) has an FE handler or a GregTech energy container on that side. */
    public static boolean anyTarget(Level level, BlockPos pos, Direction side) {
        if (!level.hasChunkAt(pos)) return false;
        if (level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side) != null) return true;
        if (!ready()) return false;
        try {
            return getContainer.invoke(null, level, pos, side) != null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /** A GregTech container seen as FE: receiveEnergy pushes whole amps at a safe voltage. */
    private record Eu(Object c, Direction side, long maxV) implements IEnergyStorage {
        private long[] plan(int maxFe) throws ReflectiveOperationException {
            long eu = maxFe / ratio, max = Math.min(maxV, (Long) inV.invoke(c)), amps = (Long) inA.invoke(c);
            long v = 0;
            for (long t : V) if (t <= max && t <= eu) v = t;
            if (v == 0 || amps <= 0) return null;
            long n = Math.min(amps, eu / v);
            return n <= 0 ? null : new long[] {v, n};
        }

        @Override
        public int receiveEnergy(int maxFe, boolean simulate) {
            try {
                long[] p = plan(maxFe);
                if (p == null) return 0;
                if (simulate) {
                    long room = (Long) canInsert.invoke(c);
                    long eu = Math.min(p[0] * p[1], room <= 0 ? p[0] * p[1] : Math.max(p[0], room));
                    return (int) Math.min(maxFe, eu * ratio);
                }
                long used = (Long) accept.invoke(c, side, p[0], p[1]);
                return (int) Math.min(maxFe, used * p[0] * ratio);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return 0;
            }
        }

        @Override public int extractEnergy(int max, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return 0; }
        @Override public int getMaxEnergyStored() { return 0; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }
}
