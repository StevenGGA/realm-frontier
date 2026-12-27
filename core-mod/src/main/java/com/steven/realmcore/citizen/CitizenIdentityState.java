package com.steven.realmcore.citizen;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** A native citizen record's lifetime, independent of MineColonies' recycled ID/UUID. */
public final class CitizenIdentityState {
    public static final String LEGACY_KEY = "realmcore:citizen_legacy_identity";
    private final CitizenIdentityToken token;
    private boolean legacyAllowed;
    private final CompoundTag malformed;

    private CitizenIdentityState(CitizenIdentityToken token, boolean legacyAllowed, CompoundTag malformed) {
        this.token = token;
        this.legacyAllowed = legacyAllowed;
        this.malformed = malformed;
    }

    public static CitizenIdentityState fresh() {
        return new CitizenIdentityState(CitizenIdentityToken.of(UUID.randomUUID()), false, null);
    }

    public static CitizenIdentityState read(CompoundTag tag) {
        // Only records predating BOTH fields receive one legacy association. Partial or
        // malformed new metadata must survive saves unchanged and cannot authorize one.
        if (!tag.contains(CitizenIdentityToken.KEY) && !tag.contains(LEGACY_KEY)) {
            return new CitizenIdentityState(CitizenIdentityToken.of(UUID.randomUUID()), true, null);
        }
        CitizenIdentityToken token = CitizenIdentityToken.read(tag);
        if (token.generation() != null && tag.contains(LEGACY_KEY, Tag.TAG_BYTE)
                && (tag.getByte(LEGACY_KEY) == 0 || tag.getByte(LEGACY_KEY) == 1)) {
            return new CitizenIdentityState(token, tag.getBoolean(LEGACY_KEY), null);
        }
        CompoundTag preserved = new CompoundTag();
        for (String key : new String[]{CitizenIdentityToken.KEY, LEGACY_KEY}) {
            if (tag.contains(key)) preserved.put(key, tag.get(key).copy());
        }
        return new CitizenIdentityState(token, false, preserved);
    }

    public boolean valid() { return malformed == null; }
    public CitizenIdentityToken token() { return token; }
    public boolean accepts(CitizenIdentityToken entity) {
        return valid() && (entity.isMissing() ? legacyAllowed :
                token.generation().equals(entity.generation()));
    }

    public void associated() { legacyAllowed = false; }

    public void write(CompoundTag tag) {
        tag.remove(CitizenIdentityToken.KEY);
        tag.remove(LEGACY_KEY);
        if (malformed != null) {
            for (String key : malformed.getAllKeys()) tag.put(key, malformed.get(key).copy());
        } else {
            token.write(tag);
            tag.putBoolean(LEGACY_KEY, legacyAllowed);
        }
    }
}
