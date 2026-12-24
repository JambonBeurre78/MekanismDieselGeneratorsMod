package com.jambonbeurre78.mdg.item;

import com.jambonbeurre78.mdg.genset.ConstructionBlock;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModDataComponents;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Machine blueprint. Right click a block: the pattern of the chosen machine is projected there (a hologram, see
 * client/render/BlueprintRenderer), facing away from the player. Right click again: the missing construction blocks
 * are placed from the player's inventory (free in creative) and the machine forms once complete. Sneak + right click
 * in the air: the machine selection screen; sneak + right click on a block: clear the projection.
 */
public class BlueprintItem extends Item {
    /** Where the projected machine stands: origin of its pattern and the direction it faces. */
    public record Anchor(BlockPos origin, Direction facing) {
        public static final Codec<Anchor> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("origin").forGetter(Anchor::origin),
                Direction.CODEC.fieldOf("facing").forGetter(Anchor::facing)).apply(i, Anchor::new));
        public static final StreamCodec<ByteBuf, Anchor> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Anchor::origin, Direction.STREAM_CODEC, Anchor::facing, Anchor::new);
    }

    /** Farthest a player can stand from the projection to build it. */
    public static final double REACH = 24;

    public BlueprintItem(Properties props) {
        super(props);
    }

    public static MachineType machine(ItemStack stack) {
        MachineType t = MachineType.byId(stack.getOrDefault(ModDataComponents.BLUEPRINT_MACHINE.get(), "genset6"));
        return t != null ? t : MachineType.GENSET6;
    }

    @Nullable
    public static Anchor anchor(ItemStack stack) {
        return stack.get(ModDataComponents.BLUEPRINT_ANCHOR.get());
    }

    /** Machines a blueprint can show: those that can form here (the motors and the TDI need Create). */
    public static boolean available(MachineType t) {
        return !t.hasDriveEnd() || net.neoforged.fml.ModList.get().isLoaded("create");
    }

    /** Origin of the pattern for a machine whose near edge is centred on base, facing the player (like /mdg spawn). */
    public static Anchor place(MachineType type, BlockPos base, Direction look) {
        MachineData data = MachineData.get(type);
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        for (MachineData.Cell c : data.cells) {
            minX = Math.min(minX, c.local().getX());
            maxX = Math.max(maxX, c.local().getX());
        }
        Direction facing = look.getOpposite();
        BlockPos origin = base.subtract(new BlockPos((minX + maxX) / 2, 0, 0).rotate(Multiblock.rotation(facing)));
        return new Anchor(origin, facing);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            // right click in the air with a projection: build it (same as the build key)
            Anchor anchor = anchor(stack);
            if (anchor == null) return InteractionResultHolder.pass(stack);
            if (!level.isClientSide) startBuild(player, hand);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        // sneak + right click in the air: the selection screen (client), its choice comes back as SelectBlueprintPayload
        if (level.isClientSide) com.jambonbeurre78.mdg.client.gui.BlueprintScreen.open();
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Selection screen choice: sets the machine of the blueprint in hand (main hand first) and clears its anchor.
     * False when the id is unknown, unavailable (Create missing) or no blueprint is held. */
    public static boolean select(Player player, String id) {
        MachineType t = MachineType.byId(id);
        if (t == null || !available(t)) return false;
        ItemStack stack = player.getMainHandItem().getItem() instanceof BlueprintItem ? player.getMainHandItem() : player.getOffhandItem();
        if (!(stack.getItem() instanceof BlueprintItem)) return false;
        stack.set(ModDataComponents.BLUEPRINT_MACHINE.get(), t.id());
        stack.remove(ModDataComponents.BLUEPRINT_ANCHOR.get());
        player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.blueprint.machine",
                Component.translatable("machine.mekanismdieselgenerators." + t.id())), true);
        return true;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        ItemStack stack = ctx.getItemInHand();
        if (level.isClientSide) return InteractionResult.SUCCESS;
        Anchor anchor = anchor(stack);
        if (player.isShiftKeyDown()) {
            stack.remove(ModDataComponents.BLUEPRINT_ANCHOR.get());
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.blueprint.cleared"), true);
            return InteractionResult.CONSUME;
        }
        MachineType type = machine(stack);
        if (anchor == null) {
            // the machine stands on the clicked block (or in place of grass / snow), its near edge there
            BlockPos base = level.getBlockState(ctx.getClickedPos()).canBeReplaced()
                    ? ctx.getClickedPos() : ctx.getClickedPos().relative(ctx.getClickedFace());
            stack.set(ModDataComponents.BLUEPRINT_ANCHOR.get(), place(type, base, player.getDirection()));
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.blueprint.placed",
                    Component.translatable("machine.mekanismdieselgenerators." + type.id())), true);
            return InteractionResult.CONSUME;
        }
        startBuild(player, ctx.getHand());
        return InteractionResult.CONSUME;
    }

    /** Build key, right click: builds the projection of the blueprint in that hand, block by block. */
    public static void startBuild(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Anchor anchor = anchor(stack);
        if (!(stack.getItem() instanceof BlueprintItem) || anchor == null) {
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.blueprint.none"), true);
            return;
        }
        if (player.distanceToSqr(anchor.origin().getCenter()) > REACH * REACH) {
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.blueprint.far"), true);
            return;
        }
        BlueprintBuilder.start(player, machine(stack), anchor, hand);
    }

    /** What one cell of the projection needs. */
    public enum Step { DONE, PLACED, MISSING, BLOCKED }

    /** Cells to work on, from the ground up. */
    public static List<MachineData.Cell> cellsInOrder(MachineType type) {
        List<MachineData.Cell> cells = new java.util.ArrayList<>(MachineData.get(type).cells);
        cells.sort(java.util.Comparator.comparingInt(c -> c.local().getY()));
        return cells;
    }

    /** Brings one cell to what the pattern wants: clears grass from an empty cell, places a construction block taken
     * from the player's inventory (free in creative). */
    public static Step placeCell(Level level, Player player, Anchor anchor, MachineData.Cell c) {
        BlockPos pos = Multiblock.toWorld(anchor.origin(), anchor.facing(), c.local());
        BlockState now = level.getBlockState(pos);
        if (now.getBlock() instanceof FormedPartBlock || now.getBlock() instanceof Multiblock.ExtraPart) return Step.DONE;
        if (c.airCell()) {
            if (now.isAir()) return Step.DONE;
            return now.canBeReplaced() && mayEdit(level, player, pos, Blocks.AIR.defaultBlockState()) ? Step.DONE : Step.BLOCKED;
        }
        if (now.getBlock() instanceof ConstructionBlock cb && com.jambonbeurre78.mdg.genset.ControllerCategory.accepts(c.symbol(), cb.symbol)) return Step.DONE;
        if (!now.canBeReplaced()) return Step.BLOCKED;
        Block want = ModBlocks.construction(c.symbol());
        boolean creative = player.getAbilities().instabuild;
        if (!creative && !take(player, want)) return Step.MISSING;
        if (mayEdit(level, player, pos, want.defaultBlockState())) return Step.PLACED;
        if (!creative) player.getInventory().add(new ItemStack(want));
        return Step.BLOCKED;
    }

    /** Places everything missing at once (tests; the item builds block by block, see BlueprintBuilder), then forms. */
    public static Result build(Level level, Player player, MachineType type, Anchor anchor, @Nullable ItemStack blueprint) {
        Map<Character, Integer> missing = new TreeMap<>();
        int placed = 0, blocked = 0;
        for (MachineData.Cell c : cellsInOrder(type)) {
            switch (placeCell(level, player, anchor, c)) {
                case PLACED -> placed++;
                case MISSING -> missing.merge(c.symbol(), 1, Integer::sum);
                case BLOCKED -> blocked++;
                default -> { }
            }
        }
        return finish(level, player, type, anchor, blueprint, placed, missing, blocked);
    }

    /** Forms the machine if nothing is missing, or tells the player what is. */
    public static Result finish(Level level, Player player, MachineType type, Anchor anchor, @Nullable ItemStack blueprint,
                                int placed, Map<Character, Integer> missing, int blocked) {
        boolean formed = missing.isEmpty() && blocked == 0
                && Multiblock.formAt(level, type, anchor.origin(), anchor.facing(), player);
        if (formed && blueprint != null) blueprint.remove(ModDataComponents.BLUEPRINT_ANCHOR.get());
        if (!formed) {
            MutableComponent msg = Component.translatable("message.mekanismdieselgenerators.blueprint.built", placed);
            if (!missing.isEmpty()) {
                msg.append(" ").append(Component.translatable("message.mekanismdieselgenerators.blueprint.missing")
                        .withStyle(ChatFormatting.RED));
                boolean first = true;
                for (Map.Entry<Character, Integer> e : missing.entrySet()) {
                    msg.append(first ? " " : ", ").append(e.getValue() + " x ")
                            .append(ModBlocks.construction(e.getKey()).getName());
                    first = false;
                }
            }
            if (blocked > 0) {
                msg.append(" ").append(Component.translatable("message.mekanismdieselgenerators.blueprint.blocked", blocked)
                        .withStyle(ChatFormatting.GOLD));
            }
            player.displayClientMessage(msg, false);
        }
        return new Result(placed, missing.values().stream().mapToInt(Integer::intValue).sum(), blocked, formed);
    }

    public record Result(int placed, int missing, int blocked, boolean formed) {}

    /** Takes one item of the block from the inventory. */
    private static boolean take(Player player, Block block) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && s.getItem() instanceof BlockItem bi && bi.getBlock() == block) {
                s.shrink(1);
                return true;
            }
        }
        return false;
    }

    /** Sets the block unless a protection mod (claims, spawn protection) refuses it. */
    private static boolean mayEdit(Level level, Player player, BlockPos pos, BlockState state) {
        if (!level.mayInteract(player, pos)) return false;
        if (player instanceof ServerPlayer sp && sp.blockActionRestricted(level, pos, sp.gameMode.getGameModeForPlayer())) return false;
        BlockSnapshot snap = BlockSnapshot.create(level.dimension(), level, pos);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        if (!state.isAir() && EventHooks.onBlockPlace(player, snap, Direction.UP)) {
            snap.restore(Block.UPDATE_ALL);
            return false;
        }
        return true;
    }

    /** Construction blocks the machine needs, by symbol. */
    public static Map<Character, Integer> billOfMaterials(MachineType type) {
        Map<Character, Integer> bom = new TreeMap<>();
        for (MachineData.Cell c : MachineData.get(type).cells) if (!c.airCell()) bom.merge(c.symbol(), 1, Integer::sum);
        return bom;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(getDescriptionId(stack), Component.translatable("machine.mekanismdieselgenerators." + machine(stack).id()));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.mekanismdieselgenerators.machine_blueprint.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.mekanismdieselgenerators.machine_blueprint.cycle").withStyle(ChatFormatting.DARK_GRAY));
        for (Map.Entry<Character, Integer> e : billOfMaterials(machine(stack)).entrySet()) {
            tooltip.add(Component.literal(e.getValue() + " x ").append(ModBlocks.construction(e.getKey()).getName())
                    .withStyle(ChatFormatting.BLUE));
        }
    }
}
