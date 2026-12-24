package com.jambonbeurre78.mdg.refinery;

import com.jambonbeurre78.mdg.lights.AreaLampBlock;
import com.jambonbeurre78.mdg.lights.LightBlock;
import com.jambonbeurre78.mdg.lights.LightBlockEntity;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Placement-time lighting of the site (his template is never touched): the street lamps, a vanilla lantern on top of an iron bar
 * post, become our area lamps sitting right on the post (a lone cap block under the lantern is replaced by the lamp, the lantern
 * cell is left empty; a lantern straight on bars is replaced in place). Where the cap is part of a structure (the edge of a pipe
 * rack, a beam: blocks of his beside it) it stays, and the lantern becomes a floodlight standing on it, shining towards the middle
 * of the site (an area lamp there cut the structure). Every light of ours in the site is in the "Always on" mode
 * (LightBlockEntity.alwaysOn), so a found site is lit without any wiring; a PLC command still takes over.
 */
public final class RefineryLamps {
    private RefineryLamps() {}

    /** role: 0 a light of ours, 1 a lantern turned into a lamp in place, 2 the cap under a lantern (the lamp goes there), 3 the lantern
     *  cell left empty, 4 a lantern on a cap that belongs to a structure (a floodlight in its place, the cap kept). */
    private record Cell(BlockPos local, int role) {}

    private static final Map<String, List<Cell>> CELLS = new ConcurrentHashMap<>();

    private static boolean ours(String id) {
        return id.equals("mekanismdieselgenerators:area_lamp") || id.equals("mekanismdieselgenerators:floodlight")
                || id.equals("mekanismdieselgenerators:neon_light");
    }

    /** The lanterns and our lights of a template (raw file), cached by template name. */
    private static List<Cell> cells(String name) {
        return CELLS.computeIfAbsent(name, k -> {
            ResourceLocation rl = ResourceLocation.parse(k);
            CompoundTag tag;
            try (var in = RefineryLamps.class.getResourceAsStream("/data/" + rl.getNamespace() + "/structure/" + rl.getPath() + ".nbt")) {
                if (in == null) return List.<Cell>of();
                tag = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            } catch (java.io.IOException e) {
                return List.<Cell>of();
            }
            var palette = tag.getList("palette", 10);
            int[] kind = new int[palette.size()];            // 0 other, 1 lantern, 2 ours
            for (int i = 0; i < kind.length; i++) {
                String id = palette.getCompound(i).getString("Name");
                kind[i] = id.equals("minecraft:lantern") ? 1 : ours(id) ? 2 : 0;
            }
            Map<BlockPos, Integer> at = new java.util.HashMap<>();
            for (var e : tag.getList("blocks", 10)) {
                var c = (CompoundTag) e;
                var pos = c.getList("pos", 3);
                at.put(new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2)), c.getInt("state"));
            }
            List<Cell> out = new ArrayList<>();
            for (var e : at.entrySet()) {
                int kd = kind[e.getValue()];
                if (kd == 0) continue;
                BlockPos pos = e.getKey();
                if (kd == 2) {
                    out.add(new Cell(pos, 0));
                    continue;
                }
                String below = at.containsKey(pos.below()) ? palette.getCompound(at.get(pos.below())).getString("Name") : "";
                // a cap block (steel block, sheet metal) between the post and the lantern: the lamp takes its place
                boolean cap = below.equals("mekanismdieselgenerators:offshore_steel_block") || below.endsWith("industrial_iron_sheet_metal");
                boolean structure = false;              // blocks of his beside the cap: it is a beam / rack edge, not a post top
                for (Direction d : Direction.Plane.HORIZONTAL)
                    structure |= at.containsKey(pos.below().relative(d)) && !palette.getCompound(at.get(pos.below().relative(d))).getString("Name").equals("minecraft:air");
                if (cap && structure) {
                    out.add(new Cell(pos, 4));
                } else if (cap) {
                    out.add(new Cell(pos.below(), 2));
                    out.add(new Cell(pos, 3));
                } else {
                    out.add(new Cell(pos, 1));
                }
            }
            return List.copyOf(out);
        });
    }

    /** The way a street lamp looks: towards the middle of the site along the axis it is furthest from it. */
    static Direction facing(int siteX, int siteZ) {
        int dx = RefinerySiteStructure.sizeX() / 2 - siteX, dz = RefinerySiteStructure.sizeZ() / 2 - siteZ;
        return Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Direction.EAST : Direction.WEST) : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
    }

    /** Applies it to one template placed at `at` (inside `limit` when given); returns the lamps written. */
    static int apply(LevelAccessor level, String name, BlockPos at, @Nullable BoundingBox limit) {
        String[] n = name.split("_");           // ...refinery_site_<i>_<j>_<k>
        if (n.length < 4) return 0;
        int t = RefinerySiteStructure.tile();
        int ti = Integer.parseInt(n[n.length - 3]), tk = Integer.parseInt(n[n.length - 1]);
        int count = 0;
        for (Cell c : cells(name)) {
            BlockPos p = at.offset(c.local());
            if (limit != null && !limit.isInside(p)) continue;
            if (c.role() == 3) {
                level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), RefinerySitePiece.FLAGS);
                continue;
            }
            if (c.role() == 4) {
                Direction f = facing(ti * t + c.local().getX(), tk * t + c.local().getZ());
                level.setBlock(p, ModBlocks.FLOODLIGHT.get().defaultBlockState().setValue(LightBlock.LIT, true)
                        .setValue(com.jambonbeurre78.mdg.lights.FloodlightBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
                        .setValue(com.jambonbeurre78.mdg.lights.FloodlightBlock.FACING, f), RefinerySitePiece.FLAGS);
            } else if (c.role() != 0) {
                Direction f = facing(ti * t + c.local().getX(), tk * t + c.local().getZ());
                BlockState st = ModBlocks.AREA_LAMP.get().defaultBlockState().setValue(LightBlock.LIT, true).setValue(AreaLampBlock.FACING, f);
                level.setBlock(p, st, RefinerySitePiece.FLAGS);
            }
            if (level.getBlockEntity(p) instanceof LightBlockEntity be) be.setAlwaysOn(true);
            count++;
        }
        return count;
    }
}
