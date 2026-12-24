package com.jambonbeurre78.mdg.community;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A community engine, read from a data pack: data/&lt;namespace&gt;/mdg_engines/&lt;name&gt;.json. It is placed at once
 * (CommunityEngineBlock), drawn from a Blockbench model that comes with it (data/&lt;ns&gt;/mdg_engines/&lt;model&gt;.bbmodel,
 * sent to the players by the server: nothing to install on the clients; a resource pack may replace it at
 * assets/&lt;ns&gt;/mdg_engines/&lt;model&gt;.bbmodel)
 * and runs like the built-in engine it names in "behaves_like" (states, notches, sounds, cooling, oil), with its own
 * power, speeds, fuels and sound pitch. Positions are cells of its box (x = width, y = up, z = depth); the model is in
 * pixels of the same frame (16 per block), and its z = 0 side faces the player who places it.
 *
 * <pre>
 * {
 *   "name": "Ford V4 Essex (industrial)", "subtitle": "2.0 L petrol V4 - 40 kW",
 *   "behaves_like": "petrol8",            engine whose behaviour and sounds it takes
 *   "model": "mekanismdieselgenerators:ford_v4",   mdg_engines/&lt;path&gt;.bbmodel next to it (default: the id)
 *   "size": [2, 2, 4],                     blocks, at most 8 x 8 x 8 and 256 cells
 *   "power_fe": 2048, "efficiency": 0.30, "rated_kw": 40,
 *   "rpm": [800, 1800, 2400, 3000],        one per notch, idle first (as many as the engine it behaves like)
 *   "rpm_scale": 4000, "sound_pitch": 1.3,
 *   "fuels": ["#c:gasoline"],              optional: else the fuels of the engine it behaves like
 *   "exhaust": [1, 1, 1],                  cell whose top takes the exhaust pipe
 *   "ports": [{"kind": "fuel", "cell": [0, 0, 1], "face": "west"}, ...],   fuel, oil, fe, cold, hot
 *   "fans": [{"pos": [1, 1, 3.2], "axis": "z", "r": 0.5, "w": 0.125, "hub": 0.125, "rgb": [28, 28, 30]}],
 *   "legacy": false                        optional: true = kept only so the engines already placed keep working
 *                                          (not in the creative tab; the 1.5.0 one-block petrol engines)
 * }
 * </pre>
 */
public record EngineDef(ResourceLocation id, String name, String subtitle, MachineType base, int sx, int sy, int sz,
                        int fe, double efficiency, int ratedKw, int[] notchRpm, int rpmScale, float soundPitch,
                        List<String> fuels, ResourceLocation model, MachineData data, boolean legacy) {
    public static final int MAX_SIDE = 8, MAX_CELLS = 256;

    public int cells() { return sx * sy * sz; }

    /** Cell index of a local position (x first, then y, then z), -1 outside the box. */
    public int index(BlockPos local) {
        if (local.getX() < 0 || local.getY() < 0 || local.getZ() < 0 || local.getX() >= sx || local.getY() >= sy || local.getZ() >= sz)
            return -1;
        return local.getX() + sx * (local.getY() + sy * local.getZ());
    }

    public BlockPos local(int index) {
        return new BlockPos(index % sx, (index / sx) % sy, index / (sx * sy));
    }

    /** The cell the player clicks when placing it: middle of the front (z = 0) row, on the ground. */
    public BlockPos anchor() { return new BlockPos((sx - 1) / 2, 0, 0); }

    /** Fuel use at full load on diesel-equivalent fuel (mB/t), for the tank size. */
    public double fullLoadFuelRate() { return fe / (4000.0 * Math.max(0.01, efficiency)); }

    public static EngineDef parse(ResourceLocation id, JsonObject j) {
        String name = str(j, "name", id.getPath());
        String subtitle = str(j, "subtitle", "");
        String like = str(j, "behaves_like", "petrol8");
        MachineType base = null;
        for (MachineType t : MachineType.values()) if (t.id().equals(like)) base = t;
        if (base == null || base.isProcess() || base.hasDriveEnd())
            throw new IllegalArgumentException("behaves_like: unknown engine '" + like + "' (genset, genset12, genset8, genset6, petrol8, petrol6, petrol4, petrol3, heli, turbine, marine6)");
        int[] size = ints(j, "size", 3);
        int sx = size[0], sy = size[1], sz = size[2];
        if (sx < 1 || sy < 1 || sz < 1 || sx > MAX_SIDE || sy > MAX_SIDE || sz > MAX_SIDE || sx * sy * sz > MAX_CELLS)
            throw new IllegalArgumentException("size: 1 to " + MAX_SIDE + " blocks a side, at most " + MAX_CELLS + " cells");
        int fe = num(j, "power_fe", 2048).intValue();
        if (fe < 1 || fe > 1 << 24) throw new IllegalArgumentException("power_fe: 1 to 16777216");
        double eff = num(j, "efficiency", 0.3).doubleValue();
        if (eff <= 0 || eff > 1) throw new IllegalArgumentException("efficiency: above 0, at most 1");
        int kw = num(j, "rated_kw", Math.max(1, fe / 50)).intValue();
        int[] rpm = j.has("rpm") ? ints(j, "rpm", base.notches().size()) : base.notchRpm.clone();
        for (int r : rpm) if (r < 1) throw new IllegalArgumentException("rpm: every speed above 0");
        int scale = num(j, "rpm_scale", (int) Math.ceil(rpm[rpm.length - 1] * 1.25 / 100.0) * 100).intValue();
        float pitch = num(j, "sound_pitch", 1.0).floatValue();
        if (pitch < 0.25f || pitch > 4f) throw new IllegalArgumentException("sound_pitch: 0.25 to 4");
        List<String> fuels = new ArrayList<>();
        if (j.has("fuels")) for (JsonElement e : j.getAsJsonArray("fuels")) fuels.add(e.getAsString());
        ResourceLocation model = j.has("model") ? ResourceLocation.parse(j.get("model").getAsString()) : id;

        BlockPos outlet = j.has("exhaust") ? pos(j.getAsJsonArray("exhaust")) : null;
        if (outlet != null && !inside(outlet, sx, sy, sz)) throw new IllegalArgumentException("exhaust: cell outside the engine");
        List<MachineData.Port> ports = new ArrayList<>();
        if (j.has("ports")) {
            for (JsonElement e : j.getAsJsonArray("ports")) {
                JsonObject p = e.getAsJsonObject();
                String kind = str(p, "kind", "").toUpperCase(Locale.ROOT);
                MachineData.PortKind k;
                try {
                    k = MachineData.PortKind.valueOf(kind);
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("ports: unknown kind '" + kind.toLowerCase(Locale.ROOT) + "' (fuel, oil, fe, cold, hot)");
                }
                if (k != MachineData.PortKind.FUEL && k != MachineData.PortKind.OIL && k != MachineData.PortKind.FE
                        && k != MachineData.PortKind.COLD && k != MachineData.PortKind.HOT)
                    throw new IllegalArgumentException("ports: an engine has fuel, oil, fe, cold and hot ports");
                BlockPos c = pos(p.getAsJsonArray("cell"));
                Direction f = Direction.byName(str(p, "face", ""));
                if (f == null) throw new IllegalArgumentException("ports: face must be north, south, east, west, up or down");
                if (!inside(c, sx, sy, sz)) throw new IllegalArgumentException("ports: cell " + c.toShortString() + " outside the engine");
                if (inside(c.relative(f), sx, sy, sz))
                    throw new IllegalArgumentException("ports: the " + f.getName() + " face of cell " + c.toShortString() + " is inside the engine");
                ports.add(new MachineData.Port(k, c, f));
            }
        }
        List<MachineData.Fan> fans = new ArrayList<>();
        if (j.has("fans")) {
            for (JsonElement e : j.getAsJsonArray("fans")) {
                JsonObject f = e.getAsJsonObject();
                JsonArray p = f.getAsJsonArray("pos");
                int rgb = 0x1C1C1E;
                if (f.has("rgb")) {
                    JsonArray c = f.getAsJsonArray("rgb");
                    rgb = (c.get(0).getAsInt() << 16) | (c.get(1).getAsInt() << 8) | c.get(2).getAsInt();
                }
                Direction.Axis axis = Direction.Axis.byName(str(f, "axis", "z"));
                if (axis == null) throw new IllegalArgumentException("fans: axis must be x, y or z");
                fans.add(new MachineData.Fan(p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble(), axis,
                        num(f, "r", 0.5).doubleValue(), num(f, "w", 0.125).doubleValue(), num(f, "hub", 0.125).doubleValue(), rgb));
            }
        }
        MachineData data = MachineData.community(base, sx, sy, sz, outlet, ports, fans);
        return new EngineDef(id, name, subtitle, base, sx, sy, sz, fe, eff, kw, rpm, scale, pitch, List.copyOf(fuels), model, data,
                j.has("legacy") && j.get("legacy").getAsBoolean());
    }

    private static boolean inside(BlockPos p, int sx, int sy, int sz) {
        return p.getX() >= 0 && p.getY() >= 0 && p.getZ() >= 0 && p.getX() < sx && p.getY() < sy && p.getZ() < sz;
    }

    private static String str(JsonObject j, String k, String def) {
        return j.has(k) ? j.get(k).getAsString() : def;
    }

    private static Number num(JsonObject j, String k, Number def) {
        return j.has(k) ? j.get(k).getAsNumber() : def;
    }

    private static int[] ints(JsonObject j, String k, int n) {
        if (!j.has(k)) throw new IllegalArgumentException(k + ": missing");
        JsonArray a = j.getAsJsonArray(k);
        if (a.size() != n) throw new IllegalArgumentException(k + ": " + n + " numbers expected");
        int[] r = new int[n];
        for (int i = 0; i < n; i++) r[i] = a.get(i).getAsInt();
        return r;
    }

    @Nullable
    private static BlockPos pos(JsonArray a) {
        if (a == null || a.size() != 3) throw new IllegalArgumentException("a cell is [x, y, z]");
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }
}
