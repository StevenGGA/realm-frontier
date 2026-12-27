package com.steven.realmcore.mixin;

import com.steven.realmcore.NightSimulation;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Pinned vanilla 1.21.1 sleep-completion boundary. The public sleep-finished event
 * is too late to prevent vanilla waking sleepers and clearing weather.
 * This redirects no MineColonies code and must be revalidated on game updates.
 */
@Mixin(value = ServerLevel.class, remap = false)
public abstract class ServerLevelSleepMixin {
    @Redirect(
            method = "tick(Ljava/util/function/BooleanSupplier;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/players/SleepStatus;areEnoughDeepSleeping(ILjava/util/List;)Z"),
            require = 1,
            allow = 1,
            remap = false)
    private boolean realmcore$deferVanillaSleepCompletion(SleepStatus status, int percentage,
                                                         List<ServerPlayer> players) {
        boolean original = status.areEnoughDeepSleeping(percentage, players);
        return original && !NightSimulation.handleSleepReady((ServerLevel) (Object) this);
    }
}
