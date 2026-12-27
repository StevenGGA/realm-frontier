package com.steven.realmcore.mixin;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractCivilianEntity;
import com.minecolonies.core.colony.managers.CitizenManager;
import com.steven.realmcore.citizen.CitizenIdentityEntity;
import com.steven.realmcore.citizen.CitizenIdentityRecord;
import com.steven.realmcore.citizen.CitizenIdentityState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Required, bytecode-pinned hooks: never replace the native ID/UUID/duplicate guards. */
@Mixin(value = CitizenManager.class, remap = false)
public abstract class CitizenIdentityRegistrationMixin {
    @Redirect(method = "registerCivilian(Lcom/minecolonies/api/entity/citizen/AbstractCivilianEntity;)V",
            at = @At(value = "INVOKE", target = "Lcom/minecolonies/api/colony/ICitizenData;setEntity(Lcom/minecolonies/api/entity/citizen/AbstractCivilianEntity;)V"),
            require = 1, allow = 1, remap = false)
    private void realmcore$associateGeneration(ICitizenData data, AbstractCivilianEntity entity) {
        CitizenIdentityState state = ((CitizenIdentityRecord) data).realmcore$getIdentityState();
        CitizenIdentityEntity identity = (CitizenIdentityEntity) entity;
        if (!state.accepts(identity.realmcore$getIdentityToken())) {
            entity.remove(Entity.RemovalReason.DISCARDED);
            return;
        }
        identity.realmcore$setIdentityToken(state.token());
        state.associated();
        data.setEntity(entity);
        data.markDirty(0);
        data.getColony().markDirty();
    }

    @Redirect(method = "spawnCitizenOnPosition(Lcom/minecolonies/api/colony/ICitizenData;Lnet/minecraft/world/level/Level;ZLnet/minecraft/core/BlockPos;)Lcom/minecolonies/api/colony/ICitizenData;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),
            require = 1, allow = 1, remap = false)
    private boolean realmcore$stampNativeSpawn(Level world, Entity entity) {
        // This exact native spawn path has just created the entity for this registered
        // record. It runs before addFreshEntity/registerCivilian, unlike setEntity.
        AbstractCivilianEntity citizen = (AbstractCivilianEntity) entity;
        ICitizenData data = ((CitizenManager) (Object) this).getCivilian(citizen.getCivilianID());
        CitizenIdentityState state = data == null ? null : ((CitizenIdentityRecord) data).realmcore$getIdentityState();
        if (state == null || !state.valid() || !data.getUUID().equals(entity.getUUID())) {
            entity.remove(Entity.RemovalReason.DISCARDED);
            return false;
        }
        ((CitizenIdentityEntity) entity).realmcore$setIdentityToken(state.token());
        return world.addFreshEntity(entity);
    }
}
