package com.jambonbeurre78.mdg.machines;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.registry.ModFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * What a fuel production machine does: its inputs (fluids taken by tag or id, one item input), one batch every
 * {@code ticks} ticks at {@code fePerTick}, and its outputs. Outputs go to the fluid of the common tag ({@code c:diesel},
 * ...) from the first mod of {@link #PREFERRED} that has one, so a pack with PneumaticCraft or Modern
 * Industrialization keeps a single diesel; our own fluid otherwise.
 * <p>
 * Ports sit on the port frames of the model (facing north, cells as in FuelMachineBlock): inputs and energy go in
 * through every port, each output comes out of its own port only (and is pushed into what is connected there).
 */
public record FuelSpec(String id, List<FluidIn> fluidIns, @Nullable ItemIn itemIn, int fePerTick, int ticks,
                       List<FluidOut> fluidOuts, @Nullable ItemOut itemOut, List<Port> ports) {

    /** Fluid input: accepted fluids as "#tag" or "namespace:id", amount per batch. */
    public record FluidIn(String key, List<String> accepted, int amount) {
        public boolean accepts(FluidStack s) {
            if (s.isEmpty()) return false;
            ResourceLocation id = BuiltInRegistries.FLUID.getKey(s.getFluid());
            for (String a : accepted) {
                if (a.startsWith("#")) {
                    if (s.is(TagKey.create(Registries.FLUID, ResourceLocation.parse(a.substring(1))))) return true;
                } else if (id.toString().equals(a)) return true;
            }
            return false;
        }
    }

    /** Item input: accepted items as "#tag" or "namespace:id". */
    public record ItemIn(String key, List<String> accepted, int count) {
        public boolean accepts(ItemStack s) {
            if (s.isEmpty()) return false;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(s.getItem());
            for (String a : accepted) {
                if (a.startsWith("#")) {
                    if (s.is(TagKey.create(Registries.ITEM, ResourceLocation.parse(a.substring(1))))) return true;
                } else if (id.toString().equals(a)) return true;
            }
            return false;
        }
    }

    /** Fluid output: common tag (c:...), our own fluid if no other mod has one, amount per batch. */
    public record FluidOut(String key, String tag, ModFluids.Fuel own, int amount) {
        public Fluid fluid() { return pick(tag, own); }
    }

    public record ItemOut(String key, Supplier<? extends Item> item, int count) {}

    /**
     * A port: cell offset (machine facing north), face, and what it does by default (-1: input, -2: off, ITEM_OUT: the
     * item output, else the fluid output index). The player can change it in the screen (FuelMachineBlockEntity.mode).
     */
    public record Port(BlockPos cell, Direction face, int out) {}

    public static final int ITEM_OUT = 100;
    static final List<String> PREFERRED = List.of("pneumaticcraft", "modern_industrialization", "createdieselgenerators",
            "tfmg");

    private static final java.util.Map<String, Fluid> PICKED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Source fluid of a tag from the first preferred mod, else any, else ours. Resolved once tags are loaded. */
    public static Fluid pick(String tag, ModFluids.Fuel own) {
        Fluid cached = PICKED.get(tag);
        if (cached != null) return cached;
        TagKey<Fluid> key = TagKey.create(Registries.FLUID, ResourceLocation.parse(tag));
        Fluid best = null;
        int bestRank = Integer.MAX_VALUE;
        boolean bound = false;
        for (var h : BuiltInRegistries.FLUID.getTagOrEmpty(key)) {
            bound = true;
            Fluid f = h.value();
            if (f == Fluids.EMPTY || (f instanceof FlowingFluid ff && f != ff.getSource())) continue;
            String ns = BuiltInRegistries.FLUID.getKey(f).getNamespace();
            int rank = PREFERRED.indexOf(ns);
            if (rank < 0) rank = ns.equals(MDG.MODID) ? PREFERRED.size() + 1 : PREFERRED.size();   // other mods before ours
            if (rank < bestRank) { best = f; bestRank = rank; }
        }
        if (best == null) best = own.source().get();
        if (bound) PICKED.put(tag, best);                 // tags not loaded yet: ask again later
        return best;
    }

    /** Called when tags reload. */
    public static void clearPicks() { PICKED.clear(); }

    // ------------------------------------------------------------------ the four machines
    // port frames of the More Machine large machines (facing north = front)
    private static Port p(int x, int y, int z, Direction d, int out) { return new Port(new BlockPos(x, y, z), d, out); }

    private static List<Port> standardPorts(int back1, int back2, int back3, int east, int west) {
        return List.of(p(-1, 0, -1, Direction.NORTH, -1), p(1, 0, -1, Direction.NORTH, -1),
                p(-1, 0, 1, Direction.SOUTH, back1), p(0, 0, 1, Direction.SOUTH, back2), p(1, 0, 1, Direction.SOUTH, back3),
                p(1, 0, 1, Direction.EAST, east), p(-1, 0, 1, Direction.WEST, west));
    }

    public static final FuelSpec REFINERY = new FuelSpec("refinery",
            List.of(new FluidIn("crude", List.of("#c:crude_oil", "#c:oil", "mekanismdieselgenerators:desalted_crude", "pneumaticcraft:oil",
                    "modern_industrialization:crude_oil"), 250)),
            null, 5000, 20,
            List.of(new FluidOut("diesel", "c:diesel", ModFluids.DIESEL, 40),
                    new FluidOut("gasoline", "c:gasoline", ModFluids.GASOLINE, 25),
                    new FluidOut("kerosene", "c:kerosene", ModFluids.KEROSENE, 20),
                    new FluidOut("heavy_fuel", "c:heavy_fuel", ModFluids.HEAVY_FUEL, 15)),
            // outputs on ports that do not touch each other: pipes laid side by side join into one network
            null, standardPorts(0, -2, 2, 3, 1));

    public static final FuelSpec OIL_PRESS = new FuelSpec("oil_press", List.of(),
            new ItemIn("seeds", List.of("#c:seeds", "minecraft:wheat_seeds", "minecraft:beetroot_seeds", "minecraft:melon_seeds",
                    "minecraft:pumpkin_seeds", "minecraft:torchflower_seeds"), 2),
            160, 20,
            List.of(new FluidOut("vegetable_oil", "c:vegetable_oil", ModFluids.VEGETABLE_OIL, 75)),
            new ItemOut("press_cake", com.jambonbeurre78.mdg.registry.ModItems.PRESS_CAKE, 1),
            standardPorts(ITEM_OUT, 0, 0, 0, 0));

    public static final FuelSpec BIODIESEL = new FuelSpec("biodiesel_reactor",
            List.of(new FluidIn("vegetable_oil", List.of("#c:vegetable_oil", "#c:plantoil", "#c:seed_oil", "pneumaticcraft:vegetable_oil"), 100),
                    new FluidIn("ethanol", List.of("#c:ethanol", "#c:bioethanol", "#c:methanol", "pneumaticcraft:ethanol"), 20)),
            null, 320, 20,
            List.of(new FluidOut("biodiesel", "c:biodiesel", ModFluids.BIODIESEL, 100)),
            null, standardPorts(0, 0, 0, 0, 0));

    public static final FuelSpec OIL_BLENDER = new FuelSpec("oil_blender",
            List.of(new FluidIn("heavy_fuel", List.of("#c:heavy_fuel", "#c:fuel_oil", "#c:crude_oil", "modern_industrialization:heavy_fuel",
                    "pneumaticcraft:oil"), 100)),
            new ItemIn("additive", List.of("#c:dusts/sulfur", "#c:dusts/redstone", "#c:dusts/coal", "minecraft:redstone"), 1),
            240, 40,
            List.of(new FluidOut("engine_oil", "c:lubrication_oil", ModFluids.ENGINE_OIL, 100)),
            null,
            // the condensentrator has its side ports in the middle row, one block up
            List.of(p(-1, 0, 1, Direction.SOUTH, 0), p(0, 0, 1, Direction.SOUTH, 0), p(1, 0, 1, Direction.SOUTH, 0),
                    p(1, 1, 0, Direction.EAST, -1), p(-1, 1, 0, Direction.WEST, -1)));

    /**
     * Oil pumpjack: no input but energy; each batch pumps up to 150 mB of crude oil, times the deposit of its chunk
     * (OilDeposit). Its back ports give the crude, the front and side ports take the energy.
     */
    public static final FuelSpec PUMPJACK = new FuelSpec("oil_pumpjack", List.of(), null, 400, 20,
            List.of(new FluidOut("crude", "c:crude_oil", ModFluids.CRUDE_OIL, 150)), null, standardPorts(0, -2, 0, -1, -1));

    /** Whether the machine pumps from the ground (its output depends on the chunk's oil deposit). */
    public boolean pumpsOil() { return this == PUMPJACK; }

    public static FuelSpec of(String id) {
        return switch (id) {
            case "oil_pumpjack" -> PUMPJACK;
            case "refinery" -> REFINERY;
            case "oil_press" -> OIL_PRESS;
            case "biodiesel_reactor" -> BIODIESEL;
            default -> OIL_BLENDER;
        };
    }
}
