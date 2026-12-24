package com.jambonbeurre78.mdg.client.render;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.hv.HvConnectorBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the HV wires as catenaries (sag about span / 20). The wires near the player come from the server (HvSyncPayload);
 * the geometry of each (a square tube, four quads per segment) is built once, when both ends are loaded, and then only
 * replayed: a frustum test per wire, nothing allocated per frame.
 */
@EventBusSubscriber(modid = MDG.MODID, value = Dist.CLIENT)
public final class HvWireRenderer {
    private HvWireRenderer() {}

    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "textures/item/hv_wire_cable.png");
    private static final float HALF = 0.05f;
    private static final double MAX_DIST = 160;

    private static final class Wire {
        final BlockPos a, b;
        boolean built;
        int n;
        float[] ring;      // (n + 1) * 4 corners * xyz, relative to a
        float[] nrm;       // same layout: the normal of the face that starts at each corner
        AABB box;
        int light;
        Vec3 mid;

        Wire(BlockPos a, BlockPos b) {
            this.a = a;
            this.b = b;
        }
    }

    private static final Map<Long, Wire> WIRES = new HashMap<>();
    private static final List<Wire> LIST = new ArrayList<>();
    private static boolean listDirty;

    private static long key(BlockPos a, BlockPos b) {
        long x = a.asLong(), y = b.asLong();
        return x < y ? x * 31 + y : y * 31 + x;
    }

    /** Server sync: mode 0 replaces everything, 1 adds, 2 removes. */
    public static void apply(int mode, List<BlockPos> pairs) {
        if (mode == 0) WIRES.clear();
        for (int i = 0; i + 1 < pairs.size(); i += 2) {
            BlockPos a = pairs.get(i), b = pairs.get(i + 1);
            if (mode == 2) WIRES.remove(key(a, b));
            else WIRES.put(key(a, b), new Wire(a.immutable(), b.immutable()));
        }
        listDirty = true;
    }

    /** Wires at a connector, for Jade (the client knows the wires near it). */
    public static int count(BlockPos p) {
        int n = 0;
        for (Wire w : WIRES.values()) if (w.a.equals(p) || w.b.equals(p)) n++;
        return n;
    }

    public static int total() { return WIRES.size(); }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        WIRES.clear();
        LIST.clear();
    }

    private static boolean build(Wire w, net.minecraft.world.level.Level level) {
        if (!level.hasChunkAt(w.a) || !level.hasChunkAt(w.b)) return false;
        BlockState sa = level.getBlockState(w.a), sb = level.getBlockState(w.b);
        if (!(sa.getBlock() instanceof HvConnectorBlock) || !(sb.getBlock() instanceof HvConnectorBlock)) return false;
        Vec3 pa = HvConnectorBlock.attach(w.a, sa), pb = HvConnectorBlock.attach(w.b, sb);
        double dx = pb.x - pa.x, dy = pb.y - pa.y, dz = pb.z - pa.z;
        double span = Math.sqrt(dx * dx + dz * dz);
        double sag = span / 20.0;
        int n = Math.max(6, Math.min(20, (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz) / 2.5)));
        w.n = n;
        w.ring = new float[(n + 1) * 12];
        w.nrm = new float[(n + 1) * 12];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        // frame: u horizontal across the wire, v = d x u
        double ux = -dz, uz = dx, ul = Math.sqrt(ux * ux + uz * uz);
        if (ul < 1e-6) { ux = 1; uz = 0; ul = 1; }
        ux /= ul;
        uz /= ul;
        double ddx = dx / len, ddy = dy / len, ddz = dz / len;
        double vx = ddy * uz, vy = ddz * ux - ddx * uz, vz = -ddy * ux;
        double vl = Math.sqrt(vx * vx + vy * vy + vz * vz);
        vx /= vl;
        vy /= vl;
        vz /= vl;
        double minX = 1e9, minY = 1e9, minZ = 1e9, maxX = -1e9, maxY = -1e9, maxZ = -1e9;
        double[][] corner = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            double px = dx * t, py = dy * t - 4 * sag * t * (1 - t), pz = dz * t;
            for (int k = 0; k < 4; k++) {
                double cu = corner[k][0], cv = corner[k][1];
                float x = (float) (px + (ux * cu + vx * cv) * HALF), y = (float) (py + (vy * cv) * HALF), z = (float) (pz + (uz * cu + vz * cv) * HALF);
                int o = i * 12 + k * 3;
                w.ring[o] = x;
                w.ring[o + 1] = y;
                w.ring[o + 2] = z;
                // face k runs from corner k to corner k + 1: its normal points between them
                double c2u = corner[(k + 1) % 4][0], c2v = corner[(k + 1) % 4][1];
                double nu = cu + c2u, nv = cv + c2v;
                double nx = ux * nu + vx * nv, ny = vy * nv, nz = uz * nu + vz * nv;
                double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
                w.nrm[o] = (float) (nx / nl);
                w.nrm[o + 1] = (float) (ny / nl);
                w.nrm[o + 2] = (float) (nz / nl);
                minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
            }
        }
        w.box = new AABB(pa.x + minX - 0.2, pa.y + minY - 0.2, pa.z + minZ - 0.2, pa.x + maxX + 0.2, pa.y + maxY + 0.2, pa.z + maxZ + 0.2);
        w.mid = new Vec3(pa.x + dx / 2, pa.y + dy / 2 - sag, pa.z + dz / 2);
        BlockPos m = BlockPos.containing(w.mid);
        w.light = LevelRenderer.getLightColor(level, m);
        w.built = true;
        return true;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || WIRES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (listDirty) {
            LIST.clear();
            LIST.addAll(WIRES.values());
            listDirty = false;
        }
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = null;
        RenderType rt = RenderType.entityCutoutNoCull(TEX);
        PoseStack pose = event.getPoseStack();
        for (int i = 0, size = LIST.size(); i < size; i++) {
            Wire w = LIST.get(i);
            double ddx = w.a.getX() + 0.5 - cam.x, ddz = w.a.getZ() + 0.5 - cam.z;
            if (ddx * ddx + ddz * ddz > (MAX_DIST + 80) * (MAX_DIST + 80)) continue;
            if (!w.built && !build(w, mc.level)) continue;
            if (!event.getFrustum().isVisible(w.box)) continue;
            double mx = w.mid.x - cam.x, mz = w.mid.z - cam.z;
            if (mx * mx + mz * mz > MAX_DIST * MAX_DIST) continue;
            BlockState sa = mc.level.getBlockState(w.a);
            // a connector broken just now: skip the wire until the server's removal arrives
            if (!(sa.getBlock() instanceof HvConnectorBlock) || !(mc.level.getBlockState(w.b).getBlock() instanceof HvConnectorBlock)) continue;
            if (vc == null) vc = buffers.getBuffer(rt);
            Vec3 pa = HvConnectorBlock.attach(w.a, sa);
            pose.pushPose();
            pose.translate(pa.x - cam.x, pa.y - cam.y, pa.z - cam.z);
            PoseStack.Pose p = pose.last();
            float[] r = w.ring, nm = w.nrm;
            for (int s = 0; s < w.n; s++) {
                for (int k = 0; k < 4; k++) {
                    int o0 = s * 12 + k * 3, o1 = s * 12 + ((k + 1) & 3) * 3, p0 = o0 + 12, p1 = o1 + 12;
                    vert(vc, p, r, nm, o0, 0, 0, w.light);
                    vert(vc, p, r, nm, p0, 1, 0, w.light);
                    vert(vc, p, r, nm, p1, 1, 1, w.light);
                    vert(vc, p, r, nm, o1, 0, 1, w.light);
                }
            }
            pose.popPose();
        }
        if (vc != null) buffers.endBatch(rt);
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose p, float[] r, float[] n, int o, float u, float v, int light) {
        vc.addVertex(p, r[o], r[o + 1], r[o + 2]).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(p, n[o], n[o + 1], n[o + 2]);
    }
}
