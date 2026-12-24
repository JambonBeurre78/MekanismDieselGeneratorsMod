package com.jambonbeurre78.mdg.compat;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * Steam port of the gas turbine as Mekanism steam (a chemical in Mekanism 10.7, so pressurized tubes, chemical tanks and
 * the industrial turbine take it): the steam of its boiler, 1 mB of fluid = 1 mB of chemical, out only. Also pushed into
 * a chemical handler next to the port. Only loaded when Mekanism is installed (the API is compileOnly).
 */
public final class MekanismSteam {
    private MekanismSteam() {}

    public static final BlockCapability<IChemicalHandler, Direction> CHEMICAL =
            BlockCapability.createSided(ResourceLocation.fromNamespaceAndPath("mekanism", "chemical_handler"), IChemicalHandler.class);

    /** Mekanism's steam chemical, or null. */
    @javax.annotation.Nullable
    private static Holder<Chemical> steam() {
        return MekanismAPI.CHEMICAL_REGISTRY.getHolder(ResourceLocation.fromNamespaceAndPath("mekanism", "steam")).orElse(null);
    }

    public static void register(RegisterCapabilitiesEvent event, net.minecraft.world.level.block.Block[] parts,
                                com.jambonbeurre78.mdg.registry.ModCapabilities.SteamLookup lookup) {
        event.registerBlock(CHEMICAL, (level, pos, state, be, side) -> {
            GensetControllerBlockEntity c = lookup.find(level, pos, state, side);
            return c == null ? null : new Port(c.hotPort);
        }, parts);
        GensetControllerBlockEntity.steamPush = MekanismSteam::push;
    }

    /** Pushes steam into the chemical handler at target; returns the mB taken. */
    private static int push(Level level, BlockPos target, Direction side, FluidStack offer) {
        IChemicalHandler h = level.getCapability(CHEMICAL, target, side);
        if (h == null || offer.isEmpty()) return 0;
        Holder<Chemical> steam = steam();
        if (steam == null) return 0;
        ChemicalStack left = h.insertChemical(new ChemicalStack(steam, offer.getAmount()), Action.EXECUTE);
        return (int) (offer.getAmount() - left.getAmount());
    }

    /** The boiler's steam tank seen as one Mekanism chemical tank, out only. */
    private record Port(IFluidHandler hot) implements IChemicalHandler {
        @Override public int getChemicalTanks() { return 1; }

        @Override public ChemicalStack getChemicalInTank(int tank) {
            FluidStack f = hot.getFluidInTank(0);
            Holder<Chemical> steam = steam();
            return f.isEmpty() || steam == null ? ChemicalStack.EMPTY : new ChemicalStack(steam, f.getAmount());
        }

        @Override public void setChemicalInTank(int tank, ChemicalStack stack) {}
        @Override public long getChemicalTankCapacity(int tank) { return hot.getTankCapacity(0); }
        @Override public boolean isValid(int tank, ChemicalStack stack) { return false; }
        @Override public ChemicalStack insertChemical(int tank, ChemicalStack stack, Action action) { return stack; }

        @Override public ChemicalStack extractChemical(int tank, long amount, Action action) {
            Holder<Chemical> steam = steam();
            if (tank != 0 || amount <= 0 || steam == null) return ChemicalStack.EMPTY;
            FluidStack got = hot.drain((int) Math.min(Integer.MAX_VALUE, amount), action.toFluidAction());
            return got.isEmpty() ? ChemicalStack.EMPTY : new ChemicalStack(steam, got.getAmount());
        }
    }
}
