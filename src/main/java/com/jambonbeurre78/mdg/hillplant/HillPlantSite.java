package com.jambonbeurre78.mdg.hillplant;

import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.jambonbeurre78.mdg.process.RefineryUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * What a generated hillside power station comes with, like the refinery site and the offshore platform (written at placement,
 * in world generation and /mdg spawn; the design's plant.json `site` can change it, HillPlantData): the storage tanks full of
 * the station's fuel (its stock: heavy fuel oil), the boilers with their fuel and feedwater, their fan's buffer charged for the
 * black start and then fed by the station's own turbine sets (house load, ProcessControllerBlockEntity.setHouseSupply, with
 * make-up feedwater), the condensers dumping the excess of their outputs (the condensate and the warm water never back up into
 * the turbines' exhaust), the cooling towers with make-up water. The boilers follow the load: with the steam header full (the
 * turbines' generators full, nobody taking the power) they stop firing; they do not burn fuel to dump steam.
 */
public final class HillPlantSite {
    private HillPlantSite() {}

    static void apply(LevelAccessor level, HillPlantPiece piece, BoundingBox in) {
        HillPlantData data = HillPlantData.get();
        Fluid fuel = BuiltInRegistries.FLUID.get(ResourceLocation.parse(data.siteFuel));
        if (fuel == null || fuel == Fluids.EMPTY) fuel = com.jambonbeurre78.mdg.registry.ModFluids.HEAVY_FUEL.source().get();
        for (HillPlantPiece.Placed pm : piece.placedMachines()) {
            BlockPos ctrl = Multiblock.toWorld(pm.origin(), pm.facing(), MachineData.get(pm.type()).controller);
            if (!in.isInside(ctrl.getX(), in.minY(), ctrl.getZ()) || ctrl.getY() < level.getMinBuildHeight() || ctrl.getY() >= level.getMaxBuildHeight()) continue;
            if (!(level.getBlockEntity(ctrl) instanceof ProcessControllerBlockEntity p)) continue;
            String id = pm.type().id();
            RefineryUnit u = RefineryUnit.of(pm.type());
            if (pm.type() == MachineType.STORAGE_TANK) p.prefill(fuel);
            if (u != null && u.special() == RefineryUnit.Special.BOILER) fillBoiler(p, u, fuel);
            if (pm.type() == MachineType.COOLTOWER) p.prefill(null);
            if (data.dumpExcess.contains(id)) p.setAllDump(ProcessControllerBlockEntity.DumpMode.EXCESS);
            if (data.house.contains(id)) {
                p.setHouseSupply(true);
                p.chargeFull();          // the black start: the fan's buffer full, until the turbine sets take over
            }
            if (data.makeup.contains(id)) p.setMakeUp(true);
        }
    }

    /** A boiler with its fuel (the station's: not the first fuel it accepts, which would bar the fuel line's) and feedwater. */
    private static void fillBoiler(ProcessControllerBlockEntity p, RefineryUnit u, Fluid fuel) {
        var tanks = p.refineryTanks();
        for (int i = 0; i < u.slots().size(); i++) {
            RefineryUnit.Slot sl = u.slots().get(i);
            if (!sl.input() || tanks[i] == null) continue;
            Fluid f = sl.key().equals("fuel") ? fuel : sl.key().equals("feedwater") ? Fluids.WATER : null;
            if (f == null) continue;
            tanks[i].setFluid(FluidStack.EMPTY);
            tanks[i].fill(new FluidStack(f, tanks[i].getCapacity()), IFluidHandler.FluidAction.EXECUTE);
        }
    }
}
