package dev.cleansky.gui;

/** Single place for every color used in the CleanSky GUI. Change a value here, it changes everywhere. */
public final class Theme {
    private Theme() {}

    public static final int ACCENT = 0xFF57C94B;      // CleanSky green
    public static final int TEXT = 0xFFECECEC;
    public static final int TEXT_DISABLED = 0xFF8A8A8A;
    public static final int TEXT_MUTED = 0xFFA0A8A0;

    public static final int PANEL_BG = 0xE0171B17;
    public static final int PANEL_BORDER = ACCENT;
    public static final int SIDEBAR_BG = 0x40000000;

    public static final int TOGGLE_ON = 0xFF3C8A33;
    public static final int TOGGLE_OFF = 0xFF7A3030;

    private static final int BTN_FILL = 0xB02A302A;
    private static final int BTN_FILL_HOVER = 0xC03A423A;
    private static final int BTN_FILL_DISABLED = 0x702A2A2A;
    private static final int BTN_FILL_SELECTED = 0xC02C4028;

    private static final int BTN_BORDER = 0x40FFFFFF;
    private static final int BTN_BORDER_HOVER = ACCENT;
    private static final int BTN_BORDER_DISABLED = 0x30FFFFFF;

    public static int buttonFill(boolean active, boolean hovered, Boolean toggledOn) {
        if (!active) {
            return BTN_FILL_DISABLED;
        }
        if (toggledOn != null && toggledOn) {
            return hovered ? lighten(BTN_FILL_SELECTED) : BTN_FILL_SELECTED;
        }
        return hovered ? BTN_FILL_HOVER : BTN_FILL;
    }

    public static int buttonBorder(boolean active, boolean hovered, Boolean toggledOn) {
        if (!active) {
            return BTN_BORDER_DISABLED;
        }
        if (hovered || (toggledOn != null && toggledOn)) {
            return BTN_BORDER_HOVER;
        }
        return BTN_BORDER;
    }

    private static int lighten(int argb) {
        int a = (argb >> 24) & 0xFF;
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 18);
        int g = Math.min(255, ((argb >> 8) & 0xFF) + 18);
        int b = Math.min(255, (argb & 0xFF) + 18);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
