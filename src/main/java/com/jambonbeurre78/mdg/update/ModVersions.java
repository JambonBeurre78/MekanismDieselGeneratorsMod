package com.jambonbeurre78.mdg.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.MDG;
import net.neoforged.fml.ModList;
import org.apache.maven.artifact.versioning.ComparableVersion;

import javax.annotation.Nullable;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * The mod's published versions (CurseForge file list) and their comparison; no client classes, so the game tests can
 * check it on a server. The chat message is in {@code client/UpdateChecker}.
 */
public final class ModVersions {
    public static final String PROJECT_ID = "1721405";
    private static final String FILE_PREFIX = MDG.MODID + "-";

    private ModVersions() {}

    /** One newer file: its version and its CurseForge release type (1 release, 2 beta, 3 alpha). */
    public record Found(String version, int releaseType) {}

    public static String installed() {
        return ModList.get().getModContainerById(MDG.MODID).map(c -> c.getModInfo().getVersion().toString()).orElse("0");
    }

    public static String fetch(String url) throws Exception {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                .header("User-Agent", "MekanismDieselGenerators/" + installed() + " (update check)")
                .header("Accept", "application/json").GET().build();
        HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode() + " for " + url);
        return r.body();
    }

    /**
     * Newest file for this Minecraft version and loader, from a CurseForge file list ({@code {"data":[...]}}) or a
     * cfwidget answer ({@code {"files":[...]}}); null if none. Betas and alphas count only when the installed version
     * is not a release.
     */
    @Nullable
    public static Found newest(String json, boolean cfwidget, String mc, String loader, String installed) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonArray files = root.getAsJsonArray(cfwidget ? "files" : "data");
        if (files == null) return null;
        boolean installedIsRelease = !installed.contains("beta") && !installed.contains("alpha");
        Found best = null;
        for (JsonElement e : files) {
            JsonObject f = e.getAsJsonObject();
            String name = f.has(cfwidget ? "name" : "fileName") ? f.get(cfwidget ? "name" : "fileName").getAsString() : "";
            if (!name.startsWith(FILE_PREFIX) || !name.endsWith(".jar") || name.contains("-sources")) continue;
            if (!cfwidget && f.has("status") && f.get("status").getAsInt() != 4) continue;   // 4 = approved
            boolean mcOk = false, loaderOk = false;
            for (JsonElement gv : f.getAsJsonArray(cfwidget ? "versions" : "gameVersions")) {
                mcOk |= gv.getAsString().equals(mc);
                loaderOk |= gv.getAsString().equalsIgnoreCase(loader);
            }
            if (!mcOk || !loaderOk) continue;
            int type = cfwidget ? switch (f.has("type") ? f.get("type").getAsString() : "release") {
                case "beta" -> 2;
                case "alpha" -> 3;
                default -> 1;
            } : f.has("releaseType") ? f.get("releaseType").getAsInt() : 1;
            if (installedIsRelease && type != 1) continue;
            String version = name.substring(FILE_PREFIX.length(), name.length() - ".jar".length());
            if (best == null || isNewer(version, best.version())) best = new Found(version, type);
        }
        return best;
    }

    /** a > b, ignoring the "+mc1.20.1" build suffix. */
    public static boolean isNewer(String a, String b) {
        return new ComparableVersion(strip(a)).compareTo(new ComparableVersion(strip(b))) > 0;
    }

    private static String strip(String v) {
        int plus = v.indexOf('+');
        return plus < 0 ? v : v.substring(0, plus);
    }
}
