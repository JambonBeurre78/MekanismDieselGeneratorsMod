package com.jambonbeurre78.mdg.cable;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

import javax.annotation.Nullable;

/**
 * A power cable: the wrench setting and connections (ConnectedBlockEntity) of each side and the energy handler of each face (FE pushed into it goes into its
 * network's buffer). Holds no energy itself.
 */
public class PowerCableBlockEntity extends com.jambonbeurre78.mdg.conn.ConnectedBlockEntity {
    private int closed;
    private final IEnergyStorage[] faces = new IEnergyStorage[7];

    /** As 1.5.0: its sides taken again from what is round it at its first tick after each load. */
    @Override
    protected boolean reshapeOnLoad() { return true; }

    public PowerCableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.POWER_CABLE.get(), pos, state);
    }

    public boolean closed(Direction d) { return (closed >> d.get3DDataValue() & 1) != 0; }

    /** Opens or closes side d; true = now closed. */
    boolean toggle(Direction d) {
        closed ^= 1 << d.get3DDataValue();
        setChanged();
        return closed(d);
    }

    public void setClosed(Direction d, boolean c) {
        if (c) closed |= 1 << d.get3DDataValue(); else closed &= ~(1 << d.get3DDataValue());
        setChanged();
    }

    void serverTick() {
        // placed without its connections (a command, a structure without them): those of what is round it
        ensureConn();
        PowerCableNetwork.tick(level, worldPosition);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) PowerCableNetwork.invalidate(level);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && !level.isClientSide) PowerCableNetwork.invalidate(level);
    }

    /** Energy handler of face `side` (null: any), none on a closed side. Takes FE into the network, gives none. */
    @Nullable
    public IEnergyStorage face(@Nullable Direction side) {
        if (side != null && closed(side)) return null;
        int i = side == null ? 6 : side.get3DDataValue();
        if (faces[i] == null) faces[i] = new Face(side);
        return faces[i];
    }

    private final class Face implements IEnergyStorage {
        @Nullable private final Direction side;

        Face(@Nullable Direction side) { this.side = side; }

        private PowerCableNetwork net() {
            return level == null || level.isClientSide ? null : PowerCableNetwork.of(level, worldPosition);
        }

        @Override
        public int receiveEnergy(int max, boolean simulate) {
            PowerCableNetwork net = net();
            return net == null ? 0 : net.receive(level, worldPosition, side == null ? null : worldPosition.relative(side), max, simulate);
        }

        @Override public int extractEnergy(int max, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { PowerCableNetwork n = net(); return n == null ? 0 : n.stored(); }
        @Override public int getMaxEnergyStored() { PowerCableNetwork n = net(); return n == null ? 0 : n.capacity(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (closed != 0) tag.putByte("Closed", (byte) closed);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        closed = tag.getByte("Closed") & 63;
    }
}
