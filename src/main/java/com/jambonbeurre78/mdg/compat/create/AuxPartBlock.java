package com.jambonbeurre78.mdg.compat.create;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/** A cell of a machine a Create shaft drives, other than its shaft cell: model, ports, breaks with the machine. */
public class AuxPartBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, AuxMachine.CELLS - 1);
    public final AuxMachine machine;
    private final Supplier<? extends Block> drive;

    public AuxPartBlock(Properties properties, AuxMachine machine, Supplier<? extends Block> drive) {
        super(properties);
        this.machine = machine;
        this.drive = drive;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(CELL, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, CELL);
    }

    /** The shaft cell of the machine this cell belongs to. */
    public static BlockPos drivePos(BlockPos pos, BlockState state) {
        Direction shaft = state.getValue(FACING);
        int c = state.getValue(CELL);
        BlockPos origin = pos.subtract(AuxMachine.offset(c % 3, (c / 3) % 3, c / 9, shaft));
        return AuxMachine.cellPos(origin, AuxMachine.DRIVE, shaft);
    }

    @Nullable
    public static AuxDriveBlockEntity driveBe(BlockGetter level, BlockPos pos, BlockState state) {
        BlockPos d = drivePos(pos, state);
        if (level instanceof LevelReader r && !r.hasChunkAt(d)) return null;
        return level.getBlockEntity(d) instanceof AuxDriveBlockEntity be ? be : null;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, level, pos, newState, moved);
        if (newState.is(this) || level.isClientSide) return;
        BlockPos d = drivePos(pos, state);
        if (level.getBlockState(d).getBlock() instanceof AuxDriveBlock) level.destroyBlock(d, true);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            AuxDriveBlockEntity be = driveBe(level, pos, state);
            if (be != null) player.displayClientMessage(be.status(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of();
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(drive.get());
    }
}
