package com.jambonbeurre78.mdg.compat.create;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * The shaft cell of a machine a Create shaft drives (pump, compressor): a kinetic block with its shaft towards FACING
 * (the back of the machine). Placed as one item: the machine stands in front of the player, its front towards them,
 * the bottom middle front cell where the player clicked; the other 17 cells are AuxPartBlock. The small inline pump is
 * this block alone (its shaft away from the player).
 */
public class AuxDriveBlock extends DirectionalKineticBlock implements IBE<AuxDriveBlockEntity> {
    public final AuxMachine machine;
    private final Supplier<? extends Block> part;

    /** The block of the machine's other 17 cells. */
    public Block partBlock() { return part.get(); }

    public AuxDriveBlock(Properties properties, AuxMachine machine, Supplier<? extends Block> part) {
        super(properties);
        this.machine = machine;
        this.part = part;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction shaft = ctx.getHorizontalDirection();
        if (machine.single()) return defaultBlockState().setValue(FACING, shaft);
        BlockPos origin = ctx.getClickedPos().subtract(AuxMachine.offset(1, 0, 0, shaft));
        for (int c = 0; c < AuxMachine.CELLS; c++) {
            BlockPos p = AuxMachine.cellPos(origin, c, shaft);
            if (!p.equals(ctx.getClickedPos()) && !ctx.getLevel().getBlockState(p).canBeReplaced()) return null;
        }
        return defaultBlockState().setValue(FACING, shaft);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide || machine.single()) return;
        Direction shaft = state.getValue(FACING);
        BlockPos origin = pos.subtract(AuxMachine.offset(1, 0, 0, shaft));
        build(level, origin, shaft, state);
    }

    /** Lays every cell of the machine from its origin cell (the drive goes to the shaft cell). */
    public void build(Level level, BlockPos origin, Direction shaft, BlockState driveState) {
        level.setBlock(AuxMachine.cellPos(origin, AuxMachine.DRIVE, shaft), driveState, Block.UPDATE_ALL);
        for (int c = 0; c < AuxMachine.CELLS; c++) {
            if (c == AuxMachine.DRIVE) continue;
            level.setBlock(AuxMachine.cellPos(origin, c, shaft), part.get().defaultBlockState()
                    .setValue(AuxPartBlock.FACING, shaft).setValue(AuxPartBlock.CELL, c), Block.UPDATE_ALL);
        }
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, moved);
        if (!gone || level.isClientSide || machine.single()) return;
        Direction shaft = state.getValue(FACING);
        BlockPos origin = AuxMachine.origin(pos, shaft);
        for (int c = 0; c < AuxMachine.CELLS; c++) {
            BlockPos p = AuxMachine.cellPos(origin, c, shaft);
            BlockState ps = level.getBlockState(p);
            // only this machine's cells (while it is laid out, a drive briefly stands where its item was placed)
            if (ps.getBlock() instanceof AuxPartBlock && AuxPartBlock.drivePos(p, ps).equals(pos)) level.removeBlock(p, false);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof AuxDriveBlockEntity be) {
            player.displayClientMessage(be.status(), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A wrench would turn the shaft away from the machine. */
    @Override
    public InteractionResult onWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Override
    public boolean hideStressImpact() {
        return true;
    }

    @Override
    public Class<AuxDriveBlockEntity> getBlockEntityClass() {
        return AuxDriveBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends AuxDriveBlockEntity> getBlockEntityType() {
        return CreateCompat.AUX_DRIVE_BE.get();
    }
}
