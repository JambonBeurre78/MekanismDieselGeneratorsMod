package com.jambonbeurre78.mdg.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pylon to pylon (or yard to pylon) stringing: all the conductors of one at once, matched in order across the line (seen
 * from the way A to B, so the wires run parallel and never cross), phases then earth wires, each one only when the span
 * allows it. Used by the HV wire when a click lands on any block of a registered pylon.
 */
public final class HvPylonWiring {
    private HvPylonWiring() {}

    /** conductors strung / refused for the span / already there / out of wire; phases and earth wires on each side. */
    public record Result(int strung, int tooFar, int already, int noWire, int phasesA, int phasesB, int earthA, int earthB) {
        public boolean mismatch() { return phasesA != phasesB || earthA != earthB; }
    }

    private static Direction wayOf(BlockPos a, BlockPos b) {
        int dx = b.getX() - a.getX(), dz = b.getZ() - a.getZ();
        return Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Direction.EAST : Direction.WEST) : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
    }

    private static int across(BlockPos p, Direction way) {
        Direction c = way.getClockWise();
        return p.getX() * c.getStepX() + p.getZ() * c.getStepZ();
    }

    /** The phase conductors of a pylon or the bushings of a yard, then its earth wires, each in order across `way`. */
    public static List<List<BlockPos>> conductors(ServerLevel level, HvPylons.Pylon p, Direction way) {
        HvTemplate t = HvTemplate.get(level, p.template());
        Rotation rot = HvTemplate.turn(p.heading());
        List<BlockPos> phases = new ArrayList<>(), earth = new ArrayList<>();
        if (t == null) return List.of(phases, earth);
        if (p.transformer()) for (int[] b : t.bushings) phases.add(HvTemplate.at(p.origin(), rot, b));
        else for (var e : t.connectors.entrySet()) (e.getKey().startsWith("earth") ? earth : phases).add(HvTemplate.at(p.origin(), rot, e.getValue()));
        Comparator<BlockPos> order = Comparator.comparingInt((BlockPos q) -> across(q, way)).thenComparingInt(BlockPos::getY);
        phases.sort(order);
        earth.sort(order);
        return List.of(phases, earth);
    }

    /** Strings a to b, at most `budget` conductors (wire items in hand). */
    public static Result string(ServerLevel level, HvPylons.Pylon a, HvPylons.Pylon b, int budget) {
        Direction way = wayOf(a.origin(), b.origin());
        var ca = conductors(level, a, way);
        var cb = conductors(level, b, way);
        int strung = 0, far = 0, already = 0, none = 0;
        HvLines lines = HvLines.get(level);
        for (int g = 0; g < 2; g++) {
            int n = Math.min(ca.get(g).size(), cb.get(g).size());
            for (int i = 0; i < n; i++) {
                BlockPos x = ca.get(g).get(i), y = cb.get(g).get(i);
                if (!level.hasChunkAt(x) || !level.hasChunkAt(y) || !HvConnectorBlock.linkable(level.getBlockState(x)) || !HvConnectorBlock.linkable(level.getBlockState(y))) continue;
                if (lines.linked(x, y)) { already++; continue; }
                if (strung >= budget) { none++; continue; }
                double span = HvLine.span(x, level.getBlockState(x), y, level.getBlockState(y));
                if (span > HvLine.maxSpan(level, x, level.getBlockState(x), y, level.getBlockState(y))) { far++; continue; }
                if (lines.degree(x) >= HvWireItem.MAX_WIRES_PER_CONNECTOR || lines.degree(y) >= HvWireItem.MAX_WIRES_PER_CONNECTOR) continue;
                if (lines.link(x, y)) strung++;
            }
        }
        return new Result(strung, far, already, none, ca.get(0).size(), cb.get(0).size(), ca.get(1).size(), cb.get(1).size());
    }
}
