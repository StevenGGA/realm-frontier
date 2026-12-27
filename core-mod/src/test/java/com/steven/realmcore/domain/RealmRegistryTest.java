package com.steven.realmcore.domain;

import com.steven.realmcore.domain.RealmRegistry.Anchor;
import com.steven.realmcore.domain.RealmRegistry.Code;
import com.steven.realmcore.domain.RealmRegistry.Invitation;
import com.steven.realmcore.domain.RealmRegistry.Kingdom;
import com.steven.realmcore.domain.RealmRegistry.RealmException;
import com.steven.realmcore.domain.RealmRegistry.Role;
import com.steven.realmcore.domain.RealmRegistry.Snapshot;
import com.steven.realmcore.domain.RealmRegistry.Town;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class RealmRegistryTest {
    private static final Anchor ORIGIN = new Anchor("minecraft:overworld", 0, 64, 0);
    private static final Anchor ELSEWHERE = new Anchor("minecraft:overworld", 32, 64, 0);

    @Test
    void foundingCreatesStableTownAndFounderTogether() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        Kingdom kingdom = registry.found(founder, "  星河王国  ", " 首城 ", ORIGIN);
        Town town = registry.town(kingdom.firstTownId()).orElseThrow();
        assertEquals("星河王国", kingdom.name());
        assertEquals(kingdom.id(), town.kingdomId());
        assertEquals(ORIGIN, town.anchor());
        assertEquals(new RealmRegistry.Membership(kingdom.id(), Role.FOUNDER), registry.membership(founder).orElseThrow());
        assertEquals(kingdom, registry.kingdom(kingdom.id()).orElseThrow());
        assertThrows(UnsupportedOperationException.class, () -> kingdom.members().clear());
    }

    @Test
    void rejectedFoundingDoesNotPartiallyChangeState() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        registry.found(founder, "Crown", "Haven", ORIGIN);
        Snapshot before = registry.snapshot();
        expect(Code.ALREADY_MEMBER, () -> registry.found(founder, "Other", "Elsewhere", ELSEWHERE));
        expect(Code.KINGDOM_NAME_TAKEN, () -> registry.found(UUID.randomUUID(), " crown ", "Elsewhere", ELSEWHERE));
        expect(Code.TOWN_NAME_TAKEN, () -> registry.found(UUID.randomUUID(), "Other", "HAVEN", ELSEWHERE));
        expect(Code.LOCATION_CLAIMED, () -> registry.found(UUID.randomUUID(), "Other", "Elsewhere",
                new Anchor("minecraft:overworld", 15, -20, 15)));
        assertEquals(before, registry.snapshot());
    }

    @Test
    void chunksUseFloorDivisionAndDimensionIdentity() {
        RealmRegistry registry = new RealmRegistry();
        registry.found(UUID.randomUUID(), "West", "West town", new Anchor("minecraft:overworld", -1, 64, -1));
        expect(Code.LOCATION_CLAIMED, () -> registry.found(UUID.randomUUID(), "West second", "West second town",
                new Anchor("minecraft:overworld", -16, 100, -16)));
        registry.found(UUID.randomUUID(), "Origin", "Origin town", ORIGIN);
        registry.found(UUID.randomUUID(), "Nether", "Nether town", new Anchor("minecraft:the_nether", -1, 64, -1));
        assertEquals(3, registry.snapshot().kingdoms().size());
    }

    @Test
    void invitationsRequireFounderAndAcceptingPlayerConsent() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        UUID invited = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        Kingdom kingdom = registry.found(founder, "Crown", "Haven", ORIGIN);
        expect(Code.NOT_MEMBER, () -> registry.invite(intruder, invited));
        registry.invite(founder, invited);
        expect(Code.NO_INVITATION, () -> registry.accept(intruder, kingdom.id()));
        expect(Code.WRONG_INVITATION, () -> registry.accept(invited, UUID.randomUUID()));
        assertTrue(registry.membership(invited).isEmpty());
        registry.accept(invited, kingdom.id());
        assertEquals(Role.MEMBER, registry.membership(invited).orElseThrow().role());
        assertTrue(registry.invitation(invited).isEmpty());
        expect(Code.NOT_FOUNDER, () -> registry.invite(invited, intruder));
        expect(Code.ALREADY_MEMBER, () -> registry.accept(invited, kingdom.id()));
        expect(Code.ALREADY_MEMBER, () -> registry.found(invited, "Other", "Other town", ELSEWHERE));
    }

    @Test
    void invitationCannotBeOverwrittenOrGrantMultipleMemberships() {
        RealmRegistry registry = new RealmRegistry();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID invited = UUID.randomUUID();
        Kingdom firstKingdom = registry.found(first, "First", "First town", ORIGIN);
        registry.found(second, "Second", "Second town", ELSEWHERE);
        registry.invite(first, invited);
        expect(Code.INVITATION_EXISTS, () -> registry.invite(second, invited));
        registry.accept(invited, firstKingdom.id());
        expect(Code.ALREADY_MEMBER, () -> registry.invite(second, invited));
        assertEquals(firstKingdom.id(), registry.membership(invited).orElseThrow().kingdomId());
    }

    @Test
    void decliningOwnInvitationAllowsAnotherKingdomToInvite() {
        RealmRegistry registry = new RealmRegistry();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID invited = UUID.randomUUID();
        registry.found(first, "First", "First town", ORIGIN);
        Kingdom secondKingdom = registry.found(second, "Second", "Second town", ELSEWHERE);
        Invitation oldInvitation = registry.invite(first, invited);
        assertEquals(oldInvitation, registry.decline(invited));
        assertTrue(registry.invitation(invited).isEmpty());
        expect(Code.NO_INVITATION, () -> registry.decline(invited));
        registry.invite(second, invited);
        registry.accept(invited, secondKingdom.id());
        assertEquals(secondKingdom.id(), registry.membership(invited).orElseThrow().kingdomId());
    }

    @Test
    void decliningDoesNotClearAnotherPlayersInvitation() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        UUID firstInvited = UUID.randomUUID();
        UUID secondInvited = UUID.randomUUID();
        registry.found(founder, "Crown", "Haven", ORIGIN);
        registry.invite(founder, firstInvited);
        Invitation secondInvitation = registry.invite(founder, secondInvited);
        registry.decline(firstInvited);
        assertEquals(secondInvitation, registry.invitation(secondInvited).orElseThrow());
        expect(Code.NO_INVITATION, () -> registry.decline(UUID.randomUUID()));
        assertEquals(secondInvitation, registry.invitation(secondInvited).orElseThrow());
    }

    @Test
    void foundingClearsPendingInvitationWithoutJoiningInviter() {
        RealmRegistry registry = new RealmRegistry();
        UUID first = UUID.randomUUID();
        UUID invited = UUID.randomUUID();
        registry.found(first, "First", "First town", ORIGIN);
        registry.invite(first, invited);
        Kingdom ownKingdom = registry.found(invited, "Own", "Own town", ELSEWHERE);
        assertTrue(registry.invitation(invited).isEmpty());
        assertEquals(ownKingdom.id(), registry.membership(invited).orElseThrow().kingdomId());
        assertEquals(registry.snapshot(), RealmRegistry.restore(registry.snapshot()).snapshot());
    }

    @Test
    void restorationRetainsStableIdsOwnershipMembershipAndInvitation() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        UUID invited = UUID.randomUUID();
        Kingdom kingdom = registry.found(founder, "Crown", "Haven", ORIGIN);
        registry.invite(founder, member);
        registry.accept(member, kingdom.id());
        registry.invite(founder, invited);
        Snapshot snapshot = registry.snapshot();
        RealmRegistry restored = RealmRegistry.restore(snapshot);
        assertEquals(snapshot, restored.snapshot());
        assertEquals(kingdom.firstTownId(), restored.kingdom(kingdom.id()).orElseThrow().firstTownId());
        assertEquals(kingdom.id(), restored.town(kingdom.firstTownId()).orElseThrow().kingdomId());
        assertEquals(Role.MEMBER, restored.membership(member).orElseThrow().role());
        restored.accept(invited, kingdom.id());
        expect(Code.ALREADY_MEMBER, () -> restored.found(founder, "Other", "Other town", ELSEWHERE));
        expect(Code.LOCATION_CLAIMED, () -> restored.found(UUID.randomUUID(), "Other", "Other town", ORIGIN));
        assertEquals(snapshot, registry.snapshot(), "Restored mutations cannot alter the original snapshot or registry.");
    }

    @Test
    void corruptRestorationFailsClosed() {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        Kingdom kingdom = registry.found(founder, "Crown", "Haven", ORIGIN);
        Snapshot valid = registry.snapshot();
        expect(Code.INVALID_SNAPSHOT, () -> RealmRegistry.restore(new Snapshot(valid.kingdoms(), List.of(), List.of())));
        expect(Code.INVALID_SNAPSHOT, () -> RealmRegistry.restore(new Snapshot(
                List.of(kingdom, kingdom), valid.towns(), List.of())));
        Kingdom noFounder = new Kingdom(kingdom.id(), kingdom.name(), founder, kingdom.firstTownId(), Map.of());
        expect(Code.INVALID_SNAPSHOT, () -> RealmRegistry.restore(new Snapshot(
                List.of(noFounder), valid.towns(), List.of())));
        expect(Code.INVALID_SNAPSHOT, () -> RealmRegistry.restore(new Snapshot(valid.kingdoms(), valid.towns(),
                List.of(new Invitation(founder, kingdom.id())))));
        expect(Code.INVALID_SNAPSHOT, () -> RealmRegistry.restore(new Snapshot(valid.kingdoms(), valid.towns(),
                List.of(new Invitation(UUID.randomUUID(), UUID.randomUUID())))));
        assertEquals(valid, registry.snapshot());
    }

    @Test
    void invalidNamesFailBeforeAnyStateIsCreated() {
        RealmRegistry registry = new RealmRegistry();
        for (String invalid : List.of("", "   ", "x".repeat(33), "name§a", "name/other")) {
            expect(Code.INVALID_NAME, () -> registry.found(UUID.randomUUID(), invalid, "Town", ORIGIN));
        }
        assertTrue(registry.snapshot().kingdoms().isEmpty());
        registry.found(UUID.randomUUID(), "ＣＲＯＷＮ", "Haven", ORIGIN);
        expect(Code.KINGDOM_NAME_TAKEN, () -> registry.found(UUID.randomUUID(), "crown", "Elsewhere", ELSEWHERE));
    }

    @Test
    void restorationRejectsCrossKingdomMembershipAndMismatchedTownOwnership() {
        RealmRegistry registry = new RealmRegistry();
        UUID firstFounder = UUID.randomUUID();
        UUID secondFounder = UUID.randomUUID();
        Kingdom first = registry.found(firstFounder, "First", "First town", ORIGIN);
        Kingdom second = registry.found(secondFounder, "Second", "Second town", ELSEWHERE);
        Kingdom corruptSecond = new Kingdom(second.id(), second.name(), second.founder(), second.firstTownId(),
                Map.of(secondFounder, Role.FOUNDER, firstFounder, Role.MEMBER));
        expect(Code.INVALID_SNAPSHOT, () -> RealmRegistry.restore(new Snapshot(
                List.of(first, corruptSecond), registry.snapshot().towns(), List.of())));
        Town firstTown = registry.town(first.firstTownId()).orElseThrow();
        Town wrongOwner = new Town(firstTown.id(), second.id(), firstTown.name(), firstTown.anchor());
        expect(Code.INVALID_SNAPSHOT, () -> RealmRegistry.restore(new Snapshot(
                registry.snapshot().kingdoms(), List.of(wrongOwner, registry.town(second.firstTownId()).orElseThrow()), List.of())));
    }

    @Test
    void simultaneousFoundingInSameChunkHasExactlyOneWinner() throws Exception {
        RealmRegistry registry = new RealmRegistry();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> first = executor.submit(() -> tryClaim(registry, "First", ORIGIN, start));
            Future<Boolean> second = executor.submit(() -> tryClaim(registry, "Second",
                    new Anchor("minecraft:overworld", 1, 100, 1), start));
            start.countDown();
            assertNotEquals(first.get(), second.get());
        }
        assertEquals(1, registry.snapshot().kingdoms().size());
        assertEquals(1, registry.snapshot().towns().size());
    }

    @Test
    void simultaneousFoundingBySamePlayerHasExactlyOneWinner() throws Exception {
        RealmRegistry registry = new RealmRegistry();
        UUID founder = UUID.randomUUID();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> first = executor.submit(() -> tryFound(registry, founder, "First", ORIGIN, start));
            Future<Boolean> second = executor.submit(() -> tryFound(registry, founder, "Second", ELSEWHERE, start));
            start.countDown();
            assertNotEquals(first.get(), second.get());
        }
        assertEquals(1, registry.snapshot().kingdoms().size());
        assertEquals(1, registry.snapshot().towns().size());
        assertEquals(1, registry.snapshot().kingdoms().getFirst().members().size());
    }

    private static boolean tryFound(RealmRegistry registry, UUID founder, String name, Anchor anchor,
                                    CountDownLatch start) throws InterruptedException {
        start.await();
        try {
            registry.found(founder, name, name + " town", anchor);
            return true;
        } catch (RealmException ex) {
            assertEquals(Code.ALREADY_MEMBER, ex.code());
            return false;
        }
    }

    private static boolean tryClaim(RealmRegistry registry, String name, Anchor anchor,
                                    CountDownLatch start) throws InterruptedException {
        start.await();
        try {
            registry.found(UUID.randomUUID(), name, name + " town", anchor);
            return true;
        } catch (RealmException ex) {
            assertEquals(Code.LOCATION_CLAIMED, ex.code());
            return false;
        }
    }

    private static void expect(Code code, Runnable action) {
        assertEquals(code, assertThrows(RealmException.class, action::run).code());
    }
}
