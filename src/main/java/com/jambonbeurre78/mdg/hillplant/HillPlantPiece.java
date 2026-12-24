package com.jambonbeurre78.mdg.hillplant;

import com.jambonbeurre78.mdg.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The whole hillside power station, written chunk by chunk, built into its mountainside (HillPlantLayout from
 * HillPlantSolver): the slope cut back behind every unit (HillPlantGround.cut), the basement carved, the units' buildings,
 * machines (formed) and switchyard, their foundations down to the ground on the downhill side, then what runs between them
 * over the real ground (HillPlantRoutes: pipes and cables on supports, the access road, its lamps), the flue up the chimney
 * (HillPlantFlue), the station's stock and roles (HillPlantSite) and the vegetation where the earth was disturbed.
 */
public class HillPlantPiece extends StructurePiece {
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final HillPlantLayout layout;

    public HillPlantPiece(HillPlantLayout layout, BoundingBox box) {
        super(ModStructures.HILL_PLANT_PIECE.get(), 0, box);
        this.layout = layout;
    }

    public HillPlantPiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModStructures.HILL_PLANT_PIECE.get(), tag);
        this.layout = HillPlantLayout.load(tag.getCompound("Layout"));
    }

    public HillPlantLayout layout() { return layout; }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        tag.put("Layout", layout.save());
    }

    /** The world box of a layout: the units and their margin, from below the lowest floor to the top of the chimney. */
    public static BoundingBox box(HillPlantLayout l, int minY, int maxY) {
        HillPlantData data = HillPlantData.get();
        int[] b = l.bounds(HillPlantLayout.MARGIN);
        int high = l.top() + data.chimneyTop - data.top + 2;
        return new BoundingBox(b[0], Math.max(minY, l.foot() - 48), b[1], b[2], Math.min(maxY, Math.max(high, l.top() + 64)), b[3]);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox box,
                            ChunkPos chunkPos, BlockPos pivot) {
        BoundingBox in = new BoundingBox(Math.max(box.minX(), boundingBox.minX()), boundingBox.minY(), Math.max(box.minZ(), boundingBox.minZ()),
                Math.min(box.maxX(), boundingBox.maxX()), boundingBox.maxY(), Math.min(box.maxZ(), boundingBox.maxZ()));
        if (in.maxX() < in.minX() || in.maxZ() < in.minZ()) return;
        HillPlantStructure.Terrain natural = HillPlantStructure.terrain(gen, level.getLevel().getChunkSource().randomState(), level);
        HillPlantRoutes routes = HillPlantRoutes.of(layout, natural);
        place(level, in, routes);
        // as the refinery site: the trees of a chunk grow before its structure step and hang over the neighbours written already
        BoundingBox wide = new BoundingBox(Math.max(box.minX() - 16, boundingBox.minX()), boundingBox.minY(), Math.max(box.minZ() - 16, boundingBox.minZ()),
                Math.min(box.maxX() + 16, boundingBox.maxX()), boundingBox.maxY(), Math.min(box.maxZ() + 16, boundingBox.maxZ()));
        HillPlantGround.purge(level, layout, routes, wide, boundingBox.minY());
    }

    /** Writes everything of the station inside `in` (x / z range; the piece's own height). */
    public void place(LevelAccessor level, BoundingBox in, HillPlantRoutes routes) {
        int top = Math.min(boundingBox.maxY(), level.getMaxBuildHeight() - 1), bottom = Math.max(boundingBox.minY(), level.getMinBuildHeight() + 1);
        HillPlantGround.cut(level, layout, in, top, bottom);
        carve(level, in);
        content(level, in);
        machines(level, in);
        HillPlantGround.foundations(level, layout, in, top, bottom);
        switchyard(level, in);
        pipes(level, in, routes, bottom);
        road(level, in, routes, top, bottom);
        lamps(level, in, routes, top, bottom);
        flue(level, in);
        HillPlantSite.apply(level, this, in);
    }

    /** The purge of a whole station placed at once (command, tests). */
    public void purge(LevelAccessor level, BoundingBox work) {
        HillPlantGround.purge(level, layout, HillPlantRoutes.cached(layout), work, boundingBox.minY());
    }

    // ------------------------------------------------------------------ content

    /** A design state turned with the station (axis of pillars, girders, chains). */
    BlockState turn(BlockState s) {
        Rotation r = layout.rotation();
        if (r == Rotation.NONE) return s;
        BlockState t = s.rotate(r);
        if ((r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90) && t.hasProperty(BlockStateProperties.AXIS)
                && t.getValue(BlockStateProperties.AXIS) == s.getValue(BlockStateProperties.AXIS) && s.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y)
            t = t.setValue(BlockStateProperties.AXIS, s.getValue(BlockStateProperties.AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        return t;
    }

    /** The unit holding the chimney (the boiler house), or -1. */
    static int chimneyUnit() {
        HillPlantData d = HillPlantData.get();
        for (int u = 0; u < d.units.size(); u++) {
            int[] b = d.units.get(u).box();
            if (d.chimney[0] >= b[0] && d.chimney[0] <= b[2] && d.chimney[1] >= b[1] && d.chimney[1] <= b[3]) return u;
        }
        return -1;
    }

    /** How far the top of the chimney comes down under a low sky (0: whole). */
    int chimneyCut(LevelAccessor level) {
        HillPlantData data = HillPlantData.get();
        int u = chimneyUnit();
        if (u < 0) return 0;
        int topWorld = layout.world(u, data.chimney[0], data.chimneyTop, data.chimney[1]).getY();
        return Math.max(0, topWorld - (level.getMaxBuildHeight() - 1));
    }

    /** World position of a unit's design cell (absolute design y), or null when cut out of a shortened chimney. */
    BlockPos at(int u, int dx, int y, int dz, int cut) {
        HillPlantData data = HillPlantData.get();
        if (cut > 0 && u == chimneyUnit() && y > data.chimneyShrinkFrom) {
            int ex = dx - data.chimney[0], ez = dz - data.chimney[1];
            if (ex * ex + ez * ez <= 13 * 13) {
                if (y <= data.chimneyShrinkFrom + cut) return null;
                return layout.world(u, dx, y - cut, dz);
            }
        }
        return layout.world(u, dx, y, dz);
    }

    private void content(LevelAccessor level, BoundingBox in) {
        HillPlantData data = HillPlantData.get();
        int cut = chimneyCut(level);
        for (int u = 0; u < data.units.size(); u++) {
            int[] b = data.units.get(u).blocks();
            for (int i = 0; i + 3 < b.length; i += 4) {
                BlockPos at = at(u, b[i], b[i + 1], b[i + 2], cut);
                if (at == null || !in.isInside(at.getX(), in.minY(), at.getZ()) || at.getY() < level.getMinBuildHeight() || at.getY() >= level.getMaxBuildHeight()) continue;
                BlockState s = data.palette.get(b[i + 3]);
                if (s.isAir()) continue;
                s = turn(s);
                level.setBlock(at, s, FLAGS);
                // our lights, as on the refinery site and the platform: always on, no wiring needed
                if (s.getBlock() instanceof com.jambonbeurre78.mdg.lights.LightBlock && level.getBlockEntity(at) instanceof com.jambonbeurre78.mdg.lights.LightBlockEntity lb)
                    lb.setAlwaysOn(true);
            }
        }
    }

    /** The carved boxes (the machine hall basement): air before the content goes in. */
    private void carve(LevelAccessor level, BoundingBox in) {
        HillPlantData data = HillPlantData.get();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int u = 0; u < data.units.size(); u++)
            for (int ci : data.units.get(u).carve()) {
                int[] c = data.carve.get(ci);
                for (int dx = c[0]; dx <= c[3]; dx++)
                    for (int dz = c[2]; dz <= c[5]; dz++) {
                        BlockPos w = layout.world(u, dx, c[1], dz);
                        if (!in.isInside(w.getX(), in.minY(), w.getZ())) continue;
                        for (int y = 0; y <= c[4] - c[1]; y++)
                            if (!level.getBlockState(p.set(w.getX(), w.getY() + y, w.getZ())).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
                    }
            }
    }

    /** A machine of the design: its type, world origin and facing. */
    public record Placed(com.jambonbeurre78.mdg.genset.MachineType type, BlockPos origin, Direction facing) {}

    public List<Placed> placedMachines() {
        HillPlantData data = HillPlantData.get();
        List<Placed> out = new ArrayList<>();
        for (int u = 0; u < data.units.size(); u++)
            for (int m : data.units.get(u).machines()) {
                var type = HillPlantRoutes.type(m);
                if (type != null) out.add(new Placed(type, HillPlantRoutes.machineOrigin(layout, u, m), HillPlantRoutes.machineFacing(layout, m)));
            }
        return out;
    }

    /** The real machines: formed, as the refinery site's. */
    private void machines(LevelAccessor level, BoundingBox in) {
        for (Placed pm : placedMachines()) {
            var cells = com.jambonbeurre78.mdg.offshore.OffshoreMachines.formed(pm.type(), pm.origin(), pm.facing());
            if (cells == null) continue;
            for (var e : cells.entrySet()) {
                BlockPos at = e.getKey();
                if (!in.isInside(at.getX(), in.minY(), at.getZ()) || at.getY() < level.getMinBuildHeight() || at.getY() >= level.getMaxBuildHeight()) continue;
                com.jambonbeurre78.mdg.offshore.OffshoreMachines.setBlock(level, at, e.getValue(), FLAGS);
            }
        }
    }

    /** World position of the fuel inlet (the Create tank the first end of the fuel_in link is). */
    public BlockPos inlet() {
        HillPlantData data = HillPlantData.get();
        for (var link : data.links)
            for (var e : link.ends())
                if (e.tank()) return layout.world(e.unit(), e.x(), e.y(), e.z());
        return layout.world(0, data.inlet[0], data.inlet[1], data.inlet[2]);
    }

    // ------------------------------------------------------------------ switchyard

    /** An HV template of the switchyard placed with the station: template, world origin, heading. */
    public record HvAt(String template, BlockPos origin, Direction heading) {}

    /** An HV template of the design ("transformer" or "pylon") where its unit stands. */
    public static HvAt hvAt(HillPlantLayout l, String name) {
        HillPlantData data = HillPlantData.get();
        HillPlantData.Hv h = name.equals("pylon") ? data.hvPylon : data.hvTransformer;
        int unit = 0;
        for (int u = 0; u < data.units.size(); u++) if (data.units.get(u).hv().contains(name)) unit = u;
        return new HvAt(h.template(), l.world(unit, h.x(), h.pad().y() + h.y(), h.z()), l.dir(h.heading()));
    }

    /** The station's footprint in the world, {minX, minZ, maxX, maxZ}: every unit (the generated line keeps out of it). */
    public static int[] footprint(HillPlantLayout l) { return l.bounds(4); }

    /** The station's switchyard pylon (the generated HV line starts on it). */
    public static HvAt pylon(HillPlantLayout l) { return hvAt(l, "pylon"); }

    public HvAt transformer() { return hvAt(layout, "transformer"); }

    /** The switchyard, all real: the step-up transformer (fed by the turbines' cable) and the XL pylon, wired bushing to phase. */
    private void switchyard(LevelAccessor level, BoundingBox in) {
        HillPlantData data = HillPlantData.get();
        if (data.hvTransformer == null || !(level instanceof WorldGenLevel || level instanceof net.minecraft.server.level.ServerLevel)) return;
        net.minecraft.server.level.ServerLevel sl = level instanceof net.minecraft.server.level.ServerLevel s ? s : ((WorldGenLevel) level).getLevel();
        HvAt tr = transformer(), py = pylon(layout);
        var tt = com.jambonbeurre78.mdg.hv.HvTemplate.builtin(tr.template());
        var pt = com.jambonbeurre78.mdg.hv.HvTemplate.builtin(py.template());
        if (tt == null || pt == null) return;
        BoundingBox clip = new BoundingBox(in.minX(), level.getMinBuildHeight(), in.minZ(), in.maxX(), level.getMaxBuildHeight() - 1, in.maxZ());
        tt.place(level, tr.origin(), com.jambonbeurre78.mdg.hv.HvTemplate.turn(tr.heading()), com.jambonbeurre78.mdg.registry.ModBlocks.hvTerminal(true, true).defaultBlockState(), clip);
        pt.place(level, py.origin(), com.jambonbeurre78.mdg.hv.HvTemplate.turn(py.heading()), null, clip);
        if (clip.isInside(tr.origin())) com.jambonbeurre78.mdg.hv.HvGen.register(sl, tr.template(), tr.origin(), tr.heading());
        if (clip.isInside(py.origin())) {
            com.jambonbeurre78.mdg.hv.HvGen.register(sl, py.template(), py.origin(), py.heading());
            List<BlockPos> bush = com.jambonbeurre78.mdg.hv.HvLine.bushingsAcross(tt, tr.origin(), tr.heading());
            List<BlockPos> mine = com.jambonbeurre78.mdg.hv.HvLine.connectorsAcross(pt, py.origin(), py.heading());
            for (int k = 0; k < Math.min(bush.size(), mine.size()); k++)
                com.jambonbeurre78.mdg.hv.HvGen.enqueue(sl, bush.get(k), mine.get(bush.size() - 1 - k));
        }
    }

    // ------------------------------------------------------------------ what runs between the units

    private void pipes(LevelAccessor level, BoundingBox in, HillPlantRoutes routes, int bottom) {
        BlockState support = Blocks.ANDESITE_WALL.defaultBlockState();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        Set<Long> machineCells = HillPlantGround.machineCells(layout);
        for (var e : routes.pipes.entrySet()) {
            BlockPos at = BlockPos.of(e.getKey());
            if (machineCells.contains(e.getKey())) continue;           // never through a machine (it would unform)
            if (!in.isInside(at.getX(), in.minY(), at.getZ()) || at.getY() < level.getMinBuildHeight() || at.getY() >= level.getMaxBuildHeight()) continue;
            int net = e.getValue().net();
            BlockState base = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(HillPlantRoutes.block(net))).defaultBlockState();
            int conn = 0;
            for (Direction d : Direction.values()) {
                long n = at.relative(d).asLong();
                HillPlantRoutes.Cell o = routes.pipes.get(n);
                if (o != null && o.net() == net) conn = com.jambonbeurre78.mdg.conn.Conn.with(conn, d, com.jambonbeurre78.mdg.conn.Conn.LINK);
            }
            List<Direction> ports = routes.ports.get(e.getKey());
            if (ports != null) for (Direction d : ports) conn = com.jambonbeurre78.mdg.conn.Conn.with(conn, d, com.jambonbeurre78.mdg.conn.Conn.PORT);
            com.jambonbeurre78.mdg.conn.Conn.place(level, at, base, conn, FLAGS);
            if (e.getValue().support()) {
                for (int y = at.getY() - 1, k = 0; y > bottom && k < 24; y--, k++) {
                    BlockState s = level.getBlockState(q.set(at.getX(), y, at.getZ()));
                    if (HillPlantGround.soil(s) || routes.pipes.containsKey(q.asLong())) break;
                    level.setBlock(q, support, FLAGS);
                }
            }
        }
    }

    /** The access road: a dirt track on the ground itself, gravel and coarse dirt in its verges, cleared above. */
    private void road(LevelAccessor level, BoundingBox in, HillPlantRoutes routes, int top, int bottom) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (var e : routes.road.entrySet()) {
            int x = BlockPos.getX(e.getKey()), z = BlockPos.getZ(e.getKey());
            if (x < in.minX() || x > in.maxX() || z < in.minZ() || z > in.maxZ()) continue;
            int g = HillPlantGround.natural(level, x, z, top, bottom)[0];
            if (g < bottom) continue;
            for (int y = g + 1; y <= g + 3 && y <= top; y++) {
                BlockState s = level.getBlockState(p.set(x, y, z));
                if (!s.isAir() && (s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(Blocks.SNOW))) level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            }
            BlockState cur = level.getBlockState(p.set(x, g, z));
            if (!(cur.is(BlockTags.DIRT) || cur.is(Blocks.GRASS_BLOCK) || cur.is(Blocks.GRAVEL) || cur.is(BlockTags.BASE_STONE_OVERWORLD) || cur.is(Blocks.SNOW_BLOCK)
                    || cur.is(BlockTags.SAND) || cur.is(Blocks.PODZOL) || cur.is(Blocks.COARSE_DIRT))) continue;     // a block of the station
            double n = HillPlantGround.hash(x, z, 51);
            BlockState s;
            if (e.getValue() == 1) s = n > 0.85 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.DIRT_PATH.defaultBlockState();
            else s = n > 0.3 ? Blocks.GRAVEL.defaultBlockState() : n > -0.3 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.DIRT_PATH.defaultBlockState();
            if (s.is(Blocks.GRAVEL) && level.getBlockState(p.set(x, g - 1, z)).isAir()) s = Blocks.COARSE_DIRT.defaultBlockState();
            level.setBlock(p.set(x, g, z), s, FLAGS);
        }
    }

    /** Lamp posts along the road: iron bar posts with our area lamp, always on. */
    private void lamps(LevelAccessor level, BoundingBox in, HillPlantRoutes routes, int top, int bottom) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (var e : routes.lamps.entrySet()) {
            int x = BlockPos.getX(e.getKey()), z = BlockPos.getZ(e.getKey());
            if (x < in.minX() || x > in.maxX() || z < in.minZ() || z > in.maxZ()) continue;
            int g = HillPlantGround.natural(level, x, z, top, bottom)[0];
            if (g < bottom || g + 7 > top) continue;
            boolean free = true;
            for (int y = g + 1; y <= g + 7; y++) if (!level.getBlockState(p.set(x, y, z)).canBeReplaced() && !level.getBlockState(p).is(BlockTags.LEAVES)) free = false;
            if (!free) continue;
            for (int y = g + 1; y <= g + 5; y++) level.setBlock(p.set(x, y, z), Blocks.IRON_BARS.defaultBlockState(), FLAGS);
            BlockState lamp = com.jambonbeurre78.mdg.registry.ModBlocks.AREA_LAMP.get().defaultBlockState()
                    .setValue(com.jambonbeurre78.mdg.lights.LightBlock.LIT, true).setValue(com.jambonbeurre78.mdg.lights.AreaLampBlock.FACING, e.getValue());
            level.setBlock(p.set(x, g + 6, z), lamp, FLAGS);
            if (level.getBlockEntity(p) instanceof com.jambonbeurre78.mdg.lights.LightBlockEntity be) be.setAlwaysOn(true);
        }
    }

    // ------------------------------------------------------------------ flue gas

    /** The flue gas lines (HillPlantFlue): insulated exhaust pipes from the boilers' flue ports up the chimney to its stack. */
    private void flue(LevelAccessor level, BoundingBox in) {
        HillPlantFlue f = HillPlantFlue.get();
        int u = f.unit;
        if (f.cells.isEmpty() || u < 0) return;
        int cut = chimneyCut(level);
        Set<Long> pipeAt = new HashSet<>(), stackAt = new HashSet<>();
        java.util.Map<Long, Direction> portAt = new java.util.HashMap<>();
        List<BlockPos> pipesW = new ArrayList<>(), stacksW = new ArrayList<>();
        for (BlockPos c : f.cells) {
            BlockPos w = at(u, c.getX(), c.getY(), c.getZ(), cut);
            if (w == null) continue;
            pipeAt.add(w.asLong());
            pipesW.add(w);
        }
        for (BlockPos c : f.stacks) {
            BlockPos w = at(u, c.getX(), c.getY(), c.getZ(), cut);
            if (w == null) continue;
            stackAt.add(w.asLong());
            stacksW.add(w);
        }
        for (var e : f.ports.entrySet()) portAt.put(layout.world(u, e.getKey().getX(), e.getKey().getY(), e.getKey().getZ()).asLong(), layout.dir(e.getValue()));
        BlockState pipe = com.jambonbeurre78.mdg.registry.ModBlocks.EXHAUST_PIPE_INSULATED.get().defaultBlockState();
        for (BlockPos w : pipesW) {
            if (!in.isInside(w.getX(), in.minY(), w.getZ()) || w.getY() < level.getMinBuildHeight() || w.getY() >= level.getMaxBuildHeight()) continue;
            BlockState s = pipe;
            for (Direction dir : Direction.values()) {
                long n = w.relative(dir).asLong();
                Direction pf = portAt.get(n);
                boolean on = pipeAt.contains(n) || stackAt.contains(n) && dir != Direction.DOWN || pf != null && pf == dir.getOpposite();
                s = s.setValue(com.jambonbeurre78.mdg.exhaust.ExhaustPipeBlock.PROPS.get(dir), on);
            }
            level.setBlock(w, s, FLAGS);
        }
        BlockState stack = com.jambonbeurre78.mdg.registry.ModBlocks.EXHAUST_STACK.get().defaultBlockState();
        for (BlockPos w : stacksW) {
            if (!in.isInside(w.getX(), in.minY(), w.getZ()) || w.getY() < level.getMinBuildHeight() || w.getY() >= level.getMaxBuildHeight()) continue;
            BlockState s = stack;
            for (Direction dir : Direction.values()) {
                if (dir == Direction.UP) continue;
                s = s.setValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(dir), pipeAt.contains(w.relative(dir).asLong()));
            }
            level.setBlock(w, s, FLAGS);
            for (int y = w.getY() + 1; y < Math.min(level.getMaxBuildHeight(), w.getY() + 24); y++) {
                BlockPos a = new BlockPos(w.getX(), y, w.getZ());
                if (!level.getBlockState(a).isAir()) level.setBlock(a, Blocks.AIR.defaultBlockState(), FLAGS);
            }
        }
    }

    /** World positions of the flue stacks (tests). */
    public List<BlockPos> flueStacks(LevelAccessor level) {
        HillPlantFlue f = HillPlantFlue.get();
        int cut = chimneyCut(level);
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos c : f.stacks) {
            BlockPos w = f.unit < 0 ? null : at(f.unit, c.getX(), c.getY(), c.getZ(), cut);
            if (w != null) out.add(w);
        }
        return out;
    }
}
