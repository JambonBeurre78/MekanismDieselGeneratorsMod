package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * The insulator of an HV line, the only functional block of a pylon (the rest is plain blocks): a pin insulator on a
 * crossarm, a hanging string (top, middle, bottom), the earth wire peak, the bushings of a transformer. Pin, bottom of a
 * string, earth and top bushing are connectors: an HV wire is strung between two of them (HvWireItem) and carries HtFE
 * (HvLines). It has no block entity, no ticker and no energy capability: FE can never enter an HV line directly.
 */
public class HvConnectorBlock extends Block {
    public enum Kind implements StringRepresentable {
        PIN(14.5, 5, 15), HANG_TOP(0, 5, 16), HANG_MID(0, 5, 16), HANG_BOT(3.5, 5, 16), EARTH(12.0, 5, 14),
        BUSHING_BASE(0, 3, 16), BUSHING_MID(0, 3, 16), BUSHING_TOP(14.0, 3, 16), BUSHING_LV(0, 3, 14);

        /** Height of the conductor above the floor of the block (px of 16), 0 = not a connector. */
        public final double attach;
        final VoxelShape shape;

        Kind(double attach, int inset, int height) {
            this.attach = attach;
            this.shape = Block.box(inset, 0, inset, 16 - inset, height, 16 - inset);
        }

        public boolean linkable() { return attach > 0; }

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    public static final EnumProperty<net.minecraft.core.Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;

    public HvConnectorBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(KIND, Kind.PIN).setValue(AXIS, net.minecraft.core.Direction.Axis.Z));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(KIND, AXIS);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Kind k = ctx.getItemInHand().getItem() instanceof HvConnectorItem i ? i.kind : Kind.PIN;
        return defaultBlockState().setValue(KIND, k).setValue(AXIS, ctx.getHorizontalDirection().getAxis());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(KIND).shape;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        if (rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90)
            return state.setValue(AXIS, state.getValue(AXIS) == net.minecraft.core.Direction.Axis.X
                    ? net.minecraft.core.Direction.Axis.Z : net.minecraft.core.Direction.Axis.X);
        return state;
    }

    /** Where the conductor leaves this connector. */
    public static Vec3 attach(BlockPos pos, BlockState state) {
        // the block may be gone already (broken while the client still has the wire): attach at the block centre
        double y = state.getBlock() instanceof HvConnectorBlock ? state.getValue(KIND).attach / 16.0 : 0.5;
        return new Vec3(pos.getX() + 0.5, pos.getY() + y, pos.getZ() + 0.5);
    }

    public static boolean linkable(BlockState state) {
        return state.getBlock() instanceof HvConnectorBlock && state.getValue(KIND).linkable();
    }

    /** Breaking a connector drops its wires and cuts the lines. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!level.isClientSide && !newState.is(this) && level instanceof ServerLevel sl) {
            int n = HvLines.get(sl).removeAll(pos);
            if (n > 0) Block.popResource(level, pos, new ItemStack(ModItems.HV_WIRE.get(), n));
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
