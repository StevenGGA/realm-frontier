package dev.realm.industry.colony;

import com.minecolonies.api.entity.ai.JobStatus;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIBasic;
import dev.realm.industry.StampingPressBlockEntity;
import dev.realm.industry.WorkerBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Called by the real citizen's MineColonies WORKING state, so sleep, eating and fleeing retain priority. */
public final class PressOperatorAI extends AbstractEntityAIBasic<PressOperatorJob, OperatorWorkshop> {
    private String lastProcessId;
    private final ColonyWarehouseLogistics logistics = new ColonyWarehouseLogistics();

    public PressOperatorAI(PressOperatorJob job) { super(job); }
    @Override public Class<OperatorWorkshop> getExpectedBuildingClass() { return OperatorWorkshop.class; }
    @Override public void tick() {
        BlockPos pos = job.pressPos();
        if (pos == null || !worker.isAlive() || worker.getCitizenData().isPaused()
                || !world.hasChunkAt(pos) || !job.matches(world, pos)
                || !(world.getBlockEntity(pos) instanceof StampingPressBlockEntity press)
                || press.isManualMode()
                || press.colonyId() != job.getColony().getID() || press.citizenId() != job.getCitizen().getId()
                || !(job.getWorkBuilding() instanceof OperatorWorkshop hut) || hut.getBuildingLevel() < 1
                || job.getWorkModule() == null || !job.getWorkModule().hasAssignedCitizen(job.getCitizen())) {
            logistics.clearRoute();
            job.stopWorking();
            worker.getNavigation().stop();
            job.getCitizen().setJobStatus(JobStatus.IDLE);
            return;
        }
        if (!press.processId().equals(lastProcessId)) {
            logistics.clearRoute();
            job.stopWorking();
            lastProcessId = press.processId();
        }
        dev.realm.industry.PressProcess process = press.process();
        if (process == null || !press.materialsMatchProcess()) {
            logistics.clearRoute(); job.stopWorking(); worker.getNavigation().stop();
            job.getCitizen().setJobStatus(JobStatus.IDLE);
            return;
        }
        int ironSlot = -1;
        if (hut.isWarehouseEnabled()) {
            if (!WorkerBinding.canRunWarehouseRoute(world, pos, press.colonyId(), press.citizenId())) {
                logistics.clearRoute();
                job.stopWorking();
                worker.getNavigation().stop();
                job.getCitizen().setJobStatus(JobStatus.IDLE);
                return;
            }
            ItemStack blank = new ItemStack(process.output());
            var inventory = worker.getInventoryCitizen();
            int blankSlot = ColonyWarehouseLogistics.slotFor(inventory, blank);
            ItemStack iron = new ItemStack(process.input());
            ironSlot = ColonyWarehouseLogistics.slotFor(inventory, iron);
            if (blankSlot >= 0 || ironSlot < 0 && press.inputCount() == 0 && press.outputCount() == 0) {
                job.stopWorking();
                job.getCitizen().setJobStatus(JobStatus.WORKING);
                logistics.visit(world, job.getColony(), worker, pos, blankSlot >= 0 ? blank : iron, blankSlot);
                return;
            }
        }
        logistics.clearRoute();
        // Exact Euclidean distance; the citizen must stand beside the press on a loaded, reachable block.
        if (!WorkerBinding.canReachPress(world, pos, worker)) {
            job.stopWorking();
            BlockPos stand = pos.relative(world.getBlockState(pos).getValue(dev.realm.industry.StampingPressBlock.HORIZONTAL_FACING).getClockWise());
            worker.getNavigation().moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5, 1.0);
            job.getCitizen().setJobStatus(JobStatus.WORKING);
            return;
        }
        worker.getNavigation().stop();
        worker.getLookControl().setLookAt(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        job.getCitizen().setWorking(true);
        job.getCitizen().setJobStatus(JobStatus.WORKING);
        job.heartbeat(world.getGameTime());
        if (hut.isWarehouseEnabled()) {
            if (press.outputCount() > 0) press.unloadToWorker(worker);
            else if (ironSlot >= 0 && press.inputCount() == 0) press.loadFromWorker(worker, ironSlot);
        }
        if (world.getGameTime() % 20 == 0) worker.swing(InteractionHand.MAIN_HAND);
    }
}
