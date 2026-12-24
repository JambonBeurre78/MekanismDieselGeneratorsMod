package com.jambonbeurre78.mdg.conn;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.function.Function;

/**
 * The connections of a pipe, cable or tube (ConnectedBlock), packed in an int: 2 bits per side (Direction 3D data value):
 * NONE, LINK (to the same kind of block), PORT (to a block that takes or gives what it carries), PULL (item tube: takes
 * items out). They live in the block entity (ConnectedBlockEntity), not in the block state: the blocks keep only glass /
 * waterlogged, a few states instead of thousands each (1.5.0 had 266 000 states and as many baked models for them).
 * The client model (client/model/ConnectedModel) draws the parts from it, as the old multipart block states did.
 * <p>
 * 1.5.0 kept them in the block state (properties down..east = none / pipe / cable / tube / port / pull, and core): those
 * properties are dropped when such a state is read, see {@link #fromLegacy}, LegacyConnFix (worlds) and
 * tools/migrate_conn_nbt.py (the structure templates).
 */
public final class Conn {
    private Conn() {}

    public static final int NONE = 0, LINK = 1, PORT = 2, PULL = 3;
    /** The 12 bits of the six sides. */
    public static final int MASK = 0xFFF;

    public static int get(int c, Direction d) { return c >> 2 * d.get3DDataValue() & 3; }

    public static int with(int c, Direction d, int v) {
        int sh = 2 * d.get3DDataValue();
        return c & ~(3 << sh) | (v & 3) << sh;
    }

    public static boolean has(int c, Direction d) { return get(c, d) != NONE; }

    public static int count(int c) {
        int n = 0;
        for (Direction d : Direction.values()) if (has(c, d)) n++;
        return n;
    }

    /** Core of the model: 0 node (a bend, a junction, an end), 1 x, 2 y, 3 z (a straight run). Pipes and tubes: straight only
     *  with two opposite sides; cables (`lone`): a lone piece lies north - south, a dead end along its side too. */
    public static int core(int c, boolean lone) {
        int n = 0;
        Direction one = null;
        for (Direction d : Direction.values()) if (has(c, d)) { n++; one = d; }
        if (lone && n == 0) return 3;
        if (lone && n == 1) return axis(one.getAxis());
        if (n != 2) return 0;
        for (Direction.Axis a : Direction.Axis.values()) {
            Direction p = Direction.fromAxisAndDirection(a, Direction.AxisDirection.POSITIVE);
            if (has(c, p) && has(c, p.getOpposite())) return axis(a);
        }
        return 0;
    }

    private static int axis(Direction.Axis a) { return a == Direction.Axis.X ? 1 : a == Direction.Axis.Y ? 2 : 3; }

    /** The sides turned by a rotation round the vertical axis (a structure turned). */
    public static int rotate(int c, net.minecraft.world.level.block.Rotation r) {
        int out = c;
        for (Direction d : Direction.Plane.HORIZONTAL) out = with(out, r.rotate(d), get(c, d));
        return out;
    }

    // ------------------------------------------------------------------ world access

    /** The connections of the pipe / cable / tube at pos (0 if there is none, or no block entity yet). */
    public static int of(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ConnectedBlockEntity be ? be.conn() : 0;
    }

    public static int side(BlockGetter level, BlockPos pos, Direction d) { return get(of(level, pos), d); }

    /** Sets the connections of the block at pos (its block entity), also during world generation. */
    public static void set(LevelAccessor level, BlockPos pos, int conn) {
        if (level.getBlockEntity(pos) instanceof ConnectedBlockEntity be) be.setConn(conn);
    }

    /** One side of the block at pos. */
    public static void setSide(LevelAccessor level, BlockPos pos, Direction d, int v) {
        if (level.getBlockEntity(pos) instanceof ConnectedBlockEntity be) be.setConn(with(be.conn(), d, v));
    }

    /** Writes a block, then its connections when conn >= 0 (a pipe / cable / tube with known sides). */
    public static void place(LevelAccessor level, BlockPos pos, BlockState state, int conn, int flags) {
        level.setBlock(pos, state, flags);
        if (conn >= 0) set(level, pos, conn);
    }

    /**
     * Changes the state of a pipe / cable / tube (glass, waterlogged) and keeps its block entity: a world generation region
     * replaces the block entity of every entity block it writes, even the same block (its wrench settings and connections
     * would be lost); a level keeps it anyway.
     */
    public static void restate(LevelAccessor level, BlockPos pos, BlockState state, int flags) {
        CompoundTag saved = null;
        if (!(level instanceof Level) && level.getBlockEntity(pos) instanceof ConnectedBlockEntity be)
            saved = be.saveWithoutMetadata(level.registryAccess());
        level.setBlock(pos, state, flags);
        if (saved != null && level.getBlockEntity(pos) instanceof ConnectedBlockEntity be) be.loadWithComponents(saved, level.registryAccess());
    }

    // ------------------------------------------------------------------ 1.5.0 states

    /** Side names of the 1.5.0 properties, by 3D data value. */
    private static final String[] KEYS = {"down", "up", "north", "south", "west", "east"};

    /** A 1.5.0 side value: none, pipe / cable / tube, port, pull (-1: not one). */
    public static int legacyValue(@Nullable String v) {
        if (v == null) return -1;
        return switch (v) {
            case "none" -> NONE;
            case "pipe", "cable", "tube" -> LINK;
            case "port" -> PORT;
            case "pull" -> PULL;
            default -> -1;
        };
    }

    /** Whether a property name is one of the 1.5.0 connection properties (sides and core). */
    public static boolean isLegacyKey(String key) {
        if (key.equals("core")) return true;
        for (String k : KEYS) if (k.equals(key)) return true;
        return false;
    }

    /** The connections of a 1.5.0 state's properties (name -> value, null when absent), -1 when they hold none. */
    public static int fromLegacy(Function<String, String> props) {
        int c = 0;
        boolean any = false;
        for (int i = 0; i < 6; i++) {
            int v = legacyValue(props.apply(KEYS[i]));
            if (v < 0) continue;
            any = true;
            c = with(c, Direction.from3DDataValue(i), v);
        }
        return any ? c : -1;
    }

    /** The connections of a 1.5.0 state written as NBT (a palette entry: Name, Properties), -1 for anything else. */
    public static int fromLegacy(CompoundTag paletteEntry) {
        if (!isConnected(paletteEntry.getString("Name")) || !paletteEntry.contains("Properties", 10)) return -1;
        CompoundTag p = paletteEntry.getCompound("Properties");
        return fromLegacy(k -> p.contains(k, 8) ? p.getString(k) : null);
    }

    /** Whether a block id is one of the mod's pipes, cables or tubes. */
    public static boolean isConnected(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl != null && rl.getNamespace().equals(MDG.MODID)
                && BuiltInRegistries.BLOCK.getOptional(rl).map(b -> b instanceof ConnectedBlock).orElse(false);
    }

    /** A state with its connections (-1: none given). */
    public record Parsed(BlockState state, int conn) {}

    /**
     * Parses a block state string (id[prop=value,...], as /setblock takes) in which a pipe / cable / tube may still carry its
     * 1.5.0 connection properties: they are taken out (the parser refuses unknown properties) into the connections. Null when
     * the string does not parse (a block of an absent mod).
     */
    @Nullable
    public static Parsed parse(String s) {
        int conn = -1;
        String text = s;
        int open = s.indexOf('[');
        if (open > 0 && s.endsWith("]") && isConnected(s.substring(0, open))) {
            java.util.Map<String, String> legacy = new java.util.HashMap<>();
            StringBuilder kept = new StringBuilder();
            for (String kv : s.substring(open + 1, s.length() - 1).split(",")) {
                int eq = kv.indexOf('=');
                if (eq < 0) continue;
                String k = kv.substring(0, eq).trim(), v = kv.substring(eq + 1).trim();
                if (isLegacyKey(k)) legacy.put(k, v);
                else kept.append(kept.isEmpty() ? "" : ",").append(k).append('=').append(v);
            }
            conn = fromLegacy(legacy::get);
            text = s.substring(0, open) + (kept.isEmpty() ? "" : "[" + kept + "]");
        }
        try {
            return new Parsed(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState(), conn);
        } catch (Exception ex) {
            return null;
        }
    }

    /** Whether the block is a pipe / cable / tube. */
    public static boolean isConnected(Block b) { return b instanceof ConnectedBlock; }

    /** The block entity at pos when it is a pipe / cable / tube's. */
    @Nullable
    public static ConnectedBlockEntity be(BlockGetter level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof ConnectedBlockEntity c ? c : null;
    }
}
