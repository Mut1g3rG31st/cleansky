package dev.cleansky.features.dungeons;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.dungeons.map.DungeonMap;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Team summary (user request, <b>not in the original</b>): after a dungeon run one chat line per player with rooms, secrets, crypts,
 * deaths, terminals, levers and devices. Deaths, terminals, levers and devices come from the chat, which names the player (formats
 * checked against Odin, only the texts). A cleared room counts for everyone in it when its checkmark appears.
 * <b>Secrets are an estimate</b>: the server only tells the team's number, so each new one is split between the players who are in a room that
 * isn't completely done. A crypt goes to the player closest to the Crypt Undead that vanished; what fits nobody is
 * listed as unassigned. Only visible to you, sends nothing.
 */
public final class TeamSummary {
    private static final Pattern DEATH = Pattern.compile("^\u2620 (\\w{1,16}) .*became a ghost\\.?$");
    private static final Pattern DONE = Pattern.compile("^(\\w{1,16}) (?:activated|completed) a (terminal|lever|device)! \\(\\d+/\\d+\\)$");
    private static final Pattern END = Pattern.compile("^\\s*(?:\u2620 Defeated .+ in .+|Team Score: \\d+.*)$");
    private static final long CRYPT_MS = 4000;
    /** A bigger jump means we missed something (rejoined), nobody gets it. */
    private static final int MOST_AT_ONCE = 5;

    static final class Stats {
        final String name;
        String cls = "";
        int rooms;
        int solo;
        double secrets;
        int crypts;
        int deaths;
        int terminals;
        int levers;
        int devices;

        Stats(String name) {
            this.name = name;
        }
    }

    private static final Map<String, Stats> players = new LinkedHashMap<>();
    private static final Map<Integer, Vec3> undead = new HashMap<>();
    private static final List<double[]> vanished = new ArrayList<>(); // x, y, z, time
    private static List<String> last = List.of();
    private static Object world;
    private static int secrets;
    private static int crypts;
    private static double lostSecrets;
    private static int lostCrypts;
    private static int ticks;
    private static int showIn;
    private static boolean shown;

    private TeamSummary() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Config.get().teamSummary && ScoreboardUtil.inDungeon()) {
                onMessage(message.getString().replaceAll("\u00a7.", ""));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(TeamSummary::tick);
    }

    private static void reset() {
        players.clear();
        undead.clear();
        vanished.clear();
        secrets = 0;
        crypts = 0;
        lostSecrets = 0;
        lostCrypts = 0;
        showIn = 0;
        shown = false;
    }

    private static Stats of(String name) {
        Minecraft mc = Minecraft.getInstance();
        String real = name.equals("You") && mc.player != null ? mc.player.getGameProfile().name() : name;
        return players.computeIfAbsent(real.toLowerCase(Locale.ROOT), k -> new Stats(real));
    }

    static void onMessage(String text) {
        Matcher m = DEATH.matcher(text.trim());
        if (m.matches()) {
            of(m.group(1)).deaths++;
            return;
        }
        m = DONE.matcher(text.trim());
        if (m.matches()) {
            Stats s = of(m.group(1));
            switch (m.group(2)) {
                case "terminal" -> s.terminals++;
                case "lever" -> s.levers++;
                default -> s.devices++;
            }
        } else if (!shown && END.matcher(text).matches()) {
            shown = true;
            showIn = 40; // after the server's own summary
        }
    }

    private static void tick(Minecraft mc) {
        if (mc.level != world) {
            if (showIn > 0) {
                show();
            }
            world = mc.level;
            reset();
        }
        if (!Config.get().teamSummary || mc.player == null || mc.level == null || !ScoreboardUtil.inDungeon()) {
            return;
        }
        if (showIn > 0 && --showIn == 0) {
            show();
        }
        if (++ticks % 5 != 0 || shown) {
            return;
        }
        for (var row : LeapOverlay.party()) {
            Stats s = of(row.name());
            if (!row.cls().equals("DEAD") && !row.cls().equals("EMPTY")) {
                s.cls = row.cls();
            }
        }
        trackUndead(mc);
        counts(DungeonScore.secrets(), DungeonScore.crypts(), DungeonMap.playersWhereSecretsLeft());
    }

    private static void trackUndead(Minecraft mc) {
        long now = System.currentTimeMillis();
        Map<Integer, Vec3> seen = new HashMap<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            String name = e.getCustomName() != null ? e.getCustomName().getString() : e.getName().getString();
            if (name.contains("Crypt Undead")) {
                seen.put(e.getId(), e.position());
            }
        }
        undead.forEach((id, at) -> {
            if (!seen.containsKey(id)) {
                vanished.add(new double[] {at.x, at.y, at.z, now});
            }
        });
        undead.clear();
        undead.putAll(seen);
        vanished.removeIf(v -> now - v[3] > CRYPT_MS);
    }

    /** New team numbers from the tab list. @param near who stands where secrets are left */
    static void counts(int newSecrets, int newCrypts, Collection<String> near) {
        int more = newSecrets - secrets;
        if (more > 0) {
            if (near.isEmpty() || more > MOST_AT_ONCE) {
                lostSecrets += more;
            } else {
                near.forEach(n -> of(n).secrets += (double) more / near.size());
            }
        }
        secrets = Math.max(secrets, newSecrets);
        for (; crypts < newCrypts; crypts++) {
            String who = cryptKiller();
            if (who == null) {
                lostCrypts++;
            } else {
                of(who).crypts++;
            }
        }
    }

    private static String cryptKiller() {
        Minecraft mc = Minecraft.getInstance();
        if (vanished.isEmpty() || mc.level == null) {
            return null;
        }
        double[] v = vanished.removeFirst();
        // the name tag and the mob are two entities at the same place
        vanished.removeIf(o -> Math.abs(o[0] - v[0]) + Math.abs(o[2] - v[2]) < 1.5);
        String best = null;
        double distance = 20 * 20;
        for (var p : mc.level.players()) {
            String name = p.getGameProfile().name();
            double d = p.distanceToSqr(v[0], v[1], v[2]);
            if (d < distance && players.containsKey(name.toLowerCase(Locale.ROOT))) {
                distance = d;
                best = name;
            }
        }
        return best;
    }

    /** A checkmark appeared on the map. @param inside who was in the room */
    public static void roomCleared(Collection<String> inside) {
        if (!Config.get().teamSummary || shown) {
            return;
        }
        for (String n : inside) {
            Stats s = of(n);
            s.rooms++;
            if (inside.size() == 1) {
                s.solo++;
            }
        }
    }

    private static void show() {
        showIn = 0;
        last = lines(ScoreboardUtil.dungeonFloor() == 7);
        again();
    }

    /** The last summary once more ({@code /cs team}). */
    public static void again() {
        if (last.isEmpty()) {
            Chat.info("\u00a7cNo finished dungeon run yet (setting \"Team summary\" must be on).");
        }
        last.forEach(Chat::info);
    }

    static List<String> lines(boolean f7) {
        if (players.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        out.add("\u00a76\u00a7lTeam summary \u00a77(secrets are estimated)");
        for (Stats s : players.values()) {
            String line = "\u00a7b" + s.name + (s.cls.isEmpty() ? "" : " \u00a78(" + s.cls.charAt(0) + s.cls.substring(1).toLowerCase(Locale.ROOT) + ")")
                    + part("Rooms", "\u00a7a" + s.rooms + (s.solo > 0 ? " \u00a78(" + s.solo + " solo)" : ""))
                    + part("Secrets", "\u00a7a~" + Math.round(s.secrets)) + part("Crypts", "\u00a7a" + s.crypts)
                    + part("Died", (s.deaths > 0 ? "\u00a7c" : "\u00a7a") + s.deaths);
            if (f7) {
                line += part("Terms", "\u00a7a" + s.terminals) + part("Levers", "\u00a7a" + s.levers) + part("Devices", "\u00a7a" + s.devices);
            }
            out.add(line);
        }
        if (Math.round(lostSecrets) > 0 || lostCrypts > 0) {
            out.add("\u00a78Unassigned: " + Math.round(lostSecrets) + " secrets, " + lostCrypts + " crypts");
        }
        return out;
    }

    private static String part(String name, String value) {
        return " \u00a77" + name + " " + value;
    }
}
