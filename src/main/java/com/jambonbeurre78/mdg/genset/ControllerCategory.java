package com.jambonbeurre78.mdg.genset;

import javax.annotation.Nullable;

/**
 * Category of a machine's controller block: every multiblock asks for the controller of its category in the cell that holds
 * its controller (pattern symbol 'P' in patterns.json). The machine -> category table is pack/construction/categories.json
 * (tools/sync_assets.py writes the category symbol into the controller cell of data/.../machines/*.json and the category name
 * into "category"); the symbols and block ids below must match its "categories" table. The generic control panel ('P',
 * block control_panel) is the legacy controller: it stays accepted by every controller cell (old builds and worlds).
 */
public enum ControllerCategory {
    POWER('1', "power"),
    PROCESS('2', "process"),
    STORAGE('3', "storage"),
    UTILITIES('4', "utilities"),
    OFFSHORE('5', "offshore"),
    MOTOR('6', "motor");

    /** Pattern symbol of the generic (legacy) control panel. */
    public static final char GENERIC = 'P';

    public final char symbol;
    public final String id;

    ControllerCategory(char symbol, String id) {
        this.symbol = symbol;
        this.id = id;
    }

    /** Registry name of the controller block of this category. */
    public String blockId() {
        return "controller_" + id;
    }

    @Nullable
    public static ControllerCategory bySymbol(char symbol) {
        for (ControllerCategory c : values()) if (c.symbol == symbol) return c;
        return null;
    }

    /** True for the category symbols and for the generic control panel. */
    public static boolean isController(char symbol) {
        return symbol == GENERIC || bySymbol(symbol) != null;
    }

    /** Can a placed block of symbol {@code placed} stand in a pattern cell of symbol {@code wanted}? */
    public static boolean accepts(char wanted, char placed) {
        return wanted == placed || (placed == GENERIC && bySymbol(wanted) != null);
    }
}
