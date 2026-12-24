package com.jambonbeurre78.mdg.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * For drives (variable frequency drives of other mods): braking and ramps of an electric motor from any of its blocks,
 * like {@link MotorSpeed} (big three-phase motors, the synchronous motor, small motors). Called by reflection, so the
 * signatures stay plain.
 * <p>
 * Inertia model: the motor runs down at its rated torque in MOTOR_STOP_S[1] = 10 s (loaded), so the rotor and flywheel
 * hold E = 1/2 x P x t = 0.5 x maxFe x efficiency x 200 ticks FE at 256 rpm, and E = Efull x (rpm / 256)^2 below.
 */
public final class MotorBrake {
    private MotorBrake() {}

    /** Kinetic energy (FE) stored in the rotor and flywheel at the present speed; 0 if the block is no motor or it is stopped. */
    public static double kineticEnergy(Level level, BlockPos pos) {
        return available() ? Impl.kineticEnergy(level, pos) : 0;
    }

    /**
     * Decelerates the motor faster than its free run-down by taking up to maxFePerTick of its kinetic energy (call once a
     * tick, with the setting at 0). Returns the FE absorbed that tick: the caller dissipates it (braking resistor) or returns
     * it to its supply (regenerative). With simulate, nothing changes.
     */
    public static int brake(Level level, BlockPos pos, int maxFePerTick, boolean simulate) {
        return available() ? Impl.brake(level, pos, maxFePerTick, simulate) : 0;
    }

    /**
     * Imposes the ramps: ticks of a full 0 to 256 rpm start and of a stop (0 = the motor's own). Clamped to what Create
     * takes (acceleration 40..1200 ticks, deceleration 40..2400); speed changes still reach the shaft once a second at most.
     * False if the block is no motor of this mod.
     */
    public static boolean setRamp(Level level, BlockPos pos, int accelTicks, int decelTicks) {
        return available() && Impl.setRamp(level, pos, accelTicks, decelTicks);
    }

    private static boolean available() { return net.neoforged.fml.ModList.get().isLoaded("create"); }

    /** Create-only part (kept apart so this class loads without Create). */
    private static final class Impl {
        @Nullable
        static com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity motor(Level level, BlockPos pos) {
            BlockPos d = MotorSpeed.driveEnd(level, pos);
            if (d == null || !level.hasChunkAt(d)) return null;
            return level.getBlockEntity(d) instanceof com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity m ? m : null;
        }

        static double kineticEnergy(Level level, BlockPos pos) {
            var m = motor(level, pos);
            return m == null ? 0 : m.kineticEnergy();
        }

        static int brake(Level level, BlockPos pos, int max, boolean simulate) {
            var m = motor(level, pos);
            return m == null ? 0 : m.brake(max, simulate);
        }

        static boolean setRamp(Level level, BlockPos pos, int accel, int decel) {
            var m = motor(level, pos);
            if (m == null) return false;
            m.setRamp(accel, decel);
            return true;
        }
    }
}
