package com.jambonbeurre78.mdg.genset;

import com.jambonbeurre78.mdg.Config;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.neoforged.neoforge.fluids.FluidStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The per-fuel table of the config (fuelTable): for a fluid or a fluid tag, its energy content in FE per mB and how well each
 * environment burns it (petrol engines, diesel engines, heavy fuel / marine engines, gas turbines). Fuel use is
 * FE/t / (energy x machine efficiency x fuel efficiency of the machine's environment). An efficiency of 0 refuses the fuel in
 * that environment; a fluid that is not in the table keeps the built-in energy and the machines' own fuel lists. Entries are
 * "namespace:fluid" or "#namespace:tag" = energy, petrol, diesel, marine, turbine; the first entry that matches wins.
 * (Suggested by dnkmmr.)
 */
public final class FuelTable {
    private FuelTable() {}

    public record Entry(String match, double energy, double petrol, double diesel, double marine, double turbine) {
        boolean matches(FluidStack s) {
            if (match.startsWith("#")) {
                ResourceLocation id = ResourceLocation.tryParse(match.substring(1));
                return id != null && s.is(TagKey.create(Registries.FLUID, id));
            }
            ResourceLocation id = ResourceLocation.tryParse(match);
            return id != null && BuiltInRegistries.FLUID.getKey(s.getFluid()).equals(id);
        }

        public double efficiency(MachineType.Kind env) {
            return switch (env) {
                case PETROL -> petrol;
                case DIESEL -> diesel;
                case MARINE -> marine;
                case TURBINE -> turbine;
                default -> 1.0;
            };
        }
    }

    /** match = energy, petrol, diesel, marine, turbine. The energies are the built-in values (FuelEnergy), 1 where an environment
     * burns the fuel today, 0 where it does not; gas oil and kerosene are new in the diesel engines, a little worse than diesel. */
    public static final List<String> DEFAULTS = List.of(
            "#c:boosted_diesel = 8000, 0, 1, 1, 1",
            "#c:biodiesel = 3000, 0, 1, 1, 1",
            "#c:diesel = 4000, 0, 1, 1, 1",
            "mekanismdieselgenerators:gas_oil = 4000, 0, 0.9, 0, 0",
            "#c:kerosene = 4400, 0, 0.85, 0, 1",
            "#c:gasoline = 6000, 1, 0, 0, 0",
            "#c:lpg = 7200, 1, 0, 0, 1",
            "#c:bioethanol = 1600, 1, 0, 0, 1",
            "#c:ethanol = 1600, 1, 0, 0, 1",
            "#c:light_fuel = 1600, 0, 1, 1, 0",
            "#c:heavy_fuel = 2400, 0, 0, 1, 0",
            "#c:naphtha = 800, 1, 0, 0, 1",
            "#c:creosote = 1600, 0, 0, 1, 0",
            "#c:crude_oil = 800, 0, 0, 1, 0",
            "#c:methane = 2000, 0, 0, 1, 1",
            "#c:ethylene = 3600, 0, 0, 0, 1",
            "#c:ethene = 3600, 0, 0, 0, 1",
            "#c:hydrogen = 40, 0, 0, 0, 1",
            "#c:biofuel = 1600, 1, 0, 0, 0",
            "mekanismdieselgenerators:dry_gas = 4000, 0, 0, 1, 1",
            "mekanismdieselgenerators:refinery_gas = 3000, 0, 0, 1, 1",
            "mekanismdieselgenerators:compressed_gas = 4000, 0, 0, 1, 1",
            "#c:natural_gas = 4000, 0, 0, 1, 1");

    /** Game tests only: replaces the config's table. */
    @Nullable public static volatile List<String> testTable;

    private static List<? extends String> parsedFrom;
    private static List<Entry> parsed = List.of();

    public static boolean valid(Object o) {
        return o instanceof String s && parse(s) != null;
    }

    @Nullable
    public static Entry parse(String line) {
        try {
            int eq = line.indexOf('=');
            if (eq < 0) return null;
            String match = line.substring(0, eq).trim();
            String[] v = line.substring(eq + 1).split(",");
            if (v.length != 5 || !match.contains(":") && !match.startsWith("#")) return null;
            double[] d = new double[5];
            for (int i = 0; i < 5; i++) d[i] = Double.parseDouble(v[i].trim());
            return new Entry(match, Math.max(0, d[0]), Math.max(0, d[1]), Math.max(0, d[2]), Math.max(0, d[3]), Math.max(0, d[4]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static List<? extends String> lines() {
        List<String> t = testTable;
        if (t != null) return t;
        try {
            return Config.FUEL_TABLE.get();
        } catch (IllegalStateException e) {      // the config is not loaded (a client outside a world)
            return DEFAULTS;
        }
    }

    public static synchronized List<Entry> entries() {
        List<? extends String> l = lines();
        if (l != parsedFrom) {
            List<Entry> out = new ArrayList<>();
            for (String s : l) {
                Entry e = parse(s);
                if (e != null) out.add(e);
            }
            parsed = out;
            parsedFrom = l;
        }
        return parsed;
    }

    @Nullable
    public static Entry find(FluidStack s) {
        if (s.isEmpty()) return null;
        for (Entry e : entries()) if (e.matches(s)) return e;
        return null;
    }

    /** Energy content of the fuel in FE per mB from the table, 0 when it has no (positive) entry. */
    public static double energy(FluidStack s) {
        Entry e = find(s);
        return e == null ? 0 : e.energy;
    }

    /** How well an environment burns the fuel (1 for a fuel that is not in the table). */
    public static double efficiency(FluidStack s, MachineType.Kind env) {
        Entry e = find(s);
        return e == null ? 1.0 : e.efficiency(env);
    }

    public static boolean allows(MachineType.Kind env, FluidStack s) {
        return efficiency(s, env) > 0;
    }
}
