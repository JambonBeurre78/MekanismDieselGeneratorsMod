package com.jambonbeurre78.mdg.mechanic;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.workstation.WorkstationBlock;
import com.jambonbeurre78.mdg.workstation.WorkstationBlockEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Workstation of the mechanic villager and a decorative block: right-click opens its stock of parts and oil cans. */
public class MechanicWorkbenchBlock extends WorkstationBlock {
    public static final MapCodec<MechanicWorkbenchBlock> CODEC = simpleCodec(MechanicWorkbenchBlock::new);

    public MechanicWorkbenchBlock(Properties props) { super(props); }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected BlockEntityType<? extends WorkstationBlockEntity<?>> entityType() { return ModBlockEntities.MECHANIC_WORKBENCH.get(); }

    @Override
    protected void showState(WorkstationBlockEntity<?> be, Player player) {
        if (be instanceof MechanicWorkbenchBlockEntity m && m.missing() != null) {
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.mechanic_missing",
                    m.missing().getDescription()), true);
        }
    }
}
