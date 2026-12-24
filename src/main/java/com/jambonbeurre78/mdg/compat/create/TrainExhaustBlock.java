package com.jambonbeurre78.mdg.compat.create;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Exhaust stack for Create trains: the smoke of the train's locomotive engine comes out here (TrainEngineClient). */
public class TrainExhaustBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 15, 13);

    public TrainExhaustBlock(Properties props) {
        super(props);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext ctx,
                                java.util.List<Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mekanismdieselgenerators.train_exhaust").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
