package com.jambonbeurre78.mdg.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * /mdg dumpterrain x1 z1 x2 z2 sectionZ name: writes run/terrain/name.json for tools/render_terrain.py (a dev tool to look at a real
 * generated refinery site): per column the highest non-air block (y, block) and the highest solid block, and one cross-section
 * (all blocks of the row z = sectionZ, from the lowest to the highest solid of the area). Only loaded chunks are read.
 */
final class TerrainDump {
    private TerrainDump() {}

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("dumpterrain").requires(s -> s.hasPermission(2))
                .then(Commands.argument("x1", IntegerArgumentType.integer()).then(Commands.argument("z1", IntegerArgumentType.integer())
                        .then(Commands.argument("x2", IntegerArgumentType.integer()).then(Commands.argument("z2", IntegerArgumentType.integer())
                                .then(Commands.argument("sectionZ", IntegerArgumentType.integer()).then(Commands.argument("name", StringArgumentType.word())
                                        .executes(c -> dump(c.getSource(), IntegerArgumentType.getInteger(c, "x1"), IntegerArgumentType.getInteger(c, "z1"),
                                                IntegerArgumentType.getInteger(c, "x2"), IntegerArgumentType.getInteger(c, "z2"),
                                                IntegerArgumentType.getInteger(c, "sectionZ"), StringArgumentType.getString(c, "name")))))))));
    }

    private static int dump(CommandSourceStack src, int x1, int z1, int x2, int z2, int secZ, String name) {
        ServerLevel level = src.getLevel();
        int minX = Math.min(x1, x2), maxX = Math.max(x1, x2), minZ = Math.min(z1, z2), maxZ = Math.max(z1, z2);
        if ((long) (maxX - minX + 1) * (maxZ - minZ + 1) > 1024L * 1024L) {     // a dev tool: keep it from exhausting a server
            src.sendFailure(net.minecraft.network.chat.Component.literal("Area too large (max 1024 x 1024 columns)"));
            return 0;
        }
        Map<String, Integer> pal = new LinkedHashMap<>();
        List<Integer> topY = new ArrayList<>(), topB = new ArrayList<>(), solY = new ArrayList<>(), solB = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, missing = 0;
        for (int z = minZ; z <= maxZ; z++)
            for (int x = minX; x <= maxX; x++) {
                if (!level.hasChunkAt(p.set(x, 64, z))) { topY.add(-999); topB.add(0); solY.add(-999); solB.add(0); missing++; continue; }
                int ty = level.getMaxBuildHeight() - 1;
                BlockState s = null;
                for (; ty > level.getMinBuildHeight(); ty--) { s = level.getBlockState(p.set(x, ty, z)); if (!s.isAir()) break; }
                topY.add(ty); topB.add(id(pal, level.getBlockState(p.set(x, ty, z))));
                int sy = ty;
                for (; sy > level.getMinBuildHeight(); sy--) { s = level.getBlockState(p.set(x, sy, z)); if (s.blocksMotion() && s.getFluidState().isEmpty() && !s.is(net.minecraft.tags.BlockTags.LEAVES) && !s.is(net.minecraft.tags.BlockTags.LOGS)) break; }
                solY.add(sy); solB.add(id(pal, level.getBlockState(p.set(x, sy, z))));
                lo = Math.min(lo, sy); hi = Math.max(hi, ty);
            }
        List<Integer> sec = new ArrayList<>();
        int yLo = Math.max(level.getMinBuildHeight(), lo - 2), yHi = Math.min(level.getMaxBuildHeight() - 1, hi);
        for (int y = yLo; y <= yHi; y++)
            for (int x = minX; x <= maxX; x++)
                sec.add(level.hasChunkAt(p.set(x, 64, secZ)) ? id(pal, level.getBlockState(p.set(x, y, secZ))) : 0);
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("x1", minX); o.addProperty("z1", minZ); o.addProperty("w", maxX - minX + 1); o.addProperty("d", maxZ - minZ + 1);
        o.addProperty("secZ", secZ); o.addProperty("yLo", yLo); o.addProperty("yHi", yHi); o.addProperty("missing", missing);
        com.google.gson.JsonArray pa = new com.google.gson.JsonArray();
        pal.keySet().forEach(pa::add);
        o.add("palette", pa);
        o.add("topY", arr(topY)); o.add("topB", arr(topB)); o.add("solY", arr(solY)); o.add("solB", arr(solB)); o.add("section", arr(sec));
        try {
            Path f = Path.of("terrain", name + ".json");
            Files.createDirectories(f.getParent());
            Files.writeString(f, o.toString());
        } catch (IOException e) {
            src.sendFailure(Component.literal(e.toString()));
            return 0;
        }
        int m = missing;
        src.sendSuccess(() -> Component.literal("dumped " + name + ", " + m + " columns in unloaded chunks"), false);
        return 1;
    }

    private static int id(Map<String, Integer> pal, BlockState s) {
        String k = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        Integer i = pal.get(k);
        if (i == null) { i = pal.size() + 1; pal.put(k, i); }
        return i;
    }

    private static com.google.gson.JsonArray arr(List<Integer> l) {
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        l.forEach(a::add);
        return a;
    }
}
