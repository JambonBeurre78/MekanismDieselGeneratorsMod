package com.jambonbeurre78.mdg.refinery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

/**
 * Placement-time ground of the open yard (his template is never touched): asphalt lanes and a gravel / dirt / tuff yard, plus
 * sparse short grass on the dirt. The cells come from data/.../refinery/ground.bin, precomputed by
 * pack/user_builds/additions/refinery/export_ground.py with the approved preview rules (site frame, y = 0 layer and the grass at
 * y = 1), so the game matches the preview. A falling block never lands over air: gravel becomes tuff and concrete powder gray
 * concrete where the cell below is empty.
 */
public final class RefineryGround {
    private RefineryGround() {}

    /** The decoded resource: size, palette states, then one palette index per cell (z * sx + x) for the ground and the grass layer. */
    private record Data(int sx, int sz, BlockState[] palette, int[] ground, int[] grass) {}

    private static volatile Data data;

    private static Data data() {
        Data d = data;
        if (d != null) return d;
        synchronized (RefineryGround.class) {
            if (data == null) data = load();
            return data;
        }
    }

    private static Data load() {
        try (var raw = RefineryGround.class.getResourceAsStream("/data/mekanismdieselgenerators/refinery/ground.bin")) {
            if (raw == null) return new Data(0, 0, new BlockState[0], new int[0], new int[0]);
            DataInputStream in = new DataInputStream(new GZIPInputStream(raw));
            int sx = in.readInt(), sz = in.readInt(), n = in.readShort();
            BlockState[] pal = new BlockState[n];
            for (int i = 0; i < n; i++) {
                String id = in.readUTF();
                pal[i] = id.isEmpty() ? null : BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
            }
            return new Data(sx, sz, pal, layer(in, sx * sz), layer(in, sx * sz));
        } catch (IOException e) {
            return new Data(0, 0, new BlockState[0], new int[0], new int[0]);
        }
    }

    private static int varint(DataInputStream in) throws IOException {
        int v = 0, shift = 0, b;
        do {
            b = in.readUnsignedByte();
            v |= (b & 127) << shift;
            shift += 7;
        } while ((b & 128) != 0);
        return v;
    }

    private static int[] layer(DataInputStream in, int cells) throws IOException {
        int[] out = new int[cells];
        for (int i = 0; i < cells; ) {
            int idx = varint(in), run = varint(in);
            java.util.Arrays.fill(out, i, Math.min(cells, i + run), idx);
            i += run;
        }
        return out;
    }

    /** The block the ground layer asks for at a site cell (null: the template's own block stays); for the tests. */
    @Nullable
    public static BlockState groundAt(int x, int z) {
        Data d = data();
        return x < 0 || z < 0 || x >= d.sx() || z >= d.sz() ? null : d.palette()[d.ground()[z * d.sx() + x]];
    }

    /** The grass the layer asks for at y = 1 of a site cell (null: none); for the tests. */
    @Nullable
    public static BlockState grassAt(int x, int z) {
        Data d = data();
        return x < 0 || z < 0 || x >= d.sx() || z >= d.sz() ? null : d.palette()[d.grass()[z * d.sx() + x]];
    }

    /** A block that falls when nothing holds it. */
    private static boolean falls(BlockState st) {
        return st.getBlock() instanceof FallingBlock;
    }

    /** Writes the ground of the site whose ground layer is at siteOrigin.y (inside `limit` when given); returns the cells written. */
    static int apply(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        Data d = data();
        if (d.sx() == 0) return 0;
        int x0 = 0, x1 = d.sx() - 1, z0 = 0, z1 = d.sz() - 1;
        if (limit != null) {
            x0 = Math.max(x0, limit.minX() - siteOrigin.getX());
            x1 = Math.min(x1, limit.maxX() - siteOrigin.getX());
            z0 = Math.max(z0, limit.minZ() - siteOrigin.getZ());
            z1 = Math.min(z1, limit.maxZ() - siteOrigin.getZ());
        }
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = z0; z <= z1; z++)
            for (int x = x0; x <= x1; x++) {
                int i = z * d.sx() + x;
                BlockState st = d.palette()[d.ground()[i]];
                if (st == null) continue;
                p.set(siteOrigin.getX() + x, siteOrigin.getY(), siteOrigin.getZ() + z);
                if (limit != null && !limit.isInside(p)) continue;
                if (falls(st)) {
                    BlockState below = level.getBlockState(p.below());
                    if (below.isAir() || below.canBeReplaced()) st = st.is(Blocks.GRAVEL) ? Blocks.TUFF.defaultBlockState() : Blocks.GRAY_CONCRETE.defaultBlockState();
                }
                level.setBlock(p, st, RefinerySitePiece.FLAGS);
                n++;
                BlockState gr = d.palette()[d.grass()[i]];
                if (gr == null || !st.is(BlockTags.DIRT)) continue;
                boolean tall = gr.is(Blocks.TALL_GRASS);
                BlockPos g = p.above();
                if (limit != null && !limit.isInside(g)) continue;
                boolean free = true;
                for (int y = 1; y <= 3 && free; y++) free = level.getBlockState(p.above(y)).isAir();
                if (!free) continue;
                if (tall) {
                    if (limit != null && !limit.isInside(g.above())) continue;
                    level.setBlock(g, gr.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER), RefinerySitePiece.FLAGS);
                    level.setBlock(g.above(), gr.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), RefinerySitePiece.FLAGS);
                } else {
                    level.setBlock(g, gr, RefinerySitePiece.FLAGS);
                }
            }
        return n;
    }
}
