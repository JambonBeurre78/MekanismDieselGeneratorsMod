package com.jambonbeurre78.mdg.refinery;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Placement-time power links of the site (his template is never touched): the few platinum cable runs that join the consumers his
 * hand-laid cabling leaves off the genset network (7 end suction pump motors, the 8 cooling towers' energy ports), routed like his
 * own runs: risers straight down through the ground slab, short runs buried in the slab, 1-wide trenches in the rock at y -2 and
 * runs on his gallery ceilings to his trunks (pack/user_builds/additions/refinery/power_links.py -> refinery/power_links.json, site
 * frame). His cables beside a new cell get their side toward it. Written after the yard ground (a motor riser crosses it).
 */
public final class RefineryPowerLinks {
    private RefineryPowerLinks() {}

    private static Map<BlockPos, BlockState> edits;
    private static Map<BlockPos, Integer> joined;
    /** Connections of each cell (Conn), as written in the file. */
    private static Map<BlockPos, Integer> conns;

    /** Site-frame cell -> cable state written after the template and the ground. */
    public static synchronized Map<BlockPos, BlockState> edits() {
        if (edits == null) load();
        return edits;
    }

    /** The cable networks of pipes.json once linked: root cell -> cells joined (for the tests). */
    public static synchronized Map<BlockPos, Integer> joined() {
        if (joined == null) load();
        return joined;
    }

    private static void load() {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        Map<BlockPos, Integer> j = new HashMap<>(), cs = new HashMap<>();
        try (var in = RefineryPowerLinks.class.getResourceAsStream("/data/mekanismdieselgenerators/refinery/power_links.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                for (var e : o.getAsJsonArray("cells")) {
                    var a = e.getAsJsonArray();
                    // (cable states written with their 1.5.0 sides: taken out into the connections)
                    com.jambonbeurre78.mdg.conn.Conn.Parsed st = com.jambonbeurre78.mdg.conn.Conn.parse(a.get(3).getAsString());
                    if (st == null) continue;
                    BlockPos at = new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
                    out.put(at, st.state());
                    if (st.conn() >= 0) cs.put(at, st.conn());
                }
                for (var e : o.getAsJsonArray("joined")) {
                    var a = e.getAsJsonArray();
                    j.put(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()), a.get(3).getAsInt());
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("refinery power links", ex);
        }
        edits = Collections.unmodifiableMap(out);
        joined = Collections.unmodifiableMap(j);
        conns = Collections.unmodifiableMap(cs);
    }

    /** Writes the links that fall inside `limit` (whole site when null); returns the cells written. */
    public static int apply(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        int n = 0;
        for (Map.Entry<BlockPos, BlockState> e : edits().entrySet()) {
            BlockPos p = siteOrigin.offset(e.getKey());
            if (limit != null && !limit.isInside(p)) continue;
            com.jambonbeurre78.mdg.offshore.OffshoreMachines.setBlock(level, p, e.getValue(), RefinerySitePiece.FLAGS);
            Integer c = conns.get(e.getKey());
            if (c != null) com.jambonbeurre78.mdg.conn.Conn.set(level, p, c);
            n++;
        }
        return n;
    }
}
