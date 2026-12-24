package com.jambonbeurre78.mdg.item;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.machines.PortableGensetBlock;
import com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity;
import com.jambonbeurre78.mdg.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidHandlerItemStack;

import java.util.List;

/**
 * Jerrycan: 20 L (20 000 mB, 1 L = 1 mB like every tank of the mod) of engine fuel in a data component. Used like a
 * bucket on a tank, an engine fuel port or the portable genset: pours when it holds fuel and the block takes it, else fills
 * from the block (sneak: always fills); picks up a fuel source block in the world. Fills and
 * empties at the fuel pump (and at any other fluid handler through the item capability).
 */
public class JerrycanItem extends Item {
    public static final int CAPACITY = 20_000;

    public JerrycanItem(Properties p) { super(p.stacksTo(1)); }

    /** Fuels of the diesel and petrol engines (not water, not lava). */
    public static boolean isFuel(FluidStack s) {
        return !s.isEmpty() && (GensetControllerBlockEntity.acceptsFuel(MachineType.GENSET, s) || GensetControllerBlockEntity.acceptsFuel(MachineType.PETROL8, s));
    }

    /** Item capability (ModCapabilities): the fuel of the can lives in the FUEL component. */
    public static net.neoforged.neoforge.fluids.capability.IFluidHandlerItem handler(ItemStack stack) {
        return new FluidHandlerItemStack(ModDataComponents.FUEL, stack, CAPACITY) {
            @Override
            public boolean canFillFluidType(FluidStack fluid) { return isFuel(fluid); }
        };
    }

    /** What one right click did: fuel poured from the can into the block, or drawn from the block into the can. */
    public record Moved(boolean poured, FluidStack stack) {}

    /** Bucket logic: pours when the can holds fuel and the block takes it, else fills the can from the block. Sneaking
     * always fills. Nothing moved: an empty stack. */
    public static Moved transfer(IFluidHandler can, IFluidHandler block, boolean sneak) {
        if (!sneak && !can.getFluidInTank(0).isEmpty()) {
            FluidStack out = FluidUtil.tryFluidTransfer(block, can, CAPACITY, true);
            if (!out.isEmpty()) return new Moved(true, out);
        }
        return new Moved(false, FluidUtil.tryFluidTransfer(can, block, CAPACITY, true));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        IFluidHandler target = level.getCapability(Capabilities.FluidHandler.BLOCK, ctx.getClickedPos(), ctx.getClickedFace());
        if (level.getBlockState(ctx.getClickedPos()).getBlock() instanceof PortableGensetBlock
                && level.getBlockEntity(PortableGensetBlock.mainPos(level.getBlockState(ctx.getClickedPos()), ctx.getClickedPos())) instanceof PortableGensetBlockEntity p)
            target = p.fuelTank();
        IFluidHandler can = ctx.getItemInHand().getCapability(Capabilities.FluidHandler.ITEM);
        if (target == null || can == null) return InteractionResult.PASS;
        if (!level.isClientSide) {
            boolean sneak = ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown();
            Moved m = transfer(can, target, sneak);
            if (!m.stack().isEmpty()) {
                level.playSound(null, ctx.getClickedPos(), m.poured() ? SoundEvents.BUCKET_EMPTY : SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.8f, 0.9f);
                if (ctx.getPlayer() != null) ctx.getPlayer().displayClientMessage(Component.translatable(m.poured() ? "item.mekanismdieselgenerators.jerrycan.poured"
                        : "item.mekanismdieselgenerators.jerrycan.drawn", m.stack().getAmount(), m.stack().getHoverName()), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Right click in the air on a fuel source block: takes 1000 mB of it like a bucket (never places fluid). */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() != HitResult.Type.BLOCK) return InteractionResultHolder.pass(stack);
        BlockPos pos = hit.getBlockPos();
        FluidState fs = level.getFluidState(pos);
        IFluidHandler can = stack.getCapability(Capabilities.FluidHandler.ITEM);
        if (can == null || !fs.isSource() || !level.mayInteract(player, pos)) return InteractionResultHolder.pass(stack);
        FluidStack bucket = new FluidStack(fs.getType(), 1000);
        if (!isFuel(bucket) || can.fill(bucket, IFluidHandler.FluidAction.SIMULATE) != 1000
                || !(level.getBlockState(pos).getBlock() instanceof BucketPickup pickup)) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            if (pickup.pickupBlock(player, level, pos, level.getBlockState(pos)).isEmpty()) return InteractionResultHolder.pass(stack);
            can.fill(bucket, IFluidHandler.FluidAction.EXECUTE);
            level.playSound(null, pos, fs.getType().getPickupSound().orElse(SoundEvents.BUCKET_FILL), SoundSource.BLOCKS, 0.8f, 1f);
            player.displayClientMessage(Component.translatable("item.mekanismdieselgenerators.jerrycan.drawn", 1000, bucket.getHoverName()), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static FluidStack content(ItemStack stack) {
        var c = stack.get(ModDataComponents.FUEL.get());
        return c == null ? FluidStack.EMPTY : c.copy();
    }

    @Override
    public boolean isBarVisible(ItemStack stack) { return !content(stack).isEmpty(); }

    @Override
    public int getBarWidth(ItemStack stack) { return Mth.clamp(Math.round(13.0f * content(stack).getAmount() / CAPACITY), 0, 13); }

    @Override
    public int getBarColor(ItemStack stack) { return 0xE8A317; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        FluidStack f = content(stack);
        if (f.isEmpty()) tip.add(Component.translatable("tooltip.mekanismdieselgenerators.jerrycan.empty", CAPACITY).withStyle(ChatFormatting.GRAY));
        else tip.add(Component.translatable("tooltip.mekanismdieselgenerators.jerrycan.fuel", f.getHoverName(), f.getAmount(), CAPACITY).withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("tooltip.mekanismdieselgenerators.jerrycan.use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
