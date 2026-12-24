package com.jambonbeurre78.mdg.hillplant;

import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * What a placed station lays over the real ground between its units (worked out once from the layout and the natural terrain,
 * the same for every chunk; cached): the access road, climbing the flank along the contours with switchbacks where the
 * ground is steep (A* on the slope, its grade costly); the pipes and cables of every link of the design (HillPlantData.Link),
 * leaving a port inside its unit at the port's height, then running over the slope on short supports following the ground
 * (higher over the road), never touching another network; the lamp posts along the road.
 */
public final class HillPlantRoutes {
    /** A pipe / cable cell: its network (index in links) and whether it carries a support under it. */
    public record Cell(int net, boolean support) {}

    /** Pipe / cable cells by world position (long), the port cells each network joins (pipe cell -> port direction). */
    public final Map<Long, Cell> pipes = new HashMap<>();
    public final Map<Long, List<Direction>> ports = new HashMap<>();
    /** Road columns (x, z as BlockPos longs at y 0): 1 centre, 2 verge. */
    public final Map<Long, Integer> road = new LinkedHashMap<>();
    /** Lamp posts: world column at y 0 and the direction the lamp looks. */
    public final Map<Long, Direction> lamps = new LinkedHashMap<>();
    /** Every block the units hold (world), for the tests and the purge. */
    final Set<Long> occupied;

    private static final Map<String, HillPlantRoutes> CACHE = java.util.Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, HillPlantRoutes> e) { return size() > 16; }
    });

    public static HillPlantRoutes of(HillPlantLayout l, HillPlantStructure.Terrain natural) {
        HillPlantRoutes r = CACHE.get(l.key());
        if (r != null) return r;
        synchronized (HillPlantRoutes.class) {
            r = CACHE.get(l.key());
            if (r == null) {
                r = new HillPlantRoutes(l, natural);
                CACHE.put(l.key(), r);
            }
            return r;
        }
    }

    /** Cached routes of a layout, or null when not worked out yet. */
    public static HillPlantRoutes cached(HillPlantLayout l) { return CACHE.get(l.key()); }

    private final HillPlantLayout l;
    private final int x0, z0, w, d;
    private final int[] surf;           // final ground (natural, cut where a unit cuts into the slope), interpolated on a grid
    private final int[] unitAt;         // unit whose box (grown by 1) holds the column, -1 none
    private final Set<Long> takenIn = new HashSet<>();
    private final Map<Long, Integer> reserved = new HashMap<>();
    private static final int G = 4;

    private HillPlantRoutes(HillPlantLayout l, HillPlantStructure.Terrain natural) {
        this.l = l;
        HillPlantData data = HillPlantData.get();
        int[] b = l.bounds(HillPlantLayout.MARGIN);
        x0 = b[0];
        z0 = b[1];
        w = b[2] - b[0] + 1;
        d = b[3] - b[1] + 1;
        // the natural ground on a coarse grid (the terrain scan), bilinear between
        int gw = w / G + 2, gd = d / G + 2;
        int[] grid = new int[gw * gd];
        for (int i = 0; i < gw; i++) for (int k = 0; k < gd; k++) grid[i + k * gw] = natural.top(x0 + i * G, z0 + k * G);
        surf = new int[w * d];
        unitAt = new int[w * d];
        java.util.Arrays.fill(unitAt, -1);
        for (int u = 0; u < l.units(); u++) {
            int[] ub = l.box(u, 1);
            for (int x = ub[0]; x <= ub[2]; x++) for (int z = ub[1]; z <= ub[3]; z++) if (in(x, z)) unitAt[i(x, z)] = u;
        }
        for (int x = 0; x < w; x++)
            for (int z = 0; z < d; z++) {
                int gi = x / G, gk = z / G;
                double fx = (x % G) / (double) G, fz = (z % G) / (double) G;
                double v = grid[gi + gk * gw] * (1 - fx) * (1 - fz) + grid[gi + 1 + gk * gw] * fx * (1 - fz) + grid[gi + (gk + 1) * gw] * (1 - fx) * fz + grid[gi + 1 + (gk + 1) * gw] * fx * fz;
                surf[x + z * w] = HillPlantGround.finalTop(l, x0 + x, z0 + z, (int) Math.round(v));
            }
        occupied = HillPlantGround.occupied(l);
        Set<Long> machines = HillPlantGround.machineCells(l);
        List<int[]> roadPath = road(data);
        for (int[] c : roadPath) {
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    int x = c[0] + dx, z = c[1] + dz;
                    if (!in(x, z) || unitAt[i(x, z)] >= 0) continue;
                    long k = BlockPos.asLong(x, 0, z);
                    road.merge(k, dx == 0 && dz == 0 ? 1 : 2, Math::min);
                }
        }
        // lamps every 18 cells of the road, on its downhill verge
        for (int n = 9; n < roadPath.size(); n += 18) {
            int[] c = roadPath.get(n), p = roadPath.get(n - 1);
            int ax = c[0] - p[0], az = c[1] - p[1];
            for (int side = -1; side <= 1; side += 2) {
                int x = c[0] - az * 2 * side, z = c[1] + ax * 2 * side;
                if (!in(x, z) || unitAt[i(x, z)] >= 0 || road.containsKey(BlockPos.asLong(x, 0, z))) continue;
                Direction look = Direction.getNearest(az * side, 0, -ax * side);
                lamps.put(BlockPos.asLong(x, 0, z), look.getAxis().isHorizontal() ? look : Direction.NORTH);
                break;
            }
        }
        // the pipes and cables: every port's way out reserved first (its pipe cell and the next one out), so that a network laid
        // earlier never walls in another one's port
        for (int n = 0; n < data.links.size(); n++)
            for (HillPlantData.End e : data.links.get(n).ends()) {
                BlockPos front = endCell(e).relative(l.dir(e.face()));
                reserved.put(front.asLong(), n);
                reserved.putIfAbsent(front.relative(l.dir(e.face())).asLong(), n);
            }
        Set<Long> taken2d = new HashSet<>();
        for (int n = 0; n < data.links.size(); n++) route(n, data.links.get(n), machines, taken2d);
    }

    private boolean in(int x, int z) { return x >= x0 && z >= z0 && x < x0 + w && z < z0 + d; }

    private int i(int x, int z) { return (x - x0) + (z - z0) * w; }

    /** Final ground top at a column (on the routing grid; natural outside it). */
    public int surface(int x, int z) { return in(x, z) ? surf[i(x, z)] : Integer.MIN_VALUE; }

    // ------------------------------------------------------------------ road

    /** The door of a unit: the middle of its downhill side (design +z), 3 blocks out. */
    private int[] door(int u) {
        int[] b = HillPlantData.get().units.get(u).box();
        BlockPos p = l.world((b[0] + b[2]) / 2 + l.shiftX(u), 0, b[3] + 3 + l.shiftZ(u));
        return new int[]{p.getX(), p.getZ()};
    }

    private List<int[]> road(HillPlantData data) {
        List<int[]> out = new ArrayList<>();
        for (int u = 1; u < l.units(); u++) {
            List<int[]> seg = astar(door(u - 1), door(u), true, null, -1);
            if (seg == null) continue;
            if (!out.isEmpty()) seg.remove(0);
            out.addAll(seg);
        }
        return out;
    }

    /**
     * 2D A* over the routing area: outside the units (and, for a pipe, inside unit `own` / the units its target lies in);
     * the road pays for its grade (switchbacks), a pipe a little for climbing. Null when there is no way.
     */
    private List<int[]> astar(int[] from, int[] to, boolean isRoad, Set<Long> blocked, int netIdx) {
        if (!in(from[0], from[1]) || !in(to[0], to[1])) return null;
        int start = i(from[0], from[1]), goal = i(to[0], to[1]);
        double[] g = new double[w * d];
        java.util.Arrays.fill(g, Double.MAX_VALUE);
        int[] came = new int[w * d];
        java.util.Arrays.fill(came, -1);
        PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        g[start] = 0;
        open.add(new double[]{0, start});
        int[][] steps = isRoad ? new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}} : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int visited = 0;
        while (!open.isEmpty() && visited < 400_000) {
            double[] top = open.poll();
            int c = (int) top[1];
            visited++;
            if (c == goal) break;
            int cx = c % w + x0, cz = c / w + z0;
            if (top[0] > g[c] + Math.abs(cx - to[0]) + Math.abs(cz - to[1]) + 1e-6) continue;
            for (int[] s : steps) {
                int nx = cx + s[0], nz = cz + s[1];
                if (!in(nx, nz)) continue;
                int n = i(nx, nz);
                if (n != goal && unitAt[n] >= 0) continue;
                if (blocked != null && n != goal && blocked.contains(BlockPos.asLong(nx, 0, nz))) continue;
                double run = s[0] != 0 && s[1] != 0 ? 1.414 : 1;
                int dy = Math.abs(surf[n] - surf[c]);
                double cost;
                if (isRoad) {
                    double grade = dy / run;
                    cost = run * (1 + (grade <= 0.34 ? 0 : grade <= 1.01 ? 12 * grade : 400));
                } else {
                    cost = run * (1 + 0.3 * dy) + (road.containsKey(BlockPos.asLong(nx, 0, nz)) ? 2 : 0);
                }
                double ng = g[c] + cost;
                if (ng < g[n]) {
                    g[n] = ng;
                    came[n] = c;
                    open.add(new double[]{ng + Math.abs(nx - to[0]) + Math.abs(nz - to[1]), n});
                }
            }
        }
        if (came[goal] < 0 && goal != start) return null;
        List<int[]> path = new ArrayList<>();
        for (int c = goal; c != -1; c = came[c]) path.add(0, new int[]{c % w + x0, c / w + z0});
        return path;
    }

    // ------------------------------------------------------------------ pipes and cables

    /** The world cell of a link end and the cell in front of its port. */
    private BlockPos endCell(HillPlantData.End e) { return l.world(e.unit(), e.x(), e.y(), e.z()); }

    private void route(int n, HillPlantData.Link link, Set<Long> machines, Set<Long> taken2d) {
        Map<Long, Integer> tree = new LinkedHashMap<>();         // 2D column -> y of this net's cell there (the last)
        Set<Long> cells = new HashSet<>();
        for (int k = 0; k < link.ends().size(); k++) {
            HillPlantData.End e = link.ends().get(k);
            BlockPos port = endCell(e);
            Direction face = l.dir(e.face());
            BlockPos front = port.relative(face);
            ports.computeIfAbsent(front.asLong(), q -> new ArrayList<>()).add(face.getOpposite());
            if (k == 0) {
                add(n, cells, tree, front, false);
                continue;
            }
            // from this end's front cell to the nearest cell of the tree: Dijkstra in 2D, each step's height from where it is
            List<BlockPos> path = branch(n, e.unit(), front, tree, cells, machines, taken2d);
            if (path == null) {
                com.jambonbeurre78.mdg.MDG.LOGGER.warn("hill plant: no route for {} end {}", link.net(), k);
                continue;
            }
            for (BlockPos p : path) add(n, cells, tree, p, false);
        }
        // supports: every third cell running over open ground more than a block above it
        int count = 0;
        for (long k : cells) {
            BlockPos p = BlockPos.of(k);
            if (!in(p.getX(), p.getZ()) || unitAt[i(p.getX(), p.getZ())] >= 0) continue;
            if (p.getY() - surf[i(p.getX(), p.getZ())] >= 2 && Math.floorMod(p.getX() + p.getZ(), 3) == 0 && !cells.contains(p.below().asLong())) {
                pipes.put(k, new Cell(n, true));
                count++;
            }
        }
        // what the next networks keep away from: over open ground the columns (and those beside them); inside a unit the cells
        // and those touching them (networks there run at their ports' heights, one above the other)
        for (long k : cells) {
            BlockPos p = BlockPos.of(k);
            boolean inside = in(p.getX(), p.getZ()) && unitAt[i(p.getX(), p.getZ())] >= 0;
            if (inside) {
                takenIn.add(k);
                for (Direction dd : Direction.values()) takenIn.add(p.relative(dd).asLong());
                continue;
            }
            taken2d.add(BlockPos.asLong(p.getX(), 0, p.getZ()));
            for (Direction dd : Direction.Plane.HORIZONTAL) taken2d.add(BlockPos.asLong(p.getX() + dd.getStepX(), 0, p.getZ() + dd.getStepZ()));
        }
    }

    private void add(int n, Set<Long> cells, Map<Long, Integer> tree, BlockPos p, boolean support) {
        cells.add(p.asLong());
        pipes.putIfAbsent(p.asLong(), new Cell(n, support));
        tree.put(BlockPos.asLong(p.getX(), 0, p.getZ()), p.getY());
    }

    /** Height of a pipe over open ground at a column: on low supports, higher over the road. */
    private int runY(int x, int z) {
        int s = surf[i(x, z)];
        return s + (road.containsKey(BlockPos.asLong(x, 0, z)) ? 4 : 2);
    }

    /**
     * The cells of a branch from `front` to this network's cells (`mine`): a 3D Dijkstra. Inside a unit (its box grown by one)
     * the pipe goes anywhere between the unit's basement and its roofs, round its machines and HV, through its building
     * blocks at a cost, up and down freely; over open ground it runs at runY (low supports following the ground), the step
     * between two columns, or from a unit's height down to the ground, a vertical run in the new column (clear of the
     * machines). Never through another network's cells or beside them.
     */
    private List<BlockPos> branch(int n, int own, BlockPos front, Map<Long, Integer> tree, Set<Long> mine, Set<Long> machines, Set<Long> taken2d) {
        if (!in(front.getX(), front.getZ())) return null;
        Map<Long, Double> g = new HashMap<>();
        Map<Long, Long> came = new HashMap<>();
        PriorityQueue<Object[]> open = new PriorityQueue<>((x, y) -> Double.compare((double) x[0], (double) y[0]));
        long start = front.asLong();
        g.put(start, 0.0);
        open.add(new Object[]{0.0, start});
        long goal = Long.MIN_VALUE;
        int visited = 0;
        while (!open.isEmpty() && visited < 900_000) {
            Object[] top = open.poll();
            long c = (long) top[1];
            double gc = (double) top[0];
            if (gc > g.getOrDefault(c, Double.MAX_VALUE)) continue;
            visited++;
            if (c != start && mine.contains(c)) { goal = c; break; }
            int cx = BlockPos.getX(c), cy = BlockPos.getY(c), cz = BlockPos.getZ(c);
            boolean cin = unitAt[i(cx, cz)] >= 0;
            for (Direction dd : Direction.values()) {
                int nx = cx + dd.getStepX(), nz = cz + dd.getStepZ(), ny;
                if (!in(nx, nz)) continue;
                int nn = i(nx, nz);
                boolean nin = unitAt[nn] >= 0;
                double cost;
                if (dd.getAxis().isVertical()) {
                    if (!cin) continue;                                   // only inside a unit (outside: the vertical runs below)
                    ny = cy + dd.getStepY();
                    int f = l.floor(unitAt[nn]);
                    if (ny < f - 12 || ny > f + 48) continue;
                    cost = 1.5;
                } else if (nin) {
                    ny = cy;                                              // into / within a unit: at the same height
                    int f = l.floor(unitAt[nn]);
                    if (ny < f - 12 || ny > f + 48) continue;
                    cost = 1;
                } else {
                    ny = runY(nx, nz);
                    cost = 1 + 0.3 * Math.abs(surf[nn] - surf[i(cx, cz)]) + (cy != ny ? 2 : 0);
                }
                long cell = BlockPos.asLong(nx, ny, nz);
                boolean target = mine.contains(cell);
                if (machines.contains(cell)) continue;
                if (!target) {
                    if (nin ? takenIn.contains(cell) : taken2d.contains(BlockPos.asLong(nx, 0, nz))) continue;
                    Integer r = reserved.get(cell);
                    if (r != null && r != n) continue;                        // another network's way out of its port
                    if (nin && occupied.contains(cell)) cost += 8;            // through a wall / floor of the building
                }
                if (!nin && cy != ny) {
                    // the vertical run in the new column: clear of the machines
                    boolean clear = true;
                    for (int yy = Math.min(cy, ny); yy <= Math.max(cy, ny) && clear; yy++)
                        if (machines.contains(BlockPos.asLong(nx, yy, nz))) clear = false;
                    if (!clear) continue;
                }
                double ng = gc + cost;
                if (ng < g.getOrDefault(cell, Double.MAX_VALUE)) {
                    g.put(cell, ng);
                    came.put(cell, c);
                    open.add(new Object[]{ng, cell});
                }
            }
        }
        if (goal == Long.MIN_VALUE) return null;
        List<BlockPos> rev = new ArrayList<>();
        for (Long c = goal; c != null; c = came.get(c)) rev.add(BlockPos.of(c));
        java.util.Collections.reverse(rev);
        List<BlockPos> out = new ArrayList<>();
        BlockPos prev = null;
        for (BlockPos p : rev) {
            // a step to another height over open ground: the vertical run in the new column
            if (prev != null && prev.getY() != p.getY() && (prev.getX() != p.getX() || prev.getZ() != p.getZ()))
                for (int yy = Math.min(prev.getY(), p.getY()); yy <= Math.max(prev.getY(), p.getY()); yy++) out.add(new BlockPos(p.getX(), yy, p.getZ()));
            out.add(p);
            prev = p;
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers for the piece

    /** The block of a network. */
    public static String block(int net) { return HillPlantData.get().links.get(net).block(); }

    /** Machine type of a unit's machine index (data.machines). */
    static MachineType type(int machine) { return MachineType.byId(HillPlantData.get().machines.get(machine).id()); }

    /** World origin and facing of a machine of the design in its unit. */
    static BlockPos machineOrigin(HillPlantLayout l, int u, int machine) {
        HillPlantData.Machine m = HillPlantData.get().machines.get(machine);
        return l.world(u, m.x(), m.pad().y() + m.y(), m.z());
    }

    static Direction machineFacing(HillPlantLayout l, int machine) { return l.dir(HillPlantData.get().machines.get(machine).facing()); }

    static Set<Long> cellsOf(MachineType t, BlockPos origin, Direction facing) {
        Set<Long> out = new HashSet<>();
        for (MachineData.Cell c : MachineData.get(t).cells) out.add(Multiblock.toWorld(origin, facing, c.local()).asLong());
        return out;
    }
}
