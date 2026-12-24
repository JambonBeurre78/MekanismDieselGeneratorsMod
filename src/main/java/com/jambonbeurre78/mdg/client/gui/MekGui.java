package com.jambonbeurre78.mdg.client.gui;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * Mekanism-look drawing helpers, with Mekanism's own GUI textures (MIT, textures/gui/mek):
 * 9-slice panels, fluid gauges with the tick overlay, power bar, inner screen, buttons, and
 * analog dials (our own faces in textures/gui/dial_*.png).
 */
public final class MekGui {
    private MekGui() {}

    public static ResourceLocation tex(String path) { return MDG.id("textures/gui/" + path + ".png"); }

    public static final ResourceLocation BASE = tex("mek/base");
    public static final ResourceLocation SCREEN = tex("mek/inner_screen");
    public static final ResourceLocation BUTTON = tex("mek/button");
    public static final ResourceLocation GAUGE = tex("mek/gauge/normal");
    public static final ResourceLocation GAUGE_TICKS = tex("mek/gauge/standard");
    public static final ResourceLocation BAR = tex("mek/bar/base");
    public static final ResourceLocation POWER_V = tex("mek/bar/vertical_power");
    public static final ResourceLocation POWER_H = tex("mek/bar/horizontal_power_long");

    public static final int TEXT = 0x404040;
    public static final int SCREEN_TEXT = 0x3CFE9A;   // Mekanism screen green
    public static final int SCREEN_WARN = 0xFFB040;
    public static final int SCREEN_BAD = 0xFF5050;

    /** 9-slice of a square texture: corners of size b kept, edges and middle stretched. */
    public static void nine(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h, int b, int texW, int texH) {
        nine(g, t, x, y, w, h, b, 0, 0, texW, texH, texW, texH);
    }

    public static void nine(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h, int b,
                            int u, int v, int regW, int regH, int texW, int texH) {
        int mw = regW - 2 * b, mh = regH - 2 * b, iw = w - 2 * b, ih = h - 2 * b;
        g.blit(t, x, y, b, b, u, v, b, b, texW, texH);
        g.blit(t, x + w - b, y, b, b, u + regW - b, v, b, b, texW, texH);
        g.blit(t, x, y + h - b, b, b, u, v + regH - b, b, b, texW, texH);
        g.blit(t, x + w - b, y + h - b, b, b, u + regW - b, v + regH - b, b, b, texW, texH);
        if (iw > 0) {
            g.blit(t, x + b, y, iw, b, u + b, v, mw, b, texW, texH);
            g.blit(t, x + b, y + h - b, iw, b, u + b, v + regH - b, mw, b, texW, texH);
        }
        if (ih > 0) {
            g.blit(t, x, y + b, b, ih, u, v + b, b, mh, texW, texH);
            g.blit(t, x + w - b, y + b, b, ih, u + regW - b, v + b, b, mh, texW, texH);
        }
        if (iw > 0 && ih > 0) g.blit(t, x + b, y + b, iw, ih, u + b, v + b, mw, mh, texW, texH);
    }

    public static void panel(GuiGraphics g, int x, int y, int w, int h) { nine(g, BASE, x, y, w, h, 4, 256, 256); }

    public static void screen(GuiGraphics g, int x, int y, int w, int h) { nine(g, SCREEN, x, y, w, h, 2, 256, 256); }

    /** Fluid gauge, Mekanism standard size 18 x 60. */
    public static void fluidGauge(GuiGraphics g, int x, int y, int w, int h, FluidStack stack, int capacity) {
        nine(g, GAUGE, x, y, w, h, 2, 5, 5);
        if (!stack.isEmpty() && capacity > 0) {
            int inner = h - 2;
            int fill = Math.max(1, (int) Math.round(inner * Math.min(1.0, stack.getAmount() / (double) capacity)));
            fluid(g, stack, x + 1, y + 1 + inner - fill, w - 2, fill);
        }
        g.blit(GAUGE_TICKS, x + 1, y + 1, w - 2, h - 2, 0, 0, 16, 58, 16, 58);
    }

    /**
     * A fluid's still texture over exactly w x h pixels, tiled in 16 x 16 from the bottom like Mekanism's gauges: the
     * partial tiles are cut in the texture coordinates, not by a scissor (which ignores the pose, so a translated
     * screen such as a recipe viewer's page drew the fluid outside its gauge).
     */
    public static void fluid(GuiGraphics g, FluidStack stack, int x, int y, int w, int h) {
        if (stack.isEmpty() || w <= 0 || h <= 0) return;
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(stack.getFluid());
        ResourceLocation still = ext.getStillTexture(stack);
        if (still == null) return;
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
        int color = ext.getTintColor(stack);
        float r = ((color >> 16) & 255) / 255f, gg = ((color >> 8) & 255) / 255f, b = (color & 255) / 255f;
        float a = ((color >>> 24) & 255) / 255f;
        if (a == 0) a = 1f;
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, sprite.atlasLocation());
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexColorShader);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        org.joml.Matrix4f m = g.pose().last().pose();
        com.mojang.blaze3d.vertex.BufferBuilder bb = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        int bottom = y + h;
        for (int done = 0; done < h; done += 16) {
            int th = Math.min(16, h - done);
            int y1 = bottom - done, y0 = y1 - th;
            float v0 = sprite.getV((16 - th) / 16f), v1 = sprite.getV(1f);     // the tile's lower part
            for (int across = 0; across < w; across += 16) {
                int tw = Math.min(16, w - across);
                int x0 = x + across, x1 = x0 + tw;
                float u0 = sprite.getU(0f), u1 = sprite.getU(tw / 16f);
                bb.addVertex(m, x0, y1, 0).setUv(u0, v1).setColor(r, gg, b, a);
                bb.addVertex(m, x1, y1, 0).setUv(u1, v1).setColor(r, gg, b, a);
                bb.addVertex(m, x1, y0, 0).setUv(u1, v0).setColor(r, gg, b, a);
                bb.addVertex(m, x0, y0, 0).setUv(u0, v0).setColor(r, gg, b, a);
            }
        }
        com.mojang.blaze3d.vertex.MeshData mesh = bb.build();
        if (mesh != null) com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(mesh);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** Vertical energy bar (Mekanism power bar texture). */
    public static void powerBar(GuiGraphics g, int x, int y, int w, int h, double fraction) {
        nine(g, BAR, x, y, w, h, 2, 5, 5);
        int inner = h - 2;
        int fill = (int) Math.round(inner * Math.max(0, Math.min(1, fraction)));
        if (fill > 0) g.blit(POWER_V, x + 1, y + 1 + inner - fill, w - 2, fill, 0, 52 - 52 * fill / (float) inner, 4, 52 * fill / inner, 4, 52);
    }

    /** Horizontal bar with a solid colour (temperature, load). */
    public static void hBar(GuiGraphics g, int x, int y, int w, int h, double fraction, int argb) {
        nine(g, BAR, x, y, w, h, 2, 5, 5);
        int fill = (int) Math.round((w - 2) * Math.max(0, Math.min(1, fraction)));
        if (fill > 0) g.fill(x + 1, y + 1, x + 1 + fill, y + h - 1, argb);
    }

    /** Mekanism button (200 x 60 texture, rows: disabled, normal, hovered). */
    public static void button(GuiGraphics g, Font font, int x, int y, int w, int h, Component label, boolean hovered, boolean active) {
        int row = !active ? 0 : hovered ? 2 : 1;
        nine(g, BUTTON, x, y, w, h, 2, 0, row * 20, 200, 20, 200, 60);
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, active ? 0xFFFFFF : 0xA0A0A0);
    }

    /** Icon button (18 x 18 Mekanism icon on a button). */
    public static void iconButton(GuiGraphics g, int x, int y, int size, ResourceLocation icon, boolean hovered) {
        nine(g, BUTTON, x, y, size, size, 2, 0, (hovered ? 2 : 1) * 20, 200, 20, 200, 60);
        g.blit(icon, x + (size - 18) / 2, y + (size - 18) / 2, 0, 0, 18, 18, 18, 18);
    }

    /**
     * Analog dial: face texture (64 x 64 scaled to size), needle from 225 deg (0) to -45 deg (1),
     * value text under the hub.
     */
    public static void dial(GuiGraphics g, Font font, ResourceLocation face, int x, int y, int size, double fraction,
                            String value, String unit) {
        g.blit(face, x, y, size, size, 0, 0, 64, 64, 64, 64);
        double f = Math.max(0, Math.min(1.05, fraction));
        double a = Math.toRadians(225 - 270 * f);
        double cx = x + size / 2.0, cy = y + size / 2.0, len = size * 0.38;
        int steps = (int) (len * 2);
        for (int i = 2; i <= steps; i++) {
            double t = i / (double) steps * len;
            int px = (int) Math.round(cx + t * Math.cos(a)), py = (int) Math.round(cy - t * Math.sin(a));
            g.fill(px, py, px + 1, py + 1, 0xFFFF5040);
        }
        g.fill((int) cx - 1, (int) cy - 1, (int) cx + 2, (int) cy + 2, 0xFF8B8B8B);
        g.pose().pushPose();
        g.pose().translate(cx, y + size * 0.66, 0);
        g.pose().scale(0.6f, 0.6f, 1f);
        String txt = value;
        g.drawString(font, txt, -font.width(txt) / 2, 0, SCREEN_TEXT, false);
        g.drawString(font, unit, -font.width(unit) / 2, 10, 0x8B8B8B, false);
        g.pose().popPose();
    }

    /** Small text on the inner screen (scaled 0.75). */
    public static void screenLine(GuiGraphics g, Font font, String text, int x, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    public static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    /** One item slot: grey inset with a dark top-left and a light bottom-right edge (vanilla / Mekanism look). */
    public static void slot(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        g.fill(x, y, x + 17, y + 1, 0xFF373737);
        g.fill(x, y, x + 1, y + 17, 0xFF373737);
        g.fill(x + 1, y + 17, x + 18, y + 18, 0xFFFFFFFF);
        g.fill(x + 17, y + 1, x + 18, y + 18, 0xFFFFFFFF);
    }

    /** Backgrounds of the player inventory slots of an MdgMenu (left / top of the screen, panel height). */
    public static void playerSlots(GuiGraphics g, int left, int top, int panelHeight) {
        int y0 = top + panelHeight + 14;
        int x0 = left + com.jambonbeurre78.mdg.menu.MdgMenu.SLOT_X;
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) slot(g, x0 + col * 18 - 1, y0 + row * 18 - 1);
        for (int col = 0; col < 9; col++) slot(g, x0 + col * 18 - 1, y0 + 58 - 1);
    }
}
