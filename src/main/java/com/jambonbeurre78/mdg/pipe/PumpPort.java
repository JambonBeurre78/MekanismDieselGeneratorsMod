package com.jambonbeurre78.mdg.pipe;

import net.minecraft.core.BlockPos;

/**
 * The inlet or outlet of a pump (or compressor) as pipes see it. With both on one pipe network (the two runs of a loop
 * joined, e.g. on an engine's oil out and oil ports side by side) the network must never move the pump's own buffer from
 * its outlet back into its inlet, nor the pump draw it back from its outlet: it would only turn its own fluid round.
 */
public interface PumpPort {
    /** The pump's drive (shaft) block: the same for its inlet and its outlet. */
    BlockPos pumpPos();
}
