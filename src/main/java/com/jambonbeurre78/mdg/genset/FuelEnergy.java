package com.jambonbeurre78.mdg.genset;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

/**
 * Energy of a fuel in FE per mB (CARBURANTS.md, MI eu_per_mb x 10). Looked up from the fluid
 * tags first, then from the fluid id, so MI and PneumaticCraft fluids get the same value.
 */
public final class FuelEnergy {
    private FuelEnergy() {}

    private record Entry(String key, double fe) {}

    // order matters: more specific names first
    private static final List<Entry> TABLE = List.of(
            new Entry("refinery_gas", 3000), new Entry("oil_sludge", 700), new Entry("used_engine_oil", 1450),   // waste oils: 29 % and 60 % of heavy fuel oil
            new Entry("boosted_diesel", 8000), new Entry("biodiesel", 3000), new Entry("diesel", 4000),
            new Entry("kerosene", 4400), new Entry("gasoline", 6000), new Entry("lpg", 7200),
            new Entry("bioethanol", 1600), new Entry("ethanol", 1600), new Entry("light_fuel", 1600),
            new Entry("heavy_fuel", 2400), new Entry("naphtha", 800), new Entry("creosote", 1600),
            new Entry("crude_oil", 800), new Entry("methane", 2000), new Entry("ethylene", 3600),
            new Entry("ethene", 3600), new Entry("hydrogen", 40), new Entry("biofuel", 1600));

    /** Energy of a fuel in FE per mB: the config's fuel table first, then the built-in values. */
    public static double of(FluidStack stack) {
        double m = dataMap(stack);
        if (m > 0) return m;
        double t = FuelTable.energy(stack);
        return t > 0 ? t : builtIn(stack);
    }

    private static double dataMap(FluidStack stack) {
        if (stack.isEmpty()) return 0;
        var v = stack.getFluidHolder().getData(com.jambonbeurre78.mdg.registry.ModTags.FUEL_ENERGY);
        return v != null && v.fePerMb() > 0 ? v.fePerMb() : 0;
    }

    /** Fuel use of the engines with a fixed rate (mB/t at full load for the built-in diesel energy), scaled to the fuel burnt:
     * 1 for every fuel with the default table, and what the table's energy and efficiency of this environment make of it. */
    public static double fixedRateFactor(FluidStack stack, MachineType.Kind env) {
        if (stack.isEmpty()) return 1;
        return builtIn(stack) / of(stack) / Math.max(0.01, FuelTable.efficiency(stack, env));
    }

    /** The built-in energy (data map, then the common tags, then the id), whatever the config's table says. */
    public static double builtIn(FluidStack stack) {
        if (stack.isEmpty()) return 4000;
        // data map first (datapacks / KubeJS): data/<ns>/data_maps/fluid/fuel_energy.json
        double m = dataMap(stack);
        if (m > 0) return m;
        for (Entry e : TABLE) {
            if (stack.is(TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", e.key)))) return e.fe;
        }
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(stack.getFluid());
        String path = id.getPath();
        if (id.getNamespace().equals("pneumaticcraft") && path.equals("oil")) return 800;
        for (Entry e : TABLE) if (path.contains(e.key)) return e.fe;
        return 4000;
    }
}
