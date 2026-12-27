package com.steven.realmcore;

import com.steven.realmcore.domain.WorldCalendar;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.File;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** One server-wide calendar, persisted in the Overworld independently of the realm registry. */
public final class RealmClockSavedData extends SavedData {
    public static final String FILE_NAME = "realmclock";
    private static final int SCHEMA_VERSION = 1;
    private WorldCalendar calendar;
    private long sourceGameTime;
    private MinecraftServer owner;

    private RealmClockSavedData(long elapsedTicks, long sourceGameTime) {
        if (sourceGameTime < 0 || elapsedTicks != sourceGameTime) {
            throw new IllegalArgumentException("Calendar ticks must equal nonnegative source game time");
        }
        this.calendar = new WorldCalendar(elapsedTicks);
        this.sourceGameTime = sourceGameTime;
    }

    public static RealmClockSavedData get(MinecraftServer server) {
        RealmSavedData.requireThread(server);
        long gameTime = server.overworld().getGameTime();
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE_NAME + ".dat");
        RealmClockSavedData data = server.overworld().getDataStorage()
                .computeIfAbsent(factory(file, gameTime), FILE_NAME);
        if (data.owner != null && data.owner != server) {
            throw new IllegalStateException("Calendar belongs to a different server");
        }
        // Only first attachment checks the saved checkpoint. During a live world tick the
        // calendar still exposes the previous completed tick until the native tickable observes it.
        if (data.owner == null && data.sourceGameTime != gameTime) {
            throw new IllegalStateException("Saved realmclock checkpoint does not match world game time: saved="
                    + data.sourceGameTime + ", world=" + gameTime + "; refusing to reset or catch up");
        }
        data.owner = server;
        return data;
    }

    static Factory<RealmClockSavedData> factory(Path file, long initialGameTime) {
        return new Factory<>(() -> {
            // DimensionDataStorage logs load errors and falls back to its factory. Never
            // replace an existing unreadable or invalid file with a fresh calendar.
            if (!Files.notExists(file)) {
                throw new IllegalStateException("Existing realmclock.dat could not be loaded; refusing an empty replacement: " + file);
            }
            RealmClockSavedData data = new RealmClockSavedData(initialGameTime, initialGameTime);
            data.setDirty();
            return data;
        }, RealmClockSavedData::load);
    }

    /** Observe exactly one completed physical tick, or an unchanged frozen world. */
    public void observeGameTime(long gameTime) {
        requireOwnerThread();
        if (gameTime != owner.overworld().getGameTime()) {
            throw new IllegalArgumentException("Calendar may only observe the current native world game time");
        }
        if (gameTime < 0) throw new IllegalArgumentException("World game time must be nonnegative");
        if (gameTime == sourceGameTime) return;
        if (sourceGameTime == Long.MAX_VALUE || gameTime != sourceGameTime + 1) {
            throw new IllegalArgumentException("Expected unchanged game time or one real tick: previous="
                    + sourceGameTime + ", observed=" + gameTime);
        }
        WorldCalendar next = calendar.advance(1);
        calendar = next;
        sourceGameTime = gameTime;
        setDirty();
    }

    public WorldCalendar.Snapshot snapshot() {
        requireOwnerThread();
        return calendar.snapshot();
    }

    private void requireOwnerThread() {
        if (owner == null) throw new IllegalStateException("Load calendar through RealmClockSavedData.get(server) before use");
        RealmSavedData.requireThread(owner);
    }

    public static RealmClockSavedData load(CompoundTag root, HolderLookup.Provider registries) {
        requireType(root, "schema", Tag.TAG_INT);
        if (root.getInt("schema") != SCHEMA_VERSION) {
            throw new IllegalArgumentException("Unsupported realmclock schema: " + root.getInt("schema"));
        }
        requireType(root, "elapsed_ticks", Tag.TAG_LONG);
        requireType(root, "source_game_time", Tag.TAG_LONG);
        return new RealmClockSavedData(root.getLong("elapsed_ticks"), root.getLong("source_game_time"));
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        long savedTime = saveCheckpoint();
        root.putInt("schema", SCHEMA_VERSION);
        root.putLong("elapsed_ticks", savedTime);
        root.putLong("source_game_time", savedTime);
        return root;
    }

    @Override
    public void save(File file, HolderLookup.Provider registries) {
        // A save can occur inside a world tick, before the common completed-tick boundary.
        // Even a just-saved (clean) clock must write the same checkpoint as native level.dat.
        if (saveCheckpoint() != sourceGameTime) setDirty();
        super.save(file, registries);
    }

    private long saveCheckpoint() {
        if (owner == null) return sourceGameTime;
        requireOwnerThread();
        long current = owner.overworld().getGameTime();
        if (current == sourceGameTime || sourceGameTime < Long.MAX_VALUE && current == sourceGameTime + 1) return current;
        throw new IllegalStateException("Cannot save a realmclock checkpoint across a world-time jump: saved="
                + sourceGameTime + ", world=" + current);
    }

    private static void requireType(CompoundTag root, String key, int type) {
        if (!root.contains(key, type)) throw new IllegalArgumentException("Missing or invalid realmclock field: " + key);
    }
}
