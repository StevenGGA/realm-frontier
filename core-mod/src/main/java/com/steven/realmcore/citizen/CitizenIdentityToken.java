package com.steven.realmcore.citizen;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Local entity metadata: missing legacy, valid generation, or preserved malformed data. */
public final class CitizenIdentityToken {
    public static final String KEY = "realmcore:citizen_generation";
    private final Tag value;
    private final UUID generation;

    private CitizenIdentityToken(Tag value, UUID generation) {
        this.value = value;
        this.generation = generation;
    }

    public static CitizenIdentityToken missing() { return new CitizenIdentityToken(null, null); }

    public static CitizenIdentityToken read(CompoundTag tag) {
        Tag value = tag.get(KEY);
        return new CitizenIdentityToken(value == null ? null : value.copy(),
                tag.hasUUID(KEY) ? tag.getUUID(KEY) : null);
    }

    public static CitizenIdentityToken of(UUID generation) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID(KEY, generation);
        return read(tag);
    }

    public boolean isMissing() { return value == null; }
    public UUID generation() { return generation; }

    public void write(CompoundTag tag) {
        if (value == null) tag.remove(KEY);
        else tag.put(KEY, value.copy());
    }
}
