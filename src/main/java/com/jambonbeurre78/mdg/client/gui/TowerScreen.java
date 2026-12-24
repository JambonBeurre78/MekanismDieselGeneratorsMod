package com.jambonbeurre78.mdg.client.gui;

import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity;
import com.jambonbeurre78.mdg.menu.TowerMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Cooling tower: hot and cooled water tanks, structure and flow readings. */
public class TowerScreen extends AbstractContainerScreen<TowerMenu> {
    private static final String K = "gui.mekanismdieselgenerators.tower.";
    private static final int ROW = 18, GAUGE_W = 18, GAUGE_H = 60, SCR_X = 50, SCR_W = 140;

    public TowerScreen(TowerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 198;
        imageHeight = com.jambonbeurre78.mdg.menu.TowerMenu.PANEL_HEIGHT + com.jambonbeurre78.mdg.menu.MdgMenu.INVENTORY_HEIGHT;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        MekGui.panel(g, x, y, imageWidth, imageHeight);
        MekGui.playerSlots(g, x, y, com.jambonbeurre78.mdg.menu.TowerMenu.PANEL_HEIGHT);
        CoolingTowerControllerBlockEntity be = menu.blockEntity();
        if (be == null) return;
        MekGui.fluidGauge(g, x + 8, y + ROW, GAUGE_W, GAUGE_H, be.hotTank().getFluid(), be.hotTank().getCapacity());
        MekGui.fluidGauge(g, x + 28, y + ROW, GAUGE_W, GAUGE_H, be.coldTank().getFluid(), be.coldTank().getCapacity());
        MekGui.screen(g, x + SCR_X, y + ROW, SCR_W, GAUGE_H);
        int ly = y + ROW + 4;
        if (!be.isFormed()) {
            MekGui.screenLine(g, font, tr("not_formed"), x + SCR_X + 4, ly, MekGui.SCREEN_BAD);
            String err = be.errorKey();
            if (!err.isEmpty()) MekGui.screenLine(g, font, Component.translatable(err).getString(), x + SCR_X + 4, ly + 10, MekGui.SCREEN_WARN);
        } else {
            String[] lines = {
                    tr("formed"),
                    tr("size", be.levels(), be.volume()),
                    tr("base", be.baseArea(), be.louvers()),
                    tr("fill", be.fills(), be.valveCount()),
                    tr("flow", String.format(Locale.ROOT, "%.0f", be.flowNow()), String.format(Locale.ROOT, "%.0f", be.guiMaxFlow())),
                    tr("hourly", String.format(Locale.ROOT, "%.0f", be.flowNow() * 72))};
            for (String l : lines) {
                MekGui.screenLine(g, font, l, x + SCR_X + 4, ly, MekGui.SCREEN_TEXT);
                ly += 9;
            }
        }
        double f = be.guiMaxFlow() > 0 ? be.flowNow() / be.guiMaxFlow() : 0;
        g.drawString(font, Component.translatable(K + "load"), x + 8, y + 84, MekGui.TEXT, false);
        MekGui.hBar(g, x + 8, y + 95, 182, 7, f, 0xFF4FA8FF);
    }

    private static String tr(String key, Object... args) { return Component.translatable(K + key, args).getString(); }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 6, MekGui.TEXT, false);
        g.drawString(font, playerInventoryTitle, 8, com.jambonbeurre78.mdg.menu.TowerMenu.PANEL_HEIGHT + 3, MekGui.TEXT, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        CoolingTowerControllerBlockEntity be = menu.blockEntity();
        if (be == null) return;
        List<Component> tip = new ArrayList<>();
        if (MekGui.in(mx, my, leftPos + 8, topPos + ROW, GAUGE_W, GAUGE_H)) tankTip(tip, "hot", be.hotTank());
        else if (MekGui.in(mx, my, leftPos + 28, topPos + ROW, GAUGE_W, GAUGE_H)) tankTip(tip, "cold", be.coldTank());
        if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
    }

    private void tankTip(List<Component> tip, String key, FluidTank tank) {
        FluidStack s = tank.getFluid();
        tip.add(Component.translatable(K + "tank." + key));
        tip.add(s.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty")
                : Component.translatable("gui.mekanismdieselgenerators.amount", s.getHoverName(), s.getAmount(), tank.getCapacity()));
    }
}
