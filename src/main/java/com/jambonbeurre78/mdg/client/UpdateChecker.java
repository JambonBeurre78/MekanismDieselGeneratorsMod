package com.jambonbeurre78.mdg.client;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.update.ModVersions;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.util.concurrent.CompletableFuture;

/**
 * Tells the player once per session, when they join a world, that a newer version is out. The version list is the
 * public file list of the CurseForge project (no API key: the official API needs one, which cannot ship in a mod),
 * with the public cfwidget mirror as a fallback. Files are kept only for this Minecraft version and this loader, and
 * only releases unless the installed version is itself a beta or alpha. Offline or on any error: nothing is shown.
 * Client config {@code updateCheck} turns it off.
 */
public final class UpdateChecker {
    public static final String PAGE = "https://www.curseforge.com/minecraft/mc-mods/mekanism-diesel-generator/files";
    public static final String DISCORD = "https://discord.gg/s3vz8nFWxE";
    static final String LOADER = "NeoForge";

    private static volatile String latest;          // newer version found, null if none (yet)
    private static boolean told;
    private static boolean started;

    private UpdateChecker() {}

    /** Starts the lookup in the background (client setup). */
    public static synchronized void start() {
        if (started || !Config.UPDATE_CHECK.get()) return;
        started = true;
        String installed = ModVersions.installed();
        String mc = SharedConstants.getCurrentVersion().getName();
        CompletableFuture.runAsync(() -> {
            try {
                ModVersions.Found f = ModVersions.newest(ModVersions.fetch("https://www.curseforge.com/api/v1/mods/" + ModVersions.PROJECT_ID
                        + "/files?pageIndex=0&pageSize=50&sort=dateCreated&sortDescending=true"), false, mc, LOADER, installed);
                if (f == null) f = ModVersions.newest(ModVersions.fetch("https://api.cfwidget.com/" + ModVersions.PROJECT_ID), true, mc, LOADER, installed);
                if (f != null && ModVersions.isNewer(f.version(), installed)) latest = f.version();
            } catch (Exception e) {
                MDG.LOGGER.debug("Update check failed: {}", e.toString());
            }
        });
    }

    /** At world join: the chat message, once per session. */
    public static void onJoin(net.minecraft.client.player.LocalPlayer player) {
        String v = latest;
        if (v == null || told || player == null) return;
        told = true;
        Component link = Component.translatable("update.mekanismdieselgenerators.link").withStyle(s -> s
                .withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, PAGE))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(PAGE))));
        player.displayClientMessage(Component.literal("[Mekanism Diesel Generators] ").withStyle(ChatFormatting.GOLD)
                .append(Component.translatable("update.mekanismdieselgenerators.available", v, ModVersions.installed())
                        .withStyle(ChatFormatting.YELLOW))
                .append(" ").append(link)
                .append(" ").append(Component.literal("[Discord]").withStyle(st -> st
                        .withColor(ChatFormatting.BLUE).withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, DISCORD))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(DISCORD))))), false);
    }
}
