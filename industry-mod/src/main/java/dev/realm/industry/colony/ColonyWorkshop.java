package dev.realm.industry.colony;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.HiringMode;
import dev.realm.industry.StampingPressBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Explicit prototype setup, using real registered colony objects. No villagers or synthetic worker flags. */
public final class ColonyWorkshop {
    private ColonyWorkshop() {}

    public static OperatorWorkshop initialize(ServerLevel level, BlockPos pos, IColony colony) {
        if (!colony.getDimension().equals(level.dimension()) || !level.hasChunkAt(pos)
                || !(level.getBlockEntity(pos) instanceof OperatorHutBlockEntity hut)) {
            throw new IllegalArgumentException("请先在本殖民地放置冲压工棚。");
        }
        var existing = colony.getServerBuildingManager().getBuilding(pos);
        if (existing != null && !(existing instanceof OperatorWorkshop)) throw new IllegalArgumentException("此处已登记其他建筑。");
        hut.setColony(colony);
        var created = existing != null ? existing : colony.getServerBuildingManager().addNewBuilding(hut, level);
        if (!(created instanceof OperatorWorkshop workshop)) throw new IllegalArgumentException("殖民地未能登记此工棚。");
        hut.setBuilding(workshop);
        workshop.getModule(ColonyRegistry.OPERATOR_WORK).setHiringMode(HiringMode.MANUAL);
        if (workshop.getBuildingLevel() < 1 || !workshop.isBuilt()) {
            workshop.setBuildingLevel(1);
            workshop.onUpgradeComplete(null, 1);
        }
        workshop.markDirty();
        return workshop;
    }

    public static void assign(OperatorWorkshop workshop, ICitizenData citizen, StampingPressBlockEntity press) {
        if (!(press.getLevel() instanceof ServerLevel level) || workshop.getColony() != citizen.getColony()
                || !workshop.getColony().getDimension().equals(level.dimension())
                || workshop.getID().distSqr(press.getBlockPos()) > 256) throw new IllegalArgumentException("冲压机须距本殖民地的工棚 16 格以内。");
        IColony atPress = IColonyManager.getInstance().getColonyByPosFromWorld(level, press.getBlockPos());
        IColony atHut = IColonyManager.getInstance().getColonyByPosFromWorld(level, workshop.getID());
        if (atPress == null || atHut == null || atPress.getID() != workshop.getColony().getID()
                || atHut.getID() != workshop.getColony().getID())
            throw new IllegalArgumentException("冲压机和工棚都必须在本殖民地的领地内。");
        if (citizen.isChild() || citizen.getEntity().isEmpty() || !citizen.getEntity().get().isAlive())
            throw new IllegalArgumentException("请选择已加载且存活的成年居民。");
        if (citizen.getJob() != null) throw new IllegalArgumentException("该居民已有工作，请先在原工棚解除岗位。");
        if (press.colonyId() != 0 || press.citizenId() != 0) throw new IllegalArgumentException("请先解除冲压机的现有工人岗位。");
        var module = workshop.getModule(ColonyRegistry.OPERATOR_WORK);
        if (module.isFull() || !module.assignCitizen(citizen)) throw new IllegalArgumentException("工棚无法分配这名居民，请检查是否已有工人。");
        if (!(citizen.getJob() instanceof PressOperatorJob job)) throw new IllegalStateException("Unexpected registered job.");
        job.bind(level, press.getBlockPos());
        press.assign(citizen.getColony().getID(), citizen.getId());
        workshop.markDirty();
    }
}
