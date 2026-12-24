package com.jambonbeurre78.mdg.exhaust;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Exhaust stack (end of the line). Accepts pipes from below or from the 4 sides.
 * SMOKE: 0 off, 1..6 load from idle (thin light plume) to full load (thick, faster, darker),
 * 7 start / acceleration (black puffs).
 * The genset controller sets SMOKE; particles are client side only.
 */
public class ExhaustStackBlock extends Block implements ExhaustConnectable {
    public static final MapCodec<ExhaustStackBlock> CODEC = simpleCodec(ExhaustStackBlock::new);
    public static final IntegerProperty SMOKE = IntegerProperty.create("smoke", 0, 7);
    public static final int PUFFS = 7;

    /** SMOKE value for a running engine at this load (0..1), or the black puffs when accelerating. */
    public static int smokeFor(boolean running, double load, boolean accelerating) {
        if (!running) return 0;
        return accelerating ? PUFFS : 1 + (int) Math.round(Math.max(0.0, Math.min(1.0, load)) * 5.0);
    }
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN};
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 14, 15);

    public ExhaustStackBlock(Properties props) {
        super(props);
        BlockState def = stateDefinition.any().setValue(SMOKE, 0);
        for (Direction d : SIDES) def = def.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), false);
        registerDefaultState(def);
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        for (Direction d : SIDES) b.add(PipeBlock.PROPERTY_BY_DIRECTION.get(d));
        b.add(SMOKE);
    }

    @Override
    public boolean connectsExhaust(BlockGetter level, BlockPos pos, BlockState state, Direction side) {
        return side != Direction.UP;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState s = defaultBlockState();
        for (Direction d : SIDES) {
            s = s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),
                    ExhaustConnectable.canConnect(ctx.getLevel(), ctx.getClickedPos(), d));
        }
        return s;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (dir == Direction.UP) return state;
        BooleanProperty p = PipeBlock.PROPERTY_BY_DIRECTION.get(dir);
        return state.setValue(p, ExhaustConnectable.canConnect(level, pos, dir));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource r) {
        int smoke = state.getValue(SMOKE);
        if (smoke == 0) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 1.0, z = pos.getZ() + 0.5;
        if (smoke == PUFFS) {
            for (int i = 0; i < 6; i++) {
                level.addParticle(ParticleTypes.LARGE_SMOKE, x, y, z, (r.nextDouble() - 0.5) * 0.02,
                        0.18 + r.nextDouble() * 0.03, (r.nextDouble() - 0.5) * 0.02);
            }
            return;
        }
        double load = (smoke - 1) / 5.0;
        if (smoke == 1 && r.nextFloat() < 0.4f) return;   // idle: thin, intermittent
        for (int i = 0; i < smoke; i++) {
            double vx = (r.nextDouble() - 0.5) * 0.02, vz = (r.nextDouble() - 0.5) * 0.02;
            double vy = 0.05 + 0.08 * load + r.nextDouble() * 0.03;
            // the heavier the load, the more dark soot in the plume
            if (r.nextDouble() < 0.7 * load * load) {
                level.addParticle(ParticleTypes.LARGE_SMOKE, x, y, z, vx, vy * 1.4, vz);
            } else {
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y, z, vx, vy * 0.6, vz);
            }
        }
    }
}
