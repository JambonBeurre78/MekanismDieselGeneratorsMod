package com.jambonbeurre78.mdg.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A Blockbench project (.bbmodel) drawn as is: its cubes (from / to / rotation / per face UV, in pixels, 16 per block)
 * and its embedded textures (uploaded as dynamic textures). Faces follow the block model rules of Minecraft, as
 * Blockbench shows them; meshes and hidden cubes are left out. Used by the community engines.
 */
public final class BbModel {
    /** One face: 4 corners (x, y, z in pixels), their UV (0..1), the normal and the texture. */
    public record Quad(float[] xyz, float[] uv, float nx, float ny, float nz, int texture) {}

    public final List<Quad> quads;
    public final ResourceLocation[] textures;
    /** Bounds of the cubes, in pixels. */
    public final float[] min, max;

    private BbModel(List<Quad> quads, ResourceLocation[] textures, float[] min, float[] max) {
        this.quads = quads;
        this.textures = textures;
        this.min = min;
        this.max = max;
    }

    public static final BbModel EMPTY = new BbModel(List.of(), new ResourceLocation[0], new float[3], new float[3]);

    /** Reads a project; its textures are registered under prefix/&lt;index&gt; (call {@link #release()} when done). */
    public static BbModel parse(JsonObject j, ResourceLocation prefix) { return parse(j, prefix, name -> null); }

    /** files: PNG next to the model for the textures it does not embed (by texture name), or null. */
    public static BbModel parse(JsonObject j, ResourceLocation prefix, java.util.function.Function<String, byte[]> files) {
        float resW = 16, resH = 16;
        if (j.has("resolution")) {
            JsonObject r = j.getAsJsonObject("resolution");
            resW = r.get("width").getAsFloat();
            resH = r.get("height").getAsFloat();
        }
        // textures: embedded PNG (data URI), UV size of each
        JsonArray texs = j.has("textures") ? j.getAsJsonArray("textures") : new JsonArray();
        ResourceLocation[] locs = new ResourceLocation[texs.size()];
        float[][] uvSize = new float[texs.size()][];
        Map<String, Integer> byUuid = new HashMap<>();
        for (int i = 0; i < texs.size(); i++) {
            JsonObject t = texs.get(i).getAsJsonObject();
            uvSize[i] = new float[]{t.has("uv_width") ? t.get("uv_width").getAsFloat() : resW,
                    t.has("uv_height") ? t.get("uv_height").getAsFloat() : resH};
            if (t.has("uuid")) byUuid.put(t.get("uuid").getAsString(), i);
            String src = t.has("source") ? t.get("source").getAsString() : "";
            int comma = src.indexOf(',');
            byte[] png = src.startsWith("data:image/png") && comma >= 0 ? Base64.getDecoder().decode(src.substring(comma + 1))
                    : t.has("name") ? files.apply(t.get("name").getAsString()) : null;
            if (png == null) continue;
            try {
                NativeImage img = NativeImage.read(png);
                ResourceLocation rl = prefix.withSuffix("/" + i);
                Minecraft.getInstance().getTextureManager().register(rl, new DynamicTexture(img));
                locs[i] = rl;
            } catch (Exception e) {
                com.mojang.logging.LogUtils.getLogger().warn("Bad texture {} in {}", i, prefix);
            }
        }
        List<Quad> quads = new ArrayList<>();
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (JsonElement el : j.getAsJsonArray("elements")) {
            JsonObject e = el.getAsJsonObject();
            if (e.has("type") && !"cube".equals(e.get("type").getAsString())) continue;
            if (e.has("visibility") && !e.get("visibility").getAsBoolean()) continue;
            float[] f = vec(e.getAsJsonArray("from")), t = vec(e.getAsJsonArray("to"));
            float inflate = e.has("inflate") ? e.get("inflate").getAsFloat() : 0;
            for (int k = 0; k < 3; k++) {
                float a = Math.min(f[k], t[k]) - inflate, b = Math.max(f[k], t[k]) + inflate;
                f[k] = a;
                t[k] = b;
            }
            Matrix3f rot = null;
            float[] origin = e.has("origin") ? vec(e.getAsJsonArray("origin")) : new float[]{8, 8, 8};
            if (e.has("rotation")) {
                float[] r = vec(e.getAsJsonArray("rotation"));
                if (r[0] != 0 || r[1] != 0 || r[2] != 0) {
                    // Blockbench turns cubes in Z, Y, X order
                    rot = new Matrix3f().rotateX((float) Math.toRadians(r[0])).rotateY((float) Math.toRadians(r[1]))
                            .rotateZ((float) Math.toRadians(r[2]));
                }
            }
            JsonObject faces = e.getAsJsonObject("faces");
            if (faces == null) continue;
            for (var fe : faces.entrySet()) {
                if (!fe.getValue().isJsonObject()) continue;
                JsonObject face = fe.getValue().getAsJsonObject();
                JsonElement te = face.get("texture");
                if (te == null || te.isJsonNull()) continue;
                int tex = te.getAsJsonPrimitive().isNumber() ? te.getAsInt() : byUuid.getOrDefault(te.getAsString(), -1);
                if (tex < 0 || tex >= locs.length || locs[tex] == null) continue;
                float[] c = corners(fe.getKey(), f, t);
                if (c == null) continue;
                float[] n = normal(fe.getKey());
                JsonArray uvA = face.getAsJsonArray("uv");
                float u1 = uvA.get(0).getAsFloat() / uvSize[tex][0], v1 = uvA.get(1).getAsFloat() / uvSize[tex][1];
                float u2 = uvA.get(2).getAsFloat() / uvSize[tex][0], v2 = uvA.get(3).getAsFloat() / uvSize[tex][1];
                float[][] uvs = {{u1, v1}, {u2, v1}, {u2, v2}, {u1, v2}};
                int turn = face.has("rotation") ? Math.floorMod(face.get("rotation").getAsInt() / 90, 4) : 0;
                float[] uv = new float[8];
                for (int k = 0; k < 4; k++) {
                    float[] src = uvs[Math.floorMod(k - turn, 4)];
                    uv[2 * k] = src[0];
                    uv[2 * k + 1] = src[1];
                }
                if (rot != null) {
                    for (int k = 0; k < 4; k++) {
                        Vector3f v = new Vector3f(c[3 * k] - origin[0], c[3 * k + 1] - origin[1], c[3 * k + 2] - origin[2]).mul(rot);
                        c[3 * k] = v.x + origin[0];
                        c[3 * k + 1] = v.y + origin[1];
                        c[3 * k + 2] = v.z + origin[2];
                    }
                    Vector3f nv = new Vector3f(n[0], n[1], n[2]).mul(rot);
                    n = new float[]{nv.x, nv.y, nv.z};
                }
                for (int k = 0; k < 4; k++) for (int a = 0; a < 3; a++) {
                    min[a] = Math.min(min[a], c[3 * k + a]);
                    max[a] = Math.max(max[a], c[3 * k + a]);
                }
                quads.add(new Quad(c, uv, n[0], n[1], n[2], tex));
            }
        }
        if (quads.isEmpty()) { min = new float[3]; max = new float[3]; }
        return new BbModel(List.copyOf(quads), locs, min, max);
    }

    /** Corners top-left, top-right, bottom-right, bottom-left as seen from outside, like Minecraft's block faces. */
    private static float[] corners(String face, float[] f, float[] t) {
        float x0 = f[0], y0 = f[1], z0 = f[2], x1 = t[0], y1 = t[1], z1 = t[2];
        return switch (face) {
            case "north" -> new float[]{x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0};
            case "south" -> new float[]{x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1};
            case "west" -> new float[]{x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0};
            case "east" -> new float[]{x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1};
            case "up" -> new float[]{x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1};
            case "down" -> new float[]{x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0};
            default -> null;
        };
    }

    private static float[] normal(String face) {
        return switch (face) {
            case "north" -> new float[]{0, 0, -1};
            case "south" -> new float[]{0, 0, 1};
            case "west" -> new float[]{-1, 0, 0};
            case "east" -> new float[]{1, 0, 0};
            case "up" -> new float[]{0, 1, 0};
            default -> new float[]{0, -1, 0};
        };
    }

    private static float[] vec(JsonArray a) {
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    /** Draws the model in pixels (the pose scales them to blocks). */
    public void render(PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        PoseStack.Pose pose = ps.last();
        VertexConsumer[] vcs = new VertexConsumer[textures.length];
        for (Quad q : quads) {
            VertexConsumer vc = vcs[q.texture()];
            if (vc == null) vc = vcs[q.texture()] = buffers.getBuffer(RenderType.entityCutoutNoCull(textures[q.texture()]));
            for (int k = 0; k < 4; k++) {
                vc.addVertex(pose, q.xyz()[3 * k] / 16f, q.xyz()[3 * k + 1] / 16f, q.xyz()[3 * k + 2] / 16f)
                        .setColor(255, 255, 255, 255).setUv(q.uv()[2 * k], q.uv()[2 * k + 1]).setOverlay(overlay)
                        .setLight(light).setNormal(pose, q.nx(), q.ny(), q.nz());
            }
        }
    }

    public void release() {
        for (ResourceLocation rl : textures) if (rl != null) Minecraft.getInstance().getTextureManager().release(rl);
    }
}
