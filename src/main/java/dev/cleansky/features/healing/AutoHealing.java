package dev.cleansky.features.healing;

import dev.cleansky.Config;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ActionBarStats;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auto Healing: uses a healing wand, zombie sword or Gloomlock Grimoire from your hotbar when your
 * health drops below a threshold. Rules copied from the reference mod's AutoHealing/HealingLogic:
 *  - recognized items and their rank (Gloomlock Grimoire; Florid 3 / Ornate 2 / Zombie Sword 1;
 *    Wand of Atonement 4 / Restoration 3 / Mending 2 / Healing 1), the best rank wins, then the
 *    lowest hotbar slot;
 *  - the item's "Vitality Cost: N" lore line must be affordable from the vitality on the action bar;
 *  - per-kind health threshold (%), capped at 80% for Gloomlock and 90% otherwise;
 *  - per-kind cooldown in seconds (Gloomlock 0-10, others 1-10), at least 0.25s, and 0.25s between
 *    any two uses; checked in the order Gloomlock, Sword, Wand.
 * Defaults are the original's: Wand 80% / 4s, Sword 40% / 2s, Gloomlock 20% / 5s.
 * How it uses the item: switch to that slot, hold "use" for one tick, release, switch back. (The
 * original confirms each step against the network; this one simply waits a tick between steps.)
 */
public final class AutoHealing {
    public enum Kind { GLOOMLOCK, SWORD, WAND }

    private record HealItem(int slot, Kind kind, int rank, double vitality) {}

    private record Named(String name, Kind kind, int rank) {}

    private static final List<Named> NAMES = List.of(
            new Named("Gloomlock Grimoire", Kind.GLOOMLOCK, 0),
            new Named("Florid Zombie Sword", Kind.SWORD, 3),
            new Named("Ornate Zombie Sword", Kind.SWORD, 2),
            new Named("Zombie Sword", Kind.SWORD, 1),
            new Named("Wand of Atonement", Kind.WAND, 4),
            new Named("Wand of Restoration", Kind.WAND, 3),
            new Named("Wand of Mending", Kind.WAND, 2),
            new Named("Wand of Healing", Kind.WAND, 1));
    private static final Pattern COST = Pattern.compile("^Vitality Cost:\\s*([0-9]+(?:\\.[0-9]+)?)\\s*[^0-9.]*$");
    private static final Pattern COLOR = Pattern.compile("\u00a7.");

    private static final PlayerController.Feature feature =
            PlayerController.feature("AutoHealing", AutoHealing::enabled, 100);
    private static final Map<Kind, Long> lastUse = new EnumMap<>(Kind.class);
    private static long lastGlobal;

    private enum Step { IDLE, SWAPPED, PRESSED }

    private static Step step = Step.IDLE;
    private static int restoreSlot = -1;
    private static HealItem using;

    private AutoHealing() {}

    public static void init() {
        ClientTickEvents.START_CLIENT_TICK.register(AutoHealing::tick);
    }

    private static boolean enabled() {
        Config c = Config.get();
        return c.healingWandEnabled || c.healingSwordEnabled || c.healingGloomlockEnabled;
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (!enabled() || player == null) {
            if (step != Step.IDLE) {
                finish(player);
            }
            return;
        }
        switch (step) {
            case SWAPPED -> {
                feature.pressUse(true);
                step = Step.PRESSED;
                return;
            }
            case PRESSED -> {
                feature.pressUse(false);
                long now = System.nanoTime();
                lastUse.put(using.kind(), now);
                lastGlobal = now;
                finish(player);
                return;
            }
            default -> {
                // IDLE: decide below
            }
        }
        HealItem item = choose(mc, player);
        if (item == null) {
            feature.cancel();
            return;
        }
        feature.capture();
        if (!feature.getOwnsInput()) {
            return;
        }
        restoreSlot = player.getInventory().getSelectedSlot();
        using = item;
        feature.selectHotbar(item.slot());
        step = Step.SWAPPED;
    }

    private static void finish(LocalPlayer player) {
        if (player != null && restoreSlot >= 0 && restoreSlot != player.getInventory().getSelectedSlot()) {
            feature.selectHotbar(restoreSlot);
        }
        step = Step.IDLE;
        restoreSlot = -1;
        using = null;
        feature.cancel();
    }

    private static HealItem choose(Minecraft mc, LocalPlayer player) {
        if (!player.isAlive() || mc.gui.screen() != null || !mc.isWindowActive() || player.isUsingItem()) {
            return null;
        }
        float max = player.getMaxHealth();
        Double vitality = ActionBarStats.currentVitality();
        if (max <= 0 || vitality == null) {
            return null;
        }
        long now = System.nanoTime();
        if (now - lastGlobal < 250_000_000L) {
            return null;
        }
        double healthPct = player.getHealth() * 100.0 / max;
        Config c = Config.get();
        for (Kind kind : Kind.values()) {
            boolean on;
            int threshold;
            int cooldownSeconds;
            switch (kind) {
                case GLOOMLOCK -> { on = c.healingGloomlockEnabled; threshold = c.healingGloomlockHealth; cooldownSeconds = c.healingGloomlockCooldown; }
                case SWORD -> { on = c.healingSwordEnabled; threshold = c.healingSwordHealth; cooldownSeconds = c.healingSwordCooldown; }
                default -> { on = c.healingWandEnabled; threshold = c.healingWandHealth; cooldownSeconds = c.healingWandCooldown; }
            }
            int cap = kind == Kind.GLOOMLOCK ? 80 : 90;
            if (!on || healthPct >= Math.max(0, Math.min(cap, threshold))) {
                continue;
            }
            int secs = kind == Kind.GLOOMLOCK ? Math.max(0, Math.min(10, cooldownSeconds)) : Math.max(1, Math.min(10, cooldownSeconds));
            long cooldownNanos = Math.max(secs * 1_000_000_000L, 250_000_000L);
            Long last = lastUse.get(kind);
            if (last != null && now - last < cooldownNanos) {
                continue;
            }
            HealItem best = null;
            for (int slot = 0; slot < 9; slot++) {
                HealItem candidate = recognize(slot, player.getInventory().getItem(slot));
                if (candidate == null || candidate.kind() != kind) {
                    continue;
                }
                if (best == null || candidate.rank() > best.rank()
                        || (candidate.rank() == best.rank() && candidate.slot() < best.slot())) {
                    best = candidate;
                }
            }
            if (best != null && vitality >= best.vitality()) {
                return best;
            }
        }
        return null;
    }

    private static HealItem recognize(int slot, ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        String clean = COLOR.matcher(stack.getHoverName().getString()).replaceAll("").trim();
        Named found = null;
        for (Named n : NAMES) {
            if (clean.equals(n.name()) || clean.endsWith(" " + n.name())) {
                found = n;
                break;
            }
        }
        if (found == null) {
            return null;
        }
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) {
            return null;
        }
        Double cost = null;
        int matches = 0;
        for (Component line : lore.lines()) {
            Matcher m = COST.matcher(COLOR.matcher(line.getString()).replaceAll("").trim());
            if (m.matches()) {
                cost = Double.parseDouble(m.group(1));
                matches++;
            }
        }
        if (matches != 1 || cost < 0) {
            return null;
        }
        return new HealItem(slot, found.kind(), found.rank(), cost);
    }
}
