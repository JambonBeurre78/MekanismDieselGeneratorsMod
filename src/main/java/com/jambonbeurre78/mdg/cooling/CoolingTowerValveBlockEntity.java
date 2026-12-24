package com.jambonbeurre78.mdg.cooling;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import javax.annotation.Nullable;

/** Remembers the controller of its tower; the fluid capability goes through the controller. */
public class CoolingTowerValveBlockEntity extends BlockEntity {
    @Nullable private BlockPos controller;

    public CoolingTowerValveBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TOWER_VALVE.get(), pos, state);
    }

    @Nullable
    public BlockPos controllerPos() { return controller; }

    void link(@Nullable BlockPos controllerPos) {
        if (java.util.Objects.equals(controllerPos, controller)) return;
        controller = controllerPos;
        setChanged();
        if (level != null) level.invalidateCapabilities(worldPosition);
    }

    @Nullable
    public CoolingTowerControllerBlockEntity controller() {
        if (controller == null || level == null || !level.isLoaded(controller)) return null;
        return level.getBlockEntity(controller) instanceof CoolingTowerControllerBlockEntity be
                && be.isFormed() && be.hasValve(worldPosition) ? be : null;
    }

    /** Capability: input or output view of the tower, or null when the tower is not formed. */
    @Nullable
    public IFluidHandler handler() {
        CoolingTowerControllerBlockEntity be = controller();
        if (be == null) return null;
        return getBlockState().getValue(CoolingTowerValveBlock.OUTPUT) ? be.outputHandler : be.inputHandler;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (controller != null) tag.putLong("controller", controller.asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        controller = tag.contains("controller") ? BlockPos.of(tag.getLong("controller")) : null;
    }
}
