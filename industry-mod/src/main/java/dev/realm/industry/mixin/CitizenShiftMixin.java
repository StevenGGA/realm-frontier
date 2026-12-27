package dev.realm.industry.mixin;

import com.minecolonies.api.util.WorldUtil;
import com.minecolonies.core.entity.ai.workers.CitizenAI;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import dev.realm.industry.colony.OperatorShiftPolicy;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Pinned MineColonies sleep scheduling boundary; all other native priorities remain intact. */
@Mixin(value = CitizenAI.class, remap = false)
public abstract class CitizenShiftMixin {
    @Shadow @Final private EntityCitizen citizen;

    @Redirect(method = "calculateNextState", at = @At(value = "INVOKE",
            target = "Lcom/minecolonies/api/util/WorldUtil;isPastTime(Lnet/minecraft/world/level/Level;I)Z"),
            require = 1, allow = 1, remap = false)
    private boolean realmindustry$shiftWakeTime(Level level, int threshold) {
        return OperatorShiftPolicy.isNightShift(citizen)
                ? OperatorShiftPolicy.shiftedDayTime(level) <= threshold : WorldUtil.isPastTime(level, threshold);
    }
}
