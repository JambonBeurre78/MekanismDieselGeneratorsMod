package com.jambonbeurre78.mdg.genset;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Empty block entity of a port cell. The ports' capabilities are on the block (ModCapabilities), but
 * many mods (Flux Networks plugs, some cables and pipes) only look for neighbours that have a block
 * entity: with one, they connect to every port of the machines.
 */
public class PortPartBlockEntity extends BlockEntity {
    public PortPartBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PORT_PART.get(), pos, state);
    }

    /** Machines formed before the ports had a block entity get theirs (called by the controllers). */
    public static void ensure(Level level, BlockPos origin, Direction facing, MachineData data) {
        for (MachineData.Port p : data.ports) {
            BlockPos pos = Multiblock.toWorld(origin, facing, p.local());
            if (!level.hasChunkAt(pos) || pos.equals(Multiblock.toWorld(origin, facing, data.controller))) continue;
            BlockState st = level.getBlockState(pos);
            if (st.getBlock() instanceof FormedPartBlock && level.getBlockEntity(pos) == null) {
                level.setBlockEntity(new PortPartBlockEntity(pos, st));
                level.invalidateCapabilities(pos);
            }
        }
    }
}
