package com.jambonbeurre78.mdg.client.gui;

import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.menu.ProcessMenu;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Digester: feed (item), water and methane gauges, matter being digested, energy.
 * Small cooling tower: hot and cold water gauges, flow, fan energy.
 * Separator (refinery): crude, desalted crude and sludge gauges, shaft speed and flow, orange load bar (no energy: its
 * bowl is turned by a Create shaft).
 */
public class ProcessScreen extends AbstractContainerScreen<ProcessMenu> {
    private static final String K = "gui.mekanismdieselgenerators.process.";
    private static final int ROW = 18, GAUGE_W = 18, GAUGE_H = 60, SCR_X = 70, SCR_W = 104, POWER_X = 180;

    public ProcessScreen(ProcessMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 198;
        imageHeight = menu.panelHeight() + com.jambonbeurre78.mdg.menu.MdgMenu.INVENTORY_HEIGHT;
    }

    // motor: sound slider, set A (drive) on the left .. set B (bundle) on the right
    private static final int MIX_X = 8, MIX_Y = 118, MIX_W = 182, MIX_H = 8;
    private static final int HEAT_Y = 134, PROT_X = 108, PROT_W = 46, RESET_X = 156, RESET_W = 34;
    private int dragMix = -1;
    // motor: Mekanism redstone control button, top right of the panel
    private static final int RS_X = 176, RS_Y = 3, RS_S = 14;
    private static final net.minecraft.resources.ResourceLocation[] REDSTONE = {MekGui.tex("mek/redstone_control_disabled"),
            MekGui.tex("mek/redstone_control_high"), MekGui.tex("mek/redstone_control_low")};

    private int mixAt(double mx) {
        double f = (mx - (leftPos + MIX_X + 1)) / (double) (MIX_W - 8);
        return (int) Math.round(Math.max(0, Math.min(1, f)) * 100);
    }

    private boolean digester(ProcessControllerBlockEntity be) { return be.type == MachineType.DIGESTER; }

    private FluidTank left(ProcessControllerBlockEntity be) { return digester(be) ? be.waterTank() : be.hotTank(); }

    private FluidTank right(ProcessControllerBlockEntity be) { return digester(be) ? be.gasTank() : be.coldTank(); }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        MekGui.panel(g, x, y, imageWidth, imageHeight);
        MekGui.playerSlots(g, x, y, menu.panelHeight());
        ProcessControllerBlockEntity be = menu.blockEntity();
        if (be == null) return;
        if (be.unit != null) {
            renderUnit(g, be, x, y);
            renderDumpButtons(g, be, mx, my);
            return;
        }
        boolean dig = digester(be);
        if (dig) {
            // feed slot
            MekGui.screen(g, x + 8, y + ROW, 18, 18);
            ItemStack feed = be.feedStack();
            if (!feed.isEmpty()) {
                g.renderItem(feed, x + 9, y + ROW + 1);
                g.renderItemDecorations(font, feed, x + 9, y + ROW + 1);
            }
        }
        boolean mot = be.type.isMotor();
        int gx = dig ? x + 28 : x + 8;
        int sx = mot ? x + 8 : x + SCR_X;
        boolean sep = be.type == MachineType.SEPARATOR;
        if (sep) {
            MekGui.fluidGauge(g, gx, y + ROW, GAUGE_W, SEP_GAUGE_H, be.crudeTank().getFluid(), be.crudeTank().getCapacity());
            MekGui.fluidGauge(g, gx + 20, y + ROW, GAUGE_W, SEP_GAUGE_H, be.desaltedTank().getFluid(), be.desaltedTank().getCapacity());
            MekGui.fluidGauge(g, gx + 40, y + ROW, GAUGE_W, SEP_GAUGE_H, be.sludgeTank().getFluid(), be.sludgeTank().getCapacity());
            renderDumpButtons(g, be, mx, my);
        } else if (!mot) {
            MekGui.fluidGauge(g, gx, y + ROW, GAUGE_W, GAUGE_H, left(be).getFluid(), left(be).getCapacity());
            MekGui.fluidGauge(g, gx + 20, y + ROW, GAUGE_W, GAUGE_H, right(be).getFluid(), right(be).getCapacity());
        }
        MekGui.screen(g, sx, y + ROW, mot ? SCR_W + SCR_X - 8 : sep ? POWER_X + 10 - SCR_X : SCR_W, GAUGE_H);
        int ly = y + ROW + 4;
        List<String> lines = new ArrayList<>();
        if (mot) {
            // WEG W22 355A/B: 370 kW, 3300 V, 80.3 A, efficiency 95.3 %, cos phi 0.85; medium: W22 250S/M, 75 kW,
            // 400 V, IE3 95.4 %, cos phi 0.86. kW on the engines' scale (1400 kW = 65 536 FE/t). The drive gives
            // 50 Hz (1487 rpm at the motor) for 256 rpm at the Create shaft.
            // synchronous: 5 MW, 11 kV, 97.5 %, run at cos phi 1 (its excitation is set for it)
            boolean medium = be.type == MachineType.MOTOR_M;
            boolean sync = be.type == MachineType.MOTOR_XL;
            double kw = be.motorFe() * 1400.0 / 65536.0;
            double volts = medium ? 400.0 : sync ? 11000.0 : 3300.0;
            double amps = kw * 1000.0 / (Math.sqrt(3) * volts * (medium ? 0.954 : sync ? 0.975 : 0.953) * (medium ? 0.86 : sync ? 1.0 : 0.85));
            double hz = 50.0 * Math.abs(be.motorRpm()) / 256.0;
            boolean overload = be.stalled();
            lines.add(tr(be.tripped() ? "motor.tripped" : overload ? "motor.stalled" : be.working() ? "motor.running"
                    : be.powered() ? "motor.idle" : "no_power"));
            lines.add(tr("motor.speed", Math.round(Math.abs(be.motorRpm())), String.format(Locale.ROOT, "%.1f", hz)));
            lines.add(tr("motor.power", String.format(Locale.ROOT, "%.0f", kw), be.motorFe()));
            lines.add(tr("motor.current", String.format(Locale.ROOT, amps < 10 ? "%.1f" : "%.0f", amps),
                    medium ? "400 V" : sync ? "11 kV" : "3.3 kV"));
            lines.add(tr("motor.stress", Math.round(be.motorStress()), Math.round(be.motorCapacity())));
            if (sync) lines.add(tr("motor.cooling", Math.round(be.coolerShare() * 100), be.coldWater()));
        } else if (sep) {
            lines.add(tr(be.shaftStalled() ? "separator.stalled" : be.working() ? "running" : be.powered() ? "waiting" : "separator.no_shaft"));
            lines.add(tr("separator.speed", Math.round(be.shaftRpm())));
            lines.add(tr("separator.flow", (int) be.rateNow()));
            lines.add(tr("separator.hour", String.format(Locale.ROOT, "%.0f", be.rateNow() * 72)));
            lines.add(tr("separator.torque", Math.round(ProcessControllerBlockEntity.shaftImpact(be.type) * be.shaftRpm()
                    * (be.working() ? 1 : 0.1))));
        } else if (dig) {
            lines.add(tr(be.working() ? "running" : be.powered() ? "waiting" : "no_power"));
            lines.add(tr("digester.matter", (int) be.pending()));
            lines.add(tr("digester.rate", String.format(Locale.ROOT, "%.2f", be.rateNow())));
            lines.add(tr("digester.hour", String.format(Locale.ROOT, "%.0f", be.rateNow() * 72)));
        } else {
            lines.add(tr(be.working() ? (be.powered() ? "fan" : "natural") : "idle"));
            lines.add(tr("cooltower.flow", (int) be.rateNow()));
            lines.add(tr("cooltower.hour", String.format(Locale.ROOT, "%.0f", be.rateNow() * 72)));
        }
        for (String l : lines) {
            int col = l.equals(tr("no_power")) || l.equals(tr("motor.tripped")) || l.equals(tr("motor.stalled"))
                    || l.equals(tr("separator.stalled")) || l.equals(tr("separator.no_shaft"))
                    ? MekGui.SCREEN_BAD : MekGui.SCREEN_TEXT;
            MekGui.screenLine(g, font, l, sx + 4, ly, col);
            ly += 10;
        }
        if (!sep) MekGui.powerBar(g, x + POWER_X, y + ROW, 10, GAUGE_H, be.energyStored() / (double) be.energyCap());
        double f = sep ? be.rateNow() / Math.max(1, com.jambonbeurre78.mdg.Config.SEPARATOR_FLOW.get())
                : mot ? be.motorFe() / (double) Math.max(1, ProcessControllerBlockEntity.motorMaxFe(be.type))
                : dig ? Math.min(1, be.pending() / 4000.0) : be.rateNow() / Math.max(1, com.jambonbeurre78.mdg.Config.SMALL_TOWER_FLOW.get());
        g.drawString(font, Component.translatable(K + (sep ? "separator.load" : mot ? "motor.load" : dig ? "digester.load" : "cooltower.load")), x + 8, y + 84, MekGui.TEXT, false);
        MekGui.hBar(g, x + 8, y + 95, 182, 7, f, sep ? 0xFFF08020 : mot ? 0xFFF0B030 : dig ? 0xFF7FC860 : 0xFF4FA8FF);
        if (mot) {
            int mix = dragMix >= 0 ? dragMix : be.soundMix();
            g.drawString(font, Component.translatable(K + "motor.sound"), x + 8, y + MIX_Y - 11, MekGui.TEXT, false);
            String ab = "A " + (100 - mix) + " %  \u00b7  B " + mix + " %";
            g.drawString(font, ab, x + MIX_X + MIX_W - font.width(ab), y + MIX_Y - 11, MekGui.TEXT, false);
            int bx = x + MIX_X, by = y + MIX_Y;
            MekGui.hBar(g, bx, by, MIX_W, MIX_H, mix / 100.0, 0xFF5AA0E0);
            int kx = bx + 1 + (MIX_W - 8) * mix / 100;
            MekGui.nine(g, MekGui.BUTTON, kx, by - 2, 6, MIX_H + 4, 2, 0, 20, 200, 20, 200, 60);
            // winding temperature, thermal protection (trips at 155 degC; without it the winding burns at 200 degC)
            float c = be.windingC();
            g.drawString(font, Component.translatable(K + "motor.winding", String.format(Locale.ROOT, "%.0f", c)), x + 8, y + HEAT_Y, MekGui.TEXT, false);
            double hf = (c - ProcessControllerBlockEntity.AMBIENT) / (ProcessControllerBlockEntity.BURN_C - ProcessControllerBlockEntity.AMBIENT);
            MekGui.hBar(g, x + 8, y + HEAT_Y + 11, 94, 7, hf, c >= ProcessControllerBlockEntity.TRIP_C - 15 ? 0xFFFF4030 : c >= 120 ? 0xFFFFA030 : 0xFF50C878);
            MekGui.button(g, font, x + PROT_X, y + HEAT_Y - 1, PROT_W, 16,
                    Component.translatable(K + (be.protection() ? "motor.protection_on" : "motor.protection_off")),
                    MekGui.in(mx, my, x + PROT_X, y + HEAT_Y - 1, PROT_W, 16), true);
            MekGui.iconButton(g, x + RS_X, y + RS_Y, RS_S, REDSTONE[be.redstoneMode().ordinal()], MekGui.in(mx, my, x + RS_X, y + RS_Y, RS_S, RS_S));
            boolean canReset = be.tripped() && c < ProcessControllerBlockEntity.RESET_C;
            MekGui.button(g, font, x + RESET_X, y + HEAT_Y - 1, RESET_W, 16, Component.translatable(K + "motor.reset"),
                    MekGui.in(mx, my, x + RESET_X, y + HEAT_Y - 1, RESET_W, 16), canReset);
        }
    }

    // refinery units: gauges in a row (inputs first), the item output, the screen, the load bar
    private static final int U_GAUGE_H = 40, U_SCR_Y = 72, U_SCR_H = 44, U_BAR_Y = 132;
    // dump mode buttons (Mekanism's gas mode icons, 10 x 10) under the output gauges; the separator's gauges are shorter
    private static final int DUMP_S = 10, U_DUMP_Y = ROW + U_GAUGE_H + 2, SEP_GAUGE_H = 48, SEP_DUMP_Y = ROW + SEP_GAUGE_H + 2;
    private static final net.minecraft.resources.ResourceLocation[] DUMP = {MekGui.tex("mek/gas_mode_idle"),
            MekGui.tex("mek/gas_mode_excess"), MekGui.tex("mek/gas_mode_dump")};

    /** The item output's dump button (index in place of a meter's). */
    private static final int ITEM_BUTTON = -100;

    private ProcessControllerBlockEntity.DumpMode modeOf(ProcessControllerBlockEntity be, int m) {
        if (m == ITEM_BUTTON) return be.itemDump() ? ProcessControllerBlockEntity.DumpMode.EXCESS : ProcessControllerBlockEntity.DumpMode.IDLE;
        return be.dumpMode(m);
    }

    /** The dump buttons of the screen: {x, y, meter index} (screen coordinates). */
    private List<int[]> dumpButtons(ProcessControllerBlockEntity be) {
        List<int[]> out = new ArrayList<>();
        if (be.unit != null) {
            var tanks = be.refineryTanks();
            int gx = leftPos + 8;
            for (int i = 0; i < be.unit.slots().size(); i++) {
                var sl = be.unit.slots().get(i);
                if (!sl.isItem() && i > 0 && tanks[i] == tanks[0]) continue;
                if (!sl.isItem()) {
                    int m = be.meterOf(tanks[i]);
                    if (be.dumpable(m)) out.add(new int[]{gx + (GAUGE_W - DUMP_S) / 2, topPos + U_DUMP_Y, m});
                } else if (!sl.input()) out.add(new int[]{gx + (GAUGE_W - DUMP_S) / 2, topPos + U_DUMP_Y, ITEM_BUTTON});
                gx += 20;
            }
        } else if (be.type == MachineType.SEPARATOR) {
            int m1 = be.meterOf(be.desaltedTank()), m2 = be.meterOf(be.sludgeTank());
            out.add(new int[]{leftPos + 28 + (GAUGE_W - DUMP_S) / 2, topPos + SEP_DUMP_Y, m1});
            out.add(new int[]{leftPos + 48 + (GAUGE_W - DUMP_S) / 2, topPos + SEP_DUMP_Y, m2});
        }
        return out;
    }

    private void renderDumpButtons(GuiGraphics g, ProcessControllerBlockEntity be, int mx, int my) {
        for (int[] b : dumpButtons(be)) {
            g.blit(DUMP[modeOf(be, b[2]).ordinal()], b[0], b[1], 0, 0, DUMP_S, DUMP_S, DUMP_S, DUMP_S);
            if (MekGui.in(mx, my, b[0], b[1], DUMP_S, DUMP_S)) g.fill(b[0], b[1], b[0] + DUMP_S, b[1] + DUMP_S, 0x40FFFFFF);
        }
    }

    private void renderUnit(GuiGraphics g, ProcessControllerBlockEntity be, int x, int y) {
        var unit = be.unit;
        var tanks = be.refineryTanks();
        int gx = x + 8;
        for (int i = 0; i < unit.slots().size(); i++) {
            var sl = unit.slots().get(i);
            if (sl.isItem()) {
                MekGui.screen(g, gx, y + ROW + U_GAUGE_H - 18, 18, 18);
                ItemStack it = sl.input() ? be.refineryItemIn() : be.refineryItem();
                if (!it.isEmpty()) {
                    g.renderItem(it, gx + 1, y + ROW + U_GAUGE_H - 17);
                    g.renderItemDecorations(font, it, gx + 1, y + ROW + U_GAUGE_H - 17);
                }
            } else if (i > 0 && tanks[i] == tanks[0]) {
                continue;
            } else {
                MekGui.fluidGauge(g, gx, y + ROW, GAUGE_W, U_GAUGE_H, tanks[i].getFluid(), tanks[i].getCapacity());
            }
            gx += 20;
        }
        if (unit.fe() > 0) MekGui.powerBar(g, x + POWER_X, y + ROW, 10, U_GAUGE_H, be.energyStored() / (double) be.energyCap());
        MekGui.screen(g, x + 8, y + U_SCR_Y, 182, U_SCR_H);
        List<String> lines = new ArrayList<>();
        boolean shaft = unit.shaft();
        lines.add(tr(be.shaftStalled() ? "separator.stalled" : be.working() ? "running"
                : be.powered() ? "waiting" : shaft ? "separator.no_shaft" : "no_power"));
        if (shaft) lines.add(tr("separator.speed", Math.round(be.shaftRpm())) + "   "
                + tr("separator.torque", Math.round(ProcessControllerBlockEntity.shaftImpact(be.type) * be.shaftRpm() * (be.working() ? 1 : 0.1))));
        else if (unit.fe() > 0) lines.add(tr("unit.energy", unit.fe()));
        lines.add(tr("separator.flow", (int) be.rateNow()) + "   " + tr("separator.hour", String.format(Locale.ROOT, "%.0f", be.rateNow() * 72)));
        int ly = y + U_SCR_Y + 4;
        for (String l : lines) {
            int col = l.equals(tr("no_power")) || l.equals(tr("separator.stalled")) || l.equals(tr("separator.no_shaft"))
                    ? MekGui.SCREEN_BAD : MekGui.SCREEN_TEXT;
            MekGui.screenLine(g, font, l, x + 12, ly, col);
            ly += 10;
        }
        g.drawString(font, Component.translatable(K + "unit.load"), x + 8, y + U_BAR_Y - 11, MekGui.TEXT, false);
        MekGui.hBar(g, x + 8, y + U_BAR_Y, 182, 7, be.rateNow() / Math.max(1, unit.flow()), 0xFFF08020);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        ProcessControllerBlockEntity be = menu.blockEntity();
        if (be != null && minecraft != null && minecraft.gameMode != null)
            for (int[] b : dumpButtons(be))
                if (MekGui.in((int) mx, (int) my, b[0], b[1], DUMP_S, DUMP_S)) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, b[2] == ITEM_BUTTON ? com.jambonbeurre78.mdg.menu.ProcessMenu.BUTTON_ITEM_DUMP
                            : com.jambonbeurre78.mdg.menu.ProcessMenu.BUTTON_DUMP_BASE + b[2]);
                    minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
                    return true;
                }
        if (be != null && be.type.isMotor() && MekGui.in((int) mx, (int) my, leftPos + MIX_X, topPos + MIX_Y - 2, MIX_W, MIX_H + 4)) {
            dragMix = mixAt(mx);
            return true;
        }
        if (be != null && be.type.isMotor() && minecraft != null && minecraft.gameMode != null) {
            int id = MekGui.in((int) mx, (int) my, leftPos + PROT_X, topPos + HEAT_Y - 1, PROT_W, 16) ? com.jambonbeurre78.mdg.menu.ProcessMenu.BUTTON_PROTECTION
                    : MekGui.in((int) mx, (int) my, leftPos + RESET_X, topPos + HEAT_Y - 1, RESET_W, 16) ? com.jambonbeurre78.mdg.menu.ProcessMenu.BUTTON_RESET
                    : MekGui.in((int) mx, (int) my, leftPos + RS_X, topPos + RS_Y, RS_S, RS_S) ? com.jambonbeurre78.mdg.menu.ProcessMenu.BUTTON_REDSTONE : -1;
            if (id >= 0) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
                minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragMix >= 0) { dragMix = mixAt(mx); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragMix >= 0) {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, com.jambonbeurre78.mdg.menu.ProcessMenu.SOUND_MIX_BASE + dragMix);
            }
            dragMix = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private static String tr(String key, Object... args) { return Component.translatable(K + key, args).getString(); }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 6, MekGui.TEXT, false);
        g.drawString(font, playerInventoryTitle, 8, menu.panelHeight() + 3, MekGui.TEXT, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        ProcessControllerBlockEntity be = menu.blockEntity();
        if (be == null) return;
        for (int[] b : dumpButtons(be))
            if (MekGui.in(mx, my, b[0], b[1], DUMP_S, DUMP_S)) {
                String mode = modeOf(be, b[2]).name().toLowerCase(Locale.ROOT);
                g.renderComponentTooltip(font, List.of(
                        Component.translatable("gui.mekanismdieselgenerators.dump_mode", Component.translatable("gui.mekanismdieselgenerators.dump." + mode)),
                        Component.translatable("gui.mekanismdieselgenerators.dump." + mode + (b[2] == ITEM_BUTTON && !mode.equals("idle") ? ".items" : "") + ".desc",
                                ProcessControllerBlockEntity.ITEM_KEEP).withStyle(net.minecraft.ChatFormatting.GRAY),
                        Component.translatable("gui.mekanismdieselgenerators.dump.click").withStyle(net.minecraft.ChatFormatting.DARK_GRAY)), mx, my);
                return;
            }
        if (be.unit != null) {
            List<Component> tip = new ArrayList<>();
            int ux = leftPos + 8;
            var tanks = be.refineryTanks();
            for (int i = 0; i < be.unit.slots().size(); i++) {
                var sl = be.unit.slots().get(i);
                if (!sl.isItem() && i > 0 && tanks[i] == tanks[0]) continue;
                if (MekGui.in(mx, my, ux, topPos + ROW, GAUGE_W, U_GAUGE_H)) {
                    tip.add(Component.translatable(K + "unit." + (sl.input() ? "in" : "out"),
                            Component.translatable(K + "slot." + sl.key())));
                    if (sl.isItem()) {
                        ItemStack it = sl.input() ? be.refineryItemIn() : be.refineryItem();
                        tip.add(it.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty")
                                : Component.literal(it.getCount() + " x ").append(it.getHoverName()));
                    } else {
                        FluidStack st = tanks[i].getFluid();
                        tip.add(st.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty")
                                : Component.translatable("gui.mekanismdieselgenerators.amount", st.getHoverName(), st.getAmount(), tanks[i].getCapacity()));
                    }
                }
                ux += 20;
            }
            if (be.unit.fe() > 0 && MekGui.in(mx, my, leftPos + POWER_X, topPos + ROW, 10, U_GAUGE_H))
                tip.add(Component.translatable("gui.mekanismdieselgenerators.energy", be.energyStored(), be.energyCap()));
            if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
            return;
        }
        boolean dig = digester(be);
        int gx = dig ? leftPos + 28 : leftPos + 8;
        List<Component> tip = new ArrayList<>();
        if (dig && MekGui.in(mx, my, leftPos + 8, topPos + ROW, 18, 18)) {
            tip.add(Component.translatable(K + "digester.feed"));
            ItemStack s = be.feedStack();
            tip.add(s.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty")
                    : Component.literal(s.getCount() + " x ").append(s.getHoverName()));
        } else if (be.type == MachineType.SEPARATOR && MekGui.in(mx, my, gx, topPos + ROW, GAUGE_W, SEP_GAUGE_H)) {
            tankTip(tip, "crude", be.crudeTank());
        } else if (be.type == MachineType.SEPARATOR && MekGui.in(mx, my, gx + 20, topPos + ROW, GAUGE_W, SEP_GAUGE_H)) {
            tankTip(tip, "desalted", be.desaltedTank());
        } else if (be.type == MachineType.SEPARATOR && MekGui.in(mx, my, gx + 40, topPos + ROW, GAUGE_W, SEP_GAUGE_H)) {
            tankTip(tip, "sludge", be.sludgeTank());
        } else if (!be.type.isMotor() && MekGui.in(mx, my, gx, topPos + ROW, GAUGE_W, GAUGE_H)) {
            tankTip(tip, dig ? "water" : "hot", left(be));
        } else if (!be.type.isMotor() && MekGui.in(mx, my, gx + 20, topPos + ROW, GAUGE_W, GAUGE_H)) {
            tankTip(tip, dig ? "methane" : "cold", right(be));
        } else if (be.type != MachineType.SEPARATOR && MekGui.in(mx, my, leftPos + POWER_X, topPos + ROW, 10, GAUGE_H)) {
            tip.add(Component.translatable("gui.mekanismdieselgenerators.energy", be.energyStored(), be.energyCap()));
        } else if (be.type.isMotor() && MekGui.in(mx, my, leftPos + RS_X, topPos + RS_Y, RS_S, RS_S)) {
            tip.add(Component.translatable("gui.mekanismdieselgenerators.redstone_mode",
                    Component.translatable("gui.mekanismdieselgenerators.redstone." + (be.motorAnalog() ? "analog" : be.redstoneMode().name().toLowerCase(Locale.ROOT)))));
            tip.add(Component.translatable("gui.mekanismdieselgenerators.redstone_any_block"));
        }
        if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, my);
    }

    private void tankTip(List<Component> tip, String key, FluidTank tank) {
        FluidStack s = tank.getFluid();
        tip.add(Component.translatable(K + "tank." + key));
        tip.add(s.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty")
                : Component.translatable("gui.mekanismdieselgenerators.amount", s.getHoverName(), s.getAmount(), tank.getCapacity()));
    }
}
