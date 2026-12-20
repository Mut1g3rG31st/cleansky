package dev.cleansky.features.fishing;

import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.dojo.PlayerController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stridersurfer Fishing Macro ("Start Jyn Strider Fisher", port of the core of the reference mod's
 * StridersurferFishingMacro, Galatea / Moonglade Marsh).
 *
 * <p>Ported: start only on the Sawyer / South Reaches spot (-694.5 121 80, yaw 0 pitch 16.5 and
 * -694.4 121 79.2, yaw -0.2 pitch -4.35) while the tab list says "Area: Galatea" or "Moonglade Marsh";
 * cast/reel loop with the original's tick delays (cast 15 + 1–3, reel 10 + 1–3, 8 s bite timeout with
 * rod recovery), Stridersurfer counting from "Stridersurfer … ❤" health tags on Striders within 10
 * blocks with the "Stridersurfers: n/threshold" chat line, batch kill at the threshold (default 10),
 * emergency defence when a visible Strider is within 2 blocks, melee with Figstone Splitter / Helix
 * Chopper (sneaking, lower-body aim, only when the crosshair is on the target) or the Soul Whip /
 * Flaming Flay sequence (hold the axe 10 ticks, swap, whip, back to the axe, 800 ms grace), combat
 * limits (30 s total, 12 s without damage, 1.5 s without a reachable target), stop when you move
 * more than 8 blocks / 3 blocks up from the pad.
 *
 * <p>Simplified: no pet swapping, no step forward to the combat position (you fight from the pad),
 * no pathfinding back, one attack every 2 ticks instead of the original's server-confirmed attack
 * queue, simpler HUD without Fishing XP/hr, no activation-plate render.
 */
public final class StridersurferMacro {
    private enum Mode { OFF, FISHING, COMBAT }

    private enum WhipStage { NONE, HOLDING_FIGSTONE, SWAPPING_TO_WHIP, WAITING_AFTER_WHIP_SWAP, WAITING_TO_RETURN_TO_FIGSTONE }

    private record Spot(String name, double x, double y, double z, float yaw, float pitch) {}

    private record Creature(Strider body, double hp, double distanceSq, boolean visible, boolean reachable) {}

    private static final Spot[] SPOTS = {
            new Spot("Sawyer", -694.5, 121.0, 80.0, 0.0F, 16.5F),
            new Spot("South Reaches", -694.4, 121.0, 79.2, -0.2F, -4.35F)
    };
    private static final Pattern AREA = Pattern.compile("^Area\\s*:\\s*(?:Galatea|Moonglade\\s+Marsh)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEALTH = Pattern.compile(
            "([0-9][0-9,]*(?:\\.[0-9]+)?[kmbt]?)(?:\\s*/\\s*([0-9][0-9,]*(?:\\.[0-9]+)?[kmbt]?))?\\s*[❤♥]\\s*$",
            Pattern.CASE_INSENSITIVE);

    private static Mode mode = Mode.OFF;
    private static final PlayerController.Feature control = PlayerController.feature("Stridersurfer Macro", () -> mode != Mode.OFF, 31);
    private static final Random random = new Random();
    private static Spot spot;
    private static Vec3 home;
    private static int rodSlot;
    private static ClientLevel world;
    private static int delayTicks;
    private static long biteWaitStartedAt;
    private static boolean biteRecoveryPending;
    private static int biteRecoveryDelay;
    private static int lastAnnounced = -1;
    private static List<Creature> creatures = List.of();
    private static String label = "";
    private static long combatStarted;
    private static long combatProgress;
    private static long blockedSince;
    private static double combatHpSum;
    private static WhipStage whipStage = WhipStage.NONE;
    private static int whipHold;
    private static int whipSlot;
    private static boolean whipInitialDone;
    private static long whipGraceUntil;
    private static int attackCooldown;
    private static long startedAt;

    private StridersurferMacro() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(StridersurferMacro::onTick);
        dev.cleansky.gui.MovableHud.register("stridersurfer_macro", "Stridersurfer HUD", (gw, gh) -> new int[] {6, 130, 140, 50}, (ctx, delta) -> render(ctx));
    }

    private static void msg(String text) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            p.sendSystemMessage(Component.literal("§b[CleanSky] §r" + text));
        }
    }

    private static boolean inArea(Minecraft mc) {
        if (mc.getConnection() == null) {
            return false;
        }
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            Component d = info.getTabListDisplayName();
            String line = (d != null ? d.getString() : info.getProfile().name()).replaceAll("(?i)§[0-9A-FK-OR]", "").trim();
            if (AREA.matcher(line).matches()) {
                return true;
            }
        }
        return false;
    }

    private static Spot spotAt(Vec3 p) {
        Spot best = null;
        double bestD = Double.MAX_VALUE;
        for (Spot s : SPOTS) {
            double d = (p.x - s.x()) * (p.x - s.x()) + (p.z - s.z()) * (p.z - s.z());
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return bestD <= 1.5 * 1.5 && Math.abs(p.y - 121.0) <= 1.5 ? best : null;
    }

    private static void toggle(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null) {
            return;
        }
        if (mode != Mode.OFF) {
            stop("§cStridersurfer Macro disabled.");
            return;
        }
        if (!Config.get().stridersurferMacroEnabled) {
            msg("§cStridersurfer Macro is off. Turn it on in the CleanSky menu (Fishing).");
            return;
        }
        Spot at = spotAt(p.position());
        if (!inArea(mc) || at == null) {
            msg("Stridersurfer Macro is only for Galatea or Moonglade Marsh! Stand anywhere in the green Sawyer / South Reaches start area.");
            return;
        }
        rodSlot = -1;
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).getItem() instanceof FishingRodItem) {
                rodSlot = i;
                break;
            }
        }
        if (rodSlot < 0) {
            msg("§cNo fishing rod found in your hotbar.");
            return;
        }
        spot = at;
        home = p.position();
        world = mc.level;
        delayTicks = 0;
        biteWaitStartedAt = 0;
        biteRecoveryPending = false;
        lastAnnounced = -1;
        whipStage = WhipStage.NONE;
        whipInitialDone = false;
        startedAt = System.currentTimeMillis();
        mode = Mode.FISHING;
        label = "Starting up";
        control.capture();
        msg("§aStarted Stridersufer Fisher! Please attend this session.");
    }

    private static void stop(String message) {
        if (mode == Mode.OFF) {
            return;
        }
        mode = Mode.OFF;
        release();
        control.cancel();
        msg(message);
    }

    private static void release() {
        Minecraft mc = Minecraft.getInstance();
        control.pressUse(false);
        control.setKeyDown(mc.options.keyShift, false);
        control.clearAim();
    }

    private static int threshold() {
        return Math.clamp(Config.get().stridersurferThreshold, 1, 50);
    }

    private static int jitter(int base) {
        return base + 1 + random.nextInt(3);
    }

    // ---- scanning ----

    private static double number(String text) {
        String t = text.replace(",", "").toLowerCase(Locale.ROOT);
        double mult = switch (t.isEmpty() ? ' ' : t.charAt(t.length() - 1)) {
            case 'k' -> 1e3;
            case 'm' -> 1e6;
            case 'b' -> 1e9;
            case 't' -> 1e12;
            default -> 1;
        };
        if (mult != 1) {
            t = t.substring(0, t.length() - 1);
        }
        try {
            return Double.parseDouble(t) * mult;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Vec3 lowerBody(AABB box) {
        double h = box.getYsize();
        return new Vec3(box.getCenter().x, box.minY + Math.min(Math.max(h * 0.22, 0.05), h * 0.5), box.getCenter().z);
    }

    private static List<Creature> scan(Minecraft mc, LocalPlayer p) {
        List<ArmorStand> tags = mc.level.getEntitiesOfClass(ArmorStand.class, p.getBoundingBox().inflate(14.0), a -> {
            if (a.getCustomName() == null) {
                return false;
            }
            String raw = a.getCustomName().getString().replaceAll("§.", "").toLowerCase(Locale.ROOT);
            return raw.contains("stridersurfer") && HEALTH.matcher(raw).find();
        });
        List<Creature> out = new ArrayList<>();
        Vec3 eye = p.getEyePosition();
        for (Strider s : mc.level.getEntitiesOfClass(Strider.class, p.getBoundingBox().inflate(10.0), Strider::isAlive)) {
            ArmorStand tag = null;
            double best = Double.MAX_VALUE;
            for (ArmorStand a : tags) {
                double dx = a.getX() - s.getX();
                double dz = a.getZ() - s.getZ();
                double dy = a.getY() - s.getBoundingBox().maxY;
                double d = dx * dx + dz * dz;
                if (d <= 1.0 && dy > -1.0 && dy < 3.0 && d < best) {
                    best = d;
                    tag = a;
                }
            }
            if (tag == null) {
                continue;
            }
            Matcher m = HEALTH.matcher(tag.getCustomName().getString().replaceAll("§.", ""));
            double hp = m.find() ? number(m.group(1)) : -1;
            if (hp == 0) {
                continue;
            }
            AABB box = s.getBoundingBox();
            Vec3 nearest = new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ));
            boolean visible = p.hasLineOfSight(s);
            boolean reachable = Config.get().stridersurferUseWhip ? s.distanceToSqr(p) <= 100.0
                    : p.isWithinAttackRange(p.getMainHandItem(), box, 0.15);
            out.add(new Creature(s, hp, eye.distanceToSqr(nearest), visible, reachable));
        }
        return out;
    }

    private static int findSlot(LocalPlayer p, String... names) {
        for (int i = 0; i < 9; i++) {
            String n = p.getInventory().getItem(i).getHoverName().getString().replaceAll("(?i)§[0-9A-FK-OR]", "")
                    .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            for (String name : names) {
                if (n.contains(name)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean select(int slot) {
        return control.selectHotbar(slot) == PlayerController.HotbarResult.READY;
    }

    private static boolean aimAt(LocalPlayer p, Strider target) {
        return control.lookAt(lowerBody(target.getBoundingBox()));
    }

    private static ArmorStand exclamation(Minecraft mc, LocalPlayer p) {
        for (ArmorStand a : mc.level.getEntitiesOfClass(ArmorStand.class, p.getBoundingBox().inflate(16.0),
                a -> a.getCustomName() != null && a.getCustomName().getString().replaceAll("§.", "").trim().equals("!!!"))) {
            if (p.fishing != null && a.distanceToSqr(p.fishing) <= 9.0) {
                return a;
            }
        }
        return null;
    }

    // ---- tick ----

    private static void onTick(Minecraft mc) {
        while (KeyBinds.STRIDERSURFER_MACRO.consumeClick()) {
            toggle(mc);
        }
        if (mode == Mode.OFF) {
            return;
        }
        LocalPlayer p = mc.player;
        if (p == null || mc.level != world || !inArea(mc)) {
            stop("§cStridersurfer session ended: player or area changed.");
            return;
        }
        if (mc.gui.screen() != null) {
            release();
            label = "Paused";
            return;
        }
        long now = System.currentTimeMillis();
        creatures = scan(mc, p);
        if (mode == Mode.FISHING && creatures.size() != lastAnnounced) {
            if (creatures.size() > 0 || lastAnnounced > 0) {
                msg("§eStridersurfers: §f" + creatures.size() + "/" + threshold());
            }
            lastAnnounced = creatures.size();
        }
        double dx = p.getX() - home.x;
        double dz = p.getZ() - home.z;
        if (dx * dx + dz * dz > 64.0 || Math.abs(p.getY() - home.y) > 3.0) {
            stop("§cMoved too far from the Stridersurfer pad; stopping safely.");
            return;
        }
        if (mode == Mode.COMBAT) {
            combat(mc, p, now);
            return;
        }
        boolean emergency = false;
        for (Creature c : creatures) {
            if (c.visible() && c.distanceSq() <= 4.0) {
                emergency = true;
            }
        }
        if (emergency || creatures.size() >= threshold()) {
            label = emergency ? "Defending: nearby Strider" : "Preparing to kill";
            startCombat(now);
            return;
        }
        fish(mc, p, now);
    }

    private static void fish(Minecraft mc, LocalPlayer p, long now) {
        control.setKeyDown(mc.options.keyShift, false);
        if (!control.rotateTo(spot.yaw(), spot.pitch(), 100, 240.0F, 0.25F, 0.0F)) {
            label = "Returning camera";
            return;
        }
        if (!select(rodSlot)) {
            return;
        }
        if (!(p.getInventory().getItem(rodSlot).getItem() instanceof FishingRodItem)) {
            stop("§cStridersurfer Macro disabled! §eSwap to the correct fishing rod and try again.");
            return;
        }
        if (biteRecoveryPending) {
            label = "Recovering rod";
            if (biteRecoveryDelay > 0) {
                biteRecoveryDelay--;
            } else if (p.fishing == null) {
                if (control.useItem()) {
                    biteRecoveryPending = false;
                    biteWaitStartedAt = System.currentTimeMillis();
                    delayTicks = jitter(15);
                }
            } else if (control.useItem()) {
                biteRecoveryDelay = 1 + random.nextInt(3);
            }
        } else if (delayTicks > 0) {
            delayTicks--;
            label = p.fishing == null ? "Waiting to cast" : "Waiting for bite";
        } else if (p.fishing == null) {
            label = "Casting rod";
            if (control.useItem()) {
                biteWaitStartedAt = System.currentTimeMillis();
                delayTicks = jitter(15);
            }
        } else if (exclamation(mc, p) != null) {
            label = "Reeling";
            if (control.useItem()) {
                biteWaitStartedAt = 0;
                delayTicks = jitter(10);
            }
        } else if (biteWaitStartedAt > 0 && System.currentTimeMillis() - biteWaitStartedAt >= 8000L) {
            label = "Recovering rod";
            if (control.useItem()) {
                biteRecoveryPending = true;
                biteRecoveryDelay = 1 + random.nextInt(3);
                biteWaitStartedAt = 0;
            }
        } else {
            label = "Waiting for bite";
        }
    }

    private static void startCombat(long now) {
        release();
        mode = Mode.COMBAT;
        combatStarted = now;
        combatProgress = now;
        blockedSince = 0;
        combatHpSum = hpSum();
        whipStage = WhipStage.NONE;
        whipInitialDone = false;
        biteWaitStartedAt = 0;
        biteRecoveryPending = false;
    }

    private static double hpSum() {
        double sum = 0;
        for (Creature c : creatures) {
            sum += Math.max(c.hp(), 0);
        }
        return sum;
    }

    private static void finishCombat() {
        release();
        mode = Mode.FISHING;
        whipStage = WhipStage.NONE;
        delayTicks = 0;
        lastAnnounced = -1;
        label = "Casting rod";
    }

    private static void combat(Minecraft mc, LocalPlayer p, long now) {
        if (creatures.isEmpty()) {
            finishCombat();
            return;
        }
        double sum = hpSum();
        if (sum < combatHpSum) {
            combatHpSum = sum;
            combatProgress = now;
        } else if (sum > combatHpSum) {
            combatHpSum = sum;
        }
        boolean anyReachable = creatures.stream().anyMatch(c -> c.reachable() && c.visible());
        if (anyReachable) {
            blockedSince = 0;
        } else if (blockedSince == 0) {
            blockedSince = now;
        }
        String end = now - combatStarted >= 30_000L ? "Combat time limit"
                : blockedSince != 0 && now - blockedSince >= 1500L ? "Blocked or out of reach"
                : now - combatProgress >= 12_000L ? "No damage progress" : null;
        if (end != null) {
            stop("§c" + end + "; Stridersurfer combat stopped.");
            return;
        }
        int axe = findSlot(p, "figstone splitter", "helix chopper");
        if (axe < 0) {
            stop("§cCould not find a Figstone Splitter or Helix Chopper in your hotbar.");
            return;
        }
        Creature target = null;
        for (Creature c : creatures) {
            if (c.reachable() && c.visible() && (target == null || c.distanceSq() < target.distanceSq())) {
                target = c;
            }
        }
        control.setKeyDown(mc.options.keyShift, true);
        if (Config.get().stridersurferUseWhip) {
            whip(p, axe, target, now);
            return;
        }
        if (!select(axe)) {
            label = "Preparing attack";
            return;
        }
        if (target == null) {
            label = "Blocked or out of reach";
            control.clearAim();
            return;
        }
        label = "Killing";
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        if (aimAt(p, target.body()) && p.isWithinAttackRange(p.getMainHandItem(), target.body().getBoundingBox(), 0.15)
                && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == target.body() && attackCooldown == 0) {
            control.attack(target.body());
            attackCooldown = 2;
        }
    }

    private static void whip(LocalPlayer p, int axe, Creature target, long now) {
        switch (whipStage) {
            case NONE -> {
                if (now < whipGraceUntil) {
                    label = "Waiting after Soul Whip";
                    return;
                }
                if (!select(axe)) {
                    return;
                }
                whipStage = WhipStage.HOLDING_FIGSTONE;
                whipHold = whipInitialDone ? 0 : 10;
                whipInitialDone = true;
                label = "Holding Strider weapon";
            }
            case HOLDING_FIGSTONE -> {
                label = "Holding Strider weapon";
                if (!select(axe)) {
                    return;
                }
                if (whipHold > 0) {
                    whipHold--;
                    return;
                }
                whipSlot = findSlot(p, "soul whip", "flaming flay");
                if (whipSlot < 0) {
                    stop("§cCould not find Soul Whip or Flaming Flay in your hotbar.");
                    return;
                }
                whipStage = WhipStage.SWAPPING_TO_WHIP;
                label = "Swapping to Soul Whip";
            }
            case SWAPPING_TO_WHIP -> {
                if (select(whipSlot)) {
                    whipStage = WhipStage.WAITING_AFTER_WHIP_SWAP;
                }
            }
            case WAITING_AFTER_WHIP_SWAP -> {
                label = "Using Soul Whip";
                if (target == null || !aimAt(p, target.body())) {
                    return;
                }
                if (control.useItem()) {
                    whipStage = WhipStage.WAITING_TO_RETURN_TO_FIGSTONE;
                    label = "Returning to Strider weapon";
                }
            }
            case WAITING_TO_RETURN_TO_FIGSTONE -> {
                label = "Returning to Strider weapon";
                if (select(axe)) {
                    whipGraceUntil = now + 800L;
                    whipStage = WhipStage.NONE;
                }
            }
        }
    }

    // ---- HUD ----

    private static void render(GuiGraphicsExtractor g) {
        if (mode == Mode.OFF || !Config.get().stridersurferHud) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        long secs = (System.currentTimeMillis() - startedAt) / 1000;
        String[] lines = {
                "§6§lStridersurfer Macro",
                "§7Status: §f" + label,
                "§7Stridersurfers: §f" + creatures.size() + "/" + threshold(),
                "§7Spot: §f" + spot.name(),
                String.format(Locale.ROOT, "§7Time: §f%d:%02d:%02d", secs / 3600, (secs / 60) % 60, secs % 60)
        };
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, mc.font.width(l));
        }
        int x = 6;
        int y = 130;
        g.fill(x - 3, y - 3, x + w + 3, y + lines.length * 10 + 1, 0x90000000);
        for (int i = 0; i < lines.length; i++) {
            g.text(mc.font, lines[i], x, y + i * 10, 0xFFFFFFFF);
        }
    }
}
