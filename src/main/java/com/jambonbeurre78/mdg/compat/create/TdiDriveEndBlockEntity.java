package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.KineticScrollValueBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Output shaft of the TDI power unit. The engine is started and run from its panel like the gensets; once it
 * idles on its own the clutch engages and the shaft runs up to the speed set on the value box (-256..256 rpm,
 * the gear ratio), in about 3 s. The engine gives its torque at any shaft speed (rated power at 256 rpm, the
 * stress capacity is a torque in Create): the shaft network's stress is its load, so it revs up, burns more
 * fuel and smokes as the machines on the shaft work. Above 1.1 x its rated torque for 2 s it stalls (the
 * engine stops, to be restarted). When the engine stops the flywheel runs the shaft down over about 4 s,
 * keeping its torque meanwhile (no overstress on the way down).
 */
public class TdiDriveEndBlockEntity extends GeneratingKineticBlockEntity {
    /** Clutch engagement and run-down (ticks for 256 rpm). */
    private static final float ENGAGE_TICKS = 60, COAST_TICKS = 80;
    /** Ticks between two speed changes sent to Create (its flicker protection, see MotorDriveEndBlockEntity). */
    private static final int SPEED_STEP_TICKS = 20;
    /** Torque the engine holds before it stalls, as a share of the rated one (stress capacity). */
    private static final double PEAK = 1.1;
    private static final int STALL_TICKS = 40;

    private ScrollValueBehaviour speedSetting;
    private float cur;
    private int sentRpm, dir = 1, sinceSent = 1000, overTicks, needFe, drawnFe;

    public TdiDriveEndBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        speedSetting = new KineticScrollValueBehaviour(Component.translatable("gui.mekanismdieselgenerators.tdi.set_speed"),
                this, new FrontValueBox());
        speedSetting.between(-256, 256);
        speedSetting.value = 256;
        behaviours.add(speedSetting);
    }

    /** Game tests: SU per FE of this engine only (the config value is shared by the tests running at the same time). */
    public double suPerFeOverride = -1;

    private double suPerFe() { return suPerFeOverride > 0 ? suPerFeOverride : Config.MOTOR_SU_PER_FE.get(); }

    private int setRpm() { return speedSetting == null ? 256 : speedSetting.getValue(); }

    public MachineType engineType() {
        return getBlockState().getBlock() instanceof TdiDriveEndBlock b ? b.partType() : MachineType.TDI;
    }

    /** Controller of the engine this shaft belongs to (null if its chunk is not loaded). */
    @Nullable
    public GensetControllerBlockEntity controller() {
        if (level == null) return null;
        Direction facing = getBlockState().getValue(TdiDriveEndBlock.FACING);
        MachineData data = MachineData.get(engineType());
        for (MachineData.Cell c : data.cells) {
            if (c.symbol() != Multiblock.DRIVE_END) continue;
            BlockPos origin = Multiblock.origin(worldPosition, facing, c.local());
            BlockPos ctrl = Multiblock.toWorld(origin, facing, data.controller);
            if (!level.hasChunkAt(ctrl)) return null;
            return level.getBlockEntity(ctrl) instanceof GensetControllerBlockEntity g ? g : null;
        }
        return null;
    }

    /** Rated torque of the engine as Create stress capacity per rpm. */
    private float torque(@Nullable GensetControllerBlockEntity ctrl) {
        return ctrl == null ? 0 : (float) (ctrl.maxPower() * PEAK * suPerFe() / 256.0);
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        GensetControllerBlockEntity ctrl = controller();
        int set = setRpm();
        boolean engaged = ctrl != null && ctrl.shaftDriving() && set != 0;
        int target = engaged ? Math.abs(set) : 0;
        int tdir = set >= 0 ? 1 : -1;
        if (engaged && tdir != dir && cur > 0) target = 0;        // reversing: through 0 first
        else if (cur <= 0) dir = tdir;
        float up = 256f / ENGAGE_TICKS, down = 256f / COAST_TICKS;
        cur += Math.max(-down, Math.min(up, target - cur));
        if (cur < 0.5f && target == 0) cur = 0;

        // its share of the shaft network's stress = the engine's load (other sources carry the rest)
        double stress = hasNetwork() && speed != 0 ? LoadShare.stress(this, torque(ctrl) * Math.abs(sentRpm)) : 0;
        needFe = (int) Math.ceil(stress / suPerFe());
        if (ctrl != null) {
            ctrl.shaftDemand(engaged ? needFe : 0);
            drawnFe = engaged ? ctrl.energyPort.extractEnergy(needFe, false) : 0;
            // stall: the shaft holds more than the engine's peak torque for 2 s
            double torqueFe = sentRpm > 0 ? stress / suPerFe() * 256.0 / sentRpm : 0;
            if (engaged && torqueFe > ctrl.maxPower() * PEAK) {
                if (++overTicks >= STALL_TICKS) {
                    ctrl.stall();
                    overTicks = 0;
                }
            } else {
                overTicks = 0;
            }
        }
        int r = Math.round(cur);
        if (sinceSent < 1000) sinceSent++;
        if (target == 0 && r < 6) r = 0;
        if (r != sentRpm && sinceSent >= SPEED_STEP_TICKS) {
            sentRpm = r;
            sinceSent = 0;
            updateGeneratedRotation();
            setChanged();
        }
    }

    @Override
    public float getGeneratedSpeed() {
        if (sentRpm <= 0) return 0;
        return convertToDirection(dir * sentRpm, getBlockState().getValue(TdiDriveEndBlock.FACING));
    }

    /** Capacity per rpm: the engine's peak torque while the shaft turns (engaged or running down). */
    @Override
    public float calculateAddedStressCapacity() {
        float capacity = sentRpm > 0 || cur > 0 ? torque(controller()) : 0;
        lastCapacityProvided = capacity;
        return capacity;
    }

    public int sentRpm() { return sentRpm; }

    public int needFe() { return needFe; }

    /** Speed setting, as with the value box (game tests). */
    public void setSpeedSetting(int rpm) { if (speedSetting != null) speedSetting.setValue(rpm); }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.literal("    ").append(Component.translatable("tooltip.mekanismdieselgenerators.tdi.shaft", needFe, drawnFe)));
        super.addToGoggleTooltip(tooltip, sneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putFloat("cur", cur);
        tag.putInt("sentRpm", sentRpm);
        tag.putInt("dir", dir);
        tag.putInt("needFe", needFe);
        tag.putInt("drawnFe", drawnFe);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        cur = tag.getFloat("cur");
        sentRpm = tag.getInt("sentRpm");
        dir = tag.contains("dir") ? tag.getInt("dir") : 1;
        needFe = tag.getInt("needFe");
        drawnFe = tag.getInt("drawnFe");
    }

    /** Value box on the front face, above the shaft. */
    private static class FrontValueBox extends ValueBoxTransform.Sided {
        @Override
        protected Vec3 getSouthLocation() {
            return VecHelper.voxelSpace(8, 13, 15.5);
        }

        @Override
        protected boolean isSideActive(BlockState state, Direction direction) {
            return direction == state.getValue(TdiDriveEndBlock.FACING);
        }
    }
}
