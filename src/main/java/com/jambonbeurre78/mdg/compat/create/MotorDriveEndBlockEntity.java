package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.jambonbeurre78.mdg.registry.ModSounds;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.KineticScrollValueBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.mojang.blaze3d.vertex.PoseStack;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The motor's Create side. Speed set with the value box on the front, like Create's creative motor
 * (a variable frequency drive, -256..256 rpm). The motor asks its buffer for what the shaft network uses
 * (stress + 10 %) up to its rating; the stress capacity it gives is the energy it got (averaged over
 * half a second) x efficiency x SU per FE.
 * <p>
 * The shaft has inertia: the drive first magnetises the motor (PRE, the shaft creeps while the load is
 * measured), then ramps the speed up along an S curve that takes longer the heavier the load (8, 13 or
 * 20 s, ModSounds.MOTOR_START_S), and when it stops the shaft runs down slowly (16 s light, 10 s loaded),
 * the flywheel still driving the machines meanwhile. The ramps are the ones of the sounds
 * (tools/gen_motor_sounds.py), played at the pitch of the target speed, so the sound follows the shaft.
 */
public class MotorDriveEndBlockEntity extends GeneratingKineticBlockEntity {
    private static final int WINDOW = 10;
    private static final int MIN_FE = 16;
    public static final int OFF = 0, PRE = 1, START = 2, RUN = 3, STOP = 4;
    /** Magnetising time before the ramp (ticks), the shaft creeping meanwhile (rpm). */
    private static final int PRE_TICKS = 16;
    private static final float CREEP = 2;
    /** Rounded ends of the ramps (s), as in the sounds. */
    private static final double SOFT = 1.2;
    /** Load (projected share of the rating at the set speed) below which the start is light / medium. */
    private static final double LIGHT = 0.3, MEDIUM = 0.65;
    /** Ticks between two speed changes sent to Create (its flicker protection). */
    private static final int SPEED_STEP_TICKS = 20;
    /** Torque the motor holds before it stalls, as a share of the rated one (stress capacity). */
    private static final double BREAKDOWN = 1.15;
    private boolean stalled;
    private int powerAge = 1000;

    private ScrollValueBehaviour speedSetting;
    private int windowSum, windowTicks;
    private int avgFe;
    private int wantFe = MIN_FE;
    // ramp state (synced to the client for the sounds)
    private int phase = OFF, phaseTick, phaseLen, sample, dir = 1, sentRpm, stopFe0, sinceSent = 1000;
    private float cur, cur0, rampPitch = 1;
    /** Ramp durations imposed by a drive through api/MotorBrake (ticks, 0 = the motor's own), and the braking factor of a run-down. */
    private int accelTicks, decelTicks;
    private float brakeK = 1;
    /** Remembered load share (0..1), -1 = never measured. */
    private float loadMem = -1;

    public MotorDriveEndBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        speedSetting = new KineticScrollValueBehaviour(Component.translatable("gui.mekanismdieselgenerators.motor.set_speed"),
                this, new FrontValueBox());
        speedSetting.between(-256, 256);
        speedSetting.value = 256;   // Create maximum = 50 Hz, the rated speed
        behaviours.add(speedSetting);     // the shaft follows the setting through its ramps (tick)
    }

    /** Game tests: SU per FE of this motor only (the config value is shared by the tests running at the same time). */
    public double suPerFeOverride = -1;

    /** SU per FE: the shared three-phase rate; the synchronous motor's follows from its stress capacity at rated input. */
    public double suPerFe() { return suPerFeOverride > 0 ? suPerFeOverride : suPerFe(motorType()); }

    public static double suPerFe(MachineType t) {
        if (t == MachineType.MOTOR_XL)
            return Config.MOTOR_XL_STRESS.get() / (ProcessControllerBlockEntity.motorMaxFe(t) * ProcessControllerBlockEntity.motorEfficiency(t));
        return Config.MOTOR_SU_PER_FE.get();
    }

    private int setRpm() { return speedSetting == null ? 256 : speedSetting.getValue(); }

    /** Where the energy comes from: the multiblock's controller (null if its chunk is not loaded). */
    @Nullable
    protected com.jambonbeurre78.mdg.process.MotorHost host() {
        return controller();
    }

    /** Controller of the motor this drive end belongs to (null if its chunk is not loaded). */
    @Nullable
    private ProcessControllerBlockEntity controller() {
        if (level == null) return null;
        Direction facing = getBlockState().getValue(MotorDriveEndBlock.FACING);
        MachineData data = MachineData.get(motorType());
        for (MachineData.Cell c : data.cells) {
            if (c.symbol() != Multiblock.DRIVE_END) continue;
            BlockPos origin = Multiblock.origin(worldPosition, facing, c.local());
            BlockPos ctrl = Multiblock.toWorld(origin, facing, data.controller);
            if (!level.hasChunkAt(ctrl)) return null;
            return level.getBlockEntity(ctrl) instanceof ProcessControllerBlockEntity p ? p : null;
        }
        return null;
    }

    /** S curve of the drive ramps: constant rate with rounded ends; x = 0..1, k = rounded share of each end. */
    public static double shape(double x, double k) {
        x = Math.max(0, Math.min(1, x));
        k = Math.max(1e-3, Math.min(0.5, k));
        double y = x < k ? x * x / (2 * k) : x > 1 - k ? (1 - k) - (1 - x) * (1 - x) / (2 * k) : k / 2 + (x - k);
        return y / (1 - k);
    }

    /** Pitch the motor's sounds play at for a shaft speed (256 rpm = 50 Hz = the pitch they were made at). */
    public float playPitch(float rpm) {
        return Math.max(0.5f, Math.min(2.0f, (0.35f + 0.65f * Math.min(256f, Math.abs(rpm)) / 256f) * soundPitch()));
    }

    /** Projected load share at the set speed, from the network stress at the present speed (-1 = unknown). */
    private float measureLoad(int target) {
        if (!hasNetwork() || sentRpm < 1 || target <= 0) return -1;
        double stress = LoadShare.stress(this, ratedTorqueSU() * sentRpm);
        double capMax = maxFe() * efficiency() * suPerFe();
        return (float) Math.max(0, Math.min(1, stress * target / sentRpm / Math.max(1, capMax)));
    }

    @Override
    public void tick() {
        super.tick();
        if (level != null && level.isClientSide) MotorSoundClient.tick(this);
        if (level == null || level.isClientSide) return;
        com.jambonbeurre78.mdg.process.MotorHost ctrl = host();
        int set = ctrl == null ? setRpm() : (int) Math.round(setRpm() * ctrl.motorScale());   // 0 = stopped by redstone
        int target = Math.abs(set);
        int tdir = set >= 0 ? 1 : -1;
        // energy: a trickle to see whether there is power while off, what the shaft needs while running, plus
        // the power that accelerates the rotor during the ramp
        int want = phase == OFF ? MIN_FE : wantFe;
        if (phase == START && !stalled) want = Math.min(maxFe(), want + (int) (maxFe() * 0.1 * (1 + Math.max(0, loadMem))));
        int got = ctrl != null && (set != 0 || phase != OFF) ? ctrl.drawMotorEnergy(want) : 0;
        windowSum += got;
        powerAge = got > 0 ? 0 : Math.min(1000, powerAge + 1);
        if (++windowTicks >= WINDOW) window(ctrl);
        // powered: it got energy in the last 2 s (a stalled motor drains its buffer in a few ticks between refills)
        boolean powered = powerAge < 40;
        int before = phase;
        switch (phase) {
            case OFF -> {
                if (powered && target > 0) {
                    phase = PRE;
                    phaseTick = 0;
                    dir = tdir;
                    cur = CREEP;
                }
            }
            case PRE -> {
                if (!powered || target == 0 || tdir != dir) {
                    phase = OFF;
                    cur = 0;
                } else if (!stalled && ++phaseTick >= PRE_TICKS) {     // a stalled rotor stays locked
                    float l = measureLoad(target);
                    if (l >= 0) loadMem = l;
                    float load = loadMem >= 0 ? loadMem : 0.4f;
                    sample = load < LIGHT ? 0 : load < MEDIUM ? 1 : 2;
                    rampPitch = playPitch(target);
                    phaseLen = accelTicks > 0 ? accelTicks : Math.max(20, Math.round(ModSounds.MOTOR_START_S[sample] * 20 / rampPitch));
                    cur0 = cur;
                    phaseTick = 0;
                    phase = START;
                }
            }
            case START -> {
                if (!powered || target == 0 || tdir != dir) {
                    beginStop();
                } else {
                    double k = SOFT / ModSounds.MOTOR_START_S[sample];
                    if (!stalled) phaseTick++;                       // a load that grew past the breakdown torque holds it
                    cur = (float) (cur0 + (target - cur0) * shape(phaseTick / (double) phaseLen, k));
                    if (phaseTick >= phaseLen) {
                        cur = target;
                        phase = RUN;
                    }
                    rememberLoad(target);
                }
            }
            case RUN -> {
                if (!powered || target == 0 || tdir != dir) {
                    beginStop();
                } else {
                    // a new setting: the drive ramps to it at the rate of a medium start
                    float rate = 256f / (accelTicks > 0 ? accelTicks : ModSounds.MOTOR_START_S[1] * 20f);
                    cur += Math.max(-rate, Math.min(rate, target - cur));
                    rememberLoad(target);
                }
            }
            case STOP -> {
                double k = SOFT / ModSounds.MOTOR_STOP_S[sample];
                cur = (float) (cur0 * (1 - shape(++phaseTick / (double) phaseLen, k))) * brakeK;
                if (phaseTick >= phaseLen || brakeK < 1 && cur < 0.5f) {
                    cur = 0;
                    phase = OFF;
                }
            }
            default -> phase = OFF;
        }
        // Create speed in steps: a generator's speed change detaches and re-attaches its network, which adds
        // 10 to Create's flicker score of the blocks next to it (they break above 128, the score falls by 1 a
        // tick; measured about +17 a step through a few wheels), so one change a second; the last step to 0 only detaches
        int r = Math.round(cur);
        if (sinceSent < 1000) sinceSent++;
        if (phase == STOP && r < 6) r = 0;
        if (r != sentRpm && sinceSent >= SPEED_STEP_TICKS) {
            sentRpm = r;
            sinceSent = 0;
            updateGeneratedRotation();
        }
        if (phase != before) {
            setChanged();
            sendData();
        }
    }

    private void rememberLoad(int target) {
        if (sentRpm < 16) return;
        float l = measureLoad(target);
        if (l >= 0) loadMem = loadMem < 0 ? l : loadMem + (l - loadMem) * 0.05f;
    }

    private void beginStop() {
        float load = Math.max(0, loadMem);
        sample = load < 0.5f ? 0 : 1;
        rampPitch = playPitch(cur);
        phaseLen = decelTicks > 0 ? decelTicks : Math.max(20, Math.round(ModSounds.MOTOR_STOP_S[sample] * 20 / rampPitch));
        brakeK = 1;
        cur0 = Math.max(cur, 1);
        stopFe0 = (int) Math.min(Math.max(avgFe, wantFe), maxFe() * BREAKDOWN);
        phaseTick = 0;
        phase = STOP;
    }

    /** Every half second: averaged energy, what the shaft network needs, readings for the panel. */
    private void window(@Nullable com.jambonbeurre78.mdg.process.MotorHost ctrl) {
        int avg = windowSum / WINDOW;
        windowSum = 0;
        windowTicks = 0;
        float stress = 0;
        if (hasNetwork() && speed != 0) {
            // its share of the network's stress (other motors, engines and Create's own sources carry the rest)
            stress = (float) LoadShare.stress(this, ratedTorqueSU() * Math.abs(sentRpm));
            double eff = efficiency();
            double need = Math.ceil(stress * 1.1 / (suPerFe() * eff));
            // Create's stress grows with the speed (impact x rpm): it is a power, the impact a torque. On its drive
            // the motor gives its torque at any speed (rated torque = rated input at 256 rpm): up to its breakdown
            // torque (BREAKDOWN x rated) it follows the load; beyond, the rotor stalls, even at standstill, and
            // draws its locked-rotor current while giving no more torque
            // exact torque (no rounding, no margin: at the creep speed both would weigh a lot)
            double torqueFe = sentRpm > 0 ? stress / (suPerFe() * eff) * 256.0 / sentRpm : 0;
            boolean was = stalled;
            stalled = torqueFe > maxFe() * BREAKDOWN;
            wantFe = (int) Math.min(Integer.MAX_VALUE, stalled ? (long) maxFe() * (long) ProcessControllerBlockEntity.STALL_CURRENT : (long) (MIN_FE + need));
            if (was != stalled) sendData();
        } else if (avg == 0) {
            wantFe = Math.max(wantFe, MIN_FE);
        }
        boolean onOff = (avg > 0) != (avgFe > 0);
        boolean moved = Math.abs(avg - avgFe) > Math.max(2, avgFe / 50);
        if (onOff || moved) {
            avgFe = avg;
            updateGeneratedRotation();
            setChanged();
        }
        if (ctrl != null) ctrl.motorReport(avgFe, sentRpm * dir, stress, calculateAddedStressCapacity() * Math.abs(sentRpm), stalled);
    }

    @Override
    public float getGeneratedSpeed() {
        if (sentRpm <= 0) return 0;
        return convertToDirection(dir * sentRpm, getBlockState().getValue(MotorDriveEndBlock.FACING));
    }

    /** The torque it holds when driving, as Create capacity per rpm (its breakdown torque). */
    private double ratedTorqueSU() { return maxFe() * BREAKDOWN * efficiency() * suPerFe() / 256.0; }

    /** Capacity per rpm of the present speed: the energy it gets; while running down, the flywheel's. */
    @Override
    public float calculateAddedStressCapacity() {
        // per rpm (a torque). On its drive the motor holds its breakdown torque at any speed while it has energy;
        // while it runs down the rotor's inertia keeps that torque to the end (no overstress on a deceleration,
        // whatever the lag of the speed steps sent to Create). The energy drawn follows the load (wantFe).
        boolean driving = phase == STOP || (phase != OFF && powerAge < 40);   // same "powered" as the phases
        float capacity = driving ? (float) ratedTorqueSU() : 0;
        lastCapacityProvided = capacity;
        return capacity;
    }

    public int phase() { return phase; }

    // ------------------------------------------------------------------ braking (api/MotorBrake)

    /**
     * Kinetic energy of the rotor and flywheel at the full speed (FE). The stop ramp is a run-down at the rated torque
     * (mechanical power maxFe x efficiency at 256 rpm) lasting MOTOR_STOP_S[1] (loaded, 10 s): E = 1/2 x P x t.
     */
    public double kineticEnergyFull() {
        return 0.5 * maxFe() * efficiency() * ModSounds.MOTOR_STOP_S[1] * 20;
    }

    /** Kinetic energy at the present rotor speed (FE): E = Efull x (rpm / 256)^2. */
    public double kineticEnergy() {
        double r = Math.min(256, Math.abs(cur)) / 256;
        return phase == OFF || phase == PRE ? 0 : kineticEnergyFull() * r * r;
    }

    /** Absorbs up to maxFe of the rotor's energy this tick (call it once a tick); returns what was absorbed. */
    public int brake(int maxFe, boolean simulate) {
        if (level == null || level.isClientSide || maxFe <= 0 || phase == OFF || phase == PRE || Math.abs(cur) < 1) return 0;
        double e = kineticEnergy();
        int n = (int) Math.min(maxFe, Math.floor(e));
        if (n <= 0 || simulate) return Math.max(n, 0);
        if (phase != STOP) beginStop();
        brakeK *= (float) Math.sqrt((e - n) / e);
        setChanged();
        return n;
    }

    /** Ramp durations (ticks) a drive imposes, clamped to safe values for Create (0 = the motor's own). */
    public void setRamp(int accel, int decel) {
        accelTicks = accel <= 0 ? 0 : Math.max(40, Math.min(1200, accel));
        decelTicks = decel <= 0 ? 0 : Math.max(40, Math.min(2400, decel));
        setChanged();
    }

    public boolean stalled() { return stalled; }

    /** Speed setting, as with the value box (game tests). */
    public void setSpeedSetting(int rpm) { if (speedSetting != null) speedSetting.setValue(rpm); }

    public int speedSettingValue() { return setRpm(); }

    public int sample() { return sample; }

    public int phaseLen() { return phaseLen; }

    /** Pitch the present ramp's sound plays at. */
    public float rampPitch() { return rampPitch; }

    public int feInput() { return avgFe; }

    /** Which motor this drive end belongs to. */
    public MachineType motorType() {
        return getBlockState().getBlock() instanceof MotorDriveEndBlock b ? b.partType() : MachineType.MOTOR;
    }

    public int maxFe() { return ProcessControllerBlockEntity.motorMaxFe(motorType()); }

    /** Share of the energy turned into rotation. */
    public double efficiency() { return ProcessControllerBlockEntity.motorEfficiency(motorType()); }

    /** Sound slider of the motor's panel (0 = set A .. 100 = set B), read from the controller (synced). */
    public int soundMix() {
        com.jambonbeurre78.mdg.process.MotorHost c = host();
        return c != null ? c.soundMix()
                : Math.floorMod(worldPosition.getX() * 31 + worldPosition.getY() * 7 + worldPosition.getZ() * 17, 2) * 100;
    }

    /** The medium motor's smaller fan and rotor sound higher and quieter. */
    public float soundPitch() { return motorType() == MachineType.MOTOR_M ? 1.12f : 1.0f; }

    public float soundGain() { return motorType() == MachineType.MOTOR_M ? 0.8f : motorType() == MachineType.MOTOR_XL ? 1.15f : 1.0f; }

    /** The synchronous motor has its own sound set (no A / B mix). */
    public boolean synchronous() { return motorType() == MachineType.MOTOR_XL; }

    @Override
    public void invalidate() {
        super.invalidate();
        if (level != null && level.isClientSide) MotorSoundClient.stop(worldPosition, false);
    }

    /** Client: the chunk goes away without the block entity being removed: stop the sound. */
    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && level.isClientSide) {
            MotorSoundClient.stop(worldPosition, false);
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.literal("    ").append(Component.translatable("tooltip.mekanismdieselgenerators.motor.fe", avgFe, wantFe)));
        super.addToGoggleTooltip(tooltip, sneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("feIn", avgFe);
        tag.putInt("feWant", wantFe);
        tag.putInt("phase", phase);
        tag.putInt("phaseTick", phaseTick);
        tag.putInt("phaseLen", phaseLen);
        tag.putInt("sample", sample);
        tag.putInt("dir", dir);
        tag.putInt("sentRpm", sentRpm);
        tag.putInt("stopFe0", stopFe0);
        tag.putFloat("cur", cur);
        tag.putFloat("cur0", cur0);
        tag.putFloat("rampPitch", rampPitch);
        tag.putFloat("loadMem", loadMem);
        tag.putBoolean("stalled", stalled);
        tag.putInt("accelTicks", accelTicks);
        tag.putInt("decelTicks", decelTicks);
        tag.putFloat("brakeK", brakeK);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        avgFe = tag.getInt("feIn");
        wantFe = Math.max(MIN_FE, tag.getInt("feWant"));
        phase = tag.getInt("phase");
        phaseTick = tag.getInt("phaseTick");
        phaseLen = tag.getInt("phaseLen");
        sample = tag.getInt("sample");
        dir = tag.contains("dir") ? tag.getInt("dir") : 1;
        sentRpm = tag.getInt("sentRpm");
        stopFe0 = tag.getInt("stopFe0");
        cur = tag.getFloat("cur");
        cur0 = tag.getFloat("cur0");
        rampPitch = tag.contains("rampPitch") ? tag.getFloat("rampPitch") : 1;
        loadMem = tag.contains("loadMem") ? tag.getFloat("loadMem") : -1;
        stalled = tag.getBoolean("stalled");
        accelTicks = tag.getInt("accelTicks");
        decelTicks = tag.getInt("decelTicks");
        brakeK = tag.contains("brakeK") ? tag.getFloat("brakeK") : 1;
    }

    /** Value box on the front face, above the shaft. */
    private static class FrontValueBox extends ValueBoxTransform.Sided {
        @Override
        protected Vec3 getSouthLocation() {
            return VecHelper.voxelSpace(8, 13, 15.5);
        }

        @Override
        protected boolean isSideActive(BlockState state, Direction direction) {
            return direction == state.getValue(MotorDriveEndBlock.FACING);
        }
    }
}
