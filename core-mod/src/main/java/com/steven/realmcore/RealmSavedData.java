package com.steven.realmcore;

import com.steven.realmcore.domain.RealmRegistry;
import com.steven.realmcore.domain.RealmRegistry.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;

/** One world-wide registry, owned by the server and stored in the Overworld. */
public final class RealmSavedData extends SavedData {
    public static final String FILE_NAME = "realmcore";
    private static final int SCHEMA_VERSION = 3;
    private final RealmRegistry registry;
    private final Set<UUID> starterClaims = new HashSet<>();
    private final Set<UUID> charterGrants = new HashSet<>();
    private MinecraftServer owner;

    private RealmSavedData(RealmRegistry registry) {
        this.registry = registry;
    }

    public static RealmSavedData get(MinecraftServer server) {
        requireThread(server);
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE_NAME + ".dat");
        // DimensionDataStorage swallows read/load failures. Never replace an existing
        // unreadable file with a new empty registry after that fallback.
        RealmSavedData data = server.overworld().getDataStorage().computeIfAbsent(factory(file), FILE_NAME);
        if (data.owner != null && data.owner != server) {
            throw new IllegalStateException("Registry belongs to a different server");
        }
        data.owner = server;
        return data;
    }

    static Factory<RealmSavedData> factory(Path file) {
        return new Factory<>(() -> {
            if (!Files.notExists(file)) {
                throw new IllegalStateException("Existing realmcore.dat could not be loaded; refusing an empty replacement: " + file);
            }
            return new RealmSavedData(new RealmRegistry());
        }, RealmSavedData::load);
    }

    public Kingdom found(UUID founder, String kingdomName, String townName, Anchor anchor) {
        requireOwnerThread();
        Kingdom result = registry.found(founder, kingdomName, townName, anchor);
        setDirty();
        return result;
    }

    public Invitation invite(UUID actor, UUID invitee) {
        requireOwnerThread();
        Invitation result = registry.invite(actor, invitee);
        setDirty();
        return result;
    }

    public Kingdom accept(UUID player, UUID kingdomId) {
        requireOwnerThread();
        Kingdom result = registry.accept(player, kingdomId);
        setDirty();
        return result;
    }

    public Invitation decline(UUID player) {
        requireOwnerThread();
        Invitation result = registry.decline(player);
        setDirty();
        return result;
    }

    public Kingdom foundWithColony(UUID founder, String kingdomName, String townName,
                                   UUID colonyOwner, int colonyId, Anchor townHall) {
        requireOwnerThread();
        Kingdom kingdom = registry.foundWithColony(founder, kingdomName, townName, colonyOwner, colonyId, townHall);
        setDirty();
        return kingdom;
    }

    public ColonyBinding attachColony(UUID actor, UUID colonyOwner, int colonyId, Anchor townHall) {
        requireOwnerThread();
        ColonyBinding binding = registry.attachColony(actor, colonyOwner, colonyId, townHall);
        setDirty();
        return binding;
    }

    public void retireColony(String dimension, int colonyId) {
        requireOwnerThread();
        if (registry.retireColony(dimension, colonyId)) setDirty();
    }

    public boolean starterClaimed(UUID player) { return starterClaims.contains(player); }

    /** At-most-once delivery: persist the entitlement before changing the separately saved inventory. */
    public boolean claimStarterBeforeDelivery(UUID player) {
        requireOwnerThread();
        if (!starterClaims.add(player)) return false;
        persistEntitlement(data -> data.starterClaimed(player));
        return true;
    }

    public boolean charterGranted(UUID player) { return charterGrants.contains(player); }

    public boolean recordCharterGrantBeforeDelivery(UUID player) {
        requireOwnerThread();
        if (!charterGrants.add(player)) return false;
        persistEntitlement(data -> data.charterGranted(player));
        return true;
    }

    private void persistEntitlement(java.util.function.Predicate<RealmSavedData> verified) {
        setDirty();
        Path file = owner.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE_NAME + ".dat");
        try {
            Files.createDirectories(file.getParent());
            save(file.toFile(), owner.registryAccess());
            IOUtilities.waitUntilIOWorkerComplete();
            // Native async save logs IO errors rather than throwing them. Verify the committed claim.
            CompoundTag persisted = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("data");
            RealmSavedData checked = load(persisted, owner.registryAccess());
            if (!verified.test(checked)) throw new IOException("Committed starter entitlement was not present on disk");
        } catch (IOException | RuntimeException ex) {
            // Never re-arm in memory after an uncertain write. No item was delivered yet.
            throw new IllegalStateException("Starter entitlement could not be durably verified; no item delivered", ex);
        }
    }

    public Optional<ColonyBinding> colonyBinding(UUID townId) { return registry.colonyBinding(townId); }

    public Optional<Kingdom> kingdom(UUID id) { return registry.kingdom(id); }
    public Optional<Town> town(UUID id) { return registry.town(id); }
    public Optional<Membership> membership(UUID player) { return registry.membership(player); }
    public Optional<Invitation> invitation(UUID player) { return registry.invitation(player); }
    public Snapshot snapshot() { return registry.snapshot(); }

    static void requireThread(MinecraftServer server) {
        if (!server.isSameThread()) {
            throw new IllegalStateException("Realm operations must run on the Minecraft server thread");
        }
    }

    private void requireOwnerThread() {
        if (owner == null) throw new IllegalStateException("Load registry through RealmSavedData.get(server) before mutation");
        requireThread(owner);
    }

    public static RealmSavedData load(CompoundTag root, HolderLookup.Provider registries) {
        requireType(root, "schema", Tag.TAG_INT);
        int schema = root.getInt("schema");
        if (schema < 1 || schema > SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported realmcore schema: " + root.getInt("schema"));
        }
        List<Kingdom> kingdoms = new ArrayList<>();
        for (Tag raw : compounds(root, "kingdoms")) {
            CompoundTag tag = (CompoundTag) raw;
            Map<UUID, Role> members = new LinkedHashMap<>();
            for (Tag rawMember : compounds(tag, "members")) {
                CompoundTag member = (CompoundTag) rawMember;
                UUID player = uuid(member, "player");
                Role role = Role.valueOf(string(member, "role"));
                if (members.putIfAbsent(player, role) != null) {
                    throw new IllegalArgumentException("Duplicate serialized member: " + player);
                }
            }
            kingdoms.add(new Kingdom(uuid(tag, "id"), string(tag, "name"), uuid(tag, "founder"),
                    uuid(tag, "firstTown"), members));
        }
        List<Town> towns = new ArrayList<>();
        for (Tag raw : compounds(root, "towns")) {
            CompoundTag tag = (CompoundTag) raw;
            towns.add(new Town(uuid(tag, "id"), uuid(tag, "kingdom"), string(tag, "name"),
                    new Anchor(string(tag, "dimension"), integer(tag, "x"), integer(tag, "y"), integer(tag, "z"))));
        }
        List<Invitation> invitations = new ArrayList<>();
        for (Tag raw : compounds(root, "invitations")) {
            CompoundTag tag = (CompoundTag) raw;
            invitations.add(new Invitation(uuid(tag, "player"), uuid(tag, "kingdom")));
        }
        List<ColonyBinding> bindings = new ArrayList<>();
        if (schema >= 2) {
            for (Tag raw : compounds(root, "colonyBindings")) {
                CompoundTag tag = (CompoundTag) raw;
                String dimension = string(tag, "dimension");
                requireType(tag, "retired", Tag.TAG_BYTE);
                bindings.add(new ColonyBinding(uuid(tag, "town"), new ColonyKey(dimension, integer(tag, "colonyId")),
                        new Anchor(dimension, integer(tag, "x"), integer(tag, "y"), integer(tag, "z")), tag.getBoolean("retired")));
            }
        }
        RealmSavedData data = new RealmSavedData(RealmRegistry.restore(new Snapshot(kingdoms, towns, invitations, bindings)));
        if (schema >= 2) {
            for (Tag raw : compounds(root, "starterClaims")) {
                UUID player = uuid((CompoundTag) raw, "player");
                if (!data.starterClaims.add(player)) throw new IllegalArgumentException("Duplicate starter claim: " + player);
            }
        }
        if (schema >= 3) {
            for (Tag raw : compounds(root, "charterGrants")) {
                UUID player = uuid((CompoundTag) raw, "player");
                if (!data.charterGrants.add(player)) throw new IllegalArgumentException("Duplicate charter grant: " + player);
            }
        }
        if (schema < SCHEMA_VERSION) data.setDirty(); // Preserve all old records; new first-login entitlement remains available.
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        Snapshot snapshot = registry.snapshot();
        root.putInt("schema", SCHEMA_VERSION);
        ListTag kingdoms = new ListTag();
        for (Kingdom kingdom : snapshot.kingdoms()) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", kingdom.id());
            tag.putString("name", kingdom.name());
            tag.putUUID("founder", kingdom.founder());
            tag.putUUID("firstTown", kingdom.firstTownId());
            ListTag members = new ListTag();
            kingdom.members().forEach((player, role) -> {
                CompoundTag member = new CompoundTag();
                member.putUUID("player", player);
                member.putString("role", role.name());
                members.add(member);
            });
            tag.put("members", members);
            kingdoms.add(tag);
        }
        root.put("kingdoms", kingdoms);
        ListTag towns = new ListTag();
        for (Town town : snapshot.towns()) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", town.id());
            tag.putUUID("kingdom", town.kingdomId());
            tag.putString("name", town.name());
            tag.putString("dimension", town.anchor().dimension());
            tag.putInt("x", town.anchor().x());
            tag.putInt("y", town.anchor().y());
            tag.putInt("z", town.anchor().z());
            towns.add(tag);
        }
        root.put("towns", towns);
        ListTag invitations = new ListTag();
        for (Invitation invitation : snapshot.invitations()) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("player", invitation.playerId());
            tag.putUUID("kingdom", invitation.kingdomId());
            invitations.add(tag);
        }
        root.put("invitations", invitations);
        ListTag bindings = new ListTag();
        for (ColonyBinding binding : snapshot.colonyBindings()) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("town", binding.townId());
            tag.putInt("colonyId", binding.colony().colonyId());
            tag.putString("dimension", binding.colony().dimension());
            tag.putInt("x", binding.townHall().x());
            tag.putInt("y", binding.townHall().y());
            tag.putInt("z", binding.townHall().z());
            tag.putBoolean("retired", binding.retired());
            bindings.add(tag);
        }
        root.put("colonyBindings", bindings);
        ListTag claims = new ListTag();
        for (UUID player : starterClaims) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("player", player);
            claims.add(tag);
        }
        root.put("starterClaims", claims);
        ListTag grants = new ListTag();
        for (UUID player : charterGrants) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("player", player);
            grants.add(tag);
        }
        root.put("charterGrants", grants);
        return root;
    }

    private static void requireType(CompoundTag tag, String key, int type) {
        if (!tag.contains(key, type)) throw new IllegalArgumentException("Missing or invalid realmcore field: " + key);
    }
    private static String string(CompoundTag tag, String key) {
        requireType(tag, key, Tag.TAG_STRING);
        return tag.getString(key);
    }
    private static int integer(CompoundTag tag, String key) {
        requireType(tag, key, Tag.TAG_INT);
        return tag.getInt(key);
    }
    private static UUID uuid(CompoundTag tag, String key) {
        if (!tag.hasUUID(key)) throw new IllegalArgumentException("Missing or invalid realmcore UUID: " + key);
        return tag.getUUID(key);
    }
    private static ListTag compounds(CompoundTag tag, String key) {
        requireType(tag, key, Tag.TAG_LIST);
        ListTag list = (ListTag) tag.get(key);
        if (!list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND) {
            throw new IllegalArgumentException("Invalid compound list: " + key);
        }
        return list;
    }
}
