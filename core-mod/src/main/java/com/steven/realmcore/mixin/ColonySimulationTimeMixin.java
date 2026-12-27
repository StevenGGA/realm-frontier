package com.steven.realmcore.mixin;

import com.minecolonies.core.colony.Colony;
import com.steven.realmcore.RealmClockSavedData;
import com.steven.realmcore.RealmCore;
import com.steven.realmcore.colony.ColonySimulationTime;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Pinned MineColonies clock adapter; retains its existing inactive-research policy. */
@Mixin(value = Colony.class, remap = false)
public abstract class ColonySimulationTimeMixin {
    @Unique private ColonySimulationTime realmcore$simulationTime = ColonySimulationTime.missing();
    @Unique private boolean realmcore$reportedClockError;

    @Inject(method = "read(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/HolderLookup$Provider;)V",
            at = @At("HEAD"), require = 1, allow = 1, remap = false)
    private void realmcore$readTime(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo callback) {
        realmcore$simulationTime = ColonySimulationTime.read(tag);
        realmcore$reportedClockError = false;
    }

    @Inject(method = "write(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/CompoundTag;",
            at = @At("RETURN"), require = 1, allow = 1, remap = false)
    private void realmcore$writeTime(CompoundTag tag, HolderLookup.Provider provider,
                                   CallbackInfoReturnable<CompoundTag> callback) {
        realmcore$simulationTime.write(callback.getReturnValue());
    }

    @Inject(method = "onWorldTick(Lnet/neoforged/neoforge/event/tick/LevelTickEvent$Pre;)V",
            at = @At("HEAD"), cancellable = true, require = 1, allow = 1, remap = false)
    private void realmcore$gateSimulation(LevelTickEvent.Pre event, CallbackInfo callback) {
        Colony colony = (Colony) (Object) this;
        if (event.getLevel() != colony.getWorld() || !(event.getLevel() instanceof ServerLevel level)) return;
        // NeoForge emits LevelTick.Pre even when ServerLevel skips physical simulation.
        // Native stepping and sprint set runsNormally for each real step as well.
        if (!level.getServer().tickRateManager().runsNormally()) {
            callback.cancel();
            return;
        }
        long now = RealmClockSavedData.get(level.getServer()).snapshot().elapsedTicks();
        if (!realmcore$simulationTime.validate(now)) {
            if (!realmcore$reportedClockError) {
                RealmCore.LOGGER.error("Colony {} simulation stopped: {}. Preserve the colony file and restore a matching checkpoint; no automatic reset.",
                        colony.getID(), realmcore$simulationTime.error());
                realmcore$reportedClockError = true;
            }
            callback.cancel();
            return;
        }
        if (!realmcore$simulationTime.initialized()) {
            // First trustworthy world-clock binding, including an inactive colony.
            // Old wall timestamps cannot reveal past simulated time and are not converted.
            realmcore$simulationTime.record(now);
            colony.markDirty();
        }
    }

    @Redirect(method = "worldTickSlow()Z", at = @At(value = "INVOKE",
            target = "Ljava/lang/System;currentTimeMillis()J"), require = 1, allow = 1, remap = false)
    private long realmcore$completedSimulationTick() {
        Colony colony = (Colony) (Object) this;
        long now = RealmClockSavedData.get(colony.getWorld().getServer()).snapshot().elapsedTicks();
        if (!realmcore$simulationTime.validate(now)) throw new IllegalStateException(realmcore$simulationTime.error());
        return now;
    }

    @Redirect(method = "worldTickSlow()Z", at = @At(value = "FIELD",
            target = "Lcom/minecolonies/core/colony/Colony;lastOnlineTime:J", opcode = Opcodes.GETFIELD, ordinal = 0),
            require = 1, allow = 1, remap = false)
    private long realmcore$hasSimulationAnchor(Colony colony) {
        // The native first read is only an initialization test. Tick zero is valid.
        return realmcore$simulationTime.initialized() ? 1 : 0;
    }

    @Redirect(method = "worldTickSlow()Z", at = @At(value = "FIELD",
            target = "Lcom/minecolonies/core/colony/Colony;lastOnlineTime:J", opcode = Opcodes.GETFIELD, ordinal = 1),
            require = 1, allow = 1, remap = false)
    private long realmcore$lastSimulationAnchor(Colony colony) {
        return realmcore$simulationTime.lastActiveTick();
    }

    @ModifyConstant(method = "worldTickSlow()Z", constant = @Constant(longValue = 3_600_000L),
            require = 1, allow = 1, remap = false)
    private long realmcore$oneSimulatedHour(long ignored) { return 72_000L; }

    @ModifyConstant(method = "worldTickSlow()Z", constant = @Constant(longValue = 1_000L),
            require = 1, allow = 1, remap = false)
    private long realmcore$ticksPerSecond(long ignored) { return 20L; }

    @Redirect(method = "worldTickSlow()Z", at = @At(value = "FIELD",
            target = "Lcom/minecolonies/core/colony/Colony;lastOnlineTime:J", opcode = Opcodes.PUTFIELD),
            require = 1, allow = 1, remap = false)
    private void realmcore$recordSimulationAnchor(Colony colony, long now) {
        // Runs after native building callbacks; mana and anchor share the colony NBT.
        // This preserves normal-save semantics, not atomic crash/exception settlement.
        realmcore$simulationTime.record(now);
        colony.markDirty();
    }
}
