package com.jambonbeurre78.mdg.pipe;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidStack;
import javax.annotation.Nullable;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The wrench setting and connections (ConnectedBlockEntity) of each side of a fluid pipe, and, for a pipe with glass, what its sight windows show: the fluid
 * the network moves (one kind) and how full the windows are (0..8, from the share of the pipe's rate in use).
 */
public class FluidPipeBlockEntity extends com.jambonbeurre78.mdg.conn.ConnectedBlockEntity {
    public enum Mode { AUTO, OFF }

    private final Mode[] modes = new Mode[6];
    private ItemStack glass = ItemStack.EMPTY;
    private FluidStack shown = FluidStack.EMPTY;
    private int shownLevel;
    /** Which way the fluid flows through this pipe (null: not known), for the scrolling texture. */
    private Direction shownDir;
    /** Client only: the renderer's cached sprite and tint for `shown` (reset whenever it changes). */
    public Object spriteCache;
    public int tintCache;

    public FluidPipeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FLUID_PIPE.get(), pos, state);
        java.util.Arrays.fill(modes, Mode.AUTO);
    }

    public Mode mode(Direction d) {
        return modes[d.get3DDataValue()];
    }

    Mode cycle(Direction d) {
        Mode m = Mode.values()[(mode(d).ordinal() + 1) % Mode.values().length];
        modes[d.get3DDataValue()] = m;
        setChanged();
        return m;
    }

    public void setMode(Direction d, Mode m) {
        modes[d.get3DDataValue()] = m;
        setChanged();
    }

    void setGlass(ItemStack g) { glass = g; setChanged(); }

    ItemStack takeGlass() {
        ItemStack g = glass.isEmpty() ? new ItemStack(Items.GLASS) : glass;
        glass = ItemStack.EMPTY;
        setShown(FluidStack.EMPTY, 0);
        setChanged();
        return g;
    }

    void dropGlass() {
        if (level == null || glass.isEmpty()) return;
        Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, glass);
        glass = ItemStack.EMPTY;
    }

    /** What the windows show (server: pushed by the network; sent to the clients only when it changes). */
    void setShown(FluidStack f, int lvl) { setShown(f, lvl, shownDir); }

    void setShown(FluidStack f, int lvl, @Nullable Direction dir) {
        if (shownLevel == lvl && shownDir == dir && FluidStack.isSameFluidSameComponents(shown, f)) return;
        shown = f.isEmpty() ? FluidStack.EMPTY : f.copyWithAmount(1);
        shownLevel = f.isEmpty() ? 0 : lvl;
        shownDir = dir;
        spriteCache = null;
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    /** Whether the windows show a fluid (a pipe with glass, with fluid moving through its network). */
    public boolean showsFluid() { return !shown.isEmpty() && shownLevel > 0; }

    public FluidStack shownFluid() { return shown; }

    /** Window fill, 0..8. */
    public int shownLevel() { return shownLevel; }

    @Nullable
    public Direction shownDir() { return shownDir; }

    /** Server tick: sides taken from the neighbours when not known yet. */
    void tickConn() { ensureConn(); }

    public boolean hasGlass() { return getBlockState().getValue(FluidPipeBlock.GLASS); }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        byte[] b = new byte[6];
        for (int i = 0; i < 6; i++) b[i] = (byte) modes[i].ordinal();
        tag.putByteArray("Sides", b);
        if (!glass.isEmpty()) tag.put("Glass", glass.save(registries));
        if (!shown.isEmpty()) {
            tag.put("Shown", shown.save(registries));
            tag.putByte("ShownLevel", (byte) shownLevel);
            if (shownDir != null) tag.putByte("ShownDir", (byte) shownDir.get3DDataValue());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        byte[] b = tag.getByteArray("Sides");
        for (int i = 0; i < 6 && i < b.length; i++) modes[i] = Mode.values()[Math.floorMod(b[i], Mode.values().length)];
        glass = tag.contains("Glass") ? ItemStack.parse(registries, tag.get("Glass")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        shown = tag.contains("Shown") ? FluidStack.parse(registries, tag.get("Shown")).orElse(FluidStack.EMPTY) : FluidStack.EMPTY;
        shownLevel = shown.isEmpty() ? 0 : tag.getByte("ShownLevel");
        shownDir = tag.contains("ShownDir") ? Direction.from3DDataValue(tag.getByte("ShownDir")) : null;
        spriteCache = null;
    }
}
