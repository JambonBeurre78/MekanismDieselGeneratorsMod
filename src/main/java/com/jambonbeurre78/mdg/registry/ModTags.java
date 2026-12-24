package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * Tags and data maps for modpacks (KubeJS, datapacks). Fluids in {@code mekanismdieselgenerators:fuels/<machine>}
 * are accepted by that machine on top of its config list ({@code fuels/marine6_heavy}: heavy fuels of the marine
 * engine, {@code fuels/portable}: the portable genset); {@code lubricants} top up the engine oil.
 * The {@code fuel_energy} data map sets the FE per mB of a fluid, over the built-in table.
 */
public final class ModTags {
    private ModTags() {}

    public static TagKey<Fluid> fuels(String machine) {
        return TagKey.create(Registries.FLUID, MDG.id("fuels/" + machine));
    }

    public static TagKey<Fluid> fuels(MachineType type) { return fuels(type.id()); }

    public static final TagKey<Fluid> HEAVY_FUELS = fuels("marine6_heavy");
    public static final TagKey<Fluid> PORTABLE_FUELS = fuels("portable");
    /** Fuels every diesel engine burns besides its own list: gas oil (the base of No. 2 diesel) and kerosene. */
    public static final TagKey<Fluid> DIESEL_EXTRA = fuels("diesel_extra");
    /** What the refinery's separator washes: crude oil (ours and the other mods' through the common tag). */
    public static final TagKey<Fluid> SEPARATOR_FEED = TagKey.create(Registries.FLUID, net.minecraft.resources.ResourceLocation.parse("c:crude_oil"));
    public static final TagKey<Fluid> LUBRICANTS = TagKey.create(Registries.FLUID, MDG.id("lubricants"));

    public static final TagKey<Item> CONSTRUCTION_BLOCKS = TagKey.create(Registries.ITEM, MDG.id("construction_blocks"));
    public static final TagKey<Item> PORTS = TagKey.create(Registries.ITEM, MDG.id("ports"));
    public static final TagKey<Item> SPARE_PARTS = TagKey.create(Registries.ITEM, MDG.id("spare_parts"));
    /** Upgrades the fuel machines take, Mekanism-style (Mekanism's speed / energy upgrades by default). */
    public static final TagKey<Item> SPEED_UPGRADES = TagKey.create(Registries.ITEM, MDG.id("upgrades/speed"));
    public static final TagKey<Item> ENERGY_UPGRADES = TagKey.create(Registries.ITEM, MDG.id("upgrades/energy"));

    /** {"fe_per_mb": 4000} */
    public record FuelValue(double fePerMb) {
        public static final Codec<FuelValue> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.DOUBLE.fieldOf("fe_per_mb").forGetter(FuelValue::fePerMb)).apply(i, FuelValue::new));
    }

    public static final DataMapType<Fluid, FuelValue> FUEL_ENERGY = DataMapType.builder(MDG.id("fuel_energy"),
            Registries.FLUID, FuelValue.CODEC).synced(FuelValue.CODEC, false).build();

    public static void registerDataMaps(RegisterDataMapTypesEvent event) {
        event.register(FUEL_ENERGY);
    }
}
