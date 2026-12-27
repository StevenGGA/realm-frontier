package com.steven.realmcore.domain;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NightPlanTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Set<UUID> PLAYERS = Set.of(PLAYER);

    @Test
    void nextBoundaryRequiresRealTicksAndNeverAnInstantCompletion() {
        NightPlan lastTick = NightPlan.begin(100, 23_999, PLAYERS);
        assertEquals(101, lastTick.targetGameTime());
        assertEquals(24_000, lastTick.targetDayTime());
        assertEquals(1, lastTick.remaining(100));
        assertEquals(0, lastTick.remaining(101));
        assertEquals(24_000, lastTick.expectedDayTime(101));
        assertEquals(24_000, NightPlan.begin(100, 24_000, PLAYERS).remaining(100));
        NightPlan negativeSky = NightPlan.begin(100, -1, PLAYERS);
        assertEquals(0, negativeSky.targetDayTime());
        assertEquals(1, negativeSky.remaining(100));
    }

    @Test
    void restoredIntentResumesOnlyRemainingPhysicalWork() {
        NightPlan original = NightPlan.begin(50_000, 18_000, PLAYERS);
        NightPlan restored = new NightPlan(original.id(), original.startGameTime(), original.startDayTime(),
                original.targetGameTime(), original.targetDayTime(), original.participants(), original.automatic());
        assertEquals(4_000, restored.remaining(52_000));
        assertEquals(20_000, restored.expectedDayTime(52_000));
        assertEquals(0, restored.remaining(56_001));
        assertEquals(24_001, restored.expectedDayTime(56_001));
    }

    @Test
    void participantsCannotChangeUnderAnActivePlan() {
        Set<UUID> supplied = new HashSet<>(PLAYERS);
        NightPlan plan = NightPlan.begin(0, 13_000, supplied);
        supplied.clear();
        assertEquals(PLAYERS, plan.participants());
        assertThrows(UnsupportedOperationException.class, () -> plan.participants().clear());
        assertThrows(IllegalArgumentException.class, () -> NightPlan.begin(0, 13_000, Set.of()));
        assertThrows(NullPointerException.class, () -> NightPlan.begin(0, 13_000, null));
    }

    @Test
    void malformedIntervalsRollbackAndArithmeticOverflowAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> NightPlan.begin(-1, 13_000, PLAYERS));
        assertThrows(ArithmeticException.class, () -> NightPlan.begin(Long.MAX_VALUE, 23_999, PLAYERS));
        assertThrows(ArithmeticException.class, () -> NightPlan.begin(0, Long.MAX_VALUE, PLAYERS));
        assertThrows(IllegalArgumentException.class, () -> new NightPlan(PLAYER, 0, 13_000, 10_999, 24_000, PLAYERS, true));
        assertThrows(IllegalArgumentException.class, () -> new NightPlan(PLAYER, 0, 13_000, 35_000, 48_000, PLAYERS, true));
        NightPlan plan = NightPlan.begin(100, 23_999, PLAYERS);
        assertThrows(IllegalArgumentException.class, () -> plan.remaining(99));
        assertThrows(IllegalArgumentException.class, () -> plan.expectedDayTime(-1));
        assertThrows(ArithmeticException.class, () -> plan.expectedDayTime(Long.MAX_VALUE));
        assertEquals(1, plan.remaining(100));
        NightPlan limit = NightPlan.begin(Long.MAX_VALUE - 1, 23_999, PLAYERS);
        assertEquals(0, limit.remaining(Long.MAX_VALUE));
    }

    @Test
    void externalSpeedOwnershipPreservesIdentityAndRemainingWork() {
        NightPlan original = NightPlan.begin(500, 18_000, PLAYERS);
        assertTrue(original.automatic());
        NightPlan external = original.withAutomatic(false);
        assertFalse(external.automatic());
        assertEquals(original.id(), external.id());
        assertEquals(original.remaining(700), external.remaining(700));
        assertEquals(original.expectedDayTime(700), external.expectedDayTime(700));
        assertEquals(original.participants(), external.participants());
        assertEquals(original, external.withAutomatic(true));
        NightPlan restored = new NightPlan(external.id(), external.startGameTime(), external.startDayTime(),
                external.targetGameTime(), external.targetDayTime(), external.participants(), false);
        assertEquals(external, restored);
    }
}
