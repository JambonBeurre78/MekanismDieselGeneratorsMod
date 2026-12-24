package com.jambonbeurre78.mdg.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Low voltage switchgear, 1 x 2 x 1 blocks (a lower half with the block entity and an upper half, like a door):
 * the distribution cabinet (MCC, 4 feeders with a breaker each), the incomer (main switch, FE out on both sides),
 * the tie (coupler between two sides) and the Nordlogix gateway cabinet (decoration). The front faces the player.
 * LAMP_A / LAMP_B are the lamp states of the two drawers of this half (upper drawer, lower drawer): 0 open, 1 closed
 * without input, 2 on, 3 overload, 4 tripped. CLOSED is the main switch of an incomer or a tie.
 */
public class CabinetBlock extends Block implements EntityBlock, com.jambonbeurre78.mdg.skin.Skinnable {
    public enum Kind { FEEDER, INCOMER, TIE, GATEWAY }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final IntegerProperty LAMP_A = IntegerProperty.create("lamp_a", 0, 4);
    public static final IntegerProperty LAMP_B = IntegerProperty.create("lamp_b", 0, 4);
    public static final BooleanProperty CLOSED = BooleanProperty.create("closed");
    public static final IntegerProperty SKIN = com.jambonbeurre78.mdg.skin.SkinSet.CABINET.property;

    public final Kind kind;

    public CabinetBlock(Properties props, Kind kind) {
        super(props);
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(LAMP_A, 1).setValue(LAMP_B, 1).setValue(CLOSED, true).setValue(SKIN, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, HALF, LAMP_A, LAMP_B, CLOSED, SKIN);
    }

    public static BlockPos lowerPos(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos p = ctx.getClickedPos();
        Level l = ctx.getLevel();
        if (p.getY() >= l.getMaxBuildHeight() - 1 || !l.getBlockState(p.above()).canBeReplaced(ctx)) return null;
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos npos) {
        boolean lower = state.getValue(HALF) == DoubleBlockHalf.LOWER;
        if (dir == (lower ? Direction.UP : Direction.DOWN)) {
            boolean ok = neighbor.is(this) && neighbor.getValue(HALF) != state.getValue(HALF);
            if (!ok) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighbor, level, pos, npos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // breaking the upper half in survival: the item comes from the lower half (which then goes without a drop)
        if (!level.isClientSide && !player.isCreative() && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockPos lp = pos.below();
            BlockState ls = level.getBlockState(lp);
            if (ls.is(this)) Block.dropResources(ls, level, lp, level.getBlockEntity(lp), player, player.getMainHandItem());
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos lp = lowerPos(state, pos);
        if (kind == Kind.GATEWAY || !(level.getBlockEntity(lp) instanceof PowerCabinetBlockEntity be)) return InteractionResult.PASS;
        if (!level.isClientSide) {
            double y = (state.getValue(HALF) == DoubleBlockHalf.UPPER ? 16 : 0) + (hit.getLocation().y - pos.getY()) * 16;
            Direction face = hit.getDirection();
            boolean front = face == state.getValue(FACING);
            // quick clicks: a drawer (feeder) or the switch (incomer, tie) on the front; shift: status; else the panel
            boolean quick = player.isShiftKeyDown() || front && (kind != Kind.FEEDER || y >= 4 && y < 28);
            if (quick) player.displayClientMessage(be.use(face, y, player.isShiftKeyDown()), true);
            else if (player instanceof net.minecraft.server.level.ServerPlayer sp)
                sp.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, p) -> new CabinetMenu(id, inv, be),
                        Component.translatable(getDescriptionId())), buf -> buf.writeBlockPos(lp));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A cabinet joining or leaving a line-up changes the faces of its neighbours: capabilities and cables look again. */
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this)) lineUpChanged(level, lowerPos(state, pos));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (!newState.is(this)) lineUpChanged(level, lowerPos(state, pos));
    }

    private static void lineUpChanged(Level level, BlockPos lower) {
        if (level.isClientSide) return;
        for (BlockPos l : new BlockPos[]{lower, lower.north(), lower.south(), lower.east(), lower.west()}) {
            if (!level.hasChunkAt(l) || !level.hasChunkAt(l.above())) continue;
            if (l != lower && !(level.getBlockState(l).getBlock() instanceof CabinetBlock)) continue;
            for (BlockPos p : new BlockPos[]{l, l.above()}) {
                level.invalidateCapabilities(p);
                level.updateNeighborsAt(p, level.getBlockState(p).getBlock());
            }
        }
    }

    /** Both halves take the finish. */
    @Override
    public void paint(Level level, BlockPos pos, BlockState state, int skin) {
        BlockPos lp = lowerPos(state, pos);
        for (BlockPos p : new BlockPos[]{lp, lp.above()}) {
            BlockState s = level.getBlockState(p);
            if (s.is(this)) level.setBlock(p, com.jambonbeurre78.mdg.skin.Skins.with(s, skin), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        return com.jambonbeurre78.mdg.skin.Skins.markDrops(super.getDrops(state, params), this, state);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, net.minecraft.world.phys.HitResult target, net.minecraft.world.level.LevelReader level,
                                       BlockPos pos, Player player) {
        return com.jambonbeurre78.mdg.skin.Skins.mark(new ItemStack(this), state);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return kind == Kind.GATEWAY ? null : new PowerCabinetBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        if (level.isClientSide || kind == Kind.GATEWAY || state.getValue(HALF) != DoubleBlockHalf.LOWER) return null;
        return (l, p, s, be) -> { if (be instanceof PowerCabinetBlockEntity c) c.tick(); };
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        String k = "tooltip.mekanismdieselgenerators.cabinet." + kind.name().toLowerCase(java.util.Locale.ROOT);
        int lines = switch (kind) { case FEEDER -> 3; case INCOMER, TIE -> 2; case GATEWAY -> 1; };
        for (int i = 1; i <= lines; i++)
            tip.add(Component.translatable(k + "." + i).withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
