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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/**
 * Drive end of a refinery machine turned by a Create shaft (separator, fans, blowers, coker drills, agitator, compressors):
 * a Create kinetic block in its drive end cell, the shaft coming in through the machine's drive side (MachineType.driveSide:
 * from below for the separator, from above for the fans and drills, from the side for the blowers). FACING is the
 * machine's facing (horizontal), so the machine can be found and taken apart from it. Breaking it takes the machine
 * apart and gives back the drive end construction block.
 */
public class ShaftInputBlock extends DirectionalKineticBlock implements IBE<ShaftInputBlockEntity>, Multiblock.ExtraPart {
    private final MachineType machine;

    public ShaftInputBlock(Properties properties, MachineType machine) {
        super(properties);
        this.machine = machine;
    }

    @Override
    public MachineType partType() { return machine; }

    @Override
    public InteractionResult onWrenched(BlockState state, net.minecraft.world.item.context.UseOnContext context) {
        return InteractionResult.PASS;
    }

    /** The side the shaft comes in by: the machine's drive side turned with the machine. */
    public Direction shaftSide(BlockState state) {
        Direction f = state.getValue(FACING);
        return Multiblock.toWorld(f.getAxis().isHorizontal() ? f : Direction.NORTH, machine.driveSide());
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        Direction side = shaftSide(state);
        var u = com.jambonbeurre78.mdg.process.RefineryUnit.of(machine);
        return face == side || u != null && u.driveBoth() && face == side.getOpposite();
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) { return shaftSide(state).getAxis(); }

    @Override
    public boolean hideStressImpact() { return true; }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        boolean gone = !newState.is(this);
        super.onRemove(state, level, pos, newState, moved);
        if (gone) Multiblock.disassembleExtra(level, pos, machine, state.getValue(FACING));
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
    public Class<ShaftInputBlockEntity> getBlockEntityClass() { return ShaftInputBlockEntity.class; }

    @Override
    public BlockEntityType<? extends ShaftInputBlockEntity> getBlockEntityType() { return CreateCompat.SHAFT_INPUT_BE.get(); }
}
