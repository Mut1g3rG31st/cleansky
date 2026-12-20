package dev.cleansky.features.slayers;

import dev.cleansky.Config;
import dev.cleansky.util.ScoreboardUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Slayer Focus / "Hide other mobs during boss" (user request, <b>not in the original</b>): as soon as your
 * own slayer boss has spawned (found by the Slayer HP Display scan: "&lt;you&gt;'s SLAYER BOSS" /
 * "Spawned by: &lt;you&gt;"), or you hit someone else's slayer boss, every other mob stops being rendered
 * until that boss is dead or gone. Your own boss wins over a hit one.
 *
 * Still shown: players, the focused boss and its name tags, slayer minibosses and their name tags (see
 * {@link SlayerMinibossESP}), unnamed armor stands (boss parts such as Voidgloom heads/beacons), and
 * everything that isn't a living entity (items, projectiles). Named armor stands elsewhere (other mobs' name
 * tags) are hidden. Entities are only skipped by the renderer ({@code mixin/EntityRendererMixin}).
 *
 * "Only boss hittable during boss" (separate toggle): while a boss is focused, your crosshair passes through
 * every other mob, minibosses included ({@code mixin/LocalPlayerPickMixin} filters the client's own crosshair
 * ray). Nothing is sent; you still have to click yourself.
 *
 * {@code /cs show boss <player>} (carriers): only that player's boss is shown, whatever the toggle above
 * says, and it wins over your own and a hit boss; {@code /cs show off} ends it. Its owner is read from the
 * boss's "Spawned by" / "'s SLAYER BOSS" name tag. Not saved, ends on restart.
 *
 * Hit bosses and the shown player's boss are what the {@link SlayerCounter} counts for carries: when one of
 * them dies, it is a finished boss (each counted once).
 */
public final class SlayerFocus {
    private static LivingEntity hitBoss;
    /** Carry bosses being watched for their death (hit boss, shown player's boss) with their last labels. */
    private static final java.util.Map<LivingEntity, Watched> watched = new java.util.HashMap<>();

    /** Last name-tag lines of a watched boss and when it was first seen (for the kill time). */
    private static final class Watched {
        List<String> labels;
        final long firstSeen = System.currentTimeMillis();

        Watched(List<String> labels) {
            this.labels = labels;
        }
    }
    private static ClientLevel watchedWorld;
    /** Player set with /cs show boss, or null. */
    private static String shownPlayer;

    private SlayerFocus() {}

    public static void init() {
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && SlayerHPDisplay.isBossBody(entity) && entity != SlayerHPDisplay.ownBoss() && entity != hitBoss) {
                hitBoss = (LivingEntity) entity;
                watch(hitBoss);
            }
            return InteractionResult.PASS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(SlayerFocus::tick);
    }

    private static void watch(LivingEntity boss) {
        ClientLevel level = Minecraft.getInstance().level;
        if (watchedWorld != level) {
            watched.clear();
            watchedWorld = level;
        }
        watched.computeIfAbsent(boss, b -> new Watched(SlayerHPDisplay.labelsOf(b)));
    }

    private static void tick(Minecraft mc) {
        LivingEntity shown = shownBoss();
        if (alive(shown) && shown != SlayerHPDisplay.ownBoss()) {
            watch(shown);
        }
        for (String customer : SlayerCarries.customers()) {
            LivingEntity boss = SlayerHPDisplay.bossOf(customer);
            if (alive(boss) && boss != SlayerHPDisplay.ownBoss()) {
                watch(boss);
            }
        }
        if (hitBoss != null && !alive(hitBoss)) {
            hitBoss = null;
        }
        if (mc.level != watchedWorld) {
            watched.clear(); // world change: nothing died, nothing counted
            return;
        }
        var it = watched.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            LivingEntity boss = e.getKey();
            List<String> now = SlayerHPDisplay.labelsOf(boss);
            if (!now.isEmpty()) {
                e.getValue().labels = now;
            }
            boolean died = boss.isDeadOrDying()
                    || (boss.isRemoved() && boss.getRemovalReason() == Entity.RemovalReason.KILLED);
            if (died) {
                List<String> labels = e.getValue().labels;
                SlayerCounter.onCarryKill(labels, System.currentTimeMillis() - e.getValue().firstSeen);
                for (String line : labels) {
                    String owner = SlayerBossLabels.ownerName(line);
                    if (owner != null) {
                        SlayerCarries.bossDied(owner);
                        break;
                    }
                }
                it.remove();
            } else if (boss.isRemoved()) {
                it.remove(); // gone without dying (despawned / out of range): not counted
            }
        }
    }

    // ---- /cs show boss ----

    public static String shownPlayer() {
        return shownPlayer;
    }

    public static void showBoss(String player) {
        shownPlayer = player;
        dev.cleansky.Chat.info("\u00a7aShowing only \u00a7f" + player + "\u00a7a's slayer boss. \u00a77/cs show off to stop.");
    }

    public static void showOff() {
        shownPlayer = null;
        dev.cleansky.Chat.info("\u00a77Showing all mobs again.");
    }

    private static LivingEntity shownBoss() {
        return SlayerHPDisplay.bossOf(shownPlayer);
    }

    private static boolean alive(Entity e) {
        return e != null && e.isAlive() && !e.isRemoved();
    }

    /** The boss everything else is hidden for, or null. */
    private static Entity focus() {
        if (shownPlayer != null) {
            LivingEntity shown = shownBoss();
            if (alive(shown)) {
                return shown;
            }
        }
        LivingEntity own = SlayerHPDisplay.ownBoss();
        if (alive(own)) {
            return own;
        }
        return alive(hitBoss) ? hitBoss : null;
    }

    /** Called by the crosshair mixin: true = your crosshair ignores this entity. */
    public static boolean passThrough(Entity entity) {
        if (!Config.get().slayerOnlyBossHittable || !(entity instanceof LivingEntity) || entity instanceof Player
                || entity instanceof ArmorStand) {
            return false;
        }
        Entity focus = focus();
        return focus != null && entity != focus && ScoreboardUtil.inSkyblock();
    }

    /** Called by the renderer mixin for every entity it is about to draw. */
    public static boolean shouldHide(Entity entity) {
        if (!(Config.get().slayerHideOtherMobs || shownPlayer != null) || !(entity instanceof LivingEntity)
                || entity instanceof Player) {
            return false;
        }
        Entity focus = focus();
        if (focus == null || entity == focus || !ScoreboardUtil.inSkyblock()) {
            return false;
        }
        if (SlayerMinibossESP.isMiniboss(entity)) {
            return false;
        }
        if (entity instanceof ArmorStand stand) {
            if (stand.getCustomName() == null || SlayerMinibossESP.isMinibossLabel(stand)) {
                return false;
            }
            // The boss's own name/timer/owner tags stack right above it.
            return !focus.getBoundingBox().inflate(1.0, 3.0, 1.0).contains(stand.position());
        }
        return true;
    }
}
