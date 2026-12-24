package com.jambonbeurre78.mdg.compat.create;

import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;

/**
 * The part of a shaft network's stress one source carries. Create shares the load between all the sources of a network
 * (its own steam engines, motors and ours) in proportion to their capacities: a motor, an engine or a coupling must not
 * take the whole network's stress as its own load, or two of them on one network both trip on a load they could carry
 * together.
 */
public final class LoadShare {
    private LoadShare() {}

    /**
     * Stress (SU) this source carries: the network's stress x its capacity / the network's capacity. {@code ownSU} is the
     * source's own capacity at its present speed, as it would give it when driving (so a source that is not giving its
     * capacity yet, starting up, still gets its share, not nothing).
     */
    public static double stress(KineticBlockEntity be, double ownSU) {
        KineticNetwork n = be.getOrCreateNetwork();
        if (n == null) return 0;
        double stress = n.calculateStress();
        if (ownSU <= 0) return stress;
        // not a source of the network (yet): turned by another source (a water wheel, a Create motor), or just joined.
        // Create's getActualCapacityOf throws on a block that is not one of its sources.
        double own = n.sources.containsKey(be) ? n.getActualCapacityOf(be) : 0;
        double others = Math.max(0, n.calculateCapacity() - own);
        return stress * ownSU / (ownSU + others);
    }
}
