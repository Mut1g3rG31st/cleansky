package dev.cleansky.features.fishing;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * 1:1 port of the reference mod's FishingCycle state machine: cast delay, waiting for the hook, waiting
 * for the bite ("!!!" marker), reeling, sea-creature detection, combat, returning to the spot, random
 * rest breaks and the post-teleport camera check. Times are in nanoseconds like the original.
 */
final class FishingCycle {
    enum Phase { OFF, CAST_DELAY, WAIT_HOOK, WAIT_BITE, REEL, DETECT, COMBAT, RETURN, REST, LOOK_LEFT, LOOK_RIGHT, LOOK_BACK }

    enum Delivery { DONE, FAILED, SKIPPED, WAIT }

    enum Progress { WAIT, DONE, FAILED }

    record Frame(Integer hookId, Integer biteMarker, Set<Integer> markerIds) {}

    interface Port {
        Delivery use(boolean reel, boolean caught);

        boolean aimCast(boolean adjusted);

        default boolean readyToCast() {
            return true;
        }

        void subtleLook(long now);

        boolean hasTargets();

        Progress fight(long now);

        Progress restore(long now);

        boolean scanLook(int step);

        void release();

        void stop(String reason);
    }

    static final long SECOND = 1_000_000_000L;

    private final Random random = new Random();
    Phase phase = Phase.OFF;
    private int retries;
    private boolean adjusted;
    private long due;
    private long phaseAt;
    private long hookAt;
    private long nextRest;
    private Long pauseAt;
    private boolean caught;
    private Integer hookId;
    private Integer reeledHook;
    private long reelDeliveredAt;
    private final Set<Integer> blockedMarkers = new HashSet<>();
    private boolean afterReel;
    private boolean defending;

    // ---- FishingTiming ----

    static boolean killReady(Long reeledAt, long now, double seconds) {
        if (reeledAt == null) {
            return true;
        }
        long delay = (long) (Math.clamp(seconds, 0.0, 2.0) * SECOND);
        return now >= reeledAt && now - reeledAt >= delay;
    }

    static long minimumBiteAge(FishingSettings s) {
        return s.trophy() ? ((long) s.trophySeconds() * 1000L - 200) * 1_000_000L : 300_000_000L;
    }

    long castDelay(double seconds) {
        double it = Math.clamp(seconds, 0.1, 5.0);
        int ticks = (int) Math.round(it * 10);
        long jitter = random.nextBoolean() ? 1 + random.nextInt(25) : -(1 + random.nextInt(25));
        return ((long) ticks * 100L + jitter) * 1_000_000L;
    }

    long abilityDelay(boolean witherImpact) {
        return ((witherImpact ? 375L : 500L) + 1 + random.nextInt(35)) * 1_000_000L;
    }

    private long restInterval() {
        return (240_000L + (long) (random.nextDouble() * 480_001L)) * 1_000_000L;
    }

    private long restDuration() {
        return (4_000L + (long) (random.nextDouble() * 10_001L)) * 1_000_000L;
    }

    // ---- state ----

    Long biteAge(long now) {
        if (hookId != null && (phase == Phase.WAIT_BITE || phase == Phase.REEL)) {
            return Math.max(now - hookAt, 0L);
        }
        return null;
    }

    boolean canAcceptCatch() {
        return phase == Phase.CAST_DELAY || phase == Phase.WAIT_BITE || phase == Phase.RETURN || phase == Phase.REST;
    }

    boolean canDefend() {
        return phase == Phase.RETURN || phase == Phase.CAST_DELAY || phase == Phase.WAIT_HOOK || phase == Phase.WAIT_BITE
                || phase == Phase.REST;
    }

    boolean defend(long now, boolean hookPresent, boolean trophy, boolean reelFirst) {
        if (canDefend() && pauseAt == null) {
            caught = false;
            defending = reelFirst && hookPresent && !trophy;
            afterReel = true;
            enter(defending ? Phase.REEL : Phase.COMBAT, now);
            return true;
        }
        return false;
    }

    private boolean reelAllowed(FishingSettings s, long now) {
        return !s.trophy() || (phase == Phase.REEL && caught && now - hookAt >= minimumBiteAge(s));
    }

    private void enter(Phase next, long now) {
        phase = next;
        phaseAt = now;
    }

    void start(long now, FishingSettings s) {
        retries = 0;
        adjusted = false;
        caught = false;
        afterReel = false;
        defending = false;
        pauseAt = null;
        hookId = null;
        reeledHook = null;
        blockedMarkers.clear();
        nextRest = now + restInterval();
        due = now + castDelay(s.delaySeconds());
        enter(Phase.CAST_DELAY, now);
    }

    void stop() {
        phase = Phase.OFF;
        reeledHook = null;
        blockedMarkers.clear();
        pauseAt = null;
        defending = false;
    }

    void pause(long now) {
        if (phase != Phase.OFF && pauseAt == null) {
            pauseAt = now;
        }
    }

    void resume(long now) {
        if (pauseAt != null) {
            long delta = Math.max(now - pauseAt, 0L);
            due += delta;
            phaseAt += delta;
            hookAt += delta;
            nextRest += delta;
            reelDeliveredAt += delta;
            pauseAt = null;
        }
    }

    void teleport(long now, boolean combat) {
        if (phase != Phase.OFF && !combat) {
            caught = false;
            afterReel = false;
            defending = false;
            hookId = null;
            blockedMarkers.clear();
            enter(Phase.LOOK_LEFT, now);
        }
    }

    private void fail(Port port, String reason) {
        stop();
        port.release();
        port.stop(reason);
    }

    private void retry(long now, FishingSettings s, Port port, boolean hookPresent) {
        if (!s.trophy() && s.retrySeconds() == 0) {
            fail(port, "Cast could not be confirmed; automatic retries are off.");
        } else if (adjusted) {
            fail(port, "Five retries and the adjusted cast failed. Fishing stopped.");
        } else {
            retries++;
            if (retries >= 5) {
                adjusted = true;
            }
            caught = false;
            if (hookPresent) {
                enter(Phase.REEL, now);
            } else {
                afterReel = false;
                enter(Phase.RETURN, now);
            }
        }
    }

    private void restoreAndSchedule(long now, FishingSettings s, Port port) {
        switch (port.restore(now)) {
            case DONE -> {
                if (afterReel && now >= nextRest) {
                    port.release();
                    due = now + restDuration();
                    enter(Phase.REST, now);
                } else {
                    due = now + castDelay(s.delaySeconds());
                    enter(Phase.CAST_DELAY, now);
                }
                afterReel = false;
            }
            case FAILED -> fail(port, "Couldn't return to the fishing spot! Stopping :(");
            case WAIT -> { }
        }
    }

    void tick(Frame frame, FishingSettings s, long now, Port port) {
        if (phase == Phase.OFF || pauseAt != null) {
            return;
        }
        if (reeledHook != null) {
            if (!reeledHook.equals(frame.hookId())) {
                reeledHook = null;
            } else if (phase == Phase.CAST_DELAY || phase == Phase.WAIT_HOOK || phase == Phase.REEL) {
                port.release();
                if (now - reelDeliveredAt >= 4 * SECOND) {
                    fail(port, "The fishing reel was not acknowledged.");
                }
                return;
            }
        }
        blockedMarkers.retainAll(frame.markerIds());
        switch (phase) {
            case LOOK_LEFT, LOOK_RIGHT, LOOK_BACK -> {
                port.release();
                int step = phase == Phase.LOOK_LEFT ? -1 : phase == Phase.LOOK_RIGHT ? 1 : 0;
                if (port.scanLook(step) && now - phaseAt >= 450_000_000L) {
                    boolean trophyHook = phase == Phase.LOOK_BACK && frame.hookId() != null && s.trophy();
                    if (trophyHook) {
                        hookId = frame.hookId();
                        hookAt = now;
                        blockedMarkers.addAll(frame.markerIds());
                    }
                    Phase next = switch (phase) {
                        case LOOK_LEFT -> Phase.LOOK_RIGHT;
                        case LOOK_RIGHT -> Phase.LOOK_BACK;
                        default -> trophyHook ? Phase.WAIT_BITE : (frame.hookId() != null ? Phase.REEL : Phase.CAST_DELAY);
                    };
                    enter(next, now);
                    due = now + castDelay(s.delaySeconds());
                } else if (now - phaseAt >= 5 * SECOND) {
                    fail(port, "Could not finish the post-teleport camera check.");
                    return;
                }
            }
            case OFF -> { }
            case CAST_DELAY -> {
                if (!port.readyToCast()) {
                    port.release();
                    enter(Phase.RETURN, now);
                    restoreAndSchedule(now, s, port);
                    return;
                }
                if (frame.hookId() != null) {
                    hookId = frame.hookId();
                    hookAt = now;
                    enter(Phase.WAIT_BITE, now);
                    return;
                }
                if (!port.aimCast(adjusted) || now < due) {
                    return;
                }
                switch (port.use(false, false)) {
                    case DONE -> {
                        blockedMarkers.addAll(frame.markerIds());
                        enter(Phase.WAIT_HOOK, now);
                    }
                    case FAILED -> {
                        fail(port, "The fishing cast was rejected.");
                        return;
                    }
                    default -> { }
                }
            }
            case WAIT_HOOK -> {
                if (frame.hookId() != null) {
                    hookId = frame.hookId();
                    hookAt = now;
                    enter(Phase.WAIT_BITE, now);
                } else if (now - phaseAt >= 2 * SECOND) {
                    retry(now, s, port, false);
                }
            }
            case WAIT_BITE -> {
                port.subtleLook(now);
                if (s.trophy() && frame.hookId() != null && !frame.hookId().equals(hookId)) {
                    // the original re-adopts a new hook in trophy mode
                    hookId = frame.hookId();
                    hookAt = now;
                    blockedMarkers.addAll(frame.markerIds());
                    return;
                }
                if (frame.hookId() != null && frame.hookId().equals(hookId)) {
                    Integer marker = frame.biteMarker();
                    if (marker != null && !blockedMarkers.contains(marker)) {
                        if (now - hookAt >= minimumBiteAge(s)) {
                            blockedMarkers.add(marker);
                            caught = true;
                            enter(Phase.REEL, now);
                        } else if (s.trophy()) {
                            blockedMarkers.add(marker);
                        }
                    } else if (!s.trophy() && s.retrySeconds() > 0 && now - hookAt >= (long) s.retrySeconds() * SECOND) {
                        retry(now, s, port, true);
                    }
                } else {
                    retry(now, s, port, frame.hookId() != null);
                    return;
                }
            }
            case REEL -> {
                if (frame.hookId() != null && !reelAllowed(s, now)) {
                    if (!frame.hookId().equals(hookId)) {
                        hookAt = now;
                    }
                    hookId = frame.hookId();
                    caught = false;
                    defending = false;
                    blockedMarkers.addAll(frame.markerIds());
                    enter(Phase.WAIT_BITE, now);
                    return;
                }
                switch (port.use(true, caught)) {
                    case DONE -> {
                        reeledHook = frame.hookId() != null ? frame.hookId() : hookId;
                        reelDeliveredAt = now;
                        afterReel = true;
                        if (defending) {
                            defending = false;
                            enter(Phase.COMBAT, now);
                        } else if (caught) {
                            retries = 0;
                            adjusted = false;
                            enter(Phase.DETECT, now);
                        } else {
                            enter(Phase.RETURN, now);
                        }
                    }
                    case FAILED -> fail(port, "The fishing reel was rejected.");
                    case SKIPPED -> {
                        caught = false;
                        if (defending) {
                            defending = false;
                            enter(Phase.COMBAT, now);
                        } else {
                            afterReel = false;
                            enter(Phase.RETURN, now);
                        }
                    }
                    case WAIT -> { }
                }
            }
            case DETECT -> {
                port.release();
                if (port.hasTargets()) {
                    enter(Phase.COMBAT, now);
                } else {
                    enter(Phase.RETURN, now);
                    restoreAndSchedule(now, s, port);
                }
            }
            case COMBAT -> {
                switch (port.fight(now)) {
                    case DONE -> {
                        enter(Phase.RETURN, now);
                        restoreAndSchedule(now, s, port);
                    }
                    case FAILED -> {
                        port.release();
                        enter(Phase.RETURN, now);
                    }
                    case WAIT -> { }
                }
            }
            case RETURN -> restoreAndSchedule(now, s, port);
            case REST -> {
                port.release();
                port.subtleLook(now);
                if (now >= due) {
                    nextRest = now + restInterval();
                    due = now + castDelay(s.delaySeconds());
                    enter(Phase.CAST_DELAY, now);
                }
            }
        }
        if ((phase == Phase.CAST_DELAY || phase == Phase.REEL || phase == Phase.RETURN) && now - phaseAt > 15 * SECOND) {
            fail(port, "Fishing could not complete its current action safely.");
        }
    }
}
