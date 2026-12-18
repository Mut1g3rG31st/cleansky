package dev.cleansky.features.skyblockpack;

import com.google.common.collect.ImmutableMultimap;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import dev.cleansky.Chat;
import dev.cleansky.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ResolvableProfile;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Skyblock Pack Disabler: while Hypixel's SkyBlock resource pack is loaded, SkyBlock items keep
 * their old (pre-pack) look. The pack gives items a {@code hypixel_skyblock:...} item model; this
 * swaps it for the vanilla model from the bundled item list (the reference mod's items.json, 8411
 * items, including head textures), with the same special cases (quiver arrow, katana cooldown,
 * Terminator attunement). Optional: vanilla text colors (removes the pack's color shader hook) and
 * the vanilla tooltip frame. {@code /cs pack vanilla|hypixel} sets a per-item override for the held
 * item. Port of the reference mod's SkyblockPack/SkyblockPackRules/SkyblockColorPreprocessor.
 *
 * <p>Simplification: the reference mod also has a "pack cache" that downloads the pack itself over
 * HTTP, tells the server it is loaded, and keeps it on disk for the next start. That part is left
 * out (no network code in CleanSky) - Minecraft downloads and loads Hypixel's pack as usual.
 */
public final class SkyblockPack {
    private static final Set<String> KATANAS = Set.of("VOIDEDGE_KATANA", "VORPAL_KATANA", "ATOMSPLIT_KATANA");
    private static final List<String> ATTUNEMENT_SWORDS = List.of(
            "minecraft:stone_sword", "minecraft:golden_sword", "minecraft:iron_sword", "minecraft:diamond_sword");

    private record LegacyItem(Identifier model, String texture) {}
    private record Facts(CustomData data, String id, boolean quiver, int attunement) {}

    private static Map<String, LegacyItem> items;
    private static final Map<String, ResolvableProfile> profiles = new ConcurrentHashMap<>();
    private static final Map<ItemStack, Facts> factsCache = Collections.synchronizedMap(new WeakHashMap<>());
    private static String overridesSource;
    private static Map<String, Boolean> overrides = Map.of();
    private static List<Boolean> resourceSettings;

    /** Server-pack state, updated by SkyblockPackPacketsMixin (read only, nothing is sent). */
    private static boolean serverPack;
    private static UUID packId;

    private SkyblockPack() {}

    public static void init() {
        onConfigChanged();
    }

    public static boolean enabled() {
        return Config.get().skyblockPackEnabled;
    }

    public static boolean vanillaColors() {
        return enabled() && Config.get().skyblockPackVanillaColors;
    }

    public static boolean vanillaTooltip() {
        return enabled() && Config.get().skyblockPackVanillaTooltip;
    }

    public static boolean hasServerPack() {
        return serverPack;
    }

    // ------------------------------------------------------------------ server pack tracking

    /** Same URL rule as the original: https, (sub)domain of hypixel.net, port 443, path contains "SkyBlock". */
    static boolean isSkyblockPackUrl(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("https://")) {
            return false;
        }
        String rest = raw.substring("https://".length());
        int slash = rest.indexOf('/');
        String authority = slash < 0 ? rest : rest.substring(0, slash);
        String path = slash < 0 ? "" : rest.substring(slash);
        int q = path.indexOf('?');
        if (q >= 0) {
            path = path.substring(0, q);
        }
        if (authority.contains("@")) {
            return false;
        }
        String host = authority.toLowerCase(Locale.ROOT);
        int colon = host.indexOf(':');
        if (colon >= 0) {
            if (!host.substring(colon + 1).equals("443")) {
                return false;
            }
            host = host.substring(0, colon);
        }
        return (host.equals("hypixel.net") || host.endsWith(".hypixel.net"))
                && path.toLowerCase(Locale.ROOT).contains("skyblock");
    }

    public static void onPackPush(String url, UUID id) {
        if (isSkyblockPackUrl(url)) {
            Minecraft.getInstance().execute(() -> {
                serverPack = true;
                packId = id;
            });
        }
    }

    public static void onPackPop(Optional<UUID> id) {
        Minecraft.getInstance().execute(() -> {
            if (id.isEmpty() || id.get().equals(packId)) {
                serverPack = false;
                packId = null;
            }
        });
    }

    public static void onDisconnect() {
        Minecraft.getInstance().execute(() -> {
            serverPack = false;
            packId = null;
        });
    }

    /** Like the original: a resource reload when a pack setting changes while Hypixel's pack is active. */
    public static void onConfigChanged() {
        Config c = Config.get();
        List<Boolean> next = List.of(enabled(), c.skyblockPackVanillaColors, c.skyblockPackVanillaTooltip);
        List<Boolean> previous = resourceSettings;
        resourceSettings = next;
        if (previous != null && !previous.equals(next) && hasServerPack()) {
            Minecraft.getInstance().execute(() -> Minecraft.getInstance().reloadResourcePacks());
        }
    }

    // ------------------------------------------------------------------ item facts

    private static synchronized Map<String, LegacyItem> items() {
        if (items == null) {
            Map<String, LegacyItem> map = new HashMap<>();
            try (InputStream in = SkyblockPack.class.getResourceAsStream("/assets/cleansky/skyblock-pack/items.json")) {
                if (in != null) {
                    JsonObject root = JsonParser.parseReader(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))).getAsJsonObject();
                    for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                        try {
                            JsonObject item = e.getValue().getAsJsonObject();
                            Identifier model = Identifier.tryParse(item.get("model").getAsString());
                            if (model == null) {
                                continue;
                            }
                            JsonElement tex = item.get("texture");
                            map.put(e.getKey(), new LegacyItem(model, tex == null || tex.isJsonNull() ? null : tex.getAsString()));
                        } catch (RuntimeException ignored) {
                            // skip malformed entry, like the original
                        }
                    }
                }
            } catch (Exception ignored) {
                // bundled file missing or unreadable: no replacements
            }
            items = map;
        }
        return items;
    }

    private static Facts facts(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        Facts cached = factsCache.get(stack);
        if (cached != null && cached.data() == data) {
            return cached;
        }
        CompoundTag root = data != null ? data.copyTag() : null;
        CompoundTag tag = null;
        if (root != null) {
            tag = !root.getStringOr("id", "").isEmpty() || root.contains("quiver_arrow") ? root : root.getCompoundOrEmpty("ExtraAttributes");
        }
        String id = (tag != null ? tag.getStringOr("id", "") : "").replace(':', '-');
        boolean quiver = tag != null && tag.contains("quiver_arrow");
        int attunement = tag != null ? tag.getIntOr("td_attune_mode", -1) : -1;
        Facts facts = new Facts(data, id, quiver, attunement);
        factsCache.put(stack, facts);
        return facts;
    }

    private static Map<String, Boolean> overrides() {
        String json = Config.get().skyblockPackOverridesJson;
        if (!java.util.Objects.equals(overridesSource, json)) {
            Map<String, Boolean> parsed = new HashMap<>();
            try {
                for (Map.Entry<String, JsonElement> e : JsonParser.parseString(json).getAsJsonObject().entrySet()) {
                    JsonElement v = e.getValue();
                    if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean()) {
                        parsed.put(e.getKey(), v.getAsBoolean());
                    }
                }
            } catch (RuntimeException ignored) {
                parsed.clear();
            }
            overrides = parsed;
            overridesSource = json;
        }
        return overrides;
    }

    /** Original SkyblockPackRules.vanilla: enabled and (override, else "pre-pack items" setting). */
    private static boolean replace(String id) {
        Boolean override = overrides().get(id);
        return enabled() && (override != null ? override : Config.get().skyblockPackPreItems);
    }

    private static String stateModel(String id, boolean quiver, int attunement, boolean cooldown) {
        if (quiver && attunement == -1) {
            return "minecraft:arrow";
        }
        if (KATANAS.contains(id)) {
            return cooldown ? "minecraft:golden_sword" : "minecraft:diamond_sword";
        }
        if (attunement >= 0 && attunement < 4) {
            return ATTUNEMENT_SWORDS.get(attunement);
        }
        return null;
    }

    // ------------------------------------------------------------------ mixin hooks

    /** Called for every {@code stack.get(...)} result in ItemModelResolver; only touches hypixel_skyblock item models. */
    public static Object model(Object original, ItemStack stack) {
        if (!(original instanceof Identifier model) || !enabled() || stack.isEmpty()
                || !model.getNamespace().equals("hypixel_skyblock")) {
            return original;
        }
        Facts f = facts(stack);
        String id = f.id();
        if (!replace(id)) {
            return original;
        }
        boolean cooldown = false;
        if (KATANAS.contains(id)) {
            LocalPlayer player = Minecraft.getInstance().player;
            cooldown = player != null && player.getCooldowns().isOnCooldown(stack);
        }
        String state = stateModel(id, f.quiver(), f.attunement(), cooldown);
        if (state != null) {
            return Identifier.parse(state);
        }
        LegacyItem legacy = items().get(id);
        if (legacy != null) {
            return legacy.model();
        }
        return !id.isEmpty() && Boolean.TRUE.equals(overrides().get(id)) ? BuiltInRegistries.ITEM.getKey(stack.getItem()) : original;
    }

    /** Player-head profile for SkyBlock heads whose pack model was replaced (texture from the item list). */
    public static Object profile(Object original, ItemStack stack) {
        if (original != null || !enabled() || stack.isEmpty()) {
            return original;
        }
        Identifier model = stack.get(DataComponents.ITEM_MODEL);
        if (model == null || !model.getNamespace().equals("hypixel_skyblock")) {
            return original;
        }
        String id = facts(stack).id();
        if (!replace(id)) {
            return original;
        }
        LegacyItem legacy = items().get(id);
        String texture = legacy != null ? legacy.texture() : null;
        if (texture == null || texture.isBlank()) {
            return original;
        }
        return profiles.computeIfAbsent(id, key -> {
            UUID uuid = UUID.nameUUIDFromBytes(("cleansky:skyblock-pack:" + texture).getBytes(StandardCharsets.UTF_8));
            return ResolvableProfile.createResolved(new GameProfile(uuid, "CleanSky",
                    new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", texture)))));
        });
    }

    // ------------------------------------------------------------------ /cs pack vanilla|hypixel

    public static int held(boolean vanilla) {
        LocalPlayer player = Minecraft.getInstance().player;
        ItemStack stack = player != null ? player.getMainHandItem() : ItemStack.EMPTY;
        if (stack.isEmpty()) {
            Chat.info("\u00a7cHold a SkyBlock item first.");
            return 0;
        }
        String id = facts(stack).id();
        if (id.isBlank()) {
            Chat.info("\u00a7cThis item has no SkyBlock item ID.");
            return 0;
        }
        Map<String, Boolean> values = new HashMap<>(overrides());
        values.put(id, vanilla);
        JsonObject json = new JsonObject();
        values.forEach(json::addProperty);
        Config.get().skyblockPackOverridesJson = json.toString();
        Config.save();
        Chat.info("\u00a7aSkyblock Pack: \u00a77Held item set to " + (vanilla ? "vanilla" : "Hypixel") + "."
                + (!enabled() ? " \u00a77Enable the pack disabler to apply it." : ""));
        return 1;
    }
}
