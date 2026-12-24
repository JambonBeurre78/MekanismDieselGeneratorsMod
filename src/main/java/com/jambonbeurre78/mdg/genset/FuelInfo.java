package com.jambonbeurre78.mdg.genset;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tooltip lines for a fuel from the per-fuel table (FuelTable): its energy content and how well each engine environment burns it. */
public final class FuelInfo {
    private FuelInfo() {}

    private static final String K = "tooltip.mekanismdieselgenerators.fuel.";

    private static final MachineType.Kind[] ENVS = {MachineType.Kind.PETROL, MachineType.Kind.DIESEL, MachineType.Kind.MARINE, MachineType.Kind.TURBINE};

    private static String pct(double v) { return String.format(Locale.ROOT, "%.0f%%", v * 100); }

    /** Energy line, then one line with the efficiency in every environment that burns it; empty for a fluid that is not a fuel. */
    public static List<Component> lines(FluidStack fuel) {
        List<Component> out = new ArrayList<>();
        FuelTable.Entry e = FuelTable.find(fuel);
        if (e == null || e.energy() <= 0) return out;
        out.add(Component.translatable(K + "energy", String.format(Locale.ROOT, "%,.1f", e.energy()).replace(".0", "")));
        List<Component> envs = new ArrayList<>();
        for (MachineType.Kind env : ENVS) {
            double eff = e.efficiency(env);
            if (eff > 0) envs.add(Component.translatable(K + "env", Component.translatable(K + env.name().toLowerCase(Locale.ROOT)), pct(eff)));
        }
        if (envs.isEmpty()) return out;
        out.add(Component.translatable(K + "burns", Component.literal("").append(String.join(", ", envs.stream().map(Component::getString).toList()))));
        return out;
    }

    /** The single environment line of one engine (Jade): energy and how well this engine's environment burns the fuel. */
    public static List<Component> linesFor(FluidStack fuel, MachineType.Kind env) {
        List<Component> out = new ArrayList<>();
        FuelTable.Entry e = FuelTable.find(fuel);
        if (e == null || e.energy() <= 0) return out;
        out.add(Component.translatable(K + "engine", String.format(Locale.ROOT, "%,.1f", e.energy()).replace(".0", ""), pct(e.efficiency(env))));
        return out;
    }
}
