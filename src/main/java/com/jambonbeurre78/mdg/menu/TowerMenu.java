package com.jambonbeurre78.mdg.menu;

import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity;
import com.jambonbeurre78.mdg.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** Cooling tower controller screen (no slots). */
public class TowerMenu extends MdgMenu {
    public static final int PANEL_HEIGHT = 112;
    public final BlockPos pos;
    @Nullable private final CoolingTowerControllerBlockEntity be;

    public TowerMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        super(ModMenus.TOWER.get(), id);
        addPlayerInventory(inv, PANEL_HEIGHT);
        this.pos = buf.readBlockPos();
        this.be = inv.player.level().getBlockEntity(pos) instanceof CoolingTowerControllerBlockEntity t ? t : null;
    }

    public TowerMenu(int id, Inventory inv, CoolingTowerControllerBlockEntity be) {
        super(ModMenus.TOWER.get(), id);
        addPlayerInventory(inv, PANEL_HEIGHT);
        this.pos = be.getBlockPos();
        this.be = be;
        be.addViewer();
    }

    @Nullable
    public CoolingTowerControllerBlockEntity blockEntity() { return be; }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide && be != null) be.removeViewer();
    }

    @Override
    public boolean stillValid(Player player) {
        return be != null && !be.isRemoved() && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 24 * 24;
    }
}
