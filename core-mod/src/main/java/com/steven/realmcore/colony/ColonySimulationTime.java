package com.steven.realmcore.colony;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Per-colony settlement anchor in completed world ticks, never wall-clock milliseconds. */
public final class ColonySimulationTime {
    public static final String KEY = "realmcore:colony_simulation_time";
    private long lastActiveTick = -1;
    private final Tag malformed;
    private String error;

    private ColonySimulationTime(Tag malformed) { this.malformed = malformed; }

    public static ColonySimulationTime missing() { return new ColonySimulationTime(null); }

    public static ColonySimulationTime read(CompoundTag colony) {
        Tag value = colony.get(KEY);
        if (value == null) return missing();
        if (value instanceof CompoundTag tag && tag.contains("schema", Tag.TAG_INT)
                && tag.getInt("schema") == 1 && tag.contains("last_active_tick", Tag.TAG_LONG)
                && tag.getLong("last_active_tick") >= 0) {
            ColonySimulationTime state = missing();
            state.lastActiveTick = tag.getLong("last_active_tick");
            return state;
        }
        ColonySimulationTime state = new ColonySimulationTime(value.copy());
        state.error = "invalid colony simulation checkpoint schema or fields";
        return state;
    }

    /** Validate before any native colony simulation. A bad checkpoint is never silently reset. */
    public boolean validate(long completedTick) {
        if (error != null) return false;
        if (completedTick < 0 || (initialized() && lastActiveTick > completedTick)) {
            error = "colony simulation checkpoint is ahead of the completed world clock";
            return false;
        }
        return true;
    }

    public boolean initialized() { return lastActiveTick >= 0; }
    public long lastActiveTick() { return lastActiveTick; }
    public String error() { return error; }

    public void record(long completedTick) {
        if (!validate(completedTick)) throw new IllegalStateException(error);
        lastActiveTick = completedTick;
    }

    public void write(CompoundTag colony) {
        colony.remove(KEY);
        if (malformed != null) {
            // Native load/save wrappers catch exceptions. Preserve the exact bad field,
            // rather than throwing there and allowing an empty or stale fallback to win.
            colony.put(KEY, malformed.copy());
        } else if (initialized()) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("schema", 1);
            tag.putLong("last_active_tick", lastActiveTick);
            colony.put(KEY, tag);
        }
    }
}
