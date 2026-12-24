package com.jambonbeurre78.mdg.machines;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.List;

/** Base of the one-block machines: server / client tick, pushing to a neighbour, client sync. */
public abstract class MachineBlockEntity extends BlockEntity {
    private int syncTimer;
    private boolean lastActive;

    protected MachineBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    protected abstract void tickServer();

    /** Running / heating: synced to the client at once when it changes. */
    public abstract boolean active();

    public abstract List<Component> statusLines();

    public void serverTick() {
        tickServer();
        boolean a = active();
        if (a != lastActive || ++syncTimer >= 40) {
            lastActive = a;
            syncTimer = 0;
            if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public void clientTick() {}

    /** World side of a side given for the block facing north. */
    protected Direction side(Direction local) { return FacingMachineBlock.world(getBlockState(), local); }

    protected void pushFluid(FluidTank tank, Direction worldSide, int max) {
        if (level == null || tank.isEmpty()) return;
        IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, worldPosition.relative(worldSide), worldSide.getOpposite());
        if (h == null) return;
        FluidStack offer = tank.drain(max, IFluidHandler.FluidAction.SIMULATE);
        int n = h.fill(offer, IFluidHandler.FluidAction.EXECUTE);
        if (n > 0) tank.drain(n, IFluidHandler.FluidAction.EXECUTE);
    }

    protected int pushEnergy(int available, Direction worldSide) {
        if (level == null || available <= 0) return 0;
        IEnergyStorage h = com.jambonbeurre78.mdg.compat.gt.GtEnergy.target(level, worldPosition.relative(worldSide), worldSide.getOpposite());
        return h == null ? 0 : h.receiveEnergy(available, false);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        saveAdditional(t, reg);
        return t;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
