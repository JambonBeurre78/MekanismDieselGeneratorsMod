package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Debug dump of the generated HV lines of a seed (default overworld, no chunk generated): every line the structure would
 * build in a square round 0,0, as JSON (type, ends, nodes with their template and heading, wires, segments lost to
 * another line's anchor chunk), plus the spans whose wires run through the ground and a coarse land / water map. Run by
 * the game test hvLinesOnRealTerrain when the environment variable MDG_HVDUMP is "seed,radius,file".
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = MDG.MODID)
public final class HvDump {
    /** With MDG_HVDUMP set, the (game test) server dumps as soon as it has started, then stops: no test runs. */
    @net.neoforged.bus.api.SubscribeEvent
    public static void started(net.neoforged.neoforge.event.server.ServerStartedEvent e) {
        if (run(e.getServer().overworld())) e.getServer().halt(false);
    }

    private HvDump() {}

    private record Item(HvNetwork.Edge edge, int rdx, int rdz, int index) {}

    public static boolean run(ServerLevel level) {
        String spec = System.getenv("MDG_HVDUMP");
        if (spec == null || spec.isBlank()) return false;
        String[] p = spec.split(",");
        long seed = Long.parseLong(p[0].trim());
        int radius = Integer.parseInt(p[1].trim());
        Path out = Path.of(p[2].trim());
        try {
            dump(level, seed, radius, out, p);
        } catch (Exception e) {
            MDG.LOGGER.error("HV dump failed", e);
        }
        return true;
    }

    private static void dump(ServerLevel level, long seed, int radius, Path out, String[] p) throws Exception {
        long t0 = System.currentTimeMillis();
        var reg = level.registryAccess();
        var settings = reg.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var biomes = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(reg.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(biomes, settings);
        var rs = net.minecraft.world.level.levelgen.RandomState.create(settings.value(), reg.lookupOrThrow(Registries.NOISE), seed);
        var ctx = new Structure.GenerationContext(reg, gen, biomes, rs, level.getStructureManager(), seed, new ChunkPos(0, 0), level, b -> true);
        var terrain = HvLineStructure.terrainOf(gen, level, rs);
        // the lines as the structure builds them (each line judged against the lines before it)
        Map<Long, HvNetwork.Edge> edges = new java.util.LinkedHashMap<>();
        Map<Long, HvPlanner.Plan> plans = new HashMap<>();
        Map<Long, String> why = new HashMap<>();
        for (Object[] o : HvLineStructure.lines(ctx, radius)) {
            HvNetwork.Edge e = (HvNetwork.Edge) o[0];
            edges.put(e.id(), e);
            if (o[1] != null) plans.put(e.id(), (HvPlanner.Plan) o[1]);
            else why.put(e.id(), (String) o[2]);
        }
        MDG.LOGGER.info("HV dump: {} lines, {} built", edges.size(), plans.size());
        Map<Long, List<HvPlanner.Segment>> segsOf = new HashMap<>();
        for (var e : edges.values()) if (plans.get(e.id()) != null) segsOf.put(e.id(), HvPlanner.segments(plans.get(e.id())));
        // a chunk also hands its start to a line before it in the order that only passes through (no anchor there) - those
        // lines return nothing for that chunk (anchors.get == null) and the loop goes on, so only anchor rivals matter
        StringBuilder sb = new StringBuilder();
        sb.append("{\"seed\":").append(seed).append(",\"radius\":").append(radius).append(",\"lines\":[");
        boolean first = true;
        List<int[]> badSpans = java.util.Collections.synchronizedList(new ArrayList<>());
        for (var e : edges.values()) {
            HvPlanner.Plan plan = plans.get(e.id());
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"id\":").append(e.id()).append(",\"type\":\"").append(e.type()).append("\",\"a\":[\"").append(e.a().kind()).append("\",")
                    .append(e.a().x()).append(',').append(e.a().z()).append("],\"b\":[\"").append(e.b().kind()).append("\",").append(e.b().x()).append(',').append(e.b().z()).append(']');
            if (plan == null) {
                sb.append(",\"dropped\":\"").append(why.getOrDefault(e.id(), "").replace('"', '\'')).append("\"}");
                continue;
            }
            List<HvPlanner.Segment> segs = segsOf.get(e.id());
            List<Boolean> lost = new ArrayList<>();
            for (int i = 0; i < segs.size(); i++) {
                HvPlanner.Spot a = plan.nodes().get(segs.get(i).anchor());
                lost.add(false);                                     // a chunk starts every segment anchored in it
            }
            List<HvPiece> pieces = HvLineStructure.pieces(plan);
            sb.append(",\"nodes\":[");
            for (int i = 0; i < pieces.size(); i++) {
                var tag = pieces.get(i).createTag(null);
                BlockPos o = BlockPos.of(tag.getLong("Origin"));
                int seg = 0;
                for (int s = 0; s < segs.size(); s++) if (i >= segs.get(s).from() && i <= segs.get(s).to()) seg = s;
                if (i > 0) sb.append(',');
                sb.append("{\"t\":\"").append(tag.getString("Template")).append("\",\"p\":[").append(o.getX()).append(',').append(o.getY()).append(',').append(o.getZ())
                        .append("],\"h\":\"").append(net.minecraft.core.Direction.from3DDataValue(tag.getInt("Heading")).getName()).append("\",\"lost\":").append(lost.get(seg)).append(",\"w\":[");
                long[] links = tag.getLongArray("Links");
                for (int k = 0; k < links.length; k++) {
                    BlockPos q = BlockPos.of(links[k]);
                    if (k > 0) sb.append(',');
                    sb.append('[').append(q.getX()).append(',').append(q.getY()).append(',').append(q.getZ()).append(']');
                }
                sb.append("]}");
            }
            sb.append("]}");
        }
        sb.append("],\"ground\":[");
        // ground clearance of every wire (straight run sampled every 2 blocks with the renderer's sag, span / 20)
        List<long[]> wires = new ArrayList<>();
        boolean fast = p.length > 3 && p[3].trim().equals("fast");               // fast: lines only, no ground check, no map
        for (var e : edges.values()) {
            HvPlanner.Plan plan = plans.get(e.id());
            if (plan == null || fast) continue;
            List<HvPiece> pieces = HvLineStructure.pieces(plan);
            for (int i = 0; i < pieces.size(); i++) {
                long[] links = pieces.get(i).createTag(null).getLongArray("Links");
                for (int k = 0; k + 1 < links.length; k += 2) wires.add(new long[]{e.id(), i, links[k], links[k + 1]});
            }
        }
        wires.parallelStream().forEach(w -> {
            BlockPos a = BlockPos.of(w[2]), b = BlockPos.of(w[3]);
            double ax = a.getX() + 0.5, ay = a.getY() + 0.2, az = a.getZ() + 0.5, bx = b.getX() + 0.5, by = b.getY() + 0.2, bz = b.getZ() + 0.5;
            double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az)), sag = len / 20;
            int n = Math.max(2, (int) Math.ceil(Math.hypot(bx - ax, bz - az) / 2));
            double worst = 0;
            int wx = 0, wz = 0;
            for (int i = 1; i < n; i++) {
                double t = i / (double) n;
                double x = ax + (bx - ax) * t, z = az + (bz - az) * t, y = ay + (by - ay) * t - 4 * sag * t * (1 - t);
                int gy = terrain.surface((int) Math.floor(x), (int) Math.floor(z));
                double depth = gy - y;
                if (depth > worst) { worst = depth; wx = (int) Math.floor(x); wz = (int) Math.floor(z); }
            }
            if (worst > 0) badSpans.add(new int[]{(int) (w[0] & 0x7fffffff), (int) w[1], wx, wz, (int) Math.ceil(worst)});
        });
        // node index -> span (node i-1 to node i): one entry per node with the deepest wire
        Map<String, int[]> perSpan = new HashMap<>();
        Map<Integer, Long> ids = new HashMap<>();
        for (var e : edges.values()) ids.put((int) (e.id() & 0x7fffffff), e.id());
        for (int[] s : badSpans) perSpan.merge(s[0] + ":" + s[1], s, (x, y) -> x[4] >= y[4] ? x : y);
        boolean f2 = true;
        for (int[] s : perSpan.values()) {
            if (!f2) sb.append(',');
            f2 = false;
            sb.append('[').append(ids.get(s[0])).append(',').append(s[1]).append(',').append(s[2]).append(',').append(s[3]).append(',').append(s[4]).append(']');
        }
        sb.append("],\"map\":{\"step\":32,\"cells\":[");
        int step = 32;
        List<int[]> cells = new ArrayList<>();
        for (int x = -radius; x <= radius && !fast; x += step) for (int z = -radius; z <= radius; z += step) cells.add(new int[]{x, z, 0, 0});
        cells.parallelStream().forEach(c -> {
            c[2] = terrain.surface(c[0], c[1]);
            c[3] = terrain.water(c[0], c[1]) ? 1 : 0;
        });
        for (int i = 0; i < cells.size(); i++) {
            int[] c = cells.get(i);
            if (i > 0) sb.append(',');
            sb.append(c[2] * (c[3] == 1 ? -1 : 1));
        }
        sb.append("]}}");
        Files.createDirectories(out.getParent());
        Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
        MDG.LOGGER.info("HV dump: {} lines, {} planned, written to {} in {} s", edges.size(), plans.size(), out, (System.currentTimeMillis() - t0) / 1000);
    }

    private static double segDist(double px, double pz, double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l2));
        return Math.hypot(px - (ax + t * dx), pz - (az + t * dz));
    }
}
