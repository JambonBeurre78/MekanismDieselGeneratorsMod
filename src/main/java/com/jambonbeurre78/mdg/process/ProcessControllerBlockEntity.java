package com.jambonbeurre78.mdg.process;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.datamaps.builtin.Compostable;
import net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Controller of a process multiblock (formed like the engines, see Multiblock):
 * - digester (fermenter): compostable items + water, slow digestion -> methane, pushed out of the gas port;
 * - small cooling tower: hot water in, cold water out, fan on FE (a quarter of the flow without it);
 * - refinery separator (desalter): crude oil in, desalted crude and oil sludge out, its bowl turned by a Create shaft.
 */
public class ProcessControllerBlockEntity extends BlockEntity implements MotorHost, Drainable {
    public static final int ENERGY_CAP = 20000;

    public final MachineType type;
    /** Energy buffer: filled through the energy port (in only), used by the machine. */
    public static class Battery extends EnergyStorage {
        public Battery(int cap) { super(cap, cap, 0); }

        public void use(int n) { energy = Math.max(0, energy - n); }

        public void set(int n) { energy = Math.max(0, Math.min(capacity, n)); }
    }

    /** Energy made inside the machine (the turbine set's generator): out only. */
    public static class OutBuffer extends EnergyStorage {
        public OutBuffer(int cap) { super(cap, 0, cap); }

        public void add(int n) { energy = Math.max(0, Math.min(capacity, energy + n)); }

        public void set(int n) { energy = Math.max(0, Math.min(capacity, n)); }
    }

    private final Battery energy;
    /** Energy port: in only. */
    public final IEnergyStorage energyIn;
    /** Steam turbine-generator set: what it generated and has not sent yet (out only, its energy port). */
    private final OutBuffer generated;
    public final IEnergyStorage energyOut;
    /** Turbine set: FE made last tick, whether its exhaust went to a condenser (else vented, back pressure). */
    private int feMade;
    private boolean condensing;
    /** Boiler: its fan ran on FE this tick (no shaft turning). */
    private boolean fanOnFe;

    // ------------------------------------------------------------------ digester
    private final ItemStackHandler items = new ItemStackHandler(1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) { return compostChance(stack) > 0; }

        @Override
        protected void onContentsChanged(int slot) { setChanged(); }
    };
    public final IItemHandler itemPort = items;
    private final FluidTank water = new FluidTank(8000, s -> s.is(FluidTags.WATER) && !s.is(ModFluids.HOT_WATER_TAG)) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private final FluidTank gas = new FluidTank(8000) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    /** Methane still to come from the matter being digested (mB). */
    private double pending;
    private double gasFrac;
    private int feedTimer;

    // ------------------------------------------------------------------ small cooling tower
    private final FluidTank hot = new FluidTank(8000, s -> s.is(ModFluids.HOT_WATER_TAG)) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private final FluidTank cold = new FluidTank(8000, s -> s.is(FluidTags.WATER) && !s.is(ModFluids.HOT_WATER_TAG)) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };

    // ------------------------------------------------------------------ separator (refinery desalter)
    private final FluidTank crude = new FluidTank(16000, s -> s.is(com.jambonbeurre78.mdg.registry.ModTags.SEPARATOR_FEED)
            || s.getFluid() == ModFluids.CRUDE_OIL.source().get()) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private final FluidTank desalted = new FluidTank(16000) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private final FluidTank sludge = new FluidTank(8000) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    public final IFluidHandler crudeIn = new OneWayFluid(crude, true, false), desaltedOut = new OneWayFluid(desalted, false, true),
            sludgeOut = new OneWayFluid(sludge, false, true);
    /** Shaft speed reported by the Create drive end (ShaftInputBlockEntity), its age in ticks, overstressed network. */
    private float shaftRpm;
    private int shaftAge = 99;
    private boolean shaftStalled;
    private double sludgeFrac;

    // ------------------------------------------------------------------ refinery units (RefineryUnit table)
    @Nullable public final RefineryUnit unit;
    /** One tank per slot (null for an item output; the store and the vacuum pump share slot 0's tank). */
    private final FluidTank[] rTanks;
    private final IFluidHandler[] rViews;
    private final double[] rFrac;
    private final ItemStackHandler rItems = new ItemStackHandler(1) {
        @Override
        protected void onContentsChanged(int slot) { setChanged(); }
    };
    /** Item output port: take only. */
    public final IItemHandler refineryItemsOut = new IItemHandler() {
        @Override public int getSlots() { return 1; }
        @Override public ItemStack getStackInSlot(int slot) { return rItems.getStackInSlot(0); }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return stack; }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return rItems.extractItem(0, amount, simulate); }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return false; }
    };
    private int flareTimer;
    /** Item input of a unit (sulphur granulator): put in through its item input port. */
    private final ItemStackHandler rItemsIn = new ItemStackHandler(1) {
        @Override
        protected void onContentsChanged(int slot) { setChanged(); }
    };
    /** Item input port: insert only, the items the unit takes. */
    public final IItemHandler refineryItemsIn = new IItemHandler() {
        @Override public int getSlots() { return 1; }
        @Override public ItemStack getStackInSlot(int slot) { return rItemsIn.getStackInSlot(0); }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return isItemValid(slot, stack) ? rItemsIn.insertItem(0, stack, simulate) : stack;
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public int getSlotLimit(int slot) { return 64; }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            if (unit == null) return false;
            for (RefineryUnit.Slot sl : unit.slots())
                if (sl.input() && sl.isItem() && itemMatches(sl.accepts(), stack)) return true;
            return false;
        }
    };

    private static boolean itemMatches(List<String> accepts, ItemStack stack) {
        if (stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        for (String a : accepts) {
            if (a.startsWith("#")) {
                if (stack.is(TagKey.create(Registries.ITEM, ResourceLocation.parse(a.substring(1))))) return true;
            } else if (id.toString().equals(a)) return true;
        }
        return false;
    }

    /** In-only / out-only views of the tanks for the ports. */
    public final IFluidHandler fluidIn, gasOut, hotIn, coldOut;
    /** The synchronous motor's cooler works the other way round: cold water in, hot water out. */
    public final IFluidHandler coldIn, hotOut;
    /** Share of the cooling water the synchronous motor's cooler got last tick (1 = enough). */
    private float coolerShare = 1;

    private boolean working;
    private boolean powered;
    private double rateNow;
    private int viewers, syncTimer;

    public ProcessControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PROCESS_CONTROLLER.get(), pos, state);
        this.type = state.getBlock() instanceof FormedPartBlock fp ? fp.type : MachineType.DIGESTER;
        // the motor buffers a second of its rated input
        RefineryUnit ru = RefineryUnit.of(type);
        int cap = type.isMotor() ? Math.max(ENERGY_CAP, motorMaxFe(type) * 20) : ru != null ? Math.max(ENERGY_CAP, ru.fe() * 40) : ENERGY_CAP;
        this.energy = new Battery(cap) {
            @Override
            public int receiveEnergy(int max, boolean sim) {
                int r = super.receiveEnergy(max, sim);
                if (r > 0 && !sim) setChanged();
                return r;
            }
        };
        this.energyIn = energy;
        int gen = ru != null ? ru.feOutput() * 20 : 0;
        this.generated = new OutBuffer(Math.max(1, gen)) {
            @Override
            public int extractEnergy(int max, boolean sim) {
                int r = super.extractEnergy(max, sim);
                if (r > 0 && !sim) setChanged();
                return r;
            }
        };
        this.energyOut = generated;
        this.fluidIn = new OneWayFluid(water, true, false);
        this.gasOut = new OneWayFluid(gas, false, true);
        this.hotIn = new OneWayFluid(hot, true, false);
        this.coldOut = new OneWayFluid(cold, false, true);
        this.coldIn = new OneWayFluid(cold, true, false);
        this.hotOut = new OneWayFluid(hot, false, true);
        this.unit = RefineryUnit.of(type);
        int n = unit == null ? 0 : unit.slots().size();
        this.rTanks = new FluidTank[n];
        this.rViews = new IFluidHandler[n];
        this.rFrac = new double[n];
        boolean shared = unit != null && (unit.special() == RefineryUnit.Special.STORE || unit.special() == RefineryUnit.Special.PULL_GAS
                || unit.special() == RefineryUnit.Special.PUMP);
        for (int i = 0; i < n; i++) {
            RefineryUnit.Slot sl = unit.slots().get(i);
            if (sl.isItem()) continue;
            if (shared && i > 0) {
                rTanks[i] = rTanks[0];
            } else {
                java.util.List<String> acc = sl.accepts();
                rTanks[i] = new FluidTank(sl.capacity(), st -> !sl.input() || acc.isEmpty()
                        || com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.matches(acc, st)) {
                    @Override
                    protected void onContentsChanged() { setChanged(); }
                };
            }
            // the flares and the KO drums before them take only the gas the other consumers of the header leave
            rViews[i] = new OneWayFluid(rTanks[i], sl.input(), !sl.input(), sl.input()
                    && (unit.special() == RefineryUnit.Special.FLARE || type == MachineType.OFS_KO_DRUM));
        }
    }

    /** Fluid handler of a cold water port: in for the synchronous motor, out for the cooling tower. */
    public IFluidHandler coldPort() { return type == MachineType.MOTOR_XL ? coldIn : coldOut; }

    /** Fluid handler of a hot water port: out for the synchronous motor, in for the cooling tower. */
    public IFluidHandler hotPort() { return type == MachineType.MOTOR_XL ? hotOut : hotIn; }

    public float coolerShare() { return coolerShare; }

    public int coldWater() { return cold.getFluidAmount(); }

    // ------------------------------------------------------------------ helpers

    /** Vanilla / NeoForge composting chance of an item (0 = not compostable). */
    public static float compostChance(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        Compostable c = stack.getItemHolder().getData(NeoForgeDataMaps.COMPOSTABLES);
        if (c != null) return c.chance();
        return ComposterBlock.COMPOSTABLES.getOrDefault(stack.getItem(), 0f);
    }

    /** Methane fluid made: the first of the config list that exists. */
    public static Fluid methaneFluid() {
        for (String s : Config.METHANE_FLUIDS.get()) {
            if (s.startsWith("#")) {
                TagKey<Fluid> tag = TagKey.create(Registries.FLUID, ResourceLocation.parse(s.substring(1)));
                for (var h : BuiltInRegistries.FLUID.getTagOrEmpty(tag)) if (h.value().isSource(h.value().defaultFluidState())) return h.value();
            } else {
                ResourceLocation id = ResourceLocation.tryParse(s);
                if (id != null && BuiltInRegistries.FLUID.containsKey(id)) return BuiltInRegistries.FLUID.get(id);
            }
        }
        return ModFluids.METHANE.get();
    }

    @Nullable
    private BlockPos origin() {
        BlockState st = getBlockState();
        if (!(st.getBlock() instanceof FormedPartBlock)) return null;
        return Multiblock.origin(worldPosition, st.getValue(FormedPartBlock.FACING), MachineData.get(type).controller);
    }

    /** Pushes up to max mB of the tank into the block in front of every port of that kind. */
    private void push(MachineData.PortKind kind, FluidTank tank, int max) {
        if (level == null || tank.isEmpty()) return;
        BlockPos o = origin();
        if (o == null) return;
        Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
        for (MachineData.Port p : MachineData.get(type).ports) {
            if (p.kind() != kind) continue;
            Direction face = Multiblock.toWorld(facing, p.face());
            BlockPos target = Multiblock.toWorld(o, facing, p.local()).relative(face);
            IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, target, face.getOpposite());
            if (h == null) continue;
            FluidStack offer = tank.drain(max, IFluidHandler.FluidAction.SIMULATE);
            int n = h.fill(offer, IFluidHandler.FluidAction.EXECUTE);
            if (n > 0) tank.drain(n, IFluidHandler.FluidAction.EXECUTE);
        }
    }

    // ------------------------------------------------------------------ tick

    private boolean portsChecked;
    /** Client: the unit's sound (refinery units only). */
    @Nullable
    private Object hum;

    public void clientTick() {
        String set = type.refinerySound();
        if (set == null) return;
        if (hum == null) hum = new com.jambonbeurre78.mdg.client.MachineHum("refinery." + set + ".", 0.7f).owner(this);
        ((com.jambonbeurre78.mdg.client.MachineHum) hum).tick(net.minecraft.world.phys.Vec3.atCenterOf(worldPosition).add(0, 1, 0), working);
    }

    private boolean registered;

    @Override
    public void setRemoved() {
        super.setRemoved();
        PlatformLink.unregister(this);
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

    public void serverTick() {
        if (!registered && level != null) {
            registered = true;
            PlatformLink.register(this);
        }
        if (!portsChecked && level != null) {
            portsChecked = true;
            BlockPos o = origin();
            if (o != null) com.jambonbeurre78.mdg.genset.PortPartBlockEntity.ensure(level, o,
                    getBlockState().getValue(FormedPartBlock.FACING), MachineData.get(type));
        }
        boolean wasWorking = working;
        if (type == MachineType.DIGESTER) tickDigester();
        else if (type.isMotor()) tickMotor();
        else if (type == MachineType.SEPARATOR) { applyDump(); tickSeparator(); }
        else if (unit != null) { applyDump(); tickRefinery(); }
        else tickTower();
        if (unit != null) loadAvg += (rateNow / Math.max(1, unit.flow()) - loadAvg) * 0.05;
        if (type == MachineType.SEPARATOR || unit != null) tickMeters();
        if (wasWorking != working || ++syncTimer >= (viewers > 0 ? 4 : 40)) sync();
    }

    private void tickDigester() {
        int fe = Config.DIGESTER_FE.get();
        int perItem = Config.DIGESTER_METHANE_PER_ITEM.get();
        int waterPerItem = Config.DIGESTER_WATER_PER_ITEM.get();
        // feed: one item every 10 ticks while there is water and room for more matter
        ItemStack in = items.getStackInSlot(0);
        if (++feedTimer >= 10) {
            feedTimer = 0;
            if (!in.isEmpty() && water.getFluidAmount() >= waterPerItem && pending < 4000) {
                float chance = compostChance(in);
                items.extractItem(0, 1, false);
                water.drain(waterPerItem, IFluidHandler.FluidAction.EXECUTE);
                pending += perItem * chance;
            }
        }
        // digestion: first order, time constant DIGESTER_SECONDS; needs the mixer / heating energy
        powered = energy.getEnergyStored() >= fe;
        working = false;
        rateNow = 0;
        if (pending > 0.001 && powered && gas.getSpace() > 0) {
            double rate = Math.min(pending, pending / (Config.DIGESTER_SECONDS.get() * 20.0) + 0.005);
            pending -= rate;
            gasFrac += rate;
            int whole = (int) gasFrac;
            if (whole > 0) {
                gasFrac -= whole;
                gas.fill(new FluidStack(gas.isEmpty() ? methaneFluid() : gas.getFluid().getFluid(), whole), IFluidHandler.FluidAction.EXECUTE);
            }
            energy.use(fe);
            working = true;
            rateNow = rate;
        }
        push(MachineData.PortKind.GASOUT, gas, 1000);
    }

    // ------------------------------------------------------------------ three-phase motor
    // the Create drive end (compat/create/MotorDriveEndBlockEntity) draws the energy and reports back

    private int motorFeDrawn, motorReportAge;
    private float motorRpm, motorStress, motorCapacity;

    // winding temperature (degC) and thermal protection: a stalled motor draws its locked-rotor current
    // (STALL_CURRENT x rated) and heats up until the protection trips, or, without it, the winding burns
    public static final float AMBIENT = 25, TRIP_C = 155, BURN_C = 200, RESET_C = 100, STALL_CURRENT = 5;
    /** Heating per tick at rated current and cooling share per tick: about 110 degC at rated load (class F). */
    public static final float HEAT = 85f / 2400f, COOL = 1f / 2400f;
    private float windingC = AMBIENT;
    private boolean motorStalled;
    private boolean tripped, protection = true;

    public float windingC() { return windingC; }
    public boolean stalled() { return motorStalled; }
    public boolean tripped() { return tripped; }
    public boolean protection() { return protection; }

    public void toggleProtection() {
        protection = !protection;
        setChanged();
        sync();
    }

    /** Reset of the tripped protection: only once the winding has cooled down. */
    public void resetTrip() {
        if (tripped && windingC < RESET_C) {
            tripped = false;
            setChanged();
            sync();
        }
    }

    /** Energy for the drive end this tick: up to the locked-rotor current, from the buffer; none once tripped. */
    public int drawMotorEnergy(int want) {
        if (tripped) return 0;
        int n = Math.min(Math.min(want, (int) Math.min(Integer.MAX_VALUE, (long) motorMaxFe(type) * (long) STALL_CURRENT)),
                energy.getEnergyStored());
        if (n > 0) energy.use(n);
        return n;
    }

    /** Readings of the drive end, for the panel (averaged FE/t, shaft speed, network stress and capacity in SU). */
    public void motorReport(int feDrawn, float rpm, float stress, float capacity, boolean stalled) {
        motorStalled = stalled && feDrawn > 0;
        motorFeDrawn = feDrawn;
        motorRpm = rpm;
        motorStress = stress;
        motorCapacity = capacity;
        motorReportAge = 0;
    }

    // redstone control of the motors, Mekanism style; a signal on any block of the motor counts. Analog (config
    // motors.redstoneMode, or the fourth step of the button): the speed follows the signal strength, 15 = the setting
    private com.jambonbeurre78.mdg.genset.RedstoneMode redstoneMode = com.jambonbeurre78.mdg.genset.RedstoneMode.IGNORED;
    private boolean rsPowered, motorAnalog;
    private int rsStrength;
    private boolean motorModeSet;

    /** The mode the button shows (IGNORED while analog, which has its own icon text). */
    public com.jambonbeurre78.mdg.genset.RedstoneMode redstoneMode() { return redstoneMode; }
    public boolean redstonePowered() { return rsPowered; }
    public boolean motorAnalog() { return motorModeSet ? motorAnalog : com.jambonbeurre78.mdg.Config.MOTOR_REDSTONE.get() == com.jambonbeurre78.mdg.Config.MotorRedstone.ANALOG; }
    public int redstoneStrength() { return rsStrength; }

    /** Ignored -> on signal -> no signal -> analog -> ignored. */
    public void cycleRedstone() {
        boolean a = motorAnalog();
        motorModeSet = true;
        if (a) {
            motorAnalog = false;
            redstoneMode = com.jambonbeurre78.mdg.genset.RedstoneMode.IGNORED;
        } else if (redstoneMode == com.jambonbeurre78.mdg.genset.RedstoneMode.LOW) {
            motorAnalog = true;
        } else {
            motorAnalog = false;
            redstoneMode = redstoneMode.next();
        }
        setChanged();
        sync();
    }

    @Override
    public boolean motorEnabled() {
        if (motorAnalog()) return rsStrength > 0;
        return switch (redstoneMode) {
            case IGNORED -> true;
            case HIGH -> rsPowered;
            case LOW -> !rsPowered;
        };
    }

    @Override
    public double motorScale() {
        double s = motorAnalog() ? rsStrength / 15.0 : motorEnabled() ? 1 : 0;
        return type == MachineType.MOTOR_XL ? s * powerShare : s;
    }

    /** Synchronous motor: share of the set speed it runs at, from its buffer (it takes only the power the network has to
     *  spare: below half a buffer it slows down, a quarter of the speed at worst, instead of starving the other loads). */
    private double powerShare = 1;

    public double powerShare() { return powerShare; }

    private void updatePowerShare() {
        double charge = energy.getEnergyStored() / (double) Math.max(1, energy.getMaxEnergyStored());
        double want = Math.max(0.25, Math.min(1, charge / 0.5));
        powerShare = Math.round(want * 8) / 8.0;            // in eighths: the drive changes its speed in steps
    }

    private void pollRedstone() {
        BlockPos o = origin();
        if (o == null || level == null) return;
        Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
        int best = 0;
        for (MachineData.Cell c : MachineData.get(type).cells) {
            BlockPos w = Multiblock.toWorld(o, facing, c.local());
            best = Math.max(best, level.getBestNeighborSignal(w));
        }
        boolean p = best > 0;
        if (p != rsPowered || best != rsStrength) { rsPowered = p; rsStrength = best; setChanged(); sync(); }
    }

    private void tickMotor() {
        if (level != null && level.getGameTime() % 10 == 0) pollRedstone();
        if (type == MachineType.MOTOR_XL && level != null && level.getGameTime() % 20 == 0) updatePowerShare();
        if (++motorReportAge > 40) motorReport(0, 0, 0, 0, false);    // no drive end (Create missing) or it stopped
        // heating with the square of the current (FE drawn / rated), cooling towards the ambient air
        float i = motorStalled ? STALL_CURRENT : motorFeDrawn / (float) Math.max(1, motorMaxFe(type));
        float cooling = 1 + 2 * Math.min(1, Math.abs(motorRpm) / 256f);
        if (type == MachineType.MOTOR_XL) cooling *= coolXl(i);
        windingC += HEAT * i * i - COOL * (windingC - AMBIENT) * cooling;
        if (protection && !tripped && windingC >= TRIP_C) {
            tripped = true;
            if (level != null) level.playSound(null, worldPosition, net.minecraft.sounds.SoundEvents.LEVER_CLICK,
                    net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 0.6f);
            sync();
        }
        if (windingC >= BURN_C && level != null && !level.isClientSide) {
            burn();
            return;
        }
        working = motorFeDrawn > 0;
        powered = energy.getEnergyStored() > 0;
        rateNow = motorFeDrawn;
    }

    /**
     * Air-to-water cooler of the synchronous motor: the water it needs grows with the load (a little always flows
     * while it turns); it takes cold water, gives the same amount back hot. Returns the cooling factor of the
     * winding: about a fifth with no water at all (the closed air circuit only loses heat through the frame).
     */
    private float coolXl(float load) {
        boolean turning = Math.abs(motorRpm) > 1 || motorStalled;
        int want = turning ? (int) Math.ceil(Config.MOTOR_XL_COOLANT.get() * Math.max(0.1f, Math.min(1f, load))) : 0;
        int move = Math.min(want, Math.min(cold.getFluidAmount(), hot.getSpace()));
        if (move > 0) {
            cold.drain(move, IFluidHandler.FluidAction.EXECUTE);
            hot.fill(new FluidStack(ModFluids.HOT_WATER.get(), move), IFluidHandler.FluidAction.EXECUTE);
        }
        push(MachineData.PortKind.HOT, hot, Math.max(want, 1000) * 2);
        coolerShare = want == 0 ? 1 : move / (float) want;
        return 0.2f + 0.8f * coolerShare;
    }

    /** Sound of this motor, 0 = set A (drive) .. 100 = set B (bundle); -1 = not chosen yet (from the position). */
    private int soundMix = -1;

    public int soundMix() {
        return soundMix >= 0 ? soundMix
                : Math.floorMod(worldPosition.getX() * 31 + worldPosition.getY() * 7 + worldPosition.getZ() * 17, 2) * 100;
    }

    public void setSoundMix(int v) {
        soundMix = Math.max(0, Math.min(100, v));
        setChanged();
        sync();
    }

    /** The winding burnt (no protection): smoke, the motor comes apart and its stator windings are lost. */
    private void burn() {
        net.minecraft.world.level.Level lv = level;
        BlockPos at = worldPosition;
        MachineData data = MachineData.get(type);
        Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
        BlockPos origin = com.jambonbeurre78.mdg.genset.Multiblock.origin(at, facing, data.controller);
        if (lv instanceof net.minecraft.server.level.ServerLevel sl) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5,
                    60, 1.5, 1.0, 1.5, 0.02);
            sl.playSound(null, at, net.minecraft.sounds.SoundEvents.GENERIC_EXTINGUISH_FIRE, net.minecraft.sounds.SoundSource.BLOCKS, 1.5f, 0.6f);
        }
        lv.destroyBlock(at, true);
        for (MachineData.Cell c : data.cells) {
            if (c.symbol() != 'G') continue;
            BlockPos p = com.jambonbeurre78.mdg.genset.Multiblock.toWorld(origin, facing, c.local());
            if (lv.getBlockState(p).getBlock() instanceof com.jambonbeurre78.mdg.genset.ConstructionBlock) {
                lv.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                if (lv instanceof net.minecraft.server.level.ServerLevel sl) {
                    sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.01);
                }
            }
        }
    }

    @Override
    public void drain() {
        if (!type.isMotor()) return;
        energy.set(0);
        setChanged();
    }

    public int motorFe() { return motorFeDrawn; }
    public float motorRpm() { return motorRpm; }
    public float motorStress() { return motorStress; }
    public float motorCapacity() { return motorCapacity; }

    // ------------------------------------------------------------------ shaft driven machines (refinery)

    /** SU per rpm a shaft driven machine asks while it works. */
    public static float shaftImpact(MachineType t) {
        RefineryUnit u = RefineryUnit.of(t);
        if (u != null) return u.suPerRpm();
        try {
            return Config.SEPARATOR_SU_PER_RPM.get().floatValue();
        } catch (IllegalStateException e) {
            return 192f;
        }
    }

    /** From the Create drive end, every tick: shaft speed, network overstressed (it does not turn then). */
    public void shaftReport(float rpm, boolean stalled) {
        float r = stalled ? 0 : Math.abs(rpm);
        // several drive ends report every tick: the fastest counts
        long now = level == null ? 0 : level.getGameTime();
        shaftRpm = now == shaftReportTick && shaftAge == 0 ? Math.max(shaftRpm, r) : r;
        shaftStalled = stalled && (now != shaftReportTick || shaftStalled);
        shaftReportTick = now;
        shaftAge = 0;
    }

    private long shaftReportTick = -1;

    /** Whether it has work for the shaft (loads it fully), else it idles at a tenth. */
    public boolean shaftWorking() {
        if (unit != null) return working || (rTanks.length > 0 && rTanks[0] != null && !rTanks[0].isEmpty());
        return working || (!crude.isEmpty() && desalted.getSpace() > 0 && sludge.getSpace() > 0);
    }

    /** Share of its working torque the machine asks: the recycle compressor unloads with its throughput (capacity control of
     *  a real reciprocating compressor, its suction valves held open: UNLOADED with nothing to compress), the others work fully
     *  or idle at a tenth. */
    public float shaftLoad() {
        if (unit != null && unit.type() == MachineType.RECYCLE_COMPRESSOR)
            return (float) Math.max(UNLOADED, Math.min(1, loadAvg));
        return shaftWorking() ? 1 : IDLE_LOAD;
    }

    public static final float IDLE_LOAD = 0.1f, UNLOADED = 0.03f;
    /** Pass-through / storage unit: mB/t drawn from its outlet, averaged. */
    private double storeFlow;

    /** Throughput share of the rated flow, averaged over about a second (the compressor's load). */
    private double loadAvg;

    public float shaftRpm() { return shaftRpm; }
    public boolean shaftStalled() { return shaftStalled; }

    /** Separator: the bowl spins the water, salt and sediment out of the crude; throughput follows the shaft speed. */
    private void tickSeparator() {
        if (++shaftAge > 40) { shaftRpm = 0; shaftStalled = false; }       // no drive end (Create missing) or no shaft
        powered = shaftRpm >= 16;
        int flow = powered ? (int) Math.round(Config.SEPARATOR_FLOW.get() * Math.min(256f, shaftRpm) / 256f * plcShare()) : 0;
        double share = Config.SEPARATOR_SLUDGE.get();
        int move = Math.min(flow, crude.getFluidAmount());
        // room for both products
        move = Math.min(move, (int) Math.floor(desalted.getSpace() / Math.max(0.01, 1 - share)));
        if (share > 0) move = Math.min(move, (int) Math.floor((sludge.getSpace() + 0.999) / share));
        working = move > 0;
        rateNow = move;
        if (move > 0) {
            proc(crude, -crude.drain(move, IFluidHandler.FluidAction.EXECUTE).getAmount());
            sludgeFrac += move * share;
            int sl = (int) sludgeFrac;
            sludgeFrac -= sl;
            if (sl > 0) proc(sludge, sludge.fill(new FluidStack(ModFluids.OIL_SLUDGE.source().get(), sl), IFluidHandler.FluidAction.EXECUTE));
            proc(desalted, desalted.fill(new FluidStack(ModFluids.DESALTED_CRUDE.source().get(), move - sl), IFluidHandler.FluidAction.EXECUTE));
        }
        push(MachineData.PortKind.FUEL, desalted, Math.max(1000, flow * 2));
        push(MachineData.PortKind.FLUID, sludge, 1000);
    }

    /** Fluid handler of a refinery unit's port (index in the machine data's ports), or null. */
    @Nullable
    public IFluidHandler refineryFluid(int port) {
        if (unit == null) return null;
        for (int i = 0; i < rViews.length; i++) if (unit.slots().get(i).port() == port) return rViews[i];
        return null;
    }

    /** The item handler of a refinery unit's item port (input or output), or null. */
    @Nullable
    public IItemHandler refineryItems(int port) {
        RefineryUnit.Slot sl = unit == null ? null : unit.slotAt(port);
        if (sl == null || !sl.isItem()) return null;
        return sl.input() ? refineryItemsIn : refineryItemsOut;
    }

    public ItemStack refineryItemIn() { return rItemsIn.getStackInSlot(0); }

    /** Whether a refinery unit's port is its item output. */
    public boolean refineryItemPort(int port) {
        RefineryUnit.Slot sl = unit == null ? null : unit.slotAt(port);
        return sl != null && sl.isItem();
    }

    public FluidTank[] refineryTanks() { return rTanks; }
    public ItemStack refineryItem() { return rItems.getStackInSlot(0); }

    /** Whether the item output of a refinery unit is full (the unit stops until somebody takes the items). */
    public boolean refineryItemOutFull() {
        if (unit == null) return false;
        for (RefineryUnit.Slot sl : unit.slots()) {
            if (sl.input() || !sl.isItem() || sl.optional()) continue;
            ItemStack have = rItems.getStackInSlot(0);
            return !have.isEmpty() && have.getCount() >= have.getMaxStackSize();
        }
        return false;
    }

    /** Speed share a refinery unit runs at: its shaft speed (nothing under 16 rpm), or its energy, or always. */
    // supervision by a PLC (automation mod, api/PlantControl): +40 % throughput while it is renewed
    private long supervisedUntil;

    public void supervise(int ticks) { if (level != null) supervisedUntil = level.getGameTime() + ticks; }

    public boolean supervised() { return level != null && level.getGameTime() < supervisedUntil; }

    // ---- automation (api/MachineInfo): remote run / rate commands while supervised, tank meters
    private boolean plcStop;
    private float rateSp = 1f;

    /** Commands from a PLC count only while it supervises the machine; without it the unit runs on its own. */
    public void plcCommand(boolean run, float rate) {
        plcStop = !run;
        rateSp = Math.max(0f, Math.min(1f, rate));
    }

    public boolean plcRun() { return !plcStop; }

    public int energy() { return energy.getEnergyStored(); }

    public int energyCapacity() { return energy.getMaxEnergyStored(); }

    public float plcRate() { return rateSp; }

    /** Share of the rated feed the unit may take now: 0 when a supervising PLC stopped it. */
    private double plcShare() {
        if (!supervised()) return 1;
        return plcStop ? 0 : rateSp;
    }

    /** A tank as automation sees it: its name, the tank, and whether the process takes from it (input) or fills it. */
    public record Meter(String key, FluidTank tank, boolean input) {}

    // ---- dump modes of the output tanks (Mekanism's tank dumping): idle (the unit stops when the tank is full), dump the
    //      excess (above DUMP_EXCESS of the tank it is destroyed, the unit keeps running), dump (emptied all the time)
    public enum DumpMode {
        IDLE, EXCESS, DUMP;

        public DumpMode next() { return values()[(ordinal() + 1) % values().length]; }

        public static DumpMode byOrdinal(int i) { return i >= 0 && i < values().length ? values()[i] : IDLE; }
    }

    public static final double DUMP_EXCESS = 0.9;
    /** Full dump drains slowly, like a small drain valve: a full tank takes about 10 minutes (12000 ticks) to empty. */
    public static final int DUMP_TICKS_FULL = 12000;
    private DumpMode[] dump;
    @Nullable private byte[] pendingDump;

    /** Whether a meter (index in meters()) has a dump mode: the outputs of the refinery units and of the desalter, the storage tank. */
    public boolean dumpable(int i) {
        List<Meter> m = meters();
        if (i < 0 || i >= m.size()) return false;
        if (type == MachineType.STORAGE_TANK) return true;
        return !m.get(i).input() && (unit != null || type == MachineType.SEPARATOR);
    }

    public DumpMode dumpMode(int i) {
        meters();
        return i >= 0 && i < dump.length ? dump[i] : DumpMode.IDLE;
    }

    public void setDumpMode(int i, DumpMode mode) {
        if (!dumpable(i) || dump[i] == mode) return;
        dump[i] = mode;
        setChanged();
        sync();
    }

    public void cycleDump(int i) { if (dumpable(i)) setDumpMode(i, dumpMode(i).next()); }

    /** The meter index of a tank, -1 if it has none. */
    public int meterOf(FluidTank t) {
        List<Meter> m = meters();
        for (int i = 0; i < m.size(); i++) if (m.get(i).tank() == t) return i;
        return -1;
    }

    /** Site placement: every dumpable tank to the same mode. */
    public void setAllDump(DumpMode mode) {
        for (int i = 0; i < meters().size(); i++) if (dumpable(i)) dump[i] = mode;
        if (hasItemOutput()) itemDump = mode != DumpMode.IDLE;
        setChanged();
    }

    /** Item output (coke, sulphur, sludge cake): dump the excess (above ITEM_KEEP items the rest is destroyed, the unit never
     *  stops on a full stack); off by default, on for the generated site's units. */
    private boolean itemDump;
    public static final int ITEM_KEEP = 48;

    public boolean hasItemOutput() {
        if (unit == null) return false;
        for (RefineryUnit.Slot sl : unit.slots()) if (!sl.input() && sl.isItem()) return true;
        return false;
    }

    public boolean itemDump() { return itemDump; }

    public void setItemDump(boolean on) {
        if (itemDump == on || !hasItemOutput()) return;
        itemDump = on;
        setChanged();
        sync();
    }

    /** What the dump modes destroy this tick (before the process, so a unit dumping its excess always has room). */
    private void applyDump() {
        if (itemDump && rItems.getStackInSlot(0).getCount() > ITEM_KEEP) rItems.getStackInSlot(0).setCount(ITEM_KEEP);
        List<Meter> m = meters();
        for (int i = 0; i < m.size(); i++) {
            if (dump[i] == DumpMode.IDLE || !dumpable(i)) continue;
            FluidTank t = m.get(i).tank();
            int keep = dump[i] == DumpMode.DUMP ? 0 : (int) Math.floor(t.getCapacity() * DUMP_EXCESS);
            int n = t.getFluidAmount() - keep;
            if (dump[i] == DumpMode.DUMP) n = Math.min(n, Math.max(1, t.getCapacity() / DUMP_TICKS_FULL));
            if (n > 0) proc(t, -t.drain(n, IFluidHandler.FluidAction.EXECUTE).getAmount());
        }
    }

    private List<Meter> meters;
    private int[] meterLast;
    private double[] meterProc, meterFlow;
    private int meterTick;

    public List<Meter> meters() {
        if (meters == null) {
            List<Meter> m = new java.util.ArrayList<>();
            if (type == MachineType.SEPARATOR) {
                m.add(new Meter("CRUDE", crude, true));
                m.add(new Meter("DESALTED", desalted, false));
                m.add(new Meter("SLUDGE", sludge, false));
            } else if (unit != null) {
                for (int i = 0; i < unit.slots().size(); i++) {
                    RefineryUnit.Slot sl = unit.slots().get(i);
                    if (rTanks[i] == null || unit.special() == RefineryUnit.Special.STORE && i > 0) continue;
                    String k = sl.key().toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z0-9]", "_");
                    if (unit.special() == RefineryUnit.Special.STORE) k = "TANK";
                    for (Meter o : m) if (o.key().equals(k)) k = k + (i + 1);
                    m.add(new Meter(k, rTanks[i], sl.input()));
                }
            }
            meters = m;
            if (dump == null || dump.length != m.size()) {
                DumpMode[] d = new DumpMode[m.size()];
                java.util.Arrays.fill(d, DumpMode.IDLE);
                if (dump != null) System.arraycopy(dump, 0, d, 0, Math.min(dump.length, d.length));
                if (pendingDump != null) for (int i = 0; i < d.length && i < pendingDump.length; i++) d[i] = DumpMode.byOrdinal(pendingDump[i]);
                pendingDump = null;
                dump = d;
            }
            meterLast = new int[m.size()];
            meterProc = new double[m.size()];
            meterFlow = new double[m.size()];
            for (int i = 0; i < m.size(); i++) meterLast[i] = m.get(i).tank().getFluidAmount();
        }
        return meters;
    }

    /** What the process itself put in (+) or took out (-) of a tank, so the meters see only the pipe flows. */
    private void proc(FluidTank t, int amount) {
        List<Meter> m = meters();
        for (int i = 0; i < m.size(); i++) if (m.get(i).tank() == t) meterProc[i] += amount;
    }

    private void tickMeters() {
        List<Meter> m = meters();
        if (++meterTick < 20) return;
        meterTick = 0;
        for (int i = 0; i < m.size(); i++) {
            int now = m.get(i).tank().getFluidAmount();
            double ext = now - meterLast[i] - meterProc[i];   // + came in through the pipes, - went out
            meterFlow[i] = ext / 20.0;
            meterLast[i] = now;
            meterProc[i] = 0;
        }
    }

    /** Pipe flow of a meter in mB/t over the last second: + into the machine, - out of it. */
    public double meterFlow(int i) { meters(); return i < meterFlow.length ? meterFlow[i] : 0; }

    private double refinerySpeed() {
        if (unit.special() == RefineryUnit.Special.BOILER) {
            // the forced draught fan: on its shaft when one turns it, else on FE
            if (++shaftAge > 40) { shaftRpm = 0; shaftStalled = false; }
            fanOnFe = shaftRpm < 16;
            if (!fanOnFe) return Math.min(256f, shaftRpm) / 256.0;
            return energy.getEnergyStored() >= unit.fe() ? 1 : 0;
        }
        if (unit.shaft()) {
            if (++shaftAge > 40) { shaftRpm = 0; shaftStalled = false; }
            double s = shaftRpm >= 16 ? Math.min(256f, shaftRpm) / 256.0 : 0;
            // a unit with both (pumps on the shaft, a reboiler or a furnace on FE) needs both
            return unit.fe() > 0 && energy.getEnergyStored() < unit.fe() ? 0 : s;
        }
        if (unit.fe() > 0) return energy.getEnergyStored() >= unit.fe() ? 1 : 0;
        return 1;
    }

    /** Pressure of the unit's first output tank (accumulator: 0 .. 1). */
    public float charge() {
        for (int i = 0; i < rTanks.length; i++)
            if (rTanks[i] != null && !unit.slots().get(i).input()) return rTanks[i].getFluidAmount() / (float) rTanks[i].getCapacity();
        return 0;
    }

    /** Test hook: a fixed oil deposit (0 .. 1) instead of the geology under the platform. */
    public float depositOverride = -1;
    private float deposit = -1;
    private int depositAge = 1000;

    public float deposit() { return Math.max(0, deposit); }

    /**
     * Share of its rated flow the top drive gets: the oil deposit under the sea there (OilDeposit), and the rig around it:
     * a drawworks running, the BOP armed; water injection pumps running keep the reservoir pressure up (a little more oil).
     */
    private double drillGate() {
        if (depositOverride >= 0) deposit = depositOverride;
        else if (level instanceof net.minecraft.server.level.ServerLevel sl && (deposit < 0 || ++depositAge > 1200)) {
            deposit = com.jambonbeurre78.mdg.machines.OilDeposit.richness(sl, worldPosition);
            depositAge = 0;
        }
        if (deposit <= 0) return 0;
        if (PlatformLink.nearest(this, MachineType.OFS_DRAWWORKS, 64, ProcessControllerBlockEntity::isWorking) == null) return 0;
        if (PlatformLink.nearest(this, MachineType.OFS_BOP, 64, ProcessControllerBlockEntity::isWorking) == null) return 0;
        // water injection pumps keep the reservoir pressure up
        boolean injecting = PlatformLink.nearest(this, MachineType.OFS_INJECTION_PUMP, 96, ProcessControllerBlockEntity::isWorking) != null;
        return deposit * (injecting ? 1.25 : 1);
    }

    /** The lift pump's caisson hangs in the sea: water under the middle of its bottom cell. */
    private boolean seaBelow() {
        BlockPos o = origin();
        if (o == null || level == null) return false;
        BlockPos p = Multiblock.toWorld(o, getBlockState().getValue(FormedPartBlock.FACING), new BlockPos(1, -1, 1));
        return level.hasChunkAt(p) && level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER);
    }

    public boolean isWorking() { return working; }

    /** The slot's ratio for the feed now in the first tank (the coker gets more coke and less gas oil out of oil sludge). */
    private boolean cokerSludge;

    private double ratioOf(RefineryUnit.Slot sl) {
        if (unit.special() == RefineryUnit.Special.BOILER && sl.input() && sl.key().equals("fuel")) {
            // the table's ratio is for heavy fuel oil (2400 FE/mB): the fuel in the tank, by its energy
            FluidStack f = rTanks[unit.slots().indexOf(sl)].getFluid();
            double e = f.isEmpty() ? 2400 : com.jambonbeurre78.mdg.genset.FuelEnergy.of(f);
            return RefineryUnit.BOILER_FE_PER_MB / Math.max(1.0, e);
        }
        if (unit.type() == MachineType.LUBE_SEPARATOR && !sl.input() && sl.key().equals("sludge")) {
            // only used oil holds any dirt: clean oil passes at 100 %
            return rTanks[0].getFluid().getFluid() == ModFluids.USED_ENGINE_OIL.source().get() ? sl.ratio() : 0.0;
        }
        if (unit.type() == MachineType.LUBE_SEPARATOR && !sl.input() && rTanks[0].getFluid().getFluid() != ModFluids.USED_ENGINE_OIL.source().get()) return 1.0;
        return cokerSludge && !sl.input() ? sl.ratio() * (sl.isItem() ? 1.6 : 0.5) : sl.ratio();
    }

    private void tickRefinery() {
        if (unit.special() == RefineryUnit.Special.BOILER) tickHouse();
        double speed = refinerySpeed();
        powered = speed > 0;
        java.util.List<RefineryUnit.Slot> slots = unit.slots();
        int max = (int) Math.round(unit.flow() * speed * plcShare() * (supervised() ? com.jambonbeurre78.mdg.api.PlantControl.BONUS : 1.0));
        working = false;
        rateNow = 0;
        if (unit.special() == RefineryUnit.Special.DRILL) max = (int) Math.floor(max * drillGate());
        if (unit.special() == RefineryUnit.Special.LIFT && !seaBelow()) max = 0;
        switch (unit.special()) {
            case BOP -> {
                // armed while an accumulator close by keeps at least half its pressure
                var acc = PlatformLink.nearest(this, MachineType.OFS_ACCUMULATOR, 48, a -> a.charge() >= 0.5f);
                working = acc != null;
                powered = true;
                rateNow = working ? 1 : 0;
                return;
            }
            case PUMP -> {
                int moved = 0;
                if (max > 0 && !rTanks[0].isEmpty()) {
                    int before = rTanks[0].getFluidAmount();
                    pushPort(slots.get(1).port(), rTanks[0], max);
                    moved = before - rTanks[0].getFluidAmount();
                }
                working = moved > 0;
                rateNow = moved;
                return;
            }
            case TURBINE -> {
                tickTurbine(max);
                return;
            }
            case LOAD -> {
                int n = load(max);
                working = n > 0;
                rateNow = n;
                return;
            }
            case STORE -> {
                if (plcShare() > 0) pushPort(slots.get(1).port(), rTanks[0], (int) Math.round(unit.flow() * plcShare()));
                working = !rTanks[0].isEmpty();
                // its flow: what the pipes drew from its outlet (averaged over about a second), not 0 (it is a pass-through)
                if (rViews[1] instanceof OneWayFluid o) storeFlow += (o.takeMoved() - storeFlow) * 0.05;
                rateNow = storeFlow;
                return;
            }
            case PULL_GAS -> {
                // draws from the block in front of its suction port, as fast as its shaft turns
                int got = 0;
                IFluidHandler src = neighbour(slots.get(0).port());
                if (src != null && max > 0 && rTanks[0].getSpace() > 0) {
                    FluidStack want = rTanks[0].isEmpty() ? src.drain(Math.min(max, rTanks[0].getSpace()), IFluidHandler.FluidAction.SIMULATE)
                            : src.drain(rTanks[0].getFluid().copyWithAmount(Math.min(max, rTanks[0].getSpace())), IFluidHandler.FluidAction.SIMULATE);
                    if (!want.isEmpty()) {
                        int n = rTanks[0].fill(want, IFluidHandler.FluidAction.SIMULATE);
                        if (n > 0) got = rTanks[0].fill(src.drain(want.copyWithAmount(n), IFluidHandler.FluidAction.EXECUTE), IFluidHandler.FluidAction.EXECUTE);
                    }
                }
                working = got > 0;
                rateNow = got;
                pushPort(slots.get(1).port(), rTanks[0], Math.max(1000, unit.flow() * 2));
                return;
            }
            default -> { }
        }
        cokerSludge = unit.type() == MachineType.COKER && rTanks[0].getFluid().getFluid() == ModFluids.OIL_SLUDGE.source().get();
        // how much feed can go through: the feed itself, the other inputs in their ratio, room for every output
        double m = max;
        for (int i = 0; i < slots.size(); i++) {
            RefineryUnit.Slot sl = slots.get(i);
            if (sl.input() && sl.isItem()) {
                m = Math.min(m, (rItemsIn.getStackInSlot(0).getCount() - rFrac[i]) / ratioOf(sl));
            } else if (sl.input()) {
                m = Math.min(m, (rTanks[i].getFluidAmount() + rFrac[i]) / ratioOf(sl));
            } else if (sl.optional()) {
                continue;     // an optional output vents what does not fit
            } else if (sl.isItem()) {
                ItemStack have = rItems.getStackInSlot(0);
                int room = have.isEmpty() ? 64 : have.getMaxStackSize() - have.getCount();
                m = Math.min(m, (room - rFrac[i]) / ratioOf(sl));
            } else if (sl.fluid() != null) {
                m = Math.min(m, (rTanks[i].getSpace() - rFrac[i]) / ratioOf(sl));
            }
        }
        int move = (int) Math.floor(Math.max(0, m));
        if (move > 0) {
            for (int i = 0; i < slots.size(); i++) {
                RefineryUnit.Slot sl = slots.get(i);
                rFrac[i] += move * ratioOf(sl);
                int whole = (int) Math.floor(rFrac[i] + 1e-9);
                if (whole <= 0) continue;
                rFrac[i] -= whole;
                if (sl.input() && sl.isItem()) {
                    rItemsIn.extractItem(0, whole, false);
                } else if (sl.input()) {
                    proc(rTanks[i], -rTanks[i].drain(whole, IFluidHandler.FluidAction.EXECUTE).getAmount());
                } else if (sl.isItem()) {
                    var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(sl.item()));
                    rItems.insertItem(0, new ItemStack(item, whole), false);
                } else if (sl.fluid() != null) {
                    proc(rTanks[i], rTanks[i].fill(new FluidStack(sl.fluid().get(), whole), IFluidHandler.FluidAction.EXECUTE));
                }
            }
            if (unit.fe() > 0 && !(unit.special() == RefineryUnit.Special.BOILER && !fanOnFe)) energy.use(unit.fe());
            working = true;
            rateNow = move;
        }
        if (unit.special() == RefineryUnit.Special.BOILER && level instanceof net.minecraft.server.level.ServerLevel sl) tickFlue(sl);
        if (unit.special() == RefineryUnit.Special.FLARE && level instanceof net.minecraft.server.level.ServerLevel sl && ++flareTimer >= (working ? 4 : 10)) {
            flareTimer = 0;
            BlockPos o = origin();
            if (o != null) {
                MachineData d = MachineData.get(type);
                Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
                BlockPos tip = Multiblock.toWorld(o, facing, BlockPos.containing(d.cx - 0.5, d.cy * 2 - 0.5, d.cz - 0.5));
                double k = Math.min(1, rateNow / 200.0);
                // pilot flame: a real flare always has one; only when someone is there to see it
                if (!working) {
                    if (sl.getNearestPlayer(tip.getX() + 0.5, tip.getY(), tip.getZ() + 0.5, 64, false) != null) {
                        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, tip.getX() + 0.5, tip.getY() + 0.6, tip.getZ() + 0.5,
                                1, 0.05, 0.1, 0.05, 0.005);
                    }
                } else {
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, tip.getX() + 0.5, tip.getY() + 0.6, tip.getZ() + 0.5,
                        2 + (int) (10 * k), 0.25, 0.4, 0.25, 0.02);
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, tip.getX() + 0.5, tip.getY() + 1.4, tip.getZ() + 0.5,
                        1 + (int) (3 * k), 0.2, 0.3, 0.2, 0.01);
                }
            }
        }
        for (int i = 0; i < slots.size(); i++) {
            RefineryUnit.Slot sl = slots.get(i);
            if (sl.isItem()) pushItems(sl.port());
            else if (!sl.input()) pushPort(sl.port(), rTanks[i], Math.max(1000, unit.flow() * 2));
        }
    }

    /**
     * Steam turbine-generator set: up to `max` mB/t of superheated steam through the casings (no more than its generator can
     * put into its buffer), FE into the buffer, the exhaust steam (98 %) out to the condenser. Full output only while the
     * exhaust gets away (its tank had room for this tick's exhaust: a condenser drains it); else the exhaust is vented
     * against the atmosphere and the set gives BACK_PRESSURE of it.
     */
    private void tickTurbine(int max) {
        FluidTank steam = rTanks[0], exhaust = rTanks[1];
        RefineryUnit.Slot exSlot = unit.slots().get(1);
        int room = (generated.getMaxEnergyStored() - generated.getEnergyStored()) / RefineryUnit.TURBINE_FE_PER_MB;
        int take = Math.max(0, Math.min(Math.min(max, steam.getFluidAmount()), room));
        feMade = 0;
        if (take > 0) {
            proc(steam, -steam.drain(take, IFluidHandler.FluidAction.EXECUTE).getAmount());
            rFrac[1] += take * exSlot.ratio();
            int ex = (int) Math.floor(rFrac[1] + 1e-9);
            rFrac[1] -= ex;
            condensing = exhaust.getSpace() >= ex;
            if (ex > 0) proc(exhaust, exhaust.fill(new FluidStack(exSlot.fluid().get(), ex), IFluidHandler.FluidAction.EXECUTE));
            feMade = (int) Math.round(take * (double) RefineryUnit.TURBINE_FE_PER_MB * (condensing ? 1.0 : RefineryUnit.BACK_PRESSURE));
            generated.add(feMade);
            setChanged();
        }
        working = take > 0;
        powered = true;
        rateNow = take;
        pushPort(exSlot.port(), exhaust, Math.max(1000, unit.flow() * 2));
        pushEnergy();
    }

    /** The turbine set's FE out of its energy port, into the block in front of it. */
    private void pushEnergy() {
        if (generated.getEnergyStored() <= 0 || level == null) return;
        BlockPos o = origin();
        if (o == null) return;
        Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
        for (MachineData.Port p : MachineData.get(type).ports) {
            if (p.kind() != MachineData.PortKind.FE) continue;
            Direction face = Multiblock.toWorld(facing, p.face());
            BlockPos target = Multiblock.toWorld(o, facing, p.local()).relative(face);
            if (!level.hasChunkAt(target)) continue;
            IEnergyStorage t = level.getCapability(Capabilities.EnergyStorage.BLOCK, target, face.getOpposite());
            if (t == null || !t.canReceive()) continue;
            int sent = t.receiveEnergy(generated.getEnergyStored(), false);
            if (sent > 0) generated.extractEnergy(sent, false);
        }
    }

    // ------------------------------------------------------------------ boiler: flue gas, house supply, make-up

    /** Boiler: the exhaust line from its flue gas port (exhaust pipes to a stack: a power station's chimney), traced now and then. */
    private com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.Result flue;
    private int flueAge = 1000, lastFlueSmoke = -1;

    /** Boiler: the stacks its flue gas reaches (empty: none, the gas comes out of the port). */
    public java.util.List<BlockPos> flueStacks() { return flue == null ? java.util.List.of() : flue.stacks(); }

    /** Boiler: the flue gas leaves through a stack under the open sky. */
    public boolean flueOk() { return flue != null && !flue.polluting(); }

    /**
     * The boiler's flue gas: through the exhaust pipes on its gas port to the stack(s) they lead to (the stack smokes with the
     * firing rate, ExhaustStackBlock.SMOKE), else out of the port itself (and out of the leaks of a broken line).
     */
    private void tickFlue(net.minecraft.server.level.ServerLevel sl) {
        BlockPos o = origin();
        MachineData.Port port = null;
        for (MachineData.Port q : MachineData.get(type).ports) if (q.kind() == MachineData.PortKind.GASOUT) port = q;
        if (o == null || port == null) return;
        Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
        Direction face = Multiblock.toWorld(facing, port.face());
        BlockPos cell = Multiblock.toWorld(o, facing, port.local());
        if (++flueAge >= 40) {
            flueAge = 0;
            flue = com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.trace(sl, cell, face, com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.MAX_FLUE);
        }
        double load = working ? Math.min(1, rateNow / Math.max(1.0, unit.flow())) : 0;
        int smoke = com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.smokeFor(working, load, false);
        if (smoke != lastFlueSmoke || sl.getGameTime() % 100 == 0) {
            for (BlockPos st : flue.stacks()) {
                if (!sl.hasChunkAt(st)) continue;
                BlockState s = sl.getBlockState(st);
                if (s.hasProperty(com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.SMOKE) && s.getValue(com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.SMOKE) != smoke)
                    sl.setBlock(st, s.setValue(com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.SMOKE, smoke), 2);
            }
            lastFlueSmoke = smoke;
        }
        if (!working || ++flareTimer < 5) return;
        flareTimer = 0;
        if (!flue.polluting()) return;                       // all of it up the stack
        // no line (or a broken one): out of the port, the leaks
        java.util.List<BlockPos> at = !flue.connected() && flue.leaks().size() <= 1 ? java.util.List.of(cell.relative(face))
                : !flue.leaks().isEmpty() ? flue.leaks() : flue.stacks();
        // oil sludge burns dirty: more smoke
        boolean dirty = rTanks[unit.slots().size() > 1 ? 1 : 0].getFluid().getFluid() == ModFluids.OIL_SLUDGE.source().get();
        for (BlockPos p : at)
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, p.getX() + 0.5, p.getY() + 0.7, p.getZ() + 0.5,
                    dirty ? 7 : 2, dirty ? 0.4 : 0.25, 0.3, dirty ? 0.4 : 0.25, 0.02);
    }

    /** Boiler of a power station (placed so by the station): its fan draws on the station's own turbine sets (house load), and
     *  its feedwater gets make-up water (the station's water treatment). Player-built boilers have neither. */
    private boolean houseSupply;

    public boolean houseSupply() { return houseSupply; }

    public void setHouseSupply(boolean on) {
        if (houseSupply == on) return;
        houseSupply = on;
        setChanged();
    }

    /** Range of the house supply: the station's turbine sets within it. */
    public static final int HOUSE_RANGE = 160;

    /** House load and make-up of a station's boiler: the fan's buffer topped up from the turbine sets' generators (what they
     *  made and have not sent yet), the feedwater kept above half with fresh water. */
    private void tickHouse() {
        if (!houseSupply || level == null) return;
        int want = energy.getMaxEnergyStored() / 2 - energy.getEnergyStored();
        if (want > 0)
            for (int k = 0; k < 4 && want > 0; k++) {
                int need = want;
                ProcessControllerBlockEntity t = PlatformLink.nearest(this, MachineType.STEAM_TURBINE, HOUSE_RANGE, o -> o.generated.getEnergyStored() > 0 && o.generated.getEnergyStored() >= Math.min(need, 1));
                if (t == null) break;
                int n = t.generated.extractEnergy(want, false);
                if (n <= 0) break;
                energy.set(energy.getEnergyStored() + n);
                want -= n;
            }
        for (int i = 0; i < unit.slots().size(); i++) {
            RefineryUnit.Slot sl = unit.slots().get(i);
            if (!sl.input() || !sl.key().equals("feedwater")) continue;
            FluidTank t = rTanks[i];
            if (t.getFluidAmount() < t.getCapacity() / 2)
                t.fill(new FluidStack(Fluids.WATER, t.getCapacity() / 2 - t.getFluidAmount()), IFluidHandler.FluidAction.EXECUTE);
        }
    }

    /** Turbine set: FE made last tick, exhaust condensed (full output), FE waiting in its buffer. */
    public int feMade() { return feMade; }
    public boolean condensing() { return condensing; }
    public int generatedStored() { return generated.getEnergyStored(); }

    /** Hook (compat/create): the fluid handler of a Create contraption (a train's tank wagon) whose blocks take in the
     *  given block position, or null. */
    public static java.util.function.BiFunction<net.minecraft.world.level.Level, BlockPos, IFluidHandler> contraptionFluids = (l, p) -> null;

    /** The loading arm's spout cell, in the machine's frame (the tank goes under it). */
    public static final BlockPos LOADING_SPOUT = new BlockPos(1, 3, 0);

    /** Loading arm: fills the tank under its spout (the first block with a fluid handler, or a Create contraption's tanks,
     *  down to 4 blocks under the spout cell), as fast as its shaft turns. */
    private int load(int max) {
        BlockPos o = origin();
        if (o == null || level == null || max <= 0 || rTanks[0].isEmpty()) return 0;
        Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
        BlockPos spout = Multiblock.toWorld(o, facing, LOADING_SPOUT);
        for (int k = 1; k <= 4; k++) {
            BlockPos p = spout.below(k);
            if (!level.hasChunkAt(p)) return 0;
            IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, p, Direction.UP);
            if (h == null) h = contraptionFluids.apply(level, p);
            if (h == null) {
                if (!level.getBlockState(p).isAir()) return 0;
                continue;
            }
            int n = h.fill(rTanks[0].drain(max, IFluidHandler.FluidAction.SIMULATE), IFluidHandler.FluidAction.EXECUTE);
            if (n > 0) proc(rTanks[0], -rTanks[0].drain(n, IFluidHandler.FluidAction.EXECUTE).getAmount());
            return n;
        }
        return 0;
    }

    /** The fluid handler of the block in front of a port. */
    @Nullable
    private IFluidHandler neighbour(int port) {
        BlockPos o = origin();
        if (o == null || level == null) return null;
        Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
        MachineData.Port p = MachineData.get(type).ports.get(port);
        Direction face = Multiblock.toWorld(facing, p.face());
        BlockPos target = Multiblock.toWorld(o, facing, p.local()).relative(face);
        if (!level.hasChunkAt(target)) return null;
        return level.getCapability(Capabilities.FluidHandler.BLOCK, target, face.getOpposite());
    }

    /** Pushes up to max mB of the tank into the block in front of one port. */
    private void pushPort(int port, FluidTank tank, int max) {
        if (tank.isEmpty()) return;
        IFluidHandler h = neighbour(port);
        if (h == null && tank.getFluid().is(STEAM_TAG) && com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.steamPush != null
                && level != null) {
            // steam into a Mekanism chemical handler (pressurized tube, industrial turbine valve)
            BlockPos o = origin();
            if (o == null) return;
            Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
            MachineData.Port p = MachineData.get(type).ports.get(port);
            Direction face = Multiblock.toWorld(facing, p.face());
            BlockPos target = Multiblock.toWorld(o, facing, p.local()).relative(face);
            if (!level.hasChunkAt(target)) return;
            int n = com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.steamPush.push(level, target, face.getOpposite(),
                    tank.drain(max, IFluidHandler.FluidAction.SIMULATE));
            if (n > 0) tank.drain(n, IFluidHandler.FluidAction.EXECUTE);
            return;
        }
        if (h == null) return;
        int n = h.fill(tank.drain(max, IFluidHandler.FluidAction.SIMULATE), IFluidHandler.FluidAction.EXECUTE);
        if (n > 0) tank.drain(n, IFluidHandler.FluidAction.EXECUTE);
    }

    /** The item output into the inventory in front of its port. */
    private void pushItems(int port) {
        ItemStack have = rItems.getStackInSlot(0);
        if (have.isEmpty() || level == null) return;
        BlockPos o = origin();
        if (o == null) return;
        Direction facing = getBlockState().getValue(FormedPartBlock.FACING);
        MachineData.Port p = MachineData.get(type).ports.get(port);
        Direction face = Multiblock.toWorld(facing, p.face());
        BlockPos target = Multiblock.toWorld(o, facing, p.local()).relative(face);
        if (!level.hasChunkAt(target)) return;
        IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, target, face.getOpposite());
        if (h == null) return;
        ItemStack left = net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(h, have.copy(), false);
        rItems.setStackInSlot(0, left);
    }

    public FluidTank crudeTank() { return crude; }
    public FluidTank desaltedTank() { return desalted; }
    public FluidTank sludgeTank() { return sludge; }

    private void tickTower() {
        int fe = Config.SMALL_TOWER_FE.get();
        int max = Config.SMALL_TOWER_FLOW.get();
        powered = energy.getEnergyStored() >= fe;
        int flow = powered ? max : max / 4;
        int move = Math.min(flow, Math.min(hot.getFluidAmount(), cold.getSpace()));
        working = move > 0;
        rateNow = move;
        if (move > 0) {
            hot.drain(move, IFluidHandler.FluidAction.EXECUTE);
            // make-up water (the refinery site's water network): the evaporated water is replaced
            int out = makeUp ? move : (int) Math.round(move * (1 - Config.TOWER_EVAPORATION.get()));
            cold.fill(new FluidStack(Fluids.WATER, out), IFluidHandler.FluidAction.EXECUTE);
            if (powered) energy.use(fe);
        }
        push(MachineData.PortKind.COLD, cold, max * 2);
    }

    /** Small cooling tower: its basin gets make-up water (placed so on the refinery site), so its loop never dries out. */
    private boolean makeUp;

    public boolean makeUp() { return makeUp; }

    public void setMakeUp(boolean on) {
        if (makeUp == on) return;
        makeUp = on;
        setChanged();
    }

    private static final TagKey<Fluid> STEAM_TAG = TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", "steam"));

    /** Steam made by the steam plant: the first of the config's steam fluids that exists (Modern Industrialization's, the
     *  c:steam tag), else ours. */
    public static Fluid steamFluid() {
        try {
            for (String s : Config.STEAM_FLUIDS.get()) {
                if (s.startsWith("#")) {
                    TagKey<Fluid> tag = TagKey.create(Registries.FLUID, ResourceLocation.parse(s.substring(1)));
                    for (var h : BuiltInRegistries.FLUID.getTagOrEmpty(tag))
                        if (h.value().isSource(h.value().defaultFluidState()) && h.value() != ModFluids.SUPERHEATED_STEAM.source().get()) return h.value();
                } else {
                    ResourceLocation id = ResourceLocation.tryParse(s);
                    if (id != null && BuiltInRegistries.FLUID.containsKey(id)) return BuiltInRegistries.FLUID.get(id);
                }
            }
        } catch (IllegalStateException ignored) {
            // config not loaded (recipe pages on a client): ours
        }
        return ModFluids.STEAM.source().get();
    }

    // ------------------------------------------------------------------ GUI accessors

    public int energyStored() { return energy.getEnergyStored(); }
    public int energyCap() { return energy.getMaxEnergyStored(); }

    /** Rated input of a motor (the server config may not be there yet when a client builds the block entity). */
    public static int motorMaxFe(MachineType t) {
        try {
            return t == MachineType.MOTOR_M ? Config.MOTOR_M_MAX_FE.get()
                    : t == MachineType.MOTOR_XL ? Config.MOTOR_XL_MAX_FE.get() : Config.MOTOR_MAX_FE.get();
        } catch (IllegalStateException e) {
            return t == MachineType.MOTOR_M ? 3511 : t == MachineType.MOTOR_XL ? 234057 : 17320;
        }
    }

    /** Efficiency of a motor (energy turned into rotation). */
    public static double motorEfficiency(MachineType t) {
        try {
            return t == MachineType.MOTOR_M ? Config.MOTOR_M_EFFICIENCY.get()
                    : t == MachineType.MOTOR_XL ? Config.MOTOR_XL_EFFICIENCY.get() : Config.MOTOR_EFFICIENCY.get();
        } catch (IllegalStateException e) {
            return t == MachineType.MOTOR_M ? 0.954 : t == MachineType.MOTOR_XL ? 0.975 : 0.953;
        }
    }
    public ItemStack feedStack() { return items.getStackInSlot(0); }

    /** Empties the feed slot (the machine is taken apart). */
    public ItemStack takeFeed() {
        ItemStack s = items.getStackInSlot(0).copy();
        items.setStackInSlot(0, ItemStack.EMPTY);
        return s;
    }
    public FluidTank waterTank() { return water; }
    public FluidTank gasTank() { return gas; }
    public FluidTank hotTank() { return hot; }
    public FluidTank coldTank() { return cold; }
    public double pending() { return pending; }
    public boolean working() { return working; }
    public boolean powered() { return powered; }
    public double rateNow() { return rateNow; }

    /** A station's black start: the energy buffer full. */
    public void chargeFull() { energy.set(energy.getMaxEnergyStored()); setChanged(); }

    /** Testing: sets the energy buffer (FE). */
    public void testEnergy(int fe) { energy.set(fe); }

    /** Testing: a motor that tripped its thermal protection at the given winding temperature. */
    public void testTrip(float windingC) {
        this.windingC = windingC;
        tripped = true;
    }

    /** Testing: puts items into the item output of a refinery unit. */
    public void testItemOut(ItemStack stack) { rItems.setStackInSlot(0, stack); }

    /** /mdg fuel: fills the machine so it runs (digester: wheat, water, energy; tower: hot water in, cold out emptied, energy). */
    public void demoFill() { demoFill(true, null); }

    /** Site placement: the input buffers full of their own fluid, no energy (nothing starts by itself); a storage tank gets `store`. */
    public void prefill(@Nullable Fluid store) { demoFill(false, store); }

    private void demoFill(boolean withEnergy, @Nullable Fluid store) {
        if (withEnergy) energy.set(Integer.MAX_VALUE);
        if (unit != null && unit.special() == RefineryUnit.Special.STORE && store != null)
            rTanks[0].fill(new FluidStack(store, rTanks[0].getCapacity()), IFluidHandler.FluidAction.EXECUTE);
        if (type == MachineType.MOTOR_XL) {
            cold.fill(new FluidStack(Fluids.WATER, 8000), IFluidHandler.FluidAction.EXECUTE);
            hot.drain(hot.getFluidAmount(), IFluidHandler.FluidAction.EXECUTE);
        } else if (unit != null) {
            // a storage tank stays empty (filling it with any fluid would block what it is there to store)
            // (placement fill only: a pass-through buffer such as the crude manifold gets its input too)
            boolean passBuffer = !withEnergy && unit.special() == RefineryUnit.Special.STORE && type != MachineType.STORAGE_TANK;
            for (int i = 0; (unit.special() != RefineryUnit.Special.STORE || passBuffer) && i < unit.slots().size(); i++) {
                RefineryUnit.Slot sl = unit.slots().get(i);
                if (!sl.input()) continue;
                if (sl.isItem()) {
                    rItemsIn.setStackInSlot(0, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(sl.item())), 64));
                    continue;
                }
                Fluid f = null;
                for (String a : sl.accepts()) {
                    if (a.startsWith("#")) {
                        TagKey<Fluid> tag = TagKey.create(Registries.FLUID, ResourceLocation.parse(a.substring(1)));
                        for (var h : BuiltInRegistries.FLUID.getTagOrEmpty(tag))
                            if (h.value().isSource(h.value().defaultFluidState())) { f = h.value(); break; }
                        if (f != null) break;
                        continue;
                    }
                    ResourceLocation id = ResourceLocation.tryParse(a);
                    if (id != null && BuiltInRegistries.FLUID.containsKey(id)) { f = BuiltInRegistries.FLUID.get(id); break; }
                }
                if (sl.accepts().isEmpty() && !passBuffer) f = ModFluids.REFINERY_GAS.source().get();
                if (f != null && f != Fluids.EMPTY) rTanks[i].fill(new FluidStack(f, rTanks[i].getCapacity()), IFluidHandler.FluidAction.EXECUTE);
            }
        } else if (type == MachineType.SEPARATOR) {
            crude.fill(new FluidStack(ModFluids.CRUDE_OIL.source().get(), 16000), IFluidHandler.FluidAction.EXECUTE);
        } else if (type.isMotor()) {
            // energy only
        } else if (type == MachineType.DIGESTER) {
            items.setStackInSlot(0, new ItemStack(net.minecraft.world.item.Items.WHEAT, 64));
            water.fill(new FluidStack(Fluids.WATER, 8000), IFluidHandler.FluidAction.EXECUTE);
        } else {
            hot.fill(new FluidStack(ModFluids.HOT_WATER.get(), 8000), IFluidHandler.FluidAction.EXECUTE);
            cold.drain(cold.getFluidAmount(), IFluidHandler.FluidAction.EXECUTE);
        }
        setChanged();
    }

    public void addViewer() { viewers++; sync(); }
    public void removeViewer() { viewers = Math.max(0, viewers - 1); }

    public List<net.minecraft.network.chat.Component> statusLines() {
        String k = "gui.mekanismdieselgenerators.process.";
        if (type == MachineType.DIGESTER) {
            return List.of(net.minecraft.network.chat.Component.translatable(k + "digester.status",
                    feedStack().getCount(), water.getFluidAmount(), (int) pending, gas.getFluidAmount(), energy.getEnergyStored()));
        }
        if (unit != null && unit.special() == RefineryUnit.Special.TURBINE) {
            boolean ok = condensing || !working;
            return List.of(net.minecraft.network.chat.Component.translatable(k + "turbine.status", (int) rateNow, feMade,
                            rTanks[0].getFluidAmount(), generated.getEnergyStored()),
                    net.minecraft.network.chat.Component.translatable(k + (ok ? "turbine.condensing" : "turbine.back_pressure"))
                            .withStyle(ok ? net.minecraft.ChatFormatting.GRAY : net.minecraft.ChatFormatting.GOLD));
        }
        if (unit != null) {
            StringBuilder b = new StringBuilder();
            for (FluidTank t : rTanks) if (t != null) b.append(b.isEmpty() ? "" : ", ").append(t.getFluidAmount());
            boolean onShaft = unit.special() == RefineryUnit.Special.BOILER ? !fanOnFe : unit.shaft();
            var st = net.minecraft.network.chat.Component.translatable(k + "unit.status", b.toString(), (int) rateNow,
                    onShaft ? Math.round(shaftRpm) + " rpm" : energy.getEnergyStored() + " FE");
            var d = dumpLine();
            return d == null ? List.of(st) : List.of(st, d);
        }
        if (type == MachineType.SEPARATOR) {
            var st = net.minecraft.network.chat.Component.translatable(k + "separator.status",
                    crude.getFluidAmount(), desalted.getFluidAmount(), sludge.getFluidAmount(), (int) rateNow, Math.round(shaftRpm));
            var d = dumpLine();
            return d == null ? List.of(st) : List.of(st, d);
        }
        if (type.isMotor()) {
            var st = net.minecraft.network.chat.Component.translatable(k + "motor.status",
                    motorFeDrawn, Math.round(motorRpm), Math.round(motorStress), Math.round(motorCapacity), energy.getEnergyStored());
            return motorAnalog() ? List.of(st, net.minecraft.network.chat.Component.translatable("gui.mekanismdieselgenerators.redstone_analog", rsStrength))
                    : List.of(st);
        }
        return List.of(net.minecraft.network.chat.Component.translatable(k + "cooltower.status",
                hot.getFluidAmount(), cold.getFluidAmount(), (int) rateNow, energy.getEnergyStored()));
    }

    /** Jade: how many tanks dump their excess / everything (null when none does). */
    @Nullable
    private net.minecraft.network.chat.Component dumpLine() {
        int ex = 0, all = 0;
        for (int i = 0; i < meters().size(); i++) {
            if (!dumpable(i)) continue;
            if (dump[i] == DumpMode.EXCESS) ex++;
            else if (dump[i] == DumpMode.DUMP) all++;
        }
        if (itemDump) ex++;
        if (ex == 0 && all == 0) return null;
        return net.minecraft.network.chat.Component.translatable("gui.mekanismdieselgenerators.process.dump_status", ex, all)
                .withStyle(net.minecraft.ChatFormatting.GRAY);
    }

    // ------------------------------------------------------------------ save / sync

    private void sync() {
        syncTimer = 0;
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("Energy", energy.getEnergyStored());
        tag.put("Items", items.serializeNBT(reg));
        tag.put("Water", water.writeToNBT(reg, new CompoundTag()));
        tag.put("Gas", gas.writeToNBT(reg, new CompoundTag()));
        tag.put("Hot", hot.writeToNBT(reg, new CompoundTag()));
        tag.put("Cold", cold.writeToNBT(reg, new CompoundTag()));
        tag.putDouble("Pending", pending);
        tag.putDouble("GasFrac", gasFrac);
        tag.putBoolean("Working", working);
        tag.putBoolean("Powered", powered);
        tag.putDouble("Rate", rateNow);
        tag.putBoolean("PlcStop", plcStop);
        tag.putFloat("RateSp", rateSp);
        tag.putInt("MotorFe", motorFeDrawn);
        tag.putFloat("MotorRpm", motorRpm);
        tag.putFloat("MotorStress", motorStress);
        tag.putFloat("MotorCap", motorCapacity);
        tag.putInt("SoundMix", soundMix);
        tag.putFloat("Winding", windingC);
        tag.putFloat("Cooler", coolerShare);
        tag.putBoolean("Stalled", motorStalled);
        tag.putBoolean("Tripped", tripped);
        tag.putBoolean("Protection", protection);
        tag.putInt("Redstone", redstoneMode.ordinal());
        if (motorModeSet) tag.putBoolean("MotorAnalog", motorAnalog);
        tag.putBoolean("RsPowered", rsPowered);
        if (makeUp) tag.putBoolean("MakeUp", true);
        if (itemDump) tag.putBoolean("ItemDump", true);
        if (type == MachineType.MOTOR_XL) tag.putDouble("PowerShare", powerShare);
        if (unit != null) tag.putDouble("LoadAvg", loadAvg);
        if (unit != null || type == MachineType.SEPARATOR) {
            meters();
            byte[] d = new byte[dump.length];
            boolean any = false;
            for (int i = 0; i < d.length; i++) { d[i] = (byte) dump[i].ordinal(); any |= d[i] != 0; }
            if (any) tag.putByteArray("Dump", d);
        }
        if (unit != null) {
            for (int i = 0; i < rTanks.length; i++) {
                if (rTanks[i] != null && (i == 0 || rTanks[i] != rTanks[0])) tag.put("R" + i, rTanks[i].writeToNBT(reg, new CompoundTag()));
                tag.putDouble("RF" + i, rFrac[i]);
            }
            tag.put("RItems", rItems.serializeNBT(reg));
            tag.put("RItemsIn", rItemsIn.serializeNBT(reg));
            tag.putFloat("ShaftRpm", shaftRpm);
            tag.putBoolean("ShaftStalled", shaftStalled);
            if (unit.special() == RefineryUnit.Special.TURBINE) {
                tag.putInt("Generated", generated.getEnergyStored());
                tag.putInt("FeMade", feMade);
                tag.putBoolean("Condensing", condensing);
            }
            if (unit.special() == RefineryUnit.Special.BOILER) tag.putBoolean("FanOnFe", fanOnFe);
            if (houseSupply) tag.putBoolean("HouseSupply", true);
        }
        if (type == MachineType.SEPARATOR) {
            tag.put("Crude", crude.writeToNBT(reg, new CompoundTag()));
            tag.put("Desalted", desalted.writeToNBT(reg, new CompoundTag()));
            tag.put("Sludge", sludge.writeToNBT(reg, new CompoundTag()));
            tag.putDouble("SludgeFrac", sludgeFrac);
            tag.putFloat("ShaftRpm", shaftRpm);
            tag.putBoolean("ShaftStalled", shaftStalled);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        energy.set(tag.getInt("Energy"));
        if (tag.contains("Items")) items.deserializeNBT(reg, tag.getCompound("Items"));
        water.readFromNBT(reg, tag.getCompound("Water"));
        gas.readFromNBT(reg, tag.getCompound("Gas"));
        hot.readFromNBT(reg, tag.getCompound("Hot"));
        cold.readFromNBT(reg, tag.getCompound("Cold"));
        pending = tag.getDouble("Pending");
        gasFrac = tag.getDouble("GasFrac");
        working = tag.getBoolean("Working");
        powered = tag.getBoolean("Powered");
        rateNow = tag.getDouble("Rate");
        plcStop = tag.getBoolean("PlcStop");
        rateSp = tag.contains("RateSp") ? tag.getFloat("RateSp") : 1f;
        motorFeDrawn = tag.getInt("MotorFe");
        motorRpm = tag.getFloat("MotorRpm");
        motorStress = tag.getFloat("MotorStress");
        motorCapacity = tag.getFloat("MotorCap");
        soundMix = tag.contains("SoundMix") ? tag.getInt("SoundMix") : -1;
        windingC = tag.contains("Winding") ? tag.getFloat("Winding") : AMBIENT;
        coolerShare = tag.contains("Cooler") ? tag.getFloat("Cooler") : 1;
        tripped = tag.getBoolean("Tripped");
        motorStalled = tag.getBoolean("Stalled");
        protection = !tag.contains("Protection") || tag.getBoolean("Protection");
        redstoneMode = tag.contains("Redstone") ? com.jambonbeurre78.mdg.genset.RedstoneMode.byOrdinal(tag.getInt("Redstone"))
                : com.jambonbeurre78.mdg.genset.RedstoneMode.IGNORED;
        motorModeSet = tag.contains("MotorAnalog");
        motorAnalog = motorModeSet && tag.getBoolean("MotorAnalog");
        rsPowered = tag.getBoolean("RsPowered");
        makeUp = tag.getBoolean("MakeUp");
        houseSupply = tag.getBoolean("HouseSupply");
        itemDump = tag.getBoolean("ItemDump");
        powerShare = tag.contains("PowerShare") ? tag.getDouble("PowerShare") : 1;
        loadAvg = tag.getDouble("LoadAvg");
        if (unit != null || type == MachineType.SEPARATOR) {
            byte[] d = tag.getByteArray("Dump");
            if (meters == null) pendingDump = d;          // (the meters are made on the first tick, from the loaded tanks)
            else for (int i = 0; i < dump.length; i++) dump[i] = DumpMode.byOrdinal(i < d.length ? d[i] : 0);
        }
        if (unit != null) {
            for (int i = 0; i < rTanks.length; i++) {
                if (rTanks[i] != null && tag.contains("R" + i)) rTanks[i].readFromNBT(reg, tag.getCompound("R" + i));
                rFrac[i] = tag.getDouble("RF" + i);
            }
            if (tag.contains("RItems")) rItems.deserializeNBT(reg, tag.getCompound("RItems"));
            if (tag.contains("RItemsIn")) rItemsIn.deserializeNBT(reg, tag.getCompound("RItemsIn"));
            shaftRpm = tag.getFloat("ShaftRpm");
            shaftStalled = tag.getBoolean("ShaftStalled");
            generated.set(tag.getInt("Generated"));
            feMade = tag.getInt("FeMade");
            condensing = tag.getBoolean("Condensing");
            fanOnFe = tag.getBoolean("FanOnFe");
        }
        if (tag.contains("Crude")) {
            crude.readFromNBT(reg, tag.getCompound("Crude"));
            desalted.readFromNBT(reg, tag.getCompound("Desalted"));
            sludge.readFromNBT(reg, tag.getCompound("Sludge"));
            sludgeFrac = tag.getDouble("SludgeFrac");
            shaftRpm = tag.getFloat("ShaftRpm");
            shaftStalled = tag.getBoolean("ShaftStalled");
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        saveAdditional(t, reg);
        return t;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
