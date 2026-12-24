package com.jambonbeurre78.mdg.client.gui;

import com.jambonbeurre78.mdg.power.CabinetActionPayload;
import com.jambonbeurre78.mdg.power.CabinetBlock;
import com.jambonbeurre78.mdg.power.CabinetMenu;
import com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Switchgear cabinet panel: a single-line diagram (bus, breakers in their state colours: green on, grey open, orange
 * overload, red tripped), then a row per feeder (incomer / tie: one row for the main switch): name, live flow against
 * the rating, rating (typed), trips, Open / Close / Reset; totals and the automation signals. Everything goes to the
 * server (CabinetActionPayload); the readings come back with the block entity's sync.
 */
public class CabinetScreen extends AbstractContainerScreen<CabinetMenu> {
    private static final String K = "gui.mekanismdieselgenerators.cabinet.";
    private static final int W = 340, H = 222, DIAG_Y = 18, DIAG_H = 62, ROW_Y = 86, ROW_H = 24;
    private static final int BTN_H = 14;
    private static final int[] STATE_COLOR = {0xFF8B8B8B, 0xFF3C7A4E, 0xFF3CFE6A, 0xFFFFA020, 0xFFFF4040};

    // columns, computed from the screen width and the button labels (init)
    private int nameX, nameW, barX, barW, ratedX, ratedW, btnX, btnW;

    private final List<EditBox> nameBoxes = new ArrayList<>(), ratedBoxes = new ArrayList<>();
    private final String[] sentName = new String[4], sentRated = new String[4];

    public CabinetScreen(CabinetMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = W;
        imageHeight = H;
    }

    private boolean feeder() {
        PowerCabinetBlockEntity be = menu.blockEntity();
        return be != null && be.kind() == CabinetBlock.Kind.FEEDER;
    }

    private int rows() {
        PowerCabinetBlockEntity be = menu.blockEntity();
        return feeder() ? (be == null ? 4 : be.count()) : 1;
    }

    private int sel;                                   // the feeder the face map assigns
    private static final int SEL_W = 14, FACE_W = 34, FACE_H = 11;
    /** Face map cells: code, column (0..2), row (0..3): top; upper left / back / right; lower left / back / right; bottom. */
    private static final int[][] FACE_CELLS = {
            {PowerCabinetBlockEntity.UT, 1, 0}, {PowerCabinetBlockEntity.UL, 0, 1}, {PowerCabinetBlockEntity.UB, 1, 1}, {PowerCabinetBlockEntity.UR, 2, 1},
            {PowerCabinetBlockEntity.LL, 0, 2}, {PowerCabinetBlockEntity.LB, 1, 2}, {PowerCabinetBlockEntity.LR, 2, 2}, {PowerCabinetBlockEntity.LD, 1, 3}};
    private static final String[] FACE_KEYS = {"upper_left", "upper_right", "top", "upper_back", "lower_left", "lower_right", "bottom", "lower_back"};

    private int faceX() { return leftPos + imageWidth - 6 - 3 * (FACE_W + 2) - 4; }
    private int faceY() { return topPos + DIAG_Y + 9; }
    private int cellX(int[] c) { return faceX() + c[1] * (FACE_W + 2); }
    private int cellY(int[] c) { return faceY() + c[2] * (FACE_H + 2); }
    private int countX() { return leftPos + imageWidth - 8 - 14; }

    @Override
    protected void init() {
        // the panel never wider than the screen (GUI scale 4 at 1280x720 is 320 wide); the columns follow
        imageWidth = Math.max(200, Math.min(W, width - 4));
        super.init();
        int labels = Math.max(font.width(tr("open")), Math.max(font.width(tr("close")), font.width(tr("reset")))) + 6;
        btnW = Math.max(22, Math.min(labels, (imageWidth - 120) / 3));
        btnX = imageWidth - 8 - (3 * btnW + 4);
        nameX = 8 + SEL_W + 2;
        int usable = btnX - nameX - 8;
        nameW = usable * 36 / 100;
        barX = nameX + nameW + 4;
        barW = usable * 30 / 100;
        ratedX = barX + barW + 4;
        ratedW = Math.max(30, usable - nameW - barW - 8);
        nameBoxes.clear();
        ratedBoxes.clear();
        PowerCabinetBlockEntity be = menu.blockEntity();
        for (int n = 0; n < rows(); n++) {
            int y = topPos + ROW_Y + n * ROW_H;
            EditBox name = new EditBox(font, leftPos + nameX, y + 2, nameW, 12, Component.translatable(K + "name"));
            name.setMaxLength(PowerCabinetBlockEntity.NAME_MAX);
            name.setHint(Component.translatable(K + "feeder", n + 1).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            name.setValue(be == null ? "" : be.name(n));
            sentName[n] = name.getValue();
            EditBox rated = new EditBox(font, leftPos + ratedX, y + 2, ratedW, 12, Component.translatable(K + "rated"));
            rated.setMaxLength(10);
            rated.setFilter(s -> s.chars().allMatch(Character::isDigit));
            rated.setValue(be == null ? "" : Integer.toString(be.ratedOf(n)));
            sentRated[n] = rated.getValue();
            nameBoxes.add(addRenderableWidget(name));
            ratedBoxes.add(addRenderableWidget(rated));
        }
    }

    private void send(int action, int slot, int value, String text) {
        PacketDistributor.sendToServer(new CabinetActionPayload(menu.pos, action, slot, value, text));
    }

    /** Typed fields go to the server on Enter or when they lose focus. */
    private void commit() {
        for (int n = 0; n < nameBoxes.size(); n++) {
            EditBox name = nameBoxes.get(n), rated = ratedBoxes.get(n);
            if (!name.isFocused() && !name.getValue().equals(sentName[n])) {
                sentName[n] = name.getValue();
                send(PowerCabinetBlockEntity.ACT_NAME, n, 0, name.getValue());
            }
            if (!rated.isFocused() && !rated.getValue().equals(sentRated[n]) && !rated.getValue().isEmpty()) {
                sentRated[n] = rated.getValue();
                try {
                    send(PowerCabinetBlockEntity.ACT_RATED, n, Integer.parseInt(rated.getValue()), "");
                } catch (NumberFormatException ignored) { }
            }
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        PowerCabinetBlockEntity be = menu.blockEntity();
        if (be == null) return;
        for (int n = 0; n < nameBoxes.size(); n++) {
            boolean on = n < rows();
            nameBoxes.get(n).visible = on;
            nameBoxes.get(n).active = on;
            ratedBoxes.get(n).visible = on;
            ratedBoxes.get(n).active = on;
        }
        if (sel >= rows()) sel = 0;
        // fields not being typed in follow the server
        for (int n = 0; n < nameBoxes.size(); n++) {
            EditBox name = nameBoxes.get(n), rated = ratedBoxes.get(n);
            if (!name.isFocused() && name.getValue().equals(sentName[n]) && !be.name(n).equals(sentName[n])) {
                name.setValue(be.name(n));
                sentName[n] = be.name(n);
            }
            String r = Integer.toString(be.ratedOf(n));
            if (!rated.isFocused() && rated.getValue().equals(sentRated[n]) && !r.equals(sentRated[n])) {
                rated.setValue(r);
                sentRated[n] = r;
            }
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        for (EditBox b : focusedBoxes()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                b.setFocused(false);
                setFocused(null);
                commit();
                return true;
            }
            if (key != GLFW.GLFW_KEY_ESCAPE) return b.keyPressed(key, scan, mods) || true;   // no inventory key while typing
        }
        return super.keyPressed(key, scan, mods);
    }

    private List<EditBox> focusedBoxes() {
        List<EditBox> l = new ArrayList<>();
        for (EditBox b : nameBoxes) if (b.isFocused()) l.add(b);
        for (EditBox b : ratedBoxes) if (b.isFocused()) l.add(b);
        return l;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        boolean r = super.mouseClicked(mx, my, button);
        for (EditBox b : nameBoxes) if (!b.isMouseOver(mx, my)) b.setFocused(false);
        for (EditBox b : ratedBoxes) if (!b.isMouseOver(mx, my)) b.setFocused(false);
        commit();
        if (button == 0 && feeder() && menu.blockEntity() != null) {
            PowerCabinetBlockEntity be = menu.blockEntity();
            int top = topPos + 3;
            if (MekGui.in((int) mx, (int) my, countX(), top, 14, 12) && be.count() < 4) { send(PowerCabinetBlockEntity.ACT_COUNT, 0, be.count() + 1, ""); return true; }
            if (MekGui.in((int) mx, (int) my, countX() - 46, top, 14, 12) && be.count() > 1) { send(PowerCabinetBlockEntity.ACT_COUNT, 0, be.count() - 1, ""); return true; }
            for (int n = 0; n < rows(); n++) {
                if (MekGui.in((int) mx, (int) my, leftPos + 8, topPos + ROW_Y + n * ROW_H + 1, SEL_W, BTN_H)) { sel = n; return true; }
            }
            for (int[] c : FACE_CELLS) {
                if (!MekGui.in((int) mx, (int) my, cellX(c), cellY(c), FACE_W, FACE_H)) continue;
                int at = be.feederAt(c[0]);
                if (at == sel) send(PowerCabinetBlockEntity.ACT_FACE, sel, PowerCabinetBlockEntity.FACE_DEFAULT, "");
                else if (at < 0 && be.faceFree(c[0])) send(PowerCabinetBlockEntity.ACT_FACE, sel, c[0], "");
                return true;
            }
        }
        if (button == 0) {
            for (int n = 0; n < rows(); n++) {
                int y = topPos + ROW_Y + n * ROW_H + 1;
                for (int a = 0; a < 3; a++) {
                    if (MekGui.in((int) mx, (int) my, leftPos + btnX + a * (btnW + 2), y, btnW, BTN_H)) {
                        send(a == 0 ? PowerCabinetBlockEntity.ACT_OPEN : a == 1 ? PowerCabinetBlockEntity.ACT_CLOSE
                                : PowerCabinetBlockEntity.ACT_RESET, n, 0, "");
                        return true;
                    }
                }
            }
        }
        return r;
    }

    @Override
    public void removed() {
        for (EditBox b : nameBoxes) b.setFocused(false);
        for (EditBox b : ratedBoxes) b.setFocused(false);
        commit();
        super.removed();
    }

    // ------------------------------------------------------------------------------------------ drawing
    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        MekGui.panel(g, x, y, imageWidth, imageHeight);
        PowerCabinetBlockEntity be = menu.blockEntity();
        if (be == null) return;
        MekGui.screen(g, x + 6, y + DIAG_Y, imageWidth - 12, DIAG_H);
        diagram(g, be, x + 6, y + DIAG_Y, imageWidth - 12);
        for (int n = 0; n < rows(); n++) {
            int ry = y + ROW_Y + n * ROW_H;
            int rated = Math.max(1, be.ratedOf(n));
            double flow = be.flow(n);
            int state = be.feederState(n);
            if (feeder()) MekGui.button(g, font, x + 8, ry + 1, SEL_W, BTN_H, Component.literal("F" + (n + 1)), n == sel || MekGui.in(mx, my, x + 8, ry + 1, SEL_W, BTN_H), n != sel);
            MekGui.hBar(g, x + barX, ry + 2, barW, 6, flow / rated, STATE_COLOR[state]);
            MekGui.screenLine(g, font, fmt(flow) + " FE/t", x + barX, ry + 10, 0x404040);
            MekGui.screenLine(g, font, tr("trips", be.trips(n)), x + ratedX, ry + 15, be.trips(n) > 0 ? 0xB03030 : 0x404040);
            String[] labels = {tr("open"), tr("close"), tr("reset")};
            for (int a = 0; a < 3; a++) {
                int bx = x + btnX + a * (btnW + 2);
                boolean active = a != 2 || be.isTripped(n) || be.isOpen(n) || !be.closed() && !feeder();
                MekGui.button(g, font, bx, ry + 1, btnW, BTN_H, Component.literal(labels[a]), MekGui.in(mx, my, bx, ry + 1, btnW, BTN_H), active);
            }
        }
        if (feeder()) {
            faceMap(g, be, mx, my);
            int cx = countX();
            MekGui.button(g, font, cx - 46, y + 3, 14, 12, Component.literal("-"), MekGui.in(mx, my, cx - 46, y + 3, 14, 12), be.count() > 1);
            MekGui.button(g, font, cx, y + 3, 14, 12, Component.literal("+"), MekGui.in(mx, my, cx, y + 3, 14, 12), be.count() < 4);
            g.drawString(font, Integer.toString(be.count()), cx - 15 - font.width(Integer.toString(be.count())) / 2, y + 5, 0x202020, false);
            g.drawString(font, tr("count"), cx - 46 - 4 - font.width(tr("count")), y + 5, 0x404040, false);
        }
        int ty = y + ROW_Y + rows() * ROW_H + 2;
        double in = feeder() ? be.flow(PowerCabinetBlockEntity.IN) : be.flow(0), out = 0;
        if (feeder()) for (int n = 0; n < 4; n++) out += be.flow(n); else out = in;
        g.drawString(font, tr("total", fmt(in), fmt(out)), x + 8, ty, MekGui.TEXT, false);
        MekGui.screenLine(g, font, clip(tr("faces." + be.kind().name().toLowerCase(Locale.ROOT))), x + 8, ty + 12, 0x404040);
        MekGui.screenLine(g, font, clip(tr(feeder() ? "signals.feeder" : "signals.switch")), x + 8, ty + 21, 0x606060);
    }

    /** Single-line diagram: the bus and a breaker per feeder (incomer: incoming line, switch, bus; tie: bus, switch, bus). */
    private void diagram(GuiGraphics g, PowerCabinetBlockEntity be, int x, int y, int w) {
        int bus = 0xFFD08A3C, line = 0xFFB0B0B0;
        switch (be.kind()) {
            case FEEDER -> {
                g.fill(x + 8, y + 8, x + w - 124, y + 11, bus);
                MekGui.screenLine(g, font, tr("bus"), x + 10, y + 2, MekGui.SCREEN_TEXT);
                int dw = w - 124;                       // the face map takes the right part of the panel
                for (int n = 0; n < be.count(); n++) {
                    int cx = x + 24 + n * ((dw - 48) / 3);
                    int c = STATE_COLOR[be.feederState(n)];
                    g.fill(cx, y + 11, cx + 1, y + 20, line);
                    breaker(g, cx - 5, y + 20, c, be.feederState(n) != PowerCabinetBlockEntity.OPEN && be.feederState(n) != PowerCabinetBlockEntity.TRIPPED);
                    g.fill(cx, y + 30, cx + 1, y + 42, line);
                    g.fill(cx - 3, y + 42, cx + 4, y + 43, line);
                    String label = be.name(n).isEmpty() ? "F" + (n + 1) : font.plainSubstrByWidth(be.name(n), (dw - 48) / 3 * 4 / 3 - 4);
                    MekGui.screenLine(g, font, label, cx - font.width(label) * 3 / 8, y + 46, MekGui.SCREEN_TEXT);
                    MekGui.screenLine(g, font, fmt(be.flow(n)), cx - font.width(fmt(be.flow(n))) * 3 / 8, y + 54, c);
                }
            }
            case INCOMER -> {
                int cx = x + w / 2;
                MekGui.screenLine(g, font, tr("incoming"), cx + 8, y + 4, MekGui.SCREEN_TEXT);
                g.fill(cx, y + 3, cx + 1, y + 20, line);
                breaker(g, cx - 5, y + 20, STATE_COLOR[be.feederState(0)], be.closed());
                g.fill(cx, y + 30, cx + 1, y + 42, line);
                g.fill(x + 8, y + 42, x + w - 8, y + 45, bus);
                MekGui.screenLine(g, font, tr("bus") + "  " + fmt(be.flow(0)) + " FE/t", x + 10, y + 49, MekGui.SCREEN_TEXT);
            }
            default -> {
                int cx = x + w / 2;
                g.fill(x + 8, y + 24, cx - 6, y + 27, bus);
                g.fill(cx + 7, y + 24, x + w - 8, y + 27, bus);
                breaker(g, cx - 5, y + 20, STATE_COLOR[be.feederState(0)], be.closed());
                MekGui.screenLine(g, font, tr("left"), x + 10, y + 14, MekGui.SCREEN_TEXT);
                MekGui.screenLine(g, font, tr("right"), x + w - 10 - font.width(tr("right")) * 3 / 4, y + 14, MekGui.SCREEN_TEXT);
                MekGui.screenLine(g, font, fmt(be.flow(0)) + " FE/t", cx - 12, y + 36, MekGui.SCREEN_TEXT);
            }
        }
    }

    /** Where each feeder leaves, seen from the front: the cabinet's two halves, the top, the bottom and the back; click a free face to send the
     * selected feeder (F1..F4 of the rows) out by it, click its own face to put it back on the standard one. */
    private void faceMap(GuiGraphics g, PowerCabinetBlockEntity be, int mx, int my) {
        MekGui.screenLine(g, font, tr("faces_title"), faceX(), topPos + DIAG_Y + 1, MekGui.SCREEN_TEXT);
        for (int[] c : FACE_CELLS) {
            int cx = cellX(c), cy = cellY(c);
            int at = be.feederAt(c[0]);
            boolean free = be.faceFree(c[0]);
            int fill = !free ? 0xFF303030 : at < 0 ? 0xFF4A4A4A : at == sel ? 0xFF3C7A4E : 0xFF7A6030;
            g.fill(cx, cy, cx + FACE_W, cy + FACE_H, 0xFF101010);
            g.fill(cx + 1, cy + 1, cx + FACE_W - 1, cy + FACE_H - 1, MekGui.in(mx, my, cx, cy, FACE_W, FACE_H) && free ? fill + 0x00202020 : fill);
            String t = !free ? "x" : at < 0 ? "-" : "F" + (at + 1);
            g.drawCenteredString(font, t, cx + FACE_W / 2, cy + 2, free ? 0xFFFFFF : 0x808080);
        }
    }

    /** A breaker box in its state colour, its blade closed (vertical) or open (slanted). */
    private static void breaker(GuiGraphics g, int x, int y, int color, boolean closed) {
        g.fill(x, y, x + 11, y + 10, 0xFF202020);
        g.fill(x + 1, y + 1, x + 10, y + 9, color);
        if (closed) g.fill(x + 5, y + 1, x + 6, y + 9, 0xFF202020);
        else for (int i = 0; i < 7; i++) g.fill(x + 2 + i, y + 8 - i, x + 3 + i, y + 9 - i, 0xFF202020);
    }

    /** A line of the 0.75 scale footer cut to the panel's width. */
    private String clip(String t) { return font.plainSubstrByWidth(t, (imageWidth - 16) * 4 / 3); }

    private static String fmt(double v) { return String.format(Locale.ROOT, "%,.0f", v).replace(',', ' '); }

    private static String tr(String key, Object... args) { return Component.translatable(K + key, args).getString(); }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 6, MekGui.TEXT, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        PowerCabinetBlockEntity be = menu.blockEntity();
        if (be == null) return;
        if (feeder()) {
            for (int[] c : FACE_CELLS) {
                if (!MekGui.in(mx, my, cellX(c), cellY(c), FACE_W, FACE_H)) continue;
                int at = be.feederAt(c[0]);
                List<Component> tip = new ArrayList<>();
                tip.add(Component.translatable(K + "face." + FACE_KEYS[c[0]]));
                tip.add(Component.translatable(K + (!be.faceFree(c[0]) ? "face_covered" : at < 0 ? "face_assign" : at == sel ? "face_reset" : "face_used"), sel + 1, at + 1));
                g.renderComponentTooltip(font, tip, mx, my);
            }
        }
        for (int n = 0; n < rows(); n++) {
            int y = topPos + ROW_Y + n * ROW_H;
            if (MekGui.in(mx, my, leftPos + barX, y, barW, ROW_H - 4)) {
                g.renderComponentTooltip(font, List.of(
                        Component.literal(tr("flow", fmt(be.flow(n)), fmt(be.ratedOf(n)))),
                        Component.translatable("status.mekanismdieselgenerators.feeder." + PowerCabinetBlockEntity.STATE_KEYS[be.feederState(n)])), mx, my);
            } else if (MekGui.in(mx, my, leftPos + ratedX, y, ratedW, 16)) {
                g.renderTooltip(font, Component.translatable(K + "rated_tip"), mx, my);
            } else if (MekGui.in(mx, my, leftPos + nameX, y, nameW, 16)) {
                g.renderTooltip(font, Component.translatable(K + "name_tip"), mx, my);
            }
        }
    }
}
