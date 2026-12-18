package dev.cleansky.features.dungeons.simonsays;

import java.util.ArrayList;
import java.util.List;

/** Sequence tracking for Simon Says, 1:1 port of the reference mod's SimonSaysState. */
final class SimonSaysState {
    record Button(int y, int z) {}

    static final long SKIP_DELAY_MS = 130L;

    final List<Button> sequence = new ArrayList<>();
    int progress;
    boolean running;
    boolean skipUsed;
    int skipClicksRemaining;
    private boolean trimmedFirst;
    private Long lastManualStart;
    private long lastClick;
    private long skipDue;

    void worldChanged() {
        stop();
        skipUsed = false;
        lastManualStart = null;
    }

    void stop() {
        running = false;
        skipClicksRemaining = 0;
        clearSequence();
    }

    private void clearSequence() {
        sequence.clear();
        progress = 0;
        trimmedFirst = false;
    }

    boolean startUsed(long now, boolean automatic, boolean autoEnabled, boolean skipEnabled) {
        if (skipClicksRemaining > 0) {
            if (skipClicksRemaining == 2) {
                clearSequence();
            }
            skipClicksRemaining--;
            lastClick = now;
            skipDue = now + SKIP_DELAY_MS;
            return true;
        }
        if (automatic) {
            return false;
        }
        if (lastManualStart != null && now - lastManualStart < 500L) {
            return false;
        }
        stop();
        running = true;
        lastManualStart = now;
        lastClick = now;
        if (autoEnabled && skipEnabled && !skipUsed) {
            skipUsed = true;
            skipClicksRemaining = 2;
            skipDue = now + SKIP_DELAY_MS;
        }
        return true;
    }

    void lamp(Button button) {
        if (!running || button.y() < 120 || button.y() >= 124 || button.z() < 92 || button.z() >= 96) {
            return;
        }
        if (!sequence.isEmpty() && sequence.get(0).equals(button)) {
            progress = 0;
        }
        if (!trimmedFirst && sequence.size() == 2 && sequence.get(0).equals(button)) {
            trimmedFirst = true;
            sequence.remove(0);
        }
        if (!sequence.contains(button)) {
            progress = 0;
            sequence.add(button);
        }
    }

    void powered(Button button) {
        if (running) {
            int index = sequence.indexOf(button);
            if (index >= 0) {
                progress = index + 1;
            }
        }
    }

    void inputReady() {
        if (running && skipClicksRemaining <= 0) {
            if (!trimmedFirst && sequence.size() == 3) {
                sequence.remove(0);
            }
            trimmedFirst = true;
        }
    }

    Button nextButton() {
        return running && skipClicksRemaining == 0 && progress < sequence.size() ? sequence.get(progress) : null;
    }

    void deviceUsed(Button button, long now) {
        if (button.equals(nextButton())) {
            progress++;
            lastClick = now;
        }
    }

    boolean skipReady(long now) {
        return running && skipClicksRemaining > 0 && now >= skipDue;
    }

    boolean clickReady(long now, int delay) {
        return now - lastClick >= Math.clamp(delay, 120, 240);
    }

    void cancelSkip() {
        skipClicksRemaining = 0;
    }
}
