package com.jambonbeurre78.mdg.client.render;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;

/**
 * Turning radiator fans of a formed engine: blades and hub drawn at the fan positions of the machine
 * data (they are left out of the baked models), turning with the engine speed.
 */
public class FanRenderer implements BlockEntityRenderer<GensetControllerBlockEntity> {
    private static final ResourceLocation WHITE = MDG.id("textures/block/fan_blade.png");

    public FanRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(GensetControllerBlockEntity be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        MachineData data = be.machineData();
        if (data.fans.isEmpty() || be.getLevel() == null) return;
        Direction facing = be.getBlockState().getValue(FormedPartBlock.FACING);
        Rotation rot = Multiblock.rotation(facing);
        BlockPos origin = Multiblock.origin(be.getBlockPos(), facing, data.controller);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        float angle = be.fanAngle(partial);
        for (MachineData.Fan f : data.fans) {
            // layout point -> world point: rotate around the origin block centre like the cells
            double[] p = rotate(rot, f.x() - 0.5, f.y() - 0.5, f.z() - 0.5);
            double wx = origin.getX() + p[0] + 0.5, wy = origin.getY() + p[1] + 0.5, wz = origin.getZ() + p[2] + 0.5;
            BlockPos lightPos = BlockPos.containing(wx, wy, wz);
            int l = LevelRenderer.getLightColor(be.getLevel(), lightPos);
            ps.pushPose();
            ps.translate(wx - be.getBlockPos().getX(), wy - be.getBlockPos().getY(), wz - be.getBlockPos().getZ());
            ps.mulPose(Axis.YP.rotationDegrees(yaw(rot)));       // machine orientation
            if (f.axis() == Direction.Axis.X) ps.mulPose(Axis.YP.rotationDegrees(90));
            else if (f.axis() == Direction.Axis.Y) ps.mulPose(Axis.XP.rotationDegrees(90));
            ps.mulPose(Axis.ZP.rotationDegrees(angle));             // fan turning around its axis (local z)
            int c = f.rgb();
            float r = ((c >> 16) & 255) / 255f, g = ((c >> 8) & 255) / 255f, b = (c & 255) / 255f;
            float R = (float) f.radius(), w = (float) f.width() / 2f, t = 1f / 32f, h = (float) f.hub() / 2f;
            for (int k = 0; k < 4; k++) {     // 8 blades: 4 bars through the hub, 45 degrees apart
                ps.pushPose();
                ps.mulPose(Axis.ZP.rotationDegrees(45f * k));
                ps.mulPose(Axis.YP.rotationDegrees(12f));           // blade pitch
                box(ps, vc, -w, -R, -t, w, R, t, r, g, b, l);
                ps.popPose();
            }
            box(ps, vc, -h, -h, -2.5f / 16f, h, h, 2.5f / 16f, r * 0.75f, g * 0.75f, b * 0.75f, l);
            ps.popPose();
        }
    }

    private static float yaw(Rotation rot) {
        return switch (rot) {
            case CLOCKWISE_90 -> -90f;
            case CLOCKWISE_180 -> 180f;
            case COUNTERCLOCKWISE_90 -> 90f;
            default -> 0f;
        };
    }

    /** Same mapping as BlockPos.rotate. */
    private static double[] rotate(Rotation rot, double x, double y, double z) {
        return switch (rot) {
            case CLOCKWISE_90 -> new double[]{-z, y, x};
            case CLOCKWISE_180 -> new double[]{-x, y, -z};
            case COUNTERCLOCKWISE_90 -> new double[]{z, y, -x};
            default -> new double[]{x, y, z};
        };
    }

    private static void box(PoseStack ps, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1,
                            float r, float g, float b, int light) {
        PoseStack.Pose pose = ps.last();
        // shade per face like Minecraft blocks
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, 0, 0, -1, r * .8f, g * .8f, b * .8f, light);
        quad(pose, vc, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1, 0, 0, 1, r * .8f, g * .8f, b * .8f, light);
        quad(pose, vc, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0, 1, 0, r, g, b, light);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x1, y0, z1, x1, y0, z0, 0, -1, 0, r * .5f, g * .5f, b * .5f, light);
        quad(pose, vc, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1, -1, 0, 0, r * .6f, g * .6f, b * .6f, light);
        quad(pose, vc, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, 1, 0, 0, r * .6f, g * .6f, b * .6f, light);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer vc, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz,
                             float r, float g, float b, int light) {
        v(pose, vc, ax, ay, az, 0, 0, nx, ny, nz, r, g, b, light);
        v(pose, vc, bx, by, bz, 1, 0, nx, ny, nz, r, g, b, light);
        v(pose, vc, cx, cy, cz, 1, 1, nx, ny, nz, r, g, b, light);
        v(pose, vc, dx, dy, dz, 0, 1, nx, ny, nz, r, g, b, light);
    }

    private static void v(PoseStack.Pose pose, VertexConsumer vc, float x, float y, float z, float u, float vv,
                          float nx, float ny, float nz, float r, float g, float b, int light) {
        vc.addVertex(pose, x, y, z).setColor(r, g, b, 1f).setUv(u, vv).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }

    @Override
    public AABB getRenderBoundingBox(GensetControllerBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(24);
    }

    @Override
    public int getViewDistance() { return 96; }
}
