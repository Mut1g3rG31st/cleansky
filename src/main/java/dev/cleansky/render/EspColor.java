package dev.cleansky.render;

/** Parses "#RRGGBB" config colors like the reference mod's RenderUtils.parseColor (white if invalid). */
public final class EspColor {
    private EspColor() {}

    public static int rgb(String hex) {
        try {
            String s = hex.trim();
            return Integer.parseInt(s.startsWith("#") ? s.substring(1) : s, 16) & 0xFFFFFF;
        } catch (RuntimeException e) {
            return 0xFFFFFF;
        }
    }

    public static boolean valid(String hex) {
        return hex.trim().matches("#?[0-9A-Fa-f]{6}");
    }
}
