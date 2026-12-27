package com.steven.realmcore.domain;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** A fixed physical simulation interval, never a wall-clock catch-up budget. */
public record NightPlan(UUID id, long startGameTime, long startDayTime,
                        long targetGameTime, long targetDayTime, Set<UUID> participants, boolean automatic) {
    public NightPlan {
        Objects.requireNonNull(id, "Night plan id");
        participants = Set.copyOf(Objects.requireNonNull(participants, "Night participants"));
        if (participants.isEmpty()) throw new IllegalArgumentException("Night plan requires participants");
        if (startGameTime < 0 || targetGameTime < 0) throw new IllegalArgumentException("Game time must be nonnegative");
        long duration = Math.subtractExact(targetGameTime, startGameTime);
        long daylightDuration = Math.subtractExact(targetDayTime, startDayTime);
        long untilBoundary = WorldCalendar.TICKS_PER_DAY - Math.floorMod(startDayTime, WorldCalendar.TICKS_PER_DAY);
        if (duration < 1 || duration > WorldCalendar.TICKS_PER_DAY || duration != daylightDuration
                || duration != untilBoundary || Math.floorMod(targetDayTime, WorldCalendar.TICKS_PER_DAY) != 0) {
            throw new IllegalArgumentException("Night targets must describe the next day boundary and equal physical elapsed ticks");
        }
    }

    public static NightPlan begin(long gameTime, long dayTime, Set<UUID> participants) {
        if (gameTime < 0) throw new IllegalArgumentException("Game time must be nonnegative");
        long duration = WorldCalendar.TICKS_PER_DAY - Math.floorMod(dayTime, WorldCalendar.TICKS_PER_DAY);
        return new NightPlan(UUID.randomUUID(), gameTime, dayTime,
                Math.addExact(gameTime, duration), Math.addExact(dayTime, duration), participants, true);
    }

    /** Hand speed ownership over without discarding the original simulation target. */
    public NightPlan withAutomatic(boolean automatic) {
        return new NightPlan(id, startGameTime, startDayTime, targetGameTime, targetDayTime, participants, automatic);
    }

    /** Completed plans have no remaining work, including recovery after the target tick. */
    public long remaining(long currentGameTime) {
        requireForward(currentGameTime);
        return currentGameTime >= targetGameTime ? 0 : targetGameTime - currentGameTime;
    }

    /** Expected sky time at this physical tick; also detects intervening sky-time commands. */
    public long expectedDayTime(long currentGameTime) {
        requireForward(currentGameTime);
        return Math.addExact(startDayTime, Math.subtractExact(currentGameTime, startGameTime));
    }

    private void requireForward(long currentGameTime) {
        if (currentGameTime < startGameTime) throw new IllegalArgumentException("Game time moved behind night plan start");
    }
}
