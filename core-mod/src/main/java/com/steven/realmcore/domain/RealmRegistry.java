package com.steven.realmcore.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Authoritative kingdom state. The Minecraft adapter must call this on the server thread.
 * Mutations are also synchronized so validation and index updates form one atomic operation.
 * Snapshots contain immutable values and are suitable for persistent storage.
 */
public final class RealmRegistry {
    public enum Role { FOUNDER, MEMBER }

    public enum Code {
        INVALID_NAME, INVALID_ANCHOR, ALREADY_MEMBER, KINGDOM_NAME_TAKEN,
        TOWN_NAME_TAKEN, LOCATION_CLAIMED, NOT_MEMBER, NOT_FOUNDER,
        INVITATION_EXISTS, NO_INVITATION, WRONG_INVITATION, UNKNOWN_KINGDOM,
        INVALID_SNAPSHOT, INVALID_COLONY, NOT_COLONY_OWNER,
        COLONY_ALREADY_BOUND, TOWN_ALREADY_BOUND, COLONY_RETIRED
    }

    public static final class RealmException extends RuntimeException {
        private final Code code;

        public RealmException(Code code, String message) {
            super(message);
            this.code = Objects.requireNonNull(code);
        }

        public Code code() { return code; }
    }

    public record Anchor(String dimension, int x, int y, int z) {
        public Anchor { Objects.requireNonNull(dimension); }
    }

    public record Town(UUID id, UUID kingdomId, String name, Anchor anchor) {
        public Town {
            Objects.requireNonNull(id);
            Objects.requireNonNull(kingdomId);
            Objects.requireNonNull(name);
            Objects.requireNonNull(anchor);
        }
    }

    public record Kingdom(UUID id, String name, UUID founder, UUID firstTownId,
                          Map<UUID, Role> members) {
        public Kingdom {
            Objects.requireNonNull(id);
            Objects.requireNonNull(name);
            Objects.requireNonNull(founder);
            Objects.requireNonNull(firstTownId);
            members = Map.copyOf(members);
        }
    }

    public record Membership(UUID kingdomId, Role role) {
        public Membership {
            Objects.requireNonNull(kingdomId);
            Objects.requireNonNull(role);
        }
    }

    public record Invitation(UUID playerId, UUID kingdomId) {
        public Invitation {
            Objects.requireNonNull(playerId);
            Objects.requireNonNull(kingdomId);
        }
    }

    /** MineColonies IDs are namespaced by the dimension that owns the colony. */
    public record ColonyKey(String dimension, int colonyId) {
        public ColonyKey { Objects.requireNonNull(dimension); }
    }

    /** A persisted mapping; current colony ownership must always be checked live by the adapter. */
    public record ColonyBinding(UUID townId, ColonyKey colony, Anchor townHall, boolean retired) {
        public ColonyBinding {
            Objects.requireNonNull(townId);
            Objects.requireNonNull(colony);
            Objects.requireNonNull(townHall);
        }

        public ColonyBinding(UUID townId, ColonyKey colony, Anchor townHall) {
            this(townId, colony, townHall, false);
        }
    }

    public record Snapshot(List<Kingdom> kingdoms, List<Town> towns, List<Invitation> invitations,
                           List<ColonyBinding> colonyBindings) {
        public Snapshot {
            kingdoms = List.copyOf(kingdoms);
            towns = List.copyOf(towns);
            invitations = List.copyOf(invitations);
            colonyBindings = List.copyOf(colonyBindings);
        }

        /** Compatibility constructor for the original schema, which has no colony bindings. */
        public Snapshot(List<Kingdom> kingdoms, List<Town> towns, List<Invitation> invitations) {
            this(kingdoms, towns, invitations, List.of());
        }
    }

    private record Chunk(String dimension, int x, int z) {
        static Chunk of(Anchor anchor) {
            return new Chunk(anchor.dimension(), Math.floorDiv(anchor.x(), 16),
                    Math.floorDiv(anchor.z(), 16));
        }
    }

    private final Map<UUID, Kingdom> kingdoms = new LinkedHashMap<>();
    private final Map<UUID, Town> towns = new LinkedHashMap<>();
    private final Map<UUID, Membership> memberships = new HashMap<>();
    private final Map<UUID, Invitation> invitations = new LinkedHashMap<>();
    private final Map<String, UUID> kingdomNames = new HashMap<>();
    private final Map<String, UUID> townNames = new HashMap<>();
    private final Map<Chunk, UUID> townChunks = new HashMap<>();
    private final Map<UUID, ColonyBinding> colonyBindings = new LinkedHashMap<>();
    private final Map<ColonyKey, UUID> colonyTowns = new HashMap<>();

    /** Creates a kingdom, its first town and the founder membership in one transaction. */
    public synchronized Kingdom found(UUID founder, String kingdomName, String townName, Anchor anchor) {
        Objects.requireNonNull(founder);
        requireUnassigned(founder);
        String cleanKingdomName = cleanName(kingdomName);
        String cleanTownName = cleanName(townName);
        validateAnchor(anchor);
        if (kingdomNames.containsKey(key(cleanKingdomName))) {
            throw failure(Code.KINGDOM_NAME_TAKEN, "A kingdom already uses that name.");
        }
        if (townNames.containsKey(key(cleanTownName))) {
            throw failure(Code.TOWN_NAME_TAKEN, "A first town already uses that name.");
        }
        if (townChunks.containsKey(Chunk.of(anchor))) {
            throw failure(Code.LOCATION_CLAIMED, "This chunk already contains a registered first town.");
        }

        UUID kingdomId = freshId();
        UUID townId;
        do { townId = freshId(); } while (townId.equals(kingdomId));
        Kingdom kingdom = new Kingdom(kingdomId, cleanKingdomName, founder, townId,
                Map.of(founder, Role.FOUNDER));
        Town town = new Town(townId, kingdomId, cleanTownName, anchor);
        kingdoms.put(kingdomId, kingdom);
        towns.put(townId, town);
        memberships.put(founder, new Membership(kingdomId, Role.FOUNDER));
        kingdomNames.put(key(cleanKingdomName), kingdomId);
        townNames.put(key(cleanTownName), townId);
        townChunks.put(Chunk.of(anchor), townId);
        invitations.remove(founder);
        return kingdom;
    }

    /**
     * Creates all realm records and the real-colony mapping atomically. The adapter must supply
     * the current owner and actual town hall from MineColonies on the server thread, never from
     * client-provided coordinates or cached ownership. No colony state is mutated here.
     */
    public synchronized Kingdom foundWithColony(UUID founder, String kingdomName, String townName,
                                               UUID liveColonyOwner, int colonyId, Anchor liveTownHall) {
        Objects.requireNonNull(founder);
        requireUnassigned(founder);
        requireColonyOwner(founder, liveColonyOwner);
        ColonyKey colony = liveColonyKey(colonyId, liveTownHall);
        if (colonyTowns.containsKey(colony)) {
            throw failure(Code.COLONY_ALREADY_BOUND, "That colony is already bound to another town.");
        }

        // Every colony-specific rejection is checked before found() can change any realm data.
        // The enclosing monitor prevents readers or other mutations from observing partial state.
        Kingdom kingdom = found(founder, kingdomName, townName, liveTownHall);
        ColonyBinding binding = new ColonyBinding(kingdom.firstTownId(), colony, liveTownHall);
        colonyBindings.put(binding.townId(), binding);
        colonyTowns.put(colony, binding.townId());
        return kingdom;
    }

    /**
     * Binds the founder's existing first town and explicitly migrates its anchor to the actual
     * town hall. Retrying the same mapping is a no-op. A moved hall may be refreshed for the same
     * colony after rechecking current ownership and location conflicts; changing colonies is denied.
     */
    public synchronized ColonyBinding attachColony(UUID actor, UUID liveColonyOwner,
                                                   int colonyId, Anchor liveTownHall) {
        Objects.requireNonNull(actor);
        Membership membership = memberships.get(actor);
        if (membership == null) {
            throw failure(Code.NOT_MEMBER, "You do not belong to a kingdom.");
        }
        if (membership.role() != Role.FOUNDER) {
            throw failure(Code.NOT_FOUNDER, "Only the founder can bind the first town to a colony.");
        }
        requireColonyOwner(actor, liveColonyOwner);
        ColonyKey colony = liveColonyKey(colonyId, liveTownHall);
        Town town = towns.get(kingdoms.get(membership.kingdomId()).firstTownId());
        ColonyBinding existing = colonyBindings.get(town.id());
        if (existing != null && existing.retired()) {
            throw failure(Code.COLONY_RETIRED, "This town's colony was deleted; its retired binding cannot be reused.");
        }
        if (existing != null && !existing.colony().equals(colony)) {
            throw failure(Code.TOWN_ALREADY_BOUND, "This town is already bound to a different colony.");
        }
        UUID boundTown = colonyTowns.get(colony);
        if (boundTown != null && colonyBindings.get(boundTown).retired()) {
            throw failure(Code.COLONY_RETIRED, "That colony ID belongs to a retired binding and cannot be reused.");
        }
        if (boundTown != null && !boundTown.equals(town.id())) {
            throw failure(Code.COLONY_ALREADY_BOUND, "That colony is already bound to another town.");
        }
        Chunk newChunk = Chunk.of(liveTownHall);
        UUID occupyingTown = townChunks.get(newChunk);
        if (occupyingTown != null && !occupyingTown.equals(town.id())) {
            throw failure(Code.LOCATION_CLAIMED, "The colony's town hall chunk contains another registered first town.");
        }
        if (existing != null && existing.townHall().equals(liveTownHall)) return existing;

        Town relocated = new Town(town.id(), town.kingdomId(), town.name(), liveTownHall);
        ColonyBinding binding = new ColonyBinding(town.id(), colony, liveTownHall);
        townChunks.remove(Chunk.of(town.anchor()), town.id());
        townChunks.put(newChunk, town.id());
        towns.put(town.id(), relocated);
        colonyBindings.put(town.id(), binding);
        colonyTowns.put(colony, town.id());
        return binding;
    }

    /**
     * Records a confirmed external colony deletion. IDs can be reused by MineColonies, so the
     * mapping and both indexes remain as a tombstone. Returns true only when state changed.
     */
    public synchronized boolean retireColony(String dimension, int colonyId) {
        UUID townId = colonyTowns.get(new ColonyKey(dimension, colonyId));
        if (townId == null) return false;
        ColonyBinding existing = colonyBindings.get(townId);
        if (existing.retired()) return false;
        colonyBindings.put(townId, new ColonyBinding(townId, existing.colony(), existing.townHall(), true));
        return true;
    }

    /** Only the kingdom founder may invite; invitations cannot replace another kingdom's invitation. */
    public synchronized Invitation invite(UUID actor, UUID invitee) {
        Objects.requireNonNull(actor);
        Objects.requireNonNull(invitee);
        Membership actorMembership = memberships.get(actor);
        if (actorMembership == null) {
            throw failure(Code.NOT_MEMBER, "You do not belong to a kingdom.");
        }
        if (actorMembership.role() != Role.FOUNDER) {
            throw failure(Code.NOT_FOUNDER, "Only the founder can invite players.");
        }
        requireUnassigned(invitee);
        if (invitations.containsKey(invitee)) {
            throw failure(Code.INVITATION_EXISTS, "That player already has a pending invitation.");
        }
        Invitation invitation = new Invitation(invitee, actorMembership.kingdomId());
        invitations.put(invitee, invitation);
        return invitation;
    }

    /** Consent is bound to both the accepting player UUID and the invited kingdom UUID. */
    public synchronized Kingdom accept(UUID player, UUID kingdomId) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(kingdomId);
        requireUnassigned(player);
        Invitation invitation = invitations.get(player);
        if (invitation == null) {
            throw failure(Code.NO_INVITATION, "You do not have a pending invitation.");
        }
        if (!invitation.kingdomId().equals(kingdomId)) {
            throw failure(Code.WRONG_INVITATION, "Your invitation is for a different kingdom.");
        }
        Kingdom kingdom = kingdoms.get(kingdomId);
        if (kingdom == null) {
            throw failure(Code.UNKNOWN_KINGDOM, "That kingdom does not exist.");
        }
        Map<UUID, Role> updatedMembers = new LinkedHashMap<>(kingdom.members());
        updatedMembers.put(player, Role.MEMBER);
        Kingdom updated = new Kingdom(kingdom.id(), kingdom.name(), kingdom.founder(),
                kingdom.firstTownId(), updatedMembers);
        kingdoms.put(kingdomId, updated);
        memberships.put(player, new Membership(kingdomId, Role.MEMBER));
        invitations.remove(player);
        return updated;
    }

    /** Clears only the requesting player's pending invitation; the server adapter supplies their UUID. */
    public synchronized Invitation decline(UUID player) {
        Objects.requireNonNull(player);
        Invitation invitation = invitations.remove(player);
        if (invitation == null) {
            throw failure(Code.NO_INVITATION, "You do not have a pending invitation.");
        }
        return invitation;
    }

    public synchronized Optional<Kingdom> kingdom(UUID id) { return Optional.ofNullable(kingdoms.get(id)); }
    public synchronized Optional<Town> town(UUID id) { return Optional.ofNullable(towns.get(id)); }
    public synchronized Optional<Membership> membership(UUID player) { return Optional.ofNullable(memberships.get(player)); }
    public synchronized Optional<Invitation> invitation(UUID player) { return Optional.ofNullable(invitations.get(player)); }
    public synchronized Optional<ColonyBinding> colonyBinding(UUID townId) { return Optional.ofNullable(colonyBindings.get(townId)); }
    public synchronized Optional<Town> townForColony(String dimension, int colonyId) {
        return Optional.ofNullable(colonyTowns.get(new ColonyKey(dimension, colonyId))).map(towns::get);
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(new ArrayList<>(kingdoms.values()), new ArrayList<>(towns.values()),
                new ArrayList<>(invitations.values()), new ArrayList<>(colonyBindings.values()));
    }

    /**
     * Rebuilds indexes only after validating the complete snapshot. Invalid data throws and must not
     * be replaced with an empty registry by the storage adapter.
     */
    public static RealmRegistry restore(Snapshot snapshot) {
        Objects.requireNonNull(snapshot);
        RealmRegistry restored = new RealmRegistry();
        try {
            for (Kingdom kingdom : snapshot.kingdoms()) {
                requireStoredName(kingdom.name());
                requireSnapshot(restored.kingdoms.putIfAbsent(kingdom.id(), kingdom) == null,
                        "Duplicate kingdom UUID.");
                requireSnapshot(restored.kingdomNames.putIfAbsent(key(kingdom.name()), kingdom.id()) == null,
                        "Duplicate kingdom name.");
                requireSnapshot(kingdom.members().get(kingdom.founder()) == Role.FOUNDER,
                        "Founder membership is missing.");
                for (Map.Entry<UUID, Role> member : kingdom.members().entrySet()) {
                    requireSnapshot(member.getValue() != Role.FOUNDER || member.getKey().equals(kingdom.founder()),
                            "A kingdom has more than one founder.");
                    requireSnapshot(restored.memberships.putIfAbsent(member.getKey(),
                            new Membership(kingdom.id(), member.getValue())) == null,
                            "A player belongs to multiple kingdoms.");
                }
            }
            for (Town town : snapshot.towns()) {
                requireStoredName(town.name());
                validateAnchor(town.anchor());
                requireSnapshot(!restored.kingdoms.containsKey(town.id()), "Kingdom and town UUIDs overlap.");
                requireSnapshot(restored.towns.putIfAbsent(town.id(), town) == null, "Duplicate town UUID.");
                requireSnapshot(restored.townNames.putIfAbsent(key(town.name()), town.id()) == null,
                        "Duplicate town name.");
                requireSnapshot(restored.townChunks.putIfAbsent(Chunk.of(town.anchor()), town.id()) == null,
                        "Two towns occupy the same chunk.");
                Kingdom owner = restored.kingdoms.get(town.kingdomId());
                requireSnapshot(owner != null && owner.firstTownId().equals(town.id()),
                        "Town ownership does not match its kingdom's first town.");
            }
            for (Kingdom kingdom : restored.kingdoms.values()) {
                Town firstTown = restored.towns.get(kingdom.firstTownId());
                requireSnapshot(firstTown != null && firstTown.kingdomId().equals(kingdom.id()),
                        "Kingdom's first town is missing or belongs to another kingdom.");
            }
            for (ColonyBinding binding : snapshot.colonyBindings()) {
                ColonyKey actualKey = liveColonyKey(binding.colony().colonyId(), binding.townHall());
                requireSnapshot(binding.colony().equals(actualKey), "Colony dimension does not match its town hall.");
                Town town = restored.towns.get(binding.townId());
                requireSnapshot(town != null, "Colony binding refers to an unknown town.");
                requireSnapshot(town.anchor().equals(binding.townHall()), "Bound town anchor does not match its town hall.");
                requireSnapshot(restored.colonyBindings.putIfAbsent(binding.townId(), binding) == null,
                        "A town is bound to multiple colonies.");
                requireSnapshot(restored.colonyTowns.putIfAbsent(binding.colony(), binding.townId()) == null,
                        "A colony is bound to multiple towns.");
            }
            for (Invitation invitation : snapshot.invitations()) {
                requireSnapshot(restored.kingdoms.containsKey(invitation.kingdomId()),
                        "Invitation refers to an unknown kingdom.");
                requireSnapshot(!restored.memberships.containsKey(invitation.playerId()),
                        "An existing member has a pending invitation.");
                requireSnapshot(restored.invitations.putIfAbsent(invitation.playerId(), invitation) == null,
                        "A player has multiple invitations.");
            }
        } catch (RealmException ex) {
            if (ex.code() == Code.INVALID_SNAPSHOT) throw ex;
            throw failure(Code.INVALID_SNAPSHOT, "Invalid saved realm data: " + ex.getMessage());
        }
        return restored;
    }

    private void requireUnassigned(UUID player) {
        if (memberships.containsKey(player)) {
            throw failure(Code.ALREADY_MEMBER, "That player already belongs to a kingdom.");
        }
    }

    private static void requireColonyOwner(UUID actor, UUID liveColonyOwner) {
        if (!actor.equals(liveColonyOwner)) {
            throw failure(Code.NOT_COLONY_OWNER, "You must be the colony's current owner to bind it.");
        }
    }

    private static ColonyKey liveColonyKey(int colonyId, Anchor liveTownHall) {
        if (colonyId <= 0) throw failure(Code.INVALID_COLONY, "The colony ID must be positive.");
        validateAnchor(liveTownHall);
        return new ColonyKey(liveTownHall.dimension(), colonyId);
    }

    private UUID freshId() {
        UUID id;
        do { id = UUID.randomUUID(); } while (kingdoms.containsKey(id) || towns.containsKey(id));
        return id;
    }

    private static String cleanName(String name) {
        if (name == null) throw failure(Code.INVALID_NAME, "A name is required.");
        String clean = Normalizer.normalize(name, Normalizer.Form.NFKC).strip().replaceAll("(?U)\\s+", " ");
        if (clean.isEmpty() || clean.codePointCount(0, clean.length()) > 32
                || !clean.matches("[\\p{L}\\p{M}\\p{N} _'-]+")) {
            throw failure(Code.INVALID_NAME, "Names must have 1-32 letters, digits, spaces, apostrophes, underscores or hyphens.");
        }
        return clean;
    }

    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }

    private static void validateAnchor(Anchor anchor) {
        if (anchor == null || !anchor.dimension().matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) {
            throw failure(Code.INVALID_ANCHOR, "The town dimension identifier is invalid.");
        }
    }

    private static void requireStoredName(String name) {
        requireSnapshot(name.equals(cleanName(name)), "Saved names must be in canonical form.");
    }

    private static void requireSnapshot(boolean condition, String message) {
        if (!condition) throw failure(Code.INVALID_SNAPSHOT, "Invalid saved realm data: " + message);
    }

    private static RealmException failure(Code code, String message) { return new RealmException(code, message); }
}
