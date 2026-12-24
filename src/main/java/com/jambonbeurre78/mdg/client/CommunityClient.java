package com.jambonbeurre78.mdg.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.community.EngineDef;
import com.jambonbeurre78.mdg.community.EngineDefs;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Client side of the community engines. Models: a resource pack wins (assets/&lt;ns&gt;/mdg_engines/&lt;path&gt;.bbmodel, for
 * texture packs), else the model the server sent with its data pack; read when first drawn, dropped at every resource
 * reload and every new list of engines. Sounds sent by the server are written to a small resource pack of their own
 * (mdg_engines_cache in the game folder, always on), reloaded once when they change; kept for the next start.
 */
@EventBusSubscriber(modid = MDG.MODID, value = Dist.CLIENT)
public final class CommunityClient {
    private CommunityClient() {}

    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final Map<ResourceLocation, BbModel> MODELS = new HashMap<>();

    /** The model of an engine (an empty one if nobody has it). */
    public static BbModel model(EngineDef def) {
        return MODELS.computeIfAbsent(def.model(), CommunityClient::load);
    }

    private static BbModel load(ResourceLocation id) {
        ResourceLocation prefix = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "dynamic/engine/" + id.getNamespace() + "/" + id.getPath());
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "mdg_engines/" + id.getPath() + ".bbmodel");
        var res = Minecraft.getInstance().getResourceManager().getResource(file);
        try {
            JsonObject json;
            if (res.isPresent()) {
                try (var in = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
                    json = JsonParser.parseReader(in).getAsJsonObject();
                }
            } else {
                byte[] sent = EngineDefs.clientFile(file.toString());
                if (sent == null) {
                    LOG.warn("Community engine model {} not found (not in the data pack nor in a resource pack)", file);
                    return BbModel.EMPTY;
                }
                json = JsonParser.parseString(new String(sent, StandardCharsets.UTF_8)).getAsJsonObject();
            }
            // textures it does not embed: PNG in the engine's folder
            return BbModel.parse(json, prefix, name -> EngineDefs.clientFile(EngineDefs.fileKey(id, name.endsWith(".png") ? name : name + ".png")));
        } catch (Exception e) {
            LOG.warn("Community engine model {}: {}", file, e.toString());
            return BbModel.EMPTY;
        }
    }

    @SubscribeEvent
    public static void reloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm -> {
            MODELS.values().forEach(BbModel::release);
            MODELS.clear();
        });
    }

    /** New definitions and files from the server. */
    public static void defsChanged() {
        MODELS.values().forEach(BbModel::release);
        MODELS.clear();
        Minecraft mc = Minecraft.getInstance();
        if (writeSounds()) mc.reloadResourcePacks();
        if (mc.player == null || mc.level == null) return;
        try {
            com.jambonbeurre78.mdg.registry.ModCreativeTab.MAIN.get().buildContents(new CreativeModeTab.ItemDisplayParameters(
                    mc.player.connection.enabledFeatures(), mc.player.canUseGameMasterBlocks(), mc.level.registryAccess()));
        } catch (RuntimeException e) {
            LOG.debug("Creative tab not rebuilt: {}", e.toString());
        }
    }

    // ------------------------------------------------------------------ sounds sent by the server
    private static Path packDir() { return FMLPaths.GAMEDIR.get().resolve("mdg_engines_cache"); }

    /** Puts the sounds the server sent in the cache pack; true when they changed (a resource reload is needed). */
    private static boolean writeSounds() {
        Map<String, byte[]> want = new TreeMap<>();
        JsonObject soundsJson = new JsonObject();
        for (var e : EngineDefs.clientFiles().entrySet()) {
            String key = e.getKey();
            if (!key.endsWith(".ogg")) continue;
            // ns:mdg_engines/<engine path>/<name>.ogg
            int colon = key.indexOf(':');
            String ns = key.substring(0, colon), rest = key.substring(colon + 1 + "mdg_engines/".length());
            int slash = rest.lastIndexOf('/');
            if (slash < 0) continue;
            String engine = rest.substring(0, slash), name = rest.substring(slash + 1, rest.length() - 4);
            ResourceLocation id = ResourceLocation.tryBuild(ns, engine);
            if (id == null) continue;
            String event = EngineDefs.soundKey(id, name);
            String file = "community/" + ns + "/" + engine + "/" + name;
            want.put("assets/" + MDG.MODID + "/sounds/" + file + ".ogg", e.getValue());
            JsonObject s = new JsonObject(), snd = new JsonObject();
            snd.addProperty("name", MDG.MODID + ":" + file);
            snd.addProperty("attenuation_distance", 32);
            com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
            arr.add(snd);
            s.add("sounds", arr);
            soundsJson.add(event, s);
        }
        want.put("assets/" + MDG.MODID + "/sounds.json", soundsJson.toString().getBytes(StandardCharsets.UTF_8));
        Path dir = packDir();
        try {
            boolean same = true;
            Map<String, byte[]> have = new TreeMap<>();
            Path assets = dir.resolve("assets");
            if (Files.isDirectory(assets)) {
                try (var walk = Files.walk(assets)) {
                    for (Path p : walk.filter(Files::isRegularFile).toList())
                        have.put(dir.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
                }
            }
            if (!have.keySet().equals(want.keySet())) same = false;
            else for (var e : want.entrySet()) if (!Arrays.equals(e.getValue(), have.get(e.getKey()))) { same = false; break; }
            if (same) return false;
            if (Files.isDirectory(assets)) {
                try (var walk = Files.walk(assets)) {
                    for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
                }
            }
            for (var e : want.entrySet()) {
                Path p = dir.resolve(e.getKey());
                Files.createDirectories(p.getParent());
                Files.write(p, e.getValue());
            }
            LOG.info("Community engine sounds updated ({} files)", want.size() - 1);
            return true;
        } catch (IOException ex) {
            LOG.warn("Cannot write the community engine sounds: {}", ex.toString());
            return false;
        }
    }

    /** The cache pack, always on (top of the list) so that the sounds the server sent are found. */
    public static void addPack(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        Path dir = packDir();
        try {
            Files.createDirectories(dir);
            Path meta = dir.resolve("pack.mcmeta");
            if (!Files.exists(meta)) Files.writeString(meta,
                    "{\"pack\": {\"pack_format\": 34, \"description\": \"Mekanism Diesel Generators: sounds of the community engines sent by servers\"}}");
        } catch (IOException e) {
            LOG.warn("Cannot create {}: {}", dir, e.toString());
            return;
        }
        event.addRepositorySource(consumer -> {
            Pack pack = Pack.readMetaAndCreate(new PackLocationInfo("mdg_engine_sounds", Component.literal("MDG community engine sounds"),
                            PackSource.BUILT_IN, Optional.empty()), new PathPackResources.PathResourcesSupplier(dir),
                    PackType.CLIENT_RESOURCES, new PackSelectionConfig(true, Pack.Position.TOP, false));
            if (pack != null) consumer.accept(pack);
        });
    }
}
