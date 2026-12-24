package com.jambonbeurre78.mdg.refinery;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The control room of the refinery site: the Nordlogix (mcautomation) cabinets and HMI panels placed by {@link RefinerySiteMachines}
 * (site.json `nordlogix`) get their rack (power supply + CPU), their PLC name, the PLC program of their ME network and their HMI
 * screens, all written from data/.../refinery/control_room.json and refinery/plc/*.json (made by pack/user_builds/additions/gen_control_room.py).
 * MDG never depends on Nordlogix: the project file is compiled by its own ProjectFile class, by reflection; with Nordlogix absent nothing
 * is placed and nothing runs here.
 */
public final class RefineryControlRoom {
    private RefineryControlRoom() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final String BASE = "/data/mekanismdieselgenerators/refinery/";

    public record Cab(String plc, String bus, BlockPos pos, List<String> modules, String project) {}

    public record Hmi(String name, BlockPos master, JsonArray screens) {}

    public record Room(List<Cab> cabs, List<Hmi> hmis) {}

    private static Room room;

    public static synchronized Room room() {
        if (room != null) return room;
        try (InputStream in = RefineryControlRoom.class.getResourceAsStream(BASE + "control_room.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<Cab> cabs = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("cabinets")) {
                JsonObject o = e.getAsJsonObject();
                List<String> mods = new ArrayList<>();
                for (JsonElement m : o.getAsJsonArray("modules")) mods.add(m.getAsString());
                cabs.add(new Cab(o.get("plc").getAsString(), o.get("bus").getAsString(), pos(o.getAsJsonArray("pos")), List.copyOf(mods), o.get("project").getAsString()));
            }
            List<Hmi> hmis = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("hmis")) {
                JsonObject o = e.getAsJsonObject();
                hmis.add(new Hmi(o.get("name").getAsString(), pos(o.getAsJsonArray("master")), o.getAsJsonArray("screens")));
            }
            return room = new Room(List.copyOf(cabs), List.copyOf(hmis));
        } catch (Exception ex) {
            throw new IllegalStateException("refinery/control_room.json", ex);
        }
    }

    private static BlockPos pos(JsonArray a) {
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    /** The text of a project file of the room (refinery/plc/NAME.json). */
    public static String projectText(String rel) {
        try (InputStream in = RefineryControlRoom.class.getResourceAsStream(BASE + rel)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException(rel, ex);
        }
    }

    /** HMI screens of the json as the NBT of an HMI panel ({Screens: [{N, E: [{T X Y W H S G C A B P K M}]}]}). */
    public static CompoundTag hmiConfig(JsonArray screens) {
        ListTag out = new ListTag();
        for (JsonElement se : screens) {
            JsonObject s = se.getAsJsonObject();
            CompoundTag st = new CompoundTag();
            st.putString("N", s.get("N").getAsString());
            ListTag es = new ListTag();
            for (JsonElement ee : s.getAsJsonArray("E")) {
                JsonObject e = ee.getAsJsonObject();
                CompoundTag t = new CompoundTag();
                t.putInt("T", e.get("T").getAsInt());
                t.putInt("X", e.get("X").getAsInt());
                t.putInt("Y", e.get("Y").getAsInt());
                t.putInt("W", e.get("W").getAsInt());
                t.putInt("H", e.get("H").getAsInt());
                t.putString("S", e.get("S").getAsString());
                t.putString("G", e.get("G").getAsString());
                t.putInt("C", (int) Long.parseLong(e.get("C").getAsString(), 16));
                t.putFloat("A", e.get("A").getAsFloat());
                t.putFloat("B", e.get("B").getAsFloat());
                t.putFloat("P", 1);
                t.putInt("K", e.get("K").getAsInt());
                t.putInt("M", e.has("M") ? e.get("M").getAsInt() : 0);
                es.add(t);
            }
            st.put("E", es);
            out.add(st);
        }
        CompoundTag cfg = new CompoundTag();
        cfg.put("Screens", out);
        return cfg;
    }

    /** Writes rack, program, name and screens into the cabinets / panels of the room that lie inside `limit` (null = all). Returns the count. */
    public static int configure(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        if (!ModList.get().isLoaded("mcautomation")) return 0;
        int n = 0;
        for (Cab c : room().cabs()) {
            BlockPos p = siteOrigin.offset(c.pos());
            if (limit != null && !limit.isInside(p)) continue;
            BlockEntity be = blockEntity(level, p);
            if (be == null) {
                LOG.warn("Refinery control room: no cabinet block entity at {}", p);
                continue;
            }
            try {
                loadCabinet(level, be, c);
                n++;
            } catch (Throwable t) {
                Throwable why = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
                LOG.warn("Refinery control room: cabinet {} not loaded: {}", c.plc(), why.toString());
            }
        }
        for (Hmi h : room().hmis()) {
            BlockPos p = siteOrigin.offset(h.master());
            if (limit != null && !limit.isInside(p)) continue;
            BlockEntity be = blockEntity(level, p);
            if (be == null) {
                LOG.warn("Refinery control room: no HMI block entity at {}", p);
                continue;
            }
            CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
            tag.put("Hmi", hmiConfig(h.screens()));
            tag.putString("Name", h.name());
            be.loadWithComponents(tag, level.registryAccess());
            be.setChanged();
            n++;
        }
        return n;
    }

    @Nullable
    static BlockEntity blockEntity(LevelAccessor level, BlockPos p) {
        BlockEntity be = level.getBlockEntity(p);
        if (be != null) return be;
        BlockState st = level.getBlockState(p);
        if (st.getBlock() instanceof EntityBlock eb) {          // world generation: the block entity of a chunk being made may not exist yet
            be = eb.newBlockEntity(p, st);
            if (be != null) level.getChunk(p).setBlockEntity(be);
        }
        return be;
    }

    /** Rack (power supply + CPU with the program on it), PLC name, program and full energy, through Nordlogix's own project reader. */
    private static void loadCabinet(LevelAccessor level, BlockEntity be, Cab c) throws Exception {
        Class<?> pf = Class.forName("com.jambonbeurre78.automation.station.ProjectFile");
        Object plc = pf.getMethod("read", String.class).invoke(null, projectText(c.project()));
        Class<?> plcClass = plc.getClass();
        plcClass.getField("running").setBoolean(plc, true);
        CompoundTag program = new CompoundTag(), state = new CompoundTag();
        plcClass.getMethod("saveProgram", CompoundTag.class).invoke(plc, program);
        plcClass.getMethod("saveState", CompoundTag.class).invoke(plc, state);
        ItemStackHandler slots = new ItemStackHandler(8);
        for (int i = 0; i < c.modules().size(); i++) {
            String id = c.modules().get(i);
            ItemStack st = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("mcautomation", "module_" + id)));
            if (st.isEmpty()) throw new IllegalStateException("no module item " + id);
            if (id.equals("cpu")) {
                CompoundTag d = new CompoundTag();
                d.put("Program", program.copy());
                st.set(DataComponents.CUSTOM_DATA, CustomData.of(d));
            }
            slots.setStackInSlot(i, st);
        }
        CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
        tag.put("Slots", slots.serializeNBT(level.registryAccess()));
        tag.put("Program", program);
        tag.put("State", state);
        tag.putString("PlcName", c.plc());
        tag.putInt("Energy", 2_000_000);
        be.loadWithComponents(tag, level.registryAccess());
        be.setChanged();
    }
}
