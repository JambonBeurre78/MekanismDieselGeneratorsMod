package com.jambonbeurre78.mdg.compat.jei;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.client.gui.FuelRecipeArt;
import com.jambonbeurre78.mdg.genset.FuelEnergy;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.machines.FuelSpec;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModDataComponents;
import com.jambonbeurre78.mdg.registry.ModItems;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * JEI (optional, found by its annotation only when JEI is installed): the fuel machines' batches and the engine fuel
 * pages, drawn like the EMI ones (FuelRecipeArt). Skipped when EMI is installed too: EMI shows JEI plugins' pages as
 * well, and has its own (compat/emi).
 */
@JeiPlugin
public final class MdgJeiPlugin implements IModPlugin {
    private static final Map<String, RecipeType<com.jambonbeurre78.mdg.process.RefineryRecipe>> REFINERY_TYPES = new LinkedHashMap<>();
    private static final Map<String, RecipeType<FuelSpec>> MACHINE_TYPES = new LinkedHashMap<>();
    static final RecipeType<EngineFuel> ENGINE_FUEL = RecipeType.create(MDG.MODID, "engine_fuel", EngineFuel.class);

    record EngineFuel(MachineType type, Fluid fluid, boolean heavy) {}

    private static boolean emi() { return ModList.get().isLoaded("emi"); }

    @Override
    public ResourceLocation getPluginUid() { return MDG.id("jei"); }

    @Override
    public void registerCategories(IRecipeCategoryRegistration reg) {
        if (emi()) return;
        var gui = reg.getJeiHelpers().getGuiHelper();
        for (var holder : ModBlocks.FUEL_MACHINES) {
            String id = holder.getId().getPath();
            RecipeType<FuelSpec> type = RecipeType.create(MDG.MODID, id, FuelSpec.class);
            MACHINE_TYPES.put(id, type);
            reg.addRecipeCategories(new MachineCategory(type, holder.get().getName(), gui.createDrawableItemStack(new ItemStack(holder.get()))));
        }
        reg.addRecipeCategories(new FuelCategory(gui.createDrawableItemStack(blueprint(MachineType.GENSET6))));
        // one category per unit, however many recipes it has (the coker has two): JEI refuses a second category of a type, and
        // the exception left out every unit after it
        REFINERY_TYPES.clear();
        for (var r : com.jambonbeurre78.mdg.process.RefineryRecipe.all()) {
            if (REFINERY_TYPES.containsKey(r.type().id())) continue;
            RecipeType<com.jambonbeurre78.mdg.process.RefineryRecipe> type = RecipeType.create(MDG.MODID, r.type().id(), com.jambonbeurre78.mdg.process.RefineryRecipe.class);
            REFINERY_TYPES.put(r.type().id(), type);
            reg.addRecipeCategories(new RefineryCategory(type, gui.createDrawableItemStack(blueprint(r.type()))));
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration reg) {
        if (emi()) return;
        for (var e : MACHINE_TYPES.entrySet()) reg.addRecipes(e.getValue(), List.of(FuelSpec.of(e.getKey())));
        List<EngineFuel> fuels = new ArrayList<>();
        for (MachineType t : MachineType.values()) {
            if (t.isProcess()) continue;
            for (Fluid f : BuiltInRegistries.FLUID) {
                if (f == Fluids.EMPTY || !f.isSource(f.defaultFluidState())) continue;
                FluidStack fs = new FluidStack(f, 1000);
                boolean light = GensetControllerBlockEntity.acceptsFuel(t, fs);
                boolean heavy = !light && GensetControllerBlockEntity.acceptsHeavyFuel(t, fs);
                if (light || heavy) fuels.add(new EngineFuel(t, f, heavy));
            }
        }
        reg.addRecipes(ENGINE_FUEL, fuels);
        for (var r : com.jambonbeurre78.mdg.process.RefineryRecipe.all()) reg.addRecipes(REFINERY_TYPES.get(r.type().id()), List.of(r));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration reg) {
        if (emi()) return;
        for (var e : REFINERY_TYPES.entrySet()) reg.addRecipeCatalyst(blueprint(MachineType.valueOf(e.getKey().toUpperCase(Locale.ROOT))), e.getValue());
        for (var holder : ModBlocks.FUEL_MACHINES) {
            RecipeType<FuelSpec> type = MACHINE_TYPES.get(holder.getId().getPath());
            if (type != null) reg.addRecipeCatalyst(new ItemStack(holder.get()), type);
        }
    }

    static ItemStack blueprint(MachineType t) {
        ItemStack s = new ItemStack(ModItems.BLUEPRINT.get());
        s.set(ModDataComponents.BLUEPRINT_MACHINE.get(), t.id());
        return s;
    }

    // ------------------------------------------------------------------ fuel machines
    private record MachineCategory(RecipeType<FuelSpec> type, Component title, IDrawable icon) implements IRecipeCategory<FuelSpec> {
        @Override public RecipeType<FuelSpec> getRecipeType() { return type; }

        @Override public Component getTitle() { return title; }

        @Override public IDrawable getIcon() { return icon; }

        @Override public int getWidth() { return FuelRecipeArt.layout(FuelSpec.of(type.getUid().getPath())).width(); }

        @Override public int getHeight() { return FuelRecipeArt.HEIGHT; }

        @Override
        public void setRecipe(IRecipeLayoutBuilder b, FuelSpec spec, IFocusGroup focuses) {
            var lay = FuelRecipeArt.layout(spec);
            for (var box : lay.boxes()) {
                IRecipeSlotBuilder s = b.addSlot(box.input() ? RecipeIngredientRole.INPUT : RecipeIngredientRole.OUTPUT, box.x(), box.y());
                switch (box.kind()) {
                    case 0 -> {
                        var in = spec.fluidIns().get(box.index());
                        for (Fluid f : BuiltInRegistries.FLUID)
                            if (f != Fluids.EMPTY && f.isSource(f.defaultFluidState()) && in.accepts(new FluidStack(f, 1))) s.addFluidStack(f, in.amount());
                        s.setFluidRenderer(in.amount(), false, box.w(), box.h());
                    }
                    case 2 -> {
                        var out = spec.fluidOuts().get(box.index());
                        s.addFluidStack(out.fluid(), out.amount());
                        s.setFluidRenderer(out.amount(), false, box.w(), box.h());
                    }
                    case 1 -> {
                        List<ItemStack> items = new ArrayList<>();
                        for (var item : BuiltInRegistries.ITEM) {
                            ItemStack is = new ItemStack(item, spec.itemIn().count());
                            if (spec.itemIn().accepts(is)) items.add(is);
                        }
                        s.setPosition(box.x(), box.y()).addItemStacks(items);
                    }
                    default -> s.addItemStack(new ItemStack(spec.itemOut().item().get(), spec.itemOut().count()));
                }
                Component line = FuelRecipeArt.amountLine(box, spec);
                s.addRichTooltipCallback((view, tip) -> tip.add(line));
            }
        }

        @Override
        public void draw(FuelSpec spec, IRecipeSlotsView view, GuiGraphics g, double mx, double my) {
            var lay = FuelRecipeArt.layout(spec);
            FuelRecipeArt.drawBack(g, spec, lay);
            FuelRecipeArt.drawFront(g, spec, lay);
        }

        @Override
        public void getTooltip(mezz.jei.api.gui.builder.ITooltipBuilder tip, FuelSpec spec, IRecipeSlotsView view, double mx, double my) {
            var lay = FuelRecipeArt.layout(spec);
            if (mx >= lay.powerX()) tip.add(FuelRecipeArt.energyLine(spec));
        }
    }

    // ------------------------------------------------------------------ refinery units
    private record RefineryCategory(RecipeType<com.jambonbeurre78.mdg.process.RefineryRecipe> type, IDrawable icon)
            implements IRecipeCategory<com.jambonbeurre78.mdg.process.RefineryRecipe> {
        @Override public RecipeType<com.jambonbeurre78.mdg.process.RefineryRecipe> getRecipeType() { return type; }

        @Override public Component getTitle() { return Component.translatable("machine.mekanismdieselgenerators." + type.getUid().getPath()); }

        @Override public IDrawable getIcon() { return icon; }

        @Override public int getWidth() { return 170; }

        @Override public int getHeight() { return 70; }

        @Override
        public void setRecipe(IRecipeLayoutBuilder b, com.jambonbeurre78.mdg.process.RefineryRecipe r, IFocusGroup focuses) {
            for (int i = 0; i < r.fluidIns().size(); i++) {
                var in = r.fluidIns().get(i);
                IRecipeSlotBuilder s = b.addSlot(RecipeIngredientRole.INPUT, 1, 1 + i * 18);
                for (Fluid f : BuiltInRegistries.FLUID)
                    if (f != Fluids.EMPTY && f.isSource(f.defaultFluidState()) && in.accepts(new FluidStack(f, 1))) s.addFluidStack(f, in.amount());
                s.setFluidRenderer(in.amount(), false, 16, 16);
            }
            for (int i = 0; i < r.itemIns().size(); i++) {
                var in = r.itemIns().get(i);
                IRecipeSlotBuilder s = b.addSlot(RecipeIngredientRole.INPUT, 1, 1 + (r.fluidIns().size() + i) * 18);
                for (var it : BuiltInRegistries.ITEM)
                    if (in.accepts(new net.minecraft.world.item.ItemStack(it))) s.addItemStack(new net.minecraft.world.item.ItemStack(it, in.count()));
            }
            for (int i = 0; i < r.outs().size(); i++) {
                var o = r.outs().get(i);
                IRecipeSlotBuilder s = b.addSlot(RecipeIngredientRole.OUTPUT, 47, 1 + i * 18);
                if (o.isItem()) s.addItemStack(o.item());
                else s.addFluidStack(o.fluid(), o.amount()).setFluidRenderer(o.amount(), false, 16, 16);
            }
            b.addSlot(RecipeIngredientRole.CATALYST, 1, 50).addItemStack(blueprint(r.type()));
        }

        @Override
        public void draw(com.jambonbeurre78.mdg.process.RefineryRecipe r, IRecipeSlotsView view, GuiGraphics g, double mx, double my) {
            var font = Minecraft.getInstance().font;
            String k = "emi.mekanismdieselgenerators.refinery.";
            int c = 0x404040, x = 70;
            for (int i = 0; i < Math.max(1, r.fluidIns().size() + r.itemIns().size()); i++) com.jambonbeurre78.mdg.client.gui.MekGui.slot(g, 0, i * 18);
            for (int i = 0; i < r.outs().size(); i++) com.jambonbeurre78.mdg.client.gui.MekGui.slot(g, 46, i * 18);
            com.jambonbeurre78.mdg.client.gui.MekGui.slot(g, 0, 49);
            g.drawString(font, Component.translatable(k + "batch", com.jambonbeurre78.mdg.process.RefineryRecipe.BATCH), x, 12, c, false);
            g.drawString(font, Component.translatable(k + "flow", r.flow()), x, 23, c, false);
            if (r.suPerRpm() > 0) g.drawString(font, Component.translatable(k + "shaft", String.format(Locale.ROOT, "%,.0f", r.suPerRpm() * 256).replace(',', ' ')), x, 34, 0x2F5F8F, false);
            if (r.fe() > 0) g.drawString(font, Component.translatable(k + "energy", String.format(Locale.ROOT, "%,.0f", (double) r.fe()).replace(',', ' ')), x, r.suPerRpm() > 0 ? 45 : 34, c, false);
            var unit = com.jambonbeurre78.mdg.process.RefineryUnit.of(r.type());
            if (unit != null && unit.feOutput() > 0)
                g.drawString(font, Component.translatable(k + "generates", String.format(Locale.ROOT, "%,.0f", (double) unit.feOutput()).replace(',', ' ')), x, 34, 0x2F7F2F, false);
        }
    }

    // ------------------------------------------------------------------ engine fuel
    private record FuelCategory(IDrawable icon) implements IRecipeCategory<EngineFuel> {
        @Override public RecipeType<EngineFuel> getRecipeType() { return ENGINE_FUEL; }

        @Override public Component getTitle() { return Component.translatable("emi.category.mekanismdieselgenerators.engine_fuel"); }

        @Override public IDrawable getIcon() { return icon; }

        @Override public int getWidth() { return 160; }

        @Override public int getHeight() { return 56; }

        @Override
        public void setRecipe(IRecipeLayoutBuilder b, EngineFuel r, IFocusGroup focuses) {
            b.addSlot(RecipeIngredientRole.INPUT, 1, 1).addFluidStack(r.fluid(), 1000).setFluidRenderer(1000, false, 16, 16);
            b.addSlot(RecipeIngredientRole.CATALYST, 1, 21).addItemStack(blueprint(r.type()));
        }

        @Override
        public void draw(EngineFuel r, IRecipeSlotsView view, GuiGraphics g, double mx, double my) {
            var font = Minecraft.getInstance().font;
            FluidStack fs = new FluidStack(r.fluid(), 1000);
            String k = "emi.mekanismdieselgenerators.fuel.";
            int c = 0x404040;
            com.jambonbeurre78.mdg.client.gui.MekGui.slot(g, 0, 0);
            com.jambonbeurre78.mdg.client.gui.MekGui.slot(g, 0, 20);
            g.drawString(font, Component.translatable("machine.mekanismdieselgenerators." + r.type().id()), 22, 1, c, false);
            g.drawString(font, Component.translatable(k + "output", fmt(GensetControllerBlockEntity.ratedFe(r.type()))), 22, 12, c, false);
            g.drawString(font, Component.translatable(k + "rate", String.format(Locale.ROOT, "%.2f",
                    GensetControllerBlockEntity.fullLoadFuelRate(r.type(), fs))), 22, 23, c, false);
            g.drawString(font, Component.translatable(k + "energy", fmt(FuelEnergy.of(fs)), String.format(Locale.ROOT, "%.0f", 100 * com.jambonbeurre78.mdg.genset.FuelTable.efficiency(fs, r.type().kind))), 22, 34, c, false);
            if (r.heavy()) g.drawString(font, Component.translatable(k + "heavy"), 22, 45, 0x8B4513, false);
        }

        private static String fmt(double v) { return String.format(Locale.ROOT, "%,.0f", v).replace(',', ' '); }
    }
}
