package com.jambonbeurre78.mdg.item;

import com.jambonbeurre78.mdg.genset.MachineType;

/** Groups of the blueprint selection screen (client/gui/BlueprintScreen), in display order. */
public enum BlueprintCategory {
    DIESEL, PETROL, TURBINE, MARINE, MOTOR, COOLING, REFINERY, OFFSHORE, PROCESS;

    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }

    public static BlueprintCategory of(MachineType t) {
        return switch (t.kind) {
            case DIESEL -> DIESEL;
            case PETROL -> PETROL;
            case TURBINE -> TURBINE;
            case MARINE -> MARINE;
            case PROCESS -> {
                String id = t.id();
                if (t.isMotor()) yield MOTOR;
                if (id.startsWith("ofs_")) yield OFFSHORE;
                if (id.equals("cooltower") || id.equals("radiator") || id.equals("steam_condenser")) yield COOLING;
                if (id.startsWith("fuel_") || id.startsWith("lube_") || id.equals("digester")) yield PROCESS;
                yield REFINERY;
            }
        };
    }
}
