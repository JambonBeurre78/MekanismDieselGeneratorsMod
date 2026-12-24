package com.jambonbeurre78.mdg.hillplant;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.MDG;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The hillside power station's design (data/.../hill_plant/plant.json, written by
 * pack/user_builds/additions/chavalon/hill_plant_v2_export.py; v1: hill_plant.py export): the structure content of each pad (y relative to the pad's
 * design level), the pads, the switchback road and the pipeline route, all in the design frame (x east, z south = the
 * valley side, the slope rising to the north). The terrain is not in it: the game cuts the terraces into the real slope.
 */
public final class HillPlantData {
    /** A flat pad of the design: a terrace, or the valve station's pad at the foot. `t` = its height share of the rise (0 foot, 1 top). */
    public record Pad(String name, int x0, int x1, int z0, int z1, int y, double t) {
        public boolean contains(int x, int z) { return x >= x0 && x <= x1 && z >= z0 && z <= z1; }
    }

    /** Content blocks of one pad: x, y above the pad level, z, palette index (4 ints each). */
    public record Group(Pad pad, int[] blocks) {}

    public final int sizeX, sizeZ, valley, top;
    public final List<Pad> pads = new ArrayList<>();
    public final Map<String, Group> groups = new LinkedHashMap<>();
    public final List<String> paletteIds = new ArrayList<>();
    public final List<BlockState> palette = new ArrayList<>();
    /** Connections of each palette entry that is a pipe / cable written with its sides (Conn; -1: none). */
    public final List<Integer> paletteConn = new ArrayList<>();
    /** Palette ids that are not a block of this game (logged; placed as nothing). */
    public final List<String> unknown = new ArrayList<>();
    /** Road columns: t (x 10000) and kind (1 centre gravel, 2 edge andesite, 3 grass verge) per design column, -1 = no road. */
    public final int[] roadT, roadKind;
    public final int pipeZ, pipeX0, pipeX1, stationZ, clearance, manifold, supports;
    public final int[] inlet, pylon, chimney;
    /** v2: the pads keep their design heights above the foot (rise = top - valley), 0 = the rise follows the slope (v1). */
    public final int fixedRise;
    /** Design column on the structure's centre (the site finder's reference point). */
    public final int refX, refZ;
    /** Pad of the tank farm header the pipeline starts from, and the pipeline's block. */
    public final String pipePad, pipeBlock;
    /** Design y of the chimney's highest block, and the design y above which the chimney is shortened under a low sky. */
    public final int chimneyTop, chimneyShrinkFrom;
    /** Site finder samples (design columns): foot, valley edges, top terrace, and per lower pad. */
    public final int[][] fitFoot, fitEdges, fitTop;
    public final Map<String, int[][]> fitPads = new LinkedHashMap<>();
    /** Boxes made air before the content (design frame, absolute design y): x0 y0 z0 x1 y1 z1. */
    public final List<int[]> carve = new ArrayList<>();

    /** A real formed machine: id, origin (local cell 0 0 0; y above its pad's level), facing, pad. */
    public record Machine(String id, int x, int y, int z, net.minecraft.core.Direction facing, Pad pad) {}

    public final List<Machine> machines = new ArrayList<>();

    /** An HV template of the switchyard (the step-up transformer, the XL pylon the generated line starts from): design origin
     *  (y above its pad's level), heading of the template's +x. */
    public record Hv(String template, int x, int y, int z, net.minecraft.core.Direction heading, Pad pad) {}

    public Hv hvTransformer, hvPylon;

    /** The flue gas lines when the design gives them (`flue`: cells and stacks, absolute design y); null: worked out (HillPlantFlue). */
    public List<net.minecraft.core.BlockPos> flueCells, flueStacks;

    /**
     * How the station runs on its own (`site`, all optional): the fuel its storage tanks come full of (`fuel`, a fluid id), the
     * machine ids whose outputs dump their excess (`dump_excess`), the boilers' house supply and make-up (`house`), the cooling
     * towers' make-up water (`makeup`).
     */
    public String siteFuel = "mekanismdieselgenerators:heavy_fuel";
    public List<String> dumpExcess = List.of("steam_condenser"), house = List.of("steam_boiler"), makeup = List.of("cooltower");

    /**
     * A machine unit placed on its own on the natural slope (terrain-following, HillPlantSolver): its blocks (design x / z,
     * absolute design y, palette index), its design box {x0, z0, x1, z1}, its floor (design y of the ground it stands on), its
     * order up the slope (0 = foot), `high` (on the highest practical ground), the indexes of its machines / carve boxes and the
     * names of its HV templates.
     */
    public record Unit(String name, int floor, int[] box, int order, boolean high, int[] machines, List<String> hv, int[] carve, int[] blocks) {}

    /** One end of a link: its unit, the design cell (absolute design y) of the port the pipe leaves by its face; tank: a Create tank. */
    public record End(int unit, int x, int y, int z, net.minecraft.core.Direction face, boolean tank) {}

    /** A network the game routes over the real ground: its block (an MDG pipe or cable) and ends (the first is the route's start). */
    public record Link(String net, String block, List<End> ends) {}

    /** The terrain-following design (plant.json `units` / `links`, pack/user_builds/additions/chavalon/hill_plant_units.py). */
    public final List<Unit> units = new ArrayList<>();
    public final List<Link> links = new ArrayList<>();

    private static HillPlantData data;

    public static synchronized HillPlantData get() {
        if (data != null) return data;
        try (InputStream in = HillPlantData.class.getResourceAsStream("/data/mekanismdieselgenerators/hill_plant/plant.json")) {
            data = new HillPlantData(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (Exception ex) {
            throw new IllegalStateException("hill_plant/plant.json", ex);
        }
        return data;
    }

    private static int[] ints(JsonArray a) {
        int[] o = new int[a.size()];
        for (int i = 0; i < o.length; i++) o[i] = a.get(i).getAsInt();
        return o;
    }

    private HillPlantData(JsonObject root) {
        JsonArray size = root.getAsJsonArray("size");
        sizeX = size.get(0).getAsInt();
        sizeZ = size.get(1).getAsInt();
        valley = root.get("valley").getAsInt();
        top = root.get("top").getAsInt();
        for (JsonElement e : root.getAsJsonArray("pads")) {
            JsonObject o = e.getAsJsonObject();
            pads.add(new Pad(o.get("name").getAsString(), o.get("x0").getAsInt(), o.get("x1").getAsInt(), o.get("z0").getAsInt(),
                    o.get("z1").getAsInt(), o.get("y").getAsInt(), o.get("t").getAsDouble()));
        }
        JsonObject fb = root.has("fallback") ? root.getAsJsonObject("fallback") : new JsonObject();
        for (JsonElement e : root.getAsJsonArray("palette")) {
            String id = e.getAsString();
            paletteIds.add(id);
            com.jambonbeurre78.mdg.conn.Conn.Parsed parsed = com.jambonbeurre78.mdg.conn.Conn.parse(id);
            BlockState s = parsed == null ? null : parsed.state();
            paletteConn.add(parsed == null ? -1 : parsed.conn());
            if (s == null && fb.has(id)) s = parse(fb.get(id).getAsString());     // a building block whose mod is absent: its stand-in
            if (s == null) {
                s = Blocks.AIR.defaultBlockState();
                unknown.add(id);
                MDG.LOGGER.warn("hill plant: unknown block {} (left out)", id);
            }
            palette.add(s);
        }
        JsonObject g = root.getAsJsonObject("groups");
        for (Pad p : pads) groups.put(p.name(), new Group(p, g.has(p.name()) ? ints(g.getAsJsonArray(p.name())) : new int[0]));
        roadT = new int[sizeX * sizeZ];
        roadKind = new int[sizeX * sizeZ];
        java.util.Arrays.fill(roadT, -1);
        int[] r = ints(root.getAsJsonArray("road"));
        for (int i = 0; i + 3 < r.length; i += 4) {
            int x = r[i], z = r[i + 1];
            if (x < 0 || z < 0 || x >= sizeX || z >= sizeZ) continue;
            roadT[x + z * sizeX] = r[i + 2];
            roadKind[x + z * sizeX] = r[i + 3];
        }
        JsonObject pl = root.getAsJsonObject("pipeline");
        pipeZ = pl.get("z").getAsInt();
        pipeX0 = pl.get("x0").getAsInt();
        pipeX1 = pl.get("x1").getAsInt();
        stationZ = pl.get("station_z").getAsInt();
        clearance = pl.get("clearance").getAsInt();
        manifold = pl.get("manifold").getAsInt();
        supports = pl.get("supports").getAsInt();
        pipePad = pl.has("pad") ? pl.get("pad").getAsString() : "T3";
        pipeBlock = pl.has("pipe") ? pl.get("pipe").getAsString() : "create:fluid_pipe";
        inlet = ints(root.getAsJsonArray("inlet"));
        pylon = ints(root.getAsJsonArray("pylon"));
        chimney = ints(root.getAsJsonArray("chimney"));
        fixedRise = root.has("fixed_rise") ? root.get("fixed_rise").getAsInt() : 0;
        int[] ref = root.has("ref") ? ints(root.getAsJsonArray("ref")) : new int[]{60, 45};
        refX = ref[0];
        refZ = ref[1];
        chimneyTop = root.has("chimney_top") ? root.get("chimney_top").getAsInt() : top + 104;
        chimneyShrinkFrom = root.has("chimney_shrink_from") ? root.get("chimney_shrink_from").getAsInt() : Integer.MAX_VALUE;
        JsonObject fit = root.getAsJsonObject("fit");
        fitFoot = pts(fit.getAsJsonArray("foot"));
        fitEdges = pts(fit.getAsJsonArray("edges"));
        fitTop = pts(fit.getAsJsonArray("top"));
        for (Map.Entry<String, JsonElement> e : fit.getAsJsonObject("pads").entrySet()) fitPads.put(e.getKey(), pts(e.getValue().getAsJsonArray()));
        if (root.has("carve")) for (JsonElement e : root.getAsJsonArray("carve")) carve.add(ints(e.getAsJsonArray()));
        if (root.has("hv")) {
            JsonObject hv = root.getAsJsonObject("hv");
            hvTransformer = hv(hv.getAsJsonObject("transformer"));
            hvPylon = hv(hv.getAsJsonObject("pylon"));
        }
        if (root.has("units")) {
            for (JsonElement e : root.getAsJsonArray("units")) {
                JsonObject o = e.getAsJsonObject();
                units.add(new Unit(o.get("name").getAsString(), o.get("floor").getAsInt(), ints(o.getAsJsonArray("box")), o.get("order").getAsInt(),
                        o.has("high") && o.get("high").getAsBoolean(), ints(o.getAsJsonArray("machines")), strings(o.getAsJsonArray("hv")),
                        o.has("carve") ? ints(o.getAsJsonArray("carve")) : new int[0], ints(o.getAsJsonArray("blocks"))));
            }
            units.sort(java.util.Comparator.comparingInt(Unit::order));
        }
        if (root.has("links"))
            for (JsonElement e : root.getAsJsonArray("links")) {
                JsonObject o = e.getAsJsonObject();
                List<End> ends = new ArrayList<>();
                for (JsonElement f : o.getAsJsonArray("ends")) {
                    JsonObject q = f.getAsJsonObject();
                    int[] c = ints(q.getAsJsonArray("cell"));
                    ends.add(new End(q.get("unit").getAsInt(), c[0], c[1], c[2], net.minecraft.core.Direction.byName(q.get("face").getAsString()),
                            q.has("tank") && q.get("tank").getAsBoolean()));
                }
                links.add(new Link(o.get("net").getAsString(), o.get("block").getAsString(), List.copyOf(ends)));
            }
        if (root.has("flue")) {
            JsonObject f = root.getAsJsonObject("flue");
            flueCells = new ArrayList<>();
            flueStacks = new ArrayList<>();
            for (JsonElement e : f.getAsJsonArray("cells")) { int[] a = ints(e.getAsJsonArray()); flueCells.add(new net.minecraft.core.BlockPos(a[0], a[1], a[2])); }
            for (JsonElement e : f.getAsJsonArray("stacks")) { int[] a = ints(e.getAsJsonArray()); flueStacks.add(new net.minecraft.core.BlockPos(a[0], a[1], a[2])); }
        }
        if (root.has("site")) {
            JsonObject st = root.getAsJsonObject("site");
            if (st.has("fuel")) siteFuel = st.get("fuel").getAsString();
            if (st.has("dump_excess")) dumpExcess = strings(st.getAsJsonArray("dump_excess"));
            if (st.has("house")) house = strings(st.getAsJsonArray("house"));
            if (st.has("makeup")) makeup = strings(st.getAsJsonArray("makeup"));
        }
        if (root.has("machines"))
            for (JsonElement e : root.getAsJsonArray("machines")) {
                JsonObject o = e.getAsJsonObject();
                int[] a = ints(o.getAsJsonArray("origin"));
                machines.add(new Machine(o.get("id").getAsString(), a[0], a[1], a[2], net.minecraft.core.Direction.byName(o.get("facing").getAsString()),
                        pad(o.get("pad").getAsString())));
            }
    }

    private Hv hv(JsonObject o) {
        int[] a = ints(o.getAsJsonArray("origin"));
        return new Hv(o.get("template").getAsString(), a[0], a[1], a[2], net.minecraft.core.Direction.byName(o.get("heading").getAsString()), pad(o.get("pad").getAsString()));
    }

    private static List<String> strings(JsonArray a) {
        List<String> o = new ArrayList<>();
        for (JsonElement e : a) o.add(e.getAsString());
        return List.copyOf(o);
    }

    private static int[][] pts(JsonArray a) {
        int[][] o = new int[a.size()][];
        for (int i = 0; i < o.length; i++) o[i] = ints(a.get(i).getAsJsonArray());
        return o;
    }

    private static BlockState parse(String id) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), id, false).blockState();
        } catch (Exception ex) {
            return null;
        }
    }

    public Pad pad(String name) {
        for (Pad p : pads) if (p.name().equals(name)) return p;
        throw new IllegalArgumentException(name);
    }

    /** The pad holding a design column, or null. */
    public Pad padAt(int x, int z) {
        for (Pad p : pads) if (p.contains(x, z)) return p;
        return null;
    }

    public int blockCount() {
        int n = 0;
        for (Group gr : groups.values()) n += gr.blocks().length / 4;
        return n;
    }
}
