package dev.cleansky.features.camo;

import dev.cleansky.Config;
import dev.cleansky.render.WorldText;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Kill effects (user request, <b>not in the original</b>): lightning, confetti, "+1" and own sounds, all local. A kill is a mob
 * that dies within 3 s of your hit; arrows and abilities can't be told apart from other players' damage, so there is a
 * switch that counts every death within 10 blocks. Also starts {@link Ragdolls}.
 */
public final class KillEffects {
    private record Hit(LivingEntity mob, long at) {}

    private record PlusOne(double x, double y, double z, long at) {}

    private static final Map<Integer, Hit> hits = new HashMap<>();
    private static final Set<Integer> dead = new HashSet<>();
    private static final List<PlusOne> texts = new ArrayList<>();
    private static final Random random = new Random();
    private static Object world;
    private static int nextId = -7_000_000;

    private KillEffects() {}

    public static void init() {
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && entity instanceof LivingEntity mob && !(entity instanceof ArmorStand)) {
                hits.put(mob.getId(), new Hit(mob, System.currentTimeMillis()));
                if (Config.get().killEffects) {
                    sound(Config.get().hitSound, 1);
                }
            }
            return InteractionResult.PASS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(KillEffects::tick);
        WorldText.register(() -> {
            long now = System.currentTimeMillis();
            texts.removeIf(p -> now - p.at > 1000);
            List<WorldText.Text> out = new ArrayList<>();
            for (PlusOne p : texts) {
                out.add(new WorldText.Text("\u00a7a\u00a7l+1", p.x, p.y + (now - p.at) / 1000.0, p.z, 1.6F, true, 0xFFFFFFFF));
            }
            return out;
        });
    }

    private static void tick(Minecraft mc) {
        if (mc.level != world) {
            world = mc.level;
            hits.clear();
            dead.clear();
            texts.clear();
            Ragdolls.clear();
        }
        Config c = Config.get();
        if (mc.level == null || mc.player == null || !c.killEffects && !c.ragdolls) {
            hits.clear();
            return;
        }
        long now = System.currentTimeMillis();
        List<LivingEntity> died = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof LivingEntity mob && e != mc.player && !(e instanceof ArmorStand) && mob.isDeadOrDying() && dead.add(e.getId())) {
                died.add(mob);
            }
        }
        for (Hit h : hits.values()) {
            // some servers remove mobs at once, without a death
            if (h.mob.isRemoved() && now - h.at < 1000 && h.mob.distanceToSqr(mc.player) < 144 && dead.add(h.mob.getId())) {
                died.add(h.mob);
            }
        }
        for (LivingEntity mob : died) {
            Hit h = hits.get(mob.getId());
            boolean mine = h != null && now - h.at < 3000;
            if (c.ragdolls && mob.distanceToSqr(mc.player) < 48 * 48) {
                Ragdolls.start(mob);
            }
            if (c.killEffects && (mine || c.killAll && mob.distanceToSqr(mc.player) < 100)) {
                effects(mc.level, mob);
            }
        }
        hits.values().removeIf(h -> now - h.at > 3000);
        if (dead.size() > 2000) {
            dead.clear();
        }
    }

    private static void effects(ClientLevel level, LivingEntity mob) {
        Config c = Config.get();
        double x = mob.getX();
        double y = mob.getY();
        double z = mob.getZ();
        if (c.killLightning) {
            LightningBolt bolt = new LightningBolt(EntityTypes.LIGHTNING_BOLT, level);
            bolt.setId(nextId--);
            bolt.setVisualOnly(true);
            bolt.setPos(x, y, z);
            level.addEntity(bolt);
        }
        if (c.killConfetti) {
            for (int i = 0; i < 60; i++) {
                int rgb = Mth.hsvToRgb(random.nextFloat(), 0.8F, 1) & 0xFFFFFF;
                level.addParticle(new DustParticleOptions(rgb, 1.1F), x + random.nextGaussian() * 0.7,
                        y + mob.getBbHeight() * 0.6 + random.nextGaussian() * 0.6, z + random.nextGaussian() * 0.7, 0, 0, 0);
            }
        }
        if (c.killPlusOne) {
            texts.add(new PlusOne(x, y + mob.getBbHeight() + 0.3, z, System.currentTimeMillis()));
        }
        sound(c.killSound, 1);
    }

    /** Empty or a sound the game knows. */
    public static boolean isSound(String id) {
        Identifier i = Identifier.tryParse(id);
        return id.isEmpty() || i != null && BuiltInRegistries.SOUND_EVENT.containsKey(i);
    }

    public static void sound(String id, float pitch) {
        if (!id.isEmpty() && isSound(id)) {
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(Identifier.parse(id)), pitch));
        }
    }
}
