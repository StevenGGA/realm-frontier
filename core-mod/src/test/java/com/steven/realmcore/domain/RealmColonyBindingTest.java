package com.steven.realmcore.domain;

import com.steven.realmcore.domain.RealmRegistry.Anchor;
import com.steven.realmcore.domain.RealmRegistry.Code;
import com.steven.realmcore.domain.RealmRegistry.ColonyBinding;
import com.steven.realmcore.domain.RealmRegistry.ColonyKey;
import com.steven.realmcore.domain.RealmRegistry.Kingdom;
import com.steven.realmcore.domain.RealmRegistry.RealmException;
import com.steven.realmcore.domain.RealmRegistry.Snapshot;
import com.steven.realmcore.domain.RealmRegistry.Town;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class RealmColonyBindingTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final Anchor OLD_ANCHOR = new Anchor(OVERWORLD, 0, 64, 0);
    private static final Anchor HALL = new Anchor(OVERWORLD, 48, 70, -32);
    private static final Anchor MOVED_HALL = new Anchor(OVERWORLD, 96, 72, -64);

    @Test
    void foundingWithColonyCreatesCompleteMappingAndLookups() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        Kingdom kingdom = registry.foundWithColony(founder, "Crown", "Haven", founder, 17, HALL);
        Town town = registry.town(kingdom.firstTownId()).orElseThrow();
        ColonyBinding binding = registry.colonyBinding(town.id()).orElseThrow();
        assertEquals(HALL, town.anchor());
        assertEquals(new ColonyBinding(town.id(), new ColonyKey(OVERWORLD, 17), HALL), binding);
        assertEquals(town, registry.townForColony(OVERWORLD, 17).orElseThrow());
        assertTrue(registry.townForColony("minecraft:the_nether", 17).isEmpty());
        assertEquals(kingdom.id(), registry.membership(founder).orElseThrow().kingdomId());
    }

    @Test
    void originalSnapshotRestoresAndCanAttachWithoutChangingStableIds() {
        RealmRegistry original = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        Kingdom kingdom = original.found(founder, "Old Crown", "Old Haven", OLD_ANCHOR);
        Snapshot snapshot = original.snapshot();
        Snapshot oldSchema = new Snapshot(snapshot.kingdoms(), snapshot.towns(), snapshot.invitations());
        RealmRegistry restored = RealmRegistry.restore(oldSchema);
        assertTrue(restored.snapshot().colonyBindings().isEmpty());
        restored.attachColony(founder, founder, 17, HALL);
        assertEquals(kingdom, restored.kingdom(kingdom.id()).orElseThrow());
        Town relocated = restored.town(kingdom.firstTownId()).orElseThrow();
        assertEquals("Old Haven", relocated.name());
        assertEquals(kingdom.id(), relocated.kingdomId());
        assertEquals(HALL, relocated.anchor());
        assertEquals(relocated, restored.townForColony(OVERWORLD, 17).orElseThrow());
        restored.found(UUID.randomUUID(), "New Crown", "New Haven", OLD_ANCHOR);
        assertEquals(OLD_ANCHOR, original.town(kingdom.firstTownId()).orElseThrow().anchor());
    }

    @Test
    void repeatedMappingIsIdempotentButStillChecksCurrentOwner() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        registry.found(founder, "Crown", "Haven", OLD_ANCHOR);
        ColonyBinding first = registry.attachColony(founder, founder, 17, HALL);
        Snapshot before = registry.snapshot();
        assertSame(first, registry.attachColony(founder, founder, 17, HALL));
        assertEquals(before, registry.snapshot());
        expectUnchanged(registry, Code.NOT_COLONY_OWNER,
                () -> registry.attachColony(founder, UUID.randomUUID(), 17, HALL));
    }

    @Test
    void memberOrUnrelatedPlayerCannotBindEvenIfTheyOwnTheColony() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        UUID unrelated = UUID.randomUUID();
        Kingdom kingdom = registry.found(founder, "Crown", "Haven", OLD_ANCHOR);
        registry.invite(founder, member);
        registry.accept(member, kingdom.id());
        expectUnchanged(registry, Code.NOT_FOUNDER, () -> registry.attachColony(member, member, 17, HALL));
        expectUnchanged(registry, Code.NOT_MEMBER, () -> registry.attachColony(unrelated, unrelated, 17, HALL));
        expectUnchanged(registry, Code.NOT_COLONY_OWNER, () -> registry.attachColony(founder, member, 17, HALL));
        assertTrue(registry.colonyBinding(kingdom.firstTownId()).isEmpty());
    }

    @Test
    void bothDirectionsOfColonyTownBindingAreUnique() {
        RealmRegistry registry = new RealmRegistry();
        UUID firstFounder = UUID.randomUUID();
        UUID secondFounder = UUID.randomUUID();
        Kingdom first = registry.foundWithColony(firstFounder, "First", "First town", firstFounder, 17, HALL);
        Kingdom second = registry.found(secondFounder, "Second", "Second town", OLD_ANCHOR);
        expectUnchanged(registry, Code.COLONY_ALREADY_BOUND,
                () -> registry.attachColony(secondFounder, secondFounder, 17, MOVED_HALL));
        expectUnchanged(registry, Code.TOWN_ALREADY_BOUND,
                () -> registry.attachColony(firstFounder, firstFounder, 18, MOVED_HALL));
        assertEquals(first.firstTownId(), registry.townForColony(OVERWORLD, 17).orElseThrow().id());
        assertTrue(registry.colonyBinding(second.firstTownId()).isEmpty());
    }

    @Test
    void sameNumericColonyIdInDifferentDimensionsDoesNotCollide() {
        RealmRegistry registry = new RealmRegistry();
        UUID firstFounder = UUID.randomUUID();
        UUID secondFounder = UUID.randomUUID();
        Kingdom first = registry.foundWithColony(firstFounder, "First", "First town", firstFounder, 17, HALL);
        Anchor netherHall = new Anchor("minecraft:the_nether", HALL.x(), HALL.y(), HALL.z());
        Kingdom second = registry.foundWithColony(secondFounder, "Second", "Second town", secondFounder, 17, netherHall);
        assertEquals(first.firstTownId(), registry.townForColony(OVERWORLD, 17).orElseThrow().id());
        assertEquals(second.firstTownId(), registry.townForColony(netherHall.dimension(), 17).orElseThrow().id());
    }

    @Test
    void explicitHallRefreshMovesAnchorAndReleasesPreviousChunk() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        Kingdom kingdom = registry.foundWithColony(founder, "Crown", "Haven", founder, 17, HALL);
        ColonyBinding moved = registry.attachColony(founder, founder, 17, MOVED_HALL);
        assertEquals(kingdom.firstTownId(), moved.townId());
        assertEquals(MOVED_HALL, registry.town(kingdom.firstTownId()).orElseThrow().anchor());
        assertEquals(kingdom, registry.kingdom(kingdom.id()).orElseThrow());
        registry.found(UUID.randomUUID(), "Other", "Other town", HALL);
        expectUnchanged(registry, Code.LOCATION_CLAIMED,
                () -> registry.attachColony(founder, founder, 17, HALL));
        assertEquals(MOVED_HALL, registry.colonyBinding(kingdom.firstTownId()).orElseThrow().townHall());
    }

    @Test
    void occupiedHallRejectsInitialAttachmentWithoutLosingOldAnchor() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        Kingdom kingdom = registry.found(founder, "Crown", "Haven", OLD_ANCHOR);
        registry.found(UUID.randomUUID(), "Other", "Other town", HALL);
        expectUnchanged(registry, Code.LOCATION_CLAIMED,
                () -> registry.attachColony(founder, founder, 17, HALL));
        assertEquals(OLD_ANCHOR, registry.town(kingdom.firstTownId()).orElseThrow().anchor());
        assertTrue(registry.colonyBinding(kingdom.firstTownId()).isEmpty());
        expectUnchanged(registry, Code.LOCATION_CLAIMED,
                () -> registry.found(UUID.randomUUID(), "Third", "Third town", OLD_ANCHOR));
    }

    @Test
    void failedFoundWithColonyLeavesNoHalfRecordsOrConsumedInvitation() {
        RealmRegistry registry = new RealmRegistry();
        UUID establishedFounder = UUID.randomUUID();
        UUID newcomer = UUID.randomUUID();
        registry.foundWithColony(establishedFounder, "Existing", "Existing town", establishedFounder, 17, HALL);
        registry.invite(establishedFounder, newcomer);
        expectUnchanged(registry, Code.NOT_COLONY_OWNER,
                () -> registry.foundWithColony(newcomer, "New", "New town", establishedFounder, 18, MOVED_HALL));
        expectUnchanged(registry, Code.INVALID_COLONY,
                () -> registry.foundWithColony(newcomer, "New", "New town", newcomer, 0, MOVED_HALL));
        expectUnchanged(registry, Code.INVALID_NAME,
                () -> registry.foundWithColony(newcomer, "", "New town", newcomer, 18, MOVED_HALL));
        expectUnchanged(registry, Code.KINGDOM_NAME_TAKEN,
                () -> registry.foundWithColony(newcomer, "Existing", "New town", newcomer, 18, MOVED_HALL));
        expectUnchanged(registry, Code.COLONY_ALREADY_BOUND,
                () -> registry.foundWithColony(newcomer, "New", "New town", newcomer, 17, MOVED_HALL));
        expectUnchanged(registry, Code.LOCATION_CLAIMED,
                () -> registry.foundWithColony(newcomer, "New", "New town", newcomer, 18, HALL));
        assertTrue(registry.membership(newcomer).isEmpty());
        assertTrue(registry.invitation(newcomer).isPresent());
        assertTrue(registry.townForColony(OVERWORLD, 18).isEmpty());
        Kingdom created = registry.foundWithColony(newcomer, "New", "New town", newcomer, 18, MOVED_HALL);
        assertTrue(registry.colonyBinding(created.firstTownId()).isPresent());
        assertTrue(registry.invitation(newcomer).isEmpty());
    }

    @Test
    void snapshotRestoreRetainsBindingsAndRebuildsUniquenessIndexes() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        UUID otherFounder = UUID.randomUUID();
        Kingdom kingdom = registry.foundWithColony(founder, "Crown", "Haven", founder, 17, HALL);
        registry.found(otherFounder, "Other", "Other town", OLD_ANCHOR);
        Snapshot saved = registry.snapshot();
        RealmRegistry restored = RealmRegistry.restore(saved);
        assertEquals(saved, restored.snapshot());
        assertEquals(registry.colonyBinding(kingdom.firstTownId()), restored.colonyBinding(kingdom.firstTownId()));
        assertEquals(registry.townForColony(OVERWORLD, 17), restored.townForColony(OVERWORLD, 17));
        expectUnchanged(restored, Code.COLONY_ALREADY_BOUND,
                () -> restored.attachColony(otherFounder, otherFounder, 17, MOVED_HALL));
        expectUnchanged(restored, Code.TOWN_ALREADY_BOUND,
                () -> restored.attachColony(founder, founder, 18, MOVED_HALL));
        restored.attachColony(founder, founder, 17, MOVED_HALL);
        assertEquals(saved, registry.snapshot());
        assertThrows(UnsupportedOperationException.class, () -> saved.colonyBindings().clear());
    }

    @Test
    void corruptBindingSnapshotsFailClosed() {
        RealmRegistry registry = new RealmRegistry();
        UUID firstFounder = UUID.randomUUID();
        UUID secondFounder = UUID.randomUUID();
        Kingdom first = registry.found(firstFounder, "First", "First town", HALL);
        Kingdom second = registry.found(secondFounder, "Second", "Second town", MOVED_HALL);
        Snapshot base = registry.snapshot();
        ColonyKey key = new ColonyKey(OVERWORLD, 17);
        ColonyBinding good = new ColonyBinding(first.firstTownId(), key, HALL);
        for (List<ColonyBinding> bindings : List.of(
                List.of(new ColonyBinding(UUID.randomUUID(), key, HALL)),
                List.of(new ColonyBinding(first.firstTownId(), key, MOVED_HALL)),
                List.of(new ColonyBinding(first.firstTownId(), new ColonyKey("minecraft:the_nether", 17), HALL)),
                List.of(new ColonyBinding(first.firstTownId(), new ColonyKey(OVERWORLD, 0), HALL)),
                List.of(good, new ColonyBinding(first.firstTownId(), new ColonyKey(OVERWORLD, 18), HALL)),
                List.of(good, new ColonyBinding(second.firstTownId(), key, MOVED_HALL)))) {
            expect(Code.INVALID_SNAPSHOT, () -> RealmRegistry.restore(new Snapshot(
                    base.kingdoms(), base.towns(), base.invitations(), bindings)));
        }
        assertEquals(base, registry.snapshot());
    }

    @Test
    void deletedColonyLeavesTombstoneThatRejectsIdReuse() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        UUID otherFounder = UUID.randomUUID();
        UUID newcomer = UUID.randomUUID();
        Kingdom kingdom = registry.foundWithColony(founder, "Crown", "Haven", founder, 17, HALL);
        registry.found(otherFounder, "Other", "Other town", OLD_ANCHOR);
        assertFalse(registry.retireColony("minecraft:the_nether", 17));
        assertFalse(registry.retireColony(OVERWORLD, 999));
        assertTrue(registry.retireColony(OVERWORLD, 17));
        assertFalse(registry.retireColony(OVERWORLD, 17));
        ColonyBinding tombstone = registry.colonyBinding(kingdom.firstTownId()).orElseThrow();
        assertTrue(tombstone.retired());
        assertEquals(HALL, tombstone.townHall());
        assertEquals(kingdom.firstTownId(), registry.townForColony(OVERWORLD, 17).orElseThrow().id());
        expectUnchanged(registry, Code.COLONY_RETIRED,
                () -> registry.attachColony(founder, founder, 17, MOVED_HALL));
        expectUnchanged(registry, Code.COLONY_RETIRED,
                () -> registry.attachColony(otherFounder, otherFounder, 17, MOVED_HALL));
        expectUnchanged(registry, Code.COLONY_ALREADY_BOUND,
                () -> registry.foundWithColony(newcomer, "New", "New town", newcomer, 17, MOVED_HALL));
    }

    @Test
    void restoredTombstoneRetainsRetirementAndCannotBeRevived() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        Kingdom kingdom = registry.foundWithColony(founder, "Crown", "Haven", founder, 17, HALL);
        registry.retireColony(OVERWORLD, 17);
        Snapshot saved = registry.snapshot();
        RealmRegistry restored = RealmRegistry.restore(saved);
        assertEquals(saved, restored.snapshot());
        assertTrue(restored.colonyBinding(kingdom.firstTownId()).orElseThrow().retired());
        assertFalse(restored.retireColony(OVERWORLD, 17));
        expectUnchanged(restored, Code.COLONY_RETIRED,
                () -> restored.attachColony(founder, founder, 17, HALL));
        expectUnchanged(restored, Code.COLONY_RETIRED,
                () -> restored.attachColony(founder, founder, 18, MOVED_HALL));
        UUID newcomer = UUID.randomUUID();
        expectUnchanged(restored, Code.COLONY_ALREADY_BOUND,
                () -> restored.foundWithColony(newcomer, "New", "New town", newcomer, 17, MOVED_HALL));
    }

    @Test
    void simultaneousFoundingForSameColonyHasExactlyOneCompleteWinner() throws Exception {
        RealmRegistry registry = new RealmRegistry();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> first = executor.submit(() -> tryFoundBound(registry, "First", HALL, start));
            Future<Boolean> second = executor.submit(() -> tryFoundBound(registry, "Second", MOVED_HALL, start));
            start.countDown();
            assertNotEquals(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        }
        Snapshot snapshot = registry.snapshot();
        assertEquals(1, snapshot.kingdoms().size());
        assertEquals(1, snapshot.towns().size());
        assertEquals(1, snapshot.colonyBindings().size());
        assertEquals(snapshot.towns().getFirst().id(), snapshot.colonyBindings().getFirst().townId());
    }

    private static boolean tryFoundBound(RealmRegistry registry, String name, Anchor hall,
                                         CountDownLatch start) throws InterruptedException {
        UUID founder = UUID.randomUUID();
        start.await();
        try {
            registry.foundWithColony(founder, name, name + " town", founder, 17, hall);
            return true;
        } catch (RealmException ex) {
            assertEquals(Code.COLONY_ALREADY_BOUND, ex.code());
            return false;
        }
    }

    private static void expectUnchanged(RealmRegistry registry, Code code, Runnable action) {
        Snapshot before = registry.snapshot();
        expect(code, action);
        assertEquals(before, registry.snapshot(), "A rejected operation must leave the entire registry unchanged.");
    }

    private static void expect(Code code, Runnable action) {
        assertEquals(code, assertThrows(RealmException.class, action::run).code());
    }
}
