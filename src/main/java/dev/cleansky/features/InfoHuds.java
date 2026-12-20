package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.ScoreboardUtil;
import dev.cleansky.util.ServerTicks;
import dev.cleansky.util.TabList;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small info HUDs (user request, <b>not in the original</b>):
 * <ul>
 *   <li>Pet HUD: "Pet", "[Lvl N] Name" and the XP to the next level, read from the tab list's "Pet:" widget (the
 *       two lines below it). Islands whose tab list has no pet widget keep the last known pet (also saved over
 *       restarts); the chat lines "You summoned your …" / "Autopet equipped your …" / "You despawned your …" /
 *       "… leveled up to level N!" update it there (the XP line is then unknown until the widget is seen again).</li>
 *   <li>Ping / TPS HUD: your latency from the tab list and the server TPS counted from Hypixel's tick pings
 *       ({@link ServerTicks}).</li>
 * </ul>
 */
public final class InfoHuds {
    private static final Pattern SUMMON = Pattern.compile("(?:You summoned your|Autopet equipped your) (.+?)!");
    private static final Pattern DESPAWN = Pattern.compile("You despawned your (.+?)!");
    private static final Pattern LEVEL_UP = Pattern.compile("Your (.+?) leveled up to level (\\d+)!");
    private static long tabReadAt;

    private InfoHuds() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) {
                return;
            }
            String text = message.getString().replaceAll("\u00a7.", "").trim();
            Matcher m = SUMMON.matcher(text);
            Matcher lvl = LEVEL_UP.matcher(text);
            if (m.find()) {
                remember(m.group(1).replace(" VIEW RULE", ""), "");
            } else if (DESPAWN.matcher(text).find()) {
                remember("none", "");
            } else if (lvl.find()) {
                remember("[Lvl " + lvl.group(2) + "] " + lvl.group(1), "");
            }
        });
        MovableHud.register("pet_hud", "Pet HUD", (gw, gh) -> new int[] {4, gh - 92, 150, 30}, (ctx, delta) -> {
            if (!Config.get().petHud || !ScoreboardUtil.inSkyblock()) {
                return;
            }
            readTab();
            String pet = Config.get().petLast;
            if (pet == null || pet.isEmpty()) {
                return;
            }
            var font = Minecraft.getInstance().font;
            int y = ctx.guiHeight() - 92;
            ctx.text(font, "\u00a7e\u00a7lPet", 4, y, 0xFFFFFFFF);
            ctx.text(font, pet.equals("none") ? "\u00a78none" : "\u00a7f" + pet, 4, y + 10, 0xFFFFFFFF);
            String xp = Config.get().petLastXp;
            if (xp != null && !xp.isEmpty() && !pet.equals("none")) {
                ctx.text(font, (xp.contains("MAX") ? "\u00a7b" : "\u00a77") + xp, 4, y + 20, 0xFFFFFFFF);
            }
        });
        MovableHud.register("ping_tps", "Ping / TPS", (gw, gh) -> new int[] {4, gh - 58, 120, 10}, (ctx, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (!Config.get().pingTpsHud || mc.player == null || mc.getConnection() == null) {
                return;
            }
            PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            int ping = info == null ? -1 : info.getLatency();
            double tps = ServerTicks.tps();
            String p = ping < 0 ? "?" : (ping < 80 ? "\u00a7a" : ping < 180 ? "\u00a7e" : "\u00a7c") + ping + "ms";
            String t = tps < 0 ? "\u00a78?" : (tps >= 19 ? "\u00a7a" : tps >= 15 ? "\u00a7e" : "\u00a7c") + String.format("%.1f", tps);
            ctx.text(mc.font, "\u00a77Ping: " + p + " \u00a77TPS: " + t, 4, ctx.guiHeight() - 58, 0xFFFFFFFF);
        });
    }

    private static void readTab() {
        long now = System.currentTimeMillis();
        if (now - tabReadAt < 1000) {
            return;
        }
        tabReadAt = now;
        List<String> lines = TabList.lines();
        for (int i = 0; i < lines.size() - 1; i++) {
            if (!lines.get(i).startsWith("Pet:")) {
                continue;
            }
            String name = lines.get(i).length() > 4 ? lines.get(i).substring(4).trim() : "";
            int next = i + 1;
            if (name.isEmpty()) {
                name = lines.get(next++);
            }
            String xp = "";
            if (next < lines.size()) {
                String l = lines.get(next);
                if (l.contains("XP") || l.contains("MAX LEVEL") || l.matches(".*[\\d,.]+[kKmM]?/[\\d,.]+[kKmM]?.*")) {
                    xp = l;
                }
            }
            if (name.equalsIgnoreCase("None") || name.startsWith("No pet")) {
                name = "none";
            }
            remember(name, xp);
            return;
        }
    }

    private static void remember(String pet, String xp) {
        Config c = Config.get();
        if (!pet.equals(c.petLast) || !xp.equals(c.petLastXp)) {
            c.petLast = pet;
            c.petLastXp = xp;
            Config.save();
        }
    }
}
