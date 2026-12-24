package com.jambonbeurre78.mdg.lights;

import com.jambonbeurre78.mdg.api.LightChannels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Industrial lights (neon tube, cage lamp, LED floodlight, bulkhead, area lamp): light 15 when LIT, emissive lens.
 * On redstone (powered = on) or, once given a wireless channel, on that channel (api/LightChannels), which PLCs switch.
 * Right click with an empty hand: next mode (redstone, always on, channel 1..), sneak + right click: previous one.
 * The subclasses give the placement and the shape (drawn lying on the floor, turned like the blockstate turns the model).
 */
public abstract class LightBlock extends Block implements EntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

    protected LightBlock(Properties props) {
        super(props.lightLevel(s -> s.getValue(LIT) ? 15 : 0));
    }

    /** Broken or replaced by another block: its invisible light sources are taken off. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof LightBlockEntity be) be.dropBoost();
        super.onRemove(state, level, pos, newState, moved);
    }

    /** Cells a lit light also lights with an invisible light source (vanilla light block, air only): its reach. */
    public java.util.List<BlockPos> boostCells(BlockState state, BlockPos pos) {
        return java.util.List.of();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(LIT);
    }

    /** The shape in the given state. */
    protected abstract VoxelShape makeShape(BlockState state);

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return shapes.computeIfAbsent(state, this::makeShape);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LightBlockEntity(pos, state);
    }

    @Nullable
    public static LightBlockEntity be(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof LightBlockEntity l ? l : null;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        LightBlockEntity be = be(level, pos);
        if (be != null) be.refresh();
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        LightBlockEntity be = be(level, pos);
        if (be == null) return;
        be.refresh();
        // a direct command lapses with its supervision: look again then
        if (be.command() >= 0 && be.remote.supervised(level)) level.scheduleTick(pos, this, 20);
    }

    /** A PLC or a computer watches this light for the given ticks (its ON command counts meanwhile). */
    public static void supervise(Level level, BlockPos pos, int ticks) {
        LightBlockEntity be = be(level, pos);
        if (be == null) return;
        be.remote.supervise(level, ticks);
        level.scheduleTick(pos, be.getBlockState().getBlock(), ticks + 1);
        be.refresh();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        LightBlockEntity be = be(level, pos);
        if (be == null) return InteractionResult.PASS;
        be.cycleMode(player.isShiftKeyDown() ? -1 : 1);
        level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, 1.6f);
        player.displayClientMessage(describe(level, be), true);
        return InteractionResult.CONSUME;
    }

    public static Component describe(Level level, LightBlockEntity be) {
        if (be.alwaysOn()) return Component.translatable("message.mekanismdieselgenerators.light.always_on");
        if (be.channel() == 0) return Component.translatable("message.mekanismdieselgenerators.light.redstone");
        return Component.translatable("message.mekanismdieselgenerators.light.channel", be.channel(),
                Component.translatable(LightChannels.isOn(level, be.channel()) ? "message.mekanismdieselgenerators.light.on"
                        : "message.mekanismdieselgenerators.light.off"));
    }

    // ------------------------------------------------------------ shapes
    /**
     * A box drawn on the floor (pixels), turned like a blockstate turns a model: x = 0 / 90 / 180 then y = 0..270
     * (vanilla ModelRotation, as the end rod: x 90 brings up to north).
     */
    protected static VoxelShape turned(int xRot, int yRot, double... boxes) {
        VoxelShape s = Shapes.empty();
        for (int i = 0; i + 5 < boxes.length; i += 6) {
            double[] a = {boxes[i] - 8, boxes[i + 1] - 8, boxes[i + 2] - 8}, b = {boxes[i + 3] - 8, boxes[i + 4] - 8, boxes[i + 5] - 8};
            a = rot(a, xRot, yRot);
            b = rot(b, xRot, yRot);
            s = Shapes.or(s, Block.box(Math.min(a[0], b[0]) + 8, Math.min(a[1], b[1]) + 8, Math.min(a[2], b[2]) + 8,
                    Math.max(a[0], b[0]) + 8, Math.max(a[1], b[1]) + 8, Math.max(a[2], b[2]) + 8));
        }
        return s.optimize();
    }

    private static double[] rot(double[] p, int xRot, int yRot) {
        double x = p[0], y = p[1], z = p[2];
        for (int k = 0; k < xRot / 90; k++) {   // up -> north
            double ny = z, nz = -y;
            y = ny;
            z = nz;
        }
        for (int k = 0; k < yRot / 90; k++) {   // north -> east
            double nx = -z, nz = x;
            x = nx;
            z = nz;
        }
        return new double[]{x, y, z};
    }

    /** Blockstate rotation (x, y) that turns a floor model so that its top points to dir. */
    protected static int[] rotationFor(Direction dir) {
        return switch (dir) {
            case UP -> new int[]{0, 0};
            case DOWN -> new int[]{180, 0};
            case NORTH -> new int[]{90, 0};
            case EAST -> new int[]{90, 90};
            case SOUTH -> new int[]{90, 180};
            case WEST -> new int[]{90, 270};
        };
    }
}
