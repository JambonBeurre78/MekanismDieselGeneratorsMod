package com.jambonbeurre78.mdg.menu;

import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.jambonbeurre78.mdg.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** Digester / small cooling tower / motor screen (no slots). The motor's sound slider goes through clickMenuButton. */
public class ProcessMenu extends MdgMenu {
    public static final int PANEL_HEIGHT = 112;
    /** The motors' panel has a row more (sound slider). */
    public static final int MOTOR_PANEL_HEIGHT = 158;
    /** Refinery units: a row of gauges, the screen under it, the load bar. */
    public static final int UNIT_PANEL_HEIGHT = 150;
    public static final int SOUND_MIX_BASE = 1000, BUTTON_PROTECTION = 2000, BUTTON_RESET = 2001, BUTTON_REDSTONE = 2002;
    /** Dump mode button of a tank: base + its meter index (ProcessControllerBlockEntity.meters). */
    public static final int BUTTON_DUMP_BASE = 3000, BUTTON_ITEM_DUMP = 3100;
    public final BlockPos pos;
    @Nullable private final ProcessControllerBlockEntity be;

    public ProcessMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        super(ModMenus.PROCESS.get(), id);
        this.pos = buf.readBlockPos();
        this.be = inv.player.level().getBlockEntity(pos) instanceof ProcessControllerBlockEntity t ? t : null;
        addPlayerInventory(inv, panelHeight(be));
    }

    public static int panelHeight(@Nullable ProcessControllerBlockEntity be) {
        return be != null && be.type.isMotor() ? MOTOR_PANEL_HEIGHT : be != null && be.unit != null ? UNIT_PANEL_HEIGHT : PANEL_HEIGHT;
    }

    public int panelHeight() { return panelHeight(be); }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (be != null && id == BUTTON_ITEM_DUMP) {
            if (!be.hasItemOutput()) return false;
            be.setItemDump(!be.itemDump());
            return true;
        }
        if (be != null && id >= BUTTON_DUMP_BASE && id < BUTTON_DUMP_BASE + 64) {
            if (!be.dumpable(id - BUTTON_DUMP_BASE)) return false;
            be.cycleDump(id - BUTTON_DUMP_BASE);
            return true;
        }
        if (be == null || !be.type.isMotor()) return false;
        if (id == BUTTON_PROTECTION) be.toggleProtection();
        else if (id == BUTTON_RESET) be.resetTrip();
        else if (id == BUTTON_REDSTONE) be.cycleRedstone();
        else if (id >= SOUND_MIX_BASE && id <= SOUND_MIX_BASE + 100) be.setSoundMix(id - SOUND_MIX_BASE);
        else return false;
        return true;
    }

    public ProcessMenu(int id, Inventory inv, ProcessControllerBlockEntity be) {
        super(ModMenus.PROCESS.get(), id);
        addPlayerInventory(inv, panelHeight(be));
        this.pos = be.getBlockPos();
        this.be = be;
        be.addViewer();
    }

    @Nullable
    public ProcessControllerBlockEntity blockEntity() { return be; }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide && be != null) be.removeViewer();
    }

    /** Shift-click puts compostables straight into the digester. */
    @Override
    protected ItemStack moveToMachine(ItemStack stack) {
        if (be == null || be.type != com.jambonbeurre78.mdg.genset.MachineType.DIGESTER) return stack;
        return be.itemPort.insertItem(0, stack, false);
    }

    @Override
    public boolean stillValid(Player player) {
        return be != null && !be.isRemoved() && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 24 * 24;
    }
}
