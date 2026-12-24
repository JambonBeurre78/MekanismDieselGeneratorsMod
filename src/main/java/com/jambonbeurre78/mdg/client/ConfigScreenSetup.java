package com.jambonbeurre78.mdg.client;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** The in-game config screen of the mod list (Mods > Mekanism Diesel Generators > Config). Client only. */
public final class ConfigScreenSetup {
    private ConfigScreenSetup() {}

    public static void register(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
