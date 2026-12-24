package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.menu.GensetMenu;
import com.jambonbeurre78.mdg.menu.TowerMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    private ModMenus() {}

    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MDG.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<GensetMenu>> GENSET =
            MENUS.register("genset", () -> IMenuTypeExtension.create(GensetMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<TowerMenu>> TOWER =
            MENUS.register("cooling_tower", () -> IMenuTypeExtension.create(TowerMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.jambonbeurre78.mdg.menu.ProcessMenu>> PROCESS =
            MENUS.register("process", () -> IMenuTypeExtension.create(com.jambonbeurre78.mdg.menu.ProcessMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.jambonbeurre78.mdg.menu.FuelMachineMenu>> FUEL_MACHINE =
            MENUS.register("fuel_machine", () -> IMenuTypeExtension.create(com.jambonbeurre78.mdg.menu.FuelMachineMenu::new));
    public static final DeferredHolder<MenuType<?>, MenuType<com.jambonbeurre78.mdg.power.CabinetMenu>> CABINET =
            MENUS.register("power_cabinet", () -> IMenuTypeExtension.create(com.jambonbeurre78.mdg.power.CabinetMenu::new));
}
