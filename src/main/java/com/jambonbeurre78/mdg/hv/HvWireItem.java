package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * HV wire: right-click a connector, then a second one, to string a wire between them (one wire item per span, at most the
 * configured span). Right-click two connectors that already have a wire between them to take it down (the item comes back).
 * Sneak + right-click in the air forgets the first connector.
 */
public class HvWireItem extends Item {
    public static final int MAX_WIRES_PER_CONNECTOR = 12;

    public HvWireItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (!(ctx.getLevel() instanceof ServerLevel level)) return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
        return click(level, player, ctx.getItemInHand(), ctx.getClickedPos());
    }

    /** Longest reach of a click on a pylon from the ground (blocks). */
    public static final double REACH = 64;

    /**
     * Pylon mode: a click on any block of a registered pylon or yard (not on a connector, or on one while sneaking) picks it,
     * the next click on another one strings all their conductors (HvPylonWiring). Connector mode: one wire between two connectors.
     */
    public InteractionResult click(ServerLevel level, Player player, ItemStack stack, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        GlobalPos first = stack.get(ModDataComponents.HV_WIRE_FROM.get());
        HvPylons pylons = HvPylons.get(level);
        boolean firstIsPylon = first != null && first.dimension() == level.dimension() && level.hasChunkAt(first.pos())
                && !HvConnectorBlock.linkable(level.getBlockState(first.pos())) && pylons.at(level, first.pos()) != null;
        boolean connector = HvConnectorBlock.linkable(st);
        if (firstIsPylon || (first == null && (!connector || (player != null && player.isShiftKeyDown())))) {
            HvPylons.Pylon here = pylons.at(level, pos);
            if (here == null) return connector ? InteractionResult.PASS : InteractionResult.PASS;
            if (!firstIsPylon) {
                stack.set(ModDataComponents.HV_WIRE_FROM.get(), GlobalPos.of(level.dimension(), pos.immutable()));
                say(player, "pylon_first");
                return InteractionResult.SUCCESS;
            }
            stack.remove(ModDataComponents.HV_WIRE_FROM.get());
            HvPylons.Pylon a = pylons.at(level, first.pos());
            if (a.origin().equals(here.origin())) {
                say(player, "forget");
                return InteractionResult.SUCCESS;
            }
            boolean free = player == null || player.getAbilities().instabuild;
            var r = HvPylonWiring.string(level, a, here, free ? Integer.MAX_VALUE : stack.getCount());
            if (!free) stack.shrink(r.strung());
            tell(player, r);
            return InteractionResult.SUCCESS;
        }
        if (!connector) return InteractionResult.PASS;
        GlobalPos from = stack.get(ModDataComponents.HV_WIRE_FROM.get());
        GlobalPos here = GlobalPos.of(level.dimension(), pos.immutable());
        if (from == null || from.pos().equals(pos) || from.dimension() != level.dimension()) {
            if (from != null && from.pos().equals(pos)) {
                stack.remove(ModDataComponents.HV_WIRE_FROM.get());
                say(player, "forget");
            } else {
                stack.set(ModDataComponents.HV_WIRE_FROM.get(), here);
                say(player, "first");
            }
            return InteractionResult.SUCCESS;
        }
        stack.remove(ModDataComponents.HV_WIRE_FROM.get());
        BlockPos a = from.pos();
        if (!level.hasChunkAt(a) || !HvConnectorBlock.linkable(level.getBlockState(a))) {
            say(player, "lost");
            return InteractionResult.SUCCESS;
        }
        HvLines lines = HvLines.get(level);
        if (lines.linked(a, pos)) {
            lines.unlink(a, pos);
            if (player != null && !player.getAbilities().instabuild) player.getInventory().placeItemBackInInventory(new ItemStack(this));
            say(player, "removed");
            return InteractionResult.SUCCESS;
        }
        double span = HvLine.span(a, level.getBlockState(a), pos, st);
        int limit = HvLine.maxSpan(level, a, level.getBlockState(a), pos, st);
        if (span > limit) {
            if (player != null)
                player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.hv_wire.far", Math.round(span), limit), true);
            return InteractionResult.SUCCESS;
        }
        if (lines.degree(a) >= MAX_WIRES_PER_CONNECTOR || lines.degree(pos) >= MAX_WIRES_PER_CONNECTOR) {
            say(player, "full");
            return InteractionResult.SUCCESS;
        }
        if (lines.link(a, pos)) {
            if (player != null && !player.getAbilities().instabuild) stack.shrink(1);
            say(player, "done");
        }
        return InteractionResult.SUCCESS;
    }

    private static void tell(Player p, HvPylonWiring.Result r) {
        if (p == null) return;
        net.minecraft.network.chat.MutableComponent m = Component.translatable(r.strung() > 0 ? "message.mekanismdieselgenerators.hv_wire.pylon_done" : "message.mekanismdieselgenerators.hv_wire.pylon_none", r.strung());
        if (r.tooFar() > 0) m.append(Component.literal(" | ")).append(Component.translatable("message.mekanismdieselgenerators.hv_wire.pylon_far", r.tooFar(), Config.HV_MAX_SPAN.get(), Config.HV_MAX_SPAN_XL.get()));
        if (r.already() > 0) m.append(Component.literal(" | ")).append(Component.translatable("message.mekanismdieselgenerators.hv_wire.pylon_already", r.already()));
        if (r.noWire() > 0) m.append(Component.literal(" | ")).append(Component.translatable("message.mekanismdieselgenerators.hv_wire.pylon_nowire", r.noWire()));
        if (r.mismatch()) m.append(Component.literal(" | ")).append(Component.translatable("message.mekanismdieselgenerators.hv_wire.pylon_mismatch", r.phasesA(), r.phasesB()));
        p.displayClientMessage(m, true);
    }

    @Override
    public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level, Player player, net.minecraft.world.InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && level instanceof ServerLevel sl && !(player.isShiftKeyDown() && stack.has(ModDataComponents.HV_WIRE_FROM.get()))) {
            // a pylon far away, from the ground
            var hit = player.pick(REACH, 0f, false);
            if (hit instanceof net.minecraft.world.phys.BlockHitResult bh && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                if (click(sl, player, stack, bh.getBlockPos()) == InteractionResult.SUCCESS)
                    return net.minecraft.world.InteractionResultHolder.success(stack);
            }
        }
        if (player.isShiftKeyDown() && stack.has(ModDataComponents.HV_WIRE_FROM.get())) {
            if (!level.isClientSide) {
                stack.remove(ModDataComponents.HV_WIRE_FROM.get());
                say(player, "forget");
            }
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return net.minecraft.world.InteractionResultHolder.pass(stack);
    }

    private static void say(Player p, String key) {
        if (p != null) p.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.hv_wire." + key), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.mekanismdieselgenerators.hv_wire.1").withStyle(net.minecraft.ChatFormatting.GRAY));
        tip.add(Component.translatable("tooltip.mekanismdieselgenerators.hv_wire.2", Config.HV_MAX_SPAN.get(), Config.HV_MAX_SPAN_XL.get()).withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
