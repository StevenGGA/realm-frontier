package dev.realm.industry.mixin;

import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.core.entity.citizen.citizenhandlers.CitizenSleepHandler;
import dev.realm.industry.colony.OperatorShiftPolicy;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = CitizenSleepHandler.class, remap = false)
public abstract class CitizenSleepShiftMixin {
    @Shadow @Final private AbstractEntityCitizen citizen;

    @Redirect(method = "shouldGoSleep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getDayTime()J"), require = 1, allow = 1, remap = false)
    private long realmindustry$shiftBedTime(Level level) {
        return OperatorShiftPolicy.isNightShift(citizen) ? OperatorShiftPolicy.shiftedDayTime(level) : level.getDayTime();
    }
}
