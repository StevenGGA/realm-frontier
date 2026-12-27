package dev.realm.industry.colony;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingWareHouse;
import dev.realm.industry.WorkerBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** Single-item trips between the press and registered, native warehouse racks. */
final class ColonyWarehouseLogistics {
    private static final int SEARCH_INTERVAL = 20;
    private static final int TRAVEL_TIMEOUT = 160;
    private static final int MAX_DISTANCE = 64;

    private RackTarget target;
    private BlockPos avoidedRack;
    private long avoidUntil;
    private long seekAt;
    private long travelUntil;
    private boolean delivering;

    void visit(ServerLevel level, IColony colony, AbstractEntityCitizen worker, BlockPos press,
               ItemStack item, int cargoSlot) {
        boolean deliver = cargoSlot >= 0;
        long now = level.getGameTime();
        if (deliver != delivering) {
            clearRoute();
            delivering = deliver;
        }
        if (target != null && now >= travelUntil) {
            avoidedRack = target.rackPos();
            avoidUntil = now + 4 * SEARCH_INTERVAL;
            clearRoute();
        }
        if (target == null) {
            if (now < seekAt) return;
            seekAt = now + SEARCH_INTERVAL;
            target = findTarget(level, colony, worker, press, item, deliver);
            if (target == null) {
                worker.getNavigation().stop();
                return;
            }
            travelUntil = now + TRAVEL_TIMEOUT;
        }
        if (!WorkerBinding.canReachPress(level, target.rackPos(), worker)) {
            if (worker.getNavigation().isDone()) {
                BlockPos stand = target.stand();
                worker.getNavigation().moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5, 1.0);
            }
            return;
        }
        worker.getNavigation().stop();
        AbstractTileEntityRack rack = liveRack(level, colony, target.warehouse(), target.rackPos());
        if (rack != null) {
            var cargo = worker.getInventoryCitizen();
            var storage = rack.getInventory();
            if (deliver) transfer(level, worker, cargo, cargoSlot, storage, item);
            else transfer(level, worker, storage, slotFor(storage, item), cargo, item);
        }
        clearRoute();
        seekAt = now + SEARCH_INTERVAL;
    }

    void clearRoute() {
        target = null;
        seekAt = 0;
    }

    private RackTarget findTarget(ServerLevel level, IColony colony, AbstractEntityCitizen worker, BlockPos press,
                                  ItemStack item, boolean deliver) {
        if (!deliver && !ItemHandlerHelper.insertItemStacked(worker.getInventoryCitizen(), item, true).isEmpty()) return null;
        RackTarget nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (var registered : colony.getServerBuildingManager().getWareHouses()) {
            if (!(registered instanceof BuildingWareHouse warehouse) || !warehouse.isBuilt() || warehouse.getBuildingLevel() < 1) continue;
            for (BlockPos pos : warehouse.getContainers()) {
                if (pos.distSqr(press) > MAX_DISTANCE * MAX_DISTANCE
                        || pos.equals(avoidedRack) && level.getGameTime() < avoidUntil) continue;
                AbstractTileEntityRack rack = liveRack(level, colony, warehouse, pos);
                if (rack == null) continue;
                var storage = rack.getInventory();
                if (deliver ? !ItemHandlerHelper.insertItemStacked(storage, item, true).isEmpty()
                            : slotFor(storage, item) < 0) continue;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos stand = pos.relative(side);
                    double distance = worker.distanceToSqr(stand.getCenter());
                    if (distance >= nearestDistance || !canStandAt(level, stand)) continue;
                    nearest = new RackTarget(warehouse, pos.immutable(), stand);
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    private static boolean canStandAt(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
            && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
            && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
    }

    private static AbstractTileEntityRack liveRack(ServerLevel level, IColony colony, BuildingWareHouse warehouse, BlockPos pos) {
        BlockPos anchor = warehouse.getPosition();
        if (warehouse.getColony() != colony || !warehouse.isBuilt() || warehouse.getBuildingLevel() < 1
                || !level.hasChunkAt(anchor) || !level.hasChunkAt(pos) || !warehouse.hasContainerPosition(pos) || pos.equals(anchor)
                || colony.getServerBuildingManager().getBuilding(anchor) != warehouse || warehouse.getTileEntity() == null
                || !(level.getBlockEntity(pos) instanceof AbstractTileEntityRack rack)) return null;
        var manager = IColonyManager.getInstance();
        return manager.getColonyByPosFromWorld(level, anchor) == colony && manager.getColonyByPosFromWorld(level, pos) == colony
            ? rack : null;
    }

    static int slotFor(IItemHandler inventory, ItemStack item) {
        for (int slot = 0; slot < inventory.getSlots(); ++slot) {
            if (ItemStack.isSameItemSameComponents(inventory.getStackInSlot(slot), item)) return slot;
        }
        return -1;
    }

    private static void transfer(ServerLevel level, AbstractEntityCitizen worker, IItemHandler source,
                                 int slot, IItemHandler destination, ItemStack item) {
        if (slot < 0 || !ItemStack.isSameItemSameComponents(source.getStackInSlot(slot), item)
                || !ItemHandlerHelper.insertItemStacked(destination, item, true).isEmpty()) return;
        ItemStack cargo = source.extractItem(slot, 1, false);
        ItemStack remainder = ItemHandlerHelper.insertItemStacked(destination, cargo, false);
        if (remainder.isEmpty()) return;
        ItemStack rollback = source.insertItem(slot, remainder, false);
        if (!rollback.isEmpty()) Containers.dropItemStack(level, worker.getX(), worker.getY(), worker.getZ(), rollback);
    }

    private record RackTarget(BuildingWareHouse warehouse, BlockPos rackPos, BlockPos stand) {}
}
