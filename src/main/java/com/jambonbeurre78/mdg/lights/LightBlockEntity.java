package com.jambonbeurre78.mdg.lights;

import com.jambonbeurre78.mdg.api.LightChannels;
import com.jambonbeurre78.mdg.api.Remote;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A light's settings: its wireless channel (0 = none, it follows redstone) and the ON command of a PLC or a computer
 * that drives this one light directly (api/MachineInfo), which wins while they supervise it.
 */
public class LightBlockEntity extends BlockEntity {
    private int channel;
    /** -1 = no direct command, 0 = off, 1 = on. */
    private int command = -1;
    public final Remote remote = new Remote();
    /** The "Always on" mode (the lights of a generated refinery site): on without redstone or channel; only a command wins.
     *  Stored under the old NBT key "SelfLit". */
    private boolean alwaysOn;

    public LightBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.LIGHT.get(), pos, state);
    }

    public int channel() { return channel; }

    public int command() { return command; }

    public boolean alwaysOn() { return alwaysOn; }

    public void setAlwaysOn(boolean v) {
        if (v == alwaysOn) return;
        if (v) setChannel(0);
        alwaysOn = v;
        setChanged();
        refresh();
    }

    /** Next (dir = 1) or previous (-1) mode: redstone, always on, channel 1..MAX. */
    public void cycleMode(int dir) {
        int n = LightChannels.MAX + 2;
        int cur = alwaysOn ? 1 : channel == 0 ? 0 : channel + 1;
        int next = Math.floorMod(cur + dir, n);
        if (next == 1) {
            setAlwaysOn(true);
        } else {
            alwaysOn = false;
            setChannel(next == 0 ? 0 : next - 1);
            setChanged();
            refresh();
        }
    }

    public void setChannel(int ch) {
        ch = Math.floorMod(ch, LightChannels.MAX + 1);
        if (ch > 0) alwaysOn = false;                 // a wireless channel replaces the always-on mode
        if (ch == channel) return;
        if (level != null) {
            LightChannels.untrack(level, worldPosition, channel);
            LightChannels.track(level, worldPosition, ch, false);
        }
        channel = ch;
        setChanged();
        refresh();
    }

    public void setCommand(boolean on) {
        command = on ? 1 : 0;
        setChanged();
        refresh();
    }

    /** Whether the light should be on now. */
    public boolean wanted() {
        if (level == null) return false;
        if (command >= 0 && remote.supervised(level)) return command == 1;
        if (alwaysOn) return true;
        if (channel > 0) return LightChannels.isOn(level, channel);
        return level.hasNeighborSignal(worldPosition);
    }

    /** Puts the block state in line with {@link #wanted()} (server side). */
    public void refresh() {
        if (level == null || level.isClientSide) return;
        BlockState st = getBlockState();
        if (!st.hasProperty(LightBlock.LIT)) return;
        boolean on = wanted();
        if (st.getValue(LightBlock.LIT) != on) level.setBlock(worldPosition, st.setValue(LightBlock.LIT, on), Block.UPDATE_ALL);
        boost(on && boostOn() && st.getBlock() instanceof LightBlock lb ? lb.boostCells(st, worldPosition) : java.util.List.of());
    }

    /** The invisible light sources this light put (vanilla light blocks, air only), taken off when it goes out. */
    private final java.util.List<BlockPos> boosted = new java.util.ArrayList<>();

    private static boolean boostOn() {
        try {
            return com.jambonbeurre78.mdg.Config.LIGHT_BOOST.get();
        } catch (IllegalStateException e) {
            return true;
        }
    }

    /** No neighbour updates: a cable or pipe next to a light source must not recompute its sides (the light engine still runs). */
    private static final int BOOST_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private void boost(java.util.List<BlockPos> want) {
        if (level == null || level.isClientSide) return;
        for (BlockPos p : boosted)
            if (!want.contains(p) && level.hasChunkAt(p) && level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.LIGHT))
                level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), BOOST_FLAGS);
        boosted.retainAll(want);
        for (BlockPos p : want) {
            if (boosted.contains(p) || !level.hasChunkAt(p) || !level.getBlockState(p).isAir()) continue;
            level.setBlock(p, net.minecraft.world.level.block.Blocks.LIGHT.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 15), BOOST_FLAGS);
            boosted.add(p.immutable());
        }
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            LightChannels.track(level, worldPosition, channel, true);
            // the light sources of a lamp placed while generating may have fallen in a chunk not loaded then
            if (alwaysOn && level.getServer() != null) level.getServer().execute(() -> {
                if (!isRemoved() && level != null && level.hasChunkAt(worldPosition)) refresh();
            });
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && !level.isClientSide) LightChannels.untrack(level, worldPosition, channel);
    }

    /** The light broken: its invisible sources go with it (called by the block when it is removed). */
    public void dropBoost() {
        boost(java.util.List.of());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("Channel", channel);
        tag.putInt("Command", command);
        if (alwaysOn) tag.putBoolean("SelfLit", true);
        tag.putLongArray("Boost", boosted.stream().mapToLong(BlockPos::asLong).toArray());
        remote.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        int old = channel;
        channel = Math.max(0, Math.min(LightChannels.MAX, tag.getInt("Channel")));
        // data written into a light already in the world (setblock / data merge): follow its new channel
        if (level != null && !level.isClientSide && old != channel) {
            LightChannels.untrack(level, worldPosition, old);
            LightChannels.track(level, worldPosition, channel, true);
        }
        alwaysOn = tag.getBoolean("SelfLit");
        command = tag.contains("Command") ? tag.getInt("Command") : -1;
        boosted.clear();
        for (long l : tag.getLongArray("Boost")) boosted.add(BlockPos.of(l));
        remote.load(tag);
    }
}
