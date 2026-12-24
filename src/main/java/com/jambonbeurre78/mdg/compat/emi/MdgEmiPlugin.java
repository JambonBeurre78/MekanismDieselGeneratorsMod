package com.jambonbeurre78.mdg.compat.emi;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.FuelEnergy;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.registry.ModDataComponents;
import com.jambonbeurre78.mdg.registry.ModItems;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.Comparison;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;
import java.util.Locale;

/**
 * EMI (optional, found by its entrypoint annotation only when EMI is installed): an "Engine fuel" category with one
 * page per engine and fuel it burns: the energy per mB, the engine's efficiency and its fuel use at full load. The
 * engine is shown as its machine blueprint: U on a blueprint lists the fuels of that engine only.
 */
@EmiEntrypoint
public final class MdgEmiPlugin implements EmiPlugin {
    static final EmiRecipeCategory FUEL = new EmiRecipeCategory(ResourceLocation.fromNamespaceAndPath(MDG.MODID, "engine_fuel"),
            EmiStack.of(blueprint(MachineType.GENSET6)));

    static ItemStack blueprint(MachineType t) {
        ItemStack s = new ItemStack(ModItems.BLUEPRINT.get());
        s.set(ModDataComponents.BLUEPRINT_MACHINE.get(), t.id());
        return s;
    }

    /** One category per fuel production machine, the machine as workstation. */
    static final java.util.Map<String, EmiRecipeCategory> MACHINES = new java.util.LinkedHashMap<>();

    @Override
    public void register(EmiRegistry registry) {
        registry.addCategory(FUEL);
        for (var holder : com.jambonbeurre78.mdg.registry.ModBlocks.FUEL_MACHINES) {
            String id = holder.getId().getPath();
            EmiRecipeCategory cat = new EmiRecipeCategory(ResourceLocation.fromNamespaceAndPath(MDG.MODID, id), EmiStack.of(holder.get()));
            MACHINES.put(id, cat);
            registry.addCategory(cat);
            registry.addWorkstation(cat, EmiStack.of(holder.get()));
            registry.addRecipe(new MachineRecipe(cat, com.jambonbeurre78.mdg.machines.FuelSpec.of(id)));
        }
        // the refinery units: one category each, a page of what it makes from 1000 mB of feed
        java.util.Map<String, EmiRecipeCategory> units = new java.util.HashMap<>();
        java.util.Map<String, Integer> pages = new java.util.HashMap<>();
        for (var r : com.jambonbeurre78.mdg.process.RefineryRecipe.all()) {
            String id = r.type().id();
            EmiRecipeCategory cat = units.computeIfAbsent(id, k -> {
                EmiRecipeCategory c = new EmiRecipeCategory(ResourceLocation.fromNamespaceAndPath(MDG.MODID, k), EmiStack.of(blueprint(r.type())));
                registry.addCategory(c);
                registry.addWorkstation(c, EmiStack.of(blueprint(r.type())));
                return c;
            });
            int n = pages.merge(id, 1, Integer::sum);        // a unit with several recipes: one id each
            registry.addRecipe(new RefineryPage(cat, r, ResourceLocation.fromNamespaceAndPath(MDG.MODID, "/refinery/" + id + (n > 1 ? "_" + n : ""))));
        }
        // blueprints differ only by their machine component: without this every engine's pages show for any blueprint
        // (and no workstations: pressing U on a workstation lists the whole category)
        registry.setDefaultComparison(EmiStack.of(ModItems.BLUEPRINT.get()), Comparison.compareComponents());
        for (MachineType t : MachineType.values()) {
            if (t.isProcess()) continue;
            for (Fluid f : BuiltInRegistries.FLUID) {
                if (f == Fluids.EMPTY || !f.isSource(f.defaultFluidState())) continue;
                FluidStack fs = new FluidStack(f, 1000);
                boolean light = GensetControllerBlockEntity.acceptsFuel(t, fs);
                boolean heavy = !light && GensetControllerBlockEntity.acceptsHeavyFuel(t, fs);
                if (light || heavy) registry.addRecipe(new FuelRecipe(t, f, heavy));
            }
        }
    }

    record FuelRecipe(MachineType type, Fluid fluid, boolean heavy) implements EmiRecipe {
        @Override public EmiRecipeCategory getCategory() { return FUEL; }

        @Override
        public ResourceLocation getId() {
            ResourceLocation f = BuiltInRegistries.FLUID.getKey(fluid);
            return ResourceLocation.fromNamespaceAndPath(MDG.MODID, "/fuel/" + type.id() + "/" + f.getNamespace() + "/" + f.getPath());
        }

        @Override public List<EmiIngredient> getInputs() { return List.of(EmiStack.of(fluid, 1000)); }
        @Override public List<EmiStack> getOutputs() { return List.of(); }
        @Override public List<EmiIngredient> getCatalysts() { return List.of(EmiStack.of(blueprint(type))); }
        @Override public int getDisplayWidth() { return 160; }
        @Override public int getDisplayHeight() { return 56; }
        @Override public boolean supportsRecipeTree() { return false; }

        @Override
        public void addWidgets(WidgetHolder w) {
            FluidStack fs = new FluidStack(fluid, 1000);
            String k = "emi.mekanismdieselgenerators.fuel.";
            w.addSlot(EmiStack.of(fluid, 1000), 0, 0);
            w.addSlot(EmiStack.of(blueprint(type)), 0, 20).catalyst(true);
            int c = 0x404040;
            w.addText(fit(Component.translatable("machine.mekanismdieselgenerators." + type.id())), 22, 1, c, false);
            w.addText(Component.translatable(k + "output", fmt(GensetControllerBlockEntity.ratedFe(type))), 22, 12, c, false);
            w.addText(Component.translatable(k + "rate", fmt1(GensetControllerBlockEntity.fullLoadFuelRate(type, fs))), 22, 23, c, false);
            w.addText(Component.translatable(k + "energy", fmt(FuelEnergy.of(fs)), String.format(Locale.ROOT, "%.0f", 100 * com.jambonbeurre78.mdg.genset.FuelTable.efficiency(fs, type.kind))), 22, 34, c, false);
            if (heavy) w.addText(fit(Component.translatable(k + "heavy")), 22, 45, 0x8B4513, false);
        }
    }

    /** A batch of a fuel production machine: inputs, outputs, energy and time. */
    record MachineRecipe(EmiRecipeCategory cat, com.jambonbeurre78.mdg.machines.FuelSpec spec) implements EmiRecipe {
        @Override public EmiRecipeCategory getCategory() { return cat; }

        @Override public ResourceLocation getId() { return ResourceLocation.fromNamespaceAndPath(MDG.MODID, "/machine/" + spec.id()); }

        @Override
        public List<EmiIngredient> getInputs() {
            List<EmiIngredient> l = new java.util.ArrayList<>();
            for (var in : spec.fluidIns()) {
                List<EmiStack> st = new java.util.ArrayList<>();
                for (Fluid f : BuiltInRegistries.FLUID)
                    if (f != Fluids.EMPTY && f.isSource(f.defaultFluidState()) && in.accepts(new FluidStack(f, 1))) st.add(EmiStack.of(f, in.amount()));
                l.add(EmiIngredient.of(st));
            }
            if (spec.itemIn() != null) {
                List<EmiStack> st = new java.util.ArrayList<>();
                for (var item : BuiltInRegistries.ITEM) {
                    ItemStack is = new ItemStack(item, spec.itemIn().count());
                    if (spec.itemIn().accepts(is)) st.add(EmiStack.of(is));
                }
                l.add(EmiIngredient.of(st));
            }
            return l;
        }

        @Override
        public List<EmiStack> getOutputs() {
            List<EmiStack> l = new java.util.ArrayList<>();
            for (var o : spec.fluidOuts()) l.add(EmiStack.of(o.fluid(), o.amount()));
            if (spec.itemOut() != null) l.add(EmiStack.of(new ItemStack(spec.itemOut().item().get(), spec.itemOut().count())));
            return l;
        }

        private com.jambonbeurre78.mdg.client.gui.FuelRecipeArt.Layout layout() {
            return com.jambonbeurre78.mdg.client.gui.FuelRecipeArt.layout(spec);
        }

        @Override public int getDisplayWidth() { return layout().width(); }

        @Override public int getDisplayHeight() { return com.jambonbeurre78.mdg.client.gui.FuelRecipeArt.HEIGHT; }

        @Override
        public void addWidgets(WidgetHolder w) {
            var lay = layout();
            int cap = com.jambonbeurre78.mdg.client.gui.FuelRecipeArt.capacity(spec);
            w.addDrawable(0, 0, lay.width(), getDisplayHeight(), (g, mx, my, d) -> com.jambonbeurre78.mdg.client.gui.FuelRecipeArt.drawBack(g, spec, lay));
            List<EmiIngredient> in = getInputs();
            List<EmiStack> out = getOutputs();
            for (var b : lay.boxes()) {
                int k = b.input() ? b.index() + (b.kind() == 1 ? spec.fluidIns().size() : 0) : b.index() + (b.kind() == 3 ? spec.fluidOuts().size() : 0);
                EmiIngredient ing = b.input() ? in.get(k) : out.get(k);
                // a full gauge per fluid, as on Mekanism's pages; EMI draws a tank's fluid 1 px inside the rectangle
                // given, so the tank is the gauge's outer frame and the fluid fills exactly its inside
                long full = b.kind() == 0 ? spec.fluidIns().get(b.index()).amount() : b.kind() == 2 ? spec.fluidOuts().get(b.index()).amount() : cap;
                var slot = b.fluid() ? w.addTank(ing, b.x() - 1, b.y() - 1, b.w() + 2, b.h() + 2, (int) full) : w.addSlot(ing, b.x() - 1, b.y() - 1);
                slot.drawBack(false).appendTooltip(com.jambonbeurre78.mdg.client.gui.FuelRecipeArt.amountLine(b, spec));
                if (!b.input()) slot.recipeContext(this);
            }
            w.addDrawable(0, 0, lay.width(), getDisplayHeight(), (g, mx, my, d) -> com.jambonbeurre78.mdg.client.gui.FuelRecipeArt.drawFront(g, spec, lay));
            w.addTooltipText(List.of(com.jambonbeurre78.mdg.client.gui.FuelRecipeArt.energyLine(spec)), lay.powerX(), 0, lay.width() - lay.powerX(),
                    getDisplayHeight());
        }
    }

    /** A refinery unit: its inputs in ratio, its outputs, throughput and drive, per 1000 mB of feed. */
    record RefineryPage(EmiRecipeCategory cat, com.jambonbeurre78.mdg.process.RefineryRecipe r, ResourceLocation id) implements EmiRecipe {
        @Override public EmiRecipeCategory getCategory() { return cat; }

        @Override public ResourceLocation getId() { return id; }

        @Override
        public List<EmiIngredient> getInputs() {
            List<EmiIngredient> l = new java.util.ArrayList<>();
            for (var in : r.fluidIns()) {
                List<EmiStack> st = new java.util.ArrayList<>();
                for (Fluid f : BuiltInRegistries.FLUID)
                    if (f != Fluids.EMPTY && f.isSource(f.defaultFluidState()) && in.accepts(new FluidStack(f, 1))) st.add(EmiStack.of(f, in.amount()));
                l.add(EmiIngredient.of(st));
            }
            for (var in : r.itemIns()) {
                List<EmiStack> st = new java.util.ArrayList<>();
                for (var it : BuiltInRegistries.ITEM)
                    if (in.accepts(new net.minecraft.world.item.ItemStack(it))) st.add(EmiStack.of(new net.minecraft.world.item.ItemStack(it, in.count())));
                l.add(EmiIngredient.of(st));
            }
            return l;
        }

        @Override
        public List<EmiStack> getOutputs() {
            List<EmiStack> l = new java.util.ArrayList<>();
            for (var o : r.outs()) l.add(o.isItem() ? EmiStack.of(o.item()) : EmiStack.of(o.fluid(), o.amount()));
            return l;
        }

        @Override public List<EmiIngredient> getCatalysts() { return List.of(EmiStack.of(blueprint(r.type()))); }

        private int rows() { return Math.max(1, Math.max(r.fluidIns().size() + r.itemIns().size(), r.outs().size())); }

        @Override public int getDisplayWidth() { return 170; }

        @Override public int getDisplayHeight() { return Math.max(rows() * 18, 56) + 2; }

        @Override
        public void addWidgets(WidgetHolder w) {
            List<EmiIngredient> in = getInputs();
            List<EmiStack> out = getOutputs();
            String k = "emi.mekanismdieselgenerators.refinery.";
            for (int i = 0; i < in.size(); i++) w.addSlot(in.get(i), 0, i * 18);
            w.addTexture(com.jambonbeurre78.mdg.compat.emi.MdgEmiPlugin.ARROW, 22, 0 + 1);
            for (int i = 0; i < out.size(); i++) w.addSlot(out.get(i), 46, i * 18).recipeContext(this);
            w.addSlot(EmiStack.of(blueprint(r.type())), 0, rows() * 18 + 2).catalyst(true);
            int c = 0x404040, x = 70;
            w.addText(fit(Component.translatable("machine.mekanismdieselgenerators." + r.type().id())), x, 1, c, false);
            w.addText(Component.translatable(k + "batch", com.jambonbeurre78.mdg.process.RefineryRecipe.BATCH), x, 12, c, false);
            w.addText(Component.translatable(k + "flow", r.flow()), x, 23, c, false);
            if (r.suPerRpm() > 0) w.addText(Component.translatable(k + "shaft", fmt(r.suPerRpm() * 256)), x, 34, 0x2F5F8F, false);
            if (r.fe() > 0) w.addText(Component.translatable(k + "energy", fmt(r.fe())), x, r.suPerRpm() > 0 ? 45 : 34, c, false);
            var unit = com.jambonbeurre78.mdg.process.RefineryUnit.of(r.type());
            if (unit != null && unit.feOutput() > 0) w.addText(Component.translatable(k + "generates", fmt(unit.feOutput())), x, 34, 0x2F7F2F, false);
        }
    }

    /** Cuts a line to the recipe's width (long translated machine names). */
    private static FormattedCharSequence fit(Component text) {
        Font font = Minecraft.getInstance().font;
        int max = 160 - 22;
        if (font.width(text) <= max) return text.getVisualOrderText();
        return Language.getInstance().getVisualOrder(FormattedText.composite(
                font.substrByWidth(text, max - font.width("...")), FormattedText.of("...")));
    }

    static final dev.emi.emi.api.render.EmiTexture ARROW = dev.emi.emi.api.render.EmiTexture.EMPTY_ARROW;

    private static String fmt(double v) { return String.format(Locale.ROOT, "%,.0f", v).replace(',', ' '); }
    private static String fmt1(double v) { return String.format(Locale.ROOT, v < 10 ? "%.2f" : "%.1f", v); }
}
