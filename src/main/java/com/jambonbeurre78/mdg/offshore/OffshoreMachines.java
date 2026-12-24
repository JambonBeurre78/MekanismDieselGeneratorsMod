package com.jambonbeurre78.mdg.offshore;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The machines of the offshore platform, formed and in place (the slots of data/.../offshore/platform.json): every new machine
 * of the platform, the mod's gas turbine gensets and V16, and the pumps / compressors / firewater engines of the mod, with
 * their W22 motors standing in the notches of their skids. Written as ready formed blocks, chunk by chunk, so it works in
 * world generation (the box limits what is written) as well as for a command. Found full and lit (OffshoreSite) but not started:
 * nothing runs until the player starts it (/mdg start or a switch).
 * Machines that need Create (a drive end) are left out without it.
 */
public final class OffshoreMachines {
    private OffshoreMachines() {}

    /** One machine slot: key, unrotated size, quarter turns, minimum corner of its footprint (platform frame). */
    public record Slot(String key, int[] size, int rot, BlockPos pos) {
        public Direction facing() {
            return switch (rot & 3) { case 1 -> Direction.EAST; case 2 -> Direction.SOUTH; case 3 -> Direction.WEST; default -> Direction.NORTH; };
        }

        /** The machine's origin cell (local 0, 0, 0) in the platform frame. */
        public BlockPos origin() {
            int sx = size[0], sz = size[2];
            return switch (rot & 3) {
                case 1 -> pos.offset(sz - 1, 0, 0);
                case 2 -> pos.offset(sx - 1, 0, sz - 1);
                case 3 -> pos.offset(0, 0, sx - 1);
                default -> pos;
            };
        }
    }

    private static List<Slot> slots;

    public static synchronized List<Slot> slots() {
        if (slots != null) return slots;
        List<Slot> out = new ArrayList<>();
        try (InputStream in = OffshoreMachines.class.getResourceAsStream("/data/mekanismdieselgenerators/offshore/platform.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement e : root.getAsJsonArray("machines")) {
                JsonObject o = e.getAsJsonObject();
                JsonArray sz = o.getAsJsonArray("size"), p = o.getAsJsonArray("pos");
                out.add(new Slot(o.get("key").getAsString(), new int[]{sz.get(0).getAsInt(), sz.get(1).getAsInt(), sz.get(2).getAsInt()},
                        o.get("rotation").getAsInt(), new BlockPos(p.get(0).getAsInt(), p.get(1).getAsInt(), p.get(2).getAsInt())));
            }
        } catch (Exception ex) {
            throw new IllegalStateException("platform.json", ex);
        }
        slots = out;
        return out;
    }

    /** The mod machine of a slot, null for the pumps / compressors (Create machines of the mod placed another way). */
    @Nullable
    public static MachineType typeOf(String key) {
        String k = key.equals("v16") ? key : key.replaceAll("[0-9]+$", "");   // v16: the digits are part of the name
        return switch (k) {
            case "topdrive" -> MachineType.OFS_TOPDRIVE;
            case "drawworks" -> MachineType.OFS_DRAWWORKS;
            case "mudpump" -> MachineType.OFS_MUD_PUMP;
            case "mudsys" -> MachineType.OFS_MUD_SYSTEM;
            case "bop" -> MachineType.OFS_BOP;
            case "accum" -> MachineType.OFS_ACCUMULATOR;
            case "tree" -> MachineType.OFS_XMAS_TREE;
            case "manifold" -> MachineType.OFS_MANIFOLD;
            case "hpsep" -> MachineType.OFS_HP_SEPARATOR;
            case "lpsep" -> MachineType.OFS_LP_SEPARATOR;
            case "testsep" -> MachineType.OFS_TEST_SEPARATOR;
            case "centri" -> MachineType.OFS_CENTRIFUGE;
            case "metering" -> MachineType.OFS_METERING;
            case "pig" -> MachineType.OFS_PIG_LAUNCHER;
            case "comptrain" -> MachineType.OFS_COMPRESSOR_TRAIN;
            case "glycol" -> MachineType.OFS_GLYCOL;
            case "deaer" -> MachineType.OFS_DEAERATOR;
            case "lift" -> MachineType.OFS_LIFT_PUMP;
            case "inj" -> MachineType.OFS_INJECTION_PUMP;
            case "hydro" -> MachineType.OFS_HYDROCYCLONES;
            case "ro" -> MachineType.OFS_FRESH_WATER;
            case "kodrum" -> MachineType.OFS_KO_DRUM;
            case "turb" -> MachineType.TURBINE;
            case "v16" -> MachineType.GENSET;
            default -> null;
        };
    }

    /** Every formed block of a machine type placed at origin / facing (null when it needs Create and Create is not there). */
    @Nullable
    public static Map<BlockPos, BlockState> formed(MachineType type, BlockPos origin, Direction facing) {
        if (type.hasDriveEnd() && Multiblock.driveEnd == null) return null;
        MachineData data = MachineData.get(type);
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (MachineData.Cell c : data.cells) {
            BlockPos p = Multiblock.toWorld(origin, facing, c.local());
            if (c.symbol() == Multiblock.DRIVE_END) {
                out.put(p, Multiblock.driveEnd.apply(type, facing));
                continue;
            }
            FormedPartBlock part = ModBlocks.part(type, c.module());
            out.put(p, part.defaultBlockState().setValue(part.cellProperty(), c.index()).setValue(FormedPartBlock.FACING, facing));
        }
        return out;
    }

    /** Every block of every machine of the platform (machines, their motors and pedestals), by position. */
    public static Map<BlockPos, BlockState> blocks(BlockPos platformOrigin) {
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        for (Slot s : slots()) {
            BlockPos origin = platformOrigin.offset(s.origin());
            Direction facing = s.facing();
            MachineType type = typeOf(s.key());
            if (type != null) {
                Map<BlockPos, BlockState> m = formed(type, origin, facing);
                if (m == null) continue;
                all.putAll(m);
                if (type.shaftInput() && Multiblock.driveEnd != null) com.jambonbeurre78.mdg.compat.create.OffshoreCreate.motors(type, origin, facing, all);
            } else if (Multiblock.driveEnd != null) {
                com.jambonbeurre78.mdg.compat.create.OffshoreCreate.auxMachine(s.key(), origin, all);
            }
        }
        return all;
    }

    /** Writes the platform's machines; only the blocks inside `limit` when given (world generation, one chunk at a time). */
    public static int place(LevelAccessor level, BlockPos platformOrigin, @Nullable BoundingBox limit) {
        return place(level, platformOrigin, limit, false);
    }

    /** The same for one colour variant: its routed pipes and cables are in the templates (connection states already, so no
     *  shape update beside the machines), the pumps the routing added and the port sides of the pipes are written here. */
    public static int place(LevelAccessor level, BlockPos platformOrigin, @Nullable BoundingBox limit, boolean red) {
        int n = 0;
        for (Map.Entry<BlockPos, BlockState> e : blocks(platformOrigin).entrySet()) {
            if (limit != null && !limit.isInside(e.getKey())) continue;
            setBlock(level, e.getKey(), e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            n++;
        }
        n += OffshoreRouted.place(level, platformOrigin, limit, red);
        OffshoreSite.apply(level, platformOrigin, limit, red);      // dump modes, prefill, dispatch, lights, flange pockets
        return n;
    }

    /**
     * setBlock for world generation too: a world generation region leaves a "DUMMY" block entity tag behind every entity block
     * it writes (FormedPartBlock is one for all its cells, but only the controller and the ports have a block entity), and the
     * chunk then warns "Tried to load a block entity ... but failed" for each other cell once it loads. Drop the tag of the cells
     * that have none.
     */
    public static void setBlock(LevelAccessor level, BlockPos pos, BlockState state, int flags) {
        level.setBlock(pos, state, flags);
        if (!(level instanceof net.minecraft.world.level.Level) && state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock eb
                && eb.newBlockEntity(pos, state) == null)
            level.getChunk(pos).removeBlockEntity(pos);
    }
}
