package com.jambonbeurre78.mdg.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;

/**
 * A kit that builds a pylon or a transformer of plain blocks where you click (on the ground: the structure stands on it,
 * its line along the way you look). The kit is the price of the blocks. Needs the room (air or replaceable blocks) and
 * loaded chunks; the pylons are not strung, use the wire.
 */
public class HvKitItem extends Item {
    private final String template;
    private final int up;       // 1 step-up, 0 step-down, -1 pylon
    private final boolean large;

    public HvKitItem(Properties props, String template, int up, boolean large) {
        super(props);
        this.template = template;
        this.up = up;
        this.large = large;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
        Player player = ctx.getPlayer();
        HvTemplate t = HvTemplate.get(level, template);
        if (t == null) return InteractionResult.FAIL;
        BlockPos clicked = ctx.getClickedPos();
        BlockPos origin = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(ctx.getClickedFace().getAxis().isVertical() ? Direction.UP : ctx.getClickedFace());
        Direction heading = player == null ? Direction.EAST : player.getDirection();
        HvTemplate.Problem p = t.check(level, origin, HvTemplate.turn(heading));
        if (p != null) {
            if (player != null) player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.hv_kit." + p.name().toLowerCase(java.util.Locale.ROOT)), true);
            return InteractionResult.FAIL;
        }
        if (up < 0) HvLine.placePylon(level, template, origin, heading);
        else HvLine.placeTransformer(level, up == 1, large, origin, heading);
        if (player != null && !player.getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        level.playSound(null, origin, net.minecraft.sounds.SoundEvents.ANVIL_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 0.7f);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.mekanismdieselgenerators.hv_kit").withStyle(net.minecraft.ChatFormatting.GRAY));
        tip.add(Component.translatable("tooltip.mekanismdieselgenerators.hv_kit.size", sizeText()).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
    }

    private String sizeText() {
        return switch (template) {
            case HvTemplate.SMALL -> "1 x 11 x 5";
            case HvTemplate.MEDIUM -> "3 x 22 x 11";
            case HvTemplate.LARGE -> "7 x 42 x 25";
            case HvTemplate.XL -> "9 x 58 x 27";
            case HvTemplate.STEP_UP -> "15 x 10 x 13";
            default -> "11 x 8 x 11";
        };
    }
}
