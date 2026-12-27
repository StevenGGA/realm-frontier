package com.steven.realmcore.mixin;

import com.minecolonies.core.colony.CitizenData;
import com.steven.realmcore.citizen.CitizenIdentityRecord;
import com.steven.realmcore.citizen.CitizenIdentityState;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CitizenData.class, remap = false)
public abstract class CitizenIdentityRecordMixin implements CitizenIdentityRecord {
    @Unique private CitizenIdentityState realmcore$identity = CitizenIdentityState.fresh();

    @Override public CitizenIdentityState realmcore$getIdentityState() { return realmcore$identity; }

    @Inject(method = "deserializeNBT(Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/nbt/CompoundTag;)V",
            at = @At("HEAD"), require = 1, allow = 1, remap = false)
    private void realmcore$readIdentity(HolderLookup.Provider provider, CompoundTag tag, CallbackInfo callback) {
        realmcore$identity = CitizenIdentityState.read(tag);
    }

    @Inject(method = "serializeNBT(Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/CompoundTag;",
            at = @At("RETURN"), require = 1, allow = 1, remap = false)
    private void realmcore$writeIdentity(HolderLookup.Provider provider, CallbackInfoReturnable<CompoundTag> callback) {
        realmcore$identity.write(callback.getReturnValue());
    }
}
