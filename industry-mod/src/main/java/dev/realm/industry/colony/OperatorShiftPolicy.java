package dev.realm.industry.colony;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** Per-worker scheduling only. Never changes the world's sky, tick count or other jobs. */
public final class OperatorShiftPolicy {
    private OperatorShiftPolicy() {}

    public static boolean isNightShift(AbstractEntityCitizen citizen) {
        ICitizenData data = citizen.getCitizenData();
        if (data == null || !(data.getJob() instanceof PressOperatorJob job)
                || job.getCitizen() != data || !(job.getWorkBuilding() instanceof OperatorWorkshop hut)
                || !hut.isBuilt() || hut.getBuildingLevel() < 1 || !hut.isNightShift()
                || hut.getColony() != data.getColony() || hut.getColony().getWorld() != citizen.level()
                || data.getEntity().orElse(null) != citizen
                || hut.getColony().getServerBuildingManager().getBuilding(hut.getID()) != hut) return false;
        var module = job.getWorkModule();
        return module != null && module == hut.getModule(ColonyRegistry.OPERATOR_WORK)
                && module.hasAssignedCitizen(data);
    }

    public static long shiftedDayTime(Level level) {
        return (Math.floorMod(level.getDayTime(), 24_000L) + 12_000L) % 24_000L;
    }

    /**
     * Vanilla 1.21.1 Level.updateSkyBrightness/isNight, evaluated at the worker's shifted
     * time. Retains rain/thunder dimming and fixed-time dimension semantics; simply
     * negating isNight would misclassify storms. This model must be checked on updates.
     */
    public static boolean shiftedIsNight(Level level) {
        if (level.dimensionType().hasFixedTime()) return false;
        double rain = 1.0 - (double) (level.getRainLevel(1.0F) * 5.0F) / 16.0;
        double thunder = 1.0 - (double) (level.getThunderLevel(1.0F) * 5.0F) / 16.0;
        float angle = level.dimensionType().timeOfDay(shiftedDayTime(level));
        double light = 0.5 + 2.0 * Mth.clamp((double) Mth.cos(angle * (float) (Math.PI * 2)), -0.25, 0.25);
        return (int) ((1.0 - light * rain * thunder) * 11.0) >= 4;
    }
}
