package com.jambonbeurre78.mdg.refinery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Placement-time edits of the user's template (his NBT files are never touched), in the site frame:
 * <ul>
 * <li>the loading docks lose what belonged to the loading arms (no longer placed): the ME cables run to the arm slots, the power
 * cable stub of the arm motor, the bars hanging from the gantries over the tracks;</li>
 * <li>the two tracks along the loading quay move one block away from it (straight Create tracks, no block entity: safe to move),
 * with their ballast, buffer stops and stations; the perimeter fence gap follows them;</li>
 * <li>the earth pillar of his export (a 90 high dirt column at the far corner, the bounds marker of his structure block) is removed.</li>
 * </ul>
 * A table by cell, read once from the raw template tiles of the dock band, so each chunk of world generation writes its own cells.
 */
public final class RefineryDocks {
    private RefineryDocks() {}

    /** The dock band read from the template (site frame). */
    private static final int BAND_MIN_Z = 244, BAND_MAX_Z = 266, BAND_MIN_Y = 0, BAND_MAX_Y = 12, BAND_MAX_X = 199;
    /** The tracks along the loading quay (z 253 to 257): row z and the side away from the quay. */
    public static final int[][] QUAY_TRACKS = {{251, -1}, {259, 1}};
    /** The earth pillar of the template. */
    /** The open pit of the former control room (16 x 16, its floor is the stone at y -1). */
    public static final int PIT_MIN_X = 279, PIT_MIN_Z = 39;
    public static final int TOWER_X = 319, TOWER_Z = 283, TOWER_TOP = 90;

    private static Map<BlockPos, BlockState> edits;

    /** Site-frame cell -> state written after the template (air for the removed leftovers). */
    public static synchronized Map<BlockPos, BlockState> edits() {
        if (edits != null) return edits;
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        try {
            band(out);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("refinery docks", ex);
        }
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int y = 1; y <= TOWER_TOP; y++) out.put(new BlockPos(TOWER_X, y, TOWER_Z), air);
        // the open pit of the former control room: covered flush at ground level (gravel, coarse dirt where his two dirt paths cross
        // it), the space under it stays empty; the trapdoor on top of the ladder shaft goes with it
        BlockState gravel = Blocks.GRAVEL.defaultBlockState(), coarse = Blocks.COARSE_DIRT.defaultBlockState();
        for (int x = PIT_MIN_X; x <= PIT_MIN_X + 15; x++)
            for (int z = PIT_MIN_Z; z <= PIT_MIN_Z + 15; z++)
                out.put(new BlockPos(x, 0, z), (z >= 45 && z <= 49) || (x >= 285 && x <= 289) ? coarse : gravel);
        return edits = java.util.Collections.unmodifiableMap(out);
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    private static void band(Map<BlockPos, BlockState> out) throws java.io.IOException {
        BlockState air = Blocks.AIR.defaultBlockState();
        Map<BlockPos, BlockState> t = readBand();
        // ---- what the loading arms leave: removed
        Set<BlockPos> removed = new HashSet<>();
        for (Map.Entry<BlockPos, BlockState> e : t.entrySet()) {
            BlockPos p = e.getKey();
            String i = id(e.getValue());
            if (i.startsWith("ae2:")) removed.add(p);                                   // the ME cables run to the arm slots
            else if (i.equals("createdeco:industrial_iron_bars") && p.getY() >= 2)
                for (int[] r : QUAY_TRACKS)                                             // the hangers over the tracks
                    if (p.getZ() == r[0] || p.getZ() == r[0] - r[1]) removed.add(p);
        }
        for (RefinerySiteMachines.Slot s : RefinerySiteMachines.site().slots())       // the power cable stub of each arm's motor
            if (s.id().equals("loading_arm"))
                for (RefinerySiteMachines.Motor mo : s.motors()) {
                    ArrayDeque<BlockPos> todo = new ArrayDeque<>();
                    todo.add(mo.pos().above());
                    while (!todo.isEmpty()) {
                        BlockPos p = todo.poll();
                        BlockState st = t.get(p);
                        if (st == null || !id(st).startsWith("mekanismdieselgenerators:power_cable") || !removed.add(p)) continue;
                        for (Direction d : Direction.values()) todo.add(p.relative(d));
                    }
                }
        for (BlockPos p : removed) out.put(p, air);
        // ---- the quay tracks one block further out: the track row (rails, buffer stop) and its ballast swap places with the row
        // beside it, the station between the track and the quay takes the old track cell
        for (int[] r : QUAY_TRACKS) {
            int z0 = r[0], dz = r[1];
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE;
            for (Map.Entry<BlockPos, BlockState> e : t.entrySet())
                if (e.getKey().getY() == 1 && e.getKey().getZ() == z0 && id(e.getValue()).equals("create:track")) {
                    x0 = Math.min(x0, e.getKey().getX());
                    x1 = Math.max(x1, e.getKey().getX());
                }
            if (x0 > x1) continue;
            x1++;                                                                       // the buffer stop at the end
            for (int x = x0; x <= x1; x++) {
                for (int y = 0; y <= 4; y++) {
                    BlockPos p = new BlockPos(x, y, z0), q = new BlockPos(x, y, z0 + dz);
                    BlockState mine = removed.contains(p) ? null : t.get(p), there = removed.contains(q) ? null : t.get(q);
                    if (y == 0) {                                                       // ground: only cells the template has
                        if (mine != null) out.put(q, mine);
                        if (there != null) out.put(p, there);
                        continue;
                    }
                    if (mine == null && there == null) continue;
                    out.put(q, mine == null ? air : mine);
                    out.put(p, there == null ? air : there);
                }
                BlockPos st = new BlockPos(x, 1, z0 - dz);
                if (t.containsKey(st) && id(t.get(st)).equals("create:track_station")) {
                    out.put(new BlockPos(x, 1, z0), t.get(st));                         // a fresh station block entity (his pointed at itself)
                    out.put(st, air);
                }
            }
        }
        // ---- the fences that now meet a different neighbour join it again (the gap of the perimeter fence moved with the track):
        // a side is recomputed (joined to the same fence only) where the cell or its neighbour was rewritten
        Map<BlockPos, BlockState> fixes = new HashMap<>();
        Set<BlockPos> near = new HashSet<>();
        for (BlockPos p : out.keySet()) {
            near.add(p);
            for (Direction d : Direction.Plane.HORIZONTAL) near.add(p.relative(d));
        }
        for (BlockPos c : near) {
            BlockState st = out.containsKey(c) ? out.get(c) : t.get(c);
            if (st == null || !id(st).equals("createdeco:industrial_iron_mesh_fence")) continue;
            BlockState fixed = st;
            for (Direction n : Direction.Plane.HORIZONTAL) {
                BooleanProperty prop = net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(n);
                BlockPos np = c.relative(n);
                if (!fixed.hasProperty(prop) || !out.containsKey(c) && !out.containsKey(np)) continue;
                BlockState nb = out.containsKey(np) ? out.get(np) : t.get(np);
                fixed = fixed.setValue(prop, nb != null && nb.getBlock() == st.getBlock());
            }
            if (fixed != st) fixes.put(c, fixed);
        }
        out.putAll(fixes);
    }

    /** The template cells of the dock band (site frame), air left out; the tiles of row k = 6 hold it. */
    private static Map<BlockPos, BlockState> readBand() throws java.io.IOException {
        int t = RefinerySiteStructure.tile(), under = RefinerySiteStructure.under();
        Map<BlockPos, BlockState> out = new HashMap<>();
        var lookup = BuiltInRegistries.BLOCK.asLookup();
        for (int i = 0; i * t <= BAND_MAX_X; i++)
            for (int k = BAND_MIN_Z / t; k <= BAND_MAX_Z / t; k++) {
                ResourceLocation rl = RefinerySiteStructure.tileId(i, 0, k);
                CompoundTag tag;
                try (var in = RefineryDocks.class.getResourceAsStream("/data/" + rl.getNamespace() + "/structure/" + rl.getPath() + ".nbt")) {
                    if (in == null) continue;
                    tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                }
                var palette = tag.getList("palette", 10);
                BlockState[] states = new BlockState[palette.size()];
                // (a block of an absent mod, AE2 or Chipped, reads as air: the template places nothing there either)
                for (int s = 0; s < states.length; s++) states[s] = NbtUtils.readBlockState(lookup, palette.getCompound(s));
                for (var e : tag.getList("blocks", 10)) {
                    CompoundTag c = (CompoundTag) e;
                    var pos = c.getList("pos", 3);
                    int x = pos.getInt(0) + i * t, y = pos.getInt(1) - under, z = pos.getInt(2) + k * t;
                    if (y < BAND_MIN_Y || y > BAND_MAX_Y || z < BAND_MIN_Z || z > BAND_MAX_Z || x > BAND_MAX_X) continue;
                    BlockState st = states[c.getInt("state")];
                    if (!st.isAir()) out.put(new BlockPos(x, y, z), st);
                }
            }
        return out;
    }

    /** Writes the edits that fall inside `limit` (whole site when null); returns the cells written. */
    public static int apply(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        int n = 0;
        for (Map.Entry<BlockPos, BlockState> e : edits().entrySet()) {
            BlockPos p = siteOrigin.offset(e.getKey());
            if (limit != null && !limit.isInside(p)) continue;
            com.jambonbeurre78.mdg.offshore.OffshoreMachines.setBlock(level, p, e.getValue(), RefinerySitePiece.FLAGS);
            n++;
        }
        return n;
    }
}
