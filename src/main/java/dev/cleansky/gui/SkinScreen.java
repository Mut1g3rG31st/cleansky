package dev.cleansky.gui;

import dev.cleansky.Chat;
import dev.cleansky.Config;
import dev.cleansky.features.CustomSkin;
import dev.cleansky.features.camo.ModelSwap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Skin picker ({@code /cs skin}; user request, not in the original): one card with a turnable model per file in
 * {@code config/cleansky-skins}. Click the name bar to wear it, drop PNG files on the window to add them.
 */
public final class SkinScreen extends Screen {
    private static final int CARD_W = 84;
    private static final int CARD_H = 146;
    private static final int GAP = 8;
    private static boolean pending;
    private static ModelSwap.Target target = ModelSwap.Target.YOU;

    private List<String> skins = List.of();
    private int page;

    private SkinScreen() {
        super(Component.literal("Skins"));
    }

    public static void request() {
        pending = true;
    }

    public static void init0() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (pending) {
                pending = false;
                if (mc.player != null) {
                    mc.gui.setScreen(new SkinScreen());
                }
            }
        });
    }

    private int columns() {
        return Math.max(1, Math.min(6, (this.width - 40) / (CARD_W + GAP)));
    }

    private int perPage() {
        return columns() * Math.max(1, (this.height - 104) / (CARD_H + GAP));
    }

    private int left() {
        return (this.width - columns() * (CARD_W + GAP) + GAP) / 2;
    }

    private int cardX(int i) {
        return left() + i % columns() * (CARD_W + GAP);
    }

    private int cardY(int i) {
        return 42 + i / columns() * (CARD_H + GAP);
    }

    private int shown() {
        return Math.min(perPage(), skins.size() - page * perPage());
    }

    /** Mobs and pets have other shapes than players, a skin file wouldn't fit. */
    private static boolean onlyModels() {
        return target == ModelSwap.Target.MOBS || target == ModelSwap.Target.PET;
    }

    /** Your real skin without the replacement. */
    private static PlayerSkin real() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || p.connection.getPlayerInfo(p.getUUID()) == null) {
            return DefaultPlayerSkin.getDefaultSkin();
        }
        return CustomSkin.real(p.connection.getPlayerInfo(p.getUUID()));
    }

    @Override
    protected void init() {
        List<String> all = new ArrayList<>();
        all.add("");
        List<String> files = Config.skins();
        java.util.Set<String> textures = new java.util.HashSet<>();
        for (String s : files) {
            if (s.toLowerCase(java.util.Locale.ROOT).endsWith(".json")) {
                textures.add(Config.skinBase(s) + ".png");
            }
        }
        for (String s : files) {
            if (!textures.contains(s) && (CustomSkin.isModel(s) || !onlyModels()) && CustomSkin.usable(s)) {
                all.add(s);
            }
        }
        skins = all;
        page = Math.max(0, Math.min(page, (skins.size() - 1) / perPage()));
        for (int i = 0; i < shown(); i++) {
            String name = skins.get(page * perPage() + i);
            if (CustomSkin.isModel(name)) {
                continue; // drawn in extractRenderState
            }
            PlayerSkinWidget model = new PlayerSkinWidget(CARD_W - 16, CARD_H - 26, this.minecraft.getEntityModels(),
                    () -> name.isEmpty() ? real() : CustomSkin.with(name, real()));
            model.setX(cardX(i) + 8);
            model.setY(cardY(i) + 4);
            this.addRenderableWidget(model);
        }
        int top = this.height - 52;
        this.addRenderableWidget(new ThemedButton(this.width / 2 - 155, top, 150, 20, Component.literal("For: " + switch (target) {
            case YOU -> "You";
            case PARTY -> "Dungeon party";
            case PLAYERS -> "Other players";
            case MOBS -> "Mobs (" + Config.get().swapMobNames + ")";
            case PET -> "Your pet";
        }), b -> {
            target = ModelSwap.Target.values()[(target.ordinal() + 1) % ModelSwap.Target.values().length];
            page = 0;
            this.rebuildWidgets();
        }));
        this.addRenderableWidget(new ThemedButton(this.width / 2 + 5, top, 150, 20, Component.literal("Set arms (.glb)"), b -> {
            String file = ModelSwap.file(target);
            if (file.toLowerCase(java.util.Locale.ROOT).endsWith(".glb")) {
                this.minecraft.gui.setScreen(new ArmScreen(this, file));
            } else {
                Chat.info("\u00a7cChoose a .glb model first.");
            }
        }));
        String arms = Config.get().customSkinArms;
        int y = this.height - 28;
        int x = this.width / 2 - 207;
        this.addRenderableWidget(new ThemedButton(x, y, 100, 20, Component.literal("Arms: " + arms), b -> {
            Config.get().customSkinArms = arms.equals("auto") ? "slim" : arms.equals("slim") ? "wide" : "auto";
            Config.save();
            this.rebuildWidgets();
        }));
        this.addRenderableWidget(new ThemedButton(x + 105, y, 100, 20, Component.literal("Reload"), b -> {
            CustomSkin.reload();
            this.rebuildWidgets();
        }));
        this.addRenderableWidget(new ThemedButton(x + 315, y, 100, 20, Component.literal("Turn .glb: " + Config.get().customModelTurn + "\u00b0"), b -> {
            Config.get().customModelTurn = (Config.get().customModelTurn + 90) % 360;
            Config.save();
            CustomSkin.reload();
            this.rebuildWidgets();
        }));
        int pages = (skins.size() + perPage() - 1) / perPage();
        this.addRenderableWidget(new ThemedButton(x + 210, y, 100, 20, Component.literal("Page " + (page + 1) + "/" + pages), b -> {
            page = (page + 1) % pages;
            this.rebuildWidgets();
        }));
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        int added = 0;
        for (Path file : files) {
            String name = Config.addSkin(file);
            if (name != null) {
                added++;
            }
        }
        if (added < files.size()) {
            Chat.info("\u00a7cOnly .png and .geo.json (up to 8 MB) and .glb files (up to 256 MB) can be added.");
        }
        CustomSkin.reload();
        this.rebuildWidgets();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        for (int i = 0; i < shown(); i++) {
            int x = cardX(i);
            int y = cardY(i) + CARD_H - 20;
            if (event.x() >= x && event.x() < x + CARD_W && event.y() >= y && event.y() < y + 20) {
                ModelSwap.choose(target, skins.get(page * perPage() + i));
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        String chosen = ModelSwap.file(target);
        g.centeredText(this.font, "\u00a7lSkins \u00a7r\u00a77(only you see them)", this.width / 2, 12, 0xFFFFFFFF);
        g.centeredText(this.font, "\u00a77Drop .png skins or 3D models (.glb, .geo.json + .png) here, or put them in \u00a7fconfig/cleansky-skins", this.width / 2, 25, 0xFFFFFFFF);
        for (int i = 0; i < shown(); i++) {
            String name = skins.get(page * perPage() + i);
            boolean on = name.equals(chosen);
            int x = cardX(i);
            int y = cardY(i);
            int bar = y + CARD_H - 20;
            boolean hover = mx >= x && mx < x + CARD_W && my >= bar && my < bar + 20;
            g.fill(x, y, x + CARD_W, y + CARD_H, Theme.PANEL_BG);
            g.fill(x, bar, x + CARD_W, y + CARD_H, on ? 0xFF2E7D4F : hover ? 0xFF3A4458 : 0xFF262C38);
            g.outline(x, y, CARD_W, CARD_H, on ? 0xFF55FF8C : Theme.PANEL_BORDER);
            CustomSkin.Model model = CustomSkin.isModel(name) ? CustomSkin.model(name) : null;
            if (model != null) {
                // turns slowly; same size as the skins beside it
                g.skin(model.preview(), model.texture(), 0.97F * (CARD_H - 26) / 2.125F, -5F, (System.nanoTime() / 25_000_000L) % 360, -1.0625F,
                        x + 8, y + 4, x + CARD_W - 8, y + CARD_H - 22);
            }
            if (CustomSkin.loading(name)) {
                g.centeredText(this.font, "\u00a77Loading...", x + CARD_W / 2, y + 55, 0xFFFFFFFF);
            } else if (CustomSkin.isModel(name) && model == null) {
                g.centeredText(this.font, "\u00a7cCan't load", x + CARD_W / 2, y + 55, 0xFFFFFFFF);
            }
            String label = name.isEmpty() ? target == ModelSwap.Target.YOU ? "Real skin" : "Unchanged" : Config.skinBase(name);
            g.centeredText(this.font, this.font.plainSubstrByWidth(label, CARD_W - 6), x + CARD_W / 2, bar + 6, 0xFFFFFFFF);
        }
        super.extractRenderState(g, mx, my, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
