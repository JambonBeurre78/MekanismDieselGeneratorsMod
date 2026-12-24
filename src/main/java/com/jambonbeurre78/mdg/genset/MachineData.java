package com.jambonbeurre78.mdg.genset;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Structure of a genset, read from data/<modid>/machines/<id>.json (generated from the pack by
 * tools/sync_assets.py). All positions are in the layout frame (layout*.json), before rotation:
 * x = width, y = up, z = front (radiator, z = 0) to back.
 */
public final class MachineData {
    /** One block of the structure. */
    public record Cell(BlockPos local, char symbol, String module, int index, boolean hasModel) {
        /** "_" in the pattern: must be air when building, becomes air again when taken apart. */
        public boolean airCell() { return symbol == AIR; }
    }

    public static final char AIR = '_';

    public record Port(PortKind kind, BlockPos local, Direction face) {}

    /** Fan turned by the game: centre in layout block coordinates, axis, blade radius / width, hub, colour. */
    public record Fan(double x, double y, double z, Direction.Axis axis, double radius, double width, double hub, int rgb) {}

    /** Engines: FUEL, FE, COLD (in), HOT, STEAM (out). Process machines: ITEM, FLUID, FEIN (in), GASOUT (out);
     * the small cooling tower takes HOT in and gives COLD out. */
    public enum PortKind { FUEL, FE, COLD, HOT, STEAM, ITEM, FLUID, FEIN, GASOUT, OIL, HFO, NG, AIR, OILOUT }

    public final MachineType type;
    public final List<Cell> cells;
    public final List<Fan> fans;
    public final BlockPos controller;
    /** Exhaust outlet, null for the process machines. */
    @javax.annotation.Nullable public final BlockPos outlet;
    public final List<Port> ports;
    public final double cx, cy, cz;
    private final Map<String, Cell[]> byModule = new HashMap<>();
    private final Map<String, BlockPos> modulePos = new HashMap<>();
    /** Collision of each modelled cell by horizontal facing (2D index), for the machines that collide like their
     * model (tools/sync_assets.py MODEL_COLLISION); empty for the others. */
    private final Map<Cell, VoxelShape[]> shapes = new HashMap<>();
    /** Ladder plates of the model in a cell, by facing (climbed by walking into them). */
    private final Map<Cell, VoxelShape[]> ladders = new HashMap<>();

    private static final Map<MachineType, MachineData> CACHE = new EnumMap<>(MachineType.class);

    private MachineData(MachineType type, JsonObject json) {
        this.type = type;
        JsonObject modules = json.getAsJsonObject("modules");
        for (MachineType.ModuleDef def : type.modules) {
            JsonObject m = modules.getAsJsonObject(def.name());
            if (m == null) throw new IllegalStateException(type.id() + ": missing module " + def.name());
            JsonArray size = m.getAsJsonArray("size");
            if (size.get(0).getAsInt() != def.sx() || size.get(1).getAsInt() != def.sy() || size.get(2).getAsInt() != def.sz()) {
                throw new IllegalStateException(type.id() + ": size mismatch for module " + def.name());
            }
            if (m.has("count") ? m.get("count").getAsInt() != def.cells() : def.cells() > 0) {
                throw new IllegalStateException(type.id() + ": cell count mismatch for module " + def.name() + " (MachineType vs tools/sync_assets.py)");
            }
            modulePos.put(def.name(), pos(m.getAsJsonArray("pos")));
            byModule.put(def.name(), new Cell[def.cellCount()]);
        }
        List<Cell> list = new ArrayList<>();
        for (JsonElement e : json.getAsJsonArray("cells")) {
            JsonArray a = e.getAsJsonArray();
            Cell c = new Cell(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()),
                    a.get(3).getAsString().charAt(0), a.get(4).getAsString(), a.get(5).getAsInt(), a.get(6).getAsBoolean());
            list.add(c);
            byModule.get(c.module())[c.index()] = c;
        }
        this.cells = Collections.unmodifiableList(list);
        this.controller = pos(json.getAsJsonArray("controller"));
        this.outlet = json.get("outlet").isJsonNull() ? null : pos(json.getAsJsonArray("outlet"));
        List<Port> ports = new ArrayList<>();
        for (JsonElement e : json.getAsJsonArray("ports")) {
            JsonObject p = e.getAsJsonObject();
            ports.add(new Port(PortKind.valueOf(p.get("kind").getAsString().toUpperCase(java.util.Locale.ROOT)),
                    pos(p.getAsJsonArray("pos")), Direction.byName(p.get("face").getAsString())));
        }
        this.ports = Collections.unmodifiableList(ports);
        List<Fan> fans = new ArrayList<>();
        if (json.has("fans")) {
            for (JsonElement e : json.getAsJsonArray("fans")) {
                JsonObject f = e.getAsJsonObject();
                JsonArray p = f.getAsJsonArray("pos"), rgb = f.getAsJsonArray("rgb");
                fans.add(new Fan(p.get(0).getAsDouble(), p.get(1).getAsDouble(), p.get(2).getAsDouble(),
                        Direction.Axis.byName(f.get("axis").getAsString()), f.get("r").getAsDouble(), f.get("w").getAsDouble(),
                        f.get("hub").getAsDouble(), (rgb.get(0).getAsInt() << 16) | (rgb.get(1).getAsInt() << 8) | rgb.get(2).getAsInt()));
            }
        }
        this.fans = Collections.unmodifiableList(fans);
        if (json.has("shapes")) {
            readShapes(json.getAsJsonArray("shapes"), list, shapes);
            readShapes(json.getAsJsonArray("ladders"), list, ladders);
        }
        JsonArray c = json.getAsJsonArray("center");
        this.cx = c.get(0).getAsDouble();
        this.cy = c.get(1).getAsDouble();
        this.cz = c.get(2).getAsDouble();
    }

    /** Module name of the cells of a community engine (data pack, community/EngineDef). */
    public static final String COMMUNITY = "community";

    private MachineData(MachineType type, int sx, int sy, int sz, @javax.annotation.Nullable BlockPos outlet, List<Port> ports, List<Fan> fans) {
        this.type = type;
        List<Cell> list = new ArrayList<>();
        Cell[] arr = new Cell[sx * sy * sz];
        for (int z = 0; z < sz; z++) for (int y = 0; y < sy; y++) for (int x = 0; x < sx; x++) {
            int i = list.size();
            Cell c = new Cell(new BlockPos(x, y, z), 'X', COMMUNITY, i, false);
            list.add(c);
            arr[i] = c;
        }
        byModule.put(COMMUNITY, arr);
        modulePos.put(COMMUNITY, BlockPos.ZERO);
        this.cells = Collections.unmodifiableList(list);
        this.controller = BlockPos.ZERO;
        this.outlet = outlet;
        this.ports = List.copyOf(ports);
        this.fans = List.copyOf(fans);
        this.cx = sx / 2.0;
        this.cy = sy / 2.0;
        this.cz = sz / 2.0;
    }

    /** Structure of a community engine: every cell of an sx x sy x sz box (index = x + sx (y + sy z)), the controller
     *  at (0, 0, 0). It behaves like the built-in engine {@code base}. */
    public static MachineData community(MachineType base, int sx, int sy, int sz, @javax.annotation.Nullable BlockPos outlet,
                                        List<Port> ports, List<Fan> fans) {
        return new MachineData(base, sx, sy, sz, outlet, ports, fans);
    }

    private static void readShapes(JsonArray all, List<Cell> cells, Map<Cell, VoxelShape[]> into) {
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).isJsonNull()) continue;
            List<int[]> boxes = new ArrayList<>();
            for (JsonElement b : all.get(i).getAsJsonArray()) {
                JsonArray a = b.getAsJsonArray();
                int[] box = new int[6];
                for (int k = 0; k < 6; k++) box[k] = a.get(k).getAsInt();
                boxes.add(box);
            }
            VoxelShape[] byFacing = new VoxelShape[4];
            for (Direction f : Direction.Plane.HORIZONTAL) byFacing[f.get2DDataValue()] = shape(boxes, f);
            into.put(cells.get(i), byFacing);
        }
    }

    /** Boxes in pixels of the model facing north, turned like the blockstate turns the model (y = 90 for east...). */
    public static VoxelShape shape(List<int[]> boxes, Direction facing) {
        VoxelShape s = Shapes.empty();
        for (int[] b : boxes) {
            double x0 = b[0], z0 = b[2], x1 = b[3], z1 = b[5];
            double[] r = switch (facing) {
                case EAST -> new double[]{16 - z1, x0, 16 - z0, x1};
                case SOUTH -> new double[]{16 - x1, 16 - z1, 16 - x0, 16 - z0};
                case WEST -> new double[]{z0, 16 - x1, z1, 16 - x0};
                default -> new double[]{x0, z0, x1, z1};
            };
            s = Shapes.joinUnoptimized(s, net.minecraft.world.level.block.Block.box(r[0], b[1], r[1], r[2], b[4], r[3]),
                    net.minecraft.world.phys.shapes.BooleanOp.OR);
        }
        return s.optimize();
    }

    /** Collision of a cell as modelled, turned to the machine's facing; null = a plain full block. */
    @javax.annotation.Nullable
    public VoxelShape shape(Cell cell, Direction facing) {
        VoxelShape[] s = shapes.get(cell);
        return s == null ? null : s[facing.get2DDataValue()];
    }

    /** Ladder plates of the model in this cell (turned to the facing), or null. */
    @javax.annotation.Nullable
    public VoxelShape ladder(Cell cell, Direction facing) {
        VoxelShape[] s = ladders.get(cell);
        return s == null ? null : s[facing.get2DDataValue()];
    }

    private static BlockPos pos(JsonArray a) {
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    public static synchronized MachineData get(MachineType type) {
        return CACHE.computeIfAbsent(type, t -> {
            String path = "/data/" + MDG.MODID + "/machines/" + t.id() + ".json";
            try (InputStream in = MachineData.class.getResourceAsStream(path)) {
                if (in == null) throw new IllegalStateException("missing " + path);
                return new MachineData(t, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (java.io.IOException ex) {
                throw new IllegalStateException("cannot read " + path, ex);
            }
        });
    }

    /** Cell of a formed part, or null for an index outside the structure. */
    public Cell cell(String module, int index) {
        Cell[] arr = byModule.get(module);
        return arr == null || index < 0 || index >= arr.length ? null : arr[index];
    }

    public Cell firstSolid() {
        for (Cell c : cells) if (!c.airCell()) return c;
        throw new IllegalStateException(type.id() + ": no block");
    }

    public Cell lastSolid() {
        for (int i = cells.size() - 1; i >= 0; i--) if (!cells.get(i).airCell()) return cells.get(i);
        throw new IllegalStateException(type.id() + ": no block");
    }

    public Port portAt(BlockPos local) {
        for (Port p : ports) if (p.local().equals(local)) return p;
        return null;
    }
}
