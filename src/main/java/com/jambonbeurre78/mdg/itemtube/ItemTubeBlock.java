package com.jambonbeurre78.mdg.itemtube;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.Tags;

import com.jambonbeurre78.mdg.conn.Conn;
import com.jambonbeurre78.mdg.conn.ConnectedBlock;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/**
 * The mod's item tube: a round steel tube (8 px) that joins its neighbours on 6 sides (another tube, an inline device, or
 * any block with an item handler on that face). A side is normal (items are delivered into the inventory there), pull
 * (items are taken out of it) or off: wrench on a side. Glass (a glass block or pane used on the tube) gives it a window
 * through which the items travelling can be seen; wrench + sneak takes the glass out. The logic is in ItemTubeNetwork /
 * ItemTubeBlockEntity. Its sides are in its block entity (Conn, ConnectedBlockEntity), not in its block state.
 */
public class ItemTubeBlock extends Block implements SimpleWaterloggedBlock, EntityBlock, ItemTubeNode, ConnectedBlock {
    public static final MapCodec<ItemTubeBlock> CODEC = simpleCodec(ItemTubeBlock::new);

    /** What a side does (its ordinal is the Conn value). */
    public enum Side implements StringRepresentable {
        NONE("none"), TUBE("tube"), PORT("port"), PULL("pull");
        private final String name;
        Side(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }
        public static Side of(int v) { return values()[v & 3]; }
    }

    public enum Core implements StringRepresentable {
        NODE("node"), X("x"), Y("y"), Z("z");
        private final String name;
        Core(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }
    }

    public static final BooleanProperty GLASS = BooleanProperty.create("glass");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final double LO = 4, HI = 12;
    private static final VoxelShape CENTRE = Block.box(LO, LO, LO, HI, HI, HI);
    private static final Map<Direction, VoxelShape> ARM = new EnumMap<>(Direction.class);
    private static final Map<Direction, VoxelShape> COLLAR = new EnumMap<>(Direction.class);
    static {
        ARM.put(Direction.NORTH, Block.box(LO, LO, 0, HI, HI, LO));
        ARM.put(Direction.SOUTH, Block.box(LO, LO, HI, HI, HI, 16));
        ARM.put(Direction.WEST, Block.box(0, LO, LO, LO, HI, HI));
        ARM.put(Direction.EAST, Block.box(HI, LO, LO, 16, HI, HI));
        ARM.put(Direction.DOWN, Block.box(LO, 0, LO, HI, LO, HI));
        ARM.put(Direction.UP, Block.box(LO, HI, LO, HI, 16, HI));
        COLLAR.put(Direction.NORTH, Block.box(2, 2, 0, 14, 14, 3));
        COLLAR.put(Direction.SOUTH, Block.box(2, 2, 13, 14, 14, 16));
        COLLAR.put(Direction.WEST, Block.box(0, 2, 2, 3, 14, 14));
        COLLAR.put(Direction.EAST, Block.box(13, 2, 2, 16, 14, 14));
        COLLAR.put(Direction.DOWN, Block.box(2, 0, 2, 14, 3, 14));
        COLLAR.put(Direction.UP, Block.box(2, 13, 2, 14, 16, 14));
    }
    /** Shape by connections (12 bits), made when first asked. */
    private static final VoxelShape[] SHAPES = new VoxelShape[Conn.MASK + 1];

    public ItemTubeBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(GLASS, false).setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(GLASS, WATERLOGGED);
    }

    @Override
    public boolean connectsTube(BlockState state, Direction side) { return true; }

    /** What the tube at pos does on side d (its block entity's connections). */
    public static Side side(BlockGetter level, BlockPos pos, Direction d) { return Side.of(Conn.side(level, pos, d)); }

    /** What a tube with connections c does on side d. */
    public static Side side(int c, Direction d) { return Side.of(Conn.get(c, d)); }

    /** What this tube does on side d, from its neighbour and the side's wrench setting. */
    @Override
    public int sideFor(BlockGetter level, BlockPos pos, Direction d) {
        ItemTubeBlockEntity.Mode mode = level.getBlockEntity(pos) instanceof ItemTubeBlockEntity be ? be.mode(d) : ItemTubeBlockEntity.Mode.NORMAL;
        if (mode == ItemTubeBlockEntity.Mode.OFF) return Conn.NONE;
        BlockPos n = pos.relative(d);
        BlockState ns = level.getBlockState(n);
        if (ns.getBlock() instanceof ItemTubeNode node) {
            if (!node.connectsTube(ns, d.getOpposite())) return Conn.NONE;
            boolean back = !(level.getBlockEntity(n) instanceof ItemTubeBlockEntity nb) || nb.mode(d.getOpposite()) != ItemTubeBlockEntity.Mode.OFF;
            return back ? Conn.LINK : Conn.NONE;
        }
        if (level instanceof Level lvl && lvl.isLoaded(n)
                && lvl.getCapability(Capabilities.ItemHandler.BLOCK, n, ns, null, d.getOpposite()) != null) {
            return mode == ItemTubeBlockEntity.Mode.PULL ? Conn.PULL : Conn.PORT;
        }
        return Conn.NONE;
    }

    @Override
    public void connChanged(Level level, BlockPos pos) { ItemTubeNetwork.invalidate(level); }

    /** Takes the sides of what is round the tube at pos (its block entity), as a placed tube does. */
    public static void reshapeAt(LevelAccessor level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof ItemTubeBlock t) t.reshape(level, pos);
    }

    public static Core core(int c) { return Core.values()[Conn.core(c, false)]; }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        boolean water = ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER;
        return defaultBlockState().setValue(WATERLOGGED, water);
    }

    /** Placed by a player: its sides at once. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide) reshape(level, pos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        reshapeSide(level, pos, dir);
        return state;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this)) ItemTubeNetwork.invalidate(level);
    }

    /** Breaking a tube drops what it carries, and its glass. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!newState.is(this)) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof ItemTubeBlockEntity be) be.dropContents();
            ItemTubeNetwork.invalidate(level);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    /** A machine formed or broken next to the tube changes no block state on our side: look again. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (!level.isClientSide) reshape(level, pos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int c = Conn.of(level, pos);
        VoxelShape sh = SHAPES[c];
        if (sh == null) {
            sh = CENTRE;
            for (Direction d : Direction.values()) {
                int side = Conn.get(c, d);
                if (side != Conn.NONE) sh = Shapes.or(sh, ARM.get(d));
                if (side == Conn.PULL) sh = Shapes.or(sh, COLLAR.get(d));
            }
            SHAPES[c] = sh;
        }
        return sh;
    }

    /** Light: as any block that is not a full cube (the shape depends on the block entity, not read here). */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.getValue(WATERLOGGED);
    }

    /** The side of the tube a click at hit points to (the arm or face clicked; the centre: the face clicked). */
    public static Direction clickedSide(BlockPos pos, Vec3 hit, Direction face) {
        Vec3 r = hit.subtract(Vec3.atCenterOf(pos));
        double ax = Math.abs(r.x), ay = Math.abs(r.y), az = Math.abs(r.z);
        double m = Math.max(ax, Math.max(ay, az));
        if (m < 0.19) return face;
        if (m == ax) return r.x > 0 ? Direction.EAST : Direction.WEST;
        if (m == ay) return r.y > 0 ? Direction.UP : Direction.DOWN;
        return r.z > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Wrench on a side: normal -> pull -> off. Sneaking: the glass comes out (and goes back to the player). */
    public static void wrench(Level level, BlockPos pos, BlockState state, BlockHitResult hit, Player player) {
        if (!(level.getBlockEntity(pos) instanceof ItemTubeBlockEntity be) || !(state.getBlock() instanceof ItemTubeBlock self)) return;
        if (player.isShiftKeyDown()) {
            if (state.getValue(GLASS)) {
                ItemStack glass = be.takeGlass();
                level.setBlock(pos, state.setValue(GLASS, false), Block.UPDATE_ALL);
                if (!player.getInventory().add(glass)) player.drop(glass, false);
            }
            return;
        }
        Direction d = clickedSide(pos, hit.getLocation(), hit.getDirection());
        ItemTubeBlockEntity.Mode m = be.cycle(d);
        self.reshape(level, pos);
        reshapeAt(level, pos.relative(d));
        ItemTubeNetwork.invalidate(level);
        player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.item_tube." + m.name().toLowerCase(),
                Component.translatable("direction.mekanismdieselgenerators." + d.getName())), true);
    }

    /** Whether the glass shows: glass on a straight tube with no pull side on its axis (as the model does). */
    public static boolean glassRun(BlockState s, int conn) {
        Core core = core(conn);
        if (!s.getValue(GLASS) || core == Core.NODE) return false;
        Direction.Axis a = core == Core.X ? Direction.Axis.X : core == Core.Y ? Direction.Axis.Y : Direction.Axis.Z;
        return Conn.get(conn, Direction.fromAxisAndDirection(a, Direction.AxisDirection.POSITIVE)) != Conn.PULL
                && Conn.get(conn, Direction.fromAxisAndDirection(a, Direction.AxisDirection.NEGATIVE)) != Conn.PULL;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!state.getValue(GLASS) && core(Conn.of(level, pos)) != Core.NODE && (stack.is(Tags.Items.GLASS_BLOCKS) || stack.is(Tags.Items.GLASS_PANES))
                && level.getBlockEntity(pos) instanceof ItemTubeBlockEntity be) {
            if (!level.isClientSide) {
                be.setGlass(stack.copyWithCount(1));
                level.setBlock(pos, state.setValue(GLASS, true), Block.UPDATE_ALL);
                if (!player.getAbilities().instabuild) stack.shrink(1);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) player.displayClientMessage(ItemTubeNetwork.status(level, pos), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ItemTubeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (l, p, s, be) -> { if (be instanceof ItemTubeBlockEntity t) t.serverTick(); };
    }
}
