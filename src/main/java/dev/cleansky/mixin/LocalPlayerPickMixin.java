package dev.cleansky.mixin;

import dev.cleansky.features.slayers.SlayerFocus;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Predicate;

/**
 * "Only boss hittable during boss" (user request, not in the original): narrows the filter of the client's
 * own crosshair ray so it passes through other mobs while a slayer boss is focused ({@link SlayerFocus}).
 * Covers both 26.2 entity picks in LocalPlayer: the normal one ({@code pick} → ProjectileUtil) and the one
 * for items with an attack range ({@code raycastHitResult} → AttackRange). Reads nothing, sends nothing,
 * clicks nothing: it only changes what your own click would land on. Also passes through a hidden Tia ({@code TiaHider}).
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerPickMixin {

    @ModifyArg(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;"),
            index = 4)
    private static Predicate<Entity> cleanSky$skipForSlayerFocus(Predicate<Entity> original) {
        return original.and(e -> !SlayerFocus.passThrough(e) && !dev.cleansky.features.TiaHider.shouldHide(e));
    }

    @ModifyArg(method = "raycastHitResult",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/component/AttackRange;getClosesetHit(Lnet/minecraft/world/entity/Entity;FLjava/util/function/Predicate;)Lnet/minecraft/world/phys/HitResult;"),
            index = 2)
    private Predicate<Entity> cleanSky$skipForSlayerFocusRange(Predicate<Entity> original) {
        return original.and(e -> !SlayerFocus.passThrough(e) && !dev.cleansky.features.TiaHider.shouldHide(e));
    }
}
