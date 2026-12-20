package dev.cleansky.features;

import dev.cleansky.Config;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.Set;

/**
 * Particle Filter (user request, <b>not in the original</b>): turns off all particles or chosen groups
 * (explosions, crits, damage/hearts, smoke, portal, fireworks, water, block break) plus your own particle ids.
 * Purely visual, client only: {@code mixin/ParticleEngineMixin} just doesn't create the particle.
 */
public final class ParticleFilter {
    private static final Set<String> EXPLOSION = Set.of("explosion", "explosion_emitter", "gust", "gust_emitter_large",
            "gust_emitter_small", "flash");
    private static final Set<String> CRIT = Set.of("crit", "enchanted_hit", "sweep_attack");
    private static final Set<String> DAMAGE = Set.of("damage_indicator", "heart", "angry_villager");
    private static final Set<String> SMOKE = Set.of("smoke", "large_smoke", "white_smoke", "campfire_cosy_smoke",
            "campfire_signal_smoke", "poof", "cloud");
    private static final Set<String> PORTAL = Set.of("portal", "reverse_portal", "witch", "enchant");
    private static final Set<String> FIREWORK = Set.of("firework");
    private static final Set<String> WATER = Set.of("splash", "bubble", "bubble_pop", "bubble_column_up", "fishing",
            "rain", "dripping_water", "falling_water", "underwater");

    private ParticleFilter() {}

    /** False = don't create this particle. */
    public static boolean allow(ParticleOptions options) {
        Config cfg = Config.get();
        if (cfg.particlesDisableAll) {
            return false;
        }
        Identifier id = BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
        if (id == null) {
            return true;
        }
        String path = id.getPath();
        if ((cfg.particlesExplosion && EXPLOSION.contains(path)) || (cfg.particlesCrit && CRIT.contains(path))
                || (cfg.particlesDamage && DAMAGE.contains(path)) || (cfg.particlesSmoke && SMOKE.contains(path))
                || (cfg.particlesPortal && PORTAL.contains(path)) || (cfg.particlesFirework && FIREWORK.contains(path))
                || (cfg.particlesWater && WATER.contains(path)) || (cfg.particlesBlockBreak && path.equals("block"))) {
            return false;
        }
        String own = cfg.particlesCustom;
        if (own != null && !own.isBlank()) {
            for (String p : own.split(",")) {
                String t = p.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "");
                if (!t.isEmpty() && t.equals(path)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** For particles added directly (block breaking/cracking). */
    public static boolean allow(Particle particle) {
        Config cfg = Config.get();
        return !(cfg.particlesDisableAll || (cfg.particlesBlockBreak && particle instanceof TerrainParticle));
    }
}
