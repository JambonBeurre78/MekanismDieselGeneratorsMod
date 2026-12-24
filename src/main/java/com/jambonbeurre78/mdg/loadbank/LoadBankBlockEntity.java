package com.jambonbeurre78.mdg.loadbank;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** Accepts up to the set demand each tick, the energy is dissipated. */
public class LoadBankBlockEntity extends BlockEntity {
    private int takenThisTick;
    private long total;

    public LoadBankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.LOAD_BANK.get(), pos, state);
    }

    void tick() { takenThisTick = 0; }

    /** FE dissipated since loaded (tests). */
    public long total() { return total; }

    public final IEnergyStorage energy = new IEnergyStorage() {
        @Override public int receiveEnergy(int max, boolean simulate) {
            int room = Math.max(0, LoadBankBlock.demand(getBlockState()) - takenThisTick);
            int r = Math.min(max, room);
            if (!simulate) {
                takenThisTick += r;
                total += r;
            }
            return r;
        }
        @Override public int extractEnergy(int max, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return 0; }
        @Override public int getMaxEnergyStored() { return LoadBankBlock.demand(getBlockState()); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    };
}
