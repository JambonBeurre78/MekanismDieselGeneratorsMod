package com.jambonbeurre78.mdg.compat.create;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * The machines a Create shaft drives (3 x 3 x 2 blocks): drawn with the shaft at the back (+z) and the front at -z.
 * Cell index = x + 3 y + 9 z; the shaft cell (1, 1, 1) is the kinetic block (AuxDriveBlock), the others AuxPartBlock.
 */
public enum AuxMachine {
    /** Centrifugal pump: inlet on the front (cell 1,1,0, north face), outlet on the side (cell 2,2,0, east face). */
    PUMP(new int[]{1, 1, 0}, Direction.NORTH, new int[]{2, 2, 0}, Direction.EAST, 4000, 64f),
    /** Two-stage starting air compressor: air out on the side (cell 2,1,0, east face). */
    COMPRESSOR(null, null, new int[]{2, 1, 0}, Direction.EAST, 400, 32f),
    /** Small double suction pump, one block (inline_pump): suction on the left seen from the front (east face in the
     * model), discharge on the right (west face), the shaft at the back. A quarter of the big pump. */
    INLINE_PUMP(new int[]{0, 0, 0}, Direction.EAST, new int[]{0, 0, 0}, Direction.WEST, 1000, 16f),
    /** End-suction pump, one block (end_suction_pump): suction on the shaft axis at the front (north face in the model),
     * discharge on the top, the shaft at the back: the motor behind it, nothing beside it. */
    END_SUCTION_PUMP(new int[]{0, 0, 0}, Direction.NORTH, new int[]{0, 0, 0}, Direction.UP, 1000, 16f);

    public static final int CELLS = 18, DRIVE = 1 + 3 + 9, ORIGIN_CELL = 1;
    public final int[] inlet, outlet;
    public final Direction inletFace, outletFace;
    /** mB/t at 256 rpm. */
    public final int rate;
    /** SU per rpm while it works, at 256 rpm (the pump's falls with the square of its speed). The pump asks 16 384 SU at
     * full speed (4 096 at half: doubled at the user's request, a whole smallest motor), the compressor 8 192 SU. */
    public final float impact;

    AuxMachine(int[] inlet, Direction inletFace, int[] outlet, Direction outletFace, int rate, float impact) {
        this.inlet = inlet;
        this.inletFace = inletFace;
        this.outlet = outlet;
        this.outletFace = outletFace;
        this.rate = rate;
        this.impact = impact;
    }

    /** Moves fluid from an inlet (the pumps), not air out of nothing (the compressor). */
    public boolean pump() { return this != COMPRESSOR; }

    /** One block, no AuxPartBlock around it. */
    public boolean single() { return this == INLINE_PUMP || this == END_SUCTION_PUMP; }

    public static int cell(int x, int y, int z) { return x + 3 * y + 9 * z; }

    /** Model direction (drawn with the shaft south) turned to a machine whose shaft points `shaft`. */
    public static Direction turn(Direction model, Direction shaft) {
        if (model.getAxis() == Direction.Axis.Y) return model;
        Direction d = model;
        int n = switch (shaft) { case WEST -> 1; case NORTH -> 2; case EAST -> 3; default -> 0; };
        for (int i = 0; i < n; i++) d = d.getClockWise();
        return d;
    }

    /** World offset of model cell (x, y, z) from the origin cell (x 0, y 0, z 0) of a machine whose shaft points `shaft`. */
    public static BlockPos offset(int x, int y, int z, Direction shaft) {
        Direction east = turn(Direction.EAST, shaft), south = turn(Direction.SOUTH, shaft);
        return new BlockPos(east.getStepX() * x + south.getStepX() * z, y, east.getStepZ() * x + south.getStepZ() * z);
    }

    /** The origin cell of the machine whose drive (shaft cell) is at drive. */
    public static BlockPos origin(BlockPos drive, Direction shaft) {
        return drive.subtract(offset(1, 1, 1, shaft));
    }

    public static BlockPos cellPos(BlockPos origin, int cell, Direction shaft) {
        return origin.offset(offset(cell % 3, (cell / 3) % 3, cell / 9, shaft));
    }
}
