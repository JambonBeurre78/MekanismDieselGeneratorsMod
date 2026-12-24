package com.jambonbeurre78.mdg.worldgen;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Set;

/**
 * Time limit of one vanilla structure search (/locate, explorer maps) over the mod's structures. The search tests every
 * region of the placement grid up to 100 rings around the player on the server thread, more than 40 000 candidates when
 * there is no site near; ours cost terrain samples (several ms each with terrain mods), far past the 60 s of the server
 * watchdog. Past the budget the remaining candidates are skipped. The verdicts stay cached, so the same search run again
 * gets farther. World generation never goes through here: what generates does not depend on time.
 */
public final class LocateBudget {
    private LocateBudget() {}

    private static final class Search {
        long deadline;
        boolean reported;
    }

    private static final ThreadLocal<Search> SEARCH = ThreadLocal.withInitial(Search::new);

    /** A structure search begins on this thread. */
    public static void start() {
        start(seconds());
    }

    /** A search with its own limit (game tests). */
    public static void start(int limit) {
        Search s = SEARCH.get();
        s.deadline = System.nanoTime() + limit * 1_000_000_000L;
        s.reported = false;
    }

    /** The search is over (or never started): nothing is skipped any more. */
    public static void stop() {
        SEARCH.get().deadline = 0;
    }

    /** Whether the running search must skip a candidate of these structures: all ours, and the time is up. */
    public static boolean exceeded(Set<Holder<Structure>> structures) {
        Search s = SEARCH.get();
        if (s.deadline == 0 || System.nanoTime() - s.deadline < 0 || !ours(structures)) return false;
        if (!s.reported) {
            s.reported = true;
            MDG.LOGGER.warn("Structure search stopped after {} s (config worldgen.locateSeconds): run it again to search farther", seconds());
        }
        return true;
    }

    private static boolean ours(Set<Holder<Structure>> structures) {
        for (Holder<Structure> h : structures) {
            ResourceLocation type = BuiltInRegistries.STRUCTURE_TYPE.getKey(h.value().type());
            if (type == null || !type.getNamespace().equals(MDG.MODID)) return false;
        }
        return true;
    }

    private static int seconds() {
        try {
            return Config.LOCATE_SECONDS.get();
        } catch (IllegalStateException notLoaded) {
            return 10;
        }
    }
}
