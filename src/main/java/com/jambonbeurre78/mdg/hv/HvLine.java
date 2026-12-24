package com.jambonbeurre78.mdg.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stringing and building helpers shared by the commands, the kits and the generated lines. */
public final class HvLine {
    private HvLine() {}

    /** Wire between two connectors if both are linkable connectors, within the max span and free; returns whether it was strung. */
    public static boolean string(ServerLevel level, BlockPos a, BlockPos b) {
        if (!level.hasChunkAt(a) || !level.hasChunkAt(b)) return false;
        BlockState sa = level.getBlockState(a), sb = level.getBlockState(b);
        if (!HvConnectorBlock.linkable(sa) || !HvConnectorBlock.linkable(sb)) return false;
        if (span(a, sa, b, sb) > maxSpan(level, a, sa, b, sb)) return false;
        return HvLines.get(level).link(a, b);
    }

    /** Longest wire between two connectors: the long limit when both are the long kind (4-block string or earth wire). */
    public static int maxSpan(net.minecraft.world.level.LevelReader level, BlockPos a, BlockState sa, BlockPos b, BlockState sb) {
        return isLong(level, a, sa) && isLong(level, b, sb) ? Math.max(com.jambonbeurre78.mdg.Config.HV_MAX_SPAN.get(), com.jambonbeurre78.mdg.Config.HV_MAX_SPAN_XL.get())
                : com.jambonbeurre78.mdg.Config.HV_MAX_SPAN.get();
    }

    private static boolean isLong(net.minecraft.world.level.LevelReader level, BlockPos p, BlockState s) {
        var k = s.getValue(HvConnectorBlock.KIND);
        if (k == HvConnectorBlock.Kind.EARTH) return true;
        if (k != HvConnectorBlock.Kind.HANG_BOT) return false;
        int n = 1;
        BlockPos.MutableBlockPos q = p.mutable().move(Direction.UP);
        while (n < 8 && level.hasChunkAt(q)) {
            BlockState up = level.getBlockState(q);
            if (!(up.getBlock() instanceof HvConnectorBlock)) break;
            var uk = up.getValue(HvConnectorBlock.KIND);
            if (uk != HvConnectorBlock.Kind.HANG_MID && uk != HvConnectorBlock.Kind.HANG_TOP) break;
            n++;
            q.move(Direction.UP);
        }
        return n >= 4;
    }

    public static double span(BlockPos a, BlockState sa, BlockPos b, BlockState sb) {
        Vec3 pa = HvConnectorBlock.attach(a, sa), pb = HvConnectorBlock.attach(b, sb);
        return pa.distanceTo(pb);
    }

    /** Positions of a pylon's connectors in order across the line (left to right of the heading), the earth wires last. */
    public static List<BlockPos> sortedAcross(HvTemplate.Placed p, Direction heading) {
        Direction across = heading.getClockWise();
        List<java.util.Map.Entry<String, BlockPos>> l = new ArrayList<>(p.connectors().entrySet());
        l.sort(earthLast(across));
        List<BlockPos> out = new ArrayList<>();
        for (var e : l) out.add(e.getValue());
        return out;
    }

    private static Comparator<java.util.Map.Entry<String, BlockPos>> earthLast(Direction across) {
        return Comparator.<java.util.Map.Entry<String, BlockPos>>comparingInt(e -> e.getKey().startsWith("earth") ? 1 : 0)
                .thenComparingInt(e -> e.getValue().getX() * across.getStepX() + e.getValue().getZ() * across.getStepZ());
    }

    /** Connector positions of a template placed at origin to a heading, in order across the line (earth wires last). */
    public static List<BlockPos> connectorsAcross(HvTemplate t, BlockPos origin, Direction heading) {
        return connectorsAcross(t, origin, HvTemplate.turn(heading), heading);
    }

    /** As above for a pylon turned by rot (a corner pylon), ordered across a span that runs to `heading`. */
    public static List<BlockPos> connectorsAcross(HvTemplate t, BlockPos origin, Rotation rot, Direction heading) {
        List<java.util.Map.Entry<String, BlockPos>> l = new ArrayList<>();
        for (var e : t.connectors.entrySet()) l.add(java.util.Map.entry(e.getKey(), HvTemplate.at(origin, rot, e.getValue())));
        l.sort(earthLast(heading.getClockWise()));
        List<BlockPos> out = new ArrayList<>();
        for (var e : l) out.add(e.getValue());
        return out;
    }

    /** Connector positions of a pylon turned by rot, in order across a span running (dx, dz), earth wires last: both ends
     *  of a span ordered this way string each phase to the same phase, whatever the pylons' turns. */
    public static List<BlockPos> connectorsAcross(HvTemplate t, BlockPos origin, Rotation rot, double dx, double dz) {
        List<java.util.Map.Entry<String, BlockPos>> l = new ArrayList<>();
        for (var e : t.connectors.entrySet()) l.add(java.util.Map.entry(e.getKey(), HvTemplate.at(origin, rot, e.getValue())));
        l.sort(Comparator.<java.util.Map.Entry<String, BlockPos>>comparingInt(e -> e.getKey().startsWith("earth") ? 1 : 0)
                .thenComparingDouble(e -> -e.getValue().getX() * dz + e.getValue().getZ() * dx));
        List<BlockPos> out = new ArrayList<>();
        for (var e : l) out.add(e.getValue());
        return out;
    }

    /** Positions in order across a span running (dx, dz). */
    public static List<BlockPos> across(List<BlockPos> l, double dx, double dz) {
        List<BlockPos> out = new ArrayList<>(l);
        out.sort(Comparator.comparingDouble(c -> -c.getX() * dz + c.getZ() * dx));
        return out;
    }

    /** The bushings of a transformer template placed at origin, in order across the line. */
    public static List<BlockPos> bushingsAcross(HvTemplate t, BlockPos origin, Direction heading) {
        Rotation rot = HvTemplate.turn(heading);
        List<BlockPos> l = new ArrayList<>();
        for (int[] c : t.bushings) l.add(HvTemplate.at(origin, rot, c));
        return across(l, heading);
    }

    private static List<BlockPos> across(List<BlockPos> l, Direction heading) {
        Direction across = heading.getClockWise();
        l.sort(Comparator.comparingInt(c -> c.getX() * across.getStepX() + c.getZ() * across.getStepZ()));
        return l;
    }

    /** Strings the connectors of two pylons phase by phase (same order across the line); returns the wires strung. */
    public static int stringPylons(ServerLevel level, HvTemplate.Placed from, HvTemplate.Placed to, Direction heading) {
        List<BlockPos> a = sortedAcross(from, heading), b = sortedAcross(to, heading);
        int n = 0;
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) if (string(level, a.get(i), b.get(i))) n++;
        return n;
    }

    /** Strings the HV bushings of a transformer to the phases of a pylon. */
    public static int stringBushings(ServerLevel level, HvTemplate.Placed transformer, HvTemplate.Placed pylon, Direction heading) {
        Direction across = heading.getClockWise();
        List<BlockPos> a = new ArrayList<>(transformer.bushings());
        a.sort(Comparator.comparingInt(c -> c.getX() * across.getStepX() + c.getZ() * across.getStepZ()));
        List<BlockPos> b = sortedAcross(pylon, heading);
        int n = 0;
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) if (string(level, a.get(i), b.get(i))) n++;
        return n;
    }

    /** Whether a pylon of this kind is placed there; the kits and the commands call it with the ground block below origin. */
    public static HvTemplate.Placed placePylon(ServerLevel level, String name, BlockPos origin, Direction heading) {
        HvTemplate t = HvTemplate.get(level, name);
        if (t == null) return null;
        HvPylons.get(level).register(level, name, origin, heading);
        return t.place(level, origin, HvTemplate.turn(heading), null);
    }

    public static HvTemplate.Placed placeTransformer(ServerLevel level, boolean up, boolean large, BlockPos origin, Direction heading) {
        HvTemplate t = HvTemplate.get(level, up ? HvTemplate.STEP_UP : HvTemplate.STEP_DOWN);
        if (t == null) return null;
        HvPylons.get(level).register(level, up ? HvTemplate.STEP_UP : HvTemplate.STEP_DOWN, origin, heading);
        Block term = com.jambonbeurre78.mdg.registry.ModBlocks.hvTerminal(up, large);
        return t.place(level, origin, HvTemplate.turn(heading), term.defaultBlockState());
    }

    /**
     * A whole test line along heading from origin: a step-up transformer, medium towers about 40 blocks apart, a step-down
     * transformer at `length`, all strung. Returns {step-up terminal, step-down terminal} or null.
     */
    public static BlockPos[] buildLine(ServerLevel level, BlockPos origin, Direction heading, int length, boolean largeUp, boolean largeDown) {
        return buildLine(level, origin, heading, length, largeUp, largeDown, false);
    }

    /** As above; xl = extra-large towers about 60 blocks apart (the long span), strung conductor by conductor. */
    public static BlockPos[] buildLine(ServerLevel level, BlockPos origin, Direction heading, int length, boolean largeUp, boolean largeDown, boolean xl) {
        int n = Math.max(1, (int) Math.ceil(length / (xl ? 60.0 : 40.0)) - 1);
        HvTemplate.Placed up = placeTransformer(level, true, largeUp, origin, heading);
        List<HvTemplate.Placed> towers = new ArrayList<>();
        for (int i = 1; i <= n; i++)
            towers.add(placePylon(level, xl ? HvTemplate.XL : HvTemplate.MEDIUM, origin.relative(heading, length * i / (n + 1)), heading));
        HvTemplate.Placed down = placeTransformer(level, false, largeDown, origin.relative(heading, length), heading);
        if (up == null || down == null || towers.contains(null)) return null;
        stringBushings(level, up, towers.get(0), heading);
        for (int i = 0; i + 1 < towers.size(); i++) stringPylons(level, towers.get(i), towers.get(i + 1), heading);
        stringBushings(level, down, towers.get(n - 1), heading);
        return new BlockPos[]{up.terminal(), down.terminal()};
    }

    public static Rotation rotationOf(Direction heading) { return HvTemplate.turn(heading); }
}
