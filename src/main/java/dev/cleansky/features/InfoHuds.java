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
 *   <li>Pet HUD: your active pet, from the tab list's "Pet:" widget or the chat lines "You summoned your …" /
 *       "Autopet equipped your …" / "You despawned your …".</li>
 *   <li>Ping / TPS HUD: your latency from the tab list and the server TPS counted from Hypixel's tick pings
 *       ({@link ServerTicks}).</li>
 * </ul>
 */
public final class InfoHuds {
    private static final Pattern SUMMON = Pattern.compile("(?:You summoned your|Autopet equipped your) (.+?)!");
    private static final Pattern DESPAWN = Pattern.compile("You despawned your (.+?)!");
    private static String chatPet;
    private static String tabPet;
    private static long tabReadAt;

    private InfoHuds() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) {
                return;
            }
            String text = message.getString().replaceAll("\u00a7.", "").trim();
            Matcher m = SUMMON.matcher(text);
            if (m.find()) {
                chatPet = m.group(1).replace(" VIEW RULE", "");
            } else if (DESPAWN.matcher(text).find()) {
                chatPet = "none";
            }
        });
        MovableHud.register("pet_hud", "Pet HUD", (gw, gh) -> new int[] {4, gh - 70, 140, 10}, (ctx, delta) -> {
            if (!Config.get().petHud || !ScoreboardUtil.inSkyblock()) {
                return;
            }
            String pet = pet();
            if (pet == null) {
                return;
            }
            ctx.text(Minecraft.getInstance().font, "\u00a77Pet: \u00a7f" + pet, 4, ctx.guiHeight() - 70, 0xFFFFFFFF);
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

    private static String pet() {
        long now = System.currentTimeMillis();
        if (now - tabReadAt > 1000) {
            tabReadAt = now;
            tabPet = null;
            List<String> lines = TabList.lines();
            for (int i = 0; i < lines.size() - 1; i++) {
                if (lines.get(i).equals("Pet:")) {
                    tabPet = lines.get(i + 1);
                    break;
                }
            }
        }
        if (tabPet != null) {
            return tabPet;
        }
        return chatPet == null || chatPet.equals("none") ? chatPet == null ? null : "\u00a78none" : chatPet;
    }
}
