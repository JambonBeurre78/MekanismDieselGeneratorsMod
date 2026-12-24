package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.genset.MachineType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Locomotive engine for Create trains (and any Create contraption): a block placed in a carriage that plays the
 * sounds of one of the mod's engines while the train runs: start when the train is assembled, idle at a stop,
 * notches up as it accelerates, a cruising notch for its speed, back to idle when it coasts or brakes; smoke above it.
 * Sound and smoke only (Create trains need no fuel). Right click: next engine.
 */
public class TrainEngineBlock extends HorizontalDirectionalBlock {
    public static final com.mojang.serialization.MapCodec<TrainEngineBlock> CODEC = simpleCodec(TrainEngineBlock::new);

    public enum Engine implements StringRepresentable {
        V16("v16", MachineType.GENSET), V12("v12", MachineType.GENSET12), V8("v8", MachineType.GENSET8),
        I6("i6", MachineType.GENSET6), TDI("tdi", MachineType.TDI);

        private final String name;
        public final MachineType type;

        Engine(String name, MachineType type) {
            this.name = name;
            this.type = type;
        }

        @Override
        public String getSerializedName() { return name; }

        public Engine next() { return values()[(ordinal() + 1) % values().length]; }
    }

    public static final EnumProperty<Engine> ENGINE = EnumProperty.create("engine", Engine.class);
    private static final net.minecraft.world.phys.shapes.VoxelShape SHAPE = Block.box(2, 0, 0, 14, 15, 16);

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
                                                                 net.minecraft.world.phys.shapes.CollisionContext ctx) {
        return SHAPE;
    }

    public TrainEngineBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ENGINE, Engine.V16));
    }

    @Override
    protected com.mojang.serialization.MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, ENGINE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext ctx,
                                java.util.List<Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mekanismdieselgenerators.train_engine").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            Engine e = state.getValue(ENGINE).next();
            level.setBlock(pos, state.setValue(ENGINE, e), Block.UPDATE_ALL);
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.train_engine",
                    Component.translatable("machine.mekanismdieselgenerators." + e.type.id())), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
