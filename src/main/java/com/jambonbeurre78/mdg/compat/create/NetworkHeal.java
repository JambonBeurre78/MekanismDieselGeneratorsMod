package com.jambonbeurre78.mdg.compat.create;

import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/**
 * Repairs a Create network that a bad save left with phantom unloaded members (size or stress of members that are not
 * there): when every neighbour of every loaded member is loaded and part of the network, nothing can be unloaded, so the
 * counters of the unloaded part are reset and the network recomputes from its real members.
 */
public final class NetworkHeal {
    private NetworkHeal() {}

    public static void heal(Level level, KineticBlockEntity be) {
        if (level == null || level.isClientSide || !be.hasNetwork()) return;
        KineticNetwork n = be.getOrCreateNetwork();
        if (n == null || !n.members.containsKey(be) || n.getSize() == n.members.size()) return;
        for (KineticBlockEntity m : n.members.keySet()) {
            if (m.isRemoved() || m.getLevel() != level) return;
            for (Direction d : Direction.values()) {
                BlockPos np = m.getBlockPos().relative(d);
                if (!level.hasChunkAt(np)) return;
                if (level.getBlockEntity(np) instanceof KineticBlockEntity k && !n.members.containsKey(k)) return;
            }
        }
        n.initFromTE(0, 0, 0);
    }
}
