package com.jambonbeurre78.mdg.conn;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import javax.annotation.Nullable;

/**
 * The block entity of a pipe, cable or tube: holds its connections (Conn), saved ("Conn") and sent to the clients, whose
 * model (ModelData CONN) draws them. A block entity without them (placed by a command or a structure without its data, a
 * template of another source) takes them from its neighbours at its first tick.
 */
public abstract class ConnectedBlockEntity extends BlockEntity {
    /** The connections, for the client model. */
    public static final ModelProperty<Integer> CONN = new ModelProperty<>();

    private int conn;
    private boolean known;
    /** Server: the connections were looked at since the block entity was loaded (see reshapeOnLoad). */
    private boolean looked;

    protected ConnectedBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public int conn() { return conn; }

    /** Whether the connections are set (else they are taken at the first tick). */
    public boolean connKnown() { return known; }

    /** Sets the connections; when they change: saved, sent to the clients, the networks built again. */
    public void setConn(int c) {
        c &= Conn.MASK;
        if (known && c == conn) return;
        conn = c;
        known = true;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_CLIENTS);
            if (st.getBlock() instanceof ConnectedBlock cb) cb.connChanged(level, worldPosition);
        }
    }

    /**
     * Whether the connections are taken from the neighbours again at the first tick after each load (cables and tubes, as
     * 1.5.0 did; pipes keep theirs: a structure sets their sides apart, each network on its own).
     */
    protected boolean reshapeOnLoad() { return false; }

    /** Server tick: a block entity without connections (or a cable / tube just loaded) takes them from what is round it. */
    protected void ensureConn() {
        if (looked || level == null || level.isClientSide) return;
        looked = true;
        if ((!known || reshapeOnLoad()) && getBlockState().getBlock() instanceof ConnectedBlock cb) cb.reshape(level, worldPosition);
    }

    @Override
    public ModelData getModelData() {
        return known ? ModelData.builder().with(CONN, conn).build() : ModelData.EMPTY;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (known) tag.putInt("Conn", conn);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("Conn", 99)) return;
        int c = tag.getInt("Conn") & Conn.MASK;
        boolean changed = !known || c != conn;
        conn = c;
        known = true;
        if (changed && level != null && level.isClientSide) {
            // the model is drawn again with the new sides
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }

    /** What the clients get: at least the connections. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        if (known) tag.putInt("Conn", conn);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
