package com.jambonbeurre78.mdg.compat.create;

import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;

/** The train exhaust on a moving contraption: the smoke of its engine (client side, TrainEngineClient). */
public class TrainExhaustMovement implements MovementBehaviour {
    @Override
    public void tick(MovementContext context) {
        if (context.world.isClientSide) TrainEngineClient.exhaustTick(context);
    }

    @Override
    public boolean mustTickWhileDisabled() {
        return true;
    }
}
