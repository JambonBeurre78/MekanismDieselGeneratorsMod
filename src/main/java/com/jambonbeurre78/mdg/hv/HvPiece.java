package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

import java.util.ArrayList;
import java.util.List;

/**
 * One pylon, or the substation yard (step-down transformer and its fence), of a generated HV line. Writes the template
 * blocks inside the chunk being generated only, so it does not matter in which order the chunks come; the wires to the
 * previous pylon are queued (HvGen) and strung on the server thread, whatever chunk comes first.
 */
public class HvPiece extends StructurePiece {
    private final String template;
    private final BlockPos origin;
    private final Direction heading;
    private final boolean yard;
    /** Pairs of connector positions to string (a0, b0, a1, b1...). */
    private final List<BlockPos> links;
    /** Halves of the spans next to this node whose corridor is cleared of trees (Cut). */
    private final List<Cut> cuts;

    /**
     * Half of a span's corridor, cleared of trees under the wires: from node a (wire height ha over its origin) towards node
     * b, the first half (second = false) or the second one, `width` blocks either side of the line.
     */
    public record Cut(BlockPos a, int ha, BlockPos b, int hb, boolean second, int width) {
        int[] pack() { return new int[]{a.getX(), a.getY(), a.getZ(), ha, b.getX(), b.getY(), b.getZ(), hb, second ? 1 : 0, width}; }

        static Cut unpack(int[] v, int o) {
            return new Cut(new BlockPos(v[o], v[o + 1], v[o + 2]), v[o + 3], new BlockPos(v[o + 4], v[o + 5], v[o + 6]), v[o + 7], v[o + 8] == 1, v[o + 9]);
        }

        /** The box of the half corridor (the ground under it may lie lower: the box reaches 40 below the lower end). */
        BoundingBox box() {
            double mx = (a.getX() + b.getX()) / 2.0, mz = (a.getZ() + b.getZ()) / 2.0;
            double x0 = second ? mx : a.getX(), z0 = second ? mz : a.getZ(), x1 = second ? b.getX() : mx, z1 = second ? b.getZ() : mz;
            return new BoundingBox((int) Math.floor(Math.min(x0, x1)) - width, Math.min(a.getY(), b.getY()) - 40, (int) Math.floor(Math.min(z0, z1)) - width,
                    (int) Math.ceil(Math.max(x0, x1)) + width, Math.max(a.getY() + ha, b.getY() + hb) + 16, (int) Math.ceil(Math.max(z0, z1)) + width);
        }
    }

    public HvPiece(HvTemplate t, String template, BlockPos origin, Direction heading, boolean yard, List<BlockPos> links) {
        this(t, template, origin, heading, yard, links, List.of());
    }

    public HvPiece(HvTemplate t, String template, BlockPos origin, Direction heading, boolean yard, List<BlockPos> links, List<Cut> cuts) {
        super(ModStructures.HV_PIECE.get(), 0, box(t, origin, heading, yard, cuts));
        this.template = template;
        this.origin = origin;
        this.heading = heading;
        this.yard = yard;
        this.links = links;
        this.cuts = cuts;
        setOrientation(heading);
    }

    public HvPiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModStructures.HV_PIECE.get(), tag);
        template = tag.getString("Template");
        origin = BlockPos.of(tag.getLong("Origin"));
        heading = Direction.from3DDataValue(tag.getInt("Heading"));
        yard = tag.getBoolean("Yard");
        links = new ArrayList<>();
        for (long l : tag.getLongArray("Links")) links.add(BlockPos.of(l));
        cuts = new ArrayList<>();
        int[] c = tag.getIntArray("Cuts");
        for (int o = 0; o + 9 < c.length; o += 10) cuts.add(Cut.unpack(c, o));
    }

    private static BoundingBox box(HvTemplate t, BlockPos origin, Direction heading, boolean yard, List<Cut> cuts) {
        BoundingBox b = t.bounds(origin, HvTemplate.turn(heading));
        if (yard) b.encapsulate(new BlockPos(origin.getX() - FENCE, origin.getY() - 1, origin.getZ() - FENCE)).encapsulate(new BlockPos(origin.getX() + FENCE, origin.getY() + 2, origin.getZ() + FENCE));
        for (Cut c : cuts) {
            BoundingBox k = c.box();
            b.encapsulate(new BlockPos(k.minX(), k.minY(), k.minZ())).encapsulate(new BlockPos(k.maxX(), k.maxY(), k.maxZ()));
        }
        return b;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        tag.putString("Template", template);
        tag.putLong("Origin", origin.asLong());
        tag.putInt("Heading", heading.get3DDataValue());
        tag.putBoolean("Yard", yard);
        long[] l = new long[links.size()];
        for (int i = 0; i < l.length; i++) l[i] = links.get(i).asLong();
        tag.putLongArray("Links", l);
        int[] c = new int[cuts.size() * 10];
        for (int i = 0; i < cuts.size(); i++) System.arraycopy(cuts.get(i).pack(), 0, c, i * 10, 10);
        tag.putIntArray("Cuts", c);
    }

    /** Half-width of the fence round a yard (blocks from the transformer's origin). */
    public static final int FENCE = 7;

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox box,
                            ChunkPos chunkPos, BlockPos pivot) {
        ServerLevel sl = level.getLevel();
        HvTemplate t = HvTemplate.get(sl, template);
        if (t == null) return;
        var rot = HvTemplate.turn(heading);
        BlockState terminal = yard ? ModBlocks.hvTerminal(false, false).defaultBlockState() : null;
        t.place(level, origin, rot, terminal, box);
        HvGen.register(sl, template, origin, heading);
        if (yard) fence(level, box, rot);
        for (Cut c : cuts) clear(level, box, c);
        for (int i = 0; i + 1 < links.size(); i += 2) HvGen.enqueue(sl, links.get(i), links.get(i + 1));
    }

    /**
     * The corridor under the wires, cleared of trees as a real line's: in every column of the half span (the structure is
     * placed after the trees, step top_layer_modification), natural leaves and the logs and vines under them are taken
     * away from above the wires down to the ground. Logs without natural leaves above them (a village house) stay.
     */
    private static void clear(WorldGenLevel level, BoundingBox box, Cut c) {
        double ax = c.a().getX() + 0.5, az = c.a().getZ() + 0.5, bx = c.b().getX() + 0.5, bz = c.b().getZ() + 0.5;
        double wa = c.a().getY() + c.ha(), wb = c.b().getY() + c.hb();
        double run = Math.hypot(bx - ax, bz - az);
        if (run < 1) return;
        double ux = (bx - ax) / run, uz = (bz - az) / run, sag = Math.hypot(run, wb - wa) / 20;
        java.util.Set<Long> done = new java.util.HashSet<>();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        double s0 = c.second() ? run / 2 : 0, s1 = c.second() ? run : run / 2;
        for (double s = s0; s <= s1; s += 0.5) {
            double f = s / run;
            int top = (int) Math.floor(wa + (wb - wa) * f - 4 * sag * f * (1 - f)) + 12;
            for (int l = -c.width(); l <= c.width(); l++) {
                int x = (int) Math.floor(ax + ux * s - uz * l), z = (int) Math.floor(az + uz * s + ux * l);
                if (x < box.minX() || x > box.maxX() || z < box.minZ() || z > box.maxZ() || !done.add(BlockPos.asLong(x, 0, z))) continue;
                boolean tree = false;
                for (int y = Math.min(top, box.maxY()); y >= Math.max(top - 64, box.minY()); y--) {
                    q.set(x, y, z);
                    BlockState st = level.getBlockState(q);
                    if (st.isAir()) continue;
                    boolean leaves = st.is(net.minecraft.tags.BlockTags.LEAVES) && st.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
                            && !st.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT);
                    if (leaves || st.is(Blocks.VINE) || (tree && st.is(net.minecraft.tags.BlockTags.LOGS))) {
                        tree |= leaves;
                        level.setBlock(q, Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                        continue;
                    }
                    if (st.canBeReplaced()) continue;               // grass, flowers, snow
                    break;                                          // the ground (or a building)
                }
            }
        }
    }

    /** Iron bars round the yard, two high, with a gap on the side away from the line. */
    private void fence(WorldGenLevel level, BoundingBox box, net.minecraft.world.level.block.Rotation rot) {
        java.util.Set<BlockPos> ring = new java.util.HashSet<>();
        for (int i = -FENCE; i <= FENCE; i++) {
            for (int[] e : new int[][]{{i, -FENCE}, {i, FENCE}, {-FENCE, i}, {FENCE, i}}) {
                if (e[0] == FENCE && Math.abs(e[1]) <= 1) continue;                // gate, at the back of the transformer
                ring.add(HvTemplate.at(origin, rot, new int[]{e[0], 0, e[1]}));
            }
        }
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (BlockPos p : ring) {
            for (int y = 0; y < 2; y++) {
                q.set(p.getX(), p.getY() + y, p.getZ());
                if (!box.isInside(q)) continue;
                BlockState s = Blocks.IRON_BARS.defaultBlockState();
                for (Direction d : Direction.Plane.HORIZONTAL)
                    if (ring.contains(p.relative(d))) s = s.setValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(d), true);
                level.setBlock(q, s, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
            // the ground under the fence
            q.set(p.getX(), p.getY() - 1, p.getZ());
            if (box.isInside(q) && level.getBlockState(q).isAir()) level.setBlock(q, Blocks.GRAVEL.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }
}
