package com.jambonbeurre78.mdg.ore;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.MDG;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/**
 * Placed-feature filter: lets the ore of a metal generate only while its config switch (ores/generate_<metal>) is on.
 * Tin never generates when Mekanism is loaded: Mekanism's own tin ore is used then, and both share the c: tags.
 */
public final class OreEnabledFilter extends PlacementFilter {
    public static final DeferredRegister<PlacementModifierType<?>> TYPES = DeferredRegister.create(Registries.PLACEMENT_MODIFIER_TYPE, MDG.MODID);
    public static final MapCodec<OreEnabledFilter> CODEC = 
            com.mojang.serialization.Codec.STRING.fieldOf("metal").xmap(OreEnabledFilter::new, f -> f.metal);
    public static final Supplier<PlacementModifierType<OreEnabledFilter>> TYPE = TYPES.register("ore_enabled", () -> () -> CODEC);

    private static final boolean MEKANISM_TIN = net.neoforged.fml.ModList.get().isLoaded("mekanism");

    private final String metal;

    public OreEnabledFilter(String metal) { this.metal = metal; }

    @Override
    protected boolean shouldPlace(PlacementContext ctx, RandomSource random, BlockPos pos) {
        return generates(metal);
    }

    /** Whether the ore of this metal generates in the world (config switch, and tin left to Mekanism when it is loaded). */
    public static boolean generates(String metal) {
        if (MEKANISM_TIN && "tin".equals(metal)) return false;
        var v = Config.ORE_GENERATION.get(metal);
        if (v == null) return false;
        try {
            return v.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    @Override
    public PlacementModifierType<?> type() { return TYPE.get(); }
}
