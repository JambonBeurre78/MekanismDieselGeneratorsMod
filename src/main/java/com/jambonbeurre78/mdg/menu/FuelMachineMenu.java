package com.jambonbeurre78.mdg.menu;

import com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity;
import com.jambonbeurre78.mdg.machines.FuelSpec;
import com.jambonbeurre78.mdg.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import javax.annotation.Nullable;

/**
 * Screen of a fuel production machine: the player inventory, the machine's item input and output as real slots (like
 * any machine or chest), and buttons that change what each port does (BUTTON_PORT + 2 x port, + 1 for backwards).
 */
public class FuelMachineMenu extends MdgMenu {
    public static final int PANEL_HEIGHT = 112;
    public static final int BUTTON_PORT = 10;
    /** Panel layout shared with the screen: first row of boxes, box spacing, right edge of the outputs. */
    public static final int ROW = 18, STEP = 20, GAUGE_W = 18, OUT_RIGHT = 176;
    /** Upgrade slots (speed, energy) in the upgrades tab, panel coordinates. */
    public static final int UPGRADE_X = 30, UPGRADE_Y = 40, UPGRADE_STEP = 64;
    /** Client: the upgrades tab is open (its slots only take clicks then). */
    public boolean upgradesShown;
    private boolean client;
    public final BlockPos pos;
    @Nullable private final FuelMachineBlockEntity be;
    private final int machineSlots;

    public FuelMachineMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        super(ModMenus.FUEL_MACHINE.get(), id);
        this.pos = buf.readBlockPos();
        this.client = true;
        this.be = inv.player.level().getBlockEntity(pos) instanceof FuelMachineBlockEntity t ? t : null;
        addPlayerInventory(inv, PANEL_HEIGHT);
        machineSlots = addMachineSlots(be == null ? new ItemStackHandler(2) : be.itemHandler(), be == null ? null : be.spec);
        addUpgradeSlots(be == null ? new ItemStackHandler(2) : be.upgradeHandler());
    }

    public FuelMachineMenu(int id, Inventory inv, FuelMachineBlockEntity be) {
        super(ModMenus.FUEL_MACHINE.get(), id);
        this.pos = be.getBlockPos();
        this.be = be;
        addPlayerInventory(inv, PANEL_HEIGHT);
        machineSlots = addMachineSlots(be.itemHandler(), be.spec);
        addUpgradeSlots(be.upgradeHandler());
        be.addViewer();
    }

    /** X of the item input box in the panel. */
    public static int itemInX(FuelSpec spec) { return 8 + STEP * spec.fluidIns().size(); }

    /** X of the item output box in the panel. */
    public static int itemOutX(FuelSpec spec) { return OUT_RIGHT - GAUGE_W - STEP * spec.fluidOuts().size(); }

    private int addMachineSlots(IItemHandler items, @Nullable FuelSpec spec) {
        if (spec == null) return 0;
        int n = 0;
        if (spec.itemIn() != null) {
            addSlot(new SlotItemHandler(items, 0, itemInX(spec) + 1, ROW + 1) {
                @Override public boolean isActive() { return !upgradesShown; }
            });
            n++;
        }
        if (spec.itemOut() != null) {
            addSlot(new SlotItemHandler(items, 1, itemOutX(spec) + 1, ROW + 1) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }

                @Override public boolean isActive() { return !upgradesShown; }
            });
            n++;
        }
        return n;
    }

    private void addUpgradeSlots(IItemHandler h) {
        for (int i = 0; i < 2; i++)
            addSlot(new SlotItemHandler(h, i, UPGRADE_X + 1 + i * UPGRADE_STEP, UPGRADE_Y + 1) {
                @Override public boolean isActive() { return upgradesShown || !client; }
            });
    }

    @Nullable
    public FuelMachineBlockEntity blockEntity() { return be; }

    @Override
    protected ItemStack moveToMachine(ItemStack stack) {
        if (be == null) return stack;
        // upgrades go to their slots, anything else to the item input
        for (int i = 0; i < 2; i++)
            if (be.upgradeHandler().isItemValid(i, stack)) return be.upgradeHandler().insertItem(i, stack, false);
        return be.insertFromPlayer(stack);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 36) return super.quickMoveStack(player, index);
        // machine slot -> player inventory (hotbar last)
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        ItemStack moving = stack.copy();
        if (!moveItemStackTo(moving, 0, 36, false)) return ItemStack.EMPTY;
        slot.remove(before.getCount() - moving.getCount());
        slot.setChanged();
        return before;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (be == null || id < BUTTON_PORT) return false;
        int port = (id - BUTTON_PORT) / 2;
        if (port >= be.spec.ports().size()) return false;
        be.cyclePort(port, (id - BUTTON_PORT) % 2 == 1);
        return true;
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
