package dev.realm.industry;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.entity.ai.JobStatus;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import dev.realm.industry.colony.OperatorWorkshop;
import dev.realm.industry.colony.PressOperatorJob;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;

/** Fail-closed checks against current server data; a nearby entity by itself never authorizes production. */
public final class WorkerBinding {
    private WorkerBinding() {}

    /** Release only the exact job owning this machine; safe when invoked repeatedly during block removal. */
    public static void release(ServerLevel level, BlockPos pos, int colonyId, int citizenId) {
        if (colonyId <= 0 || citizenId <= 0) return;
        IColony colony = IColonyManager.getInstance().getColonyByWorld(colonyId, level);
        if (colony == null || !colony.getDimension().equals(level.dimension())) return;
        ICitizenData citizen = colony.getCitizenManager().getCivilian(citizenId);
        if (citizen == null || !(citizen.getJob() instanceof PressOperatorJob job) || !job.matches(level, pos)) return;
        if (job.getWorkModule() != null && job.getWorkModule().hasAssignedCitizen(citizen)) {
            job.getWorkModule().removeCitizen(citizen);
        } else {
            citizen.setJob(null);
        }
    }

    public static boolean canManage(ServerLevel level, BlockPos pos, Player player) {
        if (player.level() != level || !player.isAlive() || player.isSpectator() || !player.mayBuild()
            || player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > 64) return false;
        IColony territory = IColonyManager.getInstance().getColonyByPosFromWorld(level, pos);
        if (territory != null && !territory.getPermissions().hasPermission(player, Action.MANAGE_HUTS)) return false;
        if (!(level.getBlockEntity(pos) instanceof StampingPressBlockEntity press)) return false;
        if (territory == null) return player.getUUID().equals(press.ownerId());
        if (press.colonyId() > 0) {
            IColony bound = IColonyManager.getInstance().getColonyByWorld(press.colonyId(), level);
            return bound != null && territory.getID() == bound.getID()
                && bound.getPermissions().hasPermission(player, Action.MANAGE_HUTS);
        }
        return true;
    }

    public static String status(ServerLevel level, BlockPos pos, int colonyId, int citizenId) {
        if (colonyId <= 0 || citizenId <= 0) return "unassigned";
        IColony colony = IColonyManager.getInstance().getColonyByWorld(colonyId, level);
        if (colony == null || !colony.getDimension().equals(level.dimension())) return "colony_missing";
        IColony territory = IColonyManager.getInstance().getColonyByPosFromWorld(level, pos);
        if (territory == null || territory.getID() != colonyId) return "wrong_assignment";
        if (!colony.isActive()) return "colony_inactive";
        ICitizenData citizen = colony.getCitizenManager().getCivilian(citizenId);
        if (citizen == null || citizen.isChild()) return "worker_missing";
        if (!(citizen.getJob() instanceof PressOperatorJob job) || !job.matches(level, pos)) return "wrong_assignment";
        if (!(job.getWorkBuilding() instanceof OperatorWorkshop hut) || hut.getColony() != colony
                || hut.getBuildingLevel() < 1 || !hut.isBuilt()
                || colony.getServerBuildingManager().getBuilding(hut.getID()) != hut
                || !level.hasChunkAt(hut.getID()) || !level.getBlockState(hut.getID()).is(dev.realm.industry.colony.ColonyRegistry.WORKSHOP_HUT.get())
                || job.getWorkModule() == null || !job.getWorkModule().hasAssignedCitizen(citizen)) return "workplace_missing";
        if (citizen.isPaused() || citizen.isAsleep() || citizen.getCitizenDiseaseHandler().isSick()
                || citizen.getCitizenDiseaseHandler().isHurt()) return "worker_unavailable";
        if (!(citizen.getEntity().orElse(null) instanceof EntityCitizen entity) || entity.level() != level
                || !entity.isAlive() || entity.isRemoved() || entity.isSleeping()) return "worker_not_loaded";
        if (!canReachPress(level, pos, entity)) return "worker_travelling";
        if (entity.getCitizenAI().getState() != CitizenAIState.WORKING || !citizen.isWorking()
                || citizen.getJobStatus() != JobStatus.WORKING || !job.hasRecentHeartbeat(level.getGameTime())) return "worker_not_working";
        return "working";
    }

    /** Travel can be authorized before the resident has reached the press or started its work heartbeat. */
    public static boolean canRunWarehouseRoute(ServerLevel level, BlockPos pos, int colonyId, int citizenId) {
        return switch (status(level, pos, colonyId, citizenId)) {
            case "working", "worker_travelling", "worker_not_working" -> true;
            default -> false;
        };
    }

    public static boolean canReachPress(ServerLevel level, BlockPos pos, Entity entity) {
        if (entity.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > 6.25) return false;
        var hit = level.clip(new ClipContext(entity.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }
}
