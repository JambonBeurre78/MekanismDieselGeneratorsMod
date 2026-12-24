package com.jambonbeurre78.mdg.tank;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import javax.annotation.Nullable;

/**
 * Remembers its controller as an offset ("Controller" NBT, int array x y z, relative to the valve). The fluid capability
 * is a view of the controller's tank, looked up on every call so it survives chunk reloads.
 */
public class TankValveBlockEntity extends BlockEntity {
    @Nullable private BlockPos offset;

    /** Two-way view of the linked tank; no tank at all while the controller is missing. */
    public final IFluidHandler handler = new IFluidHandler() {
        @Nullable
        private IFluidHandler t() {
            TankControllerBlockEntity c = controller();
            return c == null ? null : c.tank();
        }

        @Override public int getTanks() { return t() == null ? 0 : 1; }
        @Override public FluidStack getFluidInTank(int i) { return t() == null ? FluidStack.EMPTY : t().getFluidInTank(0); }
        @Override public int getTankCapacity(int i) { return t() == null ? 0 : t().getTankCapacity(0); }
        @Override public boolean isFluidValid(int i, FluidStack s) { return t() != null && t().isFluidValid(0, s); }
        @Override public int fill(FluidStack s, FluidAction a) { return t() == null ? 0 : t().fill(s, a); }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return t() == null ? FluidStack.EMPTY : t().drain(s, a); }
        @Override public FluidStack drain(int max, FluidAction a) { return t() == null ? FluidStack.EMPTY : t().drain(max, a); }
    };

    public TankValveBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TANK_VALVE.get(), pos, state);
    }

    @Nullable
    public BlockPos controllerPos() {
        return offset == null ? null : worldPosition.offset(offset);
    }

    /** The linked controller when loaded and still there. */
    @Nullable
    public TankControllerBlockEntity controller() {
        BlockPos p = controllerPos();
        if (p == null || level == null || !level.hasChunkAt(p)) return null;
        return level.getBlockEntity(p) instanceof TankControllerBlockEntity c ? c : null;
    }

    public void link(@Nullable BlockPos controller) {
        offset = controller == null ? null : controller.subtract(worldPosition);
        setChanged();
    }

    /** Links the nearest controller within Config.TANK_RANGE blocks; false when there is none. */
    public boolean linkNearest() {
        if (level == null) return false;
        int r = Config.TANK_RANGE.get();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-r, -r, -r), worldPosition.offset(r, r, r))) {
            if (!level.hasChunkAt(p) || !level.getBlockState(p).is(com.jambonbeurre78.mdg.registry.ModBlocks.TANK_CONTROLLER.get())) continue;
            double d = p.distSqr(worldPosition);
            if (d < bestD) { bestD = d; best = p.immutable(); }
        }
        link(best);
        return best != null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (offset != null) tag.putIntArray("Controller", new int[]{offset.getX(), offset.getY(), offset.getZ()});
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        int[] a = tag.getIntArray("Controller");
        offset = a.length == 3 ? new BlockPos(a[0], a[1], a[2]) : null;
    }
}
