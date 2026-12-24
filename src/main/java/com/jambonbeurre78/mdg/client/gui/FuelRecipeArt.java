package com.jambonbeurre78.mdg.client.gui;

import com.jambonbeurre78.mdg.machines.FuelSpec;
import com.jambonbeurre78.mdg.menu.FuelMachineMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * A fuel machine batch for the recipe viewers (EMI and JEI share it), drawn exactly like Mekanism's own recipe pages:
 * tall gauges with a red (input) or blue (output) frame and their ticks, item slots framed the same way, Mekanism's
 * large arrow filling over one batch, the power slot and the thin energy bar on the right. Nothing else (no screen,
 * no text): the amounts and the energy use are in the tooltips. The viewers draw the fluids and items in the boxes.
 */
public final class FuelRecipeArt {
    private FuelRecipeArt() {}

    private static final String K = "gui.mekanismdieselgenerators.fuel_machine.";
    public static final int GAUGE_W = 18, GAUGE_H = 60, SLOT = 18, GAP = 2, ARROW_W = 48, HEIGHT = GAUGE_H;
    private static final ResourceLocation GAUGE_IN = MekGui.tex("mek/gauge/red"), GAUGE_OUT = MekGui.tex("mek/gauge/blue"),
            SLOT_IN = MekGui.tex("mek/slot/input"), SLOT_OUT = MekGui.tex("mek/slot/output"), SLOT_POWER = MekGui.tex("mek/slot/power"),
            POWER_ICON = MekGui.tex("mek/slot/overlay_power"), ARROW = MekGui.tex("mek/progress/large_right"),
            BAR = MekGui.tex("mek/bar/base"), POWER = MekGui.tex("mek/bar/vertical_power");
    /** Port / output colours, as in the port configuration of the machine screen. */
    private static final int[] OUT_COLORS = {0xFF2F5BD8, 0xFF22B5B5, 0xFF9A48D0, 0xFFE0B020};

    public static int outColor(int mode) {
        if (mode == FuelSpec.ITEM_OUT) return 0xFF9A6A3A;
        return OUT_COLORS[Math.floorMod(mode, OUT_COLORS.length)];
    }

    /** A box: kind 0 fluid in, 1 item in, 2 fluid out, 3 item out; index in its list; inner position (item: where it is drawn). */
    public record Box(int kind, int index, int x, int y) {
        public boolean fluid() { return kind == 0 || kind == 2; }

        public boolean input() { return kind < 2; }

        public int w() { return fluid() ? GAUGE_W - 2 : 16; }

        public int h() { return fluid() ? GAUGE_H - 2 : 16; }
    }

    /** Boxes, the arrow, the power slot and bar, and the page width. */
    public record Layout(List<Box> boxes, int arrowX, int powerX, int width) {}

    public static Layout layout(FuelSpec spec) {
        List<Box> l = new ArrayList<>();
        int x = 0, slotY = (GAUGE_H - SLOT) / 2 + 1;
        for (int i = 0; i < spec.fluidIns().size(); i++, x += GAUGE_W + GAP) l.add(new Box(0, i, x + 1, 1));
        if (spec.itemIn() != null) { l.add(new Box(1, 0, x + 1, slotY)); x += SLOT + GAP; }
        int arrowX = x + 2;
        x = arrowX + ARROW_W + 4;
        if (spec.itemOut() != null) { l.add(new Box(3, 0, x + 1, slotY)); x += SLOT + GAP; }
        for (int i = 0; i < spec.fluidOuts().size(); i++, x += GAUGE_W + GAP) l.add(new Box(2, i, x + 1, 1));
        int powerX = x + 4;
        return new Layout(l, arrowX, powerX, powerX + SLOT + 2 + 6);
    }

    /** Capacity the gauges are drawn against: the biggest amount of the batch fills 80 % of a gauge. */
    public static int capacity(FuelSpec spec) {
        int m = 1;
        for (var f : spec.fluidIns()) m = Math.max(m, f.amount());
        for (var f : spec.fluidOuts()) m = Math.max(m, f.amount());
        return (int) Math.ceil(m / 0.8);
    }

    /** Under the boxes: the coloured frames of the gauges and slots, the arrow, the power slot and the energy bar. */
    public static void drawBack(GuiGraphics g, FuelSpec spec, Layout lay) {
        for (Box b : lay.boxes()) {
            int fx = b.x() - 1, fy = b.y() - 1;
            if (b.fluid()) MekGui.nine(g, b.input() ? GAUGE_IN : GAUGE_OUT, fx, fy, GAUGE_W, GAUGE_H, 2, 5, 5);
            else g.blit(b.input() ? SLOT_IN : SLOT_OUT, fx, fy, 0, 0, SLOT, SLOT, SLOT, SLOT);
        }
        // Mekanism's large arrow (its texture: grey, white, warning, 8 px each): grey, filled in white over one batch
        int ay = GAUGE_H / 2 - 4;
        g.blit(ARROW, lay.arrowX(), ay, 0, 0, ARROW_W, 8, ARROW_W, 24);
        long period = Math.max(500L, spec.ticks() * 50L);
        int fill = (int) Math.round(ARROW_W * (System.currentTimeMillis() % period) / (double) period);
        if (fill > 0) g.blit(ARROW, lay.arrowX(), ay, 0, 8, fill, 8, ARROW_W, 24);
        // power slot with its lightning, and the thin energy bar
        g.blit(SLOT_POWER, lay.powerX(), 0, 0, 0, SLOT, SLOT, SLOT, SLOT);
        g.blit(POWER_ICON, lay.powerX(), 0, 0, 0, SLOT, SLOT, SLOT, SLOT);
        int bx = lay.powerX() + SLOT + 2;
        MekGui.nine(g, BAR, bx, 0, 6, GAUGE_H, 1, 5, 5);
        g.blit(POWER, bx + 1, 1, 0, 0, 4, GAUGE_H - 2, 4, 52);
    }

    /** Over the boxes: the gauge ticks. */
    public static void drawFront(GuiGraphics g, FuelSpec spec, Layout lay) {
        for (Box b : lay.boxes())
            if (b.fluid()) g.blit(MekGui.GAUGE_TICKS, b.x(), b.y(), 0, 0, 16, 58, 16, 58);
    }

    /** Tooltip of the power slot and bar: energy per tick and batch time. */
    public static Component energyLine(FuelSpec spec) {
        return Component.translatable(K + "energy_use", spec.fePerTick(), String.format(java.util.Locale.ROOT, "%.1f", spec.ticks() / 20.0));
    }

    /** The green screen of the machine: state, what a batch takes and gives, energy use. */
    public static void screenText(GuiGraphics g, Font font, FuelSpec spec, int x, int y, int w, int h, String status, float deposit) {
        screenText(g, font, spec, x, y, w, h, status, deposit, spec.fePerTick(), spec.ticks());
    }

    /** With the machine's own energy use and batch time (its upgrades). */
    public static void screenText(GuiGraphics g, Font font, FuelSpec spec, int x, int y, int w, int h, String status, float deposit,
                                  int fePerTick, int ticks) {
        MekGui.screen(g, x, y, w, h);
        int col = status.equals("running") ? MekGui.SCREEN_TEXT : status.equals("no_power") || status.equals("output_full")
                ? MekGui.SCREEN_BAD : MekGui.SCREEN_WARN;
        int ly = y + 4, lx = x + 4, maxW = w - 7;
        MekGui.screenLine(g, font, fit(font, tr("status." + status), maxW), lx, ly, col);
        ly += 11;
        for (FuelSpec.FluidIn in : spec.fluidIns()) {
            MekGui.screenLine(g, font, fit(font, "- " + in.amount() + " mB " + tr("fluid." + in.key()), maxW), lx, ly, MekGui.SCREEN_TEXT);
            ly += 9;
        }
        if (spec.itemIn() != null) {
            MekGui.screenLine(g, font, fit(font, "- " + spec.itemIn().count() + " x " + tr("item." + spec.itemIn().key()), maxW), lx, ly, MekGui.SCREEN_TEXT);
            ly += 9;
        }
        if (spec.pumpsOil()) {
            MekGui.screenLine(g, font, fit(font, deposit < 0 ? tr("deposit_any") : tr("deposit", Math.round(deposit * 100)), maxW), lx, ly,
                    deposit == 0 ? MekGui.SCREEN_BAD : MekGui.SCREEN_TEXT);
            ly += 9;
        }
        if (spec.fluidOuts().size() == 1) {
            FuelSpec.FluidOut o = spec.fluidOuts().get(0);
            int amount = spec.pumpsOil() && deposit >= 0 ? Math.round(o.amount() * deposit) : o.amount();
            MekGui.screenLine(g, font, fit(font, "+ " + amount + " mB " + tr("fluid." + o.key()), maxW), lx, ly, MekGui.SCREEN_TEXT);
        } else {
            MekGui.screenLine(g, font, fit(font, "+ " + spec.fluidOuts().stream().mapToInt(FuelSpec.FluidOut::amount).sum() + " mB "
                    + tr("products"), maxW), lx, ly, MekGui.SCREEN_TEXT);
        }
        MekGui.screenLine(g, font, fit(font, tr("energy_use", fePerTick, ticks / 20.0), maxW), lx, y + h - 11, 0x9AD8B0);
    }

    /** Cuts a screen line (drawn at 0.75) to the screen width. */
    static String fit(Font font, String text, int width) {
        if (font.width(text) * 0.75 <= width) return text;
        while (text.length() > 1 && font.width(text + "..") * 0.75 > width) text = text.substring(0, text.length() - 1);
        return text + "..";
    }

    private static String tr(String key, Object... args) { return Component.translatable(K + key, args).getString(); }

    /** Tooltip line under an ingredient: what the batch needs or gives. */
    public static Component amountLine(Box b, FuelSpec spec) {
        return switch (b.kind()) {
            case 0 -> Component.translatable(K + "per_batch", spec.fluidIns().get(b.index()).amount() + " mB");
            case 2 -> Component.translatable(K + "per_batch", spec.fluidOuts().get(b.index()).amount() + " mB");
            case 1 -> Component.translatable(K + "per_batch", spec.itemIn().count() + " x");
            default -> Component.translatable(K + "per_batch", spec.itemOut().count() + " x");
        };
    }
}
