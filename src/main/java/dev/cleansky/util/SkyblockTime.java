package dev.cleansky.util;

/** SkyBlock calendar: a day lasts 20 minutes, a month 31 days, a year 12 months. */
public final class SkyblockTime {
    public static final long EPOCH = 1_560_275_700_000L;
    public static final long DAY = 1_200_000L;
    public static final long HOUR = DAY / 24;

    private SkyblockTime() {}

    /** Days since the start of year 1. */
    public static long day(long ms) {
        return Math.floorDiv(ms - EPOCH, DAY);
    }

    /** 0 = Early Spring. */
    public static int month(long day) {
        return (int) Math.floorMod(Math.floorDiv(day, 31L), 12L);
    }

    public static boolean spring(long ms) {
        return month(day(ms)) < 3;
    }
}
