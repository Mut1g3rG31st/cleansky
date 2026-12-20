package dev.cleansky.gui;

import dev.cleansky.Config;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

/**
 * Movable HUDs (the original has a positioning screen, MovableOverlayScreen; this is our own, simpler
 * version). Every CleanSky HUD registers here instead of directly with Fabric. Normal HUDs are drawn shifted
 * by an offset that the {@link HudEditorScreen} changes by dragging ("dx,dy" in {@code Config.hudOffsets});
 * HUDs that already have X/Y settings (Dungeon Map, Slayer overlays) get those settings moved instead.
 *
 * The editor needs to know where a HUD normally is: {@link Rect} returns its usual position and an
 * approximate size {x, y, w, h} for the current GUI size.
 *
 * <p>Size (user request, not in the original): the mouse wheel over a box in the editor scales that HUD
 * (30–300 %, {@code Config.hudScales}); it's drawn scaled around the top-left corner of its box.
 */
public final class MovableHud {
    @FunctionalInterface
    public interface Rect {
        int[] get(int guiWidth, int guiHeight);
    }

    /** Moves a HUD that keeps its own X/Y settings. */
    @FunctionalInterface
    public interface Mover {
        void move(int dx, int dy);
    }

    public record Entry(String id, String name, Rect rect, Mover mover) {
        public boolean usesOffset() {
            return mover == null;
        }

        /** Current box including the offset and scale. */
        public int[] box(int gw, int gh) {
            int[] r = rect.get(gw, gh).clone();
            if (usesOffset()) {
                int[] o = offset(id);
                r[0] += o[0];
                r[1] += o[1];
            }
            float s = scale(id);
            r[2] = Math.round(r[2] * s);
            r[3] = Math.round(r[3] * s);
            return r;
        }
    }

    private static final List<Entry> ENTRIES = new ArrayList<>();

    private MovableHud() {}

    /** Registers a HUD that is drawn with an offset. */
    public static void register(String id, String name, Rect rect, HudElement element) {
        ENTRIES.add(new Entry(id, name, rect, null));
        HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("cleansky", id), (ctx, delta) -> {
            int[] o = offset(id);
            float s = scale(id);
            if (o[0] == 0 && o[1] == 0 && s == 1f) {
                element.extractRenderState(ctx, delta);
                return;
            }
            ctx.pose().pushMatrix();
            ctx.pose().translate(o[0], o[1]);
            if (s != 1f) {
                int[] r = rect.get(ctx.guiWidth(), ctx.guiHeight());
                ctx.pose().translate(r[0], r[1]);
                ctx.pose().scale(s, s);
                ctx.pose().translate(-r[0], -r[1]);
            }
            try {
                element.extractRenderState(ctx, delta);
            } finally {
                ctx.pose().popMatrix();
            }
        });
    }

    /** Registers a HUD that positions itself from its own X/Y settings; dragging moves those. */
    public static void register(String id, String name, Rect rect, Mover mover, HudElement element) {
        ENTRIES.add(new Entry(id, name, rect, mover));
        HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("cleansky", id), (ctx, delta) -> {
            float s = scale(id);
            if (s == 1f) {
                element.extractRenderState(ctx, delta);
                return;
            }
            int[] r = rect.get(ctx.guiWidth(), ctx.guiHeight());
            ctx.pose().pushMatrix();
            ctx.pose().translate(r[0], r[1]);
            ctx.pose().scale(s, s);
            ctx.pose().translate(-r[0], -r[1]);
            try {
                element.extractRenderState(ctx, delta);
            } finally {
                ctx.pose().popMatrix();
            }
        });
    }

    /** HUD size factor (1 = 100 %). */
    public static float scale(String id) {
        Integer p = Config.get().hudScales == null ? null : Config.get().hudScales.get(id);
        return p == null ? 1f : Math.max(30, Math.min(300, p)) / 100f;
    }

    static void rescale(Entry e, int stepPercent) {
        Config cfg = Config.get();
        if (cfg.hudScales == null) {
            cfg.hudScales = new HashMap<>();
        }
        int next = Math.max(30, Math.min(300, Math.round(scale(e.id()) * 100) + stepPercent));
        if (next == 100) {
            cfg.hudScales.remove(e.id());
        } else {
            cfg.hudScales.put(e.id(), next);
        }
    }

    public static List<Entry> entries() {
        return Collections.unmodifiableList(ENTRIES);
    }

    static int[] offset(String id) {
        String v = offsets().get(id);
        if (v == null) {
            return new int[] {0, 0};
        }
        try {
            String[] p = v.split(",");
            return new int[] {Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim())};
        } catch (RuntimeException e) {
            return new int[] {0, 0};
        }
    }

    static void move(Entry e, int dx, int dy) {
        if (dx == 0 && dy == 0) {
            return;
        }
        if (e.usesOffset()) {
            int[] o = offset(e.id());
            offsets().put(e.id(), (o[0] + dx) + "," + (o[1] + dy));
        } else {
            e.mover().move(dx, dy);
        }
    }

    /** Back to the default position (only for offset HUDs; X/Y HUDs keep their settings). */
    static void reset(Entry e) {
        if (Config.get().hudScales != null) {
            Config.get().hudScales.remove(e.id());
        }
        if (e.usesOffset()) {
            offsets().remove(e.id());
        }
    }

    private static java.util.Map<String, String> offsets() {
        Config cfg = Config.get();
        if (cfg.hudOffsets == null) {
            cfg.hudOffsets = new HashMap<>();
        }
        return cfg.hudOffsets;
    }
}
