package com.jambonbeurre78.mdg.machines;

import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Portable petrol genset: two blocks like a bed. MAIN (model cell 0) holds the block entity and
 * the fuel port (west for a block facing north); AUX (cell 1, one block "south") has the FE port
 * (east). Picked up with its fuel (data component). No exhaust pipe: smoke on the spot.
 */
public class PortableGensetBlock extends FacingMachineBlock<PortableGensetBlockEntity> {
    public enum Part implements StringRepresentable {
        MAIN, AUX;

        @Override
        public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 14, 16);

    public PortableGensetBlock(Properties p) {
        super(p, ModBlockEntities.PORTABLE_GENSET::get, PortableGensetBlockEntity::new);
        registerDefaultState(defaultBlockState().setValue(PART, Part.MAIN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(PART);
    }

    /** From a part to the other one. */
    public static Direction toOther(BlockState state) {
        Direction d = Multiblock.toWorld(state.getValue(FACING), Direction.SOUTH);
        return state.getValue(PART) == Part.MAIN ? d : d.getOpposite();
    }

    public static BlockPos mainPos(BlockState state, BlockPos pos) {
        return state.getValue(PART) == Part.MAIN ? pos : pos.relative(toOther(state));
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState s = super.getStateForPlacement(ctx);
        if (s == null) return null;
        BlockPos aux = ctx.getClickedPos().relative(toOther(s));
        return ctx.getLevel().getBlockState(aux).canBeReplaced(ctx) && ctx.getLevel().getWorldBorder().isWithinBounds(aux) ? s : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        level.setBlock(pos.relative(toOther(state)), state.setValue(PART, Part.AUX), Block.UPDATE_ALL);
        if (level.getBlockEntity(pos) instanceof PortableGensetBlockEntity be) be.loadFuel(stack.get(ModDataComponents.FUEL.get()));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos npos) {
        if (dir == toOther(state)) {
            boolean ok = neighbor.is(this) && neighbor.getValue(PART) != state.getValue(PART) && neighbor.getValue(FACING) == state.getValue(FACING);
            if (!ok) return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighbor, level, pos, npos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // breaking the FE half in survival: the item (with the fuel) comes from the main half
        if (!level.isClientSide && !player.isCreative() && state.getValue(PART) == Part.AUX) {
            BlockPos m = mainPos(state, pos);
            BlockState ms = level.getBlockState(m);
            if (ms.is(this)) Block.dropResources(ms, level, m, level.getBlockEntity(m), player, player.getMainHandItem());
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (state.getValue(PART) != Part.MAIN) return List.of();
        ItemStack stack = new ItemStack(this);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof PortableGensetBlockEntity be) {
            var fuel = be.fuelContent();
            if (!fuel.isEmpty()) stack.set(ModDataComponents.FUEL.get(), fuel);
        }
        return List.of(stack);
    }

    @Override
    public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(this);
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == Part.MAIN ? new PortableGensetBlockEntity(pos, state) : null;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(mainPos(state, pos)) instanceof PortableGensetBlockEntity be)) return InteractionResult.PASS;
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) be.toggle();
            for (Component line : be.statusLines()) player.displayClientMessage(line, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
