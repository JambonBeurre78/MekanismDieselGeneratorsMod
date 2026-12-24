package com.jambonbeurre78.mdg.power;

import com.jambonbeurre78.mdg.menu.MdgMenu;
import com.jambonbeurre78.mdg.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;

/**
 * Switchgear cabinet panel (no slots). The screen reads the cabinet's block entity, synced every
 * {@link PowerCabinetBlockEntity#SYNC_TICKS} ticks while someone has the panel open; actions go through
 * {@link CabinetActionPayload} (the server checks and applies them).
 */
public class CabinetMenu extends MdgMenu {
    public final BlockPos pos;
    @Nullable private final PowerCabinetBlockEntity be;

    /** Client side. */
    public CabinetMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        super(ModMenus.CABINET.get(), id);
        this.pos = buf.readBlockPos();
        this.be = inv.player.level().getBlockEntity(pos) instanceof PowerCabinetBlockEntity c ? c : null;
    }

    /** Server side. */
    public CabinetMenu(int id, Inventory inv, PowerCabinetBlockEntity be) {
        super(ModMenus.CABINET.get(), id);
        this.pos = be.getBlockPos();
        this.be = be;
        be.addViewer();
    }

    @Nullable
    public PowerCabinetBlockEntity blockEntity() { return be; }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide && be != null) be.removeViewer();
    }

    @Override
    public boolean stillValid(Player player) {
        return be != null && !be.isRemoved() && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 8 * 8;
    }
}
