package dev.cleansky.features.diana;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.KeyBinds;
import dev.cleansky.Settings;
import dev.cleansky.features.prices.ItemPrices;
import dev.cleansky.gui.MovableHud;
import dev.cleansky.render.Esp;
import dev.cleansky.render.WorldRender;
import dev.cleansky.render.WorldText;
import dev.cleansky.util.AlertBanner;
import dev.cleansky.util.Island;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mythological Ritual helper (user request, <b>not in the original</b>): marks Griffin burrows from their particles, guesses
 * the next one from the spade's trail ({@link BurrowGuess}), names the nearest warp, counts burrows and creatures and marks rare
 * creatures. Only on the Hub with a spade in the hotbar. Particle values, texts and warp points are facts taken from SkyHanni.
 *
 * <p>Reads particles and chat. It sends something only when you press the warp key ({@code /warp}) and, if you turned that on,
 * one party message when you dig up a rare creature.
 * <p>Simplified: the arrows after digging a burrow aren't read, use the spade for the next guess.
 */
public final class BurrowHelper {
    private static final Set<String> SPADES = Set.of("ANCESTRAL_SPADE", "ARCHAIC_SPADE", "DEIFIC_SPADE");
    private static final Set<String> RARE = Set.of("Minos Inquisitor", "Sphinx", "King Minos", "Manticore");
    private static final Pattern DUG = Pattern.compile("^You (?:dug out a Griffin Burrow|finished the Griffin burrow chain)! \\((\\d+)/(\\d+)\\)$");
    private static final Pattern CREATURE = Pattern.compile("^[\\w ]+! You dug out (?:an? )?([A-Z][A-Za-z ]+)!$");
    private static final Pattern COINS = Pattern.compile("^Wow! You dug out ([\\d,.]+) coins!$");
    private static final Pattern PARTY = Pattern.compile("^Party > (?:\\[[^]]+] )?(\\w{1,16})[^:]*: .*?x: ?(-?\\d+(?:\\.\\d+)?),? y: ?(-?\\d+(?:\\.\\d+)?),? z: ?(-?\\d+(?:\\.\\d+)?)(.*)$");
    private static final long TRAIL_MS = 3000;
    /** Particles come only near a burrow and only with the spade in hand. */
    private static final double SEEN_RANGE = 14;
    private static final long GONE_MS = 4000;
    private static final long RARE_MS = 75_000;

    private enum Type {
        START("\u00a7aStart", 0.3F, 1F, 0.3F), MOB("\u00a7cMob", 1F, 0.3F, 0.3F), TREASURE("\u00a76Treasure", 1F, 0.7F, 0.1F);

        final String label;
        final float r;
        final float g;
        final float b;

        Type(String label, float r, float g, float b) {
            this.label = label;
            this.r = r;
            this.g = g;
            this.b = b;
        }
    }

    private static final class Burrow {
        Type type;
        boolean enchant;
        long seen;
    }

    private record Warp(String name, String command, double x, double y, double z, int extra) {
        /** Way from the warp, with a surcharge for detours. */
        double distance(Vec3 to) {
            return to.distanceTo(new Vec3(x, y, z)) + extra;
        }
    }

    private static final List<Warp> WARPS = List.of(new Warp("Hub", "hub", 0.5, 77, -0.5, 0), new Warp("Castle", "castle", -250, 130, 45, 10),
            new Warp("Crypt", "crypt", -160.5, 62, -106.5, 15), new Warp("Dark Auction", "da", 91.5, 75, 173.5, 2),
            new Warp("Museum", "museum", 29, 72, 1, 2), new Warp("Wizard", "wizard", 44.5, 119, 93.5, 0),
            new Warp("Stonks", "stonks", -36.5, 70, -81.5, 5), new Warp("Taylor", "taylor", 29.5, 73, -41.5, 2));

    private static final Map<BlockPos, Burrow> burrows = new HashMap<>();
    private static final BurrowGuess trail = new BurrowGuess();
    private static BlockPos guess;
    private static long spadeUsed;
    private static BlockPos clicked;
    private static BlockPos dug;
    private static long dugAt;
    private static Vec3 rare;
    private static String rareName;
    private static long rareAt;
    private static boolean active;
    private static long spadeHeldSince;
    private static Object world;
    private static Warp warp;
    private static Warp sentWarp;
    private static long warpSentAt;

    // this session
    private static final Map<String, Integer> creatures = new TreeMap<>();
    private static int count;
    private static int feathers;
    private static double coins;
    private static long activeMs;
    private static long lastEvent;

    private BurrowHelper() {}

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(BurrowHelper::tick);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onChat(message.getString().replaceAll("\u00a7.", "").trim());
            }
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide()) {
                spade();
            }
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide()) {
                click(hit.getBlockPos());
                spade();
            }
            return InteractionResult.PASS;
        });
        AttackBlockCallback.EVENT.register((player, level, hand, pos, side) -> {
            if (level.isClientSide()) {
                click(pos);
            }
            return InteractionResult.PASS;
        });
        WorldRender.register(BurrowHelper::render);
        WorldText.register(BurrowHelper::texts);
        MovableHud.register("diana", "Diana", (gw, gh) -> new int[] {4, 90, 130, 90}, (ctx, delta) -> {
            if (!active || !Config.get().dianaStats) {
                return;
            }
            int y = 90;
            for (String line : stats()) {
                ctx.text(Minecraft.getInstance().font, line, 4, y, 0xFFFFFFFF);
                y += 10;
            }
        });
        MovableHud.register("diana_warp", "Diana warp", (gw, gh) -> new int[] {gw / 2 - 70, gh / 2 + 24, 140, 10}, (ctx, delta) -> {
            if (active && warp != null) {
                String key = KeyBinds.DIANA_WARP.isUnbound() ? "\u00a78/warp " + warp.command
                        : "\u00a78" + KeyBinds.DIANA_WARP.getTranslatedKeyMessage().getString();
                ctx.centeredText(Minecraft.getInstance().font, "\u00a7bWarp: " + warp.name + " " + key, ctx.guiWidth() / 2, ctx.guiHeight() / 2 + 24, 0xFFFFFFFF);
            }
        });
    }

    private static boolean holdsSpade(LocalPlayer p) {
        return SPADES.contains(ItemPrices.rawId(p.getMainHandItem()));
    }

    private static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (mc.level != world) {
            world = mc.level;
            burrows.clear();
            guess = null;
            rare = null;
            trail.reset();
        }
        if (p != null && p.tickCount % 10 == 0 || p == null) {
            active = p != null && Config.get().dianaHelper && Island.is("Hub") && hasSpade(p);
        }
        boolean pressed = KeyBinds.DIANA_WARP.consumeClick();
        if (!active) {
            warp = null;
            return;
        }
        long now = System.currentTimeMillis();
        if (!holdsSpade(p)) {
            spadeHeldSince = 0;
        } else if (spadeHeldSince == 0) {
            spadeHeldSince = now;
        }
        if (spadeHeldSince != 0 && now - spadeHeldSince > GONE_MS) {
            burrows.entrySet().removeIf(e -> now - e.getValue().seen > GONE_MS && Vec3.atCenterOf(e.getKey()).closerThan(p.position(), SEEN_RANGE));
        }
        if (rare != null && now - rareAt > RARE_MS) {
            rare = null;
        }
        if (now - lastEvent < 120_000) {
            activeMs += 50;
        }
        warp = Config.get().dianaWarp ? bestWarp(p.position()) : null;
        if (pressed && warp != null && mc.gui.screen() == null && !Settings.uiOnly() && now - warpSentAt > 1000) {
            sentWarp = warp;
            warpSentAt = now;
            p.connection.sendCommand("warp " + warp.command);
        }
    }

    private static boolean hasSpade(LocalPlayer p) {
        for (int i = 0; i < 9; i++) {
            if (SPADES.contains(ItemPrices.rawId(p.getInventory().getItem(i)))) {
                return true;
            }
        }
        return false;
    }

    // ---- particles ----

    /** Client thread, from ClientPacketListenerMixin; only reads. */
    public static void onParticle(ClientboundLevelParticlesPacket packet) {
        if (active) {
            particle(packet.getParticle().getType(), packet.getX(), packet.getY(), packet.getZ(), packet.getXDist(), packet.getYDist(),
                    packet.getZDist(), packet.getMaxSpeed(), packet.getCount());
        }
    }

    private static boolean near(float a, double b) {
        return Math.abs(a - b) < 0.005;
    }

    static void particle(ParticleType<?> type, double x, double y, double z, float dx, float dy, float dz, float speed, int n) {
        long now = System.currentTimeMillis();
        if (type == ParticleTypes.DRIPPING_LAVA && n == 2 && near(speed, -0.5)) {
            if (now - spadeUsed < TRAIL_MS && trail.add(new Vec3(x, y, z))) {
                Vec3 end = trail.solve();
                if (end != null) {
                    guess = BlockPos.containing(end.x, end.y - 0.5, end.z);
                }
            }
            return;
        }
        Type found = null;
        boolean enchant = false;
        if (type == ParticleTypes.ENCHANT && n == 5 && near(speed, 0.05) && near(dx, 0.5) && near(dy, 0.4) && near(dz, 0.5)) {
            enchant = true;
        } else if (near(speed, 0.01) && near(dy, 0.1)) {
            boolean wide = near(dx, 0.5) && near(dz, 0.5);
            if (type == ParticleTypes.ENCHANTED_HIT && n == 4 && wide) {
                found = Type.START;
            } else if (type == ParticleTypes.CRIT && n == 3 && wide) {
                found = Type.MOB;
            } else if (type == ParticleTypes.DRIPPING_LAVA && n == 2 && near(dx, 0.35) && near(dz, 0.35)) {
                found = Type.TREASURE;
            }
        }
        if (!enchant && found == null) {
            return;
        }
        BlockPos pos = BlockPos.containing(x, y + 0.001, z).below();
        if (pos.equals(dug) && now - dugAt < 5000) {
            return; // its last particles
        }
        Burrow b = burrows.computeIfAbsent(pos, k -> new Burrow());
        b.seen = now;
        b.enchant |= enchant;
        if (found != null) {
            b.type = found;
        }
        if (known(b) && guess != null && guess.distToCenterSqr(Vec3.atCenterOf(pos)) < 15 * 15) {
            guess = null; // that's the one
        }
    }

    private static boolean known(Burrow b) {
        return b.enchant && b.type != null;
    }

    private static void spade() {
        LocalPlayer p = Minecraft.getInstance().player;
        // the ability can't be used again while its trail is still running
        if (active && p != null && holdsSpade(p) && System.currentTimeMillis() - spadeUsed > 500) {
            spadeUsed = System.currentTimeMillis();
            trail.reset();
        }
    }

    private static void click(BlockPos pos) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (active && p != null && holdsSpade(p)) {
            clicked = pos.immutable();
        }
    }

    // ---- chat ----

    private static void onChat(String text) {
        if (!Config.get().dianaHelper || !Island.is("Hub")) {
            return;
        }
        long now = System.currentTimeMillis();
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) {
            return;
        }
        if (text.equals("You haven't unlocked this fast travel destination!") && sentWarp != null && now - warpSentAt < 2000) {
            Config.get().dianaLockedWarps.add(sentWarp.command);
            Config.save();
            Chat.info("\u00a77Warp \u00a7f" + sentWarp.name + " \u00a77isn't unlocked and won't be suggested again (\u00a7f/cs diana warps\u00a77 resets that).");
            return;
        }
        Matcher m = PARTY.matcher(text);
        if (m.matches()) {
            if (Config.get().dianaRare && !m.group(1).equals(p.getGameProfile().name())) {
                Vec3 at = new Vec3(Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3)), Double.parseDouble(m.group(4)));
                String name = rareIn(m.group(5));
                mark(at, name + " (" + m.group(1) + ")", now);
            }
            return;
        }
        m = DUG.matcher(text);
        if (m.matches()) {
            count++;
            dev.cleansky.features.tracker.Achievements.add("burrows", 1);
            lastEvent = now;
            dug = clicked;
            dugAt = now;
            if (clicked != null) {
                burrows.remove(clicked);
            }
            if (guess != null && (clicked == null || guess.closerThan(clicked, 15))) {
                guess = null;
            }
            return;
        }
        if (text.equals("RARE DROP! You dug out a Griffin Feather!")) {
            feathers++;
            return;
        }
        m = COINS.matcher(text);
        if (m.matches()) {
            coins += Double.parseDouble(m.group(1).replace(",", ""));
            return;
        }
        m = CREATURE.matcher(text);
        if (m.matches() && !m.group(1).startsWith("Griffin")) {
            String name = m.group(1);
            creatures.merge(name, 1, Integer::sum);
            dev.cleansky.features.tracker.Achievements.add("rarediana", RARE.contains(name) ? 1 : 0);
            lastEvent = now;
            if (RARE.contains(name) && Config.get().dianaRare) {
                mark(p.position(), name, now);
                if (Config.get().dianaShare && !Settings.uiOnly()) {
                    p.connection.sendCommand(String.format(Locale.ROOT, "pc x: %d, y: %d, z: %d | %s", p.getBlockX(), p.getBlockY(), p.getBlockZ(), name));
                }
            }
        }
    }

    /** "| Minos Inquisitor spawned", "I dug up an inquisitor" ... */
    private static String rareIn(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        return t.contains("inq") ? "Minos Inquisitor" : t.contains("sphinx") ? "Sphinx" : t.contains("king") ? "King Minos"
                : t.contains("manti") ? "Manticore" : "Rare mob";
    }

    private static void mark(Vec3 at, String name, long now) {
        rare = at;
        rareName = name;
        rareAt = now;
        AlertBanner.show("\u00a7c\u00a7l" + name, "\u00a77Diana", 1.5F);
    }

    // ---- target and warp ----

    /** Nearest known burrow, else the guess; a rare creature comes first. */
    private static Vec3 target(Vec3 from) {
        if (rare != null) {
            return rare;
        }
        Vec3 best = null;
        for (var e : burrows.entrySet()) {
            Vec3 at = Vec3.atCenterOf(e.getKey());
            if (known(e.getValue()) && (best == null || at.distanceTo(from) < best.distanceTo(from))) {
                best = at;
            }
        }
        return best != null ? best : guess == null ? null : Vec3.atCenterOf(guess);
    }

    private static Warp bestWarp(Vec3 from) {
        Vec3 to = target(from);
        if (to == null) {
            return null;
        }
        Warp best = null;
        for (Warp w : WARPS) {
            if (!Config.get().dianaLockedWarps.contains(w.command) && (best == null || w.distance(to) < best.distance(to))) {
                best = w;
            }
        }
        return best != null && from.distanceTo(to) - best.distance(to) > 25 ? best : null;
    }

    // ---- display ----

    private static void beacon(WorldRender.Frame f, BlockPos pos, float r, float g, float b) {
        Esp.box(f, new AABB(pos).inflate(0.01), r, g, b, 0.3F, 1F, true, 0.02F, true);
        Vec3 top = new Vec3(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        Esp.line(f, top, top.add(0, 60, 0), r, g, b, 0.5F, 0.15F, true);
    }

    private static void render(WorldRender.Frame f) {
        if (!active) {
            return;
        }
        burrows.forEach((pos, b) -> {
            if (known(b)) {
                beacon(f, pos, b.type.r, b.type.g, b.type.b);
            }
        });
        if (guess != null) {
            beacon(f, guess, 0.3F, 0.9F, 1F);
        }
        if (rare != null) {
            beacon(f, BlockPos.containing(rare), 1F, 0.2F, 0.9F);
        }
    }

    private static List<WorldText.Text> texts() {
        List<WorldText.Text> out = new ArrayList<>();
        LocalPlayer p = Minecraft.getInstance().player;
        if (!active || p == null) {
            return out;
        }
        burrows.forEach((pos, b) -> {
            if (known(b)) {
                label(out, p, b.type.label, Vec3.atCenterOf(pos));
            }
        });
        if (guess != null) {
            label(out, p, "\u00a7bGuess", Vec3.atCenterOf(guess));
        }
        if (rare != null) {
            label(out, p, "\u00a7d" + rareName, rare);
        }
        return out;
    }

    private static void label(List<WorldText.Text> out, LocalPlayer p, String name, Vec3 at) {
        double d = p.position().distanceTo(at);
        if (d < 3) {
            return; // right in front of you
        }
        out.add(WorldText.timer(name + " \u00a77" + Math.round(d) + "m", at.x, at.y + 2, at.z, (float) Math.max(1.8, d / 10), 0xFFFFFFFF));
    }

    private static List<String> stats() {
        List<String> out = new ArrayList<>();
        out.add("\u00a76\u00a7lDiana");
        double hours = activeMs / 3_600_000.0;
        out.add("\u00a7eBurrows: \u00a7f" + count + (hours > 0.02 ? " \u00a77(" + Math.round(count / hours) + "/h)" : ""));
        creatures.forEach((name, n) -> out.add((RARE.contains(name) ? "\u00a7d" : "\u00a72") + name + ": \u00a7f" + n));
        if (feathers > 0) {
            out.add("\u00a79Griffin Feather: \u00a7f" + feathers);
        }
        if (coins > 0) {
            out.add("\u00a76Coins: \u00a7f" + ItemPrices.coins(coins));
        }
        return out;
    }

    /** /cs diana reset */
    public static void reset() {
        creatures.clear();
        count = 0;
        feathers = 0;
        coins = 0;
        activeMs = 0;
        lastEvent = 0;
        Chat.info("\u00a7aDiana statistics reset.");
    }

    /** /cs diana warps */
    public static void resetWarps() {
        Config.get().dianaLockedWarps.clear();
        Config.save();
        Chat.info("\u00a7aAll Diana warps are suggested again.");
    }
}
