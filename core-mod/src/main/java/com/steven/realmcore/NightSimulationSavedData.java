package com.steven.realmcore;

import com.steven.realmcore.domain.NightPlan;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** Durable intent for one night; remaining work is derived from native world game time. */
public final class NightSimulationSavedData extends SavedData {
    public static final String FILE_NAME = "realmnight";
    private static final int SCHEMA_VERSION = 1;
    private NightPlan activePlan;
    private MinecraftServer owner;

    private NightSimulationSavedData(NightPlan plan) { this.activePlan = plan; }

    public static NightSimulationSavedData get(MinecraftServer server) {
        RealmSavedData.requireThread(server);
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE_NAME + ".dat");
        NightSimulationSavedData data = server.overworld().getDataStorage().computeIfAbsent(factory(file), FILE_NAME);
        if (data.owner != null && data.owner != server) throw new IllegalStateException("Night plan belongs to a different server");
        data.owner = server;
        return data;
    }

    static Factory<NightSimulationSavedData> factory(Path file) {
        return new Factory<>(() -> {
            if (!Files.notExists(file)) {
                throw new IllegalStateException("Existing realmnight.dat could not be loaded; refusing an empty replacement: " + file);
            }
            return new NightSimulationSavedData(null);
        }, NightSimulationSavedData::load);
    }

    public Optional<NightPlan> plan() {
        requireOwnerThread();
        return Optional.ofNullable(activePlan);
    }

    public boolean begin(NightPlan plan) {
        requireOwnerThread();
        Objects.requireNonNull(plan, "Night plan");
        if (activePlan != null) return false;
        activePlan = plan;
        setDirty();
        return true;
    }

    public boolean setAutomatic(UUID expectedId, boolean automatic) {
        requireOwnerThread();
        Objects.requireNonNull(expectedId, "Expected night plan id");
        if (activePlan == null || !activePlan.id().equals(expectedId) || activePlan.automatic() == automatic) return false;
        activePlan = activePlan.withAutomatic(automatic);
        setDirty();
        return true;
    }

    public boolean clear(UUID expectedId) {
        requireOwnerThread();
        Objects.requireNonNull(expectedId, "Expected night plan id");
        if (activePlan == null || !activePlan.id().equals(expectedId)) return false;
        activePlan = null;
        setDirty();
        return true;
    }

    private void requireOwnerThread() {
        if (owner == null) throw new IllegalStateException("Load night plan through NightSimulationSavedData.get(server) before use");
        RealmSavedData.requireThread(owner);
    }

    public static NightSimulationSavedData load(CompoundTag root, HolderLookup.Provider registries) {
        requireType(root, "schema", Tag.TAG_INT);
        if (root.getInt("schema") != SCHEMA_VERSION) throw new IllegalArgumentException("Unsupported realmnight schema: " + root.getInt("schema"));
        requireType(root, "has_plan", Tag.TAG_BYTE);
        byte present = root.getByte("has_plan");
        if (present != 0 && present != 1) throw new IllegalArgumentException("Invalid realmnight has_plan flag");
        if (present == 0) {
            if (root.contains("plan")) throw new IllegalArgumentException("Inactive realmnight contains a plan");
            return new NightSimulationSavedData(null);
        }
        requireType(root, "plan", Tag.TAG_COMPOUND);
        CompoundTag plan = root.getCompound("plan");
        UUID id = requireUuid(plan, "id");
        long startGame = requireLong(plan, "start_game_time");
        long startDay = requireLong(plan, "start_day_time");
        long targetGame = requireLong(plan, "target_game_time");
        long targetDay = requireLong(plan, "target_day_time");
        requireType(plan, "automatic", Tag.TAG_BYTE);
        byte automatic = plan.getByte("automatic");
        if (automatic != 0 && automatic != 1) throw new IllegalArgumentException("Invalid realmnight automatic flag");
        requireType(plan, "participants", Tag.TAG_LIST);
        ListTag participants = (ListTag) plan.get("participants");
        if (participants.isEmpty() || participants.getElementType() != Tag.TAG_COMPOUND) {
            throw new IllegalArgumentException("Night plan requires a nonempty compound participant list");
        }
        Set<UUID> ids = new HashSet<>();
        for (Tag raw : participants) {
            if (!ids.add(requireUuid((CompoundTag) raw, "player"))) throw new IllegalArgumentException("Duplicate night participant");
        }
        return new NightSimulationSavedData(new NightPlan(id, startGame, startDay, targetGame, targetDay, ids, automatic == 1));
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        if (owner != null) requireOwnerThread();
        root.putInt("schema", SCHEMA_VERSION);
        root.putBoolean("has_plan", activePlan != null);
        root.remove("plan");
        if (activePlan != null) {
            CompoundTag plan = new CompoundTag();
            plan.putUUID("id", activePlan.id());
            plan.putLong("start_game_time", activePlan.startGameTime());
            plan.putLong("start_day_time", activePlan.startDayTime());
            plan.putLong("target_game_time", activePlan.targetGameTime());
            plan.putLong("target_day_time", activePlan.targetDayTime());
            plan.putBoolean("automatic", activePlan.automatic());
            ListTag participants = new ListTag();
            activePlan.participants().stream().sorted().forEach(id -> {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("player", id);
                participants.add(entry);
            });
            plan.put("participants", participants);
            root.put("plan", plan);
        }
        return root;
    }

    private static void requireType(CompoundTag tag, String key, int type) {
        if (!tag.contains(key, type)) throw new IllegalArgumentException("Missing or invalid realmnight field: " + key);
    }
    private static long requireLong(CompoundTag tag, String key) {
        requireType(tag, key, Tag.TAG_LONG);
        return tag.getLong(key);
    }
    private static UUID requireUuid(CompoundTag tag, String key) {
        if (!tag.hasUUID(key)) throw new IllegalArgumentException("Missing or invalid realmnight UUID: " + key);
        return tag.getUUID(key);
    }
}
