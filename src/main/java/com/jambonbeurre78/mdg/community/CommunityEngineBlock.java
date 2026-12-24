package com.jambonbeurre78.mdg.community;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModDataComponents;
import com.jambonbeurre78.mdg.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;

/**
 * Every block of a community engine (data pack, {@link EngineDef}): placed at once from its item, which carries the
 * engine id, it fills the engine's box (property CELL = index of the cell, x first). Cell 0 is the engine controller
 * ({@link CommunityEngineBlockEntity}, which draws the model); the others point to it. Breaking any cell takes the
 * whole engine down and gives the item back.
 */
public class CommunityEngineBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, EngineDef.MAX_CELLS - 1);

    public CommunityEngineBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CELL, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, CELL); }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(CELL) == 0 ? new CommunityEngineBlockEntity(pos, state) : new CommunityPartBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <E extends BlockEntity> BlockEntityTicker<E> getTicker(Level level, BlockState state, BlockEntityType<E> t) {
        if (t != ModBlockEntities.COMMUNITY_ENGINE.get()) return null;
        return level.isClientSide ? (l, p, s, be) -> ((CommunityEngineBlockEntity) be).clientTick()
                : (l, p, s, be) -> ((CommunityEngineBlockEntity) be).serverTick();
    }

    // ------------------------------------------------------------------ geometry
    /** Main cell (local 0, 0, 0) of the engine a block belongs to. */
    @Nullable
    public static BlockPos mainPos(BlockGetter level, BlockState state, BlockPos pos) {
        if (state.getValue(CELL) == 0) return pos;
        return level.getBlockEntity(pos) instanceof CommunityPartBlockEntity p ? p.main() : null;
    }

    /** The engine of any of its blocks (null if its main block is not loaded or not there). */
    @Nullable
    public static CommunityEngineBlockEntity engine(Level level, BlockState state, BlockPos pos) {
        BlockPos m = mainPos(level, state, pos);
        if (m == null || !level.hasChunkAt(m)) return null;
        return level.getBlockEntity(m) instanceof CommunityEngineBlockEntity be ? be : null;
    }

    /** Local cell of a world position, for an engine whose main block is at main. */
    public static BlockPos toLocal(BlockPos main, Direction facing, BlockPos pos) {
        Rotation back = switch (Multiblock.rotation(facing)) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> Multiblock.rotation(facing);
        };
        return pos.subtract(main).rotate(back);
    }

    @Nullable
    private static EngineDef defOf(Level level, ItemStack stack) {
        return EngineDefs.get(level, stack.get(ModDataComponents.ENGINE.get()));
    }

    // ------------------------------------------------------------------ placing and breaking
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        EngineDef def = defOf(level, ctx.getItemInHand());
        if (def == null) {
            if (ctx.getPlayer() != null && !level.isClientSide)
                ctx.getPlayer().displayClientMessage(Component.translatable("block.mekanismdieselgenerators.community_engine.unknown",
                        String.valueOf(ctx.getItemInHand().get(ModDataComponents.ENGINE.get()))), true);
            return null;
        }
        // the front (z = 0) faces the player, the clicked block is the middle of the front row
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        BlockPos main = ctx.getClickedPos().subtract(def.anchor().rotate(Multiblock.rotation(facing)));
        for (int i = 0; i < def.cells(); i++) {
            BlockPos p = Multiblock.toWorld(main, facing, def.local(i));
            if (!level.getBlockState(p).canBeReplaced(ctx) || !level.getWorldBorder().isWithinBounds(p) || level.isOutsideBuildHeight(p)) {
                if (ctx.getPlayer() != null && !level.isClientSide)
                    ctx.getPlayer().displayClientMessage(Component.translatable("message.mekanismdieselgenerators.fuel_machine.no_room"), true);
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, facing).setValue(CELL, def.index(def.anchor()));
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        EngineDef def = defOf(level, stack);
        if (def == null) return;
        place(level, pos, state.getValue(FACING), def, state.getValue(CELL));
    }

    /** Fills the engine's box around a placed cell (also /mdg spawn and the game tests, with placed = -1: nothing yet). */
    public static void place(Level level, BlockPos at, Direction facing, EngineDef def, int placed) {
        BlockState base = ModBlocksHolder.block().defaultBlockState().setValue(FACING, facing);
        BlockPos main = placed < 0 ? at : at.subtract(def.local(placed).rotate(Multiblock.rotation(facing)));
        for (int i = 0; i < def.cells(); i++) {
            if (i == placed) continue;
            level.setBlock(Multiblock.toWorld(main, facing, def.local(i)), base.setValue(CELL, i), Block.UPDATE_ALL);
        }
        for (int i = 1; i < def.cells(); i++) {
            if (level.getBlockEntity(Multiblock.toWorld(main, facing, def.local(i))) instanceof CommunityPartBlockEntity p) p.setMain(main);
        }
        if (level.getBlockEntity(main) instanceof CommunityEngineBlockEntity be) be.setEngine(def.id());
        level.sendBlockUpdated(main, level.getBlockState(main), level.getBlockState(main), Block.UPDATE_ALL);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!newState.is(this) && !level.isClientSide) {
            CommunityEngineBlockEntity be = engine(level, state, pos);
            EngineDef def = be == null ? null : be.def();
            if (be != null && def != null) {
                BlockPos main = be.getBlockPos();
                Direction facing = state.getValue(FACING);
                for (int i = 0; i < def.cells(); i++) {
                    BlockPos p = Multiblock.toWorld(main, facing, def.local(i));
                    if (p.equals(pos)) continue;
                    BlockState s = level.getBlockState(p);
                    if (s.is(this) && s.getValue(CELL) == i && s.getValue(FACING) == facing)
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // the engine comes back whole, whichever block was broken
        if (!level.isClientSide && !player.isCreative() && player.hasCorrectToolForDrops(state, level, pos)) {
            CommunityEngineBlockEntity be = engine(level, state, pos);
            if (be != null && be.engine() != null) Block.popResource(level, pos, CommunityEngineItem.stack(be.engine()));
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        if (level instanceof Level l) {
            CommunityEngineBlockEntity be = engine(l, state, pos);
            if (be != null && be.engine() != null) return CommunityEngineItem.stack(be.engine());
        }
        return new ItemStack(ModItems.COMMUNITY_ENGINE.get());
    }

    // ------------------------------------------------------------------ use
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        GensetControllerBlockEntity be = engine(level, state, pos);
        if (be == null || !be.maintenance().accepts(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            boolean part = be.maintenance().broken() != null && stack.is(be.maintenance().broken().item());
            if (be.service(stack)) {
                if (!player.getAbilities().instabuild) stack.shrink(1);
                level.playSound(null, pos, part ? net.minecraft.sounds.SoundEvents.SMITHING_TABLE_USE : net.minecraft.sounds.SoundEvents.BUCKET_EMPTY,
                        net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
                player.displayClientMessage(Component.translatable(part ? "message.mekanismdieselgenerators.repaired"
                        : "message.mekanismdieselgenerators.oil", String.format(java.util.Locale.ROOT, "%.0f", be.maintenance().oilWithLoop() * 100)), true);
            } else {
                player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.oil_full"), true);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        CommunityEngineBlockEntity be = engine(level, state, pos);
        if (be == null) return InteractionResult.PASS;
        if (!level.isClientSide && player instanceof net.minecraft.server.level.ServerPlayer sp) {
            if (player.isShiftKeyDown()) {
                for (Component line : be.statusLines()) player.sendSystemMessage(line);
            } else if (be.def() != null) {
                sp.openMenu(new net.minecraft.world.SimpleMenuProvider(
                        (id, inv, p) -> new com.jambonbeurre78.mdg.menu.GensetMenu(id, inv, be), be.engineName()),
                        buf -> buf.writeBlockPos(be.getBlockPos()));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // ------------------------------------------------------------------ shape and light
    /** Drawn by the main block's renderer: the blocks themselves have an empty model. */
    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) { return 1.0f; }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }

    @Override
    protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }

    @Override
    protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }

    /** The registered block, for the static helpers. */
    static final class ModBlocksHolder {
        static CommunityEngineBlock block() { return com.jambonbeurre78.mdg.registry.ModBlocks.COMMUNITY_ENGINE.get(); }
    }

    /** Port of a block on a face (null: no port there). */
    @Nullable
    public static com.jambonbeurre78.mdg.genset.MachineData.Port port(CommunityEngineBlockEntity be, BlockPos pos, @Nullable Direction side) {
        EngineDef def = be.def();
        if (def == null || side == null) return null;
        Direction facing = be.getBlockState().getValue(FACING);
        BlockPos local = toLocal(be.getBlockPos(), facing, pos);
        for (var p : def.data().ports) {
            if (p.local().equals(local) && Multiblock.toWorld(facing, p.face()) == side) return p;
        }
        return null;
    }

    public static ResourceLocation idOf(ItemStack stack) { return stack.get(ModDataComponents.ENGINE.get()); }
}
