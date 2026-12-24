package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Hot water (80 C) leaving the hot port of a genset, cooled back to water by the cooling tower; methane of the digester. */
public final class ModFluids {
    private ModFluids() {}

    public static final DeferredRegister<FluidType> FLUID_TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, MDG.MODID);
    public static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, MDG.MODID);

    public static final TagKey<Fluid> HOT_WATER_TAG = TagKey.create(Registries.FLUID, MDG.id("hot_water"));

    public static final DeferredHolder<FluidType, FluidType> HOT_WATER_TYPE = FLUID_TYPES.register("hot_water",
            () -> new FluidType(FluidType.Properties.create().temperature(353).density(972).viscosity(350)
                    .canSwim(true).canDrown(true).canExtinguish(true).supportsBoating(true)));

    public static final DeferredHolder<Fluid, BaseFlowingFluid.Source> HOT_WATER = FLUIDS.register("hot_water",
            () -> new BaseFlowingFluid.Source(props()));
    public static final DeferredHolder<Fluid, BaseFlowingFluid.Flowing> HOT_WATER_FLOWING = FLUIDS.register("flowing_hot_water",
            () -> new BaseFlowingFluid.Flowing(props()));

    /** Methane from the digester, used when no other mod gives one (Modern Industrialization does). Tagged c:methane. */
    public static final DeferredHolder<FluidType, FluidType> METHANE_TYPE = FLUID_TYPES.register("methane",
            () -> new FluidType(FluidType.Properties.create().temperature(300).density(-1).viscosity(10).lightLevel(0)));
    public static final DeferredHolder<Fluid, BaseFlowingFluid.Source> METHANE = FLUIDS.register("methane",
            () -> new BaseFlowingFluid.Source(methaneProps()));
    public static final DeferredHolder<Fluid, BaseFlowingFluid.Flowing> METHANE_FLOWING = FLUIDS.register("flowing_methane",
            () -> new BaseFlowingFluid.Flowing(methaneProps()));

    /** Compressed air of the starting air compressor (compat/create), for the engines that start on air. */
    public static final DeferredHolder<FluidType, FluidType> COMPRESSED_AIR_TYPE = FLUID_TYPES.register("compressed_air",
            () -> new FluidType(FluidType.Properties.create().temperature(300).density(-1).viscosity(5).lightLevel(0)));
    public static final DeferredHolder<Fluid, BaseFlowingFluid.Source> COMPRESSED_AIR = FLUIDS.register("compressed_air",
            () -> new BaseFlowingFluid.Source(airProps()));
    public static final DeferredHolder<Fluid, BaseFlowingFluid.Flowing> COMPRESSED_AIR_FLOWING = FLUIDS.register("flowing_compressed_air",
            () -> new BaseFlowingFluid.Flowing(airProps()));

    private static BaseFlowingFluid.Properties airProps() {
        return new BaseFlowingFluid.Properties(COMPRESSED_AIR_TYPE, COMPRESSED_AIR, COMPRESSED_AIR_FLOWING);
    }

    // ------------------------------------------------------------ fuels of the fuel production machines
    /** A fluid of the fuel chain: type, still and flowing fluid, tint for the client. */
    public record Fuel(String name, int tint, DeferredHolder<FluidType, FluidType> type,
                       DeferredHolder<Fluid, BaseFlowingFluid.Source> source,
                       DeferredHolder<Fluid, BaseFlowingFluid.Flowing> flowing) {}

    public static final java.util.Map<String, Fuel> FUELS = new java.util.LinkedHashMap<>();

    public static final Fuel CRUDE_OIL = fuel("crude_oil", 0xFF3B2E22, 1000);
    public static final Fuel DIESEL = fuel("diesel", 0xFFE0B040, 0);
    public static final Fuel GASOLINE = fuel("gasoline", 0xFFF0D890, 0);
    public static final Fuel KEROSENE = fuel("kerosene", 0xFFB8D8F0, 0);
    public static final Fuel HEAVY_FUEL = fuel("heavy_fuel", 0xFF5A3E22, 0);
    public static final Fuel VEGETABLE_OIL = fuel("vegetable_oil", 0xFFD8C030, 0);
    public static final Fuel BIODIESEL = fuel("biodiesel", 0xFFB8D040, 0);
    public static final Fuel ENGINE_OIL = fuel("engine_oil", 0xFFB07818, 0);
    /** Oil that has run through an engine (W50 oil outlet): cleaned back into engine oil by the lube oil separator. */
    public static final Fuel USED_ENGINE_OIL = fuel("used_engine_oil", 0xFF3C2C14, 0);
    // refinery: crude washed of its salt and water by the separator (the distillation column's feed), and what it spins out
    public static final Fuel DESALTED_CRUDE = fuel("desalted_crude", 0xFF4A3A28, 800);
    public static final Fuel OIL_SLUDGE = fuel("oil_sludge", 0xFF2A2620, 3000);
    // the refinery units' streams (process/RefineryUnit)
    public static final Fuel HOT_CRUDE = fuel("hot_crude", 0xFF6A4628, 400);
    public static final Fuel ATMOSPHERIC_RESIDUE = fuel("atmospheric_residue", 0xFF241A12, 4000);
    public static final Fuel VACUUM_RESIDUE = fuel("vacuum_residue", 0xFF141010, 6000);
    public static final Fuel NAPHTHA = fuel("naphtha", 0xFFE8E0B8, 0);
    public static final Fuel GAS_OIL = fuel("gas_oil", 0xFFC89040, 200);
    public static final Fuel VACUUM_GAS_OIL = fuel("vacuum_gas_oil", 0xFF9A6A30, 1200);
    public static final Fuel REFORMATE = fuel("reformate", 0xFFF0E070, 0);
    public static final Fuel REFINERY_GAS = fuel("refinery_gas", 0xFFD0D8C8, 0);
    public static final Fuel SOUR_GAS = fuel("sour_gas", 0xFFD8D890, 0);
    public static final Fuel HYDROGEN = fuel("hydrogen", 0xFFE8F0FF, 0);
    public static final Fuel COMPRESSED_HYDROGEN = fuel("compressed_hydrogen", 0xFFC8D8FF, 0);
    // offshore platform
    public static final Fuel DRILLING_MUD = fuel("drilling_mud", 0xFF8A7A5A, 2500);
    public static final Fuel HYDRAULIC_FLUID = fuel("hydraulic_fluid", 0xFFC03030, 200);
    public static final Fuel WET_GAS = fuel("wet_gas", 0xFFB8C8A0, 0);
    public static final Fuel DRY_GAS = fuel("dry_gas", 0xFFE8F0C0, 0);
    public static final Fuel COMPRESSED_GAS = fuel("compressed_gas", 0xFFD0E0A0, 0);
    public static final Fuel PRODUCED_WATER = fuel("produced_water", 0xFF6A6A4A, 300);
    public static final Fuel SEAWATER = fuel("seawater", 0xFF2A6A9A, 0);
    public static final Fuel INJECTION_WATER = fuel("injection_water", 0xFF4A8AB0, 0);
    // refinery, second lot (pack/src/refinery_new.py): gas treating, sour water, LPG, isomerate, steam, waste water
    public static final Fuel SOUR_WATER = fuel("sour_water", 0xFF8A9A6A, 0);
    public static final Fuel ACID_GAS = fuel("acid_gas", 0xFFE0D860, 0);
    public static final Fuel FUEL_GAS = fuel("fuel_gas", 0xFFC8E0E8, 0);
    public static final Fuel PROPANE = fuel("propane", 0xFFF0C8D0, 0);
    public static final Fuel BUTANE = fuel("butane", 0xFFE8D0F0, 0);
    public static final Fuel LIGHT_NAPHTHA = fuel("light_naphtha", 0xFFF4F0D0, 0);
    public static final Fuel ISOMERATE = fuel("isomerate", 0xFFF8E8A0, 0);
    /** Steam of the steam plant when no other mod gives one (Modern Industrialization does). Tagged c:steam. */
    public static final Fuel STEAM = fuel("steam", 0xFFF0F0F0, 0);
    public static final Fuel WASTE_WATER = fuel("waste_water", 0xFF5A6A5A, 100);
    // refinery, third lot (pack/src/refinery_new2.py): alkylate (gasoline blending stock), spent acid, jet fuel, treated tail gas
    public static final Fuel ALKYLATE = fuel("alkylate", 0xFFFCEFA8, 0);
    public static final Fuel SPENT_ACID = fuel("spent_acid", 0xFF6A5A3A, 300);
    public static final Fuel JET_FUEL = fuel("jet_fuel", 0xFFC8E4F4, 0);
    public static final Fuel TREATED_GAS = fuel("treated_gas", 0xFFD8DCDC, 0);
    /** Superheated steam of the steam station's boiler: only its turbine-generator sets get their full energy out of it (tagged
     *  c:steam, so other mods' turbines take it too, as ordinary steam). */
    public static final Fuel SUPERHEATED_STEAM = fuel("superheated_steam", 0xFFF8F4F0, 0);

    private static Fuel fuel(String name, int tint, int viscosityExtra) {
        DeferredHolder<FluidType, FluidType> type = FLUID_TYPES.register(name,
                () -> new FluidType(FluidType.Properties.create().density(850).viscosity(1500 + viscosityExtra)));
        BaseFlowingFluid.Properties[] props = new BaseFlowingFluid.Properties[1];
        @SuppressWarnings("unchecked")
        DeferredHolder<Fluid, BaseFlowingFluid.Source>[] src = new DeferredHolder[1];
        @SuppressWarnings("unchecked")
        DeferredHolder<Fluid, BaseFlowingFluid.Flowing>[] flow = new DeferredHolder[1];
        java.util.function.Supplier<BaseFlowingFluid.Properties> p = () -> {
            if (props[0] == null) props[0] = new BaseFlowingFluid.Properties(type, src[0], flow[0]);
            return props[0];
        };
        src[0] = FLUIDS.register(name, () -> new BaseFlowingFluid.Source(p.get()));
        flow[0] = FLUIDS.register("flowing_" + name, () -> new BaseFlowingFluid.Flowing(p.get()));
        Fuel f = new Fuel(name, tint, type, src[0], flow[0]);
        FUELS.put(name, f);
        return f;
    }

    private static BaseFlowingFluid.Properties methaneProps() {
        return new BaseFlowingFluid.Properties(METHANE_TYPE, METHANE, METHANE_FLOWING);
    }

    private static BaseFlowingFluid.Properties props() {
        return new BaseFlowingFluid.Properties(HOT_WATER_TYPE, HOT_WATER, HOT_WATER_FLOWING);
    }
}
