package dev.cleansky.features.fishing;

import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.dojo.PlayerController;
import dev.cleansky.util.ClickCadence;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Auto Fishing ("Start CleanSky Fisher", port of the core of the reference mod's AutoFishing).
 *
 * <p>Ported 1:1: the whole cast/bite/reel cycle ({@link FishingCycle}) with the original's timings
 * (cast delay ±25 ms jitter, 2 s hook wait, retry after 12 s without a bite, adjusted cast after five
 * failed retries, rest breaks of 4–14 s every 4–12 min, 15 s safety stop), bite detection via the
 * "!!!" / yellow-bold timer armor stand closest to your own hook, the subtle look while waiting, the
 * camera check after a teleport, slug trophy mode (10 s / 20 s minimum bite age), the double-hook
 * cohort (1 or 2 new sea creatures within 8 blocks of the hook within 3 s) and the kill modes
 * (Auto Detect, Hyperion/Wither Impact, Spirit Scepter, Midas Staff, Soul Whip/Flaming Flay, Melee,
 * Other Weapon) with the original's ability delays, the 0.4 s reel-to-kill delay, 12-block abandon
 * range and the 30 s / 120 s combat limits.
 *
 * <p>Simplified / left out (honestly listed in the README): no pathfinding back to the spot (you
 * must stay on your spot; if you are pushed more than 1.25 blocks away it stops with the original's
 * message), melee does not walk to the creature, no pet swapping, no deployables/totems, no
 * Bazaar auto-sell, no worm fishing, no golden fish catcher, no custom kill rules, no fire veil,
 * no movable HUD (fixed panel).
 */
public final class AutoFishing {
    private static final String OWNER = "Auto Fishing";
    private static final Set<String> SEA_CREATURES = Set.of("abyssal miner", "agarimoo", "alligator", "banshee",
            "bayou sludge", "blue ringed octopus", "blue shark", "bogged", "carrot king", "catfish", "deep sea protector",
            "dumpster diver", "ent", "fiery scuttler", "fire eel", "fireproof witch", "flaming worm", "fried chicken",
            "frog man", "frosty", "frozen steve", "great white shark", "grim reaper", "grinch", "guardian defender",
            "jumpin' jack", "jumping jack", "lava blaze", "lava flame", "lava leech", "lava pigman", "liltad",
            "lord jawbus", "magma slug", "moogma", "nessie", "night squid", "nightmare", "nurse shark", "nutcracker",
            "oasis rabbit", "oasis sheep", "phantom fisher", "phlegblast", "plhlegblast", "poisoned water worm",
            "pyroclastic worm", "ragnarok", "reindrake", "rider of the deep", "scarecrow", "sea archer", "sea emperor",
            "sea guardian", "sea leech", "sea walker", "sea witch", "snapping turtle", "squid", "stridersurfer",
            "tadgang", "taurus", "the loch emperor", "thunder", "tiger shark", "titanoboa", "trash gobbler",
            "water hydra", "water worm", "werewolf", "wetwing", "wiki tiki", "yeti");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final Pattern LEGACY_TIMER = Pattern.compile("§e§l(\\d+(?:\\.\\d+)?)");
    private static final Pattern HEALTH = Pattern.compile(
            "([0-9][0-9,]*(?:\\.[0-9]+)?[kmbt]?)(?:\\s*/\\s*([0-9][0-9,]*(?:\\.[0-9]+)?[kmbt]?))?\\s*[❤♥]\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LEVEL = Pattern.compile("^\\s*\\[Lv(?:l)?\\s*\\d+]\\s*", Pattern.CASE_INSENSITIVE);

    private static boolean running;
    private static final FishingCycle cycle = new FishingCycle();
    private static final Random random = new Random();
    private static final ClickCadence cadence = new ClickCadence();
    private static final PlayerController.Feature control = PlayerController.feature(OWNER, () -> running, 30, 90); // 90 ms ramp-in, as in the original

    private static Vec3 anchor = Vec3.ZERO;
    private static float yaw;
    private static float pitch;
    private static float[] adjustment;
    private static int rodSlot;
    private static Vec3 lastPos;
    private static ClientLevel world;
    private static long startedAt;
    private static int catches;
    private static int kills;
    private static Long reeledAt;
    private static long settledSince = -1;
    private static long nextAbility;
    private static String status = "";

    // cohort (FishingCatch)
    private record Candidate(UUID uuid, LivingEntity mob, ArmorStand stand, String name, double hp) {}

    private static Vec3 cohortOrigin = Vec3.ZERO;
    private static Set<UUID> cohortBaseline = Set.of();
    private static long cohortBegan = Long.MIN_VALUE;
    private static long doubleAt = Long.MIN_VALUE;
    private static final Map<UUID, Candidate> acquired = new LinkedHashMap<>();
    private static final Set<UUID> retired = new HashSet<>();
    private static UUID activeTarget;
    private static long activeSince;
    private static long lastProgress;
    private static double lastHp;

    private AutoFishing() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AutoFishing::onTick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && running) {
                String plain = message.getString().toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-z' !]", "").trim();
                if (plain.equals("its a double hook!") || plain.equals("it's a double hook!") || plain.equals("double hook!")
                        || plain.equals("double hook")) {
                    doubleAt = System.nanoTime();
                }
            }
        });
        dev.cleansky.gui.MovableHud.register("auto_fishing", "Fishing HUD", (gw, gh) -> new int[] {6, 60, 140, 60}, (ctx, delta) -> render(ctx));
    }

    private static void msg(String text) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            p.sendSystemMessage(Component.literal("§b[CleanSky] §r" + text));
        }
    }

    // ---- start / stop ----

    private static void toggle(Minecraft mc) {
        if (running) {
            stop("Fishing stopped.");
            return;
        }
        if (mc.player == null) {
            return;
        }
        if (!Config.get().autoFishingEnabled) {
            msg("§cAuto Fishing is off. Turn it on in the CleanSky menu (Fishing).");
            return;
        }
        if (!ScoreboardUtil.inSkyblock()) {
            msg("§cFishing requires SkyBlock.");
            return;
        }
        int slot = -1;
        int selected = mc.player.getInventory().getSelectedSlot();
        if (mc.player.getInventory().getItem(selected).getItem() instanceof FishingRodItem) {
            slot = selected;
        } else {
            for (int i = 0; i < 9; i++) {
                if (mc.player.getInventory().getItem(i).getItem() instanceof FishingRodItem) {
                    slot = i;
                    break;
                }
            }
        }
        if (slot < 0) {
            msg("§cNo fishing rod found in your hotbar.");
            return;
        }
        rodSlot = slot;
        anchor = mc.player.position();
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        adjustment = null;
        lastPos = anchor;
        world = mc.level;
        startedAt = System.nanoTime();
        catches = 0;
        kills = 0;
        reeledAt = null;
        clearCohort();
        running = true;
        control.capture();
        cycle.start(System.nanoTime(), FishingSettings.current());
        msg("§aFishing started! Please attend this session.");
        msg("§aFishing Kill Mode: §b" + FishingSettings.current().killMode());
    }

    static void stop(String reason) {
        if (!running) {
            return;
        }
        running = false;
        cycle.stop();
        release();
        control.cancel();
        msg("§c" + reason);
    }

    private static void release() {
        Minecraft mc = Minecraft.getInstance();
        control.pressUse(false);
        control.setKeyDown(mc.options.keyShift, false);
        control.clearAim();
    }

    // ---- tick ----

    private static void onTick(Minecraft mc) {
        while (KeyBinds.AUTO_FISHING.consumeClick()) {
            toggle(mc);
        }
        if (!running) {
            return;
        }
        if (mc.player == null || mc.level != world || !mc.player.isAlive()) {
            stop("Fishing stopped because the world or player changed.");
            return;
        }
        if (!Config.get().autoFishingEnabled) {
            stop("Fishing stopped.");
            return;
        }
        long now = System.nanoTime();
        LocalPlayer p = mc.player;
        if (mc.gui.screen() != null) {
            cycle.pause(now);
            release();
            status = "Paused (menu open)";
            return;
        }
        cycle.resume(now);
        Vec3 pos = p.position();
        if (lastPos != null && pos.distanceToSqr(lastPos) > 16.0) {
            // the original reacts to the server's teleport packet; a jump of more than 4 blocks per tick is the same event
            cycle.teleport(now, cycle.phase == FishingCycle.Phase.COMBAT);
        }
        lastPos = pos;
        control.setKeyDown(mc.options.keyShift, Config.get().autoFishingCrouch && cycle.phase != FishingCycle.Phase.COMBAT);
        FishingSettings s = FishingSettings.current();
        observeCohort(mc, now, s);
        FishingCycle.Frame frame = frame(mc);
        cycle.tick(frame, s, now, port);
        status = switch (cycle.phase) {
            case CAST_DELAY -> "Casting";
            case WAIT_HOOK -> "Waiting for the hook";
            case WAIT_BITE -> {
                Long age = cycle.biteAge(now);
                yield s.trophy() && age != null ? String.format(Locale.ROOT, "Waiting for a bite (%.1fs)", age / 1e9) : "Waiting for a bite";
            }
            case REEL -> "Reeling";
            case DETECT -> "Checking catch";
            case COMBAT -> "Killing sea creature";
            case RETURN -> "Returning to spot";
            case REST -> "Taking a short break";
            case LOOK_LEFT, LOOK_RIGHT, LOOK_BACK -> "Checking surroundings";
            case OFF -> "Stopped";
        };
    }

    // ---- frame (AutoFishing.fishingFrame) ----

    /** FishingHookTimer.seconds: "!!!" = 0, legacy "§e§l1.2", or plain yellow-bold number. */
    static Double timerSeconds(Component name) {
        String raw = name.getString();
        if (raw.replaceAll("§.", "").equals("!!!")) {
            return 0.0;
        }
        Matcher legacy = LEGACY_TIMER.matcher(raw);
        if (legacy.matches()) {
            return Double.parseDouble(legacy.group(1));
        }
        if (!NUMBER.matcher(raw).matches()) {
            return null;
        }
        boolean[] yellowBold = {true};
        name.visit((Style style, String text) -> {
            if (!text.isEmpty()) {
                TextColor c = style.getColor();
                if (!(style.isBold() && c != null && c.getValue() == 0xFFFF55)) {
                    yellowBold[0] = false;
                }
            }
            return Optional.empty();
        }, Style.EMPTY);
        return yellowBold[0] ? Double.parseDouble(raw) : null;
    }

    private static FishingCycle.Frame frame(Minecraft mc) {
        LocalPlayer player = mc.player;
        FishingHook hook = player.fishing;
        List<ArmorStand> markers = mc.level.getEntitiesOfClass(ArmorStand.class, player.getBoundingBox().inflate(18.0),
                a -> a.hasCustomName() && a.getCustomName() != null && timerOrBite(a.getCustomName()));
        Integer marker = null;
        if (hook != null) {
            List<FishingHook> otherHooks = mc.level.getEntitiesOfClass(FishingHook.class, hook.getBoundingBox().inflate(6.0), h -> h != hook);
            double best = Double.MAX_VALUE;
            for (ArmorStand a : markers) {
                if (a.distanceToSqr(hook) > 9.0 || !a.getCustomName().getString().contains("!!!")) {
                    continue;
                }
                boolean ours = true;
                for (FishingHook other : otherHooks) {
                    if (other.distanceToSqr(a) <= hook.distanceToSqr(a) + 0.1) {
                        ours = false;
                        break;
                    }
                }
                double d = a.distanceToSqr(hook);
                if (ours && d < best) {
                    best = d;
                    marker = a.getId();
                }
            }
        }
        Set<Integer> ids = new HashSet<>();
        for (ArmorStand a : markers) {
            if (a.getCustomName().getString().contains("!!!")) {
                ids.add(a.getId());
            }
        }
        return new FishingCycle.Frame(hook != null ? hook.getId() : null, marker, ids);
    }

    private static boolean timerOrBite(Component name) {
        return name.getString().contains("!!!") || timerSeconds(name) != null;
    }

    // ---- sea creatures (FishingTags / FishingCatch) ----

    private static double number(String text) {
        String t = text.replace(",", "").toLowerCase(Locale.ROOT);
        double mult = 1;
        char last = t.isEmpty() ? ' ' : t.charAt(t.length() - 1);
        switch (last) {
            case 'k' -> mult = 1e3;
            case 'm' -> mult = 1e6;
            case 'b' -> mult = 1e9;
            case 't' -> mult = 1e12;
            default -> { }
        }
        if (mult != 1) {
            t = t.substring(0, t.length() - 1);
        }
        try {
            return Double.parseDouble(t) * mult;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static List<Candidate> candidates(Minecraft mc, FishingSettings s) {
        List<Candidate> out = new ArrayList<>();
        for (ArmorStand stand : mc.level.getEntitiesOfClass(ArmorStand.class, mc.player.getBoundingBox().inflate(24.0),
                a -> a.hasCustomName() && a.getCustomName() != null)) {
            String raw = stand.getCustomName().getString().replaceAll("§.", "");
            Matcher hm = HEALTH.matcher(raw);
            if (!hm.find()) {
                continue;
            }
            String name = LEVEL.matcher(raw.substring(0, hm.start())).replaceFirst("").trim().toLowerCase(Locale.ROOT)
                    .replace('’', '\'');
            String match = null;
            for (String sc : SEA_CREATURES) {
                if (name.endsWith(sc) && (match == null || sc.length() > match.length())) {
                    match = sc;
                }
            }
            if (match == null || (s.ignoreSquids() && (match.equals("squid") || match.equals("night squid")))) {
                continue;
            }
            LivingEntity mob = null;
            double best = Double.MAX_VALUE;
            for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, stand.getBoundingBox().inflate(1.5, 4.0, 1.5),
                    e -> !(e instanceof ArmorStand) && !(e instanceof Player) && e.isAlive())) {
                double d = e.distanceToSqr(stand);
                if (e.getY() <= stand.getY() + 0.5 && d < best) {
                    best = d;
                    mob = e;
                }
            }
            if (mob != null) {
                out.add(new Candidate(mob.getUUID(), mob, stand, match, number(hm.group(1))));
            }
        }
        return out;
    }

    private static void clearCohort() {
        cohortBaseline = Set.of();
        acquired.clear();
        retired.clear();
        cohortBegan = Long.MIN_VALUE;
        doubleAt = Long.MIN_VALUE;
        activeTarget = null;
    }

    private static boolean cohortOpen(long now) {
        return cohortBegan != Long.MIN_VALUE && now - cohortBegan <= 3 * FishingCycle.SECOND;
    }

    private static void beginCohort(Minecraft mc, Vec3 origin, long now) {
        Set<UUID> before = new HashSet<>();
        for (Candidate c : candidates(mc, FishingSettings.current())) {
            before.add(c.uuid());
        }
        cohortOrigin = origin;
        cohortBaseline = before;
        cohortBegan = now;
        acquired.clear();
        retired.clear();
        if (doubleAt < now - FishingCycle.SECOND) {
            doubleAt = Long.MIN_VALUE;
        }
    }

    private static void observeCohort(Minecraft mc, long now, FishingSettings s) {
        if (!cohortOpen(now)) {
            return;
        }
        int capacity = doubleAt != Long.MIN_VALUE && doubleAt >= cohortBegan - FishingCycle.SECOND
                && doubleAt <= cohortBegan + 3 * FishingCycle.SECOND ? 2 : 1;
        int remaining = capacity - acquired.size();
        if (remaining <= 0) {
            return;
        }
        List<Candidate> fresh = new ArrayList<>();
        for (Candidate c : candidates(mc, s)) {
            if (!cohortBaseline.contains(c.uuid()) && !acquired.containsKey(c.uuid()) && !retired.contains(c.uuid()) && c.hp() > 0
                    && c.mob().position().distanceToSqr(cohortOrigin) <= 64.0) {
                fresh.add(c);
            }
        }
        fresh.sort((a, b) -> Double.compare(a.mob().position().distanceToSqr(cohortOrigin), b.mob().position().distanceToSqr(cohortOrigin)));
        if (fresh.size() <= remaining || fresh.get(remaining).mob().position().distanceToSqr(cohortOrigin)
                - fresh.get(remaining - 1).mob().position().distanceToSqr(cohortOrigin) > 0.25) {
            for (int i = 0; i < Math.min(remaining, fresh.size()); i++) {
                acquired.put(fresh.get(i).uuid(), fresh.get(i));
            }
        }
    }

    private static List<Candidate> targets() {
        List<Candidate> out = new ArrayList<>();
        for (Candidate c : acquired.values()) {
            if (!retired.contains(c.uuid())) {
                out.add(c);
            }
        }
        return out;
    }

    // ---- weapons (FishingWeapons) ----

    private static String plain(String s) {
        return s.replaceAll("§.", "").replace('’', '\'').toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private static boolean matches(String mode, ItemStack stack) {
        String name = plain(stack.getHoverName().getString());
        return switch (mode) {
            case "hyperion" -> {
                ItemLore lore = stack.get(DataComponents.LORE);
                if (lore != null) {
                    for (Component line : lore.lines()) {
                        if (plain(line.getString()).contains("ability: wither impact")) {
                            yield true;
                        }
                    }
                }
                yield false;
            }
            case "scepter" -> name.contains("spirit scepter") || name.contains("spirit sceptre");
            case "midas" -> name.contains("midas staff");
            case "whip" -> name.contains("soul whip") || name.contains("flaming flay");
            default -> false;
        };
    }

    /** Returns {mode, slot} or null. "auto" picks the first ability weapon in the hotbar, else melee. */
    private static Object[] chooseWeapon(LocalPlayer p, FishingSettings s) {
        List<String> order = s.killMode().equals("auto") ? List.of("hyperion", "scepter", "midas", "whip") : List.of(s.killMode());
        for (String mode : order) {
            for (int i = 0; i < 9; i++) {
                if (i != rodSlot && matches(mode, p.getInventory().getItem(i))) {
                    return new Object[] {mode, i};
                }
            }
        }
        if (s.killMode().equals("auto") || s.killMode().equals("melee") || s.killMode().equals("other")) {
            int slot = Math.clamp(s.weaponSlot(), 1, 9) - 1;
            return slot == rodSlot ? null : new Object[] {s.killMode().equals("other") ? "other" : "melee", slot};
        }
        return null;
    }

    // ---- the Port ----

    private static final FishingCycle.Port port = new FishingCycle.Port() {
        @Override
        public FishingCycle.Delivery use(boolean reel, boolean caught) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer p = mc.player;
            if (reel && p.fishing == null) {
                return FishingCycle.Delivery.SKIPPED;
            }
            if (!(p.getInventory().getItem(rodSlot).getItem() instanceof FishingRodItem)) {
                return FishingCycle.Delivery.FAILED;
            }
            if (control.selectHotbar(rodSlot) != PlayerController.HotbarResult.READY) {
                return FishingCycle.Delivery.WAIT;
            }
            Vec3 hookPos = reel && p.fishing != null ? p.fishing.position() : null;
            if (!control.useItem()) {
                return FishingCycle.Delivery.WAIT;
            }
            if (reel) {
                reeledAt = System.nanoTime();
                if (caught) {
                    catches++;
                    beginCohort(mc, hookPos, reeledAt);
                }
            }
            return FishingCycle.Delivery.DONE;
        }

        @Override
        public boolean aimCast(boolean adjusted) {
            release();
            if (control.selectHotbar(rodSlot) != PlayerController.HotbarResult.READY) {
                return false;
            }
            if (adjusted && adjustment == null) {
                adjustment = new float[] {(float) (random.nextDouble() * 4 - 2), (float) (random.nextDouble() * 3 - 1.5)};
            }
            if (!adjusted) {
                adjustment = null;
            }
            float y = yaw + (adjustment != null ? adjustment[0] : 0);
            float x = pitch + (adjustment != null ? adjustment[1] : 0);
            return control.rotateTo(y, Math.clamp(x, -89.5F, 89.5F), 90, 360.0F, 0.5F, 0.0F);
        }

        @Override
        public void subtleLook(long now) {
            double seconds = (double) (now % 120_000_000_000L) / 1e9;
            control.rotateTo(yaw + (float) (Math.sin(seconds * 0.6) * 1.15), pitch + (float) (Math.sin(seconds * 0.37) * 0.3),
                    500, 24.0F, 0.5F, 0.0F); // the original's "slow" aim
        }

        @Override
        public boolean hasTargets() {
            return !targets().isEmpty() || cohortOpen(System.nanoTime());
        }

        @Override
        public FishingCycle.Progress fight(long now) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            FishingSettings s = FishingSettings.current();
            if (s.killMode().equals("off")) {
                return FishingCycle.Progress.DONE;
            }
            List<Candidate> available = targets();
            Candidate candidate = null;
            for (Candidate c : available) {
                if (c.uuid().equals(activeTarget)) {
                    candidate = c;
                }
            }
            if (candidate == null && !available.isEmpty()) {
                candidate = available.get(0);
            }
            if (candidate == null) {
                release();
                return !acquired.isEmpty() || !cohortOpen(now) ? FishingCycle.Progress.DONE : FishingCycle.Progress.WAIT;
            }
            LivingEntity mob = candidate.mob();
            double hp = currentHp(candidate);
            if (mob.isRemoved() || !mob.isAlive() || hp <= 0) {
                retired.add(candidate.uuid());
                activeTarget = null;
                kills++;
                release();
                return FishingCycle.Progress.WAIT;
            }
            if (!candidate.uuid().equals(activeTarget)) {
                release();
                activeTarget = candidate.uuid();
                activeSince = now;
                lastProgress = now;
                lastHp = hp;
                cadence.reset();
            }
            if (hp < lastHp) {
                lastHp = hp;
                lastProgress = now;
            }
            if (now - lastProgress > 30 * FishingCycle.SECOND || now - activeSince > 120 * FishingCycle.SECOND) {
                msg("§cCouldn't kill " + candidate.name() + "! §aContinuing Fishing now.");
                retired.add(candidate.uuid());
                activeTarget = null;
                return FishingCycle.Progress.WAIT;
            }
            if (player.distanceToSqr(mob) > 144.0) {
                retired.add(candidate.uuid());
                activeTarget = null;
                return FishingCycle.Progress.WAIT;
            }
            Object[] choice = chooseWeapon(player, s);
            if (choice == null) {
                stop("Couldn't find the weapon for kill mode \"" + s.killMode() + "\" in your hotbar. Fishing stopped.");
                return FishingCycle.Progress.WAIT;
            }
            String mode = (String) choice[0];
            int slot = (Integer) choice[1];
            boolean lookDown = mode.equals("hyperion") || (mode.equals("other") && s.aimLookDown());
            boolean aimed;
            if (lookDown) {
                aimed = control.rotateTo(player.getYRot(), 88.0F, 90, 360.0F, 0.5F, 10.0F);
            } else {
                aimed = control.lookAt(mob.position().add(0, mode.equals("whip") ? mob.getBbHeight() * 0.48 : 0.08, 0),
                        90, 360.0F, 0.5F, 10.0F);
            }
            if (control.selectHotbar(slot) != PlayerController.HotbarResult.READY) {
                return FishingCycle.Progress.WAIT;
            }
            if (!FishingCycle.killReady(reeledAt, now, s.reelKillDelaySeconds()) || !aimed) {
                cadence.reset();
                return FishingCycle.Progress.WAIT;
            }
            if (mode.equals("melee") || (mode.equals("other") && s.leftClick())) {
                cadence.tick(s.meleeCps());
                if (cadence.ready() && player.distanceToSqr(mob) <= 3.5 * 3.5) {
                    control.attack(mob);
                    cadence.delivered();
                }
                return FishingCycle.Progress.WAIT;
            }
            if (now >= nextAbility) {
                control.useItem();
                nextAbility = now + cycle.abilityDelay(mode.equals("hyperion"));
            }
            return FishingCycle.Progress.WAIT;
        }

        @Override
        public FishingCycle.Progress restore(long now) {
            LocalPlayer p = Minecraft.getInstance().player;
            Vec3 feet = p.position();
            boolean near = Math.pow(feet.x - anchor.x, 2) + Math.pow(feet.z - anchor.z, 2) <= 1.25 * 1.25
                    && Math.abs(feet.y - anchor.y) <= (p.isInWater() ? 1.75 : 1.25);
            if (!near) {
                return FishingCycle.Progress.FAILED;
            }
            release();
            boolean aligned = control.rotateTo(yaw, pitch, 90, 360.0F, 0.5F, 0.0F);
            if (control.selectHotbar(rodSlot) != PlayerController.HotbarResult.READY || !aligned) {
                return FishingCycle.Progress.WAIT;
            }
            if (p.getDeltaMovement().horizontalDistance() > (p.isInWater() ? 0.15 : 0.08)) {
                return FishingCycle.Progress.WAIT;
            }
            if (!cohortOpen(now)) {
                acquired.clear();
                retired.clear();
                cohortBegan = Long.MIN_VALUE;
            }
            activeTarget = null;
            return FishingCycle.Progress.DONE;
        }

        @Override
        public boolean scanLook(int step) {
            return control.rotateTo(yaw + step * 35.0F, pitch, 90, 360.0F, 0.5F, 0.0F);
        }

        @Override
        public void release() {
            AutoFishing.release();
        }

        @Override
        public void stop(String reason) {
            AutoFishing.stop(reason);
        }
    };

    private static double currentHp(Candidate c) {
        Entity e = c.stand();
        if (e.isRemoved() || !(e instanceof ArmorStand a) || a.getCustomName() == null) {
            return c.mob().isAlive() ? c.hp() : 0;
        }
        Matcher hm = HEALTH.matcher(a.getCustomName().getString().replaceAll("§.", ""));
        return hm.find() ? number(hm.group(1)) : c.hp();
    }

    // ---- HUD (FishingHud, simplified) ----

    private static void render(GuiGraphicsExtractor g) {
        if (!running || !Config.get().autoFishingHud) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        long secs = (System.nanoTime() - startedAt) / FishingCycle.SECOND;
        String[] lines = {
                "§b§lCleanSky Fisher",
                "§7Status: §f" + status,
                "§7Catches: §f" + catches + "  §7Kills: §f" + kills,
                "§7Kill Mode: §f" + FishingSettings.current().killMode(),
                String.format(Locale.ROOT, "§7Time: §f%d:%02d:%02d", secs / 3600, (secs / 60) % 60, secs % 60),
                "§8Press the key again to stop"
        };
        int w = 0;
        for (String l : lines) {
            w = Math.max(w, mc.font.width(l));
        }
        int x = 6;
        int y = 60;
        g.fill(x - 3, y - 3, x + w + 3, y + lines.length * 10 + 1, 0x90000000);
        for (int i = 0; i < lines.length; i++) {
            g.text(mc.font, lines[i], x, y + i * 10, 0xFFFFFFFF);
        }
    }
}
