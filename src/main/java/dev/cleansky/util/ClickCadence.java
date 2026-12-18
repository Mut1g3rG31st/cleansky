package dev.cleansky.util;

/**
 * Click pacing as in the reference mod's ClickCadence: every tick adds {@code cps} credit (1-20),
 * one click costs 20 credit, credit is capped at 39 so at most one click can be "saved up".
 * At 20 ticks/s this yields exactly {@code cps} clicks per second on average.
 */
public final class ClickCadence {
    private int credit;

    public void reset() {
        credit = 0;
    }

    public void tick(int cps) {
        credit = Math.min(credit + Math.max(1, Math.min(20, cps)), 39);
    }

    public boolean ready() {
        return credit >= 20;
    }

    public void delivered() {
        credit = Math.max(credit - 20, 0);
    }
}
