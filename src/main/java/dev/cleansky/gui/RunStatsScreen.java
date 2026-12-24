package dev.cleansky.gui;

import dev.cleansky.features.RunStats;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Table of {@link RunStats} per floor ({@code /cs runs}; user request, not in the original). Click a floor for its average splits. */
public final class RunStatsScreen extends Screen {
    private static final String[] RANGES = {"Session", "Today", "7 days", "All"};
    private static final String[] HEAD = {"Floor", "Runs", "Average", "Best", "Score", "Secrets", "Deaths", "Profit", "Profit/h"};
    private static final int ROW = 14;
    private static boolean pending;
    private static int range = 3;

    private Map<String, List<RunStats.Run>> floors = Map.of();
    private String chosen;

    private RunStatsScreen() {
        super(Component.literal("Run statistics"));
    }

    public static void request() {
        pending = true;
    }

    public static void init0() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (pending) {
                pending = false;
                mc.gui.setScreen(new RunStatsScreen());
            }
        });
    }

    @Override
    protected void init() {
        long since = switch (range) {
            case 1 -> java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
            case 2 -> System.currentTimeMillis() - 7 * 86_400_000L;
            default -> 0;
        };
        Map<String, List<RunStats.Run>> map = new TreeMap<>();
        for (RunStats.Run r : range == 0 ? RunStats.session() : RunStats.runs()) {
            if (r.at >= since) {
                map.computeIfAbsent(r.floor, k -> new ArrayList<>()).add(r);
            }
        }
        floors = map;
        if (chosen == null || !map.containsKey(chosen)) {
            chosen = map.isEmpty() ? null : map.keySet().iterator().next();
        }
        this.addRenderableWidget(new ThemedButton(this.width / 2 - 105, this.height - 28, 100, 20, Component.literal("Show: " + RANGES[range]), b -> {
            range = (range + 1) % RANGES.length;
            this.rebuildWidgets();
        }));
        this.addRenderableWidget(new ThemedButton(this.width / 2 + 5, this.height - 28, 100, 20, Component.literal("Done"), b -> this.onClose()));
    }

    private int left() {
        return this.width / 2 - 215;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        int i = (int) Math.floor((event.y() - 48) / ROW);
        if (event.x() >= left() && event.x() < left() + 430 && i >= 0 && i < floors.size()) {
            chosen = new ArrayList<>(floors.keySet()).get(i);
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        int x = left();
        g.fill(x - 6, 6, x + 436, this.height - 34, Theme.PANEL_BG);
        g.outline(x - 6, 6, 442, this.height - 40, Theme.PANEL_BORDER);
        g.centeredText(this.font, "\u00a7lRun statistics", this.width / 2, 14, 0xFFFFFFFF);
        cells(g, x, 34, HEAD, "\u00a77");
        int y = 48;
        for (var e : floors.entrySet()) {
            List<RunStats.Run> l = e.getValue();
            if (e.getKey().equals(chosen)) {
                g.fill(x - 2, y, x + 432, y + ROW, 0xFF2A4038);
            }
            double profit = l.stream().mapToDouble(r -> r.profit).sum();
            cells(g, x, y + 3, new String[] {e.getKey(), "" + l.size(), RunStats.time(l.stream().mapToLong(r -> r.ms).sum() / l.size()),
                    RunStats.time(l.stream().mapToLong(r -> r.ms).min().orElse(0)), "" + Math.round(l.stream().mapToInt(r -> r.score).average().orElse(0)),
                    RunStats.one(l.stream().mapToInt(r -> r.secrets).average().orElse(0)),
                    RunStats.one(l.stream().mapToInt(r -> r.deaths).average().orElse(0)), RunStats.coins(profit),
                    RunStats.coins(RunStats.perHour(l, profit))}, "\u00a7f");
            y += ROW;
        }
        if (floors.isEmpty()) {
            g.centeredText(this.font, "\u00a77No runs yet. Finished dungeon and Kuudra runs show up here.", this.width / 2, 70, 0xFFFFFFFF);
        } else {
            y += 10;
            g.text(this.font, "\u00a76" + chosen + " \u00a77average splits", x, y, 0xFFFFFFFF);
            Map<String, long[]> sums = new LinkedHashMap<>();
            for (RunStats.Run r : floors.get(chosen)) {
                r.splits.forEach((name, ms) -> {
                    long[] s = sums.computeIfAbsent(name, k -> new long[2]);
                    s[0] += ms;
                    s[1]++;
                });
            }
            int i = 0;
            for (var e : sums.entrySet()) {
                int line = y + 13 + i / 3 * 11;
                if (line < this.height - 48) {
                    g.text(this.font, "\u00a77" + e.getKey() + ": \u00a7f" + RunStats.time(e.getValue()[0] / e.getValue()[1]), x + i % 3 * 145, line, 0xFFFFFFFF);
                }
                i++;
            }
        }
        super.extractRenderState(g, mx, my, delta);
    }

    private void cells(GuiGraphicsExtractor g, int x, int y, String[] text, String style) {
        for (int i = 0; i < text.length; i++) {
            g.text(this.font, style + text[i], x + i * 48, y, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
