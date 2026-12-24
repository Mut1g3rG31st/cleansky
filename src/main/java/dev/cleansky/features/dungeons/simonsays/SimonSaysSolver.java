package dev.cleansky.features.dungeons.simonsays;

import java.util.ArrayList;
import java.util.List;

/**
 * Order of the Simon Says buttons for the highlight, also right when the first round is skipped by clicking the
 * start button several times. <b>Not in the original</b> (its SimonSaysState only understands the skip it clicks
 * itself, and drops start clicks less than 500 ms apart): the rules follow Odin's SimonSays (BSD-3-Clause, see
 * THIRD_PARTY_DATA.md). In the first phase two shown lamps are played in reverse and of three the middle one is
 * left out, because the server only keeps the last start.
 *
 * <p>Fed only with block changes and ticks; no Minecraft classes, so it can be tested on its own.
 */
final class SimonSaysSolver {
    /** How long an own click counts before the server has to confirm it. */
    static final long PREDICTION_MS = 600L;
    private static final int GRID = 16;

    final List<SimonSaysState.Button> order = new ArrayList<>();
    private int confirmed;
    private int predicted;
    private long predictedAt;
    private boolean firstPhase = true;
    private long lastLampTick;

    void worldChanged(long tick) {
        clear(tick);
        firstPhase = true;
    }

    private void clear(long tick) {
        order.clear();
        confirmed = 0;
        predicted = 0;
        lastLampTick = tick;
    }

    void stop() {
        clear(lastLampTick);
    }

    /** The start button went down: the device starts over. */
    void started(long tick) {
        clear(tick);
        firstPhase = true;
    }

    /** A lamp went out again (sea lantern back to obsidian). */
    void lampShown(SimonSaysState.Button b, long tick) {
        if (order.contains(b)) {
            return;
        }
        order.add(b);
        lastLampTick = tick;
        if (firstPhase && order.size() == 2) {
            order.add(order.remove(0));
        } else if (firstPhase && order.size() == 3) {
            order.remove(1);
        }
    }

    /** The buttons were taken away: a new round is shown. */
    void buttonsGone(long tick) {
        clear(tick);
    }

    /** The server pressed this button. */
    void pressed(SimonSaysState.Button b, long tick) {
        confirmed = order.indexOf(b) + 1;
        if (confirmed >= order.size()) {
            clear(tick);
            firstPhase = false;
        }
    }

    /** Your own click on a button, shown at once instead of after the server's answer. */
    void clicked(SimonSaysState.Button b, long nowMs) {
        int next = progress(nowMs);
        if (next < order.size() && order.get(next).equals(b)) {
            predicted = next + 1;
            predictedAt = nowMs;
        }
    }

    void tick(int buttonsThere, long tick) {
        if (firstPhase && tick - lastLampTick > 11 && buttonsThere > GRID / 2) {
            firstPhase = false;
        }
    }

    /** Index of the next button to press. */
    int progress(long nowMs) {
        return predicted > confirmed && nowMs - predictedAt < PREDICTION_MS ? predicted : confirmed;
    }
}
