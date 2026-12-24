package com.jambonbeurre78.mdg.genset;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Engine oil and breakdowns. The oil level drops while the engine runs (faster under load). Running
 * short of oil, or above 100 C, wears the engine; when the wear is complete a part breaks (piston or
 * connecting rod without oil, water pump when overheating, fuel pump on a turbine) and the engine stops
 * until the new part is given to it (shift-click in the panel, or right-click the engine with it).
 */
public final class Maintenance {
    public enum Part {
        PISTON(ModItems.ENGINE_PISTON), ROD(ModItems.CONNECTING_ROD), FUEL_PUMP(ModItems.FUEL_PUMP), WATER_PUMP(ModItems.WATER_PUMP);

        private final Supplier<? extends Item> item;

        Part(Supplier<? extends Item> item) { this.item = item; }

        public Item item() { return item.get(); }

        public String key() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Oil level below which the engine starts to wear (and the panel warns). */
    public static final double LOW_OIL = 0.10;
    public static final double WARN_OIL = 0.20;
    /** Seconds of full stress (no oil at all, or 110 C) before a part breaks. */
    private static final double WEAR_TICKS = 30 * 20;
    /** One oil can fills this share of the sump. */
    public static final double CAN = 0.25;

    private MachineType type;
    private double oil = 1.0;
    /** Oil loop engine: mB out in the external loop (pipes, the pump's buffer), on its way back to the oil port. It is
     *  still the engine's oil: the bearings count it (up to LOOP_MAX of the sump), it is not new oil when it returns. */
    private int inLoop;
    /** At most this share of the sump counts as oil out in the loop (oil drawn off and never sent back is lost). */
    public static final double LOOP_MAX = 0.4;
    private double wear;
    /** Share of used (unfiltered) oil in the sump, 0..1. */
    private double dirty;

    public double dirty() { return dirty; }
    @Nullable private Part broken;

    public Maintenance(MachineType type) { this.type = type; }

    /** Community engines: the engine they behave like, known once their definition is read. */
    public void setType(MachineType type) { this.type = type; }

    public double oil() { return oil; }

    /** The sump plus the oil out in the external loop that comes back (what lubricates the bearings). */
    public double oilWithLoop() { return Math.min(1.0, oil + Math.min(inLoop, LOOP_MAX * sumpMb()) / (double) sumpMb()); }

    public double wear() { return wear; }

    @Nullable
    public Part broken() { return broken; }

    /** Sump size in mB, for the lubricant fluids taken through the fuel port. */
    public int sumpMb() { return 1000 * (int) Math.max(1, Math.round(type.defaultFe / 16384.0)); }

    /**
     * One tick of a firing engine. Returns the part that just broke, or null.
     * @param temperature water temperature (piston engines) or NaN
     */
    @Nullable
    public Part tick(double load, double temperature, RandomSource rng) {
        return tick(load, temperature, rng, false);
    }

    /** Same, for an engine whose oil must be pumped round an external loop: not circulated = starved bearings. */
    @Nullable
    public Part tick(double load, double temperature, RandomSource rng, boolean notCirculated) {
        if (!Config.BREAKDOWNS.get() || broken != null) return null;
        double minutes = Config.OIL_MINUTES.get();
        oil = Math.max(0.0, oil - (0.25 + 0.75 * load) / (minutes * 1200.0));
        double lub = oilWithLoop();
        double starve = lub < LOW_OIL ? (LOW_OIL - lub) / LOW_OIL : 0.0;
        if (notCirculated) starve = Math.max(starve, 0.5);
        double heat = !type.isTurbine() && temperature > 100.0 ? (temperature - 100.0) / 10.0 : 0.0;
        double stress = starve + heat + 0.3 * dirty * (0.25 + 0.75 * load);
        if (stress <= 0.0) {
            wear = Math.max(0.0, wear - 1.0 / (WEAR_TICKS * 10));
            return null;
        }
        wear += stress / WEAR_TICKS;
        if (wear < 1.0) return null;
        wear = 0.0;
        if (type.isTurbine()) broken = Part.FUEL_PUMP;
        else if (heat > starve) broken = Part.WATER_PUMP;
        else broken = rng.nextBoolean() ? Part.PISTON : Part.ROD;
        return broken;
    }

    /** Oil can, or the broken part: used up (one item) when it does something. */
    public boolean service(ItemStack stack) {
        if (broken != null && stack.is(broken.item())) {
            broken = null;
            wear = 0.0;
            return true;
        }
        if (stack.is(ModItems.ENGINE_OIL.get()) && oil < 1.0 - CAN / 2) {
            oil = Math.min(1.0, oil + CAN);
            return true;
        }
        return false;
    }

    public boolean accepts(ItemStack stack) {
        return (broken != null && stack.is(broken.item())) || stack.is(ModItems.ENGINE_OIL.get());
    }

    public static boolean isLubricant(FluidStack s) {
        return !s.isEmpty() && (s.is(com.jambonbeurre78.mdg.registry.ModTags.LUBRICANTS) || GensetControllerBlockEntity.matches(Config.OIL_FLUIDS.get(), s));
    }

    /** Lubricant through the fuel port: returns the mB taken. */
    public int fillOil(FluidStack s, boolean execute) {
        boolean used = !s.isEmpty() && s.getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.USED_ENGINE_OIL.source().get();
        if (!used && !isLubricant(s)) return 0;
        int room = (int) Math.floor((1.0 - oil) * sumpMb());
        int take = Math.min(room, s.getAmount());
        if (execute && take > 0) {
            // used oil back without the separator: the sump gets dirty (abrasive: the bearings wear); clean oil dilutes it
            double add = take / (double) sumpMb();
            dirty = (dirty * oil + (used ? add : 0.0)) / Math.max(1e-6, oil + add);
            oil = Math.min(1.0, oil + add);
            inLoop = Math.max(0, inLoop - take);          // the loop's own oil coming home
        }
        return take;
    }

    /** Oil out to an external loop (the oil out port): down to a tenth of the sump at most (it used to stop at half,
     *  so a loop pumped round the whole time stopped as soon as the engine had burnt half its oil); returns the mB taken. */
    public int takeOil(int max, boolean execute) {
        int can = (int) Math.floor((oil - 0.1) * sumpMb());
        int take = Math.max(0, Math.min(max, can));
        if (execute && take > 0) {
            oil -= take / (double) sumpMb();
            inLoop += take;
        }
        return take;
    }

    /** For tests and commands. */
    public void set(double oil, double wear, @Nullable Part broken) {
        this.oil = oil;
        this.wear = wear;
        this.broken = broken;
    }

    public void save(CompoundTag tag) {
        tag.putDouble("oil", oil);
        tag.putDouble("wear", wear);
        tag.putDouble("dirty", dirty);
        tag.putInt("inLoop", inLoop);
        if (broken != null) tag.putString("broken", broken.name());
    }

    public void load(CompoundTag tag) {
        oil = tag.contains("oil") ? tag.getDouble("oil") : 1.0;
        dirty = tag.getDouble("dirty");
        wear = tag.getDouble("wear");
        inLoop = tag.getInt("inLoop");
        broken = null;
        if (tag.contains("broken")) {
            try {
                broken = Part.valueOf(tag.getString("broken"));
            } catch (IllegalArgumentException ignored) {
                broken = null;
            }
        }
    }
}
