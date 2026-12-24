package com.jambonbeurre78.mdg.compat.create;

import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;

/** The locomotive engine on a moving contraption: its sounds and smoke are client side (TrainEngineClient). */
public class TrainEngineMovement implements MovementBehaviour {
    @Override
    public void tick(MovementContext context) {
        if (context.world.isClientSide) TrainEngineClient.tick(context);
    }

    @Override
    public boolean mustTickWhileDisabled() {
        return true;
    }
}
