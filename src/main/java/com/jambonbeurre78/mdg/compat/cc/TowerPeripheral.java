package com.jambonbeurre78.mdg.compat.cc;

import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Hyperboloid cooling tower controller peripheral ("mdg_cooling_tower"). */
public class TowerPeripheral implements IPeripheral {
    private final CoolingTowerControllerBlockEntity be;

    public TowerPeripheral(CoolingTowerControllerBlockEntity be) { this.be = be; }

    @Override
    public String getType() { return "mdg_cooling_tower"; }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof TowerPeripheral o && o.be == be;
    }

    @LuaFunction(mainThread = true)
    public final boolean isFormed() { return be.isFormed(); }

    /** Max cooling flow in mB/t for the current shape. */
    @LuaFunction(mainThread = true)
    public final double getMaxFlow() { return be.maxFlow(); }

    @LuaFunction(mainThread = true)
    public final int getLevels() { return be.levels(); }

    @LuaFunction(mainThread = true)
    public final int getFills() { return be.fills(); }

    /** The controller screen's lines, as text. */
    @LuaFunction(mainThread = true)
    public final List<String> getStatus() {
        List<String> l = new ArrayList<>();
        for (var c : be.statusLines()) l.add(c.getString());
        return l;
    }
}
