package com.steven.realmcore.mixin;

import static com.minecolonies.api.util.constant.NbtTagConstants.TAG_CITIZEN;
import static com.minecolonies.api.util.constant.NbtTagConstants.TAG_COLONY_ID;

import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.steven.realmcore.citizen.CitizenIdentityEntity;
import com.steven.realmcore.citizen.CitizenIdentityToken;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * MineColonies 1.1.1420 can save a loaded citizen before its delayed initialization
 * attaches CitizenData. Native loading already retained its citizenId, but native
 * saving only writes that field when CitizenData is attached. Preserve the known
 * number without looking up a colony or loading chunks during an unload save.
 * Registration additionally validates a separately persisted generation token.
 */
@Mixin(value = EntityCitizen.class, remap = false)
public abstract class CitizenIdentitySaveMixin implements CitizenIdentityEntity {
    @Unique private CitizenIdentityToken realmcore$token = CitizenIdentityToken.missing();

    @Override public CitizenIdentityToken realmcore$getIdentityToken() { return realmcore$token; }
    @Override public void realmcore$setIdentityToken(CitizenIdentityToken token) { realmcore$token = token; }

    @Inject(method = "readAdditionalSaveData(Lnet/minecraft/nbt/CompoundTag;)V",
            at = @At("HEAD"), require = 1, allow = 1, remap = false)
    private void realmcore$readGeneration(CompoundTag tag, CallbackInfo callback) {
        // Always reset from this load, including missing or malformed metadata.
        realmcore$token = CitizenIdentityToken.read(tag);
    }

    @Inject(method = "addAdditionalSaveData(Lnet/minecraft/nbt/CompoundTag;)V",
            at = @At("TAIL"), require = 1, allow = 1, remap = false)
    private void realmcore$preserveKnownCitizenId(CompoundTag tag, CallbackInfo callback) {
        EntityCitizen citizen = (EntityCitizen) (Object) this;
        if (!(citizen.level() instanceof ServerLevel)) return;
        realmcore$token.write(tag);
        if (tag.contains(TAG_CITIZEN)) return;
        int originalId = citizen.getCivilianID();
        if (originalId > 0 && tag.contains(TAG_COLONY_ID, Tag.TAG_INT) && tag.getInt(TAG_COLONY_ID) > 0) {
            tag.putInt(TAG_CITIZEN, originalId);
        }
    }
}
