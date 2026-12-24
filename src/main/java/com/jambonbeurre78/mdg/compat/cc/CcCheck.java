package com.jambonbeurre78.mdg.compat.cc;

import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Map;

/** Game tests: the peripheral a computer would find on a block, used the way Lua calls it. */
public final class CcCheck {
    private CcCheck() {}

    @Nullable
    public static String type(Level level, BlockPos pos) {
        IPeripheral p = level.getCapability(PeripheralCapability.get(), pos, Direction.UP);
        return p == null ? null : p.getType();
    }

    /** read() of the peripheral on the block (the generic, engine or process one). */
    public static Map<String, Double> read(Level level, BlockPos pos) {
        IPeripheral p = level.getCapability(PeripheralCapability.get(), pos, Direction.UP);
        if (p instanceof MachinePeripheral m) return m.read();
        if (p instanceof EnginePeripheral e) return e.read();
        if (p instanceof ProcessPeripheral r) return r.read();
        return Map.of();
    }

    public static boolean write(Level level, BlockPos pos, String key, double value) throws Exception {
        IPeripheral p = level.getCapability(PeripheralCapability.get(), pos, Direction.UP);
        if (p instanceof MachinePeripheral m) return m.write(key, value);
        if (p instanceof EnginePeripheral e) return e.write(key, value);
        if (p instanceof ProcessPeripheral r) return r.write(key, value);
        return false;
    }
}
