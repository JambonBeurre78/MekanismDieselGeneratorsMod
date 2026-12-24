package com.jambonbeurre78.mdg.operator;

import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.workstation.WorkstationBlock;
import com.jambonbeurre78.mdg.workstation.WorkstationBlockEntity;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Workstation of the refinery operator villager and a decorative block: right-click shows what blocks it, then opens its stock. */
public class ControlDeskBlock extends WorkstationBlock {
    public static final MapCodec<ControlDeskBlock> CODEC = simpleCodec(ControlDeskBlock::new);

    public ControlDeskBlock(Properties props) { super(props); }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected BlockEntityType<? extends WorkstationBlockEntity<?>> entityType() { return ModBlockEntities.CONTROL_DESK.get(); }

    @Override
    protected void showState(WorkstationBlockEntity<?> be, Player player) {
        if (be instanceof ControlDeskBlockEntity d && d.missing() != null) {
            player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.operator_missing",
                    Component.translatable(d.missingUnit()), Component.translatable(ControlDeskBlockEntity.CAUSE_KEY + d.missing())), true);
        }
    }
}
