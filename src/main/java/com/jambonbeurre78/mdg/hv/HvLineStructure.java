package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.registry.ModStructures;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Generated HV lines (worldgen/structure/hv_line.json, spread by worldgen/structure_set/hv_line.json): only the big ones,
 * large and extra-large pylons with the wires strung, from a substation yard to another. HvNetwork decides which yards are
 * joined (refinery sites, villages: HvSources), HvPlanner routes each line over the terrain. A line is kilometres long and a
 * structure only reaches 8 chunks round its start, so a line is cut into segments (HvPlanner.segments), each started in the
 * chunk of its anchor pylon: the structure set asks every chunk, and the chunk answers from the cached plan of the lines
 * passing near it. Deterministic for a seed whichever chunk comes first; a world with nothing to join gets no line.
 */
public class HvLineStructure extends Structure {
    public static final MapCodec<HvLineStructure> CODEC = simpleCodec(HvLineStructure::new);

    public HvLineStructure(StructureSettings settings) { super(settings); }

    /** The settings that shape the plans: when one changes, the cached plans of a generator are dropped. */
    private record Cfg(boolean random, double perRegion, double share, double backbone, int maxSpan, int xlSpan, boolean large, boolean xl) {}

    private static final class Gen {
        final Cfg cfg;
        final Map<Long, List<HvNetwork.Edge>> edges = new ConcurrentHashMap<>();
        final Map<Long, Planned> raws = new ConcurrentHashMap<>();
        final Map<Long, Planned> plans = new ConcurrentHashMap<>();
        final Map<Long, Boolean> memo = new ConcurrentHashMap<>();
        /** Ground columns {surface, ocean floor} shared by all the plans of this generator (a pure function of the seed: only speed). */
        final Map<Long, int[]> columns = new ConcurrentHashMap<>();
        /** Work in progress, so that a line is planned once whichever threads ask for it at the same time. */
        final Map<Long, java.util.concurrent.FutureTask<Planned>> rawTasks = new ConcurrentHashMap<>(), planTasks = new ConcurrentHashMap<>();

        Gen(Cfg cfg) { this.cfg = cfg; }
    }

    /** Most columns kept in the shared cache (about 50 MB); past it the cache is emptied, only the speed suffers. */
    private static final int MAX_COLUMNS = 600_000;

    private record Planned(@Nullable HvPlanner.Plan plan, List<HvPlanner.Segment> segments, Map<Long, List<Integer>> anchors, String why) {
        static final Planned NONE = new Planned(null, List.of(), Map.of(), "");

        static Planned none(String why) { return new Planned(null, List.of(), Map.of(), why); }
    }

    private static final Map<ChunkGenerator, Gen> GENS = Collections.synchronizedMap(new WeakHashMap<>());
    /** How far from the straight way between its yards a line may wander (chunks nearer than this ask for its plan). */
    private static final int CORRIDOR = 900;

    private static Gen gen(ChunkGenerator g, Cfg cfg) {
        synchronized (GENS) {
            Gen v = GENS.get(g);
            if (v == null || !v.cfg.equals(cfg)) GENS.put(g, v = new Gen(cfg));
            return v;
        }
    }

    private static HvPlanner.Terrain terrainOf(Gen g, GenerationContext ctx) {
        if (g.columns.size() > MAX_COLUMNS) g.columns.clear();
        return terrainOf(ctx.chunkGenerator(), ctx.heightAccessor(), ctx.randomState(), g.columns);
    }

    /** The ground as the generator will make it (heights of the noise, no chunk needed); every column is worked out once. */
    public static HvPlanner.Terrain terrainOf(ChunkGenerator gen, net.minecraft.world.level.LevelHeightAccessor access, net.minecraft.world.level.levelgen.RandomState rs) {
        return terrainOf(gen, access, rs, new ConcurrentHashMap<>());
    }

    private static HvPlanner.Terrain terrainOf(ChunkGenerator gen, net.minecraft.world.level.LevelHeightAccessor access, net.minecraft.world.level.levelgen.RandomState rs, Map<Long, int[]> columns) {
        return new HvPlanner.Terrain() {
            @Override
            public int surface(int x, int z) {
                return column(x, z)[0];
            }

            private int[] column(int x, int z) {
                return columns.computeIfAbsent(ChunkPos.asLong(x, z), k -> new int[]{gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, access, rs), Integer.MIN_VALUE});
            }

            @Override
            public boolean water(int x, int z) {
                int[] c = column(x, z);
                if (c[0] <= gen.getSeaLevel()) return true;
                // above the sea, the column is dry when its floor is as high as its surface
                if (c[1] == Integer.MIN_VALUE) c[1] = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, access, rs);
                return c[1] != c[0];
            }
        };
    }

    private static List<HvNetwork.Edge> regionEdges(Gen g, GenerationContext ctx, int rx, int rz) {
        return g.edges.computeIfAbsent(ChunkPos.asLong(rx, rz), k -> {
            List<HvNetwork.Edge> all = g.cfg.random() ? HvNetwork.randomEdges(ctx.seed(), rx, rz, g.cfg.perRegion())
                    : HvNetwork.edges(ctx.seed(), rx, rz, new HvSources(ctx, g.memo), g.cfg.backbone());
            List<HvNetwork.Edge> kept = new ArrayList<>();
            for (HvNetwork.Edge e : all)
                if ((e.type() == HvPlanner.Type.XL ? g.cfg.xl() : g.cfg.large()) && (g.cfg.random() || e.a().kind() == HvNetwork.Kind.HUB || e.a().kind() == HvNetwork.Kind.PYLON || (HvNetwork.key(ctx.seed(), (int) e.id(), (int) (e.id() >>> 32)) >>> 11) / (double) (1L << 53) < g.cfg.share())) kept.add(e);
            return kept;
        });
    }

    /** The lines of a region as they would be built (after the config's filters: type, share), for tests. */
    public static List<HvNetwork.Edge> edgesOf(GenerationContext ctx, int rx, int rz) {
        return regionEdges(gen(ctx.chunkGenerator(), cfgNow()), ctx, rx, rz);
    }

    private static double segmentDistance(double px, double pz, double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l2));
        return Math.hypot(px - (ax + t * dx), pz - (az + t * dz));
    }

    /** The line on its own (whatever the other lines do): the route between its yards, cut into segments. */
    private static Planned raw(Gen g, GenerationContext ctx, HvNetwork.Edge e, Cfg cfg) {
        int[] alt = e.a().alternatives();
        if (alt != null)        // a power station's line: built to this substation only when none of the nearer ones gave a way
            for (int k = 0; 2 * k + 1 < alt.length; k++)
                if (own(g, ctx, HvNetwork.earlier(ctx.seed(), e, k)).plan() != null) return Planned.none("the station's line goes to a nearer substation");
        long t0 = System.nanoTime();
        HvPlanner.Plan plan = HvNetwork.plan(e, terrainOf(g, ctx), cfg.maxSpan(), cfg.xlSpan());
        com.jambonbeurre78.mdg.MDG.LOGGER.debug("HV line {} planned in {} ms: {}", e.id(), (System.nanoTime() - t0) / 1_000_000, plan == null ? "dropped: " + HvPlanner.why + " " + e.a().kind() + " " + e.type() + " len " + (int) Math.hypot(e.a().x() - e.b().x(), e.a().z() - e.b().z()) : plan.towers().size() + " pylons");
        if (plan == null) return Planned.none(HvPlanner.why);
        return segmented(e, plan);
    }

    /** A plan cut into its segments (none when it strays out of the corridor its chunks look in). */
    private static Planned segmented(HvNetwork.Edge e, HvPlanner.Plan plan) {
        for (HvPlanner.Spot n : plan.nodes())                               // a plan outside the corridor would never be asked for
            if (segmentDistance(n.x(), n.z(), e.a().x(), e.a().z(), e.b().x(), e.b().z()) > CORRIDOR - 50) return Planned.none("out of the corridor");
        List<HvPlanner.Segment> segs = HvPlanner.segments(plan);
        List<HvPlanner.Spot> nodes = plan.nodes();
        Map<Long, List<Integer>> anchors = new HashMap<>();
        for (int i = 0; i < segs.size(); i++) {
            HvPlanner.Spot a = nodes.get(segs.get(i).anchor());
            anchors.computeIfAbsent(ChunkPos.asLong(a.x() >> 4, a.z() >> 4), k -> new ArrayList<>()).add(i);
        }
        return new Planned(plan, segs, anchors, "");
    }

    /** Rank of a line: the grid's extra-large lines, the other extra-large lines, the large ones. */
    static int rank(HvNetwork.Edge e) {
        return e.type() != HvPlanner.Type.XL ? 2 : e.a().kind() == HvNetwork.Kind.HUB ? 0 : 1;
    }

    /** Which of two lines gives way: the higher rank first (rank()), then by id. */
    public static boolean before(HvNetwork.Edge a, HvNetwork.Edge b) {
        int ra = rank(a), rb = rank(b);
        return ra != rb ? ra < rb : a.id() < b.id();
    }

    private static Planned own(Gen g, GenerationContext ctx, HvNetwork.Edge e) {
        return once(g.rawTasks, g.raws, e.id(), () -> raw(g, ctx, e, g.cfg));
    }

    /** The lines before e whose corridors meet its route's box. */
    private static List<HvNetwork.Edge> before(Gen g, GenerationContext ctx, HvNetwork.Edge e, int[] box) {
        List<HvNetwork.Edge> out = new ArrayList<>();
        int reach = HvNetwork.MAX_LINE + CORRIDOR + 100;
        for (int rx = Math.floorDiv(box[0] - reach, HvNetwork.REGION); rx <= Math.floorDiv(box[2] + reach, HvNetwork.REGION); rx++)
            for (int rz = Math.floorDiv(box[1] - reach, HvNetwork.REGION); rz <= Math.floorDiv(box[3] + reach, HvNetwork.REGION); rz++)
                for (HvNetwork.Edge o : regionEdges(g, ctx, rx, rz)) {
                    if (o.id() == e.id() || !before(o, e)) continue;
                    if (Math.min(o.a().x(), o.b().x()) - CORRIDOR > box[2] + 60 || Math.max(o.a().x(), o.b().x()) + CORRIDOR < box[0] - 60
                            || Math.min(o.a().z(), o.b().z()) - CORRIDOR > box[3] + 60 || Math.max(o.a().z(), o.b().z()) + CORRIDOR < box[1] - 60) continue;
                    out.add(o);
                }
        out.sort(java.util.Comparator.comparingLong(HvNetwork.Edge::id));
        return out;
    }

    @Nullable
    private static String clash(HvPlanner.Plan p, List<HvPlanner.Plan> others) {
        for (HvPlanner.Plan o : others) {
            String why = HvPlanner.conflict(o, p);
            if (why != null) return why;
        }
        return null;
    }

    private static int[] wide(HvPlanner.Plan p, HvNetwork.Edge e) {
        int[] b = HvPlanner.box(p.nodes());
        return new int[]{Math.min(b[0], Math.min(e.a().x(), e.b().x()) - CORRIDOR), Math.min(b[1], Math.min(e.a().z(), e.b().z()) - CORRIDOR),
                Math.max(b[2], Math.max(e.a().x(), e.b().x()) + CORRIDOR), Math.max(b[3], Math.max(e.a().z(), e.b().z()) + CORRIDOR)};
    }

    /**
     * The line as it is built, the lines before it (before()) being built first: its own route when it meets none of them
     * (HvPlanner.conflict: crossing, a pylon against one, alongside), else a way round them (HvPlanner.avoiding: never across,
     * never alongside), else, across a line of its own kind, a tap on that line's pylon (HvPlanner.junction), else (last
     * resort) nothing. Memoised and a pure function of the seed, so the same whichever chunk asks first.
     */
    private static Planned planned(Gen g, GenerationContext ctx, HvNetwork.Edge e) {
        return once(g.planTasks, g.plans, e.id(), () -> plannedNow(g, ctx, e));
    }

    /** The value of a key worked out once: a thread that finds it being worked out by another waits for it (no duplicate work). */
    private static Planned once(Map<Long, java.util.concurrent.FutureTask<Planned>> tasks, Map<Long, Planned> done, long id, java.util.concurrent.Callable<Planned> work) {
        Planned v = done.get(id);
        if (v != null) return v;
        var task = new java.util.concurrent.FutureTask<>(work);
        var running = tasks.putIfAbsent(id, task);
        if (running == null) {
            task.run();
            running = task;
        }
        try {
            v = running.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        } catch (java.util.concurrent.ExecutionException ex) {
            tasks.remove(id, running);
            if (ex.getCause() instanceof RuntimeException r) throw r;
            throw new IllegalStateException(ex.getCause());
        }
        done.putIfAbsent(id, v);
        return v;
    }

    private static Planned plannedNow(Gen g, GenerationContext ctx, HvNetwork.Edge e) {
        Planned v;
        Planned own = own(g, ctx, e);
        if (own.plan() == null) v = own;
        else {
            List<HvPlanner.Plan> others = near(g, ctx, e, own.plan());
            String why = clash(own.plan(), others);
            if (why == null) v = own;
            else {
                HvPlanner.Terrain t = terrainOf(g, ctx);
                int span = e.type() == HvPlanner.Type.XL ? g.cfg.xlSpan() : g.cfg.maxSpan();
                HvPlanner.Plan r = HvNetwork.plan(e, t, g.cfg.maxSpan(), g.cfg.xlSpan(), others);
                Planned p = r == null ? Planned.NONE : segmented(e, r);
                if (p.plan() == null || clash(p.plan(), others) != null) {
                    HvPlanner.Plan j = HvPlanner.junction(own.plan(), others, t, span);
                    p = j == null ? Planned.NONE : segmented(e, j);
                }
                v = p.plan() != null && clash(p.plan(), others) == null && clash(p.plan(), near(g, ctx, e, p.plan())) == null ? p : Planned.none(why);
            }
        }
        return v;
    }

    /**
     * The built lines before e that come near the route p (their own routes within REACH of it): only these are worked out,
     * so the chain of lines that wait for each other follows the lines that really meet, not every line of the map.
     */
    private static List<HvPlanner.Plan> near(Gen g, GenerationContext ctx, HvNetwork.Edge e, HvPlanner.Plan p) {
        List<HvPlanner.Plan> out = new ArrayList<>();
        List<HvNetwork.Edge> cands = before(g, ctx, e, wide(p, e));
        if (cands.size() > 1) cands.parallelStream().forEach(o -> own(g, ctx, o));         // routes side by side, each a pure function of the seed
        for (HvNetwork.Edge o : cands) {
            Planned own = own(g, ctx, o);
            if (own.plan() == null || !HvPlanner.near(own.plan(), p, REACH)) continue;
            Planned b = planned(g, ctx, o);
            if (b.plan() != null) out.add(b.plan());
        }
        return out;
    }

    /** How near another line's own route must come for it to count (a way round keeps KEEP, a conflict reaches PARALLEL_GAP). */
    private static final int REACH = HvPlanner.KEEP + 100;

    private static Cfg cfgNow() {
        return new Cfg(Config.HV_WORLDGEN_RANDOM.get(), Config.HV_WORLDGEN_LINES.get(), Config.HV_WORLDGEN_SHARE.get(), Config.HV_WORLDGEN_BACKBONE.get(),
                Config.HV_MAX_SPAN.get(), Config.HV_MAX_SPAN_XL.get(), Config.HV_WORLDGEN_LARGE.get(), Config.HV_WORLDGEN_XL.get());
    }

    /** Debug (HvDump): every line near the square of `radius` round 0,0 as it would be built: {edge, plan or null, why}. */
    static List<Object[]> lines(GenerationContext ctx, int radius) {
        Cfg cfg;
        try {
            cfg = cfgNow();
        } catch (IllegalStateException e) {
            cfg = new Cfg(false, 2.0, 1.0, 0.7, 48, 80, true, true);
        }
        Gen g = gen(ctx.chunkGenerator(), cfg);
        List<Object[]> out = new ArrayList<>();
        Map<Long, HvNetwork.Edge> seen = new java.util.LinkedHashMap<>();
        int r0 = Math.floorDiv(-radius, HvNetwork.REGION) - 2, r1 = Math.floorDiv(radius, HvNetwork.REGION) + 2;
        for (int rx = r0; rx <= r1; rx++) for (int rz = r0; rz <= r1; rz++)
            for (HvNetwork.Edge e : regionEdges(g, ctx, rx, rz)) {
                if (Math.max(e.a().x(), e.b().x()) + CORRIDOR < -radius || Math.min(e.a().x(), e.b().x()) - CORRIDOR > radius
                        || Math.max(e.a().z(), e.b().z()) + CORRIDOR < -radius || Math.min(e.a().z(), e.b().z()) - CORRIDOR > radius) continue;
                seen.put(e.id(), e);
            }
        seen.values().parallelStream().forEach(e -> own(g, ctx, e));
        for (HvNetwork.Edge e : seen.values()) {
            Planned p = planned(g, ctx, e);
            out.add(new Object[]{e, p.plan(), p.why()});
        }
        return out;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        Cfg cfg;
        try {
            if (!Config.HV_WORLDGEN.get()) return Optional.empty();
            cfg = cfgNow();
        } catch (IllegalStateException e) {
            return Optional.empty();           // config not loaded (a world being checked before the server runs)
        }
        Gen g = gen(ctx.chunkGenerator(), cfg);
        ChunkPos cp = ctx.chunkPos();
        int mx = cp.getMiddleBlockX(), mz = cp.getMiddleBlockZ();
        int rx = Math.floorDiv(mx, HvNetwork.REGION), rz = Math.floorDiv(mz, HvNetwork.REGION);
        // every segment anchored in this chunk, of every line (a chunk starts one structure: it holds them all)
        List<HvPiece> pieces = new ArrayList<>();
        BlockPos at = null;
        // the own routes of the lines that may reach this chunk, worked out side by side (each is a pure function of the seed)
        List<HvNetwork.Edge> reach = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            for (HvNetwork.Edge e : regionEdges(g, ctx, rx + dx, rz + dz))
                if (segmentDistance(mx, mz, e.a().x(), e.a().z(), e.b().x(), e.b().z()) <= CORRIDOR) reach.add(e);
        if (reach.size() > 1) reach.parallelStream().forEach(e -> own(g, ctx, e));
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            for (HvNetwork.Edge e : regionEdges(g, ctx, rx + dx, rz + dz)) {
                if (segmentDistance(mx, mz, e.a().x(), e.a().z(), e.b().x(), e.b().z()) > CORRIDOR) continue;
                Planned p = planned(g, ctx, e);
                if (p.plan() == null) continue;
                List<Integer> sis = p.anchors().get(cp.toLong());
                if (sis == null) continue;
                for (int si : sis) {
                    HvPlanner.Segment seg = p.segments().get(si);
                    HvPlanner.Spot a = p.plan().nodes().get(seg.anchor());
                    if (at == null) at = new BlockPos(a.x(), a.y(), a.z());
                    pieces.addAll(pieces(p.plan(), seg.from(), seg.to()));
                }
            }
        }
        if (at == null) return Optional.empty();
        return Optional.of(new GenerationStub(at, builder -> {
            for (HvPiece piece : pieces) builder.addPiece(piece);
        }));
    }

    /** All the pieces of a plan: one per pylon (with the wires to the one before it) and one per yard. */
    public static List<HvPiece> pieces(HvPlanner.Plan plan) {
        return pieces(plan, 0, plan.nodes().size() - 1);
    }

    /**
     * The pieces of the nodes from..to of a plan (yard at the start, pylons, yard at the end). Each pylon carries the wires
     * to the pylon before it, even when that one belongs to another segment; a yard carries the wires to the pylon next to it.
     */
    public static List<HvPiece> pieces(HvPlanner.Plan plan, int from, int to) {
        List<HvPiece> out = new ArrayList<>();
        HvTemplate down = HvTemplate.builtin(HvTemplate.STEP_DOWN);
        List<HvPlanner.Spot> nodes = plan.nodes();
        int firstTower = plan.yardStart() != null ? 1 : 0, lastTower = firstTower + plan.towers().size() - 1;
        int width = (plan.type() == HvPlanner.Type.XL ? 13 : 12) + 3;
        for (int i = from; i <= to; i++) {
            HvPlanner.Spot s = nodes.get(i);
            BlockPos origin = pos(s);
            List<BlockPos> links = new ArrayList<>();
            List<HvPiece.Cut> cuts = new ArrayList<>();
            // the halves of the spans next to this node: their corridor is cleared by this piece
            if (i > 0) cuts.add(new HvPiece.Cut(pos(nodes.get(i - 1)), wireY(plan, i - 1, firstTower, lastTower), origin, wireY(plan, i, firstTower, lastTower), true, width));
            if (i + 1 < nodes.size()) cuts.add(new HvPiece.Cut(origin, wireY(plan, i, firstTower, lastTower), pos(nodes.get(i + 1)), wireY(plan, i + 1, firstTower, lastTower), false, width));
            if (i < firstTower && plan.startPylon() != null) {
                continue;                                                      // a power station's own pylon: placed by the station
            } else if (i < firstTower) {                                       // yard at the start, facing the first pylon
                HvPlanner.Spot t0 = nodes.get(firstTower);
                Direction h = axis(s, t0);
                int dx = t0.x() - s.x(), dz = t0.z() - s.z();                   // both ends ordered across the span itself
                List<BlockPos> bush = HvLine.across(HvLine.bushingsAcross(down, origin, h.getOpposite()), dx, dz);
                List<BlockPos> mine = HvLine.connectorsAcross(tower(plan, 0), pos(t0), HvTemplate.turn(plan.facing().get(0)), dx, dz);
                for (int k = 0; k < Math.min(bush.size(), mine.size()); k++) {
                    links.add(bush.get(k));
                    links.add(mine.get(k));
                }
                out.add(new HvPiece(down, HvTemplate.STEP_DOWN, origin, h.getOpposite(), true, links, cuts));
            } else if (i > lastTower && plan.end() != null) {
                continue;                                                      // the other line's pylon this one ends on
            } else if (i > lastTower) {                                        // yard at the end
                HvPlanner.Spot t1 = nodes.get(lastTower);
                Direction h = axis(t1, s);
                int ti = lastTower - firstTower;
                int dx = s.x() - t1.x(), dz = s.z() - t1.z();
                List<BlockPos> bush = HvLine.across(HvLine.bushingsAcross(down, origin, h), dx, dz);
                List<BlockPos> prev = HvLine.connectorsAcross(tower(plan, ti), pos(t1), HvTemplate.turn(plan.facing().get(ti)), dx, dz);
                for (int k = 0; k < Math.min(bush.size(), prev.size()); k++) {
                    links.add(bush.get(k));
                    links.add(prev.get(k));
                }
                out.add(new HvPiece(down, HvTemplate.STEP_DOWN, origin, h, true, links, cuts));
            } else {
                int ti = i - firstTower;
                Direction f = plan.facing().get(ti);
                if (i == firstTower && plan.startPylon() != null) {           // first span from the station's pylon (turned its own way)
                    HvPlanner.Spot p = nodes.get(0);
                    Direction h = axis(p, s);
                    List<BlockPos> prev = stationConnectors(tower(plan, ti), pos(p), plan.startPylon(), s.x() - p.x(), s.z() - p.z());
                    List<BlockPos> mine = HvLine.connectorsAcross(tower(plan, ti), origin, HvTemplate.turn(f), s.x() - p.x(), s.z() - p.z());
                    for (int k = 0; k < Math.min(prev.size(), mine.size()); k++) {
                        links.add(prev.get(k));
                        links.add(mine.get(k));
                    }
                }
                if (i > firstTower) {
                    HvPlanner.Spot p = nodes.get(i - 1);
                    Direction h = axis(p, s);
                    int dx = s.x() - p.x(), dz = s.z() - p.z();
                    List<BlockPos> prev = HvLine.connectorsAcross(tower(plan, ti - 1), pos(p), HvTemplate.turn(plan.facing().get(ti - 1)), dx, dz);
                    List<BlockPos> mine = HvLine.connectorsAcross(tower(plan, ti), origin, HvTemplate.turn(f), dx, dz);
                    for (int k = 0; k < Math.min(prev.size(), mine.size()); k++) {
                        links.add(prev.get(k));
                        links.add(mine.get(k));
                    }
                }
                if (i == lastTower && plan.end() != null) {                   // the last span, to the pylon of the line it taps
                    HvPlanner.Junction jn = plan.end();
                    int dx = jn.at().x() - s.x(), dz = jn.at().z() - s.z();
                    List<BlockPos> mine = HvLine.connectorsAcross(tower(plan, ti), origin, HvTemplate.turn(f), dx, dz);
                    List<BlockPos> theirs = HvLine.connectorsAcross(HvTemplate.builtin(jn.template()), pos(jn.at()), HvTemplate.turn(jn.facing()), dx, dz);
                    for (int k = 0; k < Math.min(mine.size(), theirs.size()); k++) {
                        links.add(mine.get(k));
                        links.add(theirs.get(k));
                    }
                }
                out.add(new HvPiece(tower(plan, ti), plan.template(ti), origin, f, false, links, cuts));
            }
        }
        return out;
    }

    /** A station pylon's connectors (turned `own`), in the order across the line's heading `h` (earth wires last). */
    public static List<BlockPos> stationConnectors(HvTemplate t, BlockPos origin, Direction own, Direction h) {
        return HvLine.connectorsAcross(HvTemplate.builtin(t.name.endsWith("_corner") ? t.name.substring(0, t.name.length() - 7) : t.name), origin, HvTemplate.turn(own), h);
    }

    /** As above, ordered across the true way (dx, dz) of the span from the station's pylon to the first one. */
    public static List<BlockPos> stationConnectors(HvTemplate t, BlockPos origin, Direction own, int dx, int dz) {
        return HvLine.connectorsAcross(HvTemplate.builtin(t.name.endsWith("_corner") ? t.name.substring(0, t.name.length() - 7) : t.name), origin, HvTemplate.turn(own), dx, dz);
    }

    private static BlockPos pos(HvPlanner.Spot s) { return new BlockPos(s.x(), s.y(), s.z()); }

    private static HvTemplate tower(HvPlanner.Plan plan, int i) { return HvTemplate.builtin(plan.template(i)); }

    /** The way from one node to the next, on the nearest axis. */
    private static Direction axis(HvPlanner.Spot a, HvPlanner.Spot b) {
        int dx = b.x() - a.x(), dz = b.z() - a.z();
        return Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Direction.EAST : Direction.WEST) : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
    }

    private static int wireY(HvPlanner.Plan plan, int node, int firstTower, int lastTower) {
        if (node > lastTower && plan.end() != null) return HvPlanner.WIRE_Y;
        return node < firstTower || node > lastTower ? HvPlanner.YARD_WIRE_Y : HvPlanner.WIRE_Y;
    }

    /**
     * The generation, now, on the loaded world: a line of `length` blocks from a yard behind `at` to a yard ahead of it
     * (to the `facing` side), same plan, same pieces, written through the same postProcess. Returns the number of pylons,
     * 0 when no line fits there.
     */
    public static int generateNow(net.minecraft.server.level.ServerLevel level, BlockPos at, net.minecraft.util.RandomSource rnd, Direction facing, int length, boolean xl) {
        HvPlanner.Terrain terrain = new HvPlanner.Terrain() {
            @Override
            public int surface(int x, int z) { return level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); }

            @Override
            public boolean water(int x, int z) {
                return level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) != level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            }
        };
        HvPlanner.Plan plan = null;
        for (int tries = 0; tries < 6 && plan == null; tries++) {
            int side = (tries + 1) / 2 * 24 * (tries % 2 == 0 ? 1 : -1);
            int ax = at.getX() - facing.getStepX() * length / 2 + facing.getStepZ() * side, az = at.getZ() - facing.getStepZ() * length / 2 - facing.getStepX() * side;
            int bx = ax + facing.getStepX() * length, bz = az + facing.getStepZ() * length;
            var e = new HvNetwork.Edge(rnd.nextLong(), xl ? HvPlanner.Type.XL : HvPlanner.Type.LARGE,
                    new HvNetwork.End(HvNetwork.Kind.POINT, ax, az, 0, 0), new HvNetwork.End(HvNetwork.Kind.POINT, bx, bz, 0, 0));
            plan = HvNetwork.plan(e, terrain, Config.HV_MAX_SPAN.get(), Config.HV_MAX_SPAN_XL.get());
        }
        if (plan == null) return 0;
        for (HvPiece p : pieces(plan)) {
            var box = p.getBoundingBox();
            p.postProcess(level, null, null, rnd, box, new ChunkPos(BlockPos.containing(box.getCenter().getX(), 0, box.getCenter().getZ())), BlockPos.ZERO);
        }
        return plan.towers().size();
    }

    @Override
    public StructureType<?> type() { return ModStructures.HV_LINE_TYPE.get(); }
}
