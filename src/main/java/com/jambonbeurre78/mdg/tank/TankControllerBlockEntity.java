package com.jambonbeurre78.mdg.tank;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * One fluid tank. Capacity: the "Capacity" NBT (mB, written by world generation) when set, else the measured room
 * (enclosed air / fluid cells next to the controller x {@link Config#TANK_MB_PER_BLOCK}).
 */
public class TankControllerBlockEntity extends BlockEntity {
    private final FluidTank tank = new FluidTank(0) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            if (level != null && !level.isClientSide) level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    };
    /** Capacity fixed by NBT (mB), 0 = measure. */
    private int fixedCapacity;
    private int measuredCapacity;
    private int cells;

    public TankControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TANK_CONTROLLER.get(), pos, state);
    }

    public FluidTank tank() { return tank; }

    public boolean fixed() { return fixedCapacity > 0; }

    public int capacity() { return tank.getCapacity(); }

    /** Enclosed cells of the last measurement (0 when none or when it failed). */
    public int cells() { return cells; }

    /** Comparator level: 0 when empty, 1..15 otherwise. */
    public int comparatorLevel() {
        int a = tank.getFluidAmount(), c = tank.getCapacity();
        return a <= 0 || c <= 0 ? 0 : 1 + (int) ((long) a * 14 / c);
    }

    /** Fixes the capacity (mB); 0 gives back the measured one. */
    public void setFixedCapacity(int mb) {
        fixedCapacity = Math.max(0, mb);
        applyCapacity();
    }

    private void applyCapacity() {
        int cap = fixedCapacity > 0 ? fixedCapacity : measuredCapacity;
        tank.setCapacity(cap);
        if (tank.getFluidAmount() > cap) tank.drain(tank.getFluidAmount() - cap, IFluidHandler.FluidAction.EXECUTE);
        setChanged();
    }

    /**
     * Flood fill of the air / fluid cells of the room next to the controller (6-connected, at most Config.TANK_RANGE
     * blocks from it on each axis). The first neighbour whose room is closed wins. Returns the cell count, or -1 when no
     * neighbour leads to a closed room (then the measured capacity is unchanged).
     */
    public int measure() {
        if (level == null || level.isClientSide) return -1;
        int found = -1;
        for (Direction d : Direction.values()) {
            found = fill(worldPosition.relative(d));
            if (found > 0) break;
        }
        if (found > 0) {
            cells = found;
            measuredCapacity = (int) Math.min(Integer.MAX_VALUE, (long) found * Config.TANK_MB_PER_BLOCK.get());
            applyCapacity();
        }
        return found > 0 ? found : -1;
    }

    private int fill(BlockPos start) {
        if (!isRoom(start)) return -1;
        int range = Config.TANK_RANGE.get();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        seen.add(start);
        todo.add(start);
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (seen.contains(n) || n.equals(worldPosition)) continue;
                if (Math.abs(n.getX() - worldPosition.getX()) > range || Math.abs(n.getY() - worldPosition.getY()) > range
                        || Math.abs(n.getZ() - worldPosition.getZ()) > range || !level.hasChunkAt(n)) return -1;
                if (!isRoom(n)) continue;
                seen.add(n);
                todo.add(n);
            }
        }
        return seen.size();
    }

    private boolean isRoom(BlockPos p) {
        if (!level.hasChunkAt(p)) return false;
        BlockState s = level.getBlockState(p);
        return s.isAir() || !s.getFluidState().isEmpty();
    }

    public Component measureMessage(int found) {
        return found > 0
                ? Component.translatable("message.mekanismdieselgenerators.tank_measured", found, tank.getCapacity())
                : Component.translatable("message.mekanismdieselgenerators.tank_open", Config.TANK_RANGE.get());
    }

    public Component statusMessage() {
        FluidStack f = tank.getFluid();
        return Component.translatable("message.mekanismdieselgenerators.tank_status",
                f.isEmpty() ? Component.translatable("jade.mekanismdieselgenerators.empty") : f.getHoverName(),
                tank.getFluidAmount(), tank.getCapacity());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (fixedCapacity > 0) tag.putInt("Capacity", fixedCapacity);
        tag.putInt("Measured", measuredCapacity);
        tag.putInt("Cells", cells);
        tag.put("Tank", tank.writeToNBT(reg, new CompoundTag()));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        fixedCapacity = Math.max(0, tag.getInt("Capacity"));
        measuredCapacity = tag.getInt("Measured");
        cells = tag.getInt("Cells");
        tank.setCapacity(fixedCapacity > 0 ? fixedCapacity : measuredCapacity);
        if (tag.contains("Tank")) tank.readFromNBT(reg, tag.getCompound("Tank"));
    }
}
