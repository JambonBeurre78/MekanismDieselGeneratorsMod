package com.jambonbeurre78.mdg.skin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/** Full cube in Mekanism style with seven finishes (painted steel in three colours, raw steel, energy, induction, hazard). */
public class IndustrialCasingBlock extends Block implements Skinnable {
    public IndustrialCasingBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(SkinSet.CASING.property);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return Skins.markDrops(super.getDrops(state, params), this, state);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return Skins.mark(new ItemStack(this), state);
    }
}
