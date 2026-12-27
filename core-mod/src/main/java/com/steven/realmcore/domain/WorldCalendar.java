package com.steven.realmcore.domain;

/** Calendar derived solely from completed simulation ticks; no wall-clock time is used. */
public final class WorldCalendar {
    public static final long TICKS_PER_DAY = 24_000L;
    public static final int DAYS_PER_SEASON = 12;
    public static final int DAYS_PER_YEAR = 48;

    private final long elapsedTicks;

    public WorldCalendar(long elapsedTicks) {
        if (elapsedTicks < 0) throw new IllegalArgumentException("Elapsed simulation ticks must be nonnegative");
        this.elapsedTicks = elapsedTicks;
    }

    /** Returns a new value, leaving this calendar unchanged even when the advance is rejected. */
    public WorldCalendar advance(long ticks) {
        if (ticks < 0) throw new IllegalArgumentException("Cannot reverse simulation time");
        return new WorldCalendar(Math.addExact(elapsedTicks, ticks));
    }

    public Snapshot snapshot() {
        long completedDays = elapsedTicks / TICKS_PER_DAY;
        int dayIndex = (int) (completedDays % DAYS_PER_YEAR);
        return new Snapshot(elapsedTicks, completedDays / DAYS_PER_YEAR + 1,
                dayIndex + 1, dayIndex / DAYS_PER_SEASON + 1,
                dayIndex % DAYS_PER_SEASON + 1, (int) (elapsedTicks % TICKS_PER_DAY));
    }

    /** Years, days and seasons are one-based; tickOfDay is zero-based. */
    public record Snapshot(long elapsedTicks, long year, int dayOfYear, int season,
                           int dayOfSeason, int tickOfDay) {}
}
