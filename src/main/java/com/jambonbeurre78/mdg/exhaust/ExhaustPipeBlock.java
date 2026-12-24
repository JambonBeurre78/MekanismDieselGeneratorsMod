package com.jambonbeurre78.mdg.exhaust;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * Exhaust pipe, auto-connects on 6 sides (multipart model: *_core + *_<side>).
 * Used for both "exhaust_pipe" and "exhaust_pipe_insulated".
 */
public class ExhaustPipeBlock extends Block implements ExhaustConnectable, SimpleWaterloggedBlock {
    public static final MapCodec<ExhaustPipeBlock> CODEC = simpleCodec(ExhaustPipeBlock::new);
    public static final Map<Direction, BooleanProperty> PROPS = PipeBlock.PROPERTY_BY_DIRECTION;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private static final VoxelShape CORE = Block.box(3, 3, 3, 13, 13, 13);
    private static final Map<Direction, VoxelShape> ARM = new EnumMap<>(Direction.class);
    static {
        ARM.put(Direction.NORTH, Block.box(2, 2, 0, 14, 14, 3));
        ARM.put(Direction.SOUTH, Block.box(2, 2, 13, 14, 14, 16));
        ARM.put(Direction.WEST, Block.box(0, 2, 2, 3, 14, 14));
        ARM.put(Direction.EAST, Block.box(13, 2, 2, 16, 14, 14));
        ARM.put(Direction.DOWN, Block.box(2, 0, 2, 14, 3, 14));
        ARM.put(Direction.UP, Block.box(2, 13, 2, 14, 16, 14));
    }
    private final Map<BlockState, VoxelShape> shapeCache = new java.util.concurrent.ConcurrentHashMap<>();   // (block state caches are built in parallel)

    public ExhaustPipeBlock(Properties props) {
        super(props);
        BlockState def = stateDefinition.any().setValue(WATERLOGGED, false);
        for (BooleanProperty p : PROPS.values()) def = def.setValue(p, false);
        registerDefaultState(def);
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        PROPS.values().forEach(b::add);
        b.add(WATERLOGGED);
    }

    @Override
    public boolean connectsExhaust(BlockGetter level, BlockPos pos, BlockState state, Direction side) {
        return true;
    }

    private BlockState withConnections(BlockGetter level, BlockPos pos, BlockState state) {
        for (Direction d : Direction.values()) {
            state = state.setValue(PROPS.get(d), ExhaustConnectable.canConnect(level, pos, d));
        }
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        boolean water = ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER;
        return withConnections(ctx.getLevel(), ctx.getClickedPos(), defaultBlockState()).setValue(WATERLOGGED, water);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return state.setValue(PROPS.get(dir), ExhaustConnectable.canConnect(level, pos, dir));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapeCache.computeIfAbsent(state, s -> {
            VoxelShape sh = CORE;
            for (Direction d : Direction.values()) if (s.getValue(PROPS.get(d))) sh = Shapes.or(sh, ARM.get(d));
            return sh;
        });
    }

    /** Number of connected sides, used by the network to find dead ends (leaks) and bends. */
    public static int connections(BlockState s) {
        int n = 0;
        for (BooleanProperty p : PROPS.values()) if (s.getValue(p)) n++;
        return n;
    }

    public static boolean isStraight(BlockState s) {
        for (Direction.Axis a : Direction.Axis.values()) {
            Direction pos = Direction.fromAxisAndDirection(a, Direction.AxisDirection.POSITIVE);
            if (connections(s) == 2 && s.getValue(PROPS.get(pos)) && s.getValue(PROPS.get(pos.getOpposite()))) return true;
        }
        return false;
    }
}
