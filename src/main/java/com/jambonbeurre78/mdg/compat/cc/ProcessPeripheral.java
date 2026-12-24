package com.jambonbeurre78.mdg.compat.cc;

import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** Digester / small cooling tower peripheral ("mdg_process"). */
public class ProcessPeripheral implements IPeripheral {
    private final ProcessControllerBlockEntity be;

    public ProcessPeripheral(ProcessControllerBlockEntity be) { this.be = be; }

    @Override
    public String getType() { return "mdg_process"; }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof ProcessPeripheral o && o.be == be;
    }

    @LuaFunction(mainThread = true)
    public final String getMachine() { return be.type.id(); }

    @LuaFunction(mainThread = true)
    public final boolean isWorking() { return be.working(); }

    @LuaFunction(mainThread = true)
    public final boolean isPowered() { return be.powered(); }

    /** Digester: methane mB/t; small tower: water mB/t. */
    @LuaFunction(mainThread = true)
    public final double getRate() { return be.rateNow(); }

    @LuaFunction(mainThread = true)
    public final int getEnergy() { return be.energyStored(); }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getTanks() {
        Map<String, Object> m = new HashMap<>();
        if (be.type == MachineType.DIGESTER) {
            m.put("water", EnginePeripheral.tank(be.waterTank()));
            m.put("methane", EnginePeripheral.tank(be.gasTank()));
            m.put("feed", be.feedStack().getCount());
            m.put("matter", be.pending());
        } else {
            m.put("hot", EnginePeripheral.tank(be.hotTank()));
            m.put("cold", EnginePeripheral.tank(be.coldTank()));
        }
        return m;
    }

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
