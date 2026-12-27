package com.steven.realmcore.domain;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorldCalendarTest {
    @Test
    void daySeasonAndYearBoundariesHaveNoMissingOrRepeatedDay() {
        assertDate(0, 1, 1, 1, 1, 0);
        assertDate(23_999, 1, 1, 1, 1, 23_999);
        assertDate(24_000, 1, 2, 1, 2, 0);
        assertDate(287_999, 1, 12, 1, 12, 23_999);
        assertDate(288_000, 1, 13, 2, 1, 0);
        assertDate(576_000, 1, 25, 3, 1, 0);
        assertDate(864_000, 1, 37, 4, 1, 0);
        assertDate(1_151_999, 1, 48, 4, 12, 23_999);
        assertDate(1_152_000, 2, 1, 1, 1, 0);
    }

    @Test
    void partitioningAnAdvanceDoesNotChangeTheDate() {
        WorldCalendar start = new WorldCalendar(23_999);
        WorldCalendar whole = start.advance(1_152_001);
        WorldCalendar parts = start.advance(1).advance(288_000).advance(864_000);
        assertEquals(whole.snapshot(), parts.snapshot());
        assertEquals(23_999, start.snapshot().elapsedTicks());
        assertEquals(start.snapshot(), start.advance(0).snapshot());
    }

    @Test
    void largestTickValueStillRoundTripsWithoutOverflow() {
        WorldCalendar.Snapshot s = new WorldCalendar(Long.MAX_VALUE).snapshot();
        BigInteger reconstructed = BigInteger.valueOf(s.year() - 1).multiply(BigInteger.valueOf(48))
                .add(BigInteger.valueOf(s.dayOfYear() - 1)).multiply(BigInteger.valueOf(24_000))
                .add(BigInteger.valueOf(s.tickOfDay()));
        assertEquals(BigInteger.valueOf(Long.MAX_VALUE), reconstructed);
        assertTrue(s.season() >= 1 && s.season() <= 4);
        assertTrue(s.dayOfSeason() >= 1 && s.dayOfSeason() <= 12);
        assertEquals(s.dayOfYear(), (s.season() - 1) * 12 + s.dayOfSeason());
    }

    @Test
    void illegalOrOverflowingAdvancesNeverChangeExistingValue() {
        assertThrows(IllegalArgumentException.class, () -> new WorldCalendar(-1));
        assertThrows(IllegalArgumentException.class, () -> new WorldCalendar(Long.MIN_VALUE));
        WorldCalendar almostFull = new WorldCalendar(Long.MAX_VALUE - 1);
        assertThrows(IllegalArgumentException.class, () -> almostFull.advance(-1));
        assertThrows(ArithmeticException.class, () -> almostFull.advance(2));
        assertEquals(Long.MAX_VALUE - 1, almostFull.snapshot().elapsedTicks());
        assertEquals(Long.MAX_VALUE, almostFull.advance(1).snapshot().elapsedTicks());
        assertThrows(ArithmeticException.class, () -> almostFull.advance(1).advance(1));
    }

    private static void assertDate(long ticks, long year, int day, int season, int seasonDay, int tickOfDay) {
        assertEquals(new WorldCalendar.Snapshot(ticks, year, day, season, seasonDay, tickOfDay),
                new WorldCalendar(ticks).snapshot());
    }
}
