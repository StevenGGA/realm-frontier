package dev.realm.industry.mixin;

import com.minecolonies.core.entity.citizen.EntityCitizen;
import dev.realm.industry.colony.OperatorShiftPolicy;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = EntityCitizen.class, remap = false)
public abstract class CitizenHungerShiftMixin {
    @Redirect(method = "decreaseIdleSaturation", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;isNight()Z"), require = 1, allow = 1, remap = false)
    private boolean realmindustry$shiftHungerTime(Level level) {
        return OperatorShiftPolicy.isNightShift((EntityCitizen) (Object) this)
                ? OperatorShiftPolicy.shiftedIsNight(level) : level.isNight();
    }
}
