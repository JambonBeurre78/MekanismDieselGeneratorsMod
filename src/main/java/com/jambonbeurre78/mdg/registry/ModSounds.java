package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.MachineType;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sound events of assets/<modid>/sounds.json: "<machine>.<name>", e.g. genset8.run_full_loop.
 * "<machine>.starter" (4-strokes) is not registered until a separate starter sound is added
 * (the start sounds already contain the starter).
 */
public final class ModSounds {
    private ModSounds() {}

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MDG.MODID);
    private static final Map<String, DeferredHolder<SoundEvent, SoundEvent>> BY_NAME = new HashMap<>();

    /** Lengths (s) of the motors' drive ramps that have a sound (tools/gen_motor_sounds.py): starts from light to
     * heavy load, stops from light to heavy load (a loaded shaft brakes sooner). */
    public static final int[] MOTOR_START_S = {8, 13, 20};
    public static final int[] MOTOR_STOP_S = {16, 10};

    static {
        for (MachineType m : MachineType.values()) {
            if (!m.ownSounds()) continue;
            List<String> names = new ArrayList<>(List.of("start", "shutdown", "rampup", "rampdown"));
            for (String n : m.notches()) names.add(n + "_loop");
            for (String n : names) {
                String id = m.id() + "." + n;
                BY_NAME.put(id, SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(MDG.id(id))));
            }
        }
        // three-phase motor (tools/gen_motor_sounds.py)
        for (String v : List.of("drive", "bundle", "sync")) {
            List<String> names = new ArrayList<>(List.of("motor." + v + ".run_loop"));
            for (int t : MOTOR_START_S) names.add("motor." + v + ".start_" + t);
            for (int t : MOTOR_STOP_S) names.add("motor." + v + ".stop_" + t);
            for (String n : names) BY_NAME.put(n, SOUNDS.register(n, () -> SoundEvent.createVariableRangeEvent(MDG.id(n))));
        }
        // fuel production machines (tools/gen_fuel_machine_sounds.py)
        for (String m : List.of("refinery", "oil_press", "biodiesel_reactor", "oil_blender", "oil_pumpjack")) {
            for (String part : List.of("start", "run_loop", "stop")) {
                String n = "fuel." + m + "." + part;
                BY_NAME.put(n, SOUNDS.register(n, () -> SoundEvent.createVariableRangeEvent(MDG.id(n))));
            }
        }
        // refinery units and pumps (tools/gen_refinery_sounds.py)
        for (String m : List.of("centrifuge", "burner", "process", "fan", "compressor", "flare", "drill", "pump")) {
            for (String part : List.of("start", "run_loop", "stop")) {
                String n = "refinery." + m + "." + part;
                BY_NAME.put(n, SOUNDS.register(n, () -> SoundEvent.createVariableRangeEvent(MDG.id(n))));
            }
        }
    }

    @Nullable
    public static SoundEvent get(String name) {
        DeferredHolder<SoundEvent, SoundEvent> h = BY_NAME.get(name);
        return h == null ? null : h.get();
    }
}
