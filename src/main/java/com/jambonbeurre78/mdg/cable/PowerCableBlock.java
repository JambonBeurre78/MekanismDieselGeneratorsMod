package com.jambonbeurre78.mdg.cable;

import com.jambonbeurre78.mdg.pipe.FluidPipeBlock;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import com.jambonbeurre78.mdg.conn.Conn;
import com.jambonbeurre78.mdg.conn.ConnectedBlock;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/**
 * The mod's power cables, GregTech style (tin, copper, gold, aluminium, platinum = LV, MV, HV, EV, IV; 1x to 16x
 * thick): join their neighbours on 6 sides (another cable, or any block with an energy handler on that face, FE or a
 * GregTech EU container). A network of cables moves FE at once, without loss, from what pushes into it (engines,
 * generators) or gives it (batteries' output faces) to everything else it touches (PowerCableNetwork), up to its
 * strongest cable's capacity = voltage x amps (EU/t) x 4 FE per EU; it holds one tick of that capacity. A thinner
 * cable only limits what goes through it (the blocks behind it). Wrench on a
 * side: open / closed. Waterloggable. Its sides are in its block entity (Conn, ConnectedBlockEntity), not in its block state.
 */
public class PowerCableBlock extends Block implements EntityBlock, SimpleWaterloggedBlock, ConnectedBlock {
    public static final MapCodec<PowerCableBlock> CODEC = simpleCodec(p -> new PowerCableBlock(p, 32, 1, 4));
    /** GregTech's FE per EU (its euToFeRatio default, as compat/gt/GtEnergy). */
    public static final int FE_PER_EU = 4;
    /** Tier voltage (EU per amp) and amps of this cable. */
    public final int voltage, amps;

    /** What a side does (its ordinal is the Conn value). */
    public enum Side implements StringRepresentable {
        NONE("none"), CABLE("cable"), PORT("port");
        private final String name;
        Side(String name) { this.name = name; }
        @Override public String getSerializedName() { return name; }
        public static Side of(int v) { return v == Conn.LINK ? CABLE : v == Conn.PORT ? PORT : NONE; }
    }

    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private final VoxelShape centre;
    private final Map<Direction, VoxelShape> arm = new EnumMap<>(Direction.class);
    /** Shape by connections (12 bits), made when first asked. */
    private final VoxelShape[] shapes = new VoxelShape[Conn.MASK + 1];

    public PowerCableBlock(Properties props, int voltage, int amps, int px) {
        super(props);
        this.voltage = voltage;
        this.amps = amps;
        double lo = (16 - px) / 2.0, hi = lo + px;
        centre = Block.box(lo, lo, lo, hi, hi, hi);
        arm.put(Direction.NORTH, Block.box(lo, lo, 0, hi, hi, lo));
        arm.put(Direction.SOUTH, Block.box(lo, lo, hi, hi, hi, 16));
        arm.put(Direction.WEST, Block.box(0, lo, lo, lo, hi, hi));
        arm.put(Direction.EAST, Block.box(hi, lo, lo, 16, hi, hi));
        arm.put(Direction.DOWN, Block.box(lo, 0, lo, hi, lo, hi));
        arm.put(Direction.UP, Block.box(lo, hi, lo, hi, 16, hi));
        registerDefaultState(stateDefinition.any().setValue(WATERLOGGED, false));
    }

    /** EU per tick this cable carries (voltage x amps). */
    public long euPerTick() { return (long) voltage * amps; }

    /** FE per tick this cable carries. */
    public int fePerTick() { return (int) Math.min(Integer.MAX_VALUE, euPerTick() * FE_PER_EU); }

    /** GregTech tier name of the voltage (LV .. IV). */
    public String tier() {
        return switch (voltage) {
            case 8 -> "ULV";
            case 32 -> "LV";
            case 128 -> "MV";
            case 512 -> "HV";
            case 2048 -> "EV";
            case 8192 -> "IV";
            default -> voltage + " V";
        };
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(WATERLOGGED);
    }

    /** Whether the block at n (loaded) takes or gives energy on its face toward us. */
    static boolean powered(Level level, BlockPos n, Direction towardUs) {
        if (!level.hasChunkAt(n) || level.getBlockState(n).getBlock() instanceof PowerCableBlock) return false;
        return com.jambonbeurre78.mdg.compat.gt.GtEnergy.anyTarget(level, n, towardUs);
    }

    /** What the cable at pos does on side d (its block entity's connections). */
    public static Side side(BlockGetter level, BlockPos pos, Direction d) { return Side.of(Conn.side(level, pos, d)); }

    /** What this cable does on side d, from its neighbour and the side's wrench setting. */
    @Override
    public int sideFor(BlockGetter level, BlockPos pos, Direction d) {
        if (level.getBlockEntity(pos) instanceof PowerCableBlockEntity be && be.closed(d)) return Conn.NONE;
        BlockPos n = pos.relative(d);
        if (level.getBlockState(n).getBlock() instanceof PowerCableBlock) {
            boolean back = !(level.getBlockEntity(n) instanceof PowerCableBlockEntity nb) || !nb.closed(d.getOpposite());
            return back ? Conn.LINK : Conn.NONE;
        }
        return level instanceof Level lvl && powered(lvl, n, d.getOpposite()) ? Conn.PORT : Conn.NONE;
    }

    @Override
    public void connChanged(Level level, BlockPos pos) { PowerCableNetwork.invalidate(level); }

    /** Straight run or dead end: along its axis (a lone piece lies north - south); bends and junctions: a node. */
    public static FluidPipeBlock.Core core(int c) { return FluidPipeBlock.Core.values()[Conn.core(c, true)]; }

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
        if (!old.is(this)) PowerCableNetwork.invalidate(level);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (!newState.is(this)) PowerCableNetwork.invalidate(level);
    }

    /** A machine formed or broken next to the cable changes no block state on our side: look again. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (!level.isClientSide) reshape(level, pos);
    }

    /** Takes the sides of what is round the cable at pos (its block entity), as a placed cable does. */
    public static void reshapeAt(LevelAccessor level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof PowerCableBlock c) c.reshape(level, pos);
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

    /** Wrench on a side: open <-> closed. */
    public static void wrench(Level level, BlockPos pos, BlockState state, BlockHitResult hit, Player player) {
        if (!(level.getBlockEntity(pos) instanceof PowerCableBlockEntity be) || !(state.getBlock() instanceof PowerCableBlock self)) return;
        Direction d = FluidPipeBlock.clickedSide(pos, hit.getLocation(), hit.getDirection());
        boolean closed = be.toggle(d);
        self.reshape(level, pos);
        reshapeAt(level, pos.relative(d));
        PowerCableNetwork.invalidate(level);
        player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.pipe." + (closed ? "off" : "auto"),
                Component.translatable("direction.mekanismdieselgenerators." + d.getName())), true);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) player.displayClientMessage(PowerCableNetwork.status(level, pos), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PowerCableBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return (l, p, s, be) -> { if (be instanceof PowerCableBlockEntity cable) cable.serverTick(); };
    }
}
