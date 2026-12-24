package com.jambonbeurre78.mdg.cooling;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import javax.annotation.Nullable;

/**
 * Valve in the shell of the cooling tower. INPUT (red ring): takes hot water (cooled) and water
 * (make-up for the evaporation). OUTPUT (blue ring): gives the cooled water and pushes it into the
 * pipes around. Switch with a wrench.
 */
public class CoolingTowerValveBlock extends Block implements EntityBlock {
    public static final BooleanProperty OUTPUT = BooleanProperty.create("output");

    public CoolingTowerValveBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(OUTPUT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(OUTPUT);
    }

    public static void toggleMode(Level level, BlockPos pos, BlockState state, Player player) {
        boolean out = !state.getValue(OUTPUT);
        level.setBlock(pos, state.setValue(OUTPUT, out), Block.UPDATE_ALL);
        level.invalidateCapabilities(pos);
        player.displayClientMessage(Component.translatable(out
                ? "message.mekanismdieselgenerators.valve_output" : "message.mekanismdieselgenerators.valve_input"), true);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CoolingTowerValveBlockEntity(pos, state);
    }
}
