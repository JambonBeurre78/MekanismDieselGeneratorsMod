package com.jambonbeurre78.mdg.tank;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * Brain of a tank built of plain blocks: holds one fluid tank whose capacity is the volume of the closed room it faces
 * (measured when placed and on a click with an empty hand, or fixed by the "Capacity" NBT). The tank valves linked to it
 * expose the fluid; a comparator reads the fill level.
 */
public class TankControllerBlock extends Block implements EntityBlock {
    public TankControllerBlock(Properties props) {
        super(props);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TankControllerBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof TankControllerBlockEntity be && !be.fixed()) {
            Component m = be.measureMessage(be.measure());
            if (by instanceof Player p) p.displayClientMessage(m, true);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof TankControllerBlockEntity be) {
            if (!be.fixed()) player.displayClientMessage(be.measureMessage(be.measure()), false);
            player.displayClientMessage(be.statusMessage(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof TankControllerBlockEntity be ? be.comparatorLevel() : 0;
    }
}
