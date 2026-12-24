package com.jambonbeurre78.mdg.refinery;

import com.jambonbeurre78.mdg.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * Levels the ground of the refinery site: inside the site everything above its ground layer is cleared (hills, trees,
 * water) and every hole below it filled with the local soil over stone, down to solid ground, so no edge floats; around the
 * site MARGIN blocks of earthworks (Earthworks: terraced 1:1 cuts and embankments) join it to the natural ground. Written before the site's tiles.
 */
public class RefineryGroundPiece extends StructurePiece {
    public static final int MARGIN = 40, DEPTH = 48, HEIGHT = 96;
    private final BoundingBox site;
    private final int ground;

    public RefineryGroundPiece(BoundingBox box, BoundingBox site, int ground) {
        super(ModStructures.REFINERY_GROUND_PIECE.get(), 0, box);
        this.site = site;
        this.ground = ground;
    }

    public RefineryGroundPiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModStructures.REFINERY_GROUND_PIECE.get(), tag);
        int[] s = tag.getIntArray("Site");
        this.site = new BoundingBox(s[0], s[1], s[2], s[3], s[4], s[5]);
        this.ground = tag.getInt("Ground");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        tag.putIntArray("Site", new int[]{site.minX(), site.minY(), site.minZ(), site.maxX(), site.maxY(), site.maxZ()});
        tag.putInt("Ground", ground);
    }

    /** The site box grown by `margin` on every side, `ground` +- the levelling depth / height. */
    public static BoundingBox grownBox(BoundingBox site, int ground, int margin) {
        return new BoundingBox(site.minX() - margin, ground - DEPTH, site.minZ() - margin, site.maxX() + margin, ground + HEIGHT, site.maxZ() + margin);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox box,
                            ChunkPos chunkPos, BlockPos pivot) {
        BoundingBox in = new BoundingBox(Math.max(box.minX(), boundingBox.minX()), boundingBox.minY(), Math.max(box.minZ(), boundingBox.minZ()),
                Math.min(box.maxX(), boundingBox.maxX()), boundingBox.maxY(), Math.min(box.maxZ(), boundingBox.maxZ()));
        if (in.maxX() < in.minX() || in.maxZ() < in.minZ()) return;
        level(level, site, ground, in);
        // the trees and plants of this chunk grew before its structure step (top_layer_modification, the last one): what they hang
        // over a neighbour chunk written already stays there, floating (strips of leaves along the chunk edges, over the skirt, the
        // tank roofs and the roads); a feature reaches one chunk around its own, so the purge does too, over the whole site
        BoundingBox all = grownBox(site, ground, MARGIN + 4);
        BoundingBox wide = new BoundingBox(Math.max(box.minX() - 16, all.minX()), boundingBox.minY(), Math.max(box.minZ() - 16, all.minZ()),
                Math.min(box.maxX() + 16, all.maxX()), boundingBox.maxY(), Math.min(box.maxZ() + 16, all.maxZ()));
        purgeLeaves(level, site, ground, wide, MARGIN);
        purgeVegetation(level, site, ground, wide);
    }

    /** What trees and plants put down: leaves, logs, vines, cocoa, bee nests, grass, flowers, bushes, pumpkins... */
    public static boolean vegetation(BlockState s) {
        return s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(Blocks.VINE)
                || s.is(Blocks.COCOA) || s.is(Blocks.BEE_NEST) || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS)
                || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN) || s.is(Blocks.DEAD_BUSH) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.PUMPKIN)
                || s.is(Blocks.MELON) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.CACTUS) || s.is(Blocks.BAMBOO) || s.is(Blocks.MOSS_CARPET)
                || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM) || s.is(Blocks.LILY_PAD);
    }

    private static volatile java.util.Set<Long> templateVegetation;

    /** The cells of the template (site frame, BlockPos longs) that hold vegetation of the user's own (his few trees), read once. */
    public static java.util.Set<Long> templateVegetation() {
        java.util.Set<Long> v = templateVegetation;
        if (v != null) return v;
        synchronized (RefineryGroundPiece.class) {
            if (templateVegetation != null) return templateVegetation;
            java.util.Set<Long> out = new java.util.HashSet<>();
            int t = RefinerySiteStructure.tile(), under = RefinerySiteStructure.under();
            for (int i = 0; i * t < RefinerySiteStructure.sizeX(); i++)
                for (int j = 0; j * t < RefinerySiteStructure.sizeY(); j++)
                    for (int k = 0; k * t < RefinerySiteStructure.sizeZ(); k++) {
                        var rl = RefinerySiteStructure.tileId(i, j, k);
                        CompoundTag tag;
                        try (var in = RefineryGroundPiece.class.getResourceAsStream("/data/" + rl.getNamespace() + "/structure/" + rl.getPath() + ".nbt")) {
                            if (in == null) continue;
                            tag = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                        } catch (java.io.IOException e) {
                            continue;
                        }
                        var palette = tag.getList("palette", 10);
                        boolean[] veg = new boolean[palette.size()];
                        boolean any = false;
                        for (int s = 0; s < veg.length; s++) {
                            var id = net.minecraft.resources.ResourceLocation.tryParse(palette.getCompound(s).getString("Name"));
                            any |= veg[s] = id != null && net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(id)
                                    && vegetation(net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id).defaultBlockState());
                        }
                        if (!any) continue;
                        for (var e : tag.getList("blocks", 10)) {
                            CompoundTag c = (CompoundTag) e;
                            if (!veg[c.getInt("state")]) continue;
                            var pos = c.getList("pos", 3);
                            out.add(BlockPos.asLong(pos.getInt(0) + i * t, pos.getInt(1) + j * t - under, pos.getInt(2) + k * t));
                        }
                    }
            return templateVegetation = java.util.Set.copyOf(out);
        }
    }

    /**
     * Removes the vegetation over the site box (columns of `work` inside it, from the bottom of the template up: his open pits and
     * galleries too) that is neither the user's own (template trees) nor the yard grass of RefineryGround; returns the blocks removed.
     */
    public static int purgeVegetation(LevelAccessor level, BoundingBox site, int ground, BoundingBox work) {
        java.util.Set<Long> keep = templateVegetation();
        int[] n = {0};
        scan(level, Math.max(work.minX(), site.minX()), Math.min(work.maxX(), site.maxX()), Math.max(work.minZ(), site.minZ()), Math.min(work.maxZ(), site.maxZ()),
                ground - RefinerySiteStructure.under(), work.maxY(), RefineryGroundPiece::vegetation, (p, st) -> {
                    int sx = p.getX() - site.minX(), sy = p.getY() - ground, sz = p.getZ() - site.minZ();
                    if (keep.contains(BlockPos.asLong(sx, sy, sz))) return;
                    if (sy <= 2) {
                        BlockState gr = RefineryGround.grassAt(sx, sz);
                        if (gr != null && st.is(gr.getBlock())) return;
                    }
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), RefinerySitePiece.FLAGS);
                    n[0]++;
                });
        return n[0];
    }

    /**
     * Removes the leaves (and the vegetation they carry) that stand over the skirt (outside the site box, where the site's own
     * decoration is left alone): all of them inside the levelled margin, and, in the 4 blocks beyond it, only those no log holds
     * up (the rest of a tree standing there is natural).
     */
    public static int purgeLeaves(LevelAccessor level, BoundingBox site, int ground, BoundingBox work, int margin) {
        int[] n = {0};
        scan(level, work.minX(), work.maxX(), work.minZ(), work.maxZ(), ground - 3, work.maxY(), st -> st.is(BlockTags.LEAVES), (p, st) -> {
            int d = Earthworks.distance(Math.max(site.minX() - p.getX(), p.getX() - site.maxX()), Math.max(site.minZ() - p.getZ(), p.getZ() - site.maxZ()));
            if (d < 1 || d > margin + 4 || d > margin && logNear(level, p.getX(), p.getY(), p.getZ())) return;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            n[0]++;
        });
        return n[0];
    }

    /**
     * Visits the blocks `want` accepts in x0..x1, y0..y1, z0..z1, skipping the chunk sections that cannot hold one (the purges run
     * over 3 x 3 chunks for every chunk of the site: almost all of it is empty sky). The chunks must be there (world generation:
     * the 3 x 3 of the region; the command and tests: the site is loaded).
     */
    public static void scan(LevelAccessor level, int x0, int x1, int z0, int z1, int y0, int y1, java.util.function.Predicate<BlockState> want,
                     java.util.function.BiConsumer<BlockPos.MutableBlockPos, BlockState> visit) {
        y0 = Math.max(y0, level.getMinBuildHeight());
        y1 = Math.min(y1, level.getMaxBuildHeight() - 1);
        if (x0 > x1 || z0 > z1 || y0 > y1) return;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                net.minecraft.world.level.chunk.ChunkAccess chunk = level.getChunk(cx, cz);
                for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                    var section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir() || !section.maybeHas(want)) continue;
                    for (int x = Math.max(x0, cx << 4); x <= Math.min(x1, (cx << 4) + 15); x++)
                        for (int z = Math.max(z0, cz << 4); z <= Math.min(z1, (cz << 4) + 15); z++)
                            for (int y = Math.max(y0, sy << 4); y <= Math.min(y1, (sy << 4) + 15); y++) {
                                BlockState st = section.getBlockState(x & 15, y & 15, z & 15);
                                if (want.test(st)) visit.accept(p.set(x, y, z), st);
                            }
                }
            }
    }

    private static boolean logNear(LevelAccessor level, int x, int y, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = -4; dz <= 4; dz++) {
                if (!level.hasChunk((x + dx) >> 4, (z + dz) >> 4)) continue;      // beyond the generation region (3 x 3 chunks)
                for (int dy = -6; dy <= 2; dy++)
                    if (level.getBlockState(q.set(x + dx, y + dy, z + dz)).is(BlockTags.LOGS)) return true;
            }
        return false;
    }

    /** Ground of a natural column: the soil, not what grows or flows on it. */
    private static boolean soil(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS)
                && s.blocksMotion();
    }

    /**
     * Levels the columns of `work` (x / z range; y from its minY to maxY) for a site box whose ground layer is at `ground`:
     * flat under the site, then the earthworks of Earthworks round it (terraced cuts into hills, embankments over valleys).
     */
    public static void level(LevelAccessor level, BoundingBox site, int ground, BoundingBox work) {
        level(level, site, ground, work, MARGIN);
    }

    /** Same with a wider (or narrower) skirt than MARGIN: the spawn command, on ground far from the site's level, needs a longer skirt. */
    public static void level(LevelAccessor level, BoundingBox site, int ground, BoundingBox work, int margin) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int top = Math.min(work.maxY(), level.getMaxBuildHeight() - 1), bottom = Math.max(work.minY(), level.getMinBuildHeight() + 1);
        for (int x = work.minX(); x <= work.maxX(); x++)
            for (int z = work.minZ(); z <= work.maxZ(); z++) {
                int d = Earthworks.distance(Math.max(site.minX() - x, x - site.maxX()), Math.max(site.minZ() - z, z - site.maxZ()));
                if (d > margin) continue;
                // natural ground and the highest block of the column (plants, trees, water above the soil)
                int h = bottom - 1, high = bottom - 1;
                for (int y = top; y >= bottom; y--) {
                    BlockState s = level.getBlockState(p.set(x, y, z));
                    if (s.isAir()) continue;
                    if (high < bottom) high = y;
                    if (soil(s)) { h = y; break; }
                }
                boolean bare = false;
                if (h < bottom) {
                    // nothing to stand on inside the box (deep ravine, cave, site far above the land): look further down, and when
                    // there is no ground at all lay a slab, so that nothing of the site floats
                    for (int y = bottom - 1; y > level.getMinBuildHeight(); y--)
                        if (soil(level.getBlockState(p.set(x, y, z)))) { h = y; break; }
                    if (h < bottom) { h = bottom - 1; bare = true; }
                }
                BlockState surface = bare ? Blocks.GRASS_BLOCK.defaultBlockState() : level.getBlockState(p.set(x, h, z));
                BlockState under = bare ? Blocks.DIRT.defaultBlockState() : level.getBlockState(p.set(x, h - 1, z));
                if (!soil(under) || under.is(Blocks.STONE) || under.is(Blocks.DEEPSLATE)) under = surface.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : surface;
                if (surface.is(Blocks.STONE) || surface.is(Blocks.DIRT)) surface = Blocks.GRASS_BLOCK.defaultBlockState();
                int target = Earthworks.target(ground, h, d);
                BlockState exposed = target < h ? level.getBlockState(p.set(x, target, z)) : surface;
                for (int y = Math.max(high, h); y > target; y--)
                    level.setBlock(p.set(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                if (bare) level.setBlock(p.set(x, h, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int y = h + 1; y <= target; y++)
                    level.setBlock(p.set(x, y, z), target - y >= 3 ? Blocks.STONE.defaultBlockState() : under, Block.UPDATE_CLIENTS);
                if (d > 0 && target != h || d > 0 && high > h) {
                    // the biome's own surface on top and soil under it (no raw rock, no gravel benches: the cut reads as a hillside)
                    BlockState top1 = exposed.is(BlockTags.SAND) || exposed.is(Blocks.SNOW_BLOCK) ? exposed
                            : surface.is(Blocks.GRASS_BLOCK) && (x * 7 + z * 13) % 11 == 0 ? Blocks.COARSE_DIRT.defaultBlockState() : surface;
                    if (target < h) {
                        for (int y = target - 1; y >= target - 2 && y > bottom; y--)
                            if (!level.getBlockState(p.set(x, y, z)).is(BlockTags.DIRT) && !level.getBlockState(p.set(x, y, z)).is(BlockTags.SAND))
                                level.setBlock(p.set(x, y, z), under, Block.UPDATE_CLIENTS);
                    }
                    level.setBlock(p.set(x, target, z), top1, Block.UPDATE_CLIENTS);
                }
            }
    }
}
