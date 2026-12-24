package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/**
 * Output shaft of the formed TDI power unit: a Create kinetic block in the flywheel housing cell, its shaft
 * pointing out of the front (FACING = the machine's facing). Breaking it takes the engine apart and gives
 * back the drive end construction block.
 */
public class TdiDriveEndBlock extends DirectionalKineticBlock implements IBE<TdiDriveEndBlockEntity>, Multiblock.ExtraPart {
    private final MachineType engine;

    public TdiDriveEndBlock(Properties properties, MachineType engine) {
        super(properties);
        this.engine = engine;
    }

    @Override
    public MachineType partType() {
        return engine;
    }

    /** Part of the formed engine: a Create wrench does not turn it (its facing ties it to the machine). */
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
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, moved);
        if (gone) Multiblock.disassembleExtra(level, pos, engine, state.getValue(FACING));
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(ModBlocks.construction(Multiblock.DRIVE_END)));
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, net.minecraft.world.entity.player.Player player) {
        return new ItemStack(ModBlocks.construction(Multiblock.DRIVE_END));
    }

    @Override
    public Class<TdiDriveEndBlockEntity> getBlockEntityClass() {
        return TdiDriveEndBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends TdiDriveEndBlockEntity> getBlockEntityType() {
        return CreateCompat.TDI_DRIVE_END_BE.get();
    }
}
