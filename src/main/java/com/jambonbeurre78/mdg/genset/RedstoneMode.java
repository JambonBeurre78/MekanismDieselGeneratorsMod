package com.jambonbeurre78.mdg.genset;

/** Mekanism-style redstone control: ignored, run on a signal, run without a signal. */
public enum RedstoneMode {
    IGNORED, HIGH, LOW;

    public RedstoneMode next() { return values()[(ordinal() + 1) % values().length]; }

    public static RedstoneMode byOrdinal(int i) { return i >= 0 && i < values().length ? values()[i] : HIGH; }
}
