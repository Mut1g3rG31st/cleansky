package dev.cleansky.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cleansky.Config;
import net.minecraft.client.Minecraft;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * THE ONLY NETWORK CODE IN CLEANSKY (exception approved by the user on 20.12.2026, for the Profile Viewer only).
 *
 * <p>Talks to exactly two hosts, both read-only GET requests:
 * <ul>
 *   <li>{@code api.mojang.com} – player name to UUID (public, no key, nothing about you is sent).</li>
 *   <li>{@code api.hypixel.net} – SkyBlock profiles of a UUID, with the Hypixel API key you entered in the
 *       settings ("Hypixel API key"), sent only in the {@code API-Key} header to api.hypixel.net.</li>
 * </ul>
 * Never sends anything else: no session, no token, no account or launcher files, no data about your game.
 * Requests only run when you use {@code /pv}. The audit allows network classes in this file only and checks
 * that it contains no other hosts.
 */
public final class HypixelApi {
    private static final String MOJANG = "https://api.mojang.com/users/profiles/minecraft/";
    private static final String HYPIXEL = "https://api.hypixel.net/v2/skyblock/profiles?uuid=";
    private static final Pattern KEY = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final Pattern NAME = Pattern.compile("^[A-Za-z0-9_]{1,16}$");
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private HypixelApi() {}

    public static boolean validKey(String key) {
        return key != null && KEY.matcher(key.trim()).matches();
    }

    public static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    /** Name → UUID without dashes (callback on the game thread; null on failure). */
    public static void uuid(String name, Consumer<String> done) {
        if (!validName(name)) {
            done.accept(null);
            return;
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(MOJANG + URLEncoder.encode(name, StandardCharsets.UTF_8)))
                .timeout(Duration.ofSeconds(10)).GET().build();
        CLIENT.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
            String id = null;
            if (err == null && res.statusCode() == 200) {
                try {
                    id = JsonParser.parseString(res.body()).getAsJsonObject().get("id").getAsString();
                } catch (RuntimeException ignored) {
                    // bad answer
                }
            }
            String result = id;
            Minecraft.getInstance().execute(() -> done.accept(result));
        });
    }

    /** SkyBlock profiles of a UUID (callback on the game thread with the JSON, or an error text). */
    public static void profiles(String uuid, Consumer<JsonObject> ok, Consumer<String> fail) {
        String key = Config.get().hypixelApiKey == null ? "" : Config.get().hypixelApiKey.trim();
        if (!validKey(key)) {
            fail.accept("No valid Hypixel API key set (/cs gui > Settings > Hypixel API key).");
            return;
        }
        if (!uuid.matches("^[0-9a-fA-F]{32}$")) {
            fail.accept("Invalid UUID.");
            return;
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(HYPIXEL + uuid))
                .timeout(Duration.ofSeconds(15)).header("API-Key", key).GET().build();
        CLIENT.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((res, err) -> {
            Minecraft mc = Minecraft.getInstance();
            if (err != null) {
                mc.execute(() -> fail.accept("Request failed: " + err.getClass().getSimpleName()));
                return;
            }
            try {
                JsonObject o = JsonParser.parseString(res.body()).getAsJsonObject();
                if (res.statusCode() == 200 && o.has("success") && o.get("success").getAsBoolean()) {
                    mc.execute(() -> ok.accept(o));
                } else {
                    String cause = o.has("cause") ? o.get("cause").getAsString() : "HTTP " + res.statusCode();
                    mc.execute(() -> fail.accept("Hypixel API: " + cause));
                }
            } catch (RuntimeException e) {
                mc.execute(() -> fail.accept("Hypixel API: bad answer (HTTP " + res.statusCode() + ")"));
            }
        });
    }
}
