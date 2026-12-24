package com.jambonbeurre78.mdg.process;

import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.machines.FuelSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

import java.util.ArrayList;
import java.util.List;

/**
 * What a refinery unit does per 1000 mB of its feed, for the recipe viewers (EMI, JEI): the fluids it takes in their
 * ratios, what it makes, its throughput and what drives it (energy or a Create shaft).
 */
public record RefineryRecipe(MachineType type, List<FuelSpec.FluidIn> fluidIns, List<Out> outs, int flow, int fe, float suPerRpm,
                             List<FuelSpec.ItemIn> itemIns) {
    public static final int BATCH = 1000;

    /** One output: a fluid or an item, per batch. */
    public record Out(Fluid fluid, ItemStack item, int amount) {
        public boolean isItem() { return item != null && !item.isEmpty(); }
    }

    public static List<RefineryRecipe> all() {
        List<RefineryRecipe> list = new ArrayList<>();
        for (RefineryUnit u : RefineryUnit.ALL) {
            if (u.special() == RefineryUnit.Special.STORE) continue;
            List<FuelSpec.FluidIn> ins = new ArrayList<>();
            List<FuelSpec.ItemIn> itemIns = new ArrayList<>();
            List<Out> outs = new ArrayList<>();
            for (RefineryUnit.Slot s : u.slots()) {
                int amount = Math.max(1, (int) Math.round(BATCH * s.ratio()));
                if (s.input() && s.isItem()) {
                    itemIns.add(new FuelSpec.ItemIn(s.key(), s.accepts(), amount));
                } else if (s.input()) {
                    if (!s.accepts().isEmpty()) ins.add(new FuelSpec.FluidIn(s.key(), s.accepts(), amount));
                } else if (s.isItem()) {
                    var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(s.item()));
                    outs.add(new Out(null, new ItemStack(item, amount), amount));
                } else if (s.fluid() != null) {
                    outs.add(new Out(s.fluid().get(), ItemStack.EMPTY, amount));
                }
            }
            if (ins.isEmpty() && itemIns.isEmpty() && outs.isEmpty()) continue;
            if (u.type() == com.jambonbeurre78.mdg.genset.MachineType.COKER) {
                // the residues first, then oil sludge on its own: more coke, less gas oil (the unit's yield for that feed)
                List<FuelSpec.FluidIn> resid = new ArrayList<>(), sludge = new ArrayList<>();
                for (FuelSpec.FluidIn fi : ins) {
                    resid.add(new FuelSpec.FluidIn(fi.key(), fi.accepted().stream().filter(a -> !a.endsWith("oil_sludge")).toList(), fi.amount()));
                    sludge.add(new FuelSpec.FluidIn(fi.key(), List.of("mekanismdieselgenerators:oil_sludge"), fi.amount()));
                }
                List<Out> sOuts = new ArrayList<>();
                for (Out o : outs) sOuts.add(new Out(o.fluid(), o.isItem() ? new ItemStack(o.item().getItem(), (int) Math.round(o.amount() * 1.6)) : ItemStack.EMPTY,
                        (int) Math.round(o.amount() * (o.isItem() ? 1.6 : 0.5))));
                list.add(new RefineryRecipe(u.type(), resid, outs, u.flow(), u.fe(), u.suPerRpm(), itemIns));
                list.add(new RefineryRecipe(u.type(), sludge, sOuts, u.flow(), u.fe(), u.suPerRpm(), itemIns));
                continue;
            }
            list.add(new RefineryRecipe(u.type(), ins, outs, u.flow(), u.fe(), u.suPerRpm(), itemIns));
        }
        return list;
    }
}
