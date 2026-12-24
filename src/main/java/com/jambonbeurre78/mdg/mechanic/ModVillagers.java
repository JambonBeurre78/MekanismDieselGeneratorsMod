package com.jambonbeurre78.mdg.mechanic;

import com.google.common.collect.ImmutableSet;
import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.BasicItemListing;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * The mechanic: a villager profession whose workstation is the mechanic workbench. The villager itself is driven by the
 * workbench's block entity ({@link MechanicWorkbenchBlockEntity}); the trades sell the parts it repairs engines with.
 */
public final class ModVillagers {
    private ModVillagers() {}

    public static final DeferredRegister<PoiType> POI_TYPES = DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, MDG.MODID);
    public static final DeferredRegister<VillagerProfession> PROFESSIONS = DeferredRegister.create(Registries.VILLAGER_PROFESSION, MDG.MODID);

    public static final DeferredHolder<PoiType, PoiType> MECHANIC_POI = POI_TYPES.register("mechanic",
            () -> new PoiType(ImmutableSet.copyOf(ModBlocks.MECHANIC_WORKBENCH.get().getStateDefinition().getPossibleStates()), 1, 1));

    public static final DeferredHolder<VillagerProfession, VillagerProfession> MECHANIC = PROFESSIONS.register("mechanic",
            () -> new VillagerProfession("mechanic", h -> h.is(MECHANIC_POI.getKey()), h -> h.is(MECHANIC_POI.getKey()),
                    ImmutableSet.of(), ImmutableSet.of(), SoundEvents.ANVIL_USE));

    public static final DeferredHolder<PoiType, PoiType> OPERATOR_POI = POI_TYPES.register("operator",
            () -> new PoiType(ImmutableSet.copyOf(ModBlocks.CONTROL_DESK.get().getStateDefinition().getPossibleStates()), 1, 1));

    public static final DeferredHolder<VillagerProfession, VillagerProfession> OPERATOR = PROFESSIONS.register("operator",
            () -> new VillagerProfession("operator", h -> h.is(OPERATOR_POI.getKey()), h -> h.is(OPERATOR_POI.getKey()),
                    ImmutableSet.of(), ImmutableSet.of(), SoundEvents.UI_BUTTON_CLICK.value()));

    /** Ticks a repair takes at each villager level (novice .. master): 10 s down to 4 s. */
    public static final int[] MECHANIC_WORK_TICKS = {200, 160, 120, 100, 80};
    /** Ticks an operator's round takes at each villager level: 8 s down to 3 s. */
    public static final int[] OPERATOR_WORK_TICKS = {160, 120, 90, 70, 60};

    public static void onTrades(VillagerTradesEvent event) {
        if (event.getType() == OPERATOR.get()) { operatorTrades(event); return; }
        if (event.getType() != MECHANIC.get()) return;
        var t = event.getTrades();
        // novice
        t.get(1).add(new BasicItemListing(new ItemStack(Items.IRON_INGOT, 9), new ItemStack(Items.EMERALD), 16, 2, 0.05f));
        t.get(1).add(new BasicItemListing(new ItemStack(Items.EMERALD, 3), new ItemStack(ModItems.ENGINE_OIL.get(), 2), 12, 1, 0.05f));
        // apprentice
        t.get(2).add(new BasicItemListing(new ItemStack(Items.COPPER_INGOT, 12), new ItemStack(Items.EMERALD), 16, 5, 0.05f));
        t.get(2).add(new BasicItemListing(new ItemStack(Items.EMERALD, 4), new ItemStack(ModItems.CONNECTING_ROD.get()), 12, 5, 0.05f));
        t.get(2).add(new BasicItemListing(new ItemStack(Items.EMERALD, 4), new ItemStack(ModItems.ENGINE_PISTON.get()), 12, 5, 0.05f));
        // journeyman
        t.get(3).add(new BasicItemListing(new ItemStack(Items.EMERALD, 6), new ItemStack(ModItems.WATER_PUMP.get()), 8, 10, 0.05f));
        t.get(3).add(new BasicItemListing(new ItemStack(Items.IRON_BLOCK), new ItemStack(Items.EMERALD, 7), 12, 10, 0.05f));
        // expert
        t.get(4).add(new BasicItemListing(new ItemStack(Items.EMERALD, 8), new ItemStack(ModItems.FUEL_PUMP.get()), 8, 15, 0.05f));
        t.get(4).add(new BasicItemListing(new ItemStack(Items.GOLD_INGOT, 6), new ItemStack(Items.EMERALD, 2), 12, 15, 0.05f));
        // master
        t.get(5).add(new BasicItemListing(new ItemStack(Items.EMERALD, 24), new ItemStack(ModItems.BLUEPRINT.get()), 2, 30, 0.1f));
        t.get(5).add(new BasicItemListing(new ItemStack(Items.EMERALD, 12), new ItemStack(ModBlocks.MECHANIC_WORKBENCH.get()), 4, 30, 0.05f));
    }

    /** Parts the workbench is stocked with by {@link MechanicWorkbenchBlockEntity#fillDefaultStock}. */
    public static List<ItemStack> defaultStock() {
        return List.of(new ItemStack(ModItems.ENGINE_PISTON.get(), 2), new ItemStack(ModItems.CONNECTING_ROD.get(), 2),
                new ItemStack(ModItems.WATER_PUMP.get()), new ItemStack(ModItems.FUEL_PUMP.get()), new ItemStack(ModItems.ENGINE_OIL.get(), 8));
    }

    /** The refinery operator buys what a plant eats (coal, redstone, its own coke and sulphur) and sells safety gear and know-how. */
    private static void operatorTrades(VillagerTradesEvent event) {
        var t = event.getTrades();
        // novice
        t.get(1).add(new BasicItemListing(new ItemStack(Items.COAL, 15), new ItemStack(Items.EMERALD), 16, 2, 0.05f));
        t.get(1).add(new BasicItemListing(new ItemStack(Items.EMERALD, 5), new ItemStack(ModItems.EAR_DEFENDERS.get()), 8, 1, 0.05f));
        // apprentice
        t.get(2).add(new BasicItemListing(new ItemStack(Items.REDSTONE, 12), new ItemStack(Items.EMERALD), 16, 5, 0.05f));
        t.get(2).add(new BasicItemListing(new ItemStack(ModItems.PETROLEUM_COKE.get(), 8), new ItemStack(Items.EMERALD), 16, 5, 0.05f));
        // journeyman
        t.get(3).add(new BasicItemListing(new ItemStack(ModItems.SULFUR.get(), 10), new ItemStack(Items.EMERALD), 12, 10, 0.05f));
        t.get(3).add(new BasicItemListing(new ItemStack(Items.EMERALD, 3), new ItemStack(ModItems.SULFUR_GRANULES.get(), 8), 12, 10, 0.05f));
        // expert
        t.get(4).add(new BasicItemListing(new ItemStack(Items.REDSTONE_BLOCK, 3), new ItemStack(Items.EMERALD, 4), 12, 15, 0.05f));
        t.get(4).add(new BasicItemListing(new ItemStack(Items.EMERALD, 10), new ItemStack(ModItems.HV_WIRE.get(), 4), 8, 15, 0.05f));
        // master
        t.get(5).add(new BasicItemListing(new ItemStack(Items.EMERALD, 24), new ItemStack(ModItems.BLUEPRINT.get()), 2, 30, 0.1f));
        t.get(5).add(new BasicItemListing(new ItemStack(Items.EMERALD, 14), new ItemStack(ModBlocks.CONTROL_DESK.get()), 4, 30, 0.05f));
    }
}
