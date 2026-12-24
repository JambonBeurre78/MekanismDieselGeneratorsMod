package com.jambonbeurre78.mdg.client.gui;

import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.item.BlueprintCategory;
import com.jambonbeurre78.mdg.item.BlueprintItem;
import com.jambonbeurre78.mdg.network.SelectBlueprintPayload;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Machine selection of the blueprint (sneak + right click in the air): every machine it can project, by category, with
 * the icon of its controller block, name, size (W x H x D) and rated power; search box and scroll. A click sends the
 * choice to the server (SelectBlueprintPayload) and closes the screen.
 */
public class BlueprintScreen extends Screen {
    private static final String K = "gui.mekanismdieselgenerators.blueprint.";
    private static final int W = 300, ROW = 20, HEAD = 12;

    /** One line of the list: a category header (type null) or a machine. */
    private record Entry(BlueprintCategory cat, MachineType type, Component name, String size, String power) {}

    private final List<Entry> all = new ArrayList<>();
    private List<Entry> shown = new ArrayList<>();
    private EditBox search;
    private int left, top, h, listTop, listH;
    private int scroll;
    private final String current;

    public BlueprintScreen() {
        super(Component.translatable(K + "title"));
        this.current = Minecraft.getInstance().player == null ? "" : currentId();
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new BlueprintScreen());
    }

    private static String currentId() {
        var p = Minecraft.getInstance().player;
        ItemStack s = p.getMainHandItem().getItem() instanceof BlueprintItem ? p.getMainHandItem() : p.getOffhandItem();
        return s.getItem() instanceof BlueprintItem ? BlueprintItem.machine(s).id() : "";
    }

    private static ItemStack icon(MachineType t) {
        MachineData d = MachineData.get(t);
        for (MachineData.Cell c : d.cells) if (c.local().equals(d.controller) && !c.airCell()) return new ItemStack(ModBlocks.construction(c.symbol()));
        return new ItemStack(ModBlocks.construction(d.firstSolid().symbol()));
    }

    @Override
    protected void init() {
        h = Math.min(height - 12, 230);
        left = (width - W) / 2;
        top = (height - h) / 2;
        listTop = top + 44;
        listH = h - 44 - 8;
        if (all.isEmpty()) {
            for (BlueprintCategory cat : BlueprintCategory.values()) {
                for (MachineType t : MachineType.values()) {
                    if (BlueprintCategory.of(t) != cat || !BlueprintItem.available(t)) continue;
                    MachineData d = MachineData.get(t);
                    int mx = 0, my = 0, mz = 0;
                    for (MachineData.Cell c : d.cells) {
                        mx = Math.max(mx, c.local().getX() + 1);
                        my = Math.max(my, c.local().getY() + 1);
                        mz = Math.max(mz, c.local().getZ() + 1);
                    }
                    all.add(new Entry(cat, t, Component.translatable("machine.mekanismdieselgenerators." + t.id()),
                            mx + "x" + my + "x" + mz, t.ratedKw > 0 ? Component.translatable(K + "power", t.ratedKw).getString() : ""));
                }
            }
        }
        search = new EditBox(font, left + 8, top + 22, W - 16, 14, Component.translatable(K + "search"));
        search.setHint(Component.translatable(K + "search"));
        search.setResponder(s -> refilter());
        addRenderableWidget(search);
        setInitialFocus(search);
        refilter();
    }

    private void refilter() {
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        shown = new ArrayList<>();
        BlueprintCategory last = null;
        for (Entry e : all) {
            if (!q.isEmpty() && !e.name.getString().toLowerCase(Locale.ROOT).contains(q) && !e.type.id().contains(q)) continue;
            if (e.cat != last) {
                shown.add(new Entry(e.cat, null, Component.translatable(K + "cat." + e.cat.key()), "", ""));
                last = e.cat;
            }
            shown.add(e);
        }
        scroll = Math.min(scroll, maxScroll());
    }

    private static int height(Entry e) { return e.type == null ? HEAD : ROW; }

    private int contentH() {
        int n = 0;
        for (Entry e : shown) n += height(e);
        return n;
    }

    private int maxScroll() { return Math.max(0, contentH() - listH); }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(dy) * ROW));
        return true;
    }

    private Entry at(double mx, double my) {
        if (!MekGui.in((int) mx, (int) my, left + 8, listTop, W - 16, listH)) return null;
        int y = listTop - scroll;
        for (Entry e : shown) {
            int eh = height(e);
            if (my >= y && my < y + eh) return e;
            y += eh;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && super.mouseClicked(mx, my, button)) return true;
        Entry e = button == 0 ? at(mx, my) : null;
        if (e != null && e.type != null) {
            PacketDistributor.sendToServer(new SelectBlueprintPayload(e.type.id()));
            onClose();
            return true;
        }
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        MekGui.panel(g, left, top, W, h);
        g.drawString(font, title, left + 8, top + 8, MekGui.TEXT, false);
        MekGui.screen(g, left + 6, listTop - 2, W - 12, listH + 4);
        g.enableScissor(left + 8, listTop, left + W - 8, listTop + listH);
        int y = listTop - scroll;
        Entry hover = at(mx, my);
        for (Entry e : shown) {
            int eh = height(e);
            if (y + eh > listTop && y < listTop + listH) {
                if (e.type == null) {
                    g.drawString(font, e.name, left + 12, y + 2, MekGui.SCREEN_WARN, false);
                } else {
                    boolean cur = e.type.id().equals(current);
                    if (cur) g.fill(left + 8, y, left + W - 8, y + eh, 0x6035FF90);
                    else if (e == hover) g.fill(left + 8, y, left + W - 8, y + eh, 0x40FFFFFF);
                    g.renderItem(icon(e.type), left + 10, y + 2);
                    g.drawString(font, e.name, left + 30, y + 6, MekGui.SCREEN_TEXT, false);
                    int x = left + W - 12;
                    if (!e.power.isEmpty()) {
                        x -= font.width(e.power);
                        g.drawString(font, e.power, x, y + 6, MekGui.SCREEN_WARN, false);
                        x -= 6;
                    }
                    x -= font.width(e.size);
                    g.drawString(font, e.size, x, y + 6, 0x8BC0FF, false);
                }
            }
            y += eh;
        }
        g.disableScissor();
        if (maxScroll() > 0) {
            int bh = Math.max(10, listH * listH / contentH());
            int by = listTop + (listH - bh) * scroll / maxScroll();
            g.fill(left + W - 9, by, left + W - 7, by + bh, 0xFF8B8B8B);
        }
        super.render(g, mx, my, pt);
    }
}
