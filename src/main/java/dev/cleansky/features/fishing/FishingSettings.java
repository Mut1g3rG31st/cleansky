package dev.cleansky.features.fishing;

import dev.cleansky.Config;

/** Snapshot of the fishing settings for one tick (like the reference mod's FishingSettings). */
record FishingSettings(boolean trophy, int trophySeconds, double delaySeconds, int retrySeconds, String killMode,
                       int weaponSlot, int meleeCps, boolean aimLookDown, boolean leftClick, double reelKillDelaySeconds,
                       boolean ignoreSquids) {
    static FishingSettings current() {
        Config c = Config.get();
        return new FishingSettings(c.autoFishingSlugTrophy, c.autoFishingSlugPet ? 10 : 20,
                c.autoFishingDelayTenths / 10.0, Math.clamp(c.autoFishingRetrySeconds, 0, 120),
                c.autoFishingKillMode.trim().toLowerCase(java.util.Locale.ROOT), c.autoFishingWeaponSlot, c.autoFishingMeleeCps,
                c.autoFishingAimLookDown, c.autoFishingLeftClick, c.autoFishingReelKillDelayTenths / 10.0, c.autoFishingIgnoreSquids);
    }
}
