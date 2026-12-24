package com.jambonbeurre78.mdg.process;

/**
 * Where a motor's Create drive end gets its energy and reports to: the controller of a multiblock motor, or the
 * small motor block itself.
 */
public interface MotorHost {
    /** Energy for the drive end this tick (none once tripped). */
    int drawMotorEnergy(int want);

    /** Readings of the drive end: averaged FE/t, shaft speed, network stress and capacity (SU), stalled rotor. */
    void motorReport(int feDrawn, float rpm, float stress, float capacity, boolean stalled);

    /** Whether its redstone control lets it run (false: the drive end ramps down and stays stopped). */
    default boolean motorEnabled() { return true; }

    /** Share of the speed setting its redstone control allows: 0 = stopped, 1 = full, in between = analog. */
    default double motorScale() { return motorEnabled() ? 1 : 0; }

    /** Sound mix, 0 = set A (drive) .. 100 = set B (bundle). */
    int soundMix();
}
