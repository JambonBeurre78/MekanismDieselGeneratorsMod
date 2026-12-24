package com.jambonbeurre78.mdg.genset;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.exhaust.GensetExhaustHandler;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The only block entity of a formed genset (cell P of the control panel / V16 control cabinet).
 * Server: engine state machine, fuel, FE output, cooling water, exhaust. Client: sounds.
 */
public class GensetControllerBlockEntity extends BlockEntity {
    public enum EngineState { OFF, CRANKING, STARTING, IDLE, RUNNING, STOPPING }

    private static final double LOAD_ALPHA = 1.0 - Math.exp(-1.0 / 40.0); // time constant 2 s
    private static final double RADIATOR_TAU = 1200.0;                     // ticks
    private static final double FULL_LOAD_RISE = 65.0;                     // 20 -> 85 C at full load
    private static final int COOLANT_TANK = 4000;
    /** Heat lost through the block without radiator or water (x temperature rise). */
    private static final double PASSIVE_LOSS = 0.25;
    /** Thermostat opening temperature: no cooling at all below it while running. */
    private static final double THERMOSTAT_C = 72.0;
    private static final double WATER_IN_C = 20.0, HOT_WATER_C = 80.0;

    /** The engine (community engines: the built-in engine they behave like, set from their definition). */
    public MachineType type;

    // synced to the client
    private EngineState state = EngineState.OFF;
    private int notch;
    private int stateTicks;
    private double load;
    /** Engine setting that picks the notch and the fuel use: the load, or the hand throttle. */
    private double setting;
    private double temperature = Double.NaN;
    @Nullable private BlockPos stackPos;
    /** Silencers on the exhaust line (synced: the client turns the sounds down). */
    private int silencers;

    private boolean manualOn;
    private boolean powered;
    private RedstoneMode redstoneMode = RedstoneMode.HIGH;
    /** Hand throttle: -1 = automatic (follows the load), 0..100 = forced engine setting in %. */
    private int throttle = -1;
    // live values for the GUI
    private double rpm;
    private int producedPerTick;
    private double fuelRate;
    private int viewers;
    private boolean overheatLock;
    private int rampTicks;
    private int energy;
    private int extractedLastTick, extractedThisTick;
    /** Starter battery (FE; the marine engine: starting air), -1 = not set yet (full). */
    private double starter = -1;
    private int guiStarterPct = 100;
    /** Fuel burnt since the last emission event (api/ExhaustEmissionEvent), and which. */
    private int burnedMb;
    @Nullable private net.minecraft.world.level.material.Fluid burnedFuel;
    /** Shaft output engines (TDI): what the Create drive end asks for (FE/t), and when it last asked. */
    private int shaftWant;
    private long shaftWantTime = -100;
    private double fuelDebt;
    private double exhaustEff = 1.0;
    private int syncTimer;
    private int guiFeMax;
    private boolean guiPolluting;
    private long energySent;

    private final FluidTank fuel = new FluidTank(16000, this::isFuel) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    /** Marine engine: heavy fuel tank. */
    private final FluidTank heavy = new FluidTank(64000, this::isHeavyFuel) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    /** Dual-fuel engine (W50): natural gas tank; on gas once warm, with a little diesel as pilot fuel. */
    private final FluidTank gas = new FluidTank(64000, this::isGas) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private boolean onGas;
    private double pilotDebt;
    /** Oil loop engine (W50): oil taken by the oil out port this second, and whether the loop ran last second. */
    private int oilOutThisSecond;
    private boolean oilCirculating = true;
    /** Oil loop engine: the flow seen at the oil out port over the last second (mB/t), shown in the GUI. */
    private int oilFlow;
    private boolean onHeavy, stoppedOnHeavy;
    private int heavyTimer, lightFlush;
    private double steamDebt;
    private final FluidTank cold = new FluidTank(COOLANT_TANK, s -> s.is(FluidTags.WATER) || s.is(ModFluids.HOT_WATER_TAG)) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private final FluidTank hot = new FluidTank(COOLANT_TANK) {
        @Override
        protected void onContentsChanged() { setChanged(); }
    };
    private final GensetExhaustHandler exhaust = new GensetExhaustHandler();
    protected Maintenance maintenance;

    // client only
    private Object soundController;

    public GensetControllerBlockEntity(BlockPos pos, BlockState blockState) {
        this(ModBlockEntities.GENSET_CONTROLLER.get(), pos, blockState, ((FormedPartBlock) blockState.getBlock()).type);
    }

    protected GensetControllerBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> beType, BlockPos pos,
                                          BlockState blockState, MachineType type) {
        super(beType, pos, blockState);
        this.type = type;
        this.maintenance = new Maintenance(type);
    }

    // ------------------------------------------------------------------ engine values (community engines override them)

    /** Name shown in the GUI, messages and tooltips. */
    public Component engineName() { return Component.translatable("machine.mekanismdieselgenerators." + type.id()); }

    /** Id for scripts and events (api/ExhaustEmissionEvent, ComputerCraft). */
    public String engineId() { return type.id(); }

    public int[] notchRpm() { return type.notchRpm; }

    public int rpmScale() { return type.rpmScale; }

    public int ratedKw() { return type.ratedKw; }

    public float soundPitch() { return type.soundPitch; }

    /** Sound event of one of the engine's sounds (start, idle_loop, shutdown...), null if it has none. */
    @Nullable
    public net.minecraft.sounds.SoundEvent soundEvent(String name) {
        return com.jambonbeurre78.mdg.registry.ModSounds.get(type.soundSet + "." + name);
    }

    /** Sound lengths follow the pitch: the same sound played faster is shorter. */
    protected double pitchScale() { return 1.0; }

    public int startTicks() { return (int) Math.round(type.startTicks * pitchScale()); }

    public int shutdownTicks() { return (int) Math.round(type.shutdownTicks * pitchScale()); }

    public int rampUpTicks() { return (int) Math.round(type.rampUpTicks * pitchScale()); }

    public int rampDownTicks() { return (int) Math.round(type.rampDownTicks * pitchScale()); }

    protected int baseCrankTicks() { return (int) Math.round(type.crankTicks() * pitchScale()); }

    /** Uses the fixed mB/t of the config (diesel gensets) rather than the fuel energy model. */
    protected boolean fixedFuelRate() { return type.fixedFuelRate(); }

    /** Share of the fuel energy turned into FE (energy model). */
    protected double efficiency() {
        double e = Config.EFFICIENCY.get(type).get();
        return supervised() ? Math.min(0.95, e * com.jambonbeurre78.mdg.api.PlantControl.BONUS) : e;
    }

    // supervision by a PLC (automation mod, api/PlantControl): better fuel use while it is renewed
    private long supervisedUntil;

    public void supervise(int ticks) { if (level != null) supervisedUntil = level.getGameTime() + ticks; }

    public EngineState state() { return state; }

    @Nullable
    public Maintenance.Part brokenPart() { return maintenance.broken(); }

    public boolean supervised() { return level != null && level.getGameTime() < supervisedUntil; }

    protected int fuelTankSize() { return type.fuelTankSize(Config.FUEL_TANK.get()); }

    /** Whether this engine burns a fluid. */
    protected boolean acceptsFuelHere(FluidStack s) { return acceptsFuel(type, s); }

    /** A redstone signal next to this cell controls the engine: any block of the machine (only the control panel
     *  up to 1.4.2, and the turboshaft has none). */
    protected boolean redstoneCell(MachineData.Cell c) { return true; }

    // ------------------------------------------------------------------ geometry

    /** Cells, ports, outlet and fans of the engine. */
    public MachineData machineData() { return MachineData.get(type); }

    private MachineData data() { return machineData(); }

    private Direction facing() { return getBlockState().getValue(FormedPartBlock.FACING); }

    private BlockPos origin() { return Multiblock.origin(worldPosition, facing(), data().controller); }

    private BlockPos world(BlockPos local) { return Multiblock.toWorld(origin(), facing(), local); }

    public Vec3 engineCenter() {
        BlockPos o = origin();
        Direction f = facing();
        // rotate the centre point (layout frame) around the origin block centre
        double lx = data().cx - 0.5, lz = data().cz - 0.5;
        double wx, wz;
        switch (f) {
            case EAST -> { wx = -lz; wz = lx; }
            case SOUTH -> { wx = -lx; wz = -lz; }
            case WEST -> { wx = lz; wz = -lx; }
            default -> { wx = lx; wz = lz; }
        }
        return new Vec3(o.getX() + 0.5 + wx, o.getY() + data().cy, o.getZ() + 0.5 + wz);
    }

    public BlockPos outletWorld() { return world(data().outlet); }

    // ------------------------------------------------------------------ fuel

    /** Game tests only: one more fuel of the diesel engines (the tests run side by side, so changing the shared config
     * list in one test would change it under another one). */
    @Nullable public static volatile net.minecraft.world.level.material.Fluid testFuel;

    private boolean isFuel(FluidStack s) {
        if (testFuel != null && type.kind == MachineType.Kind.DIESEL && s.getFluid() == testFuel) return true;
        return acceptsFuelHere(s);
    }

    /** Whether an engine burns a fluid (its fuel tag or the config list; the config's defaults before it is loaded). */
    public static boolean acceptsFuel(MachineType type, FluidStack s) {
        // the fuel table can refuse a fuel in an environment (efficiency 0); gas oil and kerosene burn in every diesel engine
        return FuelTable.allows(type.kind, s) && (s.is(com.jambonbeurre78.mdg.registry.ModTags.fuels(type))
                || type.kind == MachineType.Kind.DIESEL && s.is(com.jambonbeurre78.mdg.registry.ModTags.DIESEL_EXTRA)
                || matches(configList(type.kind == MachineType.Kind.DIESEL ? Config.FUEL_TAGS : Config.MACHINE_FUELS.get(type)), s));
    }

    /** Rated output (FE/t) and full-load fuel use (mB/t) of an engine on a fuel, as burnFuel() computes them (for EMI). */
    public static int ratedFe(MachineType t) {
        return (int) Math.min(Integer.MAX_VALUE / 40, Math.round(cfg(Config.FE_MAX.get(t)) * cfg(Config.POWER_MULTIPLIER)));
    }

    public static double fullLoadFuelRate(MachineType t, FluidStack f) {
        double rate = t.fixedFuelRate() ? cfg(Config.FUEL_MAX.get(t)) * cfg(Config.POWER_MULTIPLIER) * FuelEnergy.fixedRateFactor(f, t.kind)
                : ratedFe(t) / Math.max(1.0, FuelEnergy.of(f) * cfg(Config.EFFICIENCY.get(t)) * FuelTable.efficiency(f, t.kind));
        return rate * cfg(Config.FUEL_MULTIPLIER);
    }

    private static double cfg(net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<? extends Number> v) {
        try {
            return v.get().doubleValue();
        } catch (IllegalStateException e) {
            return v.getDefault().doubleValue();
        }
    }

    /** Heavy fuels of the marine engine (burnt after a minute on light fuel). */
    public static boolean acceptsHeavyFuel(MachineType type, FluidStack s) {
        return type.kind == MachineType.Kind.MARINE && FuelTable.allows(type.kind, s) && (s.is(com.jambonbeurre78.mdg.registry.ModTags.HEAVY_FUELS) || matches(configList(Config.HEAVY_FUELS), s));
    }

    private static java.util.List<? extends String> configList(net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<java.util.List<? extends String>> v) {
        try {
            return v.get();
        } catch (IllegalStateException e) {   // a client not yet in a world: the server config is not there
            return v.getDefault();
        }
    }

    public boolean isFuelFluid(net.minecraft.world.level.material.Fluid f) {
        return isFuel(new FluidStack(f, 1));
    }

    private boolean isHeavyFuel(FluidStack s) {
        return acceptsHeavyFuel(type, s);
    }

    /** Gas of a dual-fuel engine (fuels/w50_gas: methane, natural gas, LNG). */
    public static boolean acceptsGas(MachineType type, FluidStack s) {
        return type.dualFuel() && FuelTable.allows(type.kind, s) && s.is(com.jambonbeurre78.mdg.registry.ModTags.fuels(type.id() + "_gas"));
    }

    private boolean isGas(FluidStack s) {
        return acceptsGas(type, s);
    }

    /** "#namespace:tag" or "namespace:id" entries. */
    public static boolean matches(java.util.List<? extends String> list, FluidStack s) {
        for (String entry : list) {
            boolean tag = entry.startsWith("#");
            ResourceLocation rl = ResourceLocation.tryParse(tag ? entry.substring(1) : entry);
            if (rl == null) continue;
            if (tag ? s.is(TagKey.create(net.minecraft.core.registries.Registries.FLUID, rl))
                    : rl.equals(net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(s.getFluid()))) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ server tick

    /** Parts added to a machine by an update (e.g. the marine water rack) are placed in machines formed before. */
    private boolean partsChecked;

    protected void completeParts() {
        partsChecked = true;
        Direction f = facing();
        for (MachineData.Cell c : data().cells) {
            BlockPos p = world(c.local());
            if (!level.hasChunkAt(p) || !level.isEmptyBlock(p)) continue;
            FormedPartBlock part = com.jambonbeurre78.mdg.registry.ModBlocks.part(type, c.module());
            level.setBlock(p, part.defaultBlockState().setValue(part.cellProperty(), c.index()).setValue(FormedPartBlock.FACING, f), 3);
        }
        PortPartBlockEntity.ensure(level, Multiblock.origin(worldPosition, f, data().controller), f, data());
    }

    /** Tank sizes from the engine's fuel use (also before the first tick: a machine filled as soon as it forms). */
    private void sizeTanks() {
        int cap = fuelTankSize();
        if (fuel.getCapacity() != cap) fuel.setCapacity(cap);
        if (heavy.getCapacity() != 2 * cap) heavy.setCapacity(2 * cap);
        if (gas.getCapacity() != 2 * cap) gas.setCapacity(2 * cap);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!partsChecked) completeParts();
        sizeTanks();
        int water = Math.max(COOLANT_TANK, coolantFlow() * 20);
        if (cold.getCapacity() != water) { cold.setCapacity(water); hot.setCapacity(water); }
        EngineState before = state;
        int notchBefore = notch;
        double ambient = ambient();
        if (Double.isNaN(temperature)) temperature = ambient;

        if (sl.getGameTime() % 10 == 0) pollRedstone();
        boolean signal = redstoneMode == RedstoneMode.HIGH ? powered : redstoneMode == RedstoneMode.LOW && !powered;
        if (dispatchRole != DISPATCH_NONE && dispatchGroup != null) com.jambonbeurre78.mdg.refinery.RefinerySitePower.tick(this);
        // a standby / peaking unit of a site (RefinerySitePower): switched on by hand it is only armed, the site starts it
        boolean byHand = manualOn && (dispatchRole < DISPATCH_STANDBY || dispatchOn);
        boolean wantRun = (byHand || signal) && !overheatLock && maintenance.broken() == null;
        boolean hasFuel = !fuel.isEmpty() || (onHeavy && !heavy.isEmpty());
        boolean firing = state == EngineState.STARTING || state == EngineState.IDLE || state == EngineState.RUNNING;

        extractedLastTick = extractedThisTick;
        extractedThisTick = 0;
        stateTicks++;
        switch (state) {
            case OFF -> {
                load = 0;
                notch = 0;
                onHeavy = false;
                onGas = false;
                // always started on light fuel; the starter needs a crank's worth in its battery (or air bottles)
                if (wantRun && !fuel.isEmpty() && starterReady()) setState(EngineState.CRANKING);
            }
            case CRANKING -> {
                useStarter();
                if (!hasFuel || !wantRun) setState(EngineState.OFF);
                else if (stateTicks >= crankTicks()) setState(EngineState.STARTING);
            }
            case STARTING -> {
                if (!hasFuel || !wantRun) setState(EngineState.STOPPING);
                else if (stateTicks >= Math.max(1, startTicks() - baseCrankTicks())) setState(EngineState.IDLE);
            }
            case IDLE, RUNNING -> {
                if (type.kind == MachineType.Kind.MARINE) marineFuelSwitch(wantRun);
                if (!hasFuel || (!wantRun && lightFlush <= 0)) {
                    stoppedOnHeavy = onHeavy && !hasFuel;
                    setState(EngineState.STOPPING);
                } else {
                    double raw = Math.min(1.0, demand() / (double) feMax());
                    if (throttle >= 0) raw = Math.min(raw, throttle / 100.0);   // governor capped by the hand throttle
                    load += (raw - load) * LOAD_ALPHA;
                    setting += ((throttle >= 0 ? throttle / 100.0 : load) - setting) * LOAD_ALPHA;
                    int n = type.nextNotch(notch, setting);
                    if (n > notch) rampTicks = notch == 0 ? rampUpTicks() : 20;
                    notch = n;
                    EngineState s = notch == 0 ? EngineState.IDLE : EngineState.RUNNING;
                    if (s != state) { state = s; stateTicks = 0; }
                }
            }
            case STOPPING -> {
                load = 0;
                notch = 0;
                if (stateTicks >= shutdownTicks()) setState(EngineState.OFF);
            }
        }
        if (rampTicks > 0) rampTicks--;

        firing = state == EngineState.STARTING || state == EngineState.IDLE || state == EngineState.RUNNING;
        fuelRate = 0;
        if (!firing) fuelShare = 1;
        if (firing) burnFuel();
        tickRpm();

        // exhaust line and smoke
        boolean accelerating = state == EngineState.STARTING || rampTicks > 0;
        exhaust.tick(sl, outletWorld(), firing, smokeLoad(), accelerating);
        exhaustEff = exhaust.efficiency();
        if (sl.getGameTime() % 20 == 0) emit(sl, firing);
        BlockPos st = exhaust.firstStack();
        if (!java.util.Objects.equals(st, stackPos)) { stackPos = st; sync(); }
        if (exhaust.silencers() != silencers) { silencers = exhaust.silencers(); sync(); }

        // power
        producedPerTick = 0;
        if (state == EngineState.IDLE || state == EngineState.RUNNING) {
            double heater = onHeavy ? 0.97 : 1.0;   // heavy fuel heater takes 3 % of the output
            int produced = (int) Math.round(feMax() * load * exhaustEff * thermalFactor() * heater * fuelShare);
            producedPerTick = Math.min(produced, bufferSize() - energy);
            if (starterOn()) chargeStarter(starterDraw() * 0.25);
            energy = Math.min(bufferSize(), energy + produced);
        }
        pushEnergy();
        if (type == MachineType.TURBINE) makeSteam(firing);
        pushHotWater();

        // cooling water
        tickTemperature(ambient, firing);

        // oil and wear
        if (type.oilLoop() && sl.getGameTime() % 20 == 0) {
            oilCirculating = oilOutThisSecond >= oilLoopNeed() * 20;
            oilFlow = oilOutThisSecond / 20;
            oilOutThisSecond = 0;
        }
        if (firing) {
            Maintenance.Part part = maintenance.tick(load, temperature, sl.random, type.oilLoop() && !oilCirculating);
            if (part != null) breakDown(sl, part);
        }

        if (state != before || notch != notchBefore) sync();
        else if (++syncTimer >= (viewers > 0 ? 4 : 40)) sync();
        setChanged();
    }

    /** A part broke: bang, smoke, the engine stops until repaired. */
    private void breakDown(ServerLevel sl, Maintenance.Part part) {
        setState(EngineState.STOPPING);
        Vec3 c = engineCenter();
        sl.playSound(null, c.x, c.y, c.z, net.minecraft.sounds.SoundEvents.ANVIL_LAND, net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 0.5f);
        sl.playSound(null, c.x, c.y, c.z, net.minecraft.sounds.SoundEvents.ITEM_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 0.6f);
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, c.x, c.y + 1, c.z, 30, 1.0, 0.6, 1.0, 0.02);
        Component msg = Component.translatable("message.mekanismdieselgenerators.broken",
                engineName(), part.item().getDescription());
        for (var p : sl.players()) if (p.distanceToSqr(c) < 48 * 48) p.displayClientMessage(msg, false);
        sync();
    }

    public Maintenance maintenance() { return maintenance; }

    /** Oil loop engine: the oil flow its bearings need (mB/t), a 1/320 of the sump each tick. */
    public int oilLoopNeed() { return Math.max(1, maintenance.sumpMb() / 320); }

    public boolean oilCirculating() { return oilCirculating; }

    /** Oil loop engine: mB/t pumped out of the oil out port over the last second. */
    public int oilFlow() { return oilFlow; }

    /** Oil can or replacement part given by a player: true when used (the caller takes one item). */
    public boolean service(net.minecraft.world.item.ItemStack stack) {
        if (!maintenance.service(stack)) return false;
        setChanged();
        sync();
        return true;
    }

    private void setState(EngineState s) {
        state = s;
        stateTicks = 0;
        if (s == EngineState.OFF || s == EngineState.STOPPING) { load = 0; setting = 0; notch = 0; rampTicks = 0; heavyTimer = 0; lightFlush = 0; }
        if (s == EngineState.IDLE) stoppedOnHeavy = false;
    }

    private int crankTicks() {
        boolean slow = (type.radiatorCooled() && temperature < 20.0) || stoppedOnHeavy;
        return slow ? baseCrankTicks() * 2 : baseCrankTicks();
    }

    /**
     * Marine engine: switch to heavy fuel after 60 s, back to light fuel for 10 s before a stop,
     * back to light when the heavy tank runs dry.
     */
    /** Ticks a dual-fuel engine on gas has found its gas tank empty (it goes back to liquid fuel after 5 s). */
    private int gasStarved;

    private void marineFuelSwitch(boolean wantRun) {
        heavyTimer++;
        if (type.dualFuel()) {
            // gas once warm (60 s on liquid fuel), as long as there is gas and pilot fuel; liquid fuel again to stop
            if (wantRun && !onGas && heavyTimer >= 1200 && !gas.isEmpty() && !fuel.isEmpty()) { onGas = true; onHeavy = false; }
            // a gas line fed a trickle keeps it on gas (burnGas tops it up with liquid fuel)
            if (onGas && ((gas.isEmpty() && gasStarved++ > 100) || fuel.isEmpty() || !wantRun)) onGas = false;
            if (!gas.isEmpty()) gasStarved = 0;
            if (onGas) return;
        }
        if (wantRun) {
            if (!onHeavy && heavyTimer >= 1200 && !heavy.isEmpty()) onHeavy = true;
            if (onHeavy && heavy.isEmpty()) onHeavy = false;
            lightFlush = 0;
        } else if (onHeavy && !fuel.isEmpty()) {
            onHeavy = false;
            lightFlush = 200;
        } else if (lightFlush > 0) {
            lightFlush--;
        }
    }

    /** Gas turbine heat recovery boiler: steam from the heat of the fuel burnt (so also at idle, with no power drawn:
     *  15 % of the full-load fuel, as burnFuel() burns it), from the water of the cold port. */
    private void makeSteam(boolean firing) {
        if (!firing || cold.isEmpty() || fuelRate <= 0) return;
        net.minecraft.world.level.material.Fluid steam = steamFluid();
        if (steam == null) return;
        double share = 0.15 + 0.85 * Math.max(load, setting);
        steamDebt += feMax() * share * 0.15 / 10.0;
        int mb = Math.min((int) steamDebt, cold.getFluidAmount());
        if (mb <= 0) return;
        int room = hot.fill(new FluidStack(steam, mb), IFluidHandler.FluidAction.SIMULATE);
        if (room <= 0) return;
        cold.drain(room, IFluidHandler.FluidAction.EXECUTE);
        hot.fill(new FluidStack(steam, room), IFluidHandler.FluidAction.EXECUTE);
        steamDebt -= room;
        if (steamDebt > 1000) steamDebt = 1000;
    }

    @Nullable
    private static net.minecraft.world.level.material.Fluid steamFluid() {
        for (String entry : Config.STEAM_FLUIDS.get()) {
            if (entry.startsWith("#")) {
                ResourceLocation rl = ResourceLocation.tryParse(entry.substring(1));
                if (rl == null) continue;
                for (var h : net.minecraft.core.registries.BuiltInRegistries.FLUID.getTagOrEmpty(TagKey.create(net.minecraft.core.registries.Registries.FLUID, rl))) {
                    if (h.value().isSource(h.value().defaultFluidState())) return h.value();
                }
            } else {
                ResourceLocation rl = ResourceLocation.tryParse(entry);
                if (rl != null && net.minecraft.core.registries.BuiltInRegistries.FLUID.containsKey(rl)) {
                    return net.minecraft.core.registries.BuiltInRegistries.FLUID.get(rl);
                }
            }
        }
        return null;
    }

    /** Fuel at idle, share of the full-load fuel (the rest follows the load): a large slow engine (the W50) idles on a few
     *  per cent of it, the small high-speed engines and the helicopter turbines on more (the big industrial gas turbine, a variable-geometry one, idles on 6 %) (friction, pumping losses, a hot core). */
    public double idleFuel() { return type == MachineType.W50 ? 0.03 : type == MachineType.TURBINE ? 0.06 : 0.15; }

    /** Rated output (FE/t). */
    public int ratedFe() { return feMax(); }

    // ---- dispatch by a site (refinery/RefinerySitePower): base units run when switched on; standby and peaking units,
    //      switched on, are armed and run while the site starts them (dispatchOn)
    public static final int DISPATCH_NONE = 0, DISPATCH_BASE = 1, DISPATCH_STANDBY = 2, DISPATCH_PEAKING = 3;
    private int dispatchRole;
    @Nullable private BlockPos dispatchGroup;
    private boolean dispatchOn;

    public int dispatchRole() { return dispatchRole; }

    @Nullable
    public BlockPos dispatchGroup() { return dispatchGroup; }

    public boolean dispatchOn() { return dispatchOn; }

    /** Site placement: the role of this engine in the site's power plant (group = any position the site's engines share). */
    public void setDispatch(int role, @Nullable BlockPos group) {
        dispatchRole = role;
        dispatchGroup = group;
        setChanged();
    }

    /** A standby unit the site has not started: it keeps the fuel it has (its day tank) and takes none from the site's lines,
     *  which the running units need (a peaking unit's fuel, kerosene, has no other consumer: it tops up). */
    public boolean standingBy() { return dispatchRole == DISPATCH_STANDBY && !dispatchOn && state == EngineState.OFF; }

    /** The gas port takes only the surplus of its pipe network (pipe/SurplusSink): set on the refinery site's W50, whose fuel
     *  gas header feeds the furnaces and the units first; the engine burns what the flares would. */
    private boolean gasSurplusOnly;

    public void setGasSurplusOnly(boolean on) { gasSurplusOnly = on; setChanged(); }

    /** The site starts / stops a standby or peaking unit. */
    public void setDispatchOn(boolean on) {
        if (dispatchOn == on) return;
        dispatchOn = on;
        setChanged();
        sync();
    }

    protected int feMax() {
        return (int) Math.min(Integer.MAX_VALUE / 40, Math.round(Config.FE_MAX.get(type).get() * Config.POWER_MULTIPLIER.get()));
    }

    /** Max water flow of the external circuit: the config value per 16 384 FE/t of the engine. */
    private int coolantFlow() {
        return (int) Math.max(Config.COOLANT_FLOW.get(), Math.round(Config.COOLANT_FLOW.get() * feMax() / 16384.0));
    }

    private int bufferSize() { return feMax() * 20; }

    /** Engine speed: starter, run-up to idle, notch speed, run-down. */
    private void tickRpm() {
        int[] nr = notchRpm();
        double target;
        double k = 0.06;
        switch (state) {
            case CRANKING -> target = type.crankRpm();
            case STARTING -> {
                double f = Math.min(1.0, stateTicks / (double) Math.max(1, startTicks() - baseCrankTicks()));
                target = type.crankRpm() + (nr[0] * 1.15 - type.crankRpm()) * Math.min(1.0, f * 1.6);
                if (f > 0.7) target = nr[0];
            }
            case IDLE, RUNNING -> target = nr[Math.min(notch, nr.length - 1)];
            case STOPPING -> { target = 0; k = 0.02; }
            default -> { target = 0; k = 0.1; }
        }
        rpm += (target - rpm) * k;
        if (rpm < 1 && target == 0) rpm = 0;
    }

    /** Share of the fuel it asked that the engine got on its last injection: a tank fed a trickle (less than it burns) gives
     *  that share of the power, not all of it. */
    private double fuelShare = 1;

    private void burnFuel() {
        if (onGas) { burnGas(); return; }
        FluidTank tank = onHeavy ? heavy : fuel;
        double share = idleFuel() + (1 - idleFuel()) * Math.max(load, setting);
        if (fixedFuelRate()) {
            fuelRate = Config.FUEL_MAX.get(type).get() * share * FuelEnergy.fixedRateFactor(tank.getFluid(), type.kind);
        } else {
            double e = FuelEnergy.of(tank.getFluid()) * efficiency() * FuelTable.efficiency(tank.getFluid(), type.kind);
            fuelRate = feMax() / Math.max(1.0, e) * share;
        }
        if (fixedFuelRate()) fuelRate *= Config.POWER_MULTIPLIER.get();
        fuelRate *= Config.FUEL_MULTIPLIER.get();
        fuelDebt += fuelRate;
        int mb = (int) fuelDebt;
        if (mb <= 0) return;
        FluidStack drained = tank.drain(mb, IFluidHandler.FluidAction.EXECUTE);
        if (!drained.isEmpty()) {
            burnedMb += drained.getAmount();
            burnedFuel = drained.getFluid();
        }
        // a heavy fuel tank fed a trickle (less than the engine burns): the rest from the light fuel tank, as the fuel
        // change-over valve would (it used to make the full power out of the trickle)
        int got = drained.getAmount();
        if (got < mb && tank == heavy && !fuel.isEmpty()) {
            FluidStack more = fuel.drain(mb - got, IFluidHandler.FluidAction.EXECUTE);
            if (!more.isEmpty()) { burnedMb += more.getAmount(); got += more.getAmount(); }
        }
        fuelDebt -= mb;
        if (got < mb) fuelDebt = 0;
        fuelShare = got / (double) mb;
    }

    /** Dual fuel on gas: the gas gives 99 % of the energy, a diesel pilot injection lights it (1 %). */
    private void burnGas() {
        double share = idleFuel() + (1 - idleFuel()) * Math.max(load, setting);
        double fe = feMax() * share;
        double gasRate = fe * 0.99 / Math.max(1.0, FuelEnergy.of(gas.getFluid()) * efficiency() * FuelTable.efficiency(gas.getFluid(), type.kind));
        double pilotRate = fe * 0.01 / Math.max(1.0, FuelEnergy.of(fuel.getFluid()) * efficiency() * FuelTable.efficiency(fuel.getFluid(), type.kind));
        gasRate *= Config.FUEL_MULTIPLIER.get();
        pilotRate *= Config.FUEL_MULTIPLIER.get();
        fuelRate = gasRate + pilotRate;
        fuelDebt += gasRate;
        pilotDebt += pilotRate;
        int mb = (int) fuelDebt;
        if (mb > 0) {
            FluidStack d = gas.drain(mb, IFluidHandler.FluidAction.EXECUTE);
            if (!d.isEmpty()) { burnedMb += d.getAmount(); burnedFuel = d.getFluid(); }
            fuelDebt -= mb;
            double share2 = 1;
            if (d.getAmount() < mb) {
                // gas first, the liquid fuel as complement (a dual-fuel engine's governor tops the gas up with diesel / heavy
                // fuel): what the gas did not give comes from the heavy fuel tank, then the light one
                fuelDebt = 0;
                double feShort = fe * 0.99 * (mb - d.getAmount()) / mb;
                double got = 0;
                for (FluidTank t : new FluidTank[]{heavy, fuel}) {
                    if (feShort - got <= 1e-6 || t.isEmpty()) continue;
                    double e = FuelEnergy.of(t.getFluid()) * efficiency() * FuelTable.efficiency(t.getFluid(), type.kind);
                    if (e <= 0) continue;
                    int want = (int) Math.ceil((feShort - got) / e * Config.FUEL_MULTIPLIER.get());
                    FluidStack l = t.drain(want, IFluidHandler.FluidAction.EXECUTE);
                    if (l.isEmpty()) continue;
                    burnedMb += l.getAmount();
                    fuelRate += l.getAmount();
                    got += Math.min(feShort - got, l.getAmount() * e / Config.FUEL_MULTIPLIER.get());
                }
                share2 = (fe * 0.99 - feShort + got) / (fe * 0.99);
            }
            fuelShare = Math.max(0, Math.min(1, share2));
        }
        int pm = (int) pilotDebt;
        if (pm > 0) {
            fuel.drain(pm, IFluidHandler.FluidAction.EXECUTE);
            pilotDebt -= pm;
        }
    }

    public boolean onGas() { return onGas; }

    private void pollRedstone() {
        boolean p = false;
        for (MachineData.Cell c : data().cells) {
            if (redstoneCell(c) && level.hasNeighborSignal(world(c.local()))) { p = true; break; }
        }
        // the signal going away stops the engine even when it was started from the panel (a Start pressed while
        // the signal is on would otherwise keep it running for ever)
        if (p != powered && (redstoneMode == RedstoneMode.HIGH && !p || redstoneMode == RedstoneMode.LOW && p)) manualOn = false;
        powered = p;
    }

    // ------------------------------------------------------------------ GUI

    public void addViewer() { viewers++; sync(); }

    public void removeViewer() { viewers = Math.max(0, viewers - 1); }

    public void cycleRedstone() { redstoneMode = redstoneMode.next(); setChanged(); sync(); }

    public void toggleManualSilently() { manualOn = !manualOn; setChanged(); sync(); }

    public RedstoneMode redstoneMode() { return redstoneMode; }

    public int throttle() { return throttle; }

    /** -1 for automatic, else 0..100 %. */
    public void setThrottle(int t) { throttle = Math.max(-1, Math.min(100, t)); setChanged(); sync(); }

    public boolean manualOn() { return manualOn; }

    public boolean powered() { return powered; }

    public double rpm() { return rpm; }

    /** Electric power for the dial, in kW: produced FE/t against the rated power of the engine. */
    public double kw() { return kw(ratedKw(), producedPerTick, guiFeMax); }

    /** Output in kW for a rate in FE/t. In double: ratedKw * FE/t overflows an int on the big engines (the marine read
     *  -8192 kW above 8192 kW). */
    public static double kw(int ratedKw, int fePerTick, int feMax) {
        return feMax <= 0 ? 0 : (double) ratedKw * fePerTick / feMax;
    }

    public int producedPerTick() { return producedPerTick; }

    public double fuelRate() { return fuelRate; }

    public int guiFeMax() { return guiFeMax; }

    /** Rated FE/t (server side). */
    public int maxPower() { return feMax(); }

    public int energyStored() { return energy; }

    public int energyCapacity() { return guiFeMax * 20; }

    public double exhaustEfficiency() { return exhaustEff; }

    public boolean exhaustPolluting() { return guiPolluting; }

    public FluidTank fuelTank() { return fuel; }

    public FluidTank coldTank() { return cold; }

    public FluidTank hotTank() { return hot; }

    public FluidTank heavyTank() { return heavy; }

    public FluidTank gasTank() { return gas; }

    public boolean onHeavy() { return onHeavy; }

    public boolean overheated() { return overheatLock; }

    public void setManual(boolean on) {
        manualOn = on;
        setChanged();
    }

    public int fuelAmount() { return fuel.getFluidAmount(); }

    /** Test command: empties the fuel tank when it holds another fluid than the one about to go in. */
    public void clearFuelUnless(net.minecraft.world.level.material.Fluid keep) {
        if (!fuel.isEmpty() && !fuel.getFluid().is(keep)) {
            fuel.setFluid(FluidStack.EMPTY);
            setChanged();
        }
    }

    public double load() { return load; }

    /** FE sent out through the FE port since the structure was formed (not saved). */
    public long energySent() { return energySent; }

    public double temperature() { return temperature; }

    public void toggleManual(Player player) {
        manualOn = !manualOn;
        player.displayClientMessage(Component.translatable(manualOn
                ? "message.mekanismdieselgenerators.start" : "message.mekanismdieselgenerators.stop"), true);
        setChanged();
    }

    // ------------------------------------------------------------------ energy

    @Nullable
    private MachineData.Port port(MachineData.PortKind kind) {
        for (MachineData.Port p : data().ports) if (p.kind() == kind) return p;
        return null;
    }

    @Nullable
    private IEnergyStorage feTarget() {
        MachineData.Port p = port(MachineData.PortKind.FE);
        if (p == null) return null;
        Direction face = Multiblock.toWorld(facing(), p.face());
        BlockPos target = world(p.local()).relative(face);
        return com.jambonbeurre78.mdg.compat.gt.GtEnergy.target(level, target, face.getOpposite());   // FE, or GregTech EU
    }

    /**
     * Smoke of the exhaust: the load, plus more while the engine is cold (poor combustion: a cold block and cold air
     * charge leave soot and unburnt fuel), a bit less once it is at its working temperature. Turbines: just the load.
     */
    public double smokeLoad() {
        if (type.isTurbine() || Double.isNaN(temperature)) return load;
        double cold = Math.max(0, Math.min(1, (WARM_C - temperature) / 50.0));
        return Math.max(0, Math.min(1, load * (1 - 0.25 * (1 - cold)) + 0.45 * cold));
    }

    /** Coolant temperature from which the combustion is clean (the thermostat opens at 72 C). */
    private static final double WARM_C = 70.0;

    /** Once a second: what the engine released, for pollution mods and scripts (api/ExhaustEmissionEvent). */
    private void emit(ServerLevel sl, boolean firing) {
        int mb = burnedMb;
        burnedMb = 0;
        if (!firing || mb <= 0) return;
        java.util.List<BlockPos> points = exhaust.releasePoints(outletWorld());
        net.minecraft.resources.ResourceLocation fuelId = burnedFuel == null ? null
                : net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(burnedFuel);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new com.jambonbeurre78.mdg.api.ExhaustEmissionEvent(
                sl, engineId(), worldPosition, points, fuelId, mb, load, exhaust.polluting()));
    }

    // ------------------------------------------------------------------ starter
    /** Starter draw while cranking (FE/t): about 2 % of the engine's power, as a real starter motor. */
    private int starterDraw() { return Math.max(20, feMax() / 50); }

    /** Battery: three cranks. */
    public int starterCapacity() { return Math.max(1000, starterDraw() * Math.max(1, crankTicks()) * 3); }

    /** Shaft output engines (TDI) have no FE port to charge it from: their starter never runs flat. */
    private boolean starterOn() { return Config.STARTER_ENERGY.get() && !type.shaftOutput(); }

    private boolean starterReady() {
        if (!starterOn()) return true;
        if (starter < 0) starter = starterCapacity();
        return starter >= starterDraw() * (double) Math.max(1, crankTicks());
    }

    private void useStarter() {
        if (!starterOn()) return;
        if (starter < 0) starter = starterCapacity();
        starter = Math.max(0, starter - starterDraw());
    }

    /** Running: the alternator (or the compressor) refills it. An air-start engine only fills from its air port. */
    private void chargeStarter(double fe) {
        if (type.airStart()) return;
        if (starter < 0) starter = starterCapacity();
        starter = Math.min(starterCapacity(), starter + fe);
    }

    /** Testing: sets the starter charge (FE). */
    public void starterTest(double fe) { starter = fe; }

    /** Testing (/mdg fuel): a full starter battery. */
    public void fillStarter() { starter = starterCapacity(); setChanged(); }

    /** Starter charge 0..100 % (synced). */
    public int starterPercent() {
        if (level != null && level.isClientSide) return guiStarterPct;
        return starter < 0 || !starterOn() ? 100 : (int) Math.round(100 * starter / Math.max(1, starterCapacity()));
    }

    /** Create drive end of a shaft output engine: the energy its shaft network needs this tick (FE/t). */
    public void shaftDemand(int fe) {
        shaftWant = Math.max(0, fe);
        shaftWantTime = level == null ? 0 : level.getGameTime();
    }

    /** The engine runs on its own and can drive its output shaft (clutch engaged). */
    public boolean shaftDriving() { return state == EngineState.IDLE || state == EngineState.RUNNING; }

    /** Firing (starting, idling or running): the flywheel is turning under power. */
    public boolean firing() { return state == EngineState.STARTING || shaftDriving(); }

    /** The shaft held more than the engine's torque: it stalls and stays off until restarted. */
    public void stall() {
        if (!firing()) return;
        manualOn = false;
        setState(EngineState.STOPPING);
        setChanged();
        sync();
    }

    /** FE asked for: what the block on the FE port would accept, plus what was pulled from us last tick. */
    private int demand() {
        if (type.shaftOutput()) return level != null && level.getGameTime() - shaftWantTime <= 2 ? shaftWant : 0;
        IEnergyStorage t = feTarget();
        int d = extractedLastTick;
        if (t != null && t.canReceive()) d += t.receiveEnergy(feMax(), true);
        return d;
    }

    private void pushEnergy() {
        if (energy <= 0) return;
        IEnergyStorage t = feTarget();
        if (t == null || !t.canReceive()) return;
        int sent = t.receiveEnergy(Math.min(energy, feMax()), false);
        energy -= sent;
        energySent += sent;
    }

    /** Pushes steam as a chemical (Mekanism, see compat.MekanismSteam); null without Mekanism. */
    @FunctionalInterface
    public interface SteamPush { int push(net.minecraft.world.level.Level level, BlockPos target, Direction side, FluidStack offer); }
    @Nullable public static SteamPush steamPush;

    /** The hot port pushes the water of the circuit into the pipe connected to it. */
    private void pushHotWater() {
        if (hot.isEmpty()) return;
        MachineData.Port p = port(MachineData.PortKind.HOT);
        if (p == null) p = port(MachineData.PortKind.STEAM);
        if (p == null) return;
        Direction face = Multiblock.toWorld(facing(), p.face());
        BlockPos target = world(p.local()).relative(face);
        FluidStack offer = hot.drain(Math.max(2 * coolantFlow(), 100), IFluidHandler.FluidAction.SIMULATE);
        if (p.kind() == MachineData.PortKind.STEAM && steamPush != null) {
            int took = steamPush.push(level, target, face.getOpposite(), offer);
            if (took > 0) { hot.drain(took, IFluidHandler.FluidAction.EXECUTE); return; }
        }
        IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, target, face.getOpposite());
        if (h == null) return;
        int accepted = h.fill(offer, IFluidHandler.FluidAction.EXECUTE);
        if (accepted > 0) hot.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
    }

    /** FE port: extracts the output; FE sent into it only charges the starter battery. */
    public final IEnergyStorage energyPort = new IEnergyStorage() {
        @Override public int receiveEnergy(int maxReceive, boolean simulate) {
            if (!starterOn() || type.airStart() || maxReceive <= 0) return 0;
            if (starter < 0) starter = starterCapacity();
            int r = (int) Math.min(maxReceive, Math.floor(starterCapacity() - starter));
            if (r <= 0) return 0;
            if (!simulate) { starter += r; setChanged(); }
            return r;
        }
        @Override public int extractEnergy(int maxExtract, boolean simulate) {
            int e = Math.min(energy, maxExtract);
            if (!simulate) { energy -= e; extractedThisTick += e; }
            return e;
        }
        @Override public int getEnergyStored() { return energy; }
        @Override public int getMaxEnergyStored() { return bufferSize(); }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return starterOn() && !type.airStart() && starter < starterCapacity(); }
    };

    // ------------------------------------------------------------------ fluids

    /** Fill-only view of a tank. */
    private static IFluidHandler fillOnly(FluidTank tank) {
        return new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public FluidStack getFluidInTank(int t) { return tank.getFluid(); }
            @Override public int getTankCapacity(int t) { return tank.getCapacity(); }
            @Override public boolean isFluidValid(int t, FluidStack s) { return tank.isFluidValid(s); }
            @Override public int fill(FluidStack s, FluidAction a) { return tank.fill(s, a); }
            @Override public FluidStack drain(FluidStack s, FluidAction a) { return FluidStack.EMPTY; }
            @Override public FluidStack drain(int m, FluidAction a) { return FluidStack.EMPTY; }
        };
    }

    /** Drain-only view of a tank. */
    private static IFluidHandler drainOnly(FluidTank tank) {
        return new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public FluidStack getFluidInTank(int t) { return tank.getFluid(); }
            @Override public int getTankCapacity(int t) { return tank.getCapacity(); }
            @Override public boolean isFluidValid(int t, FluidStack s) { return false; }
            @Override public int fill(FluidStack s, FluidAction a) { return 0; }
            @Override public FluidStack drain(FluidStack s, FluidAction a) { return tank.drain(s, a); }
            @Override public FluidStack drain(int m, FluidAction a) { return tank.drain(m, a); }
        };
    }

    /** Fuel port: light fuels to the main tank, heavy fuels to the heavy tank (marine engine). */
    public final IFluidHandler fuelPort = new IFluidHandler() {
        @Override public int getTanks() { return 2; }
        @Override public FluidStack getFluidInTank(int t) { return t == 0 ? fuel.getFluid() : heavy.getFluid(); }
        @Override public int getTankCapacity(int t) { return t == 0 ? fuel.getCapacity() : (type.kind == MachineType.Kind.MARINE ? heavy.getCapacity() : 0); }
        @Override public boolean isFluidValid(int t, FluidStack s) { return t == 0 ? fuel.isFluidValid(s) || Maintenance.isLubricant(s) : heavy.isFluidValid(s); }
        @Override public int fill(FluidStack s, FluidAction a) {
            if (Maintenance.isLubricant(s)) {
                int n = maintenance.fillOil(s, a.execute());
                if (n > 0 && a.execute()) setChanged();
                return n;
            }
            if (level != null && !level.isClientSide) sizeTanks();
            if (standingBy()) return 0;
            if (fuel.isFluidValid(s)) return fuel.fill(s, a);
            if (heavy.isFluidValid(s)) return heavy.fill(s, a);
            return 0;
        }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int m, FluidAction a) { return FluidStack.EMPTY; }
    };
    /** Lubrication port: lubricants only, straight into the sump. On an oil loop engine it also gives the oil like the oil
     *  out port: a loop piped the wrong way round (pump drawing from it, sending back to the oil out port) works too. */
    public final IFluidHandler oilPort = new IFluidHandler() {
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int t) { return type.oilLoop() ? oilOutPort.getFluidInTank(t) : FluidStack.EMPTY; }
        @Override public int getTankCapacity(int t) { return maintenance.sumpMb(); }
        @Override public boolean isFluidValid(int t, FluidStack s) { return Maintenance.isLubricant(s); }
        @Override public int fill(FluidStack s, FluidAction a) {
            int n = maintenance.fillOil(s, a.execute());
            if (n > 0 && a.execute()) setChanged();
            return n;
        }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return type.oilLoop() ? oilOutPort.drain(s, a) : FluidStack.EMPTY; }
        @Override public FluidStack drain(int m, FluidAction a) { return type.oilLoop() ? oilOutPort.drain(m, a) : FluidStack.EMPTY; }
    };
    public final IFluidHandler coldPort = fillOnly(cold);
    /** Dual-fuel engine: natural gas port. */
    public final IFluidHandler gasPort = new GasPort();

    private final class GasPort implements IFluidHandler, com.jambonbeurre78.mdg.pipe.SurplusSink {
        @Override public boolean surplusOnly() { return gasSurplusOnly; }
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int t) { return gas.getFluid(); }
        @Override public int getTankCapacity(int t) { return gas.getCapacity(); }
        @Override public boolean isFluidValid(int t, FluidStack s) { return gas.isFluidValid(s); }
        @Override public int fill(FluidStack s, FluidAction a) {
            if (level != null && !level.isClientSide) sizeTanks();
            return gas.fill(s, a);
        }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int m, FluidAction a) { return FluidStack.EMPTY; }
    }

    /** Compressed air for one start (mB): the starter's three cranks hold three of these. */
    public static final int AIR_PER_START = 2000;

    private double starterPerMb() { return starterDraw() * (double) Math.max(1, crankTicks()) / AIR_PER_START; }

    /** Air-start engine: starting air port (compressed air fills the air receivers = the starter charge). */
    public final IFluidHandler airPort = new IFluidHandler() {
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int t) { return FluidStack.EMPTY; }
        @Override public int getTankCapacity(int t) { return AIR_PER_START * 3; }
        @Override public boolean isFluidValid(int t, FluidStack s) { return s.getFluid() == ModFluids.COMPRESSED_AIR.get(); }
        @Override public int fill(FluidStack s, FluidAction a) {
            if (!type.airStart() || !isFluidValid(0, s)) return 0;
            if (starter < 0) starter = starterCapacity();
            int room = (int) Math.floor((starterCapacity() - starter) / starterPerMb());
            int n = Math.max(0, Math.min(room, s.getAmount()));
            if (a.execute() && n > 0) { starter += n * starterPerMb(); setChanged(); }
            return n;
        }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int m, FluidAction a) { return FluidStack.EMPTY; }
    };

    /**
     * Oil loop engine: the sump's connection to the external loop. A pump draws the oil from it (it comes back through
     * the oil port, or this one); it takes oil back too, so pipes never push it round by themselves: the loop needs a pump.
     */
    /** The oil only circulates while the engine turns (its own lube pump; cranking and starting count as the prelube, so
     *  the engine can always start): a stopped engine keeps its oil in the sump. */
    private boolean oilPumpable() { return state != EngineState.OFF; }

    /** Testing: force the engine state. */
    public void testState(EngineState s) { setState(s); }

    public final IFluidHandler oilOutPort = new IFluidHandler() {
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int t) {
            return new FluidStack(ModFluids.USED_ENGINE_OIL.source().get(), oilPumpable() ? maintenance.takeOil(Integer.MAX_VALUE, false) : 0);
        }
        @Override public int getTankCapacity(int t) { return maintenance.sumpMb(); }
        @Override public boolean isFluidValid(int t, FluidStack s) { return Maintenance.isLubricant(s); }
        @Override public int fill(FluidStack s, FluidAction a) {
            int n = maintenance.fillOil(s, a.execute());
            if (n > 0 && a.execute()) setChanged();
            return n;
        }
        @Override public FluidStack drain(FluidStack s, FluidAction a) {
            return s.getFluid() == ModFluids.USED_ENGINE_OIL.source().get() ? drain(s.getAmount(), a) : FluidStack.EMPTY;
        }
        @Override public FluidStack drain(int m, FluidAction a) {
            int n = oilPumpable() ? maintenance.takeOil(m, a.execute()) : 0;
            if (n <= 0) return FluidStack.EMPTY;
            if (a.execute()) { oilOutThisSecond += n; setChanged(); }
            return new FluidStack(ModFluids.USED_ENGINE_OIL.source().get(), n);
        }
    };
    /** Marine engine: heavy fuel oil port (the fuel port takes it too). */
    public final IFluidHandler heavyPort = new IFluidHandler() {
        private final IFluidHandler in = fillOnly(heavy);
        @Override public int getTanks() { return in.getTanks(); }
        @Override public FluidStack getFluidInTank(int t) { return in.getFluidInTank(t); }
        @Override public int getTankCapacity(int t) { return in.getTankCapacity(t); }
        @Override public boolean isFluidValid(int t, FluidStack s) { return in.isFluidValid(t, s); }
        @Override public int fill(FluidStack s, FluidAction a) { return standingBy() ? 0 : in.fill(s, a); }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int m, FluidAction a) { return FluidStack.EMPTY; }
    };
    public final IFluidHandler hotPort = drainOnly(hot);

    // ------------------------------------------------------------------ temperature

    /** Ambient temperature (C) from the biome: 20 C temperate, 40 C desert, -10 C snow, 60 C Nether. */
    private double ambient() {
        if (level.dimensionType().ultraWarm()) return 60.0;
        Biome b = level.getBiome(worldPosition).value();
        float t = b.getBaseTemperature();
        if (t >= 0.8f) return 20.0 + (t - 0.8) * (20.0 / 1.2);
        return 20.0 + (t - 0.8) * (30.0 / 0.8);
    }

    private void tickTemperature(double ambient, boolean firing) {
        if (type.isTurbine()) {
            // exhaust gas temperature: no water circuit
            double egt = firing ? 380.0 + 320.0 * Math.max(load, setting) : ambient;
            temperature += (egt - temperature) / (firing ? 60.0 : 400.0);
            return;
        }
        // heat from combustion. While running nothing cools the engine below its working temperature
        // (thermostat closed): it only loses a little through the block above 72 C. Stopped, it cools down.
        double heat = firing ? FULL_LOAD_RISE * (0.15 + 0.85 * load) : 0.0;
        double loss = firing ? PASSIVE_LOSS * Math.max(0.0, temperature - THERMOSTAT_C) : PASSIVE_LOSS * (temperature - ambient);
        double dT = (heat - loss) / RADIATOR_TAU;
        // radiator fan (not on the marine engine): cuts in above 88 C, full at 93 C
        if (type.radiatorCooled()) {
            double fan = Math.max(0.0, Math.min(1.0, (temperature - 88.0) / 5.0));
            dT -= fan * (temperature - ambient) / RADIATOR_TAU;
        }
        // external water circuit behind a thermostat: opens 72 -> 82 C, so the water leaves hot;
        // full flow takes about 4 radiators of heat whatever the engine size
        double open = Math.max(0.0, Math.min(1.0, (temperature - THERMOSTAT_C) / 10.0));
        int maxFlow = coolantFlow();
        int flow = (int) Math.min(Math.round(maxFlow * open), cold.getFluidAmount());
        if (flow > 0) {
            boolean inHot = cold.getFluid().is(ModFluids.HOT_WATER_TAG);
            double tin = inHot ? HOT_WATER_C : WATER_IN_C;
            Fluid out = temperature >= 60.0 ? ModFluids.HOT_WATER.get() : Fluids.WATER;
            // what waits in the outlet takes the engine's temperature too
            if (!hot.isEmpty() && hot.getFluid().getFluid() != out) hot.setFluid(new FluidStack(out, hot.getFluidAmount()));
            int room = hot.fill(new FluidStack(out, flow), IFluidHandler.FluidAction.SIMULATE);
            if (room > 0) {
                cold.drain(room, IFluidHandler.FluidAction.EXECUTE);
                hot.fill(new FluidStack(out, room), IFluidHandler.FluidAction.EXECUTE);
                dT -= (room / (double) maxFlow) * 4.0 * (temperature - tin) / RADIATOR_TAU;
            }
        }
        temperature += dT;

        if (temperature >= 110.0 && (firing || state == EngineState.CRANKING)) {
            overheatLock = true;
            setState(EngineState.STOPPING);
        } else if (overheatLock && temperature < 90.0) {
            overheatLock = false;
        }
    }

    /** Test hook: ticks of the thermal model at a fixed load while running (cold water topped up and hot
     *  water taken away when {@code water}); stops early on an overheat trip. Returns the temperature. */
    public double thermalTest(int ticks, double atLoad, boolean water) {
        load = atLoad;
        if (Double.isNaN(temperature)) temperature = 20.0;
        for (int i = 0; i < ticks && !overheatLock; i++) {
            if (water) {
                cold.fill(new FluidStack(Fluids.WATER, cold.getCapacity()), IFluidHandler.FluidAction.EXECUTE);
                hot.drain(hot.getCapacity(), IFluidHandler.FluidAction.EXECUTE);
            }
            tickTemperature(20.0, true);
        }
        return temperature;
    }

    public FluidStack hotWater() { return hot.getFluid(); }

    private double thermalFactor() {
        if (type.isTurbine()) return 1.0;
        if (temperature > 100.0) return Math.max(0.0, 1.0 - (temperature - 100.0) / 10.0);
        if (temperature >= 75.0 && temperature <= 90.0) return 1.03;
        return 1.0;
    }

    // ------------------------------------------------------------------ info

    public int comparatorLevel() {
        if (fuel.isEmpty()) return 0;
        return 1 + (int) (14.0 * fuel.getFluidAmount() / fuel.getCapacity());
    }

    public List<Component> statusLines() {
        List<Component> l = new ArrayList<>();
        String p = "status.mekanismdieselgenerators.";
        l.add(Component.translatable(p + "header", engineName(),
                Component.translatable(p + "state." + state.name().toLowerCase(Locale.ROOT))));
        l.add(Component.translatable(p + "notch", type.notches().get(notch), String.format(Locale.ROOT, "%.0f", load * 100)));
        l.add(Component.translatable(p + "fuel", fuel.isEmpty() ? Component.translatable(p + "empty") : fuel.getFluid().getHoverName(),
                fuel.getFluidAmount(), fuel.getCapacity()));
        l.add(Component.translatable(p + "energy", energy, bufferSize(), feMax()));
        l.add(Component.translatable(p + "temperature", String.format(Locale.ROOT, "%.1f", Double.isNaN(temperature) ? 20.0 : temperature)));
        l.add(Component.translatable(p + "coolant", cold.getFluidAmount(), hot.getFluidAmount()));
        l.add(Component.translatable(p + "exhaust", String.format(Locale.ROOT, "%.0f", exhaustEff * 100),
                Component.translatable(p + (exhaust.polluting() ? "polluting" : "clean"))));
        l.add(Component.translatable(p + "oil", String.format(Locale.ROOT, "%.0f", maintenance.oilWithLoop() * 100)));
        if (maintenance.broken() != null) l.add(Component.translatable(p + "broken", maintenance.broken().item().getDescription()));
        String issue = issue();
        if (issue != null && !issue.equals("broken")) {
            l.add(Component.translatable("issue.mekanismdieselgenerators." + issue).withStyle(net.minecraft.ChatFormatting.GOLD));
        }
        return l;
    }

    /**
     * The main thing keeping the engine from running or from delivering power, as a key under
     * "issue.mekanismdieselgenerators." (null: nothing wrong). Works on both sides (synced fields only), for the Jade
     * tooltip and the computer peripheral.
     */
    @Nullable
    public String issue() {
        if (maintenance.broken() != null) return "broken";
        if (overheatLock) return "overheated";
        boolean lightFuel = !fuel.isEmpty(), heavyFuel = onHeavy && !heavy.isEmpty();
        if (!lightFuel && !heavyFuel) return "no_fuel";
        boolean firing = state == EngineState.STARTING || state == EngineState.IDLE || state == EngineState.RUNNING;
        if (state == EngineState.OFF) {
            boolean signal = redstoneMode == RedstoneMode.HIGH ? powered : redstoneMode == RedstoneMode.LOW && !powered;
            if (!manualOn && !signal) return "stopped";
            if (!signal && dispatchRole >= DISPATCH_STANDBY && !dispatchOn) return dispatchRole == DISPATCH_STANDBY ? "site_standby" : "site_peaking";
            if (starterOn() && starterPercent() < 34) return type.kind == MachineType.Kind.MARINE ? "no_air" : "starter_empty";
        }
        if (firing && !type.isTurbine()) {
            if (hot.getCapacity() > 0 && hot.getFluidAmount() >= hot.getCapacity() * 0.95) return "hot_full";
            if (!type.radiatorCooled() && cold.isEmpty()) return "no_water";
        }
        if (state == EngineState.IDLE && stateTicks > 100 && load < 0.02) return type.shaftOutput() ? "no_shaft_load" : "no_load";
        if (maintenance.oilWithLoop() < 0.15) return "low_oil";
        return null;
    }

    public EngineState engineState() { return state; }

    public int notch() { return notch; }

    public int stateTicks() { return stateTicks; }

    @Nullable
    public BlockPos stackPos() { return stackPos; }

    public int silencers() { return silencers; }

    // ------------------------------------------------------------------ client

    /** Radiator fan angle (degrees, client): belt driven, follows the engine speed. */
    private float fanAngle, fanAnglePrev;

    public float fanAngle(float partial) { return fanAnglePrev + (fanAngle - fanAnglePrev) * partial; }

    public void clientTick() {
        stateTicks++;
        fanAnglePrev = fanAngle;
        int[] nr = notchRpm();
        fanAngle += (float) (40.0 * rpm / Math.max(1, nr[nr.length - 1]));
        if (fanAngle > 3600f) { fanAngle -= 3600f; fanAnglePrev -= 3600f; }
        if (soundController == null) soundController = com.jambonbeurre78.mdg.client.GensetSoundController.create(this);
        ((com.jambonbeurre78.mdg.client.GensetSoundController) soundController).tick();
        com.jambonbeurre78.mdg.client.ExhaustSmoke.tick(level, stackPos, guiFeMax, type.isTurbine());
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide && soundController != null) {
            ((com.jambonbeurre78.mdg.client.GensetSoundController) soundController).stopAll();
        }
    }

    /** Client: the chunk goes away without the block entity being removed: stop the sound. */
    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && level.isClientSide) {
            if (soundController != null) ((com.jambonbeurre78.mdg.client.GensetSoundController) soundController).stopAll();
        }
    }

    // ------------------------------------------------------------------ save / sync

    private void sync() {
        syncTimer = 0;
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        writeSynced(tag);
        tag.putBoolean("manual", manualOn);
        if (gasSurplusOnly) tag.putBoolean("gasSurplusOnly", true);
        if (dispatchRole != DISPATCH_NONE) {
            tag.putInt("dispatchRole", dispatchRole);
            if (dispatchGroup != null) tag.putLong("dispatchGroup", dispatchGroup.asLong());
            tag.putBoolean("dispatchOn", dispatchOn);
        }
        tag.putBoolean("powered", powered);
        tag.putBoolean("overheat", overheatLock);
        tag.putInt("energy", energy);
        tag.putDouble("fuelDebt", fuelDebt);
        tag.put("fuel", fuel.writeToNBT(reg, new CompoundTag()));
        tag.put("cold", cold.writeToNBT(reg, new CompoundTag()));
        tag.put("hot", hot.writeToNBT(reg, new CompoundTag()));
        tag.put("heavy", heavy.writeToNBT(reg, new CompoundTag()));
        tag.put("gas", gas.writeToNBT(reg, new CompoundTag()));
        tag.putBoolean("gasOn", onGas);
        tag.putBoolean("heavyOn", onHeavy);
        tag.putBoolean("stoppedOnHeavy", stoppedOnHeavy);
        tag.putInt("heavyTimer", heavyTimer);
        tag.putDouble("starter", starter);
        maintenance.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        readSynced(tag);
        manualOn = tag.getBoolean("manual");
        dispatchRole = tag.getInt("dispatchRole");
        gasSurplusOnly = tag.getBoolean("gasSurplusOnly");
        dispatchGroup = tag.contains("dispatchGroup") ? BlockPos.of(tag.getLong("dispatchGroup")) : null;
        dispatchOn = tag.getBoolean("dispatchOn");
        powered = tag.getBoolean("powered");
        overheatLock = tag.getBoolean("overheat");
        energy = tag.getInt("energy");
        fuelDebt = tag.getDouble("fuelDebt");
        if (tag.contains("fuel")) fuel.readFromNBT(reg, tag.getCompound("fuel"));
        if (tag.contains("cold")) cold.readFromNBT(reg, tag.getCompound("cold"));
        if (tag.contains("hot")) hot.readFromNBT(reg, tag.getCompound("hot"));
        if (tag.contains("heavy")) heavy.readFromNBT(reg, tag.getCompound("heavy"));
        if (tag.contains("gas")) gas.readFromNBT(reg, tag.getCompound("gas"));
        onGas = tag.getBoolean("gasOn");
        onHeavy = tag.getBoolean("heavyOn");
        stoppedOnHeavy = tag.getBoolean("stoppedOnHeavy");
        heavyTimer = tag.getInt("heavyTimer");
        starter = tag.contains("starter") ? tag.getDouble("starter") : -1;
        maintenance.load(tag);
    }

    private void writeSynced(CompoundTag tag) {
        tag.putString("state", state.name());
        tag.putInt("notch", notch);
        tag.putInt("stateTicks", stateTicks);
        tag.putDouble("load", load);
        if (!Double.isNaN(temperature)) tag.putDouble("temp", temperature);
        if (stackPos != null) tag.putLong("stack", stackPos.asLong());
        tag.putInt("silencers", silencers);
        if (level != null && !level.isClientSide) {
            guiFeMax = feMax();
            guiPolluting = exhaust.polluting();
        }
        tag.putDouble("rpm", rpm);
        tag.putInt("produced", producedPerTick);
        tag.putDouble("fuelRate", fuelRate);
        tag.putInt("feMax", guiFeMax);
        tag.putInt("energyGui", energy);
        tag.putDouble("exhaustEff", exhaustEff);
        tag.putBoolean("polluting", guiPolluting);
        tag.putInt("redstone", redstoneMode.ordinal());
        tag.putInt("throttle", throttle);
        tag.putBoolean("manualGui", manualOn);
        tag.putInt("dispatchRoleGui", dispatchRole);
        tag.putBoolean("dispatchOnGui", dispatchOn);
        tag.putBoolean("poweredGui", powered);
        tag.putBoolean("overheatGui", overheatLock);
        if (level != null) {
            HolderLookup.Provider reg = level.registryAccess();
            tag.put("fuelGui", fuel.writeToNBT(reg, new CompoundTag()));
            tag.put("coldGui", cold.writeToNBT(reg, new CompoundTag()));
            tag.put("hotGui", hot.writeToNBT(reg, new CompoundTag()));
            tag.put("heavyGui", heavy.writeToNBT(reg, new CompoundTag()));
            if (type.dualFuel()) tag.put("gasGui", gas.writeToNBT(reg, new CompoundTag()));
        }
        tag.putBoolean("onHeavy", onHeavy);
        tag.putBoolean("onGasGui", onGas);
        tag.putBoolean("oilLoopGui", oilCirculating);
        tag.putInt("oilFlowGui", oilFlow);
        tag.putInt("starterGui", starterPercent());
        CompoundTag m = new CompoundTag();
        maintenance.save(m);
        tag.put("maintGui", m);
    }

    private void readSynced(CompoundTag tag) {
        try {
            state = EngineState.valueOf(tag.getString("state"));
        } catch (IllegalArgumentException e) {
            state = EngineState.OFF;
        }
        notch = tag.getInt("notch");
        stateTicks = tag.getInt("stateTicks");
        load = tag.getDouble("load");
        temperature = tag.contains("temp") ? tag.getDouble("temp") : Double.NaN;
        stackPos = tag.contains("stack") ? BlockPos.of(tag.getLong("stack")) : null;
        silencers = tag.getInt("silencers");
        redstoneMode = RedstoneMode.byOrdinal(tag.contains("redstone") ? tag.getInt("redstone") : 1);
        throttle = tag.contains("throttle") ? tag.getInt("throttle") : -1;
        if (level == null || !level.isClientSide) return;
        rpm = tag.getDouble("rpm");
        producedPerTick = tag.getInt("produced");
        fuelRate = tag.getDouble("fuelRate");
        guiFeMax = tag.getInt("feMax");
        guiStarterPct = tag.contains("starterGui") ? tag.getInt("starterGui") : 100;
        energy = tag.getInt("energyGui");
        exhaustEff = tag.getDouble("exhaustEff");
        guiPolluting = tag.getBoolean("polluting");
        manualOn = tag.getBoolean("manualGui");
        dispatchRole = tag.getInt("dispatchRoleGui");
        dispatchOn = tag.getBoolean("dispatchOnGui");
        powered = tag.getBoolean("poweredGui");
        overheatLock = tag.getBoolean("overheatGui");
        HolderLookup.Provider reg = level.registryAccess();
        if (tag.contains("fuelGui")) fuel.readFromNBT(reg, tag.getCompound("fuelGui"));
        if (tag.contains("coldGui")) cold.readFromNBT(reg, tag.getCompound("coldGui"));
        if (tag.contains("hotGui")) hot.readFromNBT(reg, tag.getCompound("hotGui"));
        if (tag.contains("heavyGui")) heavy.readFromNBT(reg, tag.getCompound("heavyGui"));
        if (tag.contains("gasGui")) gas.readFromNBT(reg, tag.getCompound("gasGui"));
        onHeavy = tag.getBoolean("onHeavy");
        onGas = tag.getBoolean("onGasGui");
        oilCirculating = !tag.contains("oilLoopGui") || tag.getBoolean("oilLoopGui");
        oilFlow = tag.getInt("oilFlowGui");
        if (tag.contains("maintGui")) maintenance.load(tag.getCompound("maintGui"));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag tag = new CompoundTag();
        writeSynced(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider reg) {
        readSynced(tag);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider reg) {
        readSynced(pkt.getTag());
    }
}
