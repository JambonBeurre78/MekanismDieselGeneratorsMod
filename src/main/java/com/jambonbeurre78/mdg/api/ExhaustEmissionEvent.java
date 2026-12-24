package com.jambonbeurre78.mdg.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;

import java.util.List;

/**
 * Fired on {@code NeoForge.EVENT_BUS} once a second for every running engine of the mod (server side), so that a
 * pollution mod, a KubeJS script or a datapack hook can account for its exhaust.
 * <ul>
 * <li>{@link #releasePoints()}: where the gases come out: the open stacks, or the leaks / the outlet when the exhaust
 * is not led outside;</li>
 * <li>{@link #fuelBurnedMb()}: fuel burnt over the last second (mB) and {@link #fuel()} its fluid id;</li>
 * <li>{@link #load()} 0..1 and {@link #indoors()} (true when the fumes stay in the room).</li>
 * </ul>
 * KubeJS: {@code NativeEvents.onEvent('com.jambonbeurre78.mdg.api.ExhaustEmissionEvent', e => { ... })}.
 */
public class ExhaustEmissionEvent extends Event {
    private final ServerLevel level;
    private final String engine;
    private final BlockPos controller;
    private final List<BlockPos> releasePoints;
    private final ResourceLocation fuel;
    private final int fuelBurnedMb;
    private final double load;
    private final boolean indoors;

    public ExhaustEmissionEvent(ServerLevel level, String engine, BlockPos controller, List<BlockPos> releasePoints,
                                ResourceLocation fuel, int fuelBurnedMb, double load, boolean indoors) {
        this.level = level;
        this.engine = engine;
        this.controller = controller;
        this.releasePoints = List.copyOf(releasePoints);
        this.fuel = fuel;
        this.fuelBurnedMb = fuelBurnedMb;
        this.load = load;
        this.indoors = indoors;
    }

    public ServerLevel level() { return level; }

    /** Machine id, e.g. "genset6", "tdi", "turbine". */
    public String engine() { return engine; }

    public BlockPos controller() { return controller; }

    public List<BlockPos> releasePoints() { return releasePoints; }

    /** Fluid burnt (registry id), or null if the tank was empty. */
    public ResourceLocation fuel() { return fuel; }

    public int fuelBurnedMb() { return fuelBurnedMb; }

    public double load() { return load; }

    public boolean indoors() { return indoors; }
}
