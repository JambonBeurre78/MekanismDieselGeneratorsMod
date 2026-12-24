package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.List;

/**
 * W22-format generator: an induction machine driven by the Create shaft. While its output is used it loads the shaft
 * with its rated torque (64 / 128 / 256 SU per rpm: 16 384 / 32 768 / 65 536 SU at 256 rpm) and turns that into FE
 * at its efficiency (FE = SU x efficiency / suPerFe, the motors' rate the other way round); with nothing to feed it
 * only spins against its losses. FE goes out through every face but the shaft (body cells included).
 */
public class SmallGeneratorBlockEntity extends KineticBlockEntity {
    private static final int[] RATED_SU = {16384, 32768, 65536};
    private static final double[] EFFICIENCY = {0.896, 0.914, 0.926};
    /** Share of the rated torque that spins it with no load (fan, bearings). */
    private static final float IDLE = 0.03f;

    private int stored, producing, checkTimer;
    private boolean loaded = true;

    public final IEnergyStorage energy = new IEnergyStorage() {
        @Override public int receiveEnergy(int max, boolean sim) { return 0; }

        @Override
        public int extractEnergy(int max, boolean sim) {
            int r = Math.max(0, Math.min(max, stored));
            if (!sim && r > 0) {
                stored -= r;
                setChanged();
            }
            return r;
        }

        @Override public int getEnergyStored() { return stored; }
        @Override public int getMaxEnergyStored() { return capacity(); }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return false; }
    };

    public SmallGeneratorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public int size() {
        return getBlockState().getBlock() instanceof SmallGeneratorBlock b ? b.length : 1;
    }

    private static double suPerFe() { return Config.MOTOR_SU_PER_FE.get(); }

    /** Rated torque, SU per rpm. */
    private float impact() { return RATED_SU[size() - 1] / 256f; }

    /** FE/t at the rated torque and 256 rpm. */
    public int ratedFe() { return (int) Math.round(RATED_SU[size() - 1] * EFFICIENCY[size() - 1] / suPerFe()); }

    private int capacity() { return ratedFe() * 20; }

    @Override
    public float calculateStressApplied() {
        float s = impact() * (loaded ? 1 : IDLE);
        lastStressApplied = s;
        return s;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) return;
        if (level.isClientSide) {
            SmallGeneratorSoundClient.tick(this);
            return;
        }
        // it generates from the torque it takes, at the speed the network gives it (nothing if overstressed)
        float rpm = Math.abs(getSpeed());
        double fe = calculateStressApplied() * rpm * EFFICIENCY[size() - 1] / suPerFe();
        producing = (int) Math.round(loaded ? fe : 0);
        stored = Math.min(capacity(), stored + producing);
        push();
        // once a second: loaded while what it makes is used (not more often: each change walks the network)
        if (++checkTimer >= 20) {
            checkTimer = 0;
            boolean want = stored < capacity() * 0.9;
            if (want != loaded) {
                loaded = want;
                if (hasNetwork() && getOrCreateNetwork().members.containsKey(this)) getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
                sendData();
            }
        }
    }

    /** FE into the neighbours, through every face but the shaft (and the body cells' faces). */
    private void push() {
        if (stored <= 0 || level == null) return;
        Direction facing = getBlockState().getValue(SmallGeneratorBlock.FACING);
        for (int k = 0; k < size() && stored > 0; k++) {
            BlockPos cell = SmallMotorBlock.cell(worldPosition, facing, k);
            for (Direction d : Direction.values()) {
                if (stored <= 0) return;
                if (k == 0 && d == facing) continue;
                BlockPos n = cell.relative(d);
                if (k + 1 < size() && n.equals(SmallMotorBlock.cell(worldPosition, facing, k + 1))) continue;
                if (k > 0 && n.equals(SmallMotorBlock.cell(worldPosition, facing, k - 1))) continue;
                if (!level.hasChunkAt(n)) continue;
                IEnergyStorage t = com.jambonbeurre78.mdg.compat.gt.GtEnergy.target(level, n, d.getOpposite());
                if (t != null && t.canReceive()) stored -= t.receiveEnergy(stored, false);
            }
        }
    }

    public boolean loaded() { return loaded; }

    @Override
    public void invalidate() {
        super.invalidate();
        if (level != null && level.isClientSide) SmallGeneratorSoundClient.stop(worldPosition);
    }

    /** Client: the chunk goes away without the block entity being removed: stop the sound. */
    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && level.isClientSide) {
            SmallGeneratorSoundClient.stop(worldPosition);
        }
    }

    public int producing() { return producing; }

    public int stored() { return stored; }

    public Component status() {
        return Component.translatable("message.mekanismdieselgenerators.small_generator.status",
                Math.round(Math.abs(getSpeed())), producing, ratedFe(), Math.round(calculateStressApplied() * Math.abs(getSpeed())));
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.literal("    ").append(status()));
        super.addToGoggleTooltip(tooltip, sneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", stored);
        tag.putInt("Producing", producing);
        tag.putBoolean("Loaded", loaded);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        stored = tag.getInt("Energy");
        producing = tag.getInt("Producing");
        loaded = !tag.contains("Loaded") || tag.getBoolean("Loaded");
    }

    /** The energy of the generator whose shaft end is at pos (body cells reach it through this). */
    public static IEnergyStorage energyOf(BlockEntity be) {
        return be instanceof SmallGeneratorBlockEntity g ? g.energy : null;
    }
}
