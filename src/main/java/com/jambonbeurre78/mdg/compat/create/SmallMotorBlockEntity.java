package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.process.MotorHost;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.List;
import java.util.Locale;

/**
 * Small three-phase motor placed as a block (1 x 1 x 1, 2 or 3): its own energy buffer and winding, otherwise the
 * drive of the big ones (ramps with inertia, torque, stall, thermal protection, sounds). Rated so that it gives
 * 16 384 / 32 768 / 65 536 SU at 256 rpm (the largest one as much as a Create steam engine). After WEG W22 IE3
 * 4 poles, frames 132 / 160 / 180 (efficiency 89.6 / 91.4 / 92.6 %).
 */
public class SmallMotorBlockEntity extends MotorDriveEndBlockEntity implements MotorHost, com.jambonbeurre78.mdg.process.Drainable {
    private static final int[] CAPACITY_SU = {16384, 32768, 65536};
    private static final double[] EFFICIENCY = {0.896, 0.914, 0.926};

    /** A second of the locked-rotor current. */
    public final IEnergyStorage energy = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int max, boolean sim) {
            int r = Math.max(0, Math.min(max, getMaxEnergyStored() - stored));
            if (!sim && r > 0) {
                stored += r;
                setChanged();
            }
            return r;
        }

        @Override
        public int extractEnergy(int max, boolean sim) {
            int r = Math.max(0, Math.min(max, stored));
            if (!sim) stored -= r;
            return r;
        }

        @Override public int getEnergyStored() { return stored; }
        @Override public int getMaxEnergyStored() { return maxFe() * 20 * (int) ProcessControllerBlockEntity.STALL_CURRENT; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    };
    private int stored;
    private float windingC = ProcessControllerBlockEntity.AMBIENT;
    private boolean tripped, protection = true, stalledNow;
    private int feNow, soundMix = -1, syncTimer;
    private float rpmNow;

    public SmallMotorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public int size() {
        return getBlockState().getBlock() instanceof SmallMotorBlock b ? b.length : 1;
    }

    @Override
    protected MotorHost host() { return this; }

    @Override
    public double efficiency() { return EFFICIENCY[size() - 1]; }

    @Override
    public double suPerFe() { return suPerFeOverride > 0 ? suPerFeOverride : com.jambonbeurre78.mdg.Config.SMALL_MOTOR_SU_PER_FE.get(); }

    @Override
    public int maxFe() { return (int) Math.ceil(CAPACITY_SU[size() - 1] / (efficiency() * suPerFe())); }

    /** Smaller fans and rotors: higher and quieter. */
    @Override
    public float soundPitch() { return new float[]{1.6f, 1.4f, 1.25f}[size() - 1]; }

    @Override
    public float soundGain() { return new float[]{0.4f, 0.5f, 0.6f}[size() - 1]; }

    // ------------------------------------------------------------------ MotorHost

    @Override
    public int drawMotorEnergy(int want) {
        if (tripped) return 0;
        int n = Math.min(Math.min(want, maxFe() * (int) ProcessControllerBlockEntity.STALL_CURRENT), energy.getEnergyStored());
        if (n > 0) energy.extractEnergy(n, false);
        return n;
    }

    /** FE/t it draws now (averaged by its drive end). */
    public int feNow() { return feNow; }

    @Override
    public void motorReport(int feDrawn, float rpm, float stress, float capacity, boolean stalled) {
        feNow = feDrawn;
        rpmNow = rpm;
        stalledNow = stalled && feDrawn > 0;
    }

    /** Redstone on any of its blocks: stop (like a Create clutch), analog (speed = setting x signal / 15) or ignored. */
    private boolean rsPowered;
    private int rsStrength;
    /** Own mode (cycled in game), -1 = the config default. */
    private int rsMode = -1;
    /** Game tests: a signal strength instead of a neighbour's (-1 = off). */
    public int signalOverride = -1;

    public Config.MotorRedstone redstoneMode() {
        return rsMode >= 0 ? Config.MotorRedstone.values()[rsMode] : Config.MOTOR_REDSTONE.get();
    }

    public void setRedstoneMode(Config.MotorRedstone m) {
        rsMode = m.ordinal();
        setChanged();
        sendData();
    }

    @Override
    public boolean motorEnabled() { return redstoneMode() != Config.MotorRedstone.STOP || !rsPowered; }

    @Override
    public double motorScale() {
        return switch (redstoneMode()) {
            case STOP -> rsPowered ? 0 : 1;
            case ANALOG -> rsStrength / 15.0;
            case IGNORE -> 1;
        };
    }

    public boolean redstonePowered() { return rsPowered; }
    public int redstoneStrength() { return rsStrength; }

    private void pollRedstone() {
        if (level == null) return;
        Direction facing = getBlockState().getValue(SmallMotorBlock.FACING);
        int best = 0;
        for (int k = 0; k < size(); k++) best = Math.max(best, level.getBestNeighborSignal(SmallMotorBlock.cell(worldPosition, facing, k)));
        if (signalOverride >= 0) best = signalOverride;
        rsStrength = best;
        rsPowered = best > 0;
    }

    /** Right click with redstone dust: stop -> analog -> ignore. */
    public Component cycleRedstone() {
        setRedstoneMode(redstoneMode().next());
        return modeText();
    }

    public Component modeText() {
        return Component.translatable("message.mekanismdieselgenerators.small_motor.redstone",
                Component.translatable("message.mekanismdieselgenerators.small_motor.redstone." + redstoneMode().name().toLowerCase(Locale.ROOT)));
    }

    @Override
    public int soundMix() {
        return soundMix >= 0 ? soundMix
                : Math.floorMod(worldPosition.getX() * 31 + worldPosition.getY() * 7 + worldPosition.getZ() * 17, 2) * 100;
    }

    // ------------------------------------------------------------------ winding

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        if (level.getGameTime() % 10 == 0) pollRedstone();
        float i = stalledNow ? ProcessControllerBlockEntity.STALL_CURRENT : feNow / (float) Math.max(1, maxFe());
        windingC += ProcessControllerBlockEntity.HEAT * i * i
                - ProcessControllerBlockEntity.COOL * (windingC - ProcessControllerBlockEntity.AMBIENT) * (1 + 2 * Math.min(1, Math.abs(rpmNow) / 256f));
        if (protection && !tripped && windingC >= ProcessControllerBlockEntity.TRIP_C) {
            tripped = true;
            level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.LEVER_CLICK, net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 0.6f);
            sendData();
        }
        if (windingC >= ProcessControllerBlockEntity.BURN_C) {
            burn();
            return;
        }
        if (++syncTimer >= 20) {
            syncTimer = 0;
            sendData();
        }
    }

    /** The winding burnt: smoke, the motor is gone. */
    private void burn() {
        if (level instanceof net.minecraft.server.level.ServerLevel sl) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, worldPosition.getX() + 0.5, worldPosition.getY() + 0.6,
                    worldPosition.getZ() + 0.5, 30, 0.4, 0.3, 0.4, 0.02);
            sl.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.GENERIC_EXTINGUISH_FIRE, net.minecraft.sounds.SoundSource.BLOCKS, 1.2f, 0.7f);
        }
        level.destroyBlock(worldPosition, false);
    }

    @Override
    public void drain() {
        stored = 0;
        setChanged();
    }

    public float windingC() { return windingC; }
    public boolean tripped() { return tripped; }
    public boolean protection() { return protection; }
    public boolean stalledNow() { return stalledNow; }

    /** A PLC's reset: like a right click, once the winding is cool. */
    public void resetFromPlc() {
        if (tripped && windingC < ProcessControllerBlockEntity.RESET_C) {
            tripped = false;
            setChanged();
            sendData();
        }
    }

    /** Right click: a tripped motor resets once cool. Sneaking: protection on / off. */
    public Component use(boolean sneaking) {
        if (sneaking) {
            protection = !protection;
            setChanged();
            sendData();
            return Component.translatable("message.mekanismdieselgenerators.small_motor." + (protection ? "protection_on" : "protection_off"));
        }
        if (tripped && windingC < ProcessControllerBlockEntity.RESET_C) {
            tripped = false;
            setChanged();
            sendData();
            return Component.translatable("message.mekanismdieselgenerators.small_motor.reset");
        }
        return status();
    }

    public Component status() {
        String state = tripped ? "tripped" : stalledNow ? "stalled" : feNow > 0 ? "running" : energy.getEnergyStored() > 0 ? "idle" : "no_power";
        return Component.translatable("message.mekanismdieselgenerators.small_motor.status",
                Component.translatable("message.mekanismdieselgenerators.small_motor." + state),
                Math.round(Math.abs(getSpeed())), String.format(Locale.ROOT, "%.0f", windingC), feNow,
                Math.round(maxFe() * efficiency() * suPerFe()));
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.literal("    ").append(status()));
        tooltip.add(Component.literal("    ").append(modeText()));
        super.addToGoggleTooltip(tooltip, sneaking);
        return true;
    }

    // ------------------------------------------------------------------ data

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putInt("Energy", energy.getEnergyStored());
        tag.putFloat("Winding", windingC);
        tag.putBoolean("Tripped", tripped);
        tag.putBoolean("Protection", protection);
        tag.putBoolean("Stalled", stalledNow);
        tag.putInt("FeNow", feNow);
        tag.putInt("SoundMix", soundMix);
        if (rsMode >= 0) tag.putInt("RsMode", rsMode);
        tag.putInt("RsStrength", rsStrength);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        stored = tag.getInt("Energy");
        windingC = tag.contains("Winding") ? tag.getFloat("Winding") : ProcessControllerBlockEntity.AMBIENT;
        tripped = tag.getBoolean("Tripped");
        protection = !tag.contains("Protection") || tag.getBoolean("Protection");
        stalledNow = tag.getBoolean("Stalled");
        feNow = tag.getInt("FeNow");
        soundMix = tag.contains("SoundMix") ? tag.getInt("SoundMix") : -1;
        rsMode = tag.contains("RsMode") ? Math.floorMod(tag.getInt("RsMode"), Config.MotorRedstone.values().length) : -1;
        rsStrength = tag.getInt("RsStrength");
        rsPowered = rsStrength > 0;
    }

    /** Energy on every face but the shaft. */
    public boolean energySide(Direction side) {
        return side == null || side != getBlockState().getValue(SmallMotorBlock.FACING);
    }
}
