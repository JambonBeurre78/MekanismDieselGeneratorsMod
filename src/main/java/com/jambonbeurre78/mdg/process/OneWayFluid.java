package com.jambonbeurre78.mdg.process;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

/** Fill-only (in) or drain-only (out) view of a tank, for a port. */
public final class OneWayFluid implements IFluidHandler, com.jambonbeurre78.mdg.pipe.SurplusSink {
    private final FluidTank tank;
    private final boolean in, out, surplus;

    public OneWayFluid(FluidTank tank, boolean in, boolean out) { this(tank, in, out, false); }

    /** surplus: an inlet that takes only what the other consumers of the pipe network leave (a flare, a KO drum). */
    public OneWayFluid(FluidTank tank, boolean in, boolean out, boolean surplus) {
        this.tank = tank;
        this.in = in;
        this.out = out;
        this.surplus = surplus;
    }

    @Override public boolean surplusOnly() { return surplus; }

    @Override public int getTanks() { return 1; }
    @Override public FluidStack getFluidInTank(int t) { return tank.getFluid(); }
    @Override public int getTankCapacity(int t) { return tank.getCapacity(); }
    @Override public boolean isFluidValid(int t, FluidStack s) { return in && tank.isFluidValid(s); }
    @Override public int fill(FluidStack s, FluidAction a) { return in ? tank.fill(s, a) : 0; }
    @Override public FluidStack drain(FluidStack s, FluidAction a) { return out ? count(tank.drain(s, a), a) : FluidStack.EMPTY; }
    @Override public FluidStack drain(int max, FluidAction a) { return out ? count(tank.drain(max, a), a) : FluidStack.EMPTY; }

    /** What was taken out through this view since the last takeMoved() (a pass-through unit's flow). */
    private int moved;

    private FluidStack count(FluidStack f, FluidAction a) {
        if (a.execute()) moved += f.getAmount();
        return f;
    }

    public int takeMoved() {
        int n = moved;
        moved = 0;
        return n;
    }
}
