package com.jambonbeurre78.mdg.command;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * /mdg demo refinery: the self-sufficient diesel chain (it was tools/video/chain.py, checked stable for 6 minutes),
 * built north of the player (shifted by up to 3 chunks to the
 * richest oil), fronts facing south. Four oil pumpjacks on a desert patch (oil everywhere under deserts) feed
 * two refineries through one crude header; the refineries' diesel goes straight (no tank) into a V16 genset, which powers
 * the pumpjacks and the refineries through a Mekanism cable ring; gasoline, kerosene and heavy fuel oil go to tanks (the
 * surplus). Mekanism's speed / energy upgrades balance it: refineries 4 speed + 8 energy, pumpjacks 6 + 8 (~15 kFE/t,
 * the V16 at ~23 % load burns ~8.3 of the 12.6 mB/t of diesel made). Everything is filled once and the V16 started:
 * the chain then feeds itself. Needs Mekanism (pipes, cables, tanks, upgrades). Built by running the same commands as the
 * script, from a source without an entity (so /mdg spawn faces north) and without feedback.
 */
public final class RefineryDemo {
    private RefineryDemo() {}

    private static final String PIPE = "mekanism:basic_mechanical_pipe", CABLE = "mekanism:basic_universal_cable",
            TANK = "mekanism:ultimate_fluid_tank";
    private static final String UPG = "{Upgrades:{Size:2,Items:[{Slot:0,id:\"mekanism:upgrade_speed\",count:%d},"
            + "{Slot:1,id:\"mekanism:upgrade_energy\",count:8}]}}";

    // the script's layout, in its own coordinates; (600, 400) = refinery 1, mapped to 25 blocks north of the player
    private static final int[] REF = {600, 400}, REF2 = {612, 400}, JACKS = {590, 596, 604, 616}, V16 = {597, 394};
    private static final int JZ = 408;

    private static CommandSourceStack src;
    private static int ox, oy, oz;

    /** Builds the chain; returns the mean oil share of the pumpjacks' chunks (the site is chosen for it). */
    public static float build(ServerLevel level, BlockPos player) {
        MinecraftServer server = level.getServer();
        src = server.createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(player))
                .withPermission(4).withSuppressedOutput();
        oy = player.getY();
        // oil shares differ a lot from chunk to chunk: within 3 chunks of the default site, the richest place for the
        // pumpjacks (the chain only feeds itself if they bring enough crude)
        float best = -1;
        int bx = 0, bz = 0;
        for (int cx = -3; cx <= 3; cx++)
            for (int cz = -3; cz <= 0; cz++) {
                float sum = 0;
                for (int jx : JACKS)
                    sum += com.jambonbeurre78.mdg.machines.OilDeposit.share(level, new net.minecraft.world.level.ChunkPos(
                            new BlockPos(player.getX() - 600 + 16 * cx + jx, oy, player.getZ() - 425 + 16 * cz + JZ)));
                if (sum > best) {
                    best = sum;
                    bx = cx;
                    bz = cz;
                }
            }
        ox = player.getX() - 600 + 16 * bx;
        oz = player.getZ() - 25 - 400 + 16 * bz;
        // clear the site (x 575..630, z 370..420, 40 high) in slices under the /fill limit, a sand floor, desert biome
        for (int x = 575; x <= 630; x += 8)
            run("fill %d %d %d %d %d %d air", x(x), oy, z(370), x(Math.min(x + 7, 630)), oy + 40, z(420));
        run("fill %d %d %d %d %d %d minecraft:smooth_stone", x(575), oy - 1, z(370), x(630), oy - 1, z(420));
        run("fill %d %d %d %d %d %d minecraft:sand", x(584), oy - 1, z(402), x(622), oy - 1, z(414));
        run("fillbiome %d %d %d %d %d %d minecraft:desert", x(584), oy - 4, z(402), x(622), oy + 12, z(414));
        int Y = oy;
        for (int[] r : new int[][]{REF, REF2}) spawn("refinery", r[0], r[1]);
        for (int jx : JACKS) spawn("oil_pumpjack", jx, JZ);
        run("execute positioned %d %d %d run mdg spawn genset true", x(V16[0]), Y, z(V16[1] + 3));
        for (int[] r : new int[][]{REF, REF2}) run("data merge block %d %d %d " + UPG, x(r[0]), Y, z(r[1]), 4);
        for (int jx : JACKS) run("data merge block %d %d %d " + UPG, x(jx), Y, z(JZ), 6);
        int rx = REF[0], rz = REF[1], r2 = REF2[0], vx = V16[0], vz = V16[1];
        // crude: every pumpjack's back ports -> one header behind them -> refinery 1's front right port, refinery 2's front left
        line(PIPE, JACKS[0] - 1, JZ - 2, JACKS[JACKS.length - 1] + 1, JZ - 2);
        line(PIPE, rx + 1, JZ - 3, rx + 1, rz + 2);
        line(PIPE, r2 - 1, JZ - 3, r2 - 1, rz + 2);
        // diesel (back right of both) straight into the V16's fuel port: no tank
        line(PIPE, rx + 1, rz - 2, vx + 4, vz - 3);
        line(PIPE, r2 + 1, rz - 2, r2 + 1, rz - 4);
        line(PIPE, r2, rz - 4, rx + 2, rz - 4);
        // gasoline, kerosene, heavy fuel oil: big tanks, the surplus
        for (int x : new int[]{rx, r2})
            for (int[] d : new int[][]{{-2, -1}, {-1, -2}, {2, -1}}) run("setblock %d %d %d " + TANK, x(x + d[0]), Y, z(rz + d[1]));
        // power: the V16's FE port (at its back) -> a ring behind it, down both sides -> the refineries and the pumpjacks
        line(CABLE, 586, vz - 15, r2 + 8, vz - 15);
        line(CABLE, 586, vz - 14, 586, JZ + 2);
        line(CABLE, r2 + 8, vz - 14, r2 + 8, JZ + 2);
        line(CABLE, 587, rz + 2, rx - 1, rz + 2);
        line(CABLE, r2 + 7, rz + 2, r2 + 1, rz + 2);
        line(CABLE, 587, JZ + 2, r2 + 7, JZ + 2);
        // first fill, then the V16 on: the chain feeds itself from there
        for (int[] r : new int[][]{REF, REF2}) run("execute positioned %d %d %d run mdg fuel", x(r[0]), Y, z(r[1]));
        for (int jx : JACKS) run("execute positioned %d %d %d run mdg fuel", x(jx), Y, z(JZ));
        run("execute positioned %d %d %d run mdg fuel", x(vx), Y, z(vz - 7));
        run("execute positioned %d %d %d run mdg start 9", x(vx), Y, z(vz - 7));
        return best / JACKS.length;
    }

    private static int x(int sx) { return sx + ox; }

    private static int z(int sz) { return sz + oz; }

    /** /mdg spawn of a fuel machine whose bottom middle block lands on (sx, sz), front south. */
    private static void spawn(String id, int sx, int sz) {
        run("execute positioned %d %d %d run mdg spawn " + id, x(sx), oy, z(sz + 3));
    }

    /** A straight run of one block from a to b (inclusive), along x or z. */
    private static void line(String block, int x0, int z0, int x1, int z1) {
        if (x0 == x1) {
            int s = z1 >= z0 ? 1 : -1;
            for (int z = z0; z != z1 + s; z += s) run("setblock %d %d %d " + block, x(x0), oy, z(z));
        } else {
            int s = x1 >= x0 ? 1 : -1;
            for (int x = x0; x != x1 + s; x += s) run("setblock %d %d %d " + block, x(x), oy, z(z0));
        }
    }

    private static void run(String fmt, Object... args) {
        src.getServer().getCommands().performPrefixedCommand(src, String.format(java.util.Locale.ROOT, fmt, args));
    }
}
