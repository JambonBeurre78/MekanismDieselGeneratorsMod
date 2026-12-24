package com.jambonbeurre78.mdg.compat.cc;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Engine peripheral ("mdg_engine"). Readings: state, speed, power, fuel, water, oil, breakdown.
 * Control: start / stop (like the panel button), hand throttle.
 */
public class EnginePeripheral implements IPeripheral {
    private final GensetControllerBlockEntity be;

    public EnginePeripheral(GensetControllerBlockEntity be) { this.be = be; }

    @Override
    public String getType() { return "mdg_engine"; }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof EnginePeripheral o && o.be == be;
    }

    static Map<String, Object> tank(FluidTank t) {
        Map<String, Object> m = new HashMap<>();
        m.put("amount", t.getFluidAmount());
        m.put("capacity", t.getCapacity());
        m.put("fluid", t.isEmpty() ? null : BuiltInRegistries.FLUID.getKey(t.getFluid().getFluid()).toString());
        return m;
    }

    @LuaFunction(mainThread = true)
    public final String getMachine() { return be.engineId(); }

    /** OFF, CRANKING, STARTING, IDLE, RUNNING or STOPPING. */
    @LuaFunction(mainThread = true)
    public final String getState() { return be.engineState().name(); }

    @LuaFunction(mainThread = true)
    public final boolean isRunning() {
        var s = be.engineState();
        return s == GensetControllerBlockEntity.EngineState.IDLE || s == GensetControllerBlockEntity.EngineState.RUNNING;
    }

    @LuaFunction(mainThread = true)
    public final double getRpm() { return be.rpm(); }

    /** FE/t produced this tick. */
    @LuaFunction(mainThread = true)
    public final int getPower() { return be.producedPerTick(); }

    @LuaFunction(mainThread = true)
    public final int getMaxPower() { return be.maxPower(); }

    @LuaFunction(mainThread = true)
    public final double getLoad() { return be.load(); }

    @LuaFunction(mainThread = true)
    public final double getFuelRate() { return be.fuelRate(); }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getFuel() { return tank(be.fuelTank()); }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getCoolant() {
        Map<String, Object> m = new HashMap<>();
        m.put("cold", tank(be.coldTank()));
        m.put("hot", tank(be.hotTank()));
        return m;
    }

    /** Water temperature in C (exhaust gas temperature on the turbines). */
    @LuaFunction(mainThread = true)
    public final double getTemperature() { return Double.isNaN(be.temperature()) ? 20.0 : be.temperature(); }

    @LuaFunction(mainThread = true)
    public final boolean isOverheated() { return be.overheated(); }

    /** Oil level, 0 to 1. */
    @LuaFunction(mainThread = true)
    public final double getOil() { return be.maintenance().oilWithLoop(); }

    /** Broken part (piston, rod, fuel_pump, water_pump) or nil. */
    @LuaFunction(mainThread = true)
    @Nullable
    public final String getBrokenPart() {
        var p = be.maintenance().broken();
        return p == null ? null : p.name().toLowerCase(Locale.ROOT);
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getEnergy() {
        Map<String, Object> m = new HashMap<>();
        m.put("stored", be.energyStored());
        m.put("capacity", be.maxPower() * 20);
        return m;
    }

    /** Same as the panel's Start button (redstone control still applies). */
    @LuaFunction(mainThread = true)
    public final void start() { be.setManual(true); }

    @LuaFunction(mainThread = true)
    public final void stop() { be.setManual(false); }

    /** Hand throttle in percent (0-100), or -1 for automatic (follows the load). */
    @LuaFunction(mainThread = true)
    public final void setThrottle(int percent) throws LuaException {
        if (percent < -1 || percent > 100) throw new LuaException("throttle must be -1 (auto) or 0..100");
        be.setThrottle(percent);
    }

    @LuaFunction(mainThread = true)
    public final int getThrottle() { return be.throttle(); }

    // ---- the same signals and commands as a PLC (api/MachineInfo): read() / write(name, value) / getKind()
    @LuaFunction(mainThread = true)
    public final String getKind() { return MachinePeripheral.kind(be.getLevel(), be.getBlockPos()); }

    @LuaFunction(mainThread = true)
    public final java.util.Map<String, Double> read() { return MachinePeripheral.read(be.getLevel(), be.getBlockPos()); }

    @LuaFunction(mainThread = true)
    public final boolean write(String key, double value) throws dan200.computercraft.api.lua.LuaException {
        return MachinePeripheral.write(be.getLevel(), be.getBlockPos(), key, value);
    }
}
