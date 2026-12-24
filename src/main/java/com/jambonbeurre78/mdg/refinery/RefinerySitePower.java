package com.jambonbeurre78.mdg.refinery;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The power plant of a generated refinery site, run like a real one: the base units (the gensets and the first W50) run when
 * they are switched on; the second W50 is a standby unit and the gas turbines are peaking units. Switched on, those are only
 * armed: the site starts the standby unit when its running engines stay above START_LOAD of their rating for START_S
 * seconds (or the lead W50 does), then the peaking units one at a time (once the standby unit runs, or when there is none);
 * it stops them again, the last started first, when the base units alone could carry the load with a margin for STOP_S
 * seconds (hysteresis). The peaking units also run on their own fuel when it is in surplus (kerosene has no other
 * consumer): started with a full tank, stopped at half a tank, so they never run dry. Placed on the site's engines at generation (GensetControllerBlockEntity.setDispatch); player-placed
 * engines have no role and run as before. Not saved: the engines keep their dispatch state, the timers start again.
 */
@EventBusSubscriber(modid = com.jambonbeurre78.mdg.MDG.MODID)
public final class RefinerySitePower {
    private RefinerySitePower() {}

    public static final double START_LOAD = 0.9, STOP_LOAD = 0.6;
    public static final int START_S = 10, STOP_S = 60;
    /** Peaking units: started on their own fuel above SURPLUS_FUEL of their tank, stopped below PEAK_MIN_FUEL. */
    public static final double SURPLUS_FUEL = 0.95, PEAK_MIN_FUEL = 0.5;
    /** A base gas turbine (the offshore platform's: it burns the platform's own gas) below this share of its tank is about to run dry:
     *  the standby unit starts at once, before the turbine drops out, and stays while it is short. */
    public static final double BASE_LOW_FUEL = 0.2;

    private static double fuelShare(GensetControllerBlockEntity e) {
        return e.fuelAmount() / (double) Math.max(1, e.fuelTank().getCapacity());
    }

    private static final class Group {
        final Set<GensetControllerBlockEntity> engines = Collections.newSetFromMap(new IdentityHashMap<>());
        long lastTick = -1;
        int highFor, lowFor;
    }

    /** By dimension (a level key, not the level: the groups hold its block entities), emptied when the level unloads or the
     *  server stops. */
    private static final Map<ResourceKey<Level>, Map<BlockPos, Group>> GROUPS = new HashMap<>();

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level l && !l.isClientSide()) GROUPS.remove(l.dimension());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { GROUPS.clear(); }

    /** From the engine's tick: registers it and, once a second for its group, starts / stops the standby and peaking units. */
    public static void tick(GensetControllerBlockEntity e) {
        Level level = e.getLevel();
        BlockPos key = e.dispatchGroup();
        if (level == null || level.isClientSide || key == null) return;
        Group g = GROUPS.computeIfAbsent(level.dimension(), l -> new HashMap<>()).computeIfAbsent(key, k -> new Group());
        g.engines.add(e);
        long now = level.getGameTime();
        if (g.lastTick == now || now % 20 != 0) return;
        g.lastTick = now;
        g.engines.removeIf(x -> x.isRemoved() || x.getLevel() != level);
        if (g.engines.isEmpty()) {
            var m = GROUPS.get(level.dimension());
            if (m != null) m.remove(key);
        }
        dispatch(g);
    }

    private static boolean running(GensetControllerBlockEntity e) {
        var s = e.engineState();
        return s == GensetControllerBlockEntity.EngineState.IDLE || s == GensetControllerBlockEntity.EngineState.RUNNING;
    }

    private static void dispatch(Group g) {
        List<GensetControllerBlockEntity> standby = new ArrayList<>(), peaking = new ArrayList<>();
        double cap = 0, out = 0, baseCap = 0, standbyCap = 0, lead = 0;
        boolean leadSeen = false;
        for (var e : g.engines) {
            if (e.dispatchRole() == GensetControllerBlockEntity.DISPATCH_STANDBY) standby.add(e);
            if (e.dispatchRole() == GensetControllerBlockEntity.DISPATCH_PEAKING) peaking.add(e);
            if (!running(e)) continue;
            cap += e.ratedFe();
            out += e.ratedFe() * e.load();
            if (e.dispatchRole() == GensetControllerBlockEntity.DISPATCH_BASE) {
                baseCap += e.ratedFe();
                if (e.type == com.jambonbeurre78.mdg.genset.MachineType.W50 && !leadSeen) { lead = e.load(); leadSeen = true; }
            }
            if (e.dispatchRole() == GensetControllerBlockEntity.DISPATCH_STANDBY) standbyCap += e.ratedFe();
        }
        // stable order (the engines' positions): the same unit starts first every time
        standby.sort((a, b) -> Long.compare(a.getBlockPos().asLong(), b.getBlockPos().asLong()));
        peaking.sort((a, b) -> Long.compare(a.getBlockPos().asLong(), b.getBlockPos().asLong()));
        // nothing running counts as short of power, unless the base units are still starting
        boolean baseStarting = g.engines.stream().anyMatch(e -> e.dispatchRole() == GensetControllerBlockEntity.DISPATCH_BASE && e.manualOn()
                && (e.engineState() == GensetControllerBlockEntity.EngineState.CRANKING || e.engineState() == GensetControllerBlockEntity.EngineState.STARTING));
        boolean gasShort = g.engines.stream().anyMatch(e -> e.dispatchRole() == GensetControllerBlockEntity.DISPATCH_BASE && e.manualOn()
                && e.type == com.jambonbeurre78.mdg.genset.MachineType.TURBINE && fuelShare(e) < BASE_LOW_FUEL);
        boolean high = gasShort || (cap <= 0 ? !baseStarting : out / cap > START_LOAD || lead > START_LOAD);
        g.highFor = gasShort ? Math.max(g.highFor + 1, START_S) : high ? g.highFor + 1 : 0;
        boolean standbyUp = standby.stream().anyMatch(e -> e.dispatchOn() && running(e));
        boolean standbyArmed = standby.stream().anyMatch(e -> e.manualOn() && !e.dispatchOn());
        boolean anyPeak = peaking.stream().anyMatch(GensetControllerBlockEntity::dispatchOn);
        boolean anyStandby = standby.stream().anyMatch(GensetControllerBlockEntity::dispatchOn);
        // what the units that would stay could carry: without the peaking units, the base and the standby units; else the base
        double keep = anyPeak ? baseCap + standbyCap : baseCap;
        boolean low = (anyPeak || anyStandby) && !gasShort && out < STOP_LOAD * keep;
        g.lowFor = low ? g.lowFor + 1 : 0;
        if (g.highFor >= START_S) {
            g.highFor = 0;
            if (standbyArmed) {
                for (var e : standby) if (e.manualOn() && !e.dispatchOn()) { e.setDispatchOn(true); break; }
            } else if (standbyUp || standby.stream().noneMatch(GensetControllerBlockEntity::dispatchOn)) {
                for (var e : peaking) if (e.manualOn() && !e.dispatchOn() && fuelShare(e) >= PEAK_MIN_FUEL) { e.setDispatchOn(true); break; }
            }
        } else if (g.lowFor >= STOP_S) {
            g.lowFor = 0;
            if (anyPeak) {
                // (a peaking unit on its own surplus fuel keeps running: see below)
                for (int i = peaking.size() - 1; i >= 0; i--)
                    if (peaking.get(i).dispatchOn() && fuelShare(peaking.get(i)) < SURPLUS_FUEL) { peaking.get(i).setDispatchOn(false); break; }
            } else {
                for (int i = standby.size() - 1; i >= 0; i--) if (standby.get(i).dispatchOn()) { standby.get(i).setDispatchOn(false); break; }
            }
        }
        // the peaking units also burn their fuel when it is in surplus (kerosene: they are its only consumers, the column dumps
        // what nobody takes): started with a full tank, stopped before they run dry
        for (var e : peaking) {
            if (e.manualOn() && !e.dispatchOn() && fuelShare(e) >= SURPLUS_FUEL) e.setDispatchOn(true);
            else if (e.dispatchOn() && fuelShare(e) < PEAK_MIN_FUEL) e.setDispatchOn(false);
        }
        // a unit switched off by hand forgets the site's start
        for (var e : standby) if (!e.manualOn() && e.dispatchOn()) e.setDispatchOn(false);
        for (var e : peaking) if (!e.manualOn() && e.dispatchOn()) e.setDispatchOn(false);
    }
}
