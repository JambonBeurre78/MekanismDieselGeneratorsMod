package com.jambonbeurre78.mdg.pipe;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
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
 * The mod's fluid pipes (iron, copper, steel: GregTech-style, more throughput for the better metal): joins its neighbours on 6 sides (another pipe, or any block that takes or gives fluid on that
 * face: our ports, tanks, other mods' machines). A network of pipes moves fluid at once from the blocks it pulls from
 * to the blocks it feeds (FluidPipeNetwork); it holds no fluid itself. Fluid comes from blocks that push it: outlet
 * ports (they only give fluid) and the outlet of a pump; a pump's inlet draws through the pipes from the tanks they
 * reach. Wrench on a side: open / closed. Steel pipes take glass (a glass block or pane used on the pipe): a straight
 * pipe becomes a glass section (steel flanges and frame, clear sleeve) showing the fluid moving through it, like Create's
 * glass pipe (wrench + sneak takes the glass out).
 * <p>
 * Its sides are in its block entity (Conn, ConnectedBlockEntity), not in its block state (glass and waterlogged only).
 */
public class FluidPipeBlock extends Block implements SimpleWaterloggedBlock, EntityBlock, ConnectedBlock {
    public static final MapCodec<FluidPipeBlock> CODEC = simpleCodec(p -> new FluidPipeBlock(p, 1.0f, 8));
    /** Share of [fluidPipe] mbPerTick this material carries (a network moves what its weakest pipe does). */
    public final float rate;
    /** Whether this pipe takes sight glass (the steel ones: their models have the windows). */
    public final boolean windowed;
    /** Pipe thickness in pixels (of 16). */
    public final int px;

    /** What a side does (its ordinal is the Conn value). */
    public enum Side implements StringRepresentable {
        NONE("none"), PIPE("pipe"), PORT("port");
        private final String name;
        Side(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }
        public static Side of(int v) { return v == Conn.LINK ? PIPE : v == Conn.PORT ? PORT : NONE; }
    }

    public enum Core implements StringRepresentable {
        NODE("node"), X("x"), Y("y"), Z("z");
        private final String name;
        Core(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }
    }

    public static final BooleanProperty GLASS = BooleanProperty.create("glass");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    /** Pipe thickness (px) and its shapes. */
    private final VoxelShape centre;
    private final Map<Direction, VoxelShape> arm = new EnumMap<>(Direction.class);
    /** Shape by connections (12 bits), made when first asked. */
    private final VoxelShape[] shapes = new VoxelShape[Conn.MASK + 1];

    public FluidPipeBlock(Properties props, float rate, int px) {
        this(props, rate, px, false);
    }

    public FluidPipeBlock(Properties props, float rate, int px, boolean windowed) {
        super(props);
        this.rate = rate;
        this.windowed = windowed;
        this.px = px;
        double lo = (16 - px) / 2.0, hi = lo + px;
        centre = Block.box(lo, lo, lo, hi, hi, hi);
        arm.put(Direction.NORTH, Block.box(lo, lo, 0, hi, hi, lo));
        arm.put(Direction.SOUTH, Block.box(lo, lo, hi, hi, hi, 16));
        arm.put(Direction.WEST, Block.box(0, lo, lo, lo, hi, hi));
        arm.put(Direction.EAST, Block.box(hi, lo, lo, 16, hi, hi));
        arm.put(Direction.DOWN, Block.box(lo, 0, lo, hi, lo, hi));
        arm.put(Direction.UP, Block.box(lo, hi, lo, hi, 16, hi));
        registerDefaultState(stateDefinition.any().setValue(GLASS, false).setValue(WATERLOGGED, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(GLASS, WATERLOGGED);
    }

    /** What the pipe at pos does on side d (its block entity's connections). */
    public static Side side(BlockGetter level, BlockPos pos, Direction d) { return Side.of(Conn.side(level, pos, d)); }

    /** What the pipe with connections c does on side d. */
    public static Side side(int c, Direction d) { return Side.of(Conn.get(c, d)); }

    /** What this pipe does on side d, from its neighbour and the side's wrench setting. */
    @Override
    public int sideFor(BlockGetter level, BlockPos pos, Direction d) {
        FluidPipeBlockEntity.Mode mode = level.getBlockEntity(pos) instanceof FluidPipeBlockEntity be ? be.mode(d) : FluidPipeBlockEntity.Mode.AUTO;
        if (mode == FluidPipeBlockEntity.Mode.OFF) return Conn.NONE;
        BlockPos n = pos.relative(d);
        BlockState ns = level.getBlockState(n);
        if (ns.getBlock() instanceof FluidPipeBlock) {
            boolean back = !(level.getBlockEntity(n) instanceof FluidPipeBlockEntity nb) || nb.mode(d.getOpposite()) != FluidPipeBlockEntity.Mode.OFF;
            return back ? Conn.LINK : Conn.NONE;
        }
        if (level instanceof Level lvl && lvl.isLoaded(n)
                && lvl.getCapability(Capabilities.FluidHandler.BLOCK, n, ns, null, d.getOpposite()) != null) {
            return Conn.PORT;
        }
        return Conn.NONE;
    }

    @Override
    public void connChanged(Level level, BlockPos pos) { FluidPipeNetwork.invalidate(level); }

    /** Takes the sides of what is round the pipe at pos (its block entity), as a placed pipe does. */
    public static void reshapeAt(LevelAccessor level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof FluidPipeBlock fp) fp.reshape(level, pos);
    }

    public static Core core(int c) { return Core.values()[Conn.core(c, false)]; }

    public static Core core(BlockGetter level, BlockPos pos) { return core(Conn.of(level, pos)); }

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
        if (!old.is(this)) FluidPipeNetwork.invalidate(level);
    }

    /** A machine formed or broken next to the pipe changes no block state on our side: look again. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (!level.isClientSide) reshape(level, pos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        int c = Conn.of(level, pos);
        VoxelShape sh = shapes[c];
        if (sh == null) {
            sh = centre;
            for (Direction d : Direction.values()) if (Conn.has(c, d)) sh = Shapes.or(sh, arm.get(d));
            shapes[c] = sh;
        }
        return sh;
    }

    /** Light: as any block that is not a full cube (the shape depends on the block entity, not read here). */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.getValue(WATERLOGGED);
    }

    /** The side of the pipe a click at hit points to (the arm or face clicked; the centre: the face clicked). */
    public static Direction clickedSide(BlockPos pos, Vec3 hit, Direction face) {
        Vec3 r = hit.subtract(Vec3.atCenterOf(pos));
        double ax = Math.abs(r.x), ay = Math.abs(r.y), az = Math.abs(r.z);
        double m = Math.max(ax, Math.max(ay, az));
        if (m < 0.19) return face;
        if (m == ax) return r.x > 0 ? Direction.EAST : Direction.WEST;
        if (m == ay) return r.y > 0 ? Direction.UP : Direction.DOWN;
        return r.z > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Wrench on a side: open <-> closed. */
    public static void wrench(Level level, BlockPos pos, BlockState state, BlockHitResult hit, Player player) {
        if (!(level.getBlockEntity(pos) instanceof FluidPipeBlockEntity be) || !(state.getBlock() instanceof FluidPipeBlock self)) return;
        if (player.isShiftKeyDown()) {
            if (state.getValue(GLASS)) {
                ItemStack glass = be.takeGlass();
                level.setBlock(pos, state.setValue(GLASS, false), Block.UPDATE_ALL);
                if (!player.getInventory().add(glass)) player.drop(glass, false);
            }
            return;
        }
        Direction d = clickedSide(pos, hit.getLocation(), hit.getDirection());
        FluidPipeBlockEntity.Mode m = be.cycle(d);
        self.reshape(level, pos);
        reshapeAt(level, pos.relative(d));
        FluidPipeNetwork.invalidate(level);
        player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.pipe." + m.name().toLowerCase(),
                Component.translatable("direction.mekanismdieselgenerators." + d.getName())), true);
    }

    /** Whether the glass shows on this state with these connections: glass on a straight run (a corner or a tee with
     *  old-world glass stays steel). */
    public static boolean glassRun(BlockState s, int conn) { return s.getValue(GLASS) && core(conn) != Core.NODE; }

    public static boolean glassRun(BlockGetter level, BlockPos pos, BlockState s) { return glassRun(s, Conn.of(level, pos)); }

    /** Glass (a glass block or pane) on a straight steel pipe: a glass section. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (windowed && !state.getValue(GLASS) && core(level, pos) != Core.NODE && (stack.is(Tags.Items.GLASS_BLOCKS) || stack.is(Tags.Items.GLASS_PANES))
                && level.getBlockEntity(pos) instanceof FluidPipeBlockEntity be) {
            if (!level.isClientSide) {
                be.setGlass(stack.copyWithCount(1));
                level.setBlock(pos, state.setValue(GLASS, true), Block.UPDATE_ALL);
                FluidPipeNetwork.refreshWindows(level, pos);
                if (!player.getAbilities().instabuild) stack.shrink(1);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** Breaking a pipe gives its glass back. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!newState.is(this) && !level.isClientSide && level.getBlockEntity(pos) instanceof FluidPipeBlockEntity be) be.dropGlass();
        super.onRemove(state, level, pos, newState, moved);
        if (!newState.is(this)) FluidPipeNetwork.invalidate(level);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) player.displayClientMessage(FluidPipeNetwork.status(level, pos), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FluidPipeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (l, p, s, be) -> {
            if (be instanceof FluidPipeBlockEntity pipe) {
                pipe.tickConn();
                FluidPipeNetwork.tick(l, p, pipe);
            }
        };
    }
}
