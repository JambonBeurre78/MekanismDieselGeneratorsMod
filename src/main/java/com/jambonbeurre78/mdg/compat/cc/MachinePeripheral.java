package com.jambonbeurre78.mdg.compat.cc;

import com.jambonbeurre78.mdg.api.MachineInfo;
import com.jambonbeurre78.mdg.api.PlantControl;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;

/**
 * Any machine of the mod as a peripheral ("mdg_machine"): the same signals and commands a PLC gets (api/MachineInfo).
 * read() returns every signal by name; write(name, value) sends a command (RUN, RATE_SP, START, THROTTLE, SPEED, RESET,
 * STEP). A computer that reads or writes supervises the machine for a few seconds, like a PLC: keep calling to keep it.
 * The engine and process peripherals have the same three functions.
 */
public class MachinePeripheral implements IPeripheral {
    /** How long one call supervises the machine (ticks). */
    static final int SUPERVISE = 100;
    private final Level level;
    private final BlockPos pos;

    public MachinePeripheral(Level level, BlockPos pos) {
        this.level = level;
        this.pos = pos.immutable();
    }

    @Override
    public String getType() { return "mdg_machine"; }

    @Override
    public boolean equals(@Nullable IPeripheral other) {
        return other instanceof MachinePeripheral o && o.level == level && o.pos.equals(pos);
    }

    static String kind(Level level, BlockPos pos) {
        String k = MachineInfo.kind(level, pos);
        return k == null ? "unknown" : k;
    }

    static Map<String, Double> read(Level level, BlockPos pos) {
        PlantControl.supervise(level, pos, SUPERVISE);
        return MachineInfo.read(level, pos);
    }

    static boolean write(Level level, BlockPos pos, String key, double value) throws LuaException {
        PlantControl.supervise(level, pos, SUPERVISE);
        String k = key.toUpperCase(Locale.ROOT);
        if (!MachineInfo.write(level, pos, k, value)) throw new LuaException("no command " + k + " on " + kind(level, pos));
        return true;
    }

    @LuaFunction(mainThread = true)
    public final String getKind() { return kind(level, pos); }

    @LuaFunction(mainThread = true)
    public final Map<String, Double> read() { return read(level, pos); }

    @LuaFunction(mainThread = true)
    public final boolean write(String key, double value) throws LuaException { return write(level, pos, key, value); }
}
