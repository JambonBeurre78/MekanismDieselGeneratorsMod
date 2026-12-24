package com.jambonbeurre78.mdg.skin;

import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * The finishes a block can be given with the wrench (block state property "skin", 0 = default): the keys are the ones
 * of pack/src/skins.py and tools/sync_assets.py, the names are the lang entries skin.mekanismdieselgenerators.&lt;group&gt;.&lt;key&gt;.
 */
public enum SkinSet {
    CASING("casing", "grey", "green", "blue", "raw", "energy", "induction", "hazard"),
    MOTOR("motor", "grey", "blue", "green", "orange", "white"),
    CABINET("cabinet", "ral7035", "cream", "blue");

    public final String group;
    public final String[] keys;
    public final IntegerProperty property;

    SkinSet(String group, String... keys) {
        this.group = group;
        this.keys = keys;
        this.property = IntegerProperty.create(Skins.PROP, 0, keys.length - 1);
    }

    /** The set a "skin" property belongs to (the sets differ by their number of values). */
    public static SkinSet of(IntegerProperty p) {
        for (SkinSet s : values()) if (s.property.equals(p)) return s;
        throw new IllegalArgumentException(p.toString());
    }
}
