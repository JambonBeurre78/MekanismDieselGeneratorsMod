package com.jambonbeurre78.mdg.machines;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Empty block entity of a fuel machine port cell: some pipe / cable mods only connect to block entities. */
public class FuelPortBlockEntity extends BlockEntity {
    public FuelPortBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.FUEL_PORT.get(), pos, state);
    }
}
