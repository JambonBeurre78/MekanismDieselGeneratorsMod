package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.compat.gt.GtEnergy;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * An HV transformer. FE side: a buffer (two ticks of the rating) behind an IEnergyStorage on every face of the terminal
 * block: the step-up takes pushes (and drains neighbours that let themselves be extracted), the step-down pushes into the
 * neighbours (FE, or GregTech EU through GtEnergy) and can be drained by those that pull. HV side: the bushings, which are
 * connectors of the wires; the HtFE trade happens in HvLines.balance. Each way loses 1 - efficiency.
 */
public class HvTransformerBlockEntity extends BlockEntity {
    private int energy;
    private boolean enabled = true;
    private final List<BlockPos> bushings = new ArrayList<>();
    int group = -1;
    private boolean registered;
    /** HtFE moved on the wires last tick, FE of the buffer in and out last tick. */
    double moved;
    private int inTick, outTick, lastIn, lastOut, rotate;

    public HvTransformerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.HV_TRANSFORMER.get(), pos, state);
    }

    public boolean stepUp() { return ((HvTransformerBlock) getBlockState().getBlock()).stepUp; }

    public int rating() {
        return ((HvTransformerBlock) getBlockState().getBlock()).large ? Config.HV_LARGE_RATING.get() : Config.HV_SMALL_RATING.get();
    }

    private int capacity() { return rating() * 2; }

    private static double eff() { return Config.HV_EFFICIENCY.get(); }

    public boolean enabled() { return enabled; }

    public void setEnabled(boolean e) {
        enabled = e;
        setChanged();
    }

    public int stored() { return energy; }

    /** Game tests: fills the FE buffer. */
    public void setStored(int fe) {
        energy = Math.max(0, Math.min(capacity(), fe));
        setChanged();
    }

    public List<BlockPos> bushings() { return bushings; }

    public int lastIn() { return lastIn; }

    public int lastOut() { return lastOut; }

    /** HtFE moved on the wires last tick (FE/t). */
    public double flow() { return moved; }

    public void setBushings(List<BlockPos> list) {
        bushings.clear();
        for (BlockPos p : list) bushings.add(p.immutable());
        setChanged();
        if (level instanceof ServerLevel sl) HvLines.get(sl).register(this);
    }

    /** Network number of its bushings, -1 without a wire. */
    public int network() {
        return level instanceof ServerLevel sl ? HvLines.get(sl).group(this) : -1;
    }

    /** Number of bushings with at least one wire. */
    public int wired() {
        int n = 0;
        if (level instanceof ServerLevel sl) {
            HvLines h = HvLines.get(sl);
            for (BlockPos b : bushings) if (h.degree(b) > 0) n++;
        }
        return n;
    }

    /** Other transformers on the same network (loaded ones, not this one). */
    public int peers() {
        if (!(level instanceof ServerLevel sl) || group < 0) return 0;
        int n = 0;
        for (HvTransformerBlockEntity t : HvLines.get(sl).transformers()) if (t != this && t.group == group) n++;
        return n;
    }

    // ------------------------------------------------------------------------------------------- HtFE trade
    double offer() { return Math.min(rating(), energy) * eff(); }

    double take(double ht) {
        int fe = (int) Math.min(energy, Math.floor(ht / eff() + 1e-6));
        energy -= fe;
        moved = fe * eff();
        setChanged();
        return moved;
    }

    double want() { return Math.min(rating(), capacity() - energy) / eff(); }

    void give(double ht) {
        int fe = (int) Math.min(capacity() - energy, Math.floor(ht * eff() + 1e-6));
        energy += fe;
        moved = ht;
        setChanged();
    }

    // ----------------------------------------------------------------------------------------------- FE side
    public final IEnergyStorage port = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int max, boolean simulate) {
            if (!stepUp() || !enabled) return 0;
            int r = Math.min(max, Math.min(rating() - inTick, capacity() - energy));
            if (r <= 0) return 0;
            if (!simulate) {
                energy += r;
                inTick += r;
                setChanged();
            }
            return r;
        }

        @Override
        public int extractEnergy(int max, boolean simulate) {
            if (stepUp()) return 0;
            int r = Math.min(max, Math.min(energy, rating() - outTick));
            if (r <= 0) return 0;
            if (!simulate) {
                energy -= r;
                outTick += r;
                setChanged();
            }
            return r;
        }

        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return capacity(); }
        @Override public boolean canExtract() { return !stepUp(); }
        @Override public boolean canReceive() { return stepUp() && enabled; }
    };

    void tick() {
        if (level instanceof ServerLevel sl && !registered) {
            HvLines.get(sl).register(this);
            registered = true;
        }
        lastIn = inTick;
        lastOut = outTick;
        inTick = outTick = 0;
        if (!enabled || level == null) return;
        Direction[] dirs = Direction.values();
        rotate = (rotate + 1) % 6;
        if (stepUp()) {
            for (int i = 0; i < 6 && energy < capacity() && inTick < rating(); i++) {
                Direction d = dirs[(i + rotate) % 6];
                BlockPos np = worldPosition.relative(d);
                if (!level.hasChunkAt(np)) continue;
                IEnergyStorage src = level.getCapability(Capabilities.EnergyStorage.BLOCK, np, d.getOpposite());
                if (src == null || !src.canExtract()) continue;
                int want = Math.min(rating() - inTick, capacity() - energy);
                int got = src.extractEnergy(want, true);
                if (got <= 0) continue;
                got = src.extractEnergy(Math.min(got, want), false);
                energy += got;
                inTick += got;
                setChanged();
            }
        } else {
            for (int i = 0; i < 6 && energy > 0 && outTick < rating(); i++) {
                Direction d = dirs[(i + rotate) % 6];
                BlockPos np = worldPosition.relative(d);
                if (!level.hasChunkAt(np)) continue;
                IEnergyStorage dst = GtEnergy.target(level, np, d.getOpposite());
                if (dst == null || !dst.canReceive()) continue;
                int sent = dst.receiveEnergy(Math.min(energy, rating() - outTick), false);
                if (sent <= 0) continue;
                energy -= sent;
                outTick += sent;
                setChanged();
            }
        }
    }

    // ---------------------------------------------------------------------------------------------- bushings
    /** Looks for the free top bushings round the terminal (the transformer of a kit lists its own); returns the message. */
    public Component rescan() {
        if (!(level instanceof ServerLevel sl)) return Component.empty();
        HvLines h = HvLines.get(sl);
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-9, -1, -9), worldPosition.offset(9, 12, 9))) {
            if (!level.hasChunkAt(p)) continue;
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof HvConnectorBlock) || s.getValue(HvConnectorBlock.KIND) != HvConnectorBlock.Kind.BUSHING_TOP) continue;
            boolean taken = false;
            for (HvTransformerBlockEntity t : h.transformers()) if (t != this && t.bushings.contains(p)) taken = true;
            if (!taken) found.add(p.immutable());
        }
        setBushings(found);
        return Component.translatable("message.mekanismdieselgenerators.hv_transformer.rescan", found.size());
    }

    public Component status() {
        return Component.translatable("message.mekanismdieselgenerators.hv_transformer." + (stepUp() ? "up" : "down"),
                String.format("%,d", Math.round(moved)), String.format("%,d", rating()), wired(), bushings.size());
    }

    /** The signals of MachineInfo / the peripherals. */
    public void signals(Map<String, Double> m) {
        m.put("STEP_UP", stepUp() ? 1.0 : 0.0);
        m.put("ENABLED", enabled ? 1.0 : 0.0);
        m.put("RATING", (double) rating());
        m.put("FLOW", moved);
        m.put("LOAD", 100.0 * moved / Math.max(1, rating()));
        m.put("FE_IN", (double) lastIn);
        m.put("FE_OUT", (double) lastOut);
        m.put("ENERGY", 100.0 * energy / Math.max(1, capacity()));
        m.put("BUSHINGS", (double) bushings.size());
        m.put("WIRED", (double) wired());
        m.put("NETWORK", (double) network());
        m.put("PEERS", (double) peers());
    }

    // ------------------------------------------------------------------------------------------ registration
    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) HvLines.get(sl).register(this);
        registered = true;
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl) HvLines.get(sl).unregister(this);
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        if (level instanceof ServerLevel sl) HvLines.get(sl).unregister(this);
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("Energy", energy);
        tag.putBoolean("Enabled", enabled);
        long[] b = new long[bushings.size()];
        for (int i = 0; i < b.length; i++) b[i] = bushings.get(i).asLong();
        tag.putLongArray("Bushings", b);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        energy = tag.getInt("Energy");
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        bushings.clear();
        for (long l : tag.getLongArray("Bushings")) bushings.add(BlockPos.of(l));
    }
}
