package com.steven.realmcore.mixin;

import com.steven.realmcore.NightSimulation;
import net.minecraft.server.ServerTickRateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe speed ownership at the native API boundary, including non-command callers. */
@Mixin(value = ServerTickRateManager.class, remap = false)
public abstract class ServerTickRateManagerMixin {
    @Inject(method = "requestGameToSprint(I)Z", at = @At("HEAD"), require = 1, allow = 1, remap = false)
    private void realmcore$onSprint(int ticks, CallbackInfoReturnable<Boolean> callback) {
        NightSimulation.onExternalSprint((ServerTickRateManager) (Object) this);
    }

    @Inject(method = "stopSprinting()Z", at = @At("HEAD"), require = 1, allow = 1, remap = false)
    private void realmcore$onStop(CallbackInfoReturnable<Boolean> callback) {
        NightSimulation.onExternalStop((ServerTickRateManager) (Object) this);
    }

    @Inject(method = "setTickRate(F)V", at = @At("HEAD"), require = 1, allow = 1, remap = false)
    private void realmcore$onRate(float rate, CallbackInfo callback) {
        NightSimulation.onExternalRate((ServerTickRateManager) (Object) this);
    }
}
