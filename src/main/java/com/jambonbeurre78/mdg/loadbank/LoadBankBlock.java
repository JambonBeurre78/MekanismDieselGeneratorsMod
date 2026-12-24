package com.jambonbeurre78.mdg.loadbank;

import com.jambonbeurre78.mdg.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * Resistive load bank, like the ones used to test real gensets: takes FE on every face and burns
 * it. Click to step the load: 0, 25, 50, 75, 100 % of the configured power.
 */
public class LoadBankBlock extends Block implements EntityBlock {
    public static final IntegerProperty STEP = IntegerProperty.create("step", 0, 4);

    public LoadBankBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(STEP, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(STEP);
    }

    public static int demand(BlockState state) {
        return Config.LOAD_BANK_FE.get() * state.getValue(STEP) / 4;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            int step = player.isShiftKeyDown() ? (state.getValue(STEP) + 4) % 5 : (state.getValue(STEP) + 1) % 5;
            BlockState ns = state.setValue(STEP, step);
            level.setBlock(pos, ns, Block.UPDATE_ALL);
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.load_bank", step * 25, demand(ns)), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LoadBankBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state,
            net.minecraft.world.level.block.entity.BlockEntityType<T> t) {
        return level.isClientSide ? null : (l, p, s, be) -> { if (be instanceof LoadBankBlockEntity lb) lb.tick(); };
    }
}
