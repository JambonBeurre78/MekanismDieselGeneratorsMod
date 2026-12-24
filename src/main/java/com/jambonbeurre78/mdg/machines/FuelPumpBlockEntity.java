package com.jambonbeurre78.mdg.machines;

import com.jambonbeurre78.mdg.item.JerrycanItem;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.List;

/** Fuel pump (lower half): a tank filled by pipes; right click with a bucket or a jerrycan to fill / empty it. */
public class FuelPumpBlockEntity extends MachineBlockEntity {
    public static final int TANK = 32_000;

    private final FluidTank tank = new FluidTank(TANK, JerrycanItem::isFuel) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };

    public FuelPumpBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FUEL_DISPENSER.get(), pos, state);
    }

    public FluidTank tank() { return tank; }

    @Override
    protected void tickServer() {}

    @Override
    public boolean active() { return !tank.isEmpty(); }

    @Override
    public List<Component> statusLines() {
        FluidStack f = tank.getFluid();
        return List.of(Component.translatable("status.mekanismdieselgenerators.fuel_dispenser",
                f.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty") : f.getHoverName(), f.getAmount(), TANK));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("Tank", tank.writeToNBT(reg, new CompoundTag()));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        tank.readFromNBT(reg, tag.getCompound("Tank"));
    }
}
