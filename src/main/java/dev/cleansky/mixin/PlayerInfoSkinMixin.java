package dev.cleansky.mixin;

import com.mojang.authlib.GameProfile;
import dev.cleansky.features.CustomSkin;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Purely visual (user request, not in the original): hands out the chosen skin file for your own player
 * ({@link CustomSkin}). Only compares the player id; changes nothing on the account and sends nothing.
 */
@Mixin(PlayerInfo.class)
public abstract class PlayerInfoSkinMixin {
    @Shadow
    public abstract GameProfile getProfile();

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void cleanSky$customSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin real = cir.getReturnValue();
        PlayerSkin skin = CustomSkin.replace(getProfile().id(), real);
        if (skin != real) {
            cir.setReturnValue(skin);
        }
    }
}
