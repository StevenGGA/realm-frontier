package com.steven.realmcore.citizen;

/** Entity-local metadata; save callbacks never resolve a colony or load a chunk. */
public interface CitizenIdentityEntity {
    CitizenIdentityToken realmcore$getIdentityToken();
    void realmcore$setIdentityToken(CitizenIdentityToken token);
}
