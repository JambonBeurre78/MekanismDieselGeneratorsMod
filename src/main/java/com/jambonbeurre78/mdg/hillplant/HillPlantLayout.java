package com.jambonbeurre78.mdg.hillplant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Rotation;

/**
 * Where one hillside power station sits, built into the flank of its mountain: the world column of the design's reference
 * point (REF_X, REF_Z), the rotation that turns the design's north (uphill) to the real uphill, and for every machine unit
 * (HillPlantData.Unit, foot first) where the solver put it on the natural slope (HillPlantSolver): its shift in the design
 * frame and the world y of the ground its floor stands on. Pure and small: it is what a structure start saves.
 */
public record HillPlantLayout(int cx, int cz, Rotation rotation, int[] place) {
    /** The design point placed on the structure's centre column. */
    public static final int REF_X = HillPlantData.get().refX, REF_Z = HillPlantData.get().refZ;
    /** Room round the units for their cut slopes, the road and the pipes. */
    public static final int MARGIN = 24;

    /** A design column (no unit shift), y as given. */
    public BlockPos world(int dx, int y, int dz) {
        BlockPos r = new BlockPos(dx - REF_X, 0, dz - REF_Z).rotate(rotation);
        return new BlockPos(cx + r.getX(), y, cz + r.getZ());
    }

    /** A design cell of unit u (absolute design y): moved with the unit, its floor on the unit's ground. */
    public BlockPos world(int u, int dx, int y, int dz) {
        HillPlantData.Unit unit = HillPlantData.get().units.get(u);
        return world(dx + place[3 * u], y - unit.floor() + place[3 * u + 2], dz + place[3 * u + 1]);
    }

    public int shiftX(int u) { return place[3 * u]; }

    public int shiftZ(int u) { return place[3 * u + 1]; }

    /** World y of unit u's floor (the top block of the ground under it). */
    public int floor(int u) { return place[3 * u + 2]; }

    public int units() { return place.length / 3; }

    /** Design column {dx, dz} of a world column (no unit shift). */
    public int[] design(int wx, int wz) {
        BlockPos r = new BlockPos(wx - cx, 0, wz - cz).rotate(inverse(rotation));
        return new int[]{r.getX() + REF_X, r.getZ() + REF_Z};
    }

    /** A design direction in the world. */
    public Direction dir(Direction d) { return d.getAxis().isVertical() ? d : rotation.rotate(d); }

    public static Rotation inverse(Rotation r) {
        return switch (r) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> r;
        };
    }

    /** World rectangle {minX, minZ, maxX, maxZ} of unit u's box grown by `grow`. */
    public int[] box(int u, int grow) {
        int[] b = HillPlantData.get().units.get(u).box();
        BlockPos a = world(b[0] - grow + shiftX(u), 0, b[1] - grow + shiftZ(u)), c = world(b[2] + grow + shiftX(u), 0, b[3] + grow + shiftZ(u));
        return new int[]{Math.min(a.getX(), c.getX()), Math.min(a.getZ(), c.getZ()), Math.max(a.getX(), c.getX()), Math.max(a.getZ(), c.getZ())};
    }

    /** World rectangle of every unit grown by `grow`. */
    public int[] bounds(int grow) {
        int[] out = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int u = 0; u < units(); u++) {
            int[] b = box(u, grow);
            out[0] = Math.min(out[0], b[0]);
            out[1] = Math.min(out[1], b[1]);
            out[2] = Math.max(out[2], b[2]);
            out[3] = Math.max(out[3], b[3]);
        }
        return out;
    }

    /** Lowest and highest floor. */
    public int foot() {
        int m = Integer.MAX_VALUE;
        for (int u = 0; u < units(); u++) m = Math.min(m, floor(u));
        return m;
    }

    public int top() {
        int m = Integer.MIN_VALUE;
        for (int u = 0; u < units(); u++) m = Math.max(m, floor(u));
        return m;
    }

    public String key() { return cx + "/" + cz + "/" + rotation + "/" + java.util.Arrays.toString(place); }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("cx", cx);
        t.putInt("cz", cz);
        t.putInt("rot", rotation.ordinal());
        t.putIntArray("place", place);
        return t;
    }

    public static HillPlantLayout load(CompoundTag t) {
        return new HillPlantLayout(t.getInt("cx"), t.getInt("cz"), Rotation.values()[t.getInt("rot")], t.getIntArray("place"));
    }
}
