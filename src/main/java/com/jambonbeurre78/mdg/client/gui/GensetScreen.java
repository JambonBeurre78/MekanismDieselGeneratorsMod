package com.jambonbeurre78.mdg.client.gui;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.EngineState;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.RedstoneMode;
import com.jambonbeurre78.mdg.menu.GensetMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Engine control panel: tachometer, power and temperature dials, live readings, tanks, power bar. */
public class GensetScreen extends AbstractContainerScreen<GensetMenu> {
    private static final String K = "gui.mekanismdieselgenerators.";
    private static final ResourceLocation DIAL_RPM = MekGui.tex("dial_rpm");
    private static final ResourceLocation DIAL_POWER = MekGui.tex("dial_power");
    private static final ResourceLocation DIAL_TEMP = MekGui.tex("dial_temp");
    private static final ResourceLocation[] REDSTONE = {MekGui.tex("mek/redstone_control_disabled"),
            MekGui.tex("mek/redstone_control_high"), MekGui.tex("mek/redstone_control_low")};

    // layout
    private static final int DIAL = 56, DIAL_Y = 18;
    private static final int ROW2 = 80, GAUGE_W = 18, GAUGE_H = 60;
    private static final int SCR_X = 70, SCR_W = 106;
    private static final int BAR_X = 182, BAR_W = 8;
    private static final int ROW3 = 146, BTN_W = 60, BTN_H = 20;
    private static final int ROW4 = 172, AUTO_W = 44, SLIDER_X = 58, SLIDER_W = 132, SLIDER_H = 12;
    private static final int ROW5 = 194, OIL_W = 92, SERVICE_X = 106;
    private int dragThrottle = -1;

    public GensetScreen(GensetMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 198;
        imageHeight = com.jambonbeurre78.mdg.menu.GensetMenu.PANEL_HEIGHT + com.jambonbeurre78.mdg.menu.MdgMenu.INVENTORY_HEIGHT;
    }

    private GensetControllerBlockEntity be() { return menu.blockEntity(); }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        MekGui.panel(g, x, y, imageWidth, imageHeight);
        MekGui.playerSlots(g, x, y, com.jambonbeurre78.mdg.menu.GensetMenu.PANEL_HEIGHT);
        GensetControllerBlockEntity be = be();
        if (be == null) return;
        MachineType type = be.type;

        // dials
        double rpm = be.rpm();
        MekGui.dial(g, font, DIAL_RPM, x + 10, y + DIAL_Y, DIAL, rpm / be.rpmScale(),
                String.format(Locale.ROOT, "%.0f", rpm), "rpm");
        double kw = be.kw();
        MekGui.dial(g, font, DIAL_POWER, x + 71, y + DIAL_Y, DIAL, kw / (be.ratedKw() * 1.1),
                String.format(Locale.ROOT, "%.0f", kw), "kW");
        double t = Double.isNaN(be.temperature()) ? 20 : be.temperature();
        // turbines: exhaust gas temperature (no water circuit), scale to 900 C
        MekGui.dial(g, font, DIAL_TEMP, x + 132, y + DIAL_Y, DIAL, t / (type.isTurbine() ? 900.0 : 120.0),
                String.format(Locale.ROOT, "%.0f", t), "°C");

        // tanks (the marine engine has a fourth one: heavy fuel)
        int[] gx = gaugeX(be);
        int gw = gaugeW(be);
        MekGui.fluidGauge(g, x + gx[0], y + ROW2, gw, GAUGE_H, be.fuelTank().getFluid(), be.fuelTank().getCapacity());
        if (gx.length > 3)
            MekGui.fluidGauge(g, x + gx[3], y + ROW2, gw, GAUGE_H, be.heavyTank().getFluid(), be.heavyTank().getCapacity());
        if (gx.length > 4)
            MekGui.fluidGauge(g, x + gx[4], y + ROW2, gw, GAUGE_H, be.gasTank().getFluid(), be.gasTank().getCapacity());
        MekGui.fluidGauge(g, x + gx[1], y + ROW2, gw, GAUGE_H, be.coldTank().getFluid(), be.coldTank().getCapacity());
        MekGui.fluidGauge(g, x + gx[2], y + ROW2, gw, GAUGE_H, be.hotTank().getFluid(), be.hotTank().getCapacity());

        // live readings
        MekGui.screen(g, x + SCR_X, y + ROW2, SCR_W, GAUGE_H);
        List<String[]> lines = readings(be);
        int ly = y + ROW2 + 4;
        for (String[] l : lines) {
            int color = l[1].equals("bad") ? MekGui.SCREEN_BAD : l[1].equals("warn") ? MekGui.SCREEN_WARN : MekGui.SCREEN_TEXT;
            MekGui.screenLine(g, font, l[0], x + SCR_X + 4, ly, color);
            ly += 8;
        }

        // energy buffer
        double ef = be.energyCapacity() > 0 ? be.energyStored() / (double) be.energyCapacity() : 0;
        MekGui.powerBar(g, x + BAR_X, y + ROW2, BAR_W, GAUGE_H, ef);

        // buttons
        boolean on = be.manualOn();
        MekGui.button(g, font, x + 8, y + ROW3, BTN_W, BTN_H,
                Component.translatable(K + (on ? "stop" : "start")), MekGui.in(mx, my, x + 8, y + ROW3, BTN_W, BTN_H), true);
        MekGui.iconButton(g, x + 72, y + ROW3, BTN_H, REDSTONE[be.redstoneMode().ordinal()], MekGui.in(mx, my, x + 72, y + ROW3, BTN_H, BTN_H));
        // load bar
        double load = be.guiFeMax() > 0 ? be.producedPerTick() / (double) be.guiFeMax() : 0;
        g.drawString(font, Component.translatable(K + "load"), x + 98, y + ROW3 + 1, MekGui.TEXT, false);
        MekGui.hBar(g, x + 98, y + ROW3 + 11, 92, 7, load, 0xFF3CFE9A);

        // hand throttle
        int thr = dragThrottle >= 0 ? dragThrottle : be.throttle();
        boolean auto = thr < 0;
        MekGui.button(g, font, x + 8, y + ROW4, AUTO_W, 16, Component.translatable(K + (auto ? "auto" : "manual")),
                MekGui.in(mx, my, x + 8, y + ROW4, AUTO_W, 16), true);
        int sx = x + SLIDER_X, sy = y + ROW4 + 2;
        MekGui.hBar(g, sx, sy, SLIDER_W, SLIDER_H, auto ? be.load() : thr / 100.0, auto ? 0xFF5A6A60 : 0xFFFFB040);
        int pos = auto ? (int) Math.round(be.load() * 100) : thr;
        int kx = sx + 1 + (SLIDER_W - 8) * pos / 100;
        MekGui.nine(g, MekGui.BUTTON, kx, sy - 2, 6, SLIDER_H + 4, 2, 0, (auto ? 0 : 1) * 20, 200, 20, 200, 60);
        String label = (auto ? "AUTO " : "") + pos + " %";
        g.drawString(font, label, sx + SLIDER_W / 2 - font.width(label) / 2, sy + 2, 0xFFFFFF, true);

        // maintenance: oil level, service slot (shows the part to replace), state
        var m = be.maintenance();
        double oil = m.oilWithLoop();
        g.drawString(font, Component.translatable(K + "oil", String.format(Locale.ROOT, "%.0f", oil * 100)), x + 8, y + ROW5, MekGui.TEXT, false);
        MekGui.hBar(g, x + 8, y + ROW5 + 10, OIL_W, 7, oil, oil < com.jambonbeurre78.mdg.genset.Maintenance.WARN_OIL ? 0xFFFF5050 : 0xFFD8A020);
        MekGui.slot(g, x + SERVICE_X, y + ROW5);
        var part = m.broken();
        net.minecraft.world.item.ItemStack ghost = new net.minecraft.world.item.ItemStack(part != null ? part.item()
                : com.jambonbeurre78.mdg.registry.ModItems.ENGINE_OIL.get());
        g.renderItem(ghost, x + SERVICE_X + 1, y + ROW5 + 1);
        g.fill(x + SERVICE_X + 1, y + ROW5 + 1, x + SERVICE_X + 17, y + ROW5 + 17, part != null ? 0x60FF2020 : 0x908B8B8B);
        String st = part != null ? tr("broken") : oil < com.jambonbeurre78.mdg.genset.Maintenance.WARN_OIL ? tr("oil_low") : tr("service_ok");
        int col = part != null ? 0xC02020 : oil < com.jambonbeurre78.mdg.genset.Maintenance.WARN_OIL ? 0xB07000 : 0x2E7D32;
        g.drawString(font, st, x + SERVICE_X + 22, y + ROW5 + 5, col, false);
    }

    private int throttleAt(double mx) {
        double f = (mx - (leftPos + SLIDER_X + 1)) / (double) (SLIDER_W - 8);
        return (int) Math.round(Math.max(0, Math.min(1, f)) * 100);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragThrottle >= 0) { dragThrottle = throttleAt(mx); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragThrottle >= 0) {
            send(GensetMenu.THROTTLE_BASE + dragThrottle);
            dragThrottle = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void send(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    private List<String[]> readings(GensetControllerBlockEntity be) {
        List<String[]> l = new ArrayList<>();
        EngineState st = be.engineState();
        String state = Component.translatable("status.mekanismdieselgenerators.state." + st.name().toLowerCase(Locale.ROOT)).getString();
        boolean running = st == EngineState.IDLE || st == EngineState.RUNNING;
        String notch = running ? " · " + be.type.notches().get(be.notch()) : "";
        var broken = be.maintenance().broken();
        if (broken != null) l.add(new String[]{tr("broken_line", broken.item().getDescription().getString()).toUpperCase(Locale.ROOT), "bad"});
        else l.add(new String[]{state.toUpperCase(Locale.ROOT) + notch + (be.onGas() ? " · " + tr("on_gas") : ""),
                be.overheated() ? "bad" : "ok"});
        l.add(new String[]{tr("speed", fmt0(be.rpm())), "ok"});
        l.add(new String[]{tr("output", fmt0(be.kw())), "ok"});
        if (running) l.add(new String[]{tr("output_fe", String.valueOf(be.producedPerTick())), "ok"});
        else {      // stopped: the starter battery (the ship engine: its starting air bottles)
            int sp = be.starterPercent();
            l.add(new String[]{tr(be.type.kind == MachineType.Kind.MARINE ? "starter_air" : "starter", String.valueOf(sp)),
                    sp < 34 ? "bad" : sp < 67 ? "warn" : "ok"});
        }
        double rate = be.fuelRate();
        l.add(new String[]{tr("consumption", String.format(Locale.ROOT, "%.2f", rate), fmt0(rate * 72)), "ok"});
        double t = Double.isNaN(be.temperature()) ? 20 : be.temperature();
        if (be.type.isTurbine()) l.add(new String[]{tr("egt", String.format(Locale.ROOT, "%.0f", t)), "ok"});
        else l.add(new String[]{tr("water", String.format(Locale.ROOT, "%.1f", t)), t >= 100 ? "bad" : t >= 90 ? "warn" : "ok"});
        if (be.type.oilLoop() && running && !be.oilCirculating()) {     // instead of the exhaust line: no room for both
            l.add(new String[]{tr("oil_loop_off", be.oilFlow(), be.oilLoopNeed()), "bad"});
            return l;
        }
        l.add(new String[]{tr("exhaust", fmt0(be.exhaustEfficiency() * 100),
                Component.translatable(K + (be.exhaustPolluting() ? "fumes" : "clean")).getString()), be.exhaustPolluting() ? "warn" : "ok"});
        return l;
    }

    private static String fmt0(double v) { return String.format(Locale.ROOT, "%.0f", v); }

    private static String tr(String key, Object... args) { return Component.translatable(K + key, args).getString(); }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 6, MekGui.TEXT, false);
        g.drawString(font, playerInventoryTitle, 8, com.jambonbeurre78.mdg.menu.GensetMenu.PANEL_HEIGHT + 3, MekGui.TEXT, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        GensetControllerBlockEntity be = be();
        if (be == null) return;
        int x = leftPos, y = topPos;
        List<Component> tip = new ArrayList<>();
        int[] gx = gaugeX(be);
        int gw = gaugeW(be);
        if (MekGui.in(mx, my, x + gx[0], y + ROW2, gw, GAUGE_H)) tankTip(tip, "fuel", be.fuelTank());
        else if (gx.length > 3 && MekGui.in(mx, my, x + gx[3], y + ROW2, gw, GAUGE_H)) tankTip(tip, "heavy", be.heavyTank());
        else if (gx.length > 4 && MekGui.in(mx, my, x + gx[4], y + ROW2, gw, GAUGE_H)) tankTip(tip, "gas", be.gasTank());
        else if (MekGui.in(mx, my, x + gx[1], y + ROW2, gw, GAUGE_H)) tankTip(tip, "cold", be.coldTank());
        else if (MekGui.in(mx, my, x + gx[2], y + ROW2, gw, GAUGE_H)) tankTip(tip, "hot", be.hotTank());
        else if (MekGui.in(mx, my, x + BAR_X, y + ROW2, BAR_W, GAUGE_H)) {
            tip.add(Component.translatable(K + "energy", be.energyStored(), be.energyCapacity()));
        } else if (MekGui.in(mx, my, x + SLIDER_X, y + ROW4, SLIDER_W, SLIDER_H + 4) || MekGui.in(mx, my, x + 8, y + ROW4, AUTO_W, 16)) {
            tip.add(Component.translatable(K + "throttle"));
            tip.add(Component.translatable(K + "throttle_help"));
        } else if (MekGui.in(mx, my, x + 72, y + ROW3, BTN_H, BTN_H)) {
            tip.add(Component.translatable(K + "redstone_mode",
                    Component.translatable(K + "redstone." + be.redstoneMode().name().toLowerCase(Locale.ROOT))));
            tip.add(Component.translatable(K + (be.powered() ? "signal_on" : "signal_off")));
        } else if (MekGui.in(mx, my, x + 8, y + ROW5, OIL_W, 18)) {
            tip.add(Component.translatable(K + "oil_tip"));
            tip.add(Component.translatable(K + "oil_help"));
        } else if (MekGui.in(mx, my, x + SERVICE_X, y + ROW5, 18, 18)) {
            var part = be.maintenance().broken();
            if (part != null) {
                tip.add(Component.translatable(K + "broken_tip", part.item().getDescription()));
                tip.add(Component.translatable(K + "repair_help"));
            } else {
                tip.add(Component.translatable(K + "service_tip"));
                tip.add(Component.translatable(K + "oil_help"));
            }
        } else if (MekGui.in(mx, my, x + 10, y + DIAL_Y, DIAL, DIAL)) {
            tip.add(Component.translatable(K + "dial_rpm", be.notchRpm()[0], be.notchRpm()[be.notchRpm().length - 1]));
        } else if (MekGui.in(mx, my, x + 71, y + DIAL_Y, DIAL, DIAL)) {
            tip.add(Component.translatable(K + "dial_power", be.ratedKw(), be.guiFeMax()));
        } else if (MekGui.in(mx, my, x + 132, y + DIAL_Y, DIAL, DIAL)) {
            tip.add(Component.translatable(K + (be.type.isTurbine() ? "dial_egt" : "dial_temp")));
        }
        if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
    }

    /** x of the fuel, cold, hot (and heavy fuel) gauges; the marine engine fits four narrower ones. */
    private static int[] gaugeX(GensetControllerBlockEntity be) {
        if (be.type.dualFuel()) return new int[]{8, 47, 60, 21, 34};     // fuel, cold, hot, heavy fuel, gas
        return be.type.kind == com.jambonbeurre78.mdg.genset.MachineType.Kind.MARINE ? new int[]{8, 38, 53, 23} : new int[]{8, 28, 48};
    }

    private static int gaugeW(GensetControllerBlockEntity be) {
        if (be.type.dualFuel()) return 11;
        return be.type.kind == com.jambonbeurre78.mdg.genset.MachineType.Kind.MARINE ? 14 : GAUGE_W;
    }

    private void tankTip(List<Component> tip, String key, FluidTank tank) {
        FluidStack s = tank.getFluid();
        tip.add(Component.translatable(K + "tank." + key));
        tip.add(s.isEmpty() ? Component.translatable(K + "empty")
                : Component.translatable(K + "amount", s.getHoverName(), s.getAmount(), tank.getCapacity()));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int x = leftPos, y = topPos;
        int id = -1;
        if (MekGui.in((int) mx, (int) my, x + SLIDER_X, y + ROW4, SLIDER_W, SLIDER_H + 4)) {
            dragThrottle = throttleAt(mx);
            return true;
        }
        if (MekGui.in((int) mx, (int) my, x + 8, y + ROW4, AUTO_W, 16)) id = GensetMenu.BUTTON_AUTO;
        else if (MekGui.in((int) mx, (int) my, x + 8, y + ROW3, BTN_W, BTN_H)) id = GensetMenu.BUTTON_POWER;
        else if (MekGui.in((int) mx, (int) my, x + 72, y + ROW3, BTN_H, BTN_H)) id = GensetMenu.BUTTON_REDSTONE;
        if (id >= 0 && minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }
}
