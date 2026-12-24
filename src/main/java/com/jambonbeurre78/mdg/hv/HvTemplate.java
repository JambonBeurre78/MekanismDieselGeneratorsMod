package com.jambonbeurre78.mdg.hv;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.MDG;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A pylon or transformer as plain blocks (data/.../hv_templates/*.json, written by pack/src/hv_lines.py): axis x runs along the
 * line, y 0 is the ground, y -1 the foundation. Placed turned to a heading; the functional parts (connectors, the transformer
 * terminal) are found again by their names.
 */
public final class HvTemplate {
    public static final String SMALL = "small_distribution_pole", MEDIUM = "medium_lattice_tower", LARGE = "large_hv_tower", XL = "xl_hv_tower",
            STEP_UP = "step_up_transformer", STEP_DOWN = "step_down_transformer",
            /** Angle towers of the generated lines: the crossarms across the bisector of a right-angle bend (turned east: along x = -z). */
            LARGE_CORNER = "large_hv_tower_corner", XL_CORNER = "xl_hv_tower_corner";

    private static final Map<String, HvTemplate> CACHE = new HashMap<>();

    public final String name;
    public final int[] size;
    final List<String> palette = new ArrayList<>();
    final List<int[]> blocks = new ArrayList<>();
    /** Connector name to template position (same name on two pylons = the same phase). */
    public final Map<String, int[]> connectors = new LinkedHashMap<>();
    public final List<int[]> bushings = new ArrayList<>();

    private HvTemplate(String name, JsonObject o) {
        this.name = name;
        size = new int[]{o.getAsJsonArray("size").get(0).getAsInt(), o.getAsJsonArray("size").get(1).getAsInt(), o.getAsJsonArray("size").get(2).getAsInt()};
        for (JsonElement e : o.getAsJsonArray("palette")) palette.add(e.getAsString());
        for (JsonElement e : o.getAsJsonArray("blocks")) {
            JsonArray a = e.getAsJsonArray();
            blocks.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()});
        }
        for (var e : o.getAsJsonObject("connectors").entrySet()) {
            JsonArray a = e.getValue().getAsJsonArray();
            connectors.put(e.getKey(), new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()});
        }
        for (JsonElement e : o.getAsJsonArray("bushings")) {
            JsonArray a = e.getAsJsonArray();
            bushings.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()});
        }
    }

    @Nullable
    public static HvTemplate get(ServerLevel level, String name) {
        return get(level.getServer().getResourceManager(), name);
    }

    /** From the mod's own data (world generation, which has no resource manager at hand). */
    @Nullable
    public static synchronized HvTemplate builtin(String name) {
        HvTemplate t = CACHE.get(name);
        if (t != null) return t;
        try (java.io.InputStream in = HvTemplate.class.getResourceAsStream("/data/" + MDG.MODID + "/hv_templates/" + name + ".json");
             Reader r = new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)) {
            t = new HvTemplate(name, JsonParser.parseReader(r).getAsJsonObject());
        } catch (IOException | RuntimeException e) {
            MDG.LOGGER.error("HV template {} not loaded", name, e);
            return null;
        }
        CACHE.put(name, t);
        return t;
    }

    @Nullable
    public static synchronized HvTemplate get(net.minecraft.server.packs.resources.ResourceManager rm, String name) {
        HvTemplate t = CACHE.get(name);
        if (t != null) return t;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "hv_templates/" + name + ".json");
        try (Reader r = rm.getResourceOrThrow(id).openAsReader()) {
            t = new HvTemplate(name, JsonParser.parseReader(r).getAsJsonObject());
        } catch (IOException | RuntimeException e) {
            MDG.LOGGER.error("HV template {} not loaded", name, e);
            return null;
        }
        CACHE.put(name, t);
        return t;
    }

    /** What was placed. */
    public record Placed(HvTemplate template, BlockPos origin, Rotation rot, Map<String, BlockPos> connectors, List<BlockPos> bushings,
                         @Nullable BlockPos terminal) {}

    /** The turn that brings template +x onto the heading (a horizontal direction). */
    /** The world cells of the template placed at origin, turned rot (every block of it, the terminal too). */
    public List<BlockPos> cells(BlockPos origin, Rotation rot) {
        List<BlockPos> out = new ArrayList<>();
        for (int[] b : blocks) out.add(at(origin, rot, b));
        return out;
    }

    public static Rotation turn(net.minecraft.core.Direction heading) {
        return switch (heading) {
            case SOUTH -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_180;
            case NORTH -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    public static BlockPos at(BlockPos origin, Rotation rot, int[] p) {
        return origin.offset(new BlockPos(p[0], p[1], p[2]).rotate(rot));
    }

    private BlockState state(net.minecraft.world.level.LevelReader level, int i, Rotation rot, @Nullable BlockState terminal) {
        String s = palette.get(i);
        if (s.equals("@terminal")) return terminal == null ? Blocks.AIR.defaultBlockState() : terminal;
        try {
            return BlockStateParser.parseForBlock(level.registryAccess().lookupOrThrow(Registries.BLOCK), s, false).blockState().rotate(rot);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return Blocks.AIR.defaultBlockState();
        }
    }

    /** Whether the template fits at origin: loaded chunks, and above the ground only air or replaceable blocks. */
    @Nullable
    public Problem check(ServerLevel level, BlockPos origin, Rotation rot) {
        for (int[] b : blocks) {
            BlockPos p = at(origin, rot, b);
            if (!level.hasChunkAt(p) || level.isOutsideBuildHeight(p)) return Problem.NOT_LOADED;
            if (b[1] >= 0 && !level.getBlockState(p).canBeReplaced()) return Problem.BLOCKED;
        }
        return null;
    }

    public enum Problem { NOT_LOADED, BLOCKED }

    /** Places the template (no check): terminal is the transformer's terminal state (ignored by pylons). */
    public Placed place(ServerLevel level, BlockPos origin, Rotation rot, @Nullable BlockState terminal) {
        return place(level, origin, rot, terminal, null);
    }

    /** The box round every block of the template placed at origin. */
    public net.minecraft.world.level.levelgen.structure.BoundingBox bounds(BlockPos origin, Rotation rot) {
        net.minecraft.world.level.levelgen.structure.BoundingBox box = null;
        for (int[] b : blocks) {
            BlockPos p = at(origin, rot, b);
            if (box == null) box = new net.minecraft.world.level.levelgen.structure.BoundingBox(p);
            else box.encapsulate(p);
        }
        return box;
    }

    /**
     * As above on any level (world generation), writing only inside clip when given (the chunk being generated). The foundation
     * pads of a pylon (polished andesite at y -1) are prolonged down to the ground below.
     */
    public Placed place(net.minecraft.world.level.LevelAccessor level, BlockPos origin, Rotation rot, @Nullable BlockState terminal,
                        @Nullable net.minecraft.world.level.levelgen.structure.BoundingBox clip) {
        BlockPos term = null;
        for (int[] b : blocks) {
            BlockPos p = at(origin, rot, b);
            BlockState st = state(level, b[3], rot, terminal);
            if (clip != null && !clip.isInside(p)) {
                if (palette.get(b[3]).equals("@terminal") && !st.isAir()) term = p;
                continue;
            }
            if (b[1] == -1 && palette.get(b[3]).equals("minecraft:polished_andesite")) {
                BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
                for (int y = p.getY() - 1; y > level.getMinBuildHeight() && y > p.getY() - FOOT_DEPTH; y--) {
                    q.set(p.getX(), y, p.getZ());
                    BlockState below = level.getBlockState(q);
                    // solid ground stops the foot; trees, plants and water do not
                    if (!below.isAir() && !below.canBeReplaced() && below.getFluidState().isEmpty()
                            && !below.is(net.minecraft.tags.BlockTags.LEAVES) && !below.is(net.minecraft.tags.BlockTags.LOGS)) break;
                    level.setBlock(q, st, Block.UPDATE_CLIENTS);
                }
            }
            if (palette.get(b[3]).equals("@terminal")) {
                if (st.isAir()) continue;
                term = p;
            }
            level.setBlock(p, st, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        Map<String, BlockPos> conn = new LinkedHashMap<>();
        for (var e : connectors.entrySet()) conn.put(e.getKey(), at(origin, rot, e.getValue()));
        List<BlockPos> bush = new ArrayList<>();
        for (int[] b : bushings) bush.add(at(origin, rot, b));
        if (term != null && (clip == null || clip.isInside(term)) && level.getBlockEntity(term) instanceof HvTransformerBlockEntity t) t.setBushings(bush);
        return new Placed(this, origin, rot, conn, bush, term);
    }

    /** How far a foundation pad is prolonged down to find solid ground (steep slopes, valleys, lake beds). */
    public static final int FOOT_DEPTH = 64;

    /** Foot print radius used to space structures (blocks from the origin). */
    public int reach() { return Math.max(size[0], size[2]) / 2 + 1; }
}
