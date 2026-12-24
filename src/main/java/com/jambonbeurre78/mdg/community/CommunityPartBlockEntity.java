package com.jambonbeurre78.mdg.community;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/** Every other cell of a community engine: where its main cell is (the engine's size lives in its definition). */
public class CommunityPartBlockEntity extends BlockEntity {
    @Nullable private BlockPos main;

    public CommunityPartBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMMUNITY_PART.get(), pos, state);
    }

    @Nullable
    public BlockPos main() { return main; }

    public void setMain(BlockPos main) {
        this.main = main.immutable();
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (main != null) tag.putLong("main", main.asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        main = tag.contains("main") ? BlockPos.of(tag.getLong("main")) : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) { return saveWithoutMetadata(reg); }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
