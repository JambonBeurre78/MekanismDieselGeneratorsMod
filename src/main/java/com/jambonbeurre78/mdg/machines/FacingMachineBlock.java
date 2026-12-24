package com.jambonbeurre78.mdg.machines;

import com.jambonbeurre78.mdg.genset.Multiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * One-block machine with a horizontal FACING, same convention as the formed pieces: the model
 * is drawn facing north, ports are given for FACING = NORTH and turn with the block
 * (Multiblock#toWorld). Placed facing away from the player. Sneak + right click: status in chat.
 */
public class FacingMachineBlock<T extends MachineBlockEntity> extends Block implements EntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private final Supplier<BlockEntityType<T>> beType;
    private final BiFunction<BlockPos, BlockState, T> factory;

    public FacingMachineBlock(Properties p, Supplier<BlockEntityType<T>> beType, BiFunction<BlockPos, BlockState, T> factory) {
        super(p);
        this.beType = beType;
        this.factory = factory;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }

    @Override
    protected BlockState mirror(BlockState s, Mirror m) { return s.rotate(m.getRotation(s.getValue(FACING))); }

    /** World side of a side given for a block facing north. */
    public static Direction world(BlockState state, Direction local) {
        return Multiblock.toWorld(state.getValue(FACING), local);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return factory.apply(pos, state); }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <E extends BlockEntity> BlockEntityTicker<E> getTicker(Level level, BlockState state, BlockEntityType<E> t) {
        if (t != beType.get()) return null;
        return level.isClientSide ? (l, p, s, be) -> ((MachineBlockEntity) be).clientTick()
                : (l, p, s, be) -> ((MachineBlockEntity) be).serverTick();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof MachineBlockEntity be)) return InteractionResult.PASS;
        if (!level.isClientSide) for (Component line : be.statusLines()) player.displayClientMessage(line, false);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
