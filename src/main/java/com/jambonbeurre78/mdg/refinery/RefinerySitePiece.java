package com.jambonbeurre78.mdg.refinery;

import com.jambonbeurre78.mdg.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One tile of the refinery site template, then the machine blocks (and Nordlogix cells) that lie in it. */
public class RefinerySitePiece extends TemplateStructurePiece {
    /** The block states of the template are final (fences, railings, pipes and cables joined by the exporter): no shape
     *  updates, which would cut every connection across a tile edge (the next tile is not there yet). */
    static StructurePlaceSettings settings() {
        return new StructurePlaceSettings().setIgnoreEntities(true).setKnownShape(true);
    }

    /** A tile's settings: pure template placement of the user's blocks (no style processor, nothing replaced). */
    static StructurePlaceSettings settings(ResourceLocation id) {
        return settings();
    }

    public RefinerySitePiece(StructureTemplateManager manager, ResourceLocation id, BlockPos pos) {
        super(ModStructures.REFINERY_SITE_PIECE.get(), 0, manager, id, id.toString(), settings(id), pos);
    }

    public RefinerySitePiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ModStructures.REFINERY_SITE_PIECE.get(), tag, ctx.structureTemplateManager(), RefinerySitePiece::settings);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, net.minecraft.world.level.ServerLevelAccessor level, RandomSource random, BoundingBox box) {}

    /** Client update and no shape update at all: the template's block states are final (the user's own), a neighbour placed
     *  a moment later must not recompute a pipe, a bar or a fence (vanilla's flags, 2, do). */
    static final int FLAGS = net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE;

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox box,
                            ChunkPos chunkPos, BlockPos pivot) {
        placeSettings.setBoundingBox(box);
        boundingBox = template.getBoundingBox(placeSettings, templatePosition);
        template.placeInWorld(level, templatePosition, pivot, placeSettings, random, FLAGS);
        standIns(level, templateName, templatePosition, box);
        RefineryLamps.apply(level, templateName, templatePosition, box);
        if (!RefinerySiteMachines.bus()) stripAe2(level, templateName, templatePosition, box);
        String[] n = templateName.split("_");      // ...refinery_site_<i>_<j>_<k>
        if (n.length < 4) return;
        int t = RefinerySiteStructure.tile();
        int ti = Integer.parseInt(n[n.length - 3]), tj = Integer.parseInt(n[n.length - 2]), tk = Integer.parseInt(n[n.length - 1]);
        BlockPos site = templatePosition.offset(-ti * t, -tj * t + RefinerySiteStructure.under(), -tk * t);   // the site ground
        BoundingBox inTile = new BoundingBox(Math.max(box.minX(), boundingBox.minX()), Math.max(box.minY(), boundingBox.minY()), Math.max(box.minZ(), boundingBox.minZ()),
                Math.min(box.maxX(), boundingBox.maxX()), Math.min(box.maxY(), boundingBox.maxY()), Math.min(box.maxZ(), boundingBox.maxZ()));
        if (inTile.maxX() >= inTile.minX() && inTile.maxZ() >= inTile.minZ() && inTile.maxY() >= inTile.minY())
            RefinerySiteMachines.place(level, site, inTile);
    }

    /** Vanilla stand-ins of the user's Chipped blocks (floors, walls, plinths) when Chipped is not loaded: an unknown block of a
     *  template is read as air, which left the hall floors with holes (natural ground showing). The template itself is untouched. */
    @Nullable
    public static Block standIn(String id) {
        return switch (id) {
            case "chipped:sanded_andesite" -> Blocks.POLISHED_ANDESITE;
            case "chipped:sanded_deepslate" -> Blocks.POLISHED_DEEPSLATE;
            case "chipped:light_gray_concrete_tiles", "chipped:light_gray_concrete_bricks" -> Blocks.LIGHT_GRAY_CONCRETE;
            case "chipped:bordered_bricks" -> Blocks.BRICKS;
            case "chipped:smooth_stone_mini_tiles" -> Blocks.SMOOTH_STONE;
            default -> null;
        };
    }

    private record Cell(BlockPos local, BlockState state) {}

    private static final Map<String, List<Cell>> STAND_INS = new ConcurrentHashMap<>();

    /** The cells of a template whose block is not registered (Chipped absent) with their stand-in; cached by template name. */
    private static List<Cell> standInCells(String name) {
        return STAND_INS.computeIfAbsent(name, k -> {
            List<Cell> out = new ArrayList<>();
            // the raw file: a loaded template has read the unknown blocks as air, names lost
            ResourceLocation rl = ResourceLocation.parse(k);
            CompoundTag tag;
            try (var in = RefinerySitePiece.class.getResourceAsStream("/data/" + rl.getNamespace() + "/structure/" + rl.getPath() + ".nbt")) {
                if (in == null) return List.<Cell>of();
                tag = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            } catch (java.io.IOException e) {
                return List.<Cell>of();
            }
            var palette = tag.getList("palette", 10);
            BlockState[] to = new BlockState[palette.size()];
            boolean any = false;
            for (int i = 0; i < to.length; i++) {
                String id = palette.getCompound(i).getString("Name");
                Block b = standIn(id);
                if (b != null && !BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse(id))) { to[i] = b.defaultBlockState(); any = true; }
            }
            if (any)
                for (var e : tag.getList("blocks", 10)) {
                    var c = (CompoundTag) e;
                    BlockState st = to[c.getInt("state")];
                    var pos = c.getList("pos", 3);
                    if (st != null) out.add(new Cell(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), st));
                }
            return List.copyOf(out);
        });
    }

    /** Writes the stand-ins of one template placed at `at` (inside `limit` when given); returns the blocks written. */
    static int standIns(LevelAccessor level, String name, BlockPos at, @Nullable BoundingBox limit) {
        int n = 0;
        for (Cell c : standInCells(name)) {
            BlockPos p = at.offset(c.local());
            if (limit != null && !limit.isInside(p)) continue;
            level.setBlock(p, c.state(), FLAGS);
            n++;
        }
        return n;
    }

    private static final Map<String, List<BlockPos>> AE2_CELLS = new ConcurrentHashMap<>();

    /** The cells of a template holding an AE2 block (his ME cabling), from the raw file; cached by template name. */
    public static List<BlockPos> ae2Cells(String name) {
        return AE2_CELLS.computeIfAbsent(name, k -> {
            ResourceLocation rl = ResourceLocation.parse(k);
            CompoundTag tag;
            try (var in = RefinerySitePiece.class.getResourceAsStream("/data/" + rl.getNamespace() + "/structure/" + rl.getPath() + ".nbt")) {
                if (in == null) return List.<BlockPos>of();
                tag = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            } catch (java.io.IOException e) {
                return List.<BlockPos>of();
            }
            var palette = tag.getList("palette", 10);
            boolean[] ae2 = new boolean[palette.size()];
            boolean any = false;
            for (int i = 0; i < ae2.length; i++) any |= ae2[i] = palette.getCompound(i).getString("Name").startsWith("ae2:");
            List<BlockPos> out = new ArrayList<>();
            if (any)
                for (var e : tag.getList("blocks", 10)) {
                    var c = (CompoundTag) e;
                    var pos = c.getList("pos", 3);
                    if (ae2[c.getInt("state")]) out.add(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)));
                }
            return List.copyOf(out);
        });
    }

    /** Without the automation bus (config refineryAutomationCabling, off by default) his AE2 cables are not placed: air. */
    static int stripAe2(LevelAccessor level, String name, BlockPos at, @Nullable BoundingBox limit) {
        if (!net.neoforged.fml.ModList.get().isLoaded("ae2")) return 0;          // read as air already
        int n = 0;
        for (BlockPos c : ae2Cells(name)) {
            BlockPos p = at.offset(c);
            if (limit != null && !limit.isInside(p)) continue;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            n++;
        }
        return n;
    }
}
