package dev.cleansky.features.carnival;

import dev.cleansky.util.ScoreboardUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/** Port of the reference mod's CarnivalRules (game detection from the sidebar, hotbar lookup, fish priority, timing). */
final class CarnivalRules {
    enum Play { NONE, FRUIT_DIG, FISHING, ZOMBIE_SHOOTOUT }

    // Skin texture property values of the three carnival fish heads (plain data compared as text, nothing is decoded).
    private static final String YELLOW_FISH_ID = "ewogICJ0aW1lc3RhbXAiIDogMTcyMDA1MjU4MjAwMSwKICAicHJvZmlsZUlkIiA6ICIzM2Y4ZGExMTU1MzQ0YWQ5OWQ0Y2Q2ZjNhYjFjMjNhYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJCXzFfUl9CIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzM2MGY0Zjk5Yzc4YWRkZGVhYjI3NmViZGY2YWI5YTBmY2ZmYWJkNDlmMGI1NDNlMTk4MWFjN2JkM2Q1NWIxOGEiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==";
    private static final String BLUE_FISH_ID = "ewogICJ0aW1lc3RhbXAiIDogMTcyMDA1MjU3ODI5OSwKICAicHJvZmlsZUlkIiA6ICI3MmY5MTdjNWQyNDU0OTk0YjlmYzQ1YjVhM2YyMjIzMCIsCiAgInByb2ZpbGVOYW1lIiA6ICJUaGF0X0d1eV9Jc19NZSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9hNjJlY2IxYzNmYWZiNzY2YjIzNDU5MWFkNTk1YmExOTZhNTc4Nzg3ODQ0ZDI3YWU2YTRjMTJiYzE5MDczMjk3IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=";
    private static final String RED_FISH_ID = "ewogICJ0aW1lc3RhbXAiIDogMTcyMDA1MjU3MzY4NywKICAicHJvZmlsZUlkIiA6ICI5NTQ1NGYzOTkwNGE0MDg0OTcxMTQ0Y2Q5MmRhY2MyYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJHcDA4MTAiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTJkNTk4MTdjOTI2NDE4NWU3NDM4NzQ2M2YyMjZiZWJmYmIxNTg0M2FhOTc2YWIxZmM5ODIxMTM2ZWVhMzliZiIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9";

    private CarnivalRules() {}

    static String clean(String value) {
        return value.replaceAll("(?i)§[0-9A-FK-OR]", "").replace("Â", "").trim();
    }

    static Play play() {
        StringBuilder sb = new StringBuilder();
        for (String line : ScoreboardUtil.getSidebarLines()) {
            sb.append(clean(line).toLowerCase(Locale.ROOT)).append(' ');
        }
        String text = sb.toString();
        if (text.contains("fruit dig")) {
            return Play.FRUIT_DIG;
        }
        if (text.contains("catch a fish")) {
            return Play.FISHING;
        }
        if (text.contains("zombie sh") || text.contains("zombie shootout")) {
            return Play.ZOMBIE_SHOOTOUT;
        }
        return Play.NONE;
    }

    static int hotbarSlotContaining(LocalPlayer p, String phrase) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = p.getInventory().getItem(slot);
            if (!stack.isEmpty() && clean(stack.getHoverName().getString()).toLowerCase(Locale.ROOT).contains(phrase)) {
                return slot;
            }
        }
        return -1;
    }

    /** 3 = yellow, 2 = blue, 1 = red, 0 = not a carnival fish. */
    static int fishPriority(String texture, String displayName) {
        String name = displayName.toLowerCase(Locale.ROOT);
        String t = texture.trim();
        if (t.contains(YELLOW_FISH_ID) || name.contains("yellow fish")) {
            return 3;
        }
        if (t.contains(BLUE_FISH_ID) || name.contains("blue fish")) {
            return 2;
        }
        if (t.contains(RED_FISH_ID) || name.contains("red fish")) {
            return 1;
        }
        return 0;
    }

    static boolean isHookBar(String displayName) {
        String bar = clean(displayName).replaceAll("\\s", "");
        return bar.length() >= 3 && bar.chars().allMatch(c -> c == '|');
    }

    static double predictionScale(int latencyMs, int smoothing) {
        return Math.clamp(latencyMs, 0, 500) / 100.0 * (1.0 + Math.clamp(smoothing, 0, 10) / 10.0);
    }

    /** Utils.vecToYawPitch: {yaw, pitch} from the eye to the target. */
    static float[] yawPitch(net.minecraft.world.phys.Vec3 target, net.minecraft.world.phys.Vec3 eye) {
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double flat = Math.max(Math.sqrt(dx * dx + dz * dz), 0.001);
        return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) Math.toDegrees(-Math.atan2(dy, flat))};
    }

    /** Camera speed for a smoothing setting 0..10 (the original maps smoothing to a longer response time). */
    static float speed(int smoothing) {
        return 600.0F - Math.clamp(smoothing, 0, 10) * 40.0F;
    }

    static boolean settled(net.minecraft.client.player.LocalPlayer p, float yaw, float pitch, float tolerance) {
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(p.getYRot() - yaw)) < tolerance && Math.abs(p.getXRot() - pitch) < tolerance;
    }

    static long zombieShotCooldownTicks(int latencyMs) {
        int v = Math.clamp(latencyMs, 0, 500);
        return Math.clamp((v + 49) / 50, 2, 6);
    }
}
