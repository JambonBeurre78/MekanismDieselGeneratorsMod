package com.jambonbeurre78.mdg.process;

import com.jambonbeurre78.mdg.genset.MachineType;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * The machines of an offshore platform work together without pipes between every pair (the BOP needs its accumulator, the
 * drill needs the drawworks): they find each other by type within a radius. Controllers register themselves on their
 * first tick and leave when removed or unloaded; nothing here loads a chunk.
 */
public final class PlatformLink {
    private PlatformLink() {}

    private static final List<ProcessControllerBlockEntity> ALL = new CopyOnWriteArrayList<>();

    static void register(ProcessControllerBlockEntity be) {
        if (!ALL.contains(be)) ALL.add(be);
    }

    static void unregister(ProcessControllerBlockEntity be) {
        ALL.remove(be);
    }

    /** The nearest loaded machine of a type in the same level within `radius` blocks that satisfies the test. */
    @Nullable
    public static ProcessControllerBlockEntity nearest(ProcessControllerBlockEntity from, MachineType type, double radius,
                                                        Predicate<ProcessControllerBlockEntity> test) {
        ProcessControllerBlockEntity best = null;
        double bestD = radius * radius;
        BlockPos at = from.getBlockPos();
        for (ProcessControllerBlockEntity o : ALL) {
            if (o == from || o.type != type || o.isRemoved() || o.getLevel() != from.getLevel()) continue;
            double d = o.getBlockPos().distSqr(at);
            if (d <= bestD && test.test(o)) {
                best = o;
                bestD = d;
            }
        }
        return best;
    }
}
