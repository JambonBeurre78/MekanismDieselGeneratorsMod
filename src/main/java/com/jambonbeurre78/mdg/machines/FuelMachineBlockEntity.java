package com.jambonbeurre78.mdg.machines;

import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Bottom middle block of a fuel production machine: tanks, item slots, energy buffer and the batch in progress
 * ({@link FuelSpec}). Runs whenever it has its inputs, energy and room for the outputs; inputs and energy come in
 * through any port, each output leaves through its own port and is pushed into what is connected there.
 */
public class FuelMachineBlockEntity extends BlockEntity {
    public static final int TANK = 16000, ENERGY_CAP = 1000000, PUSH = 1000;
    /** Port modes besides an output index (or FuelSpec.ITEM_OUT): input (fluids, items, energy) or switched off. */
    public static final int MODE_OFF = -2, MODE_IN = -1;

    public static class Battery extends EnergyStorage {
        public Battery(int cap) { super(cap, cap, 0); }

        public void use(int n) { energy = Math.max(0, energy - n); }

        public void set(int n) { energy = Math.max(0, Math.min(capacity, n)); }

        /** Energy upgrades grow the buffer (Mekanism); the stored energy is kept within the new size. */
        public void resize(int cap) {
            capacity = maxReceive = cap;
            energy = Math.min(energy, cap);
        }
    }

    /** Mekanism-style upgrades: up to 8 of each, slot 0 speed, slot 1 energy. */
    public static final int MAX_UPGRADES = 8;

    public final FuelSpec spec;
    private final Battery energy = new Battery(ENERGY_CAP);
    private final List<FluidTank> ins = new ArrayList<>(), outs = new ArrayList<>();
    private final ItemStackHandler items;     // slot 0: item input, slot 1: item output
    private final ItemStackHandler upgrades;  // slot 0: speed upgrades, slot 1: energy upgrades
    private final int[] modes;                // per port of the spec, like Mekanism's side configuration
    private int progress, viewers, syncTimer;
    private boolean working, wasWorking;
    /** A PLC or a computer that supervises the machine can stop it (MachineInfo RUN). */
    public final com.jambonbeurre78.mdg.api.Remote remote = new com.jambonbeurre78.mdg.api.Remote();
    private String status = "idle";
    private float deposit = -1;               // oil pumpjack: share of crude under its chunk (OilDeposit)

    public FuelMachineBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FUEL_MACHINE.get(), pos, state);
        spec = FuelSpec.of(((FuelMachineBlock) state.getBlock()).id());
        for (FuelSpec.FluidIn in : spec.fluidIns())
            ins.add(new FluidTank(TANK, in::accepts) {
                @Override protected void onContentsChanged() { setChanged(); }
            });
        for (FuelSpec.FluidOut ignored : spec.fluidOuts())
            outs.add(new FluidTank(TANK) {
                @Override protected void onContentsChanged() { setChanged(); }
            });
        modes = spec.ports().stream().mapToInt(FuelSpec.Port::out).toArray();
        items = new ItemStackHandler(2) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) { return slot == 0 && spec.itemIn() != null && spec.itemIn().accepts(stack); }

            @Override
            protected void onContentsChanged(int slot) { setChanged(); }
        };
        upgrades = new ItemStackHandler(2) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return stack.is(slot == 0 ? com.jambonbeurre78.mdg.registry.ModTags.SPEED_UPGRADES : com.jambonbeurre78.mdg.registry.ModTags.ENERGY_UPGRADES);
            }

            @Override
            public int getSlotLimit(int slot) { return MAX_UPGRADES; }

            @Override
            protected void onContentsChanged(int slot) {
                applyUpgrades();
                setChanged();
                sync();
            }
        };
    }

    // ------------------------------------------------------------------ upgrades (Mekanism's formulas)
    /** Both upgrade slots (0 speed, 1 energy) for the menu. */
    public ItemStackHandler upgradeHandler() { return upgrades; }

    public int speedUpgrades() { return Math.min(MAX_UPGRADES, upgrades.getStackInSlot(0).getCount()); }

    public int energyUpgrades() { return Math.min(MAX_UPGRADES, upgrades.getStackInSlot(1).getCount()); }

    /** Ticks per batch: Mekanism's speed upgrades divide it by 10^(n/8) (10 x faster with 8). */
    public int ticksPerBatch() {
        return Math.max(1, (int) Math.round(spec.ticks() / Math.pow(10, speedUpgrades() / (double) MAX_UPGRADES)));
    }

    /** FE/t: x 10^((2 x speed - energy)/8), so each batch costs 10^((speed - energy)/8) of the base energy. */
    public int fePerTick() {
        return Math.max(1, (int) Math.ceil(spec.fePerTick()
                * Math.pow(10, (2 * speedUpgrades() - energyUpgrades()) / (double) MAX_UPGRADES)));
    }

    /** Energy buffer: x 10^(energy/8), like Mekanism. */
    public int energyCapacity() {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(ENERGY_CAP * Math.pow(10, energyUpgrades() / (double) MAX_UPGRADES)));
    }

    private void applyUpgrades() {
        energy.resize(energyCapacity());
        progress = Math.min(progress, ticksPerBatch() - 1);
    }

    // ------------------------------------------------------------------ getters for the screen
    public List<FluidTank> inputs() { return ins; }

    public List<FluidTank> outputs() { return outs; }

    public ItemStack itemIn() { return items.getStackInSlot(0); }

    /** Both item slots (0 in, 1 out) for the menu slots. */
    public ItemStackHandler itemHandler() { return items; }

    /** What a port does: MODE_IN, MODE_OFF, an output index or FuelSpec.ITEM_OUT. */
    public int mode(int port) { return port >= 0 && port < modes.length ? modes[port] : MODE_OFF; }

    /** The modes a port can take, in click order: input, each output, the item output, off. */
    public List<Integer> modeChoices() {
        List<Integer> l = new ArrayList<>();
        l.add(MODE_IN);
        for (int i = 0; i < outs.size(); i++) l.add(i);
        if (spec.itemOut() != null) l.add(FuelSpec.ITEM_OUT);
        l.add(MODE_OFF);
        return l;
    }

    /** Next (or previous) mode of a port; shows up on the pipes at once. */
    public void cyclePort(int port, boolean back) {
        if (port < 0 || port >= modes.length) return;
        List<Integer> c = modeChoices();
        int i = Math.max(0, c.indexOf(modes[port]));
        modes[port] = c.get(Math.floorMod(i + (back ? -1 : 1), c.size()));
        setChanged();
        sync();
        if (level != null) {
            Direction facing = getBlockState().getValue(FuelMachineBlock.FACING);
            BlockPos cell = Multiblock.toWorld(worldPosition, facing, spec.ports().get(port).cell());
            level.invalidateCapabilities(cell);
            level.updateNeighborsAt(cell, getBlockState().getBlock());
        }
    }

    public ItemStack itemOut() { return items.getStackInSlot(1); }

    public int energyStored() { return energy.getEnergyStored(); }

    public int energyCap() { return energy.getMaxEnergyStored(); }

    public double progress() { return progress / (double) ticksPerBatch(); }

    public boolean working() { return working; }

    /** Oil pumpjack: the deposit of its chunk, 0..1 (-1 for the other machines or before the first tick). */
    public float deposit() { return deposit; }

    /** idle, running, no_power, no_input, output_full */
    public String status() { return status; }

    public void addViewer() { viewers++; sync(); }

    public void removeViewer() { viewers = Math.max(0, viewers - 1); }

    // ------------------------------------------------------------------ sound (client)
    /** Client sound state: start sound, loop, ticks since the machine was last seen working. */
    Object startSound, loopSound;
    int startTicks, idleTicks;
    boolean soundOn;

    /** Client animation (oil pumpjack): crank angle in radians and speed 0..1, eased when starting and stopping. */
    public float animAngle, animSpeed, animAnglePrev;

    public void clientTick() {
        ClientSound.tick(this);
        animAnglePrev = animAngle;
        animSpeed += ((working ? 1f : 0f) - animSpeed) * 0.04f;
        animAngle += animSpeed * (float) (2 * Math.PI * 0.4 / 20.0);     // 0.4 stroke per second at full speed
        if (animAngle > 2 * Math.PI) { animAngle -= (float) (2 * Math.PI); animAnglePrev -= (float) (2 * Math.PI); }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) ClientSound.stop(this);
    }

    /** Client: the chunk goes away without the block entity being removed: stop the sound. */
    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && level.isClientSide) {
            ClientSound.stop(this);
        }
    }

    /** Client only: start sound, then the loop (faded in) while working; stop sound when it stops for 1 s. */
    private static final class ClientSound {
        static void tick(FuelMachineBlockEntity be) {
            var sm = net.minecraft.client.Minecraft.getInstance().getSoundManager();
            net.minecraft.world.phys.Vec3 at = net.minecraft.world.phys.Vec3.atCenterOf(be.worldPosition).add(0, 0.5, 0);
            float vol = 0.6f;
            String base = "fuel." + be.spec.id() + ".";
            be.idleTicks = be.working ? 0 : be.idleTicks + 1;
            boolean on = be.idleTicks < 20;
            if (on && !be.soundOn) {
                be.soundOn = true;
                be.startTicks = 50;
                var ev = com.jambonbeurre78.mdg.registry.ModSounds.get(base + "start");
                if (ev != null) {
                    var st = new com.jambonbeurre78.mdg.client.LoopSound(ev, at, vol, false, false);
                    sm.play(st);
                    be.startSound = st;
                }
            } else if (!on && be.soundOn) {
                be.soundOn = false;
                if (be.loopSound instanceof com.jambonbeurre78.mdg.client.LoopSound l) l.fadeOut();
                if (be.startSound instanceof com.jambonbeurre78.mdg.client.LoopSound st) st.fadeOut();
                be.loopSound = be.startSound = null;
                var ev = com.jambonbeurre78.mdg.registry.ModSounds.get(base + "stop");
                if (ev != null) sm.play(new com.jambonbeurre78.mdg.client.LoopSound(ev, at, vol, false, false));
            }
            if (!be.soundOn) return;
            if (be.startTicks > 0) { be.startTicks--; return; }
            if (!(be.loopSound instanceof com.jambonbeurre78.mdg.client.LoopSound l) || !com.jambonbeurre78.mdg.client.LoopSound.playing(l)) {
                var ev = com.jambonbeurre78.mdg.registry.ModSounds.get(base + "run_loop");
                if (ev == null) return;
                var loop = new com.jambonbeurre78.mdg.client.LoopSound(ev, at, vol, true, true);
                loop.bind(be);
                sm.play(loop);
                be.loopSound = loop;
            }
        }

        static void stop(FuelMachineBlockEntity be) {
            if (be.loopSound instanceof com.jambonbeurre78.mdg.client.LoopSound l) l.stopNow();
            if (be.startSound instanceof com.jambonbeurre78.mdg.client.LoopSound st) st.stopNow();
            be.loopSound = be.startSound = null;
        }
    }

    // ------------------------------------------------------------------ tick
    public void serverTick() {
        if (spec.pumpsOil() && deposit < 0 && level instanceof net.minecraft.server.level.ServerLevel sl)
            deposit = OilDeposit.richness(sl, worldPosition);
        String why = check();
        working = why == null;
        if (working) {
            energy.use(fePerTick());
            if (++progress >= ticksPerBatch()) {
                progress = 0;
                finish();
            }
            status = "running";
        } else {
            status = why;
        }
        push();
        if (working != wasWorking || ++syncTimer >= (viewers > 0 ? 4 : 40)) {
            wasWorking = working;
            sync();
        }
    }

    /** Null when a batch can go on, else why not. */
    @Nullable
    private String check() {
        if (remote.stopped(level)) return "remote_stop";
        if (spec.pumpsOil() && deposit <= 0) return "no_deposit";
        for (int i = 0; i < ins.size(); i++)
            if (ins.get(i).getFluidAmount() < spec.fluidIns().get(i).amount()) return "no_input";
        if (spec.itemIn() != null && items.getStackInSlot(0).getCount() < spec.itemIn().count()) return "no_input";
        for (int i = 0; i < outs.size(); i++) {
            FuelSpec.FluidOut o = spec.fluidOuts().get(i);
            FluidTank t = outs.get(i);
            if (t.fill(new FluidStack(o.fluid(), o.amount()), IFluidHandler.FluidAction.SIMULATE) < o.amount()) return "output_full";
        }
        if (spec.itemOut() != null) {
            ItemStack out = items.getStackInSlot(1);
            if (!out.isEmpty() && (!out.is(spec.itemOut().item().get()) || out.getCount() + spec.itemOut().count() > out.getMaxStackSize()))
                return "output_full";
        }
        if (energy.getEnergyStored() < fePerTick()) return "no_power";
        return null;
    }

    private void finish() {
        for (int i = 0; i < ins.size(); i++) ins.get(i).drain(spec.fluidIns().get(i).amount(), IFluidHandler.FluidAction.EXECUTE);
        if (spec.itemIn() != null) items.extractItem(0, spec.itemIn().count(), false);
        for (int i = 0; i < outs.size(); i++) {
            FuelSpec.FluidOut o = spec.fluidOuts().get(i);
            int amount = spec.pumpsOil() ? Math.max(1, Math.round(o.amount() * deposit)) : o.amount();
            outs.get(i).fill(new FluidStack(o.fluid(), amount), IFluidHandler.FluidAction.EXECUTE);
        }
        if (spec.itemOut() != null) {
            ItemStack out = items.getStackInSlot(1);
            if (out.isEmpty()) items.setStackInSlot(1, new ItemStack(spec.itemOut().item().get(), spec.itemOut().count()));
            else out.grow(spec.itemOut().count());
            setChanged();
        }
    }

    /** Each output port pushes its product into the neighbour on its face (pipes, tanks, chests). */
    private void push() {
        if (level == null || !(getBlockState().getBlock() instanceof FuelMachineBlock)) return;
        Direction facing = getBlockState().getValue(FuelMachineBlock.FACING);
        for (int pi = 0; pi < spec.ports().size(); pi++) {
            FuelSpec.Port port = spec.ports().get(pi);
            int mode = modes[pi];
            if (mode < 0) continue;
            BlockPos cell = Multiblock.toWorld(worldPosition, facing, port.cell());
            Direction face = Multiblock.toWorld(facing, port.face());
            BlockPos n = cell.relative(face);
            if (!level.hasChunkAt(n)) continue;
            if (mode == FuelSpec.ITEM_OUT) {
                ItemStack out = items.getStackInSlot(1);
                if (out.isEmpty()) continue;
                IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, n, face.getOpposite());
                if (h == null) continue;
                ItemStack left = out.copy();
                for (int s = 0; s < h.getSlots() && !left.isEmpty(); s++) left = h.insertItem(s, left, false);
                if (left.getCount() != out.getCount()) items.setStackInSlot(1, left);
            } else {
                if (mode >= outs.size()) continue;
                FluidTank t = outs.get(mode);
                if (t.isEmpty()) continue;
                IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, n, face.getOpposite());
                if (h == null || h == portFluid(pi)) continue;
                FluidStack offer = t.drain(PUSH, IFluidHandler.FluidAction.SIMULATE);
                int took = h.fill(offer, IFluidHandler.FluidAction.EXECUTE);
                if (took > 0) t.drain(took, IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }

    // ------------------------------------------------------------------ ports (capabilities)
    /** Index of the port at a world cell and side that is not switched off, or -1. */
    public int portAt(BlockPos cellPos, Direction side) {
        Direction facing = getBlockState().getValue(FuelMachineBlock.FACING);
        for (int i = 0; i < spec.ports().size(); i++) {
            FuelSpec.Port p = spec.ports().get(i);
            if (Multiblock.toWorld(worldPosition, facing, p.cell()).equals(cellPos) && Multiblock.toWorld(facing, p.face()) == side)
                return modes[i] == MODE_OFF ? -1 : i;
        }
        return -1;
    }

    private final java.util.Map<Integer, IFluidHandler> fluidViews = new java.util.HashMap<>();

    /** Fluids of a port: an input port fills any input tank that takes the fluid, an output port drains its output. */
    public IFluidHandler portFluid(int port) {
        return fluidViews.computeIfAbsent(port, p -> new IFluidHandler() {
            private List<FluidTank> all() {
                List<FluidTank> l = new ArrayList<>(ins);
                l.addAll(outs);
                return l;
            }

            @Override public int getTanks() { return ins.size() + outs.size(); }

            @Override public FluidStack getFluidInTank(int tank) { return all().get(tank).getFluid(); }

            @Override public int getTankCapacity(int tank) { return TANK; }

            @Override public boolean isFluidValid(int tank, FluidStack stack) { return modes[p] == MODE_IN && tank < ins.size() && ins.get(tank).isFluidValid(stack); }

            @Override
            public int fill(FluidStack resource, FluidAction action) {
                if (modes[p] != MODE_IN) return 0;
                for (FluidTank t : ins) {
                    if (!t.isFluidValid(resource)) continue;
                    if (!t.isEmpty() && !FluidStack.isSameFluidSameComponents(t.getFluid(), resource)) continue;
                    return t.fill(resource, action);
                }
                return 0;
            }

            @Override
            public FluidStack drain(FluidStack resource, FluidAction action) {
                int out = modes[p];
                if (out < 0 || out >= outs.size()) return FluidStack.EMPTY;
                FluidTank t = outs.get(out);
                return FluidStack.isSameFluidSameComponents(t.getFluid(), resource) ? t.drain(resource, action) : FluidStack.EMPTY;
            }

            @Override
            public FluidStack drain(int max, FluidAction action) {
                int out = modes[p];
                if (out < 0 || out >= outs.size()) return FluidStack.EMPTY;
                return outs.get(out).drain(max, action);
            }
        });
    }

    /** Energy in through every port. */
    public final IEnergyStorage energyIn = new IEnergyStorage() {
        @Override public int receiveEnergy(int max, boolean sim) { return energy.receiveEnergy(max, sim); }

        @Override public int extractEnergy(int max, boolean sim) { return 0; }

        @Override public int getEnergyStored() { return energy.getEnergyStored(); }

        @Override public int getMaxEnergyStored() { return energy.getMaxEnergyStored(); }

        @Override public boolean canExtract() { return false; }

        @Override public boolean canReceive() { return true; }
    };

    /** Items of a port: the item input through input ports, the item output (press cake) through its output port. */
    public IItemHandler portItems(int port) {
        return new IItemHandler() {
            private boolean in() { return modes[port] == MODE_IN; }

            private boolean out() { return modes[port] == FuelSpec.ITEM_OUT; }

            @Override public int getSlots() { return 2; }

            @Override public ItemStack getStackInSlot(int slot) { return items.getStackInSlot(slot); }

            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean sim) { return slot == 0 && in() ? items.insertItem(0, stack, sim) : stack; }

            @Override public ItemStack extractItem(int slot, int amount, boolean sim) { return slot == 1 && out() ? items.extractItem(1, amount, sim) : ItemStack.EMPTY; }

            @Override public int getSlotLimit(int slot) { return 64; }

            @Override public boolean isItemValid(int slot, ItemStack stack) { return slot == 0 && in() && items.isItemValid(0, stack); }
        };
    }

    /** Shift-click from the screen: into the item input. */
    public ItemStack insertFromPlayer(ItemStack stack) { return spec.itemIn() == null ? stack : items.insertItem(0, stack, false); }

    // ------------------------------------------------------------------ save / sync
    private void sync() {
        syncTimer = 0;
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        remote.save(tag);
        tag.putInt("Energy", energy.getEnergyStored());
        tag.put("Items", items.serializeNBT(reg));
        tag.put("Upgrades", upgrades.serializeNBT(reg));
        ListTag li = new ListTag(), lo = new ListTag();
        for (FluidTank t : ins) li.add(t.writeToNBT(reg, new CompoundTag()));
        for (FluidTank t : outs) lo.add(t.writeToNBT(reg, new CompoundTag()));
        tag.put("In", li);
        tag.put("Out", lo);
        tag.putInt("Progress", progress);
        tag.putBoolean("Working", working);
        tag.putString("Status", status);
        tag.putIntArray("Ports", modes);
        tag.putFloat("Deposit", deposit);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        remote.load(tag);
        if (tag.contains("Upgrades")) upgrades.deserializeNBT(reg, tag.getCompound("Upgrades"));
        energy.resize(energyCapacity());
        energy.set(tag.getInt("Energy"));
        if (tag.contains("Items")) items.deserializeNBT(reg, tag.getCompound("Items"));
        ListTag li = tag.getList("In", 10), lo = tag.getList("Out", 10);
        for (int i = 0; i < ins.size() && i < li.size(); i++) ins.get(i).readFromNBT(reg, li.getCompound(i));
        for (int i = 0; i < outs.size() && i < lo.size(); i++) outs.get(i).readFromNBT(reg, lo.getCompound(i));
        progress = tag.getInt("Progress");
        working = tag.getBoolean("Working");
        status = tag.contains("Status") ? tag.getString("Status") : "idle";
        deposit = tag.contains("Deposit") ? tag.getFloat("Deposit") : -1;
        int[] pm = tag.getIntArray("Ports");
        if (pm.length == modes.length) System.arraycopy(pm, 0, modes, 0, pm.length);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        saveAdditional(t, reg);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    /** /mdg fuel: full energy, each input tank filled with the first installed fluid it takes, inputs items. */
    public void demoFill() {
        energy.set(energyCapacity());
        for (int i = 0; i < ins.size(); i++) {
            FuelSpec.FluidIn in = spec.fluidIns().get(i);
            for (var f : net.minecraft.core.registries.BuiltInRegistries.FLUID) {
                if (!f.isSource(f.defaultFluidState())) continue;
                FluidStack st = new FluidStack(f, TANK);
                if (in.accepts(st)) { ins.get(i).setFluid(st); break; }
            }
        }
        if (spec.itemIn() != null) {
            for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
                ItemStack st = new ItemStack(item, 64);
                if (spec.itemIn().accepts(st)) { items.setStackInSlot(0, st); break; }
            }
        }
        setChanged();
        sync();
    }

    /** Test hook: energy straight into the buffer. */
    public void testCharge() { energy.set(energyCapacity()); }

    /** The machine is broken: what it holds (items, upgrades) falls out, once. */
    public void dropContents() {
        if (level == null) return;
        for (ItemStackHandler h : List.of(items, upgrades))
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack st = h.getStackInSlot(i);
                if (st.isEmpty()) continue;
                net.minecraft.world.level.block.Block.popResource(level, worldPosition, st.copy());
                h.setStackInSlot(i, ItemStack.EMPTY);
            }
    }

    public IItemHandler itemsForTest() { return items; }
}
