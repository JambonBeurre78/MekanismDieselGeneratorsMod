package com.jambonbeurre78.mdg.compat.create;

import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;

import java.lang.reflect.Field;

/**
 * Create's carriage sounds with the rolling / steam chuffing loops muted (the whistle and the rest left as they are),
 * put in place on the carriages of a train that has a locomotive engine block: the diesel is heard, not a steam engine.
 */
final class QuietCarriageSounds extends CarriageSounds {
    private static final String[] LOOPS = {"minecartEsqueSound", "sharedWheelSound", "sharedWheelSoundSeated"};
    private static Field[] fields;

    QuietCarriageSounds(CarriageContraptionEntity entity) {
        super(entity);
    }

    @Override
    public void tick(Carriage.DimensionalCarriageEntity dce) {
        super.tick(dce);
        for (Field f : fields()) {
            try {
                if (f.get(this) instanceof AbstractTickableSoundInstance s) {
                    s.getClass().getMethod("setVolume", float.class).invoke(s, 0f);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
    }

    private static Field[] fields() {
        if (fields == null) {
            java.util.List<Field> l = new java.util.ArrayList<>();
            for (String n : LOOPS) {
                try {
                    Field f = CarriageSounds.class.getDeclaredField(n);
                    f.setAccessible(true);
                    l.add(f);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                }
            }
            fields = l.toArray(new Field[0]);
        }
        return fields;
    }

    /** Puts the quiet sounds on every carriage of the train the entity belongs to. */
    static void quiet(CarriageContraptionEntity entity) {
        try {
            Carriage c = entity.getCarriage();
            if (c == null || c.train == null) {
                quietOne(entity);
                return;
            }
            for (Carriage other : c.train.carriages) {
                CarriageContraptionEntity e = other.anyAvailableEntity();
                if (e != null) quietOne(e);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static void quietOne(CarriageContraptionEntity e) {
        if (e.sounds instanceof QuietCarriageSounds) return;
        if (e.sounds != null) e.sounds.stop();
        e.sounds = new QuietCarriageSounds(e);
    }
}
