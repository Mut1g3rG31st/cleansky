package dev.cleansky.features;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Chat Filter (user request, <b>not in the original</b>): keeps common Hypixel SkyBlock spam out of your own
 * chat. Each group has its own switch (category "Chat Filter"), plus a free list of your own words. Only
 * system/server messages are filtered, never messages from players. Purely local (Fabric ALLOW_GAME).
 */
public final class ChatFilter {
    private static final Pattern KILL_COMBO = Pattern.compile(
            "^\\+\\d+ Kill Combo.*|^Your Kill Combo has expired!.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern MANA = Pattern.compile(".*(?:not|n't) have enough mana.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern COOLDOWN = Pattern.compile("^This ability is (?:currently )?on cooldown.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern ABILITY_DAMAGE = Pattern.compile(
            "^Your (?!Implosion\\b).+? hit \\d+ enem(?:y|ies) for [\\d,.]+ damage\\.?$");
    private static final Pattern BLOCKS = Pattern.compile("^There are blocks in the way!?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern BANK = Pattern.compile(".*coins as interest in your (?:personal |co-op )?bank account!?.*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WATCHDOG = Pattern.compile(
            "^\\[WATCHDOG ANNOUNCEMENT]$|^Watchdog has banned .*|^Staff have banned an additional .*"
                    + "|^Blacklisted modifications are a bannable offense!?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern STASH = Pattern.compile(
            "^You have [\\d,]+ (?:materials?|items?) stashed away!?$"
                    + "|^\\(This totals [\\d,]+ types? of (?:materials?|items?) stashed!?\\)$"
                    + "|^>>> CLICK HERE to pick (?:them|it) up! <<<$", Pattern.CASE_INSENSITIVE);
    private static final Pattern FRIEND_GUILD = Pattern.compile("^(?:Friend|Guild) > \\S+ (?:joined|left)\\.$");

    /** The blank line after a filtered Watchdog block is dropped too. */
    private static long lastWatchdogAt;

    private ChatFilter() {}

    public static void init() {
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || !hide(message.getString()));
    }

    static boolean hide(String raw) {
        Config cfg = Config.get();
        String text = raw.replaceAll("\u00a7.", "").trim();
        if (text.isEmpty()) {
            return cfg.chatFilterWatchdog && System.currentTimeMillis() - lastWatchdogAt < 500;
        }
        if (cfg.chatFilterWatchdog && WATCHDOG.matcher(text).matches()) {
            lastWatchdogAt = System.currentTimeMillis();
            return true;
        }
        return (cfg.chatFilterKillCombo && KILL_COMBO.matcher(text).matches())
                || (cfg.chatFilterMana && MANA.matcher(text).matches())
                || (cfg.chatFilterCooldown && COOLDOWN.matcher(text).matches())
                || (cfg.chatFilterAbilityDamage && ABILITY_DAMAGE.matcher(text).matches())
                || (cfg.chatFilterBlocks && BLOCKS.matcher(text).matches())
                || (cfg.chatFilterBank && BANK.matcher(text).matches())
                || (cfg.chatFilterFriendGuild && FRIEND_GUILD.matcher(text).matches())
                || (cfg.chatFilterStash && STASH.matcher(text).matches())
                || custom(cfg.chatFilterCustom, text);
    }

    /** Your own words, comma separated: a message containing one of them (case ignored) is hidden. */
    private static boolean custom(String list, String text) {
        if (list == null || list.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : list.split(",")) {
            String w = word.trim().toLowerCase(Locale.ROOT);
            if (!w.isEmpty() && lower.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
