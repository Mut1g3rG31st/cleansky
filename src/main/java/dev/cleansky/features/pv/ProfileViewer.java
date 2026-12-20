package dev.cleansky.features.pv;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.cleansky.Chat;
import dev.cleansky.net.HypixelApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Profile Viewer (user request, <b>not in the original</b>; like NEU/SkyHanni's /pv): {@code /pv [name]} loads a
 * player's SkyBlock profiles from the Hypixel API ({@link HypixelApi}, your own API key) and shows SkyBlock level,
 * purse, bank, fairy souls, skills, Catacombs and classes, slayers. Online players' UUIDs come from the tab
 * list, others from Mojang. Tabs: overview, inventories (inventory, armor/equipment, ender chest, backpacks,
 * wardrobe, accessory bag, vault, bags – only if the player's inventory API is on), pets with levels, dungeon
 * floors, mining/slayer details ({@link PvData}). No networth (would need live prices).
 */
public final class ProfileViewer {
    static final String[] SKILLS = {"combat", "mining", "farming", "foraging", "fishing", "enchanting", "alchemy",
            "taming", "carpentry", "runecrafting", "social", "hunting"};
    static final String[] CLASSES = {"healer", "mage", "berserk", "archer", "tank"};
    static final String[] SLAYERS = {"zombie", "spider", "wolf", "enderman", "blaze", "vampire"};
    static final String[] SLAYER_NAMES = {"Revenant", "Tarantula", "Sven", "Voidgloom", "Inferno", "Riftstalker"};

    /** One profile, already evaluated. */
    record Profile(String name, boolean selected, String gameMode, double sbLevel, double purse, double bank,
                   int fairySouls, Map<String, Double> skills, double catacombs, Map<String, Double> classes,
                   String selectedClass, Map<String, double[]> slayers, PvData data) {}

    private static boolean loading;

    private ProfileViewer() {}

    /** Registers /pv [name] (same as /cs pv). */
    public static void init() {
        net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register((d, ctx) ->
                d.register(net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("pv")
                        .executes(c -> {
                            open(null);
                            return 1;
                        })
                        .then(net.fabricmc.fabric.api.client.command.v2.ClientCommands
                                .argument("player", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((c, b) -> {
                                    Minecraft mc = Minecraft.getInstance();
                                    if (mc.getConnection() != null) {
                                        for (PlayerInfo i : mc.getConnection().getOnlinePlayers()) {
                                            if (i.getProfile().id().version() == 4
                                                    && i.getProfile().name().toLowerCase().startsWith(b.getRemainingLowerCase())) {
                                                b.suggest(i.getProfile().name());
                                            }
                                        }
                                    }
                                    return b.buildFuture();
                                })
                                .executes(c -> {
                                    open(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "player"));
                                    return 1;
                                }))));
    }

    public static void open(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (loading) {
            Chat.info("\u00a77Still loading the last profile...");
            return;
        }
        String player = name == null || name.isBlank() ? mc.getUser().getName() : name.trim();
        if (!HypixelApi.validName(player)) {
            Chat.info("\u00a7cInvalid player name.");
            return;
        }
        loading = true;
        Chat.info("\u00a77Loading SkyBlock profiles of \u00a7f" + player + "\u00a77...");
        String online = onlineUuid(player);
        if (online != null) {
            load(player, online);
        } else {
            HypixelApi.uuid(player, id -> {
                if (id == null) {
                    loading = false;
                    Chat.info("\u00a7cPlayer \"" + player + "\" not found.");
                } else {
                    load(player, id);
                }
            });
        }
    }

    private static String onlineUuid(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) {
            return null;
        }
        PlayerInfo info = mc.getConnection().getPlayerInfoIgnoreCase(name);
        if (info == null || info.getProfile().id().version() != 4) {
            return null;
        }
        return info.getProfile().id().toString().replace("-", "");
    }

    private static void load(String name, String uuid) {
        HypixelApi.profiles(uuid, json -> {
            loading = false;
            List<Profile> profiles = parse(json, uuid);
            if (profiles.isEmpty()) {
                Chat.info("\u00a7c" + name + " has no SkyBlock profiles (or the API settings hide them).");
                return;
            }
            Minecraft.getInstance().gui.setScreen(new ProfileViewerScreen(name, uuid, profiles));
        }, err -> {
            loading = false;
            Chat.info("\u00a7c" + err);
        });
    }

    private static JsonObject obj(JsonObject o, String... path) {
        JsonObject cur = o;
        for (String p : path) {
            if (cur == null || !cur.has(p) || !cur.get(p).isJsonObject()) {
                return null;
            }
            cur = cur.getAsJsonObject(p);
        }
        return cur;
    }

    private static double num(JsonObject o, String key) {
        if (o == null || !o.has(key) || !o.get(key).isJsonPrimitive()) {
            return 0;
        }
        try {
            return o.get(key).getAsDouble();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    static List<Profile> parse(JsonObject json, String uuid) {
        List<Profile> out = new ArrayList<>();
        if (!json.has("profiles") || !json.get("profiles").isJsonArray()) {
            return out;
        }
        for (JsonElement el : json.getAsJsonArray("profiles")) {
            JsonObject p = el.getAsJsonObject();
            JsonObject m = obj(p, "members", uuid);
            if (m == null) {
                continue;
            }
            JsonObject exp = obj(m, "player_data", "experience");
            Map<String, Double> skills = new LinkedHashMap<>();
            for (String s : SKILLS) {
                skills.put(s, Leveling.skill(s, num(exp, "SKILL_" + s.toUpperCase())));
            }
            JsonObject dungeons = obj(m, "dungeons");
            double cata = Leveling.skill("catacombs", num(obj(m, "dungeons", "dungeon_types", "catacombs"), "experience"));
            Map<String, Double> classes = new LinkedHashMap<>();
            for (String c : CLASSES) {
                classes.put(c, Leveling.skill("catacombs", num(obj(m, "dungeons", "player_classes", c), "experience")));
            }
            String selClass = dungeons != null && dungeons.has("selected_dungeon_class")
                    ? dungeons.get("selected_dungeon_class").getAsString() : "";
            Map<String, double[]> slayers = new LinkedHashMap<>();
            for (String s : SLAYERS) {
                double xp = num(obj(m, "slayer", "slayer_bosses", s), "xp");
                slayers.put(s, new double[] {Leveling.slayer(s, xp), xp});
            }
            out.add(new Profile(
                    p.has("cute_name") ? p.get("cute_name").getAsString() : "?",
                    p.has("selected") && p.get("selected").getAsBoolean(),
                    p.has("game_mode") ? p.get("game_mode").getAsString() : "",
                    num(obj(m, "leveling"), "experience") / 100.0,
                    num(obj(m, "currencies"), "coin_purse"),
                    num(obj(p, "banking"), "balance"),
                    (int) num(obj(m, "fairy_soul"), "total_collected"),
                    skills, cata, classes, selClass, slayers, new PvData(m)));
        }
        out.sort((a, b) -> Boolean.compare(b.selected(), a.selected()));
        return out;
    }
}
