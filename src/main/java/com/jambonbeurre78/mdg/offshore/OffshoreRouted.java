package com.jambonbeurre78.mdg.offshore;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.refinery.RefinerySiteMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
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
 * The real pipes and power cables of the offshore platform (data/.../offshore/pipes.json for the grey variant, pipes_red.json
 * for the red one, written with the templates by pack/src/offshore_v2_pipes.py, routed by the refinery's router): the pipes and
 * cables are blocks of the templates with their connection states, so what is left to place here are the machines the routing
 * added (the transfer pumps and their W22) and the port side of every pipe that meets a machine.
 */
public final class OffshoreRouted {
    private OffshoreRouted() {}

    /** One variant's routing: extra machine slots, the (pipe cell, port block) pairs, the file as read. */
    public record Data(List<RefinerySiteMachines.Slot> extras, List<BlockPos[]> ends, JsonObject json) {}

    private static final Map<Boolean, Data> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    public static Data data(boolean red) {
        return CACHE.computeIfAbsent(red, r -> {
            String path = "/data/mekanismdieselgenerators/offshore/" + (r ? "pipes_red.json" : "pipes.json");
            try (InputStream in = OffshoreRouted.class.getResourceAsStream(path)) {
                JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                List<RefinerySiteMachines.Slot> extras = new ArrayList<>();
                for (JsonElement e : root.getAsJsonArray("extras")) extras.add(RefinerySiteMachines.parseSlot(e.getAsJsonObject()));
                List<BlockPos[]> ends = new ArrayList<>();
                for (JsonElement f : root.getAsJsonArray("flows"))
                    for (JsonElement e : f.getAsJsonObject().getAsJsonArray("ends")) {
                        JsonArray a = e.getAsJsonArray();
                        ends.add(new BlockPos[]{new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()),
                                new BlockPos(a.get(3).getAsInt(), a.get(4).getAsInt(), a.get(5).getAsInt())});
                    }
                return new Data(List.copyOf(extras), List.copyOf(ends), root);
            } catch (Exception ex) {
                throw new IllegalStateException(path, ex);
            }
        });
    }

    /** The blocks of the machines the routing added (transfer pumps with their motors), by position. */
    public static Map<BlockPos, BlockState> extraBlocks(BlockPos platformOrigin, boolean red) {
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        for (RefinerySiteMachines.Slot s : data(red).extras()) RefinerySiteMachines.addSlot(s, platformOrigin, all);
        return all;
    }

    /** Writes the extra machines and restores the port sides of the pipes, only inside `limit` when given. */
    public static int place(LevelAccessor level, BlockPos platformOrigin, @Nullable BoundingBox limit, boolean red) {
        int n = 0;
        for (Map.Entry<BlockPos, BlockState> e : extraBlocks(platformOrigin, red).entrySet()) {
            if (limit != null && !limit.isInside(e.getKey())) continue;
            OffshoreMachines.setBlock(level, e.getKey(), e.getValue(), RefinerySiteMachines.FLAGS);
            n++;
        }
        return n + RefinerySiteMachines.restorePorts(level, platformOrigin, limit, data(red).ends());
    }
}
