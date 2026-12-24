package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The low-voltage terminal of an HV transformer (the rest of the transformer is plain blocks, placed by its kit): a step-up
 * takes FE from anything that pushes into it or lets itself be drained and sends HtFE out through its bushings, a step-down
 * does the opposite and pushes FE into everything round it (cables, cubes, machines, GregTech). Click: status; sneak-click:
 * look for the bushings again.
 */
public class HvTransformerBlock extends Block implements EntityBlock {
    public final boolean stepUp, large;

    public HvTransformerBlock(Properties props, boolean stepUp, boolean large) {
        super(props);
        this.stepUp = stepUp;
        this.large = large;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof HvTransformerBlockEntity t)
            player.displayClientMessage(player.isShiftKeyDown() ? t.rescan() : t.status(), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HvTransformerBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        if (level.isClientSide || t != ModBlockEntities.HV_TRANSFORMER.get()) return null;
        return (l, p, s, be) -> ((HvTransformerBlockEntity) be).tick();
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.mekanismdieselgenerators.hv_transformer." + (stepUp ? "up" : "down"))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
        tip.add(Component.translatable("tooltip.mekanismdieselgenerators.hv_transformer.rating",
                String.format("%,d", large ? com.jambonbeurre78.mdg.Config.HV_LARGE_RATING.get() : com.jambonbeurre78.mdg.Config.HV_SMALL_RATING.get()))
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
