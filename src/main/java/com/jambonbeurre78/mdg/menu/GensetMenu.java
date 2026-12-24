package com.jambonbeurre78.mdg.menu;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Engine control panel, player inventory below. The screen reads the controller block entity, which syncs
 * every 4 ticks while someone has the panel open. Buttons go through clickMenuButton.
 */
public class GensetMenu extends MdgMenu {
    /** Height of the engine panel (GensetScreen). */
    public static final int PANEL_HEIGHT = 220;
    public static final int BUTTON_POWER = 0, BUTTON_REDSTONE = 1, BUTTON_AUTO = 2;
    /** Hand throttle: button id THROTTLE_BASE + percent (0..100). */
    public static final int THROTTLE_BASE = 100;

    public final BlockPos pos;
    @Nullable private final GensetControllerBlockEntity be;

    /** Client side. */
    public GensetMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos());
    }

    private GensetMenu(int id, Inventory inv, BlockPos pos) {
        super(ModMenus.GENSET.get(), id);
        this.pos = pos;
        this.be = inv.player.level().getBlockEntity(pos) instanceof GensetControllerBlockEntity g ? g : null;
        addPlayerInventory(inv, PANEL_HEIGHT);
    }

    /** Server side. */
    public GensetMenu(int id, Inventory inv, GensetControllerBlockEntity be) {
        super(ModMenus.GENSET.get(), id);
        this.pos = be.getBlockPos();
        this.be = be;
        addPlayerInventory(inv, PANEL_HEIGHT);
        be.addViewer();
    }

    @Nullable
    public GensetControllerBlockEntity blockEntity() { return be; }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (be == null) return false;
        if (id == BUTTON_POWER) be.toggleManualSilently();
        else if (id == BUTTON_REDSTONE) be.cycleRedstone();
        else if (id == BUTTON_AUTO) be.setThrottle(be.throttle() < 0 ? Math.max(0, (int) Math.round(be.load() * 100)) : -1);
        else if (id >= THROTTLE_BASE && id <= THROTTLE_BASE + 100) be.setThrottle(id - THROTTLE_BASE);
        else return false;
        return true;
    }

    /** Shift-click: oil cans and the replacement part go into the engine (server side). */
    @Override
    protected ItemStack moveToMachine(ItemStack stack) {
        if (be == null || be.getLevel() == null || be.getLevel().isClientSide) return stack;
        while (!stack.isEmpty() && be.service(stack)) stack.shrink(1);
        return stack;
    }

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
