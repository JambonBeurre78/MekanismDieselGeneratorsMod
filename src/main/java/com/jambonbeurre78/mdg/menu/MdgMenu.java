package com.jambonbeurre78.mdg.menu;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Machine screens with the player inventory under the panel, like Mekanism. The machine itself
 * has no slots; shift-click moves between inventory and hotbar, or into the machine when it
 * takes the item (see {@link #moveToMachine}).
 */
public abstract class MdgMenu extends AbstractContainerMenu {
    /** Space the inventory takes under the machine panel (label, 3 rows, hotbar, padding). */
    public static final int INVENTORY_HEIGHT = 96;
    public static final int SLOT_X = 19;

    protected MdgMenu(@Nullable MenuType<?> type, int id) {
        super(type, id);
    }

    /** Adds the 27 + 9 player slots; panelHeight = height of the machine panel above them. */
    protected void addPlayerInventory(Inventory inv, int panelHeight) {
        int top = panelHeight + 14;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, SLOT_X + col * 18, top + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, SLOT_X + col * 18, top + 58));
    }

    /** Shift-click into the machine: returns what is left. Default: nothing goes in. */
    protected ItemStack moveToMachine(ItemStack stack) { return stack; }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        ItemStack left = moveToMachine(stack.copy());
        if (left.getCount() != stack.getCount()) {
            slot.set(left);
        } else if (index < 27) {
            if (!moveItemStackTo(stack, 27, 36, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, 27, false)) {
            return ItemStack.EMPTY;
        }
        if (slot.getItem().isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return slot.getItem().getCount() == before.getCount() ? ItemStack.EMPTY : before;
    }
}
