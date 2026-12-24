package com.jambonbeurre78.mdg.community;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.MDG;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The community engines of the data packs (data/&lt;ns&gt;/mdg_engines/*.json), read at every /reload and sent to the
 * players, who need them to draw the engines and fill their screens. Errors are logged and listed by /mdg engines.
 */
@EventBusSubscriber(modid = MDG.MODID)
public final class EngineDefs {
    private EngineDefs() {}

    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static volatile Map<ResourceLocation, EngineDef> server = Map.of(), client = Map.of();
    private static volatile Map<String, String> serverJson = Map.of();
    /** Files of the engines in the data packs (data/<ns>/mdg_engines/<id>.bbmodel, <id>/*.ogg, <id>/*.png), by
     *  "namespace:path": sent to the players, so a server can add engines with nothing to install on the clients. */
    private static volatile Map<String, byte[]> serverFiles = Map.of(), clientFiles = Map.of();
    private static volatile List<String> errors = List.of();

    @Nullable
    public static EngineDef get(boolean clientSide, @Nullable ResourceLocation id) {
        return id == null ? null : (clientSide ? client : server).get(id);
    }

    @Nullable
    public static EngineDef get(@Nullable Level level, @Nullable ResourceLocation id) {
        return get(level != null && level.isClientSide, id);
    }

    public static Map<ResourceLocation, EngineDef> all(boolean clientSide) { return clientSide ? client : server; }

    /** A file of the engines sent by the server (namespace:path, e.g. "mdg:mdg_engines/v4.bbmodel"), or null. */
    @Nullable
    public static byte[] clientFile(String key) { return clientFiles.get(key); }

    public static Map<String, byte[]> clientFiles() { return clientFiles; }

    /** Key of a file in the folder of an engine (sounds, textures): data/<ns>/mdg_engines/<path>/<name>. */
    public static String fileKey(ResourceLocation engine, String name) {
        return engine.getNamespace() + ":mdg_engines/" + engine.getPath() + "/" + name;
    }

    /** Sound event of an engine's own sound, in the client's cache pack (community.<ns>.<path>.<name>). */
    public static String soundKey(ResourceLocation engine, String name) {
        return "community." + engine.getNamespace() + "." + engine.getPath().replace('/', '.') + "." + name;
    }

    /** Whether the server sent a sound of its own for this engine (name: idle_loop, start, shutdown...). */
    public static boolean clientSound(@Nullable ResourceLocation engine, String name) {
        return engine != null && clientFiles.containsKey(fileKey(engine, name + ".ogg"));
    }

    /** Problems found in the definitions at the last reload (server). */
    public static List<String> errors() { return errors; }

    /** Game tests: definitions as if a data pack held them (both sides). */
    public static void testPut(EngineDef def) {
        Map<ResourceLocation, EngineDef> s = new LinkedHashMap<>(server), c = new LinkedHashMap<>(client);
        s.put(def.id(), def);
        c.put(def.id(), def);
        server = s;
        client = c;
    }

    // ------------------------------------------------------------------ data pack
    static final class Loader extends SimpleJsonResourceReloadListener {
        Loader() { super(new com.google.gson.Gson(), "mdg_engines"); }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> map, ResourceManager rm, ProfilerFiller profiler) {
            Map<ResourceLocation, EngineDef> defs = new TreeMap<>();
            Map<String, String> json = new TreeMap<>();
            List<String> errs = new ArrayList<>();
            for (var e : map.entrySet()) {
                try {
                    JsonObject o = e.getValue().getAsJsonObject();
                    defs.put(e.getKey(), EngineDef.parse(e.getKey(), o));
                    json.put(e.getKey().toString(), o.toString());
                } catch (RuntimeException ex) {
                    String msg = e.getKey() + ": " + ex.getMessage();
                    errs.add(msg);
                    LOG.warn("Community engine {}", msg);
                }
            }
            // the engines' files (model, sounds, textures) come with the data pack: they are sent to the players
            Map<String, byte[]> files = new TreeMap<>();
            long total = 0;
            for (var e : rm.listResources("mdg_engines", rl -> rl.getPath().endsWith(".bbmodel") || rl.getPath().endsWith(".ogg")
                    || rl.getPath().endsWith(".png")).entrySet()) {
                String key = e.getKey().toString();
                try (var in = e.getValue().open()) {
                    byte[] b = in.readAllBytes();
                    if (b.length > MAX_FILE || total + b.length > MAX_FILES) {
                        errs.add(key + ": too big to send (" + b.length / 1024 + " kB; " + MAX_FILE / 1024 + " kB each, "
                                + MAX_FILES / 1024 + " kB in all)");
                        continue;
                    }
                    total += b.length;
                    files.put(key, b);
                } catch (java.io.IOException ex) {
                    errs.add(key + ": cannot be read (" + ex.getMessage() + ")");
                }
            }
            server = Collections.unmodifiableMap(defs);
            serverJson = Collections.unmodifiableMap(json);
            serverFiles = Collections.unmodifiableMap(files);
            errors = List.copyOf(errs);
            LOG.info("{} community engine(s) loaded{}", defs.size(), errs.isEmpty() ? "" : ", " + errs.size() + " with errors");
        }
    }

    /** The mdg_engines folder of the game (or server): every zip or folder data pack in it is on in every world. */
    public static void addPacks(net.neoforged.neoforge.event.AddPackFindersEvent event) {
        if (event.getPackType() != net.minecraft.server.packs.PackType.SERVER_DATA) return;
        java.nio.file.Path dir = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("mdg_engines");
        try {
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Path readme = dir.resolve("README.txt");
            if (!java.nio.file.Files.exists(readme)) java.nio.file.Files.writeString(readme, """
                    Mekanism Diesel Generators - community engines
                    Put engine packs here (a zip, or a folder), then /reload or start the game: they are on in every world.
                    A pack: pack.mcmeta, data/<pack>/mdg_engines/<engine>.json, <engine>.bbmodel (Blockbench model, textures
                    inside) and optional sounds <engine>/<sound>.ogg (start, idle_loop, run_noload_loop, run_half_loop,
                    run_full_loop, rampup, rampdown, shutdown). Players need nothing: the server sends them the engines.
                    /mdg engines lists the engines and the errors.
                    """);
        } catch (java.io.IOException e) {
            LOG.warn("Cannot create {}: {}", dir, e.toString());
            return;
        }
        event.addRepositorySource(new net.minecraft.server.packs.repository.FolderRepositorySource(dir,
                net.minecraft.server.packs.PackType.SERVER_DATA,
                net.minecraft.server.packs.repository.PackSource.create(c -> c.copy().append(" (mdg_engines)"), true),
                new net.minecraft.world.level.validation.DirectoryValidator(path -> true)));
    }

    @SubscribeEvent
    public static void addReloadListener(AddReloadListenerEvent event) {
        event.addListener(new Loader());
    }

    @SubscribeEvent
    public static void sync(OnDatapackSyncEvent event) {
        List<CustomPacketPayload> out = new ArrayList<>();
        // the files first, in parts small enough for any connection, then the list that puts them to use
        for (var f : serverFiles.entrySet()) {
            byte[] b = f.getValue();
            int parts = Math.max(1, (b.length + PART - 1) / PART);
            for (int i = 0; i < parts; i++)
                out.add(new FilePart(f.getKey(), i, parts, java.util.Arrays.copyOfRange(b, i * PART, Math.min(b.length, (i + 1) * PART))));
        }
        out.add(new Payload(serverJson));
        for (CustomPacketPayload p : out) {
            if (event.getPlayer() != null) PacketDistributor.sendToPlayer(event.getPlayer(), p);
            else PacketDistributor.sendToAllPlayers(p);
        }
    }

    // ------------------------------------------------------------------ to the players
    static final int MAX_FILE = 8 << 20, MAX_FILES = 32 << 20, PART = 256 << 10;

    public record Payload(Map<String, String> defs) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MDG.MODID, "engine_defs"));
        private static final StreamCodec<ByteBuf, Map<String, String>> MAP =
                ByteBufCodecs.<ByteBuf, String, String, Map<String, String>>map(java.util.HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.stringUtf8(1 << 20));
        public static final StreamCodec<ByteBuf, Payload> CODEC = MAP.map(Payload::new, Payload::defs);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** One part of a file of the engines. */
    public record FilePart(String key, int part, int parts, byte[] data) implements CustomPacketPayload {
        public static final Type<FilePart> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MDG.MODID, "engine_file"));
        public static final StreamCodec<ByteBuf, FilePart> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, FilePart::key, ByteBufCodecs.VAR_INT, FilePart::part, ByteBufCodecs.VAR_INT, FilePart::parts,
                ByteBufCodecs.byteArray(PART), FilePart::data, FilePart::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @SubscribeEvent
    public static void registerPayload(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1").optional();
        r.playToClient(FilePart.TYPE, FilePart.CODEC, EngineDefs::receivePart);
        r.playToClient(Payload.TYPE, Payload.CODEC, EngineDefs::receive);
    }

    /** Files being received (client), by key: their parts. */
    private static final Map<String, byte[][]> incoming = new java.util.HashMap<>();

    private static void receivePart(FilePart p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (p.parts() < 1 || p.parts() > MAX_FILE / PART + 1 || p.part() < 0 || p.part() >= p.parts()) return;
            byte[][] parts = incoming.computeIfAbsent(p.key(), k -> new byte[p.parts()][]);
            if (parts.length == p.parts()) parts[p.part()] = p.data();
        });
    }

    private static void receive(Payload p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Map<ResourceLocation, EngineDef> defs = new TreeMap<>();
            for (var e : p.defs().entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(e.getKey());
                if (id == null) continue;
                try {
                    defs.put(id, EngineDef.parse(id, JsonParser.parseString(e.getValue()).getAsJsonObject()));
                } catch (RuntimeException ex) {
                    LOG.warn("Community engine {}: {}", id, ex.getMessage());
                }
            }
            Map<String, byte[]> files = new TreeMap<>();
            for (var e : incoming.entrySet()) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                boolean whole = true;
                for (byte[] part : e.getValue()) {
                    if (part == null) { whole = false; break; }
                    b.writeBytes(part);
                }
                if (whole) files.put(e.getKey(), b.toByteArray());
            }
            incoming.clear();
            client = Collections.unmodifiableMap(defs);
            clientFiles = Collections.unmodifiableMap(files);
            com.jambonbeurre78.mdg.client.CommunityClient.defsChanged();
        });
    }
}
