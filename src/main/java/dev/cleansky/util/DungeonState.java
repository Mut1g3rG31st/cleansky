package dev.cleansky.util;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small dungeon run state, replacing the parts of the reference mod's dungeon map package that
 * other features need:
 * <ul>
 *   <li>{@link #inBoss()} - set by a floor-boss chat line ("[BOSS] Bonzo: ..." etc., same regex as
 *       DungeonRunStateRules), cleared on world change (DungeonBossTracker).</li>
 *   <li>{@link #partyNames()} - your party from the dungeon tab list ("[n] Name (Class Lv)", same
 *       regex as DungeonPartyRoster), refreshed once a second.</li>
 * </ul>
 * Simplification: the original keeps full player objects (UUID, class, map position); here only
 * the lowercase names, which is what the ESP features compare against.
 */
public final class DungeonState {
    private static final Pattern FORMATTING = Pattern.compile("(?i)\u00a7[0-9A-FK-OR]");
    private static final Pattern BOSS = Pattern.compile(
            "^\\[BOSS]\\s+(?:Necron|(?:The )?Wither King|Goldor|Storm|Maxor|Sadan|Livid|Thorn|The Professor|Scarf|Bonzo)\\s*:",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAYER_ROW = Pattern.compile(
            "^\\[\\d+]\\s+(?:\\[[^]]+]\\s+)*([A-Za-z0-9_]{1,16})(?:[^()]*)\\((\\w+)(?:\\s+([0-9]+|[IVXLCDM]+))?\\)$",
            Pattern.CASE_INSENSITIVE);

    private static boolean inBoss;
    private static ClientLevel world;
    private static Set<String> party = Set.of();
    private static int ticks;

    private DungeonState() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && BOSS.matcher(FORMATTING.matcher(message.getString()).replaceAll("").trim()).find()) {
                inBoss = true;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(DungeonState::tick);
    }

    public static boolean inBoss() {
        return inBoss;
    }

    /** Lowercase names of your dungeon party (you included), empty outside dungeons. */
    public static Set<String> partyNames() {
        return party;
    }

    private static void tick(Minecraft mc) {
        if (mc.level != world) {
            world = mc.level;
            inBoss = false;
            party = Set.of();
        }
        if (++ticks < 20) {
            return;
        }
        ticks = 0;
        if (mc.getConnection() == null || !ScoreboardUtil.inDungeon()) {
            party = Set.of();
            return;
        }
        Set<String> names = new HashSet<>();
        for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
            Component display = info.getTabListDisplayName();
            if (display == null) {
                continue;
            }
            Matcher m = PLAYER_ROW.matcher(FORMATTING.matcher(display.getString()).replaceAll("").trim());
            if (m.matches()) {
                names.add(m.group(1).toLowerCase(Locale.ROOT));
            }
        }
        party = Set.copyOf(names);
    }
}
