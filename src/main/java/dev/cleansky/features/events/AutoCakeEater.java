package dev.cleansky.features.events;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.gui.Jooon26Outline;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auto Cake Eater (Year 500 event): while on, turns toward the nearest "CLICK TO EAT" cake stand
 * within 3.5 blocks and right-clicks it, then ignores that stand for 8 s. Counts cakes eaten and
 * raffle tickets gained ("You gained +N Raffle Ticket") in a small HUD.
 * Same ranges, cooldowns (250 ms between clicks, 8 s per stand, rescan every 3 ticks), messages and
 * HUD texts as the reference mod's AutoCakeEater. Toggle with its key (unbound by default) or in the GUI.
 *
 * <p>Simplification: the HUD has a fixed position (the original's default 10/88), it can't be dragged.
 */
public final class AutoCakeEater {
    private static final double TARGET_RANGE = 3.5;
    private static final double MAX_CLICK_RANGE = 3.9;
    private static final int TARGET_RECHECK_TICKS = 3;
    private static final long INTERACT_COOLDOWN_MS = 250L;
    private static final long CLICKED_COOLDOWN_MS = 8000L;
    private static final Pattern COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-OR]");
    private static final Pattern TICKETS = Pattern.compile("You gained \\+([\\d,]+)\\s+Raffle Ticket", Pattern.CASE_INSENSITIVE);

    private static final PlayerController.Feature feature =
            PlayerController.feature("AutoCakeEater", () -> Config.get().autoCakeEaterEnabled, 0);
    private static final Map<UUID, Long> clickedCooldowns = new HashMap<>();
    private static boolean wasEnabled;
    private static int tickCounter;
    private static UUID target;
    private static long lastInteractMs;
    private static int cakesEaten;
    private static int ticketsGained;

    private AutoCakeEater() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoCakeEater::tick);
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> parseTickets(message));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> parseTickets(message));
        dev.cleansky.gui.MovableHud.register("auto_cake_eater", "Auto Cake Eater", (gw, gh) -> new int[] {10, 88, 160, 70}, AutoCakeEater::renderHud);
    }

    private static void setEnabled(boolean on) {
        if (on && dev.cleansky.Settings.uiOnly()) {
            Chat.info("\u00a7c\"UI Features Only\" is on (/cs gui > Settings).");
            return;
        }
        Config.get().autoCakeEaterEnabled = on;
        Config.save();
    }

    private static void tick(Minecraft mc) {
        while (KeyBinds.AUTO_CAKE_EATER.consumeClick()) {
            setEnabled(!Config.get().autoCakeEaterEnabled);
        }
        boolean enabled = Config.get().autoCakeEaterEnabled;
        if (enabled && !wasEnabled) {
            cakesEaten = 0;
            ticketsGained = 0;
            clickedCooldowns.clear();
            target = null;
            lastInteractMs = 0;
            Chat.info("\u00a7aAuto Cake Eater enabled.");
        } else if (!enabled && wasEnabled) {
            feature.cancel();
            target = null;
            clickedCooldowns.clear();
            Chat.info("\u00a7cAuto Cake Eater disabled.");
        }
        wasEnabled = enabled;
        if (!enabled) {
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            feature.cancel();
            target = null;
            return;
        }
        if (mc.gui.screen() != null) {
            target = null;
            feature.cancel();
            return;
        }

        if (target == null) {
            if (++tickCounter % TARGET_RECHECK_TICKS != 0) {
                return;
            }
            long now = System.currentTimeMillis();
            clickedCooldowns.entrySet().removeIf(e -> e.getValue() <= now);
            ArmorStand best = null;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof ArmorStand stand && player.distanceTo(stand) <= TARGET_RANGE && stand.isAlive()
                        && !clickedCooldowns.containsKey(stand.getUUID()) && isCakeStand(stand)
                        && (best == null || player.distanceToSqr(stand) < player.distanceToSqr(best))) {
                    best = stand;
                }
            }
            if (best != null) {
                target = best.getUUID();
            }
            return;
        }

        ArmorStand stand = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ArmorStand s && s.getUUID().equals(target)) {
                stand = s;
                break;
            }
        }
        if (stand == null || player.distanceTo(stand) > MAX_CLICK_RANGE) {
            target = null;
            feature.clearAim();
            return;
        }
        feature.capture();
        boolean settled = feature.lookAt(aimPoint(stand));
        long now = System.currentTimeMillis();
        if (settled && now - lastInteractMs >= INTERACT_COOLDOWN_MS && stand.isAlive() && isCakeStand(stand)
                && feature.interact(stand)) {
            clickedCooldowns.put(stand.getUUID(), now + CLICKED_COOLDOWN_MS);
            lastInteractMs = now;
            cakesEaten++;
            target = null;
            feature.clearAim();
        }
    }

    private static Vec3 aimPoint(ArmorStand stand) {
        Vec3 center = stand.getBoundingBox().getCenter();
        return !center.equals(Vec3.ZERO) ? center : stand.position().add(0, 0.7, 0);
    }

    private static boolean isCakeStand(ArmorStand stand) {
        Component name = stand.getCustomName() != null ? stand.getCustomName() : stand.getName();
        return clean(name.getString()).toUpperCase(Locale.ROOT).contains("CLICK TO EAT");
    }

    private static void parseTickets(Component message) {
        if (!Config.get().autoCakeEaterEnabled) {
            return;
        }
        Matcher m = TICKETS.matcher(clean(message.getString()));
        if (m.find()) {
            try {
                ticketsGained += Integer.parseInt(m.group(1).replace(",", ""));
            } catch (NumberFormatException ignored) {
                // not a number, ignore
            }
        }
    }

    private static String clean(String text) {
        return COLOR.matcher(text).replaceAll("").replace("\ufffd", "").trim();
    }

    private static String keyName() {
        String name = KeyBinds.AUTO_CAKE_EATER.getTranslatedKeyMessage().getString();
        return name.isBlank() || KeyBinds.AUTO_CAKE_EATER.isUnbound() ? "the toggle key" : name;
    }

    /** Same panel layout and colors as the original's Cake Eater HUD. */
    private static void renderHud(GuiGraphicsExtractor context, DeltaTracker delta) {
        if (!Config.get().autoCakeEaterEnabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        var font = mc.font;
        int x = 10;
        int y = 88;
        String title = "CleanSky Cake Eater [500]";
        List<String> lines = List.of(
                "Cakes eaten: " + String.format(Locale.US, "%,d", cakesEaten),
                "Tickets gained: " + String.format(Locale.US, "%,d", ticketsGained),
                "Press " + keyName() + " to stop!");
        int body = 0;
        for (String l : lines) {
            body = Math.max(body, font.width(l));
        }
        int w = Math.max(font.width(title) + 24, body + 18);
        int h = 14 + font.lineHeight + 10 + lines.size() * (font.lineHeight + 3) + 8;
        context.fill(x, y, x + w, y + h, 0xCC0D1512);
        context.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xD817201C);
        context.fill(x + 3, y + 3, x + w - 3, y + 18, 0xAA203C2C);
        Jooon26Outline.draw(context, x, y, w, h, 0xFF80FF9F);
        Jooon26Outline.draw(context, x + 1, y + 1, w - 2, h - 2, 0xFF2E8F50);
        text(context, title, x + (w - font.width(title)) / 2, y + 5, 0xFFB7FFC8);
        int ly = y + 24;
        for (String l : lines) {
            text(context, l, x + 8, ly, 0xFFBDEFC7);
            ly += font.lineHeight + 3;
        }
    }

    private static void text(GuiGraphicsExtractor context, String s, int x, int y, int color) {
        var font = Minecraft.getInstance().font;
        context.text(font, s, x + 1, y + 1, 0xFF12331F);
        context.text(font, s, x, y, color);
    }
}
