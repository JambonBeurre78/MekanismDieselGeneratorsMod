package com.jambonbeurre78.mdg.client.gui;

import com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity;
import com.jambonbeurre78.mdg.machines.FuelSpec;
import com.jambonbeurre78.mdg.menu.FuelMachineMenu;
import com.jambonbeurre78.mdg.menu.MdgMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.List;

/**
 * Fuel production machine, Mekanism look: inputs on the left (fluid gauges, item slot), the green screen in the
 * middle (state, batch, energy use), outputs on the right (fluid gauges, item slot), energy bar, and the batch
 * progress under it all. The tab on the right opens the port configuration (like Mekanism's side configuration):
 * the machine seen from above with its ports, each one input, one of the outputs or off.
 */
public class FuelMachineScreen extends AbstractContainerScreen<FuelMachineMenu> {
    private static final String K = "gui.mekanismdieselgenerators.fuel_machine.";
    private static final int ROW = FuelMachineMenu.ROW, GAUGE_W = FuelMachineMenu.GAUGE_W, GAUGE_H = 60, STEP = FuelMachineMenu.STEP,
            POWER_X = 180, OUT_RIGHT = FuelMachineMenu.OUT_RIGHT;
    private static final ResourceLocation CONFIG_ICON = MekGui.tex("mek/configuration");
    private static final ResourceLocation UPGRADE_ICON = MekGui.tex("mek/upgrade"),
            SPEED_ICON = MekGui.tex("mek/upgrade_speed"), ENERGY_ICON = MekGui.tex("mek/upgrade_energy");
    private static final int CELL = 18, TAB = 14;
    private boolean config, upgrades;

    public FuelMachineScreen(FuelMachineMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 198;
        imageHeight = FuelMachineMenu.PANEL_HEIGHT + MdgMenu.INVENTORY_HEIGHT;
    }

    /** One box of the panel: x offset, kind (0 fluid in, 1 item in, 2 fluid out, 3 item out), index. */
    private record Box(int x, int kind, int index) {
        int w() { return GAUGE_W; }

        int h() { return kind == 1 || kind == 3 ? 18 : GAUGE_H; }
    }

    private List<Box> boxes(FuelSpec spec) {
        List<Box> l = new ArrayList<>();
        int x = 8;
        for (int i = 0; i < spec.fluidIns().size(); i++, x += STEP) l.add(new Box(x, 0, i));
        if (spec.itemIn() != null) l.add(new Box(FuelMachineMenu.itemInX(spec), 1, 0));
        int r = OUT_RIGHT - GAUGE_W;
        for (int i = spec.fluidOuts().size() - 1; i >= 0; i--, r -= STEP) l.add(new Box(r, 2, i));
        if (spec.itemOut() != null) l.add(new Box(FuelMachineMenu.itemOutX(spec), 3, 0));
        return l;
    }

    private int screenLeft(FuelSpec spec) {
        return 8 + STEP * (spec.fluidIns().size() + (spec.itemIn() != null ? 1 : 0));
    }

    private int screenRight(FuelSpec spec) {
        return OUT_RIGHT - STEP * (spec.fluidOuts().size() + (spec.itemOut() != null ? 1 : 0)) - 2;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        MekGui.panel(g, x, y, imageWidth, imageHeight);
        MekGui.playerSlots(g, x, y, FuelMachineMenu.PANEL_HEIGHT);
        FuelMachineBlockEntity be = menu.blockEntity();
        if (be == null) return;
        FuelSpec spec = be.spec;
        for (Box b : boxes(spec)) {
            int bx = x + b.x(), by = y + ROW;
            switch (b.kind()) {
                case 0 -> MekGui.fluidGauge(g, bx, by, GAUGE_W, GAUGE_H, be.inputs().get(b.index()).getFluid(), FuelMachineBlockEntity.TANK);
                case 2 -> MekGui.fluidGauge(g, bx, by, GAUGE_W, GAUGE_H, be.outputs().get(b.index()).getFluid(), FuelMachineBlockEntity.TANK);
                default -> {
                    MekGui.slot(g, bx, by);
                    String tag = Component.translatable(K + (b.kind() == 1 ? "in" : "out")).getString();
                    MekGui.screenLine(g, font, tag, bx + 9 - (int) (font.width(tag) * 0.375), by + 21, MekGui.TEXT);
                }
            }
            // colour of the outputs, as in the port configuration
            if (b.kind() >= 2) g.fill(bx + 2, by - 3, bx + GAUGE_W - 2, by - 1, outColor(b.kind() == 3 ? FuelSpec.ITEM_OUT : b.index()));
        }
        // green screen: state, batch, energy use
        int sl = screenLeft(spec), sr = screenRight(spec);
        FuelRecipeArt.screenText(g, font, spec, x + sl, y + ROW, sr - sl, GAUGE_H, be.status(), be.deposit(), be.fePerTick(), be.ticksPerBatch());
        MekGui.powerBar(g, x + POWER_X, y + ROW, 10, GAUGE_H, be.energyStored() / (double) be.energyCap());
        // progress of the batch
        g.drawString(font, Component.translatable(K + "progress"), x + 8, y + 84 + 6, MekGui.TEXT, false);
        MekGui.hBar(g, x + 8, y + 99, 182, 7, be.progress(), 0xFFF0B030);
        // configuration button, top right of the panel (inside it: the recipe viewers' side panels cover the outside)
        int tx = x + imageWidth - TAB - 4, ty = y + 2;
        MekGui.nine(g, MekGui.BUTTON, tx, ty, TAB, TAB, 2, 0, (config || overTab(mx, my) ? 2 : 1) * 20, 200, 20, 200, 60);
        g.blit(CONFIG_ICON, tx + 1, ty + 1, TAB - 2, TAB - 2, 0, 0, 18, 18, 18, 18);
        // upgrades button just left of it (Mekanism's upgrade tab)
        int ux = tx - TAB - 2;
        MekGui.nine(g, MekGui.BUTTON, ux, ty, TAB, TAB, 2, 0, (upgrades || overUpgradeTab(mx, my) ? 2 : 1) * 20, 200, 20, 200, 60);
        g.blit(UPGRADE_ICON, ux + 1, ty + 1, TAB - 2, TAB - 2, 0, 0, 18, 18, 18, 18);
        if (config) drawConfig(g, be, mx, my);
        else if (upgrades) drawUpgrades(g, be);
    }

    // ------------------------------------------------------------------ upgrades (Mekanism's speed and energy upgrades)
    private void drawUpgrades(GuiGraphics g, FuelMachineBlockEntity be) {
        int x = leftPos, y = topPos;
        // drawn under the slots (no z shift): the upgrade slots and their items show on top
        MekGui.panel(g, x + 4, y + 17, imageWidth - 8, FuelMachineMenu.PANEL_HEIGHT - 19);
        g.drawString(font, Component.translatable(K + "upgrades"), x + 10, y + 20, MekGui.TEXT, false);
        String[] names = {"upgrade.speed", "upgrade.energy"};
        ResourceLocation[] icons = {SPEED_ICON, ENERGY_ICON};
        int[] counts = {be.speedUpgrades(), be.energyUpgrades()};
        for (int i = 0; i < 2; i++) {
            int sx = x + FuelMachineMenu.UPGRADE_X + i * FuelMachineMenu.UPGRADE_STEP, sy = y + FuelMachineMenu.UPGRADE_Y;
            MekGui.slot(g, sx, sy);
            if (counts[i] == 0) {
                com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                g.setColor(1f, 1f, 1f, 0.35f);
                g.blit(icons[i], sx + 1, sy + 1, 16, 16, 0, 0, 16, 16, 16, 16);
                g.setColor(1f, 1f, 1f, 1f);
            }
            String label = tr(names[i]) + " " + counts[i] + "/" + FuelMachineBlockEntity.MAX_UPGRADES;
            g.drawString(font, label, sx + 9 - font.width(label) / 2, sy - 11, MekGui.TEXT, false);
        }
        // what they do now, on the green screen
        int top = y + FuelMachineMenu.UPGRADE_Y + 24;
        MekGui.screen(g, x + 10, top, imageWidth - 20, 30);
        double secs = be.ticksPerBatch() / 20.0;
        long perBatch = (long) be.fePerTick() * be.ticksPerBatch();
        MekGui.screenLine(g, font, tr("upgrade.batch", String.format("%.2f", secs), be.fePerTick()), x + 13, top + 3, MekGui.SCREEN_TEXT);
        MekGui.screenLine(g, font, tr("upgrade.per_batch", perBatch), x + 13, top + 12, MekGui.SCREEN_TEXT);
        MekGui.screenLine(g, font, tr("upgrade.buffer", be.energyCap()), x + 13, top + 21, MekGui.SCREEN_TEXT);
    }

    private boolean overUpgradeTab(double mx, double my) {
        return MekGui.in((int) mx, (int) my, leftPos + imageWidth - 2 * TAB - 6, topPos + 2, TAB, TAB);
    }

    // ------------------------------------------------------------------ port configuration
    private static int outColor(int mode) { return FuelRecipeArt.outColor(mode); }

    private static int modeColor(int mode) {
        if (mode == FuelMachineBlockEntity.MODE_IN) return 0xFFC62828;
        if (mode == FuelMachineBlockEntity.MODE_OFF) return 0xFF5A5A5A;
        return outColor(mode);
    }

    private static Component modeName(FuelSpec spec, int mode) {
        if (mode == FuelMachineBlockEntity.MODE_IN) return Component.translatable(K + "mode.in");
        if (mode == FuelMachineBlockEntity.MODE_OFF) return Component.translatable(K + "mode.off");
        String what = mode == FuelSpec.ITEM_OUT ? tr("item." + spec.itemOut().key()) : tr("fluid." + spec.fluidOuts().get(mode).key());
        return Component.translatable(K + "mode.out", what);
    }

    /** "Back, left": face of the machine as seen from its front, and where along it. */
    private static Component portName(FuelSpec.Port p) {
        BlockPos c = p.cell();
        String face = switch (p.face()) {
            case NORTH -> "front";
            case SOUTH -> "back";
            case EAST -> "left";
            default -> "right";
        };
        String along = p.face().getAxis() == net.minecraft.core.Direction.Axis.Z
                ? (c.getX() > 0 ? "left" : c.getX() < 0 ? "right" : "middle")
                : (c.getZ() < 0 ? "front" : c.getZ() > 0 ? "back" : "middle");
        Component n = Component.translatable(K + "port_name", tr("face." + face), tr("along." + along));
        return c.getY() > 0 ? n.copy().append(Component.translatable(K + "upper")) : n;
    }

    /** Top left of the cell square in the plan (front at the bottom, as seen from above standing at the front). */
    private int cellX(BlockPos c) { return leftPos + 20 + (1 - c.getX()) * CELL; }

    private int cellY(BlockPos c) { return topPos + 32 + (1 - c.getZ()) * CELL; }

    /** Port button (8 x 8) on the edge of its cell. */
    private int[] portButton(FuelSpec.Port p) {
        int cx = cellX(p.cell()), cy = cellY(p.cell());
        return switch (p.face()) {
            case NORTH -> new int[]{cx + 5, cy + CELL - 3};
            case SOUTH -> new int[]{cx + 5, cy - 5};
            case EAST -> new int[]{cx - 5, cy + 5};
            default -> new int[]{cx + CELL - 3, cy + 5};
        };
    }

    private int legendY(int i) { return topPos + 30 + i * 10; }

    private static final int LEGEND_X = 84;

    private void drawConfig(GuiGraphics g, FuelMachineBlockEntity be, int mx, int my) {
        int x = leftPos, y = topPos;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);       // over the items in the slots
        MekGui.panel(g, x + 4, y + 17, imageWidth - 8, FuelMachineMenu.PANEL_HEIGHT - 19);
        g.drawString(font, Component.translatable(K + "config"), x + 10, y + 20, MekGui.TEXT, false);
        // the machine from above
        MekGui.screen(g, x + 18, y + 30, CELL * 3 + 4, CELL * 3 + 4);
        for (int cx = -1; cx <= 1; cx++)
            for (int cz = -1; cz <= 1; cz++) {
                int px = cellX(new BlockPos(cx, 0, cz)), py = cellY(new BlockPos(cx, 0, cz));
                g.fill(px + 1, py + 1, px + CELL - 1, py + CELL - 1, cz < 0 ? 0xFF4A5A52 : 0xFF3A4440);
            }
        String front = tr("front_label");
        MekGui.screenLine(g, font, front, x + 20 + CELL * 3 / 2 - (int) (font.width(front) * 0.375), y + 30 + CELL * 3 + 7, MekGui.TEXT);
        var ports = be.spec.ports();
        for (int i = 0; i < ports.size(); i++) {
            int[] b = portButton(ports.get(i));
            int col = modeColor(be.mode(i));
            boolean hov = hoveredPort(mx, my) == i;
            g.fill(b[0] - 1, b[1] - 1, b[0] + 9, b[1] + 9, hov ? 0xFFFFFFFF : 0xFF1A1A1A);
            g.fill(b[0], b[1], b[0] + 8, b[1] + 8, col);
            if (ports.get(i).cell().getY() > 0) g.fill(b[0] + 3, b[1] + 1, b[0] + 5, b[1] + 3, 0xFFFFFFFF);   // upper port mark
            // legend
            int ly = legendY(i);
            g.fill(x + LEGEND_X - 1, ly - 1, x + LEGEND_X + 8, ly + 8, hov ? 0xFFFFFFFF : 0xFF1A1A1A);
            g.fill(x + LEGEND_X, ly, x + LEGEND_X + 7, ly + 7, col);
            int mode = be.mode(i);
            String what = mode == FuelMachineBlockEntity.MODE_IN || mode == FuelMachineBlockEntity.MODE_OFF ? modeName(be.spec, mode).getString()
                    : mode == FuelSpec.ITEM_OUT ? tr("item." + be.spec.itemOut().key()) : tr("fluid." + be.spec.fluidOuts().get(mode).key());
            String line = portName(ports.get(i)).getString() + ": " + what;
            g.pose().pushPose();
            g.pose().translate(x + LEGEND_X + 11, ly, 0);
            g.pose().scale(0.75f, 0.75f, 1f);
            g.drawString(font, fitScaled(line, imageWidth - LEGEND_X - 18, 0.75f), 0, 0, MekGui.TEXT, false);
            g.pose().popPose();
        }
        g.pose().pushPose();
        g.pose().translate(x + 10, y + FuelMachineMenu.PANEL_HEIGHT - 12, 0);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.drawString(font, fitScaled(tr("config_hint"), imageWidth - 20, 0.75f), 0, 0, 0x707070, false);
        g.pose().popPose();
        g.pose().popPose();
    }

    private String fitScaled(String text, int width, float scale) {
        if (font.width(text) * scale <= width) return text;
        while (text.length() > 1 && font.width(text + "..") * scale > width) text = text.substring(0, text.length() - 1);
        return text + "..";
    }

    /** Port under the mouse in the configuration (plan button or legend line), or -1. */
    private int hoveredPort(int mx, int my) {
        FuelMachineBlockEntity be = menu.blockEntity();
        if (!config || be == null) return -1;
        var ports = be.spec.ports();
        for (int i = 0; i < ports.size(); i++) {
            int[] b = portButton(ports.get(i));
            if (MekGui.in(mx, my, b[0] - 1, b[1] - 1, 10, 10)) return i;
            if (MekGui.in(mx, my, leftPos + LEGEND_X - 1, legendY(i) - 1, imageWidth - LEGEND_X - 6, 10)) return i;
        }
        return -1;
    }

    private boolean overTab(double mx, double my) { return MekGui.in((int) mx, (int) my, leftPos + imageWidth - TAB - 4, topPos + 2, TAB, TAB); }

    private static String tr(String key, Object... args) { return Component.translatable(K + key, args).getString(); }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 6, MekGui.TEXT, false);
        g.drawString(font, playerInventoryTitle, 8, FuelMachineMenu.PANEL_HEIGHT + 3, MekGui.TEXT, false);
    }

    private void click() {
        if (minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        FuelMachineBlockEntity be = menu.blockEntity();
        if (be != null && minecraft != null && minecraft.gameMode != null) {
            if (overTab(mx, my)) {
                config = !config;
                upgrades = false;
                menu.upgradesShown = false;
                click();
                return true;
            }
            if (overUpgradeTab(mx, my)) {
                upgrades = !upgrades;
                config = false;
                menu.upgradesShown = upgrades;
                click();
                return true;
            }
            if (config) {
                int p = hoveredPort((int) mx, (int) my);
                if (p >= 0 && (button == 0 || button == 1)) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, FuelMachineMenu.BUTTON_PORT + 2 * p + button);
                    be.cyclePort(p, button == 1);        // shown at once; the server's copy follows
                    click();
                    return true;
                }
                // the configuration covers the panel: nothing under it is clicked
                if (MekGui.in((int) mx, (int) my, leftPos, topPos, imageWidth, FuelMachineMenu.PANEL_HEIGHT)) return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        FuelMachineBlockEntity be = menu.blockEntity();
        if (be == null) return;
        FuelSpec spec = be.spec;
        List<Component> tip = new ArrayList<>();
        if (overTab(mx, my)) tip.add(Component.translatable(K + "config"));
        if (overUpgradeTab(mx, my)) tip.add(Component.translatable(K + "upgrades"));
        if (upgrades) {
            if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
            return;
        }
        if (config) {
            int p = hoveredPort(mx, my);
            if (p >= 0) {
                tip.add(portName(spec.ports().get(p)));
                tip.add(modeName(spec, be.mode(p)).copy().withColor(modeColor(be.mode(p)) & 0xFFFFFF | 0x404040));
                tip.add(Component.translatable(K + "config_click").withStyle(net.minecraft.ChatFormatting.GRAY));
            }
            if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
            return;
        }
        for (Box b : boxes(spec)) {
            if (!MekGui.in(mx, my, leftPos + b.x(), topPos + ROW, b.w(), b.h())) continue;
            switch (b.kind()) {
                case 0 -> tankTip(tip, "fluid." + spec.fluidIns().get(b.index()).key(), be.inputs().get(b.index()));
                case 2 -> tankTip(tip, "fluid." + spec.fluidOuts().get(b.index()).key(), be.outputs().get(b.index()));
                case 1 -> { if (be.itemIn().isEmpty()) itemTip(tip, "item." + spec.itemIn().key(), be.itemIn(), false); }
                default -> { if (be.itemOut().isEmpty()) itemTip(tip, "item." + spec.itemOut().key(), be.itemOut(), true); }
            }
        }
        if (MekGui.in(mx, my, leftPos + POWER_X, topPos + ROW, 10, GAUGE_H))
            tip.add(Component.translatable("gui.mekanismdieselgenerators.energy", be.energyStored(), be.energyCap()));
        if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
    }

    private void tankTip(List<Component> tip, String key, FluidTank tank) {
        FluidStack s = tank.getFluid();
        tip.add(Component.translatable(K + key));
        tip.add(s.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty")
                : Component.translatable("gui.mekanismdieselgenerators.amount", s.getHoverName(), s.getAmount(), tank.getCapacity()));
    }

    private void itemTip(List<Component> tip, String key, ItemStack s, boolean take) {
        tip.add(Component.translatable(K + key));
        tip.add(s.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty")
                : Component.literal(s.getCount() + " x ").append(s.getHoverName()));
        if (!take && key.equals("item.additive")) tip.add(Component.translatable(K + "additive_hint").withStyle(net.minecraft.ChatFormatting.GRAY));
        if (!take) tip.add(Component.translatable(K + "shift_click").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
