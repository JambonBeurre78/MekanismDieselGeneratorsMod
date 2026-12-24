package com.jambonbeurre78.mdg.client.render;

import com.jambonbeurre78.mdg.pipe.FluidPipeBlock;
import com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * The fluid inside a glass section of a steel pipe, as Create draws it in its glass pipe: a real 3D column (an inset box
 * between the flanges, inside the glass panes) textured with the fluid's flowing sprite, which scrolls along the way the
 * fluid goes at a speed that follows the share of the pipe's rate in use. Horizontal sections fill from the bottom with
 * that share, vertical ones are full. Glowing fluids (lava) are drawn full-bright. The glass itself is the translucent
 * block model (tools/gen_fluid_pipe.py: flange 1.5 px / frame bar 1 px, 0.5 px less on the small sizes), so the fluid is
 * seen through it. Nothing is drawn for a pipe without glass or with nothing moving; no allocation per frame (the sprite
 * and tint are cached in the block entity, the box lives in two reused arrays).
 */
public class FluidPipeRenderer implements BlockEntityRenderer<FluidPipeBlockEntity> {
    public FluidPipeRenderer(BlockEntityRendererProvider.Context ctx) {}

    /** Sprite rows per block of pipe (the flowing sprite is 2 blocks long). */
    private static final float K = 0.5f;
    private static final float[] SHADE = {0.6f, 1.0f, 0.8f, 0.8f, 0.7f, 0.7f};    // DOWN, UP, N, S, W, E
    private final float[] mn = new float[3], mx = new float[3];

    @Override
    public void render(FluidPipeBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        BlockState st = be.getBlockState();
        if (!(st.getBlock() instanceof FluidPipeBlock pipe) || !FluidPipeBlock.glassRun(st, be.conn()) || !be.showsFluid() || be.getLevel() == null) return;
        FluidStack fluid = be.shownFluid();
        if (be.spriteCache == null) {
            IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid.getFluid());
            be.spriteCache = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ext.getFlowingTexture(fluid));
            be.tintCache = ext.getTintColor(fluid);
        }
        TextureAtlasSprite sprite = (TextureAtlasSprite) be.spriteCache;
        boolean glow = fluid.getFluid().getFluidType().getLightLevel(fluid) > 0;
        int lt = glow ? LightTexture.FULL_BRIGHT : light;
        int lvl = be.shownLevel();
        FluidPipeBlock.Core core = FluidPipeBlock.core(be.conn());
        int ai = core == FluidPipeBlock.Core.X ? 0 : core == FluidPipeBlock.Core.Y ? 1 : 2;

        // the column: between the flanges along the pipe, inside the panes around it
        float lo = (16 - pipe.px) / 32f, hi = 1f - lo;
        float fl = (pipe.px >= 8 ? 1.5f : 1f) / 16f, bar = (pipe.px >= 8 ? 1f : 0.5f) / 16f, gap = 0.25f / 16f;
        for (int i = 0; i < 3; i++) {
            mn[i] = lo + bar + gap;
            mx[i] = hi - bar - gap;
        }
        mn[ai] = fl;
        mx[ai] = 1f - fl;
        if (ai != 1) mx[1] = mn[1] + (mx[1] - mn[1]) * Math.min(1f, lvl / 8f);     // filled from the bottom

        Direction dir = be.shownDir();
        float sgn = dir != null && dir.getAxisDirection() == Direction.AxisDirection.NEGATIVE && dir.getAxis().ordinal() == ai ? -1f : 1f;
        double speed = 0.012 + 0.03 * lvl / 8.0;
        long t = be.getLevel().getGameTime();
        float phase = (float) ((t * speed) % 1.0 + partial * speed);

        VertexConsumer vc = buffers.getBuffer(RenderType.translucent());
        PoseStack.Pose pose = ps.last();
        int tint = glow ? (be.tintCache | 0xFF000000) : (be.tintCache & 0x00FFFFFF) | 0xC8000000;
        for (int di = 0; di < 3; di++) {
            if (di == ai) continue;
            int ti = 3 - ai - di;
            for (int s = 0; s < 2; s++) {
                int fi = di == 1 ? s : di == 2 ? 2 + s : 4 + s;
                float fixed = s == 0 ? mn[di] : mx[di];
                strip(vc, pose, ai, di, ti, fixed, s == 0 ? -1 : 1, mn[ai], mx[ai], mn[ti], mx[ti], sprite, phase, sgn,
                        shade(tint, glow ? 1f : SHADE[fi]), lt, overlay, fi);
            }
        }
    }

    private static int shade(int argb, float f) {
        if (f >= 1f) return argb;
        int r = (int) (((argb >> 16) & 255) * f), g = (int) (((argb >> 8) & 255) * f), b = (int) ((argb & 255) * f);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** One face of the column: a strip along axis ai (the flow, texture scrolling) and ti (across), on the plane di = fixed. */
    private static void strip(VertexConsumer vc, PoseStack.Pose pose, int ai, int di, int ti, float fixed, int nsign, float a0, float a1,
                              float c0, float c1, TextureAtlasSprite sprite, float phase, float sgn, int color, int light, int overlay, int fi) {
        boolean ccw = ((ti == (ai + 1) % 3) ? 1 : -1) * nsign > 0;
        float nx = di == 0 ? nsign : 0, ny = di == 1 ? nsign : 0, nz = di == 2 ? nsign : 0;
        float u0 = sprite.getU(0.15f + c0 * 0.7f), u1 = sprite.getU(0.15f + c1 * 0.7f);
        float pos = a0;
        float sv = frac(pos * K - sgn * phase);
        for (int guard = 0; guard < 6 && pos < a1 - 1e-5f; guard++) {
            float end = Math.min(a1, pos + (1f - sv) / K);
            float v0 = sprite.getV(sv), v1 = sprite.getV(Math.min(1f, sv + (end - pos) * K));
            if (ccw) {
                vert(vc, pose, ai, ti, di, fixed, pos, c0, u0, v0, color, light, overlay, nx, ny, nz);
                vert(vc, pose, ai, ti, di, fixed, end, c0, u0, v1, color, light, overlay, nx, ny, nz);
                vert(vc, pose, ai, ti, di, fixed, end, c1, u1, v1, color, light, overlay, nx, ny, nz);
                vert(vc, pose, ai, ti, di, fixed, pos, c1, u1, v0, color, light, overlay, nx, ny, nz);
            } else {
                vert(vc, pose, ai, ti, di, fixed, pos, c0, u0, v0, color, light, overlay, nx, ny, nz);
                vert(vc, pose, ai, ti, di, fixed, pos, c1, u1, v0, color, light, overlay, nx, ny, nz);
                vert(vc, pose, ai, ti, di, fixed, end, c1, u1, v1, color, light, overlay, nx, ny, nz);
                vert(vc, pose, ai, ti, di, fixed, end, c0, u0, v1, color, light, overlay, nx, ny, nz);
            }
            pos = end;
            sv = 0f;
        }
    }

    private static float frac(float x) { return x - (float) Math.floor(x); }

    private static void vert(VertexConsumer vc, PoseStack.Pose pose, int ai, int ti, int di, float fixed, float a, float c,
                             float su, float sv, int color, int light, int overlay, float nx, float ny, float nz) {
        float x = ai == 0 ? a : ti == 0 ? c : fixed, y = ai == 1 ? a : ti == 1 ? c : fixed, z = ai == 2 ? a : ti == 2 ? c : fixed;
        vc.addVertex(pose, x, y, z).setColor(color).setUv(su, sv).setOverlay(overlay).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
