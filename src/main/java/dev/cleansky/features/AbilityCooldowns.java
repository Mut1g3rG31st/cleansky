package dev.cleansky.features;

import dev.cleansky.Config;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ability cooldown HUD (user request, <b>not in the original</b>): when the action bar shows
 * "-50 Mana (Instant Transmission)", the held item's lore is read for that ability's "Cooldown: Ns" and a
 * countdown is shown in a movable HUD. Hypixel's "This ability is on cooldown for Ns." corrects the remaining
 * time of the held item's ability. Simplification: abilities without a mana cost (nothing in the action bar)
 * and cooldown reductions (e.g. Mage) are not detected; the chat message corrects the latter.
 */
public final class AbilityCooldowns {
    private static final Pattern USED = Pattern.compile("-([\\d,]+) Mana \\(([^)]+)\\)");
    private static final Pattern ON_COOLDOWN = Pattern.compile("^This ability is (?:currently )?on cooldown for (\\d+(?:\\.\\d+)?)s\\.?");
    private static final Pattern ABILITY = Pattern.compile("^(?:Item )?Ability: (.+?)(?:\\s+(?:RIGHT|LEFT) CLICK|\\s+SNEAK.*)?$");
    private static final Pattern COOLDOWN = Pattern.compile("^Cooldown: (\\d+(?:\\.\\d+)?)s$");

    /** ability name -> time (ms) when it's ready again */
    private static final Map<String, Long> readyAt = new LinkedHashMap<>();
    private static String lastActionUse = "";

    private AbilityCooldowns() {}

    public static void init() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!Config.get().abilityCooldownHud || !ScoreboardUtil.inSkyblock()) {
                return;
            }
            String text = message.getString().replaceAll("\u00a7.", "");
            if (overlay) {
                Matcher m = USED.matcher(text);
                String use = m.find() ? m.group(0) : "";
                if (!use.isEmpty() && !use.equals(lastActionUse)) {
                    String name = m.group(2).trim();
                    Double cd = cooldownOf(heldItem(), name);
                    if (cd != null && cd > 0) {
                        readyAt.put(name, System.currentTimeMillis() + (long) (cd * 1000));
                    }
                }
                lastActionUse = use;
                return;
            }
            Matcher c = ON_COOLDOWN.matcher(text.trim());
            if (c.find()) {
                String name = firstAbilityWithCooldown(heldItem());
                if (name != null) {
                    readyAt.put(name, System.currentTimeMillis() + (long) (Double.parseDouble(c.group(1)) * 1000));
                }
            }
        });
        MovableHud.register("ability_cooldowns", "Ability Cooldowns", (gw, gh) -> new int[] {gw / 2 + 100, gh - 60, 120, 30},
                (ctx, delta) -> {
                    if (!Config.get().abilityCooldownHud || readyAt.isEmpty()) {
                        return;
                    }
                    Minecraft mc = Minecraft.getInstance();
                    long now = System.currentTimeMillis();
                    int x = mc.getWindow().getGuiScaledWidth() / 2 + 100;
                    int y = mc.getWindow().getGuiScaledHeight() - 60;
                    var it = readyAt.entrySet().iterator();
                    while (it.hasNext()) {
                        var e = it.next();
                        long left = e.getValue() - now;
                        if (left < -1500) {
                            it.remove();
                            continue;
                        }
                        String line = left > 0
                                ? "\u00a7e" + e.getKey() + ": \u00a7f" + String.format(Locale.ROOT, "%.1fs", left / 1000.0)
                                : "\u00a7a" + e.getKey() + ": Ready!";
                        ctx.text(mc.font, line, x, y, 0xFFFFFFFF);
                        y += 10;
                    }
                });
    }

    private static ItemStack heldItem() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
    }

    /** "Cooldown: Ns" of the given ability in the item's lore (the lines after "Ability: <name>"). */
    private static Double cooldownOf(ItemStack stack, String ability) {
        String current = null;
        for (String line : lore(stack)) {
            Matcher a = ABILITY.matcher(line);
            if (a.matches()) {
                current = a.group(1).trim();
                continue;
            }
            Matcher c = COOLDOWN.matcher(line);
            if (c.matches() && current != null && current.equalsIgnoreCase(ability)) {
                return Double.parseDouble(c.group(1));
            }
        }
        return null;
    }

    private static String firstAbilityWithCooldown(ItemStack stack) {
        String current = null;
        for (String line : lore(stack)) {
            Matcher a = ABILITY.matcher(line);
            if (a.matches()) {
                current = a.group(1).trim();
            } else if (current != null && COOLDOWN.matcher(line).matches()) {
                return current;
            }
        }
        return null;
    }

    private static java.util.List<String> lore(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) {
            return java.util.List.of();
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        for (Component c : lore.lines()) {
            out.add(c.getString().replaceAll("\u00a7.", "").trim());
        }
        return out;
    }
}
