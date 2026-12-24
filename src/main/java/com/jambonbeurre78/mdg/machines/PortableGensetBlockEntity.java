package com.jambonbeurre78.mdg.machines;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.client.LoopSound;
import com.jambonbeurre78.mdg.genset.FuelEnergy;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Portable petrol genset (block entity of the main half). Runs while it has fuel and the FE it
 * makes can go somewhere (its buffer is not full); sneak + right click switches it off / on.
 * Fuel use = FE/t / (fuel energy x efficiency). Sound: the compact inline-3 (petrol3) no-load loop, pitched up a little (portable sets run at 3600 rpm).
 */
public class PortableGensetBlockEntity extends MachineBlockEntity {
    public static final int TANK = 16000, BUFFER = 40000;

    /** Game tests only: one more fuel (see GensetControllerBlockEntity.testFuel). */
    @javax.annotation.Nullable public static volatile net.minecraft.world.level.material.Fluid testFuel;

    private final FluidTank fuel = new FluidTank(TANK, s -> (testFuel != null && s.getFluid() == testFuel) || com.jambonbeurre78.mdg.genset.FuelTable.allows(com.jambonbeurre78.mdg.genset.MachineType.Kind.PETROL, s) && (s.is(com.jambonbeurre78.mdg.registry.ModTags.PORTABLE_FUELS) || GensetControllerBlockEntity.matches(Config.PORTABLE_FUELS.get(), s))) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private final ProcessControllerBlockEntity.Battery energy = new ProcessControllerBlockEntity.Battery(BUFFER);
    /** FE port: out only. */
    private final IEnergyStorage energyOut = new IEnergyStorage() {
        @Override public int receiveEnergy(int max, boolean sim) { return 0; }
        @Override public int extractEnergy(int max, boolean sim) {
            int n = Math.min(max, energy.getEnergyStored());
            if (!sim) energy.use(n);
            return n;
        }
        @Override public int getEnergyStored() { return energy.getEnergyStored(); }
        @Override public int getMaxEnergyStored() { return BUFFER; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return false; }
    };
    private double burnFrac;
    private boolean running, enabled = true;
    @Nullable private Object sound;

    public PortableGensetBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PORTABLE_GENSET.get(), pos, state);
    }

    private BlockPos auxPos() { return worldPosition.relative(PortableGensetBlock.toOther(getBlockState())); }

    /** Capabilities, asked on either half. */
    @Nullable
    public IFluidHandler fluid(BlockPos at, @Nullable Direction side) {
        return at.equals(worldPosition) && side == side(Direction.WEST) ? fuel : null;
    }

    @Nullable
    public IEnergyStorage energy(BlockPos at, @Nullable Direction side) {
        return at.equals(auxPos()) && side == side(Direction.EAST) ? energyOut : null;
    }

    public void loadFuel(@Nullable SimpleFluidContent content) {
        if (content != null && !content.isEmpty()) fuel.setFluid(content.copy());
        setChanged();
    }

    public SimpleFluidContent fuelContent() { return SimpleFluidContent.copyOf(fuel.getFluid()); }

    /** /mdg fuel: fills the tank with the first installed fluid it accepts. */
    public boolean fillWithAnyFuel() {
        for (var fl : net.minecraft.core.registries.BuiltInRegistries.FLUID) {
            if (fl == net.minecraft.world.level.material.Fluids.EMPTY || !fl.isSource(fl.defaultFluidState())) continue;
            if (fuel.fill(new FluidStack(fl, TANK), IFluidHandler.FluidAction.EXECUTE) > 0) return true;
        }
        return false;
    }

    public void toggle() {
        enabled = !enabled;
        setChanged();
    }

    @Override
    protected void tickServer() {
        int fe = Config.PORTABLE_FE.get();
        running = false;
        if (enabled && !fuel.isEmpty() && energy.getEnergyStored() + fe <= BUFFER) {
            double use = fe / (FuelEnergy.of(fuel.getFluid()) * Config.PORTABLE_EFFICIENCY.get() * com.jambonbeurre78.mdg.genset.FuelTable.efficiency(fuel.getFluid(), com.jambonbeurre78.mdg.genset.MachineType.Kind.PETROL));
            burnFrac += use;
            int whole = (int) burnFrac;
            if (whole > 0) {
                burnFrac -= whole;
                fuel.drain(whole, IFluidHandler.FluidAction.EXECUTE);
            }
            energy.set(energy.getEnergyStored() + fe);
            running = true;
            setChanged();
        }
        // push to the block in front of the FE port
        if (level != null) {
            Direction out = side(Direction.EAST);
            var h = com.jambonbeurre78.mdg.compat.gt.GtEnergy.target(level, auxPos().relative(out), out.getOpposite());
            if (h != null) energy.use(h.receiveEnergy(energy.getEnergyStored(), false));
        }
    }

    @Override
    public void clientTick() {
        if (level == null) return;
        if (running && level.random.nextInt(4) == 0) {
            Vec3 c = Vec3.atCenterOf(worldPosition);
            level.addParticle(ParticleTypes.SMOKE, c.x + (level.random.nextDouble() - 0.5) * 0.4, c.y + 0.5, c.z, 0, 0.04, 0);
        }
        ClientSound.tick(this, running);
    }

    /** Client only: keeps the loop going while running. */
    private static final class ClientSound {
        static void tick(PortableGensetBlockEntity be, boolean running) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            LoopSound s = (LoopSound) be.sound;
            if (running) {
                if (s == null || !LoopSound.playing(s)) {
                    var ev = ModSounds.get("petrol3.run_noload_loop");
                    if (ev == null) return;
                    s = new LoopSound(ev, Vec3.atCenterOf(be.worldPosition), 0.8f, true, true);
                    s.bind(be).setPitch(1.15f);
                    mc.getSoundManager().play(s);
                    be.sound = s;
                }
            } else if (s != null) {
                s.fadeOut();
                be.sound = null;
            }
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide && sound instanceof LoopSound s) s.stopNow();
    }

    /** Client: the chunk goes away without the block entity being removed: stop the sound. */
    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && level.isClientSide) {
            if (sound instanceof LoopSound s) s.stopNow();
        }
    }

    @Override
    public boolean active() { return running; }

    public FluidTank fuelTank() { return fuel; }

    public int energyStored() { return energy.getEnergyStored(); }

    @Override
    public List<Component> statusLines() {
        FluidStack f = fuel.getFluid();
        return List.of(Component.translatable("status.mekanismdieselgenerators.portable",
                Component.translatable(running ? "status.mekanismdieselgenerators.on"
                        : enabled ? "status.mekanismdieselgenerators.waiting" : "status.mekanismdieselgenerators.off"),
                f.isEmpty() ? Component.translatable("gui.mekanismdieselgenerators.empty") : f.getHoverName(),
                f.getAmount(), TANK, energy.getEnergyStored(),
                String.format(Locale.ROOT, "%.2f", f.isEmpty() ? 0 : Config.PORTABLE_FE.get() / (FuelEnergy.of(f) * Config.PORTABLE_EFFICIENCY.get() * com.jambonbeurre78.mdg.genset.FuelTable.efficiency(f, com.jambonbeurre78.mdg.genset.MachineType.Kind.PETROL)))));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("Fuel", fuel.writeToNBT(reg, new CompoundTag()));
        tag.putInt("Energy", energy.getEnergyStored());
        tag.putDouble("Burn", burnFrac);
        tag.putBoolean("Running", running);
        tag.putBoolean("Enabled", enabled);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        fuel.readFromNBT(reg, tag.getCompound("Fuel"));
        energy.set(tag.getInt("Energy"));
        burnFrac = tag.getDouble("Burn");
        running = tag.getBoolean("Running");
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
    }
}
