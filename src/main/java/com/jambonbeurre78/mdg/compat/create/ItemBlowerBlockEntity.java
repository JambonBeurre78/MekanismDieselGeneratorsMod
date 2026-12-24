package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.itemtube.ItemBlowerState;
import com.jambonbeurre78.mdg.itemtube.ItemTubeNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.List;

/**
 * The blower is powered while a Create shaft turns it (8 rpm or more) or it holds FE for a tick; the FE is only used while
 * items are on the move in its line. It loads the shaft with a little torque, a tenth when idle (checked once a second).
 */
public class ItemBlowerBlockEntity extends KineticBlockEntity implements ItemBlowerState {
    private static final float IMPACT = 2f, IDLE = 0.1f;
    private final EnergyStorage store = new EnergyStorage(2000, 2000, 2000);
    /** What the outside sees: FE in only. */
    public final IEnergyStorage energy = new IEnergyStorage() {
        @Override public int receiveEnergy(int max, boolean simulate) { return store.receiveEnergy(max, simulate); }
        @Override public int extractEnergy(int max, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return store.getEnergyStored(); }
        @Override public int getMaxEnergyStored() { return store.getMaxEnergyStored(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    };
    private boolean blowing, working, busy;
    private int timer;

    public ItemBlowerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public boolean blowing() { return blowing; }

    public boolean turning() { return Math.abs(getSpeed()) >= 8; }

    @Override
    public float calculateStressApplied() {
        float s = IMPACT * (working ? 1 : IDLE);
        lastStressApplied = s;
        return s;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        ItemTubeNetwork net = ItemTubeNetwork.of(level, worldPosition);
        busy = net.busy(level);
        int cost = Config.BLOWER_FE.get();
        if (busy && !turning() && store.getEnergyStored() >= cost) store.extractEnergy(cost, false);
        boolean on = turning() || store.getEnergyStored() >= cost;
        if (on != blowing) {
            blowing = on;
            sendData();
        }
        if (++timer >= 20) {
            timer = 0;
            if (busy != working) {
                working = busy;
                if (hasNetwork() && getOrCreateNetwork().members.containsKey(this)) getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
            }
        }
    }

    public Component status() {
        String how = turning() ? "shaft" : "fe";
        return Component.translatable("message.mekanismdieselgenerators.item_blower." + (blowing ? how : "off"),
                Math.round(Math.abs(getSpeed())), store.getEnergyStored());
    }

    public int stored() { return store.getEnergyStored(); }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.literal("    ").append(status()));
        super.addToGoggleTooltip(tooltip, sneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Fe", store.getEnergyStored());
        tag.putBoolean("Blowing", blowing);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        store.extractEnergy(store.getEnergyStored(), false);
        store.receiveEnergy(tag.getInt("Fe"), false);
        blowing = tag.getBoolean("Blowing");
    }
}
