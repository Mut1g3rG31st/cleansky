package dev.cleansky.features.dungeons;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.authlib.properties.Property;
import dev.cleansky.Config;
import dev.cleansky.render.Esp;
import dev.cleansky.render.EspColor;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.DungeonState;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Blood Camp Helper: highlights predicted Blood mob spawn positions with a countdown. Port of the
 * reference mod's BloodCampHelper + BloodSpawnPrediction: The Watcher is found by its head skin,
 * blood mob heads (armour stands within 20 blocks of him) by theirs; from the first movement of a
 * head the endpoint is predicted (16.1 blocks / 3.9 s in the first wave, 11.9 blocks / 1.9 s after
 * "Let's see how you can handle this."). Box 1x1 at +1.5..2.5, outline 0.02, not through walls;
 * timer text "%.1fs" at +2.7, scale 1.2.
 *
 * <p>Difference: the original decodes the head's texture property (Base-64 + JSON) to get the skin
 * hash. CleanSky never decodes anything: the Base-64 forms of the 32 known hashes were computed in
 * advance (all three byte alignments, file blood-camp-skin-patterns.json) and are searched for in
 * the property text. Same result for these skins, no Base-64 code in the mod.
 */
public final class BloodCampHelper {
    private static final String WATCHER_LINE = "[BOSS] The Watcher: Let's see how you can handle this.";

    /** Prediction for one head (the original's BloodSpawnPrediction). */
    private static final class Prediction {
        final Vec3 start;
        final double distance;
        final long spawnAt;
        Vec3 endpoint;
        Vec3 previous;
        long updatedAt;

        Prediction(Vec3 start, long startedAt, boolean firstWave) {
            this.start = start;
            this.distance = firstWave ? 16.1 : 11.9;
            this.spawnAt = startedAt + (firstWave ? 3900 : 1900);
            this.updatedAt = startedAt;
        }

        void update(Vec3 position, long now) {
            Vec3 movement = position.subtract(start);
            if (movement.lengthSqr() < 1.0E-8) {
                return;
            }
            previous = endpoint;
            endpoint = start.add(movement.normalize().scale(distance));
            updatedAt = now;
        }

        Spawn snapshot() {
            return endpoint == null ? null : new Spawn(previous != null ? previous : endpoint, endpoint, updatedAt, spawnAt);
        }
    }

    private record Spawn(Vec3 previous, Vec3 endpoint, long updatedAt, long spawnAt) {
        Vec3 position(long now) {
            return previous.lerp(endpoint, Mth.clamp((now - updatedAt) / 100.0, 0.0, 1.0));
        }

        double remaining(long now) {
            return Math.max(spawnAt - now, 0L) / 1000.0;
        }

        boolean expired(long now) {
            return now > spawnAt + 400;
        }
    }

    private static final class Head {
        Vec3 position;
        Prediction prediction;

        Head(Vec3 position) {
            this.position = position;
        }
    }

    private static Map<String, List<String>> patterns;
    private static ClientLevel level;
    private static Zombie watcher;
    private static boolean firstWave = true;
    private static final Map<Integer, Head> heads = new LinkedHashMap<>();
    private static final WeakHashMap<ResolvableProfile, String> categories = new WeakHashMap<>();
    private static volatile List<Spawn> visible = List.of();

    private BloodCampHelper() {}

    public static void init() {
        ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> reset());
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> reset());
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> onChat(message.getString()));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> onChat(message.getString()));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (level != mc.level) {
                reset();
                level = mc.level;
            }
            if (!active()) {
                heads.clear();
                visible = List.of();
                watcher = null;
            } else {
                update();
            }
        });
        WorldRender.register(BloodCampHelper::render);
        WorldText.register(BloodCampHelper::texts);
    }

    private static boolean active() {
        return Config.get().bloodCampHelperEnabled && ScoreboardUtil.inDungeon() && !DungeonState.inBoss();
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    private static void reset() {
        watcher = null;
        heads.clear();
        categories.clear();
        visible = List.of();
        firstWave = true;
        level = null;
    }

    private static void onChat(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (level != mc.level) {
            reset();
            level = mc.level;
        }
        if (ScoreboardUtil.inDungeon()
                && message.replaceAll("(?i)\u00a7[0-9A-FK-OR]", "").trim().equals(WATCHER_LINE)) {
            firstWave = false;
        }
    }

    // ---- skins -----------------------------------------------------------------------------

    private static void loadPatterns() {
        if (patterns != null) {
            return;
        }
        Map<String, List<String>> out = new HashMap<>();
        InputStream in = BloodCampHelper.class.getResourceAsStream("/assets/cleansky/dungeons/blood-camp-skin-patterns.json");
        if (in == null) {
            throw new IllegalStateException("Missing built-in blood camp skin list");
        }
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (var cat : JsonParser.parseReader(r).getAsJsonObject().entrySet()) {
                List<String> list = new ArrayList<>();
                for (var hash : cat.getValue().getAsJsonObject().entrySet()) {
                    for (JsonElement p : hash.getValue().getAsJsonArray()) {
                        list.add(p.getAsString());
                    }
                }
                out.put(cat.getKey(), List.copyOf(list));
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Broken built-in blood camp skin list", ex);
        }
        patterns = out;
    }

    /** "watcher", "mobs" or "" for a player head with one of the known skins. */
    private static String category(ItemStack stack) {
        if (stack.getItem() != Items.PLAYER_HEAD) {
            return "";
        }
        ResolvableProfile profile = stack.get(DataComponents.PROFILE);
        if (profile == null) {
            return "";
        }
        String cached = categories.get(profile);
        if (cached != null) {
            return cached;
        }
        String result = "";
        Property textures = profile.partialProfile().properties().get("textures").stream().findFirst().orElse(null);
        if (textures != null && textures.value() != null) {
            loadPatterns();
            outer:
            for (var e : patterns.entrySet()) {
                for (String p : e.getValue()) {
                    if (textures.value().contains(p)) {
                        result = e.getKey();
                        break outer;
                    }
                }
            }
        }
        categories.put(profile, result);
        return result;
    }

    // ---- tick ------------------------------------------------------------------------------

    private static void update() {
        ClientLevel world = level;
        if (world == null) {
            return;
        }
        List<Entity> entities = new ArrayList<>();
        world.entitiesForRendering().forEach(entities::add);
        Zombie eye = watcher != null && watcher.isAlive() && !watcher.isRemoved() ? watcher : null;
        if (eye == null) {
            for (Entity e : entities) {
                if (e instanceof Zombie z && category(z.getItemBySlot(EquipmentSlot.HEAD)).equals("watcher")) {
                    eye = z;
                    break;
                }
            }
        }
        watcher = eye;
        if (eye == null) {
            heads.clear();
            visible = List.of();
            return;
        }
        long now = now();
        Set<Integer> live = new HashSet<>();
        for (Entity e : entities) {
            if (!(e instanceof ArmorStand stand) || !stand.isAlive() || stand.distanceToSqr(eye) > 400.0) {
                continue;
            }
            if (!category(stand.getItemBySlot(EquipmentSlot.HEAD)).equals("mobs")) {
                continue;
            }
            live.add(stand.getId());
            Vec3 position = stand.position();
            Head head = heads.computeIfAbsent(stand.getId(), id -> new Head(position));
            if (position.distanceToSqr(head.position) > 1.0E-8) {
                if (head.prediction == null) {
                    head.prediction = new Prediction(position, now, firstWave);
                }
                head.prediction.update(position, now);
                head.position = position;
            }
        }
        heads.keySet().retainAll(live);
        List<Spawn> out = new ArrayList<>();
        for (Head h : heads.values()) {
            Spawn s = h.prediction != null ? h.prediction.snapshot() : null;
            if (s != null && !s.expired(now)) {
                out.add(s);
            }
        }
        visible = List.copyOf(out);
    }

    // ---- render ----------------------------------------------------------------------------

    private static void render(WorldRender.Frame frame) {
        if (!active()) {
            return;
        }
        int rgb = EspColor.rgb(Config.get().bloodCampBoxColor);
        float r = (rgb >> 16 & 0xFF) / 255F;
        float g = (rgb >> 8 & 0xFF) / 255F;
        float b = (rgb & 0xFF) / 255F;
        long now = now();
        for (Spawn s : visible) {
            if (s.expired(now)) {
                continue;
            }
            Vec3 p = s.position(now);
            AABB box = new AABB(p.x - 0.5, p.y + 1.5, p.z - 0.5, p.x + 0.5, p.y + 2.5, p.z + 0.5);
            Esp.box(frame, box, r, g, b, 0F, 1F, false, 0.02F, true);
        }
    }

    private static List<WorldText.Text> texts() {
        if (!active()) {
            return List.of();
        }
        long now = now();
        int color = 0xFF000000 | EspColor.rgb(Config.get().bloodCampTimerColor);
        List<WorldText.Text> out = new ArrayList<>();
        for (Spawn s : visible) {
            if (!s.expired(now)) {
                Vec3 p = s.position(now);
                out.add(WorldText.timer(String.format(Locale.ROOT, "%.1fs", s.remaining(now)), p.x, p.y + 2.7, p.z, 1.2F, color));
            }
        }
        return out;
    }
}
