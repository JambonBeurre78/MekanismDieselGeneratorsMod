package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.List;

/**
 * Turns FE into Create rotation. The coupling asks the engine for what the shaft network uses (its
 * stress plus 10 %), so the engine load follows the Create machines; the stress capacity it gives is
 * the FE/t it actually got (averaged over half a second) times the configured SU per FE.
 */
public class ShaftCouplingBlockEntity extends GeneratingKineticBlockEntity {
    private static final int WINDOW = 10;
    /** Asked for with nothing on the shaft, so it keeps turning (and the engine idles). */
    private static final int MIN_FE = 16;

    private int takenThisTick;
    private int windowSum;
    private int windowTicks;
    /** FE/t over the last window: what the capacity is made of. */
    private int avgFe;
    /** FE/t the shaft network needs. */
    private int wantFe = MIN_FE;

    public ShaftCouplingBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public final IEnergyStorage energy = new IEnergyStorage() {
        @Override public int receiveEnergy(int max, boolean simulate) {
            int r = Math.min(max, Math.max(0, wantFe - takenThisTick));
            if (!simulate) takenThisTick += r;
            return r;
        }
        @Override public int extractEnergy(int max, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return 0; }
        @Override public int getMaxEnergyStored() { return wantFe; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    };

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}

    public int feInput() { return avgFe; }

    public int feWanted() { return wantFe; }

    private static double suPerFe() { return Config.COUPLING_SU_PER_FE.get(); }

    private static int rpm() { return Config.COUPLING_RPM.get(); }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        windowSum += takenThisTick;
        takenThisTick = 0;
        if (++windowTicks < WINDOW) return;
        int avg = windowSum / WINDOW;
        windowSum = 0;
        windowTicks = 0;
        if (hasNetwork() && speed != 0) {
            // its share of the network's stress, by what it can give (other sources carry the rest)
            double stress = LoadShare.stress(this, Config.COUPLING_MAX_FE.get() * suPerFe());
            wantFe = (int) Math.min(Config.COUPLING_MAX_FE.get(), MIN_FE + Math.ceil(stress * 1.1 / suPerFe()));
        } else if (avg == 0) {
            wantFe = Math.max(wantFe, MIN_FE);
        }
        boolean onOff = (avg > 0) != (avgFe > 0);
        boolean moved = Math.abs(avg - avgFe) > Math.max(2, avgFe / 50);
        if (onOff || moved) {
            avgFe = avg;
            updateGeneratedRotation();
            setChanged();
        }
    }

    @Override
    public float getGeneratedSpeed() {
        if (avgFe <= 0) return 0;
        return convertToDirection(rpm(), getBlockState().getValue(ShaftCouplingBlock.FACING));
    }

    @Override
    public float calculateAddedStressCapacity() {
        float capacity = (float) (avgFe * suPerFe() / rpm());
        lastCapacityProvided = capacity;
        return capacity;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.literal("    ").append(Component.translatable("tooltip.mekanismdieselgenerators.shaft_coupling.fe", avgFe, wantFe)));
        super.addToGoggleTooltip(tooltip, sneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("feIn", avgFe);
        tag.putInt("feWant", wantFe);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        avgFe = tag.getInt("feIn");
        wantFe = Math.max(MIN_FE, tag.getInt("feWant"));
    }
}
