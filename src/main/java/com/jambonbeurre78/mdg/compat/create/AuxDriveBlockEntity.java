package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.pipe.FluidPipeBlock;
import com.jambonbeurre78.mdg.pipe.FluidPipeNetwork;
import com.jambonbeurre78.mdg.registry.ModFluids;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A pump or a compressor turned by a Create shaft. Its throughput follows the shaft speed (rate at 256 rpm, nothing
 * under 8 rpm) and it loads the shaft with its torque only while it works (a tenth when idle), checked once a second.
 * Pump: draws from the block at its inlet (a tank, a water source block, or through our pipes from the tanks they reach)
 * into a small buffer, which leaves by its outlet (pushed into a tank or machine there; pipes take it as from any
 * outlet). Compressor: compressed air into its buffer, out by its outlet the same way.
 */
public class AuxDriveBlockEntity extends KineticBlockEntity {
    private static final float IDLE = 0.1f;
    final FluidTank buffer = new FluidTank(8000) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private boolean working;
    private boolean stressDirty, updatingStress;
    private float pushedStress = -1f;
    private int stressTimer;
    /** Game tests: scales the load to put the shaft right at its stress limit. */
    public float testScale = 1f;
    /** A PLC or a computer that supervises the pump can stop it (MachineInfo RUN): the shaft turns, nothing moves. */
    public final com.jambonbeurre78.mdg.api.Remote remote = new com.jambonbeurre78.mdg.api.Remote();
    /** Client: the machine's sound. */
    private Object hum;
    private int movedThisSecond, perTick, timer;

    /** The outlet: gives what is in the buffer, takes nothing (pipes see an outlet). */
    public final IFluidHandler outlet = new Port() {
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int tank) { return buffer.getFluid(); }
        @Override public int getTankCapacity(int tank) { return buffer.getCapacity(); }
        @Override public boolean isFluidValid(int tank, FluidStack stack) { return false; }
        @Override public int fill(FluidStack resource, FluidAction action) { return 0; }
        @Override public FluidStack drain(FluidStack resource, FluidAction action) { return buffer.drain(resource, action); }
        @Override public FluidStack drain(int maxDrain, FluidAction action) { return buffer.drain(maxDrain, action); }
    };

    /** The pump's inlet: takes what is pushed in (an outlet port through pipes), gives nothing. */
    public final IFluidHandler inlet = new Port() {
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int tank) { return buffer.getFluid(); }
        @Override public int getTankCapacity(int tank) { return buffer.getCapacity(); }
        @Override public boolean isFluidValid(int tank, FluidStack stack) { return buffer.isFluidValid(stack); }
        @Override public int fill(FluidStack resource, FluidAction action) {
            // pushed in by pipes: an empty pump takes only what its delivery side can take
            if (buffer.isEmpty() && !resource.isEmpty() && !deliverable(resource)) return 0;
            return buffer.fill(resource, action);
        }
        @Override public FluidStack drain(FluidStack resource, FluidAction action) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int maxDrain, FluidAction action) { return FluidStack.EMPTY; }
    };

    /** Inlet and outlet: pipes know them as this pump's (see PumpPort). */
    private abstract class Port implements IFluidHandler, com.jambonbeurre78.mdg.pipe.PumpPort {
        @Override public BlockPos pumpPos() { return worldPosition; }
    }

    public AuxDriveBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public AuxMachine machine() {
        return getBlockState().getBlock() instanceof AuxDriveBlock b ? b.machine : AuxMachine.PUMP;
    }

    private Direction shaft() { return getBlockState().getValue(AuxDriveBlock.FACING); }

    private BlockPos origin() { return AuxMachine.origin(worldPosition, shaft()); }

    /** The block in front of a port cell's face, and the face of it that looks at the port. */
    @Nullable
    private BlockPos portCell(int[] c) {
        if (c == null) return null;
        return machine().single() ? worldPosition : AuxMachine.cellPos(origin(), AuxMachine.cell(c[0], c[1], c[2]), shaft());
    }

    public Direction inletSide() { return AuxMachine.turn(reversed ? machine().outletFace : machine().inletFace, shaft()); }

    public Direction outletSide() { return AuxMachine.turn(reversed ? machine().inletFace : machine().outletFace, shaft()); }

    /** A one-block pump piped the other way round (the refinery site's isomerisation feed pump, set at placement): suction
     *  and discharge swap faces (its impeller turned round, the motor stays where it is). */
    private boolean reversed;

    public boolean reversed() { return reversed; }

    public void setReversed(boolean r) {
        if (!machine().single() || reversed == r) return;
        reversed = r;
        setChanged();
        if (level != null) level.invalidateCapabilities(worldPosition);
    }

    public boolean isInlet(BlockPos cell, @Nullable Direction side) {
        BlockPos p = portCell(machine().inlet);
        return p != null && p.equals(cell) && (side == null || side == inletSide());
    }

    public boolean isOutlet(BlockPos cell, @Nullable Direction side) {
        BlockPos p = portCell(machine().outlet);
        return p != null && p.equals(cell) && (side == null || side == outletSide());
    }

    /**
     * SU per rpm. A centrifugal pump's torque grows as the square of its speed (its power as the cube): half speed, a
     * quarter of the torque. The compressor's piston torque does not depend on the speed.
     */
    @Override
    public float calculateStressApplied() {
        // the theoretical speed (not getSpeed(), which drops to 0 when overstressed) and in steps of 1/16: the load must
        // not depend on the overstress it causes, or the network flips every tick
        float speed = Math.round(Math.min(1f, Math.abs(getTheoreticalSpeed()) / 256f) * 16f) / 16f;
        float k = machine().pump() ? Math.max(0.05f, speed * speed) : 1f;
        float s = machine().impact * testScale * k * (working ? 1 : IDLE);
        lastStressApplied = s;
        return s;
    }

    @Override
    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        stressDirty = true;   // handled in tick(): never update the network from inside its own update
    }

    /** Pushes the load to the network once, guarded against re-entry from the network's own callbacks. */
    private void pushStress() {
        if (updatingStress || !hasNetwork() || !getOrCreateNetwork().members.containsKey(this)) return;   // never join a network by ourselves (double count after a reload)
        updatingStress = true;
        try {
            float s = calculateStressApplied();
            pushedStress = s;
            getOrCreateNetwork().updateStressFor(this, s);
        } finally {
            updatingStress = false;
        }
    }

    /** Test hook: the load last given to the network. */
    public float pushedStress() { return pushedStress; }

    @Override
    public void tick() {
        super.tick();
        if (level != null && level.isClientSide) {
            if (hum == null) hum = new com.jambonbeurre78.mdg.client.MachineHum(
                    "refinery." + (machine().pump() ? "pump" : "compressor") + ".", 0.6f).owner(this);
            ((com.jambonbeurre78.mdg.client.MachineHum) hum).tick(net.minecraft.world.phys.Vec3.atCenterOf(worldPosition),
                    working && Math.abs(getSpeed()) >= 8);
            return;
        }
        if (level == null) return;
        if ((level.getGameTime() + worldPosition.asLong()) % 40 == 0) NetworkHeal.heal(level, this);
        if (stressDirty && machine().pump() && ++stressTimer >= 10) {
            stressTimer = 0;
            stressDirty = false;
            float s = calculateStressApplied();
            if (Math.abs(s - pushedStress) > 0.02f * Math.max(s, pushedStress)) pushStress();
        }
        float rpm = Math.abs(getSpeed());
        int rate = rpm < 8 || remote.stopped(level) ? 0 : Math.round(machine().rate * Math.min(256f, rpm) / 256f);
        int moved = 0;
        if (rate > 0) moved = machine().pump() ? draw(rate) : compress(rate);
        movedThisSecond += moved;
        push();
        if (++timer >= 20) {
            timer = 0;
            perTick = movedThisSecond / 20;
            boolean want = movedThisSecond > 0 || (rate > 0 && buffer.getSpace() > 0 && canDraw());
            movedThisSecond = 0;
            if (want != working) {
                working = want;
                pushStress();
                sendData();
            }
        }
    }

    private int compress(int rate) {
        return buffer.fill(new FluidStack(ModFluids.COMPRESSED_AIR.get(), rate), IFluidHandler.FluidAction.EXECUTE);
    }

    /** Whether something can be drawn at the inlet right now (keeps the pump loaded while it runs against a full outlet). */
    private boolean canDraw() {
        return machine() == AuxMachine.COMPRESSOR;
    }

    private int draw(int rate) {
        int room = Math.min(rate, buffer.getSpace());
        if (room <= 0 || level == null) return 0;
        BlockPos cell = portCell(machine().inlet);
        Direction side = inletSide();
        BlockPos src = cell.relative(side);
        if (!level.hasChunkAt(src)) return 0;
        BlockState ss = level.getBlockState(src);
        FluidStack want = buffer.getFluid();
        // water source block: water as long as it stands there
        FluidState fs = level.getFluidState(src);
        if (fs.isSource() && fs.getType() == Fluids.WATER && (want.isEmpty() || want.getFluid() == Fluids.WATER)) {
            return buffer.fill(new FluidStack(Fluids.WATER, room), IFluidHandler.FluidAction.EXECUTE);
        }
        FluidStack got;
        if (ss.getBlock() instanceof FluidPipeBlock) {
            // an empty pump primes only with a fluid its delivery side takes: never stuck full of something nobody wants
            got = FluidPipeNetwork.drainFor(level, src, worldPosition, cell, room, want, IFluidHandler.FluidAction.EXECUTE, this::deliverable);
        } else {
            IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, src, side.getOpposite());
            if (h == null) return 0;
            got = want.isEmpty() ? h.drain(room, IFluidHandler.FluidAction.EXECUTE) : h.drain(want.copyWithAmount(room), IFluidHandler.FluidAction.EXECUTE);
        }
        if (got.isEmpty()) return 0;
        return buffer.fill(got, IFluidHandler.FluidAction.EXECUTE);
    }

    /** Whether the outlet side (a pipe network, or the block right there) would take this fluid. */
    private boolean deliverable(FluidStack f) {
        if (level == null) return false;
        BlockPos cell = portCell(machine().outlet);
        Direction side = outletSide();
        BlockPos dst = cell.relative(side);
        if (!level.hasChunkAt(dst)) return false;
        if (level.getBlockState(dst).getBlock() instanceof FluidPipeBlock) return FluidPipeNetwork.accepts(level, dst, cell, f);
        IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, dst, side.getOpposite());
        return h != null && FluidPipeNetwork.takes(h, f);
    }

    /** Into a tank or machine right at the outlet (pipes there draw from the outlet by themselves). */
    private void push() {
        if (buffer.isEmpty() || level == null) return;
        BlockPos cell = portCell(machine().outlet);
        Direction side = outletSide();
        BlockPos dst = cell.relative(side);
        if (!level.hasChunkAt(dst) || level.getBlockState(dst).getBlock() instanceof FluidPipeBlock) return;
        IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, dst, side.getOpposite());
        if (h == null) return;
        int n = h.fill(buffer.getFluid().copy(), IFluidHandler.FluidAction.EXECUTE);
        if (n > 0) buffer.drain(n, IFluidHandler.FluidAction.EXECUTE);
    }

    public Component status() {
        FluidStack f = buffer.getFluid();
        return Component.translatable("message.mekanismdieselgenerators.aux." + machine().name().toLowerCase(),
                Math.round(Math.abs(getSpeed())), perTick, f.isEmpty() ? Component.literal("-") : f.getHoverName(), f.getAmount(),
                Math.round(calculateStressApplied() * Math.abs(getSpeed())));
    }

    public int perTick() { return perTick; }

    public boolean working() { return working; }

    public FluidTank buffer() { return buffer; }

    @Override
    public void remove() {
        super.remove();
        if (level != null && level.isClientSide && hum != null) ((com.jambonbeurre78.mdg.client.MachineHum) hum).stop();
    }

    /** Client: the chunk goes away without the block entity being removed: stop the sound. */
    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && level.isClientSide) {
            if (hum != null) ((com.jambonbeurre78.mdg.client.MachineHum) hum).stop();
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.literal("    ").append(status()));
        super.addToGoggleTooltip(tooltip, sneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        remote.save(tag);
        super.write(tag, registries, clientPacket);
        tag.put("Buffer", buffer.writeToNBT(registries, new CompoundTag()));
        tag.putBoolean("Working", working);
        if (reversed) tag.putBoolean("Reversed", true);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        remote.load(tag);
        super.read(tag, registries, clientPacket);
        buffer.readFromNBT(registries, tag.getCompound("Buffer"));
        working = tag.getBoolean("Working");
        reversed = tag.getBoolean("Reversed");
    }
}
