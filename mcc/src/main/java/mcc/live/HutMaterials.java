package mcc.live;

import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.inventory.InventoryCitizen;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.util.ColonyUtils;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.minecolonies.core.entity.pathfinding.navigation.EntityNavigationUtils;
import com.minecolonies.core.tileentities.TileEntityRack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * One instance per Masons session. Called synchronously, both before walking
 * to the site and during the placement handler's last inventory check.
 * Only the native placement handler consumes carried goods / debits the order.
 */
public final class HutMaterials implements Masons.Materials {
    private static final System.Logger LOG = System.getLogger(HutMaterials.class.getName());
    private static final int BATCH = 8;
    private final ServerLevel level;
    private final IColony colony;
    private final BuildingBuilder lead;
    private final IBuilderWorkOrder order;
    private final Map<UUID, Trip> trips = new HashMap<>();
    private final LinkedHashSet<UUID> queue = new LinkedHashSet<>();
    private long lastScan = Long.MIN_VALUE;
    private int scans;
    private boolean stopped;

    private static final class Trip {
        InventoryCitizen pocket;
        Item item;
        BlockPos target, avoid;
        long retry, since, skipUntil, nextNotice, asked;
    }

    public HutMaterials(ServerLevel level, IColony colony, BuildingBuilder lead) {
        this.level = Objects.requireNonNull(level);
        this.colony = Objects.requireNonNull(colony);
        this.lead = Objects.requireNonNull(lead);
        this.order = Objects.requireNonNull(lead.getWorkOrder(), "A claimed lead order is required");
    }

    private boolean live(EntityCitizen who) {
        if (who == null || who.level() != level || !who.isAlive() || !who.isActive()
            || colony.getWorld() != level || lead.getColony() != colony || !lead.isBuilt() || lead.isDeconstructed()
            || order.getStage() != BuildingProgressStage.BUILD_SOLID || lead.getWorkOrder() != order
            || !lead.getID().equals(order.getClaimedBy()) || colony.getWorkManager().getWorkOrder(order.getID()) != order)
            return false;
        var data = who.getCitizenData();
        return data != null && data.getEntity().orElse(null) == who && !data.isPaused() && !data.isAsleep()
            && !data.isChild() && !data.getCitizenDiseaseHandler().isSick()
            && data.getJob() instanceof JobBuilder && data.getWorkBuilding() instanceof BuildingBuilder helper
            && helper != lead && helper.getColony() == colony && helper.isBuilt() && !helper.isDeconstructed()
            && !helper.hasWorkOrder() && helper.getNeededResources().isEmpty();
    }

    @Override
    public boolean prepare(EntityCitizen who, ItemStack unit) {
        if (stopped || !level.getServer().isSameThread() || unit == null || unit.isEmpty() || unit.getCount() != 1
            || !(unit.getItem() instanceof BlockItem block) || !Masons.stone.contains(block.getBlock())
            || !unit.getComponentsPatch().isEmpty() || !live(who)) return false;
        InventoryCitizen pocket = who.getInventoryCitizen();
        Trip trip = trips.computeIfAbsent(who.getUUID(), key -> new Trip());
        trip.pocket = pocket;
        long now = level.getGameTime();
        trip.asked = now;
        int empty = -1;
        for (int i = 0; i < pocket.getSlots(); i++) {
            ItemStack held = pocket.getStackInSlot(i);
            if (held.isEmpty()) {
                if (empty < 0) empty = i;
            } else if (ItemStack.isSameItemSameComponents(held, unit)) {
                trip.target = null;
                queue.remove(who.getUUID());
                return true;
            }
        }
        if (trip.item != unit.getItem()) {
            trip.item = unit.getItem();
            trip.target = trip.avoid = null;
            trip.retry = 0;
        }
        if (now < trip.retry) return false;
        if (empty < 0) return waitFor(who, trip, now, "背包无空位");
        // Masons polls a whole group on the same ticks. FIFO prevents the
        // first two callers from starving everybody else under that pattern.
        if (lastScan != now) {
            lastScan = now;
            scans = 0;
            queue.removeIf(id -> now - trips.get(id).asked > 20);
            trips.values().removeIf(t -> now - t.asked > 2400);
        }
        queue.add(who.getUUID());
        if (scans >= 2 || !queue.getFirst().equals(who.getUUID())) return false;
        queue.removeFirst();
        scans++;
        trip.retry = now + 16;
        if (!loaded(lead.getPosition()) || !level.getBlockState(lead.getPosition()).is(ModBlocks.blockHutBuilder)
            || colony.getServerBuildingManager().getBuilding(lead.getPosition()) != lead)
            return waitFor(who, trip, now, "主工小屋未加载");
        return collect(who, unit, trip, now, empty);
    }

    private boolean waitFor(EntityCitizen who, Trip t, long now, String reason) {
        queue.remove(who.getUUID());
        if (t.target != null) who.getNavigation().stop();
        t.target = null;
        t.retry = now + 40;
        if (now >= t.nextNotice) {
            LOG.log(System.Logger.Level.INFO, "[MCC-HUT] #" + order.getID() + " helper=" + who.getUUID()
                + " " + t.item + " " + reason + "，等待补料或由协作超时释放");
            t.nextNotice = now + 240;
        }
        return false;
    }

    private boolean loaded(BlockPos p) {
        var chunk = level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        return chunk != null && ColonyUtils.getOwningColony(chunk) == colony.getID() && level.getWorldBorder().isWithinBounds(p);
    }

    private boolean near(EntityCitizen who, BlockPos p) {
        Vec3 eye = who.getEyePosition(), center = Vec3.atCenterOf(p);
        if (eye.distanceToSqr(center) > 9 || Math.abs(who.getBlockY() - p.getY()) > 2
            || !loaded(new BlockPos(who.getBlockX(), p.getY(), p.getZ()))
            || !loaded(new BlockPos(p.getX(), p.getY(), who.getBlockZ()))) return false;
        var sight = level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
        return sight.getType() == HitResult.Type.MISS || sight.getBlockPos().equals(p);
    }

    // Use a walkable square beside the physical rack, never the lead hut's aggregate capability.
    private BlockPos stand(EntityCitizen who, BlockPos rack) {
        BlockPos best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int dy = -2; dy <= 1; dy++) {
                BlockPos feet = rack.relative(d).above(dy);
                if (!loaded(feet) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    || !level.isEmptyBlock(feet) || !level.isEmptyBlock(feet.above())) continue;
                double score = feet.distSqr(who.blockPosition());
                if (score < distance) { best = feet; distance = score; }
            }
        }
        return best;
    }

    // In 1.1.1420 getRequiredItemsAndAmount includes one predicate for the full
    // lead ledger line, in addition to keep stock, modules and delivery reservations.
    // Exempt exactly that one line because this transfer serves that same order.
    private long reserved(ItemStack unit, int needed) {
        long other = 0;
        boolean own = false;
        for (var rule : lead.getRequiredItemsAndAmount().entrySet()) {
            if (!rule.getKey().test(unit)) continue;
            int n = rule.getValue().getA();
            if (!own && n == needed && Boolean.TRUE.equals(rule.getValue().getB())) own = true;
            else other += Math.max(0, n);
        }
        if (!own) return Long.MAX_VALUE;
        long committed = 0;
        for (var r : lead.reservedStacksExcluding(null).entrySet())
            if (ItemStack.isSameItemSameComponents(r.getKey().getItemStack(), unit))
                committed += Math.max(0, r.getValue());
        return Math.max(other, committed);
    }

    private boolean collect(EntityCitizen who, ItemStack unit, Trip trip, long now, int empty) {
        var bucket = lead.getRequiredResources();
        if (bucket == null) return waitFor(who, trip, now, "主工尚无当前批次");
        var needs = lead.getNeededResources();
        int demand = 0, total = 0;
        for (var entry : bucket.getResourceMap().entrySet()) {
            var line = needs.get(entry.getKey());
            if (line == null || !ItemStack.isSameItemSameComponents(line.getItemStack(), unit)) continue;
            total = line.getAmount();
            demand = Math.min(entry.getValue(), total);
            break;
        }
        if (demand <= 0) return waitFor(who, trip, now, "本批无该材料额度");
        int mainHeld = 0;
        for (var d : lead.getAllAssignedCitizen())
            if (d.getWorkBuilding() == lead && d.getJob() instanceof JobBuilder)
                mainHeld += Masons.count(d.getInventory(), unit);
        // Leave one piece for the lead unless it is already in their hands.
        int mainReserve = mainHeld == 0 ? 1 : 0;
        demand -= mainHeld + mainReserve;
        for (Trip t : trips.values()) demand -= Masons.count(t.pocket, unit);
        if (demand <= 0) return waitFor(who, trip, now, "本批材料已由工人携带或预留");
        long keep = reserved(unit, total);
        if (keep == Long.MAX_VALUE) return waitFor(who, trip, now, "小屋预留量无法核对");

        // A stale or shared container registration must not grant access to another trade.
        var locations = new LinkedHashSet<>(lead.getContainers());
        for (var b : colony.getServerBuildingManager().getBuildings().values()) {
            if (b != lead) locations.removeAll(b.getContainers());
            if (locations.isEmpty()) break;
        }
        long stock = 0;
        TileEntityRack choice = null;
        int slot = -1;
        double best = Double.POSITIVE_INFINITY;
        for (BlockPos p : locations) {
            if (!loaded(p) || !(level.getBlockEntity(p) instanceof TileEntityRack rack) || rack.isRemoved()) continue;
            if (rack instanceof AbstractTileEntityColonyBuilding hut) {
                if (!p.equals(lead.getPosition()) || hut.getBuilding() != lead || hut.getColonyId() != colony.getID()) continue;
            } else if (rack.getClass() != TileEntityRack.class) continue;
            var source = rack.getInventory();
            int found = -1;
            for (int s = 0; s < source.getSlots(); s++) {
                var stack = source.getStackInSlot(s);
                if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, unit)) continue;
                stock += stack.getCount();
                if (found < 0) found = s;
            }
            if (found < 0 || p.equals(trip.avoid) && now < trip.skipUntil) continue;
            double score = near(who, p) ? -2 : p.equals(trip.target) ? -1 : who.blockPosition().distSqr(p);
            if (score < best) { best = score; choice = rack; slot = found; }
        }
        long spare = stock - keep - mainReserve;
        if (choice == null || spare <= 0) return waitFor(who, trip, now, "主工专属架缺料或余量受保护");
        BlockPos p = choice.getBlockPos();
        if (!near(who, p)) {
            if (!p.equals(trip.target)) { trip.target = p; trip.since = now; }
            BlockPos feet = stand(who, p);
            if (feet == null || now - trip.since >= 400) {
                trip.avoid = p; trip.skipUntil = now + 300;
                return waitFor(who, trip, now, "料架路径受阻");
            }
            EntityNavigationUtils.walkToPos(who, feet, 1, false, 1.0);
            return false;
        }
        if (trip.target != null) who.getNavigation().stop();
        trip.target = null;
        int limit = (int)Math.min(Math.min(spare, demand), BATCH);
        if (!live(who) || choice.isRemoved() || level.getBlockEntity(p) != choice
            || !move(choice, slot, trip.pocket, empty, unit, limit))
            return waitFor(who, trip, now, "库存变动，未取料");
        return true;
    }

    // Both handlers are MineColonies' own modifiable, single-slot implementations.
    // Simulate before debit, verify both deltas, restore the two slots on refusal.
    private boolean move(TileEntityRack rack, int slot, InventoryCitizen bag, int empty, ItemStack unit, int limit) {
        IItemHandlerModifiable source = rack.getInventory();
        if (!bag.getStackInSlot(empty).isEmpty() || limit < 1) return false;
        ItemStack before = source.getStackInSlot(slot).copy();
        if (before.isEmpty() || !ItemStack.isSameItemSameComponents(before, unit)) return false;
        int amount = Math.min(limit, before.getCount());
        ItemStack preview = source.extractItem(slot, amount, true);
        if (preview.getCount() != amount || !ItemStack.isSameItemSameComponents(preview, unit)
            || !bag.insertItem(empty, preview, true).isEmpty()) return false;
        boolean committed = false;
        try {
            ItemStack taken = source.extractItem(slot, amount, false);
            if (!ItemStack.matches(taken, preview) || !bag.insertItem(empty, taken, false).isEmpty()) return false;
            var left = source.getStackInSlot(slot);
            if (left.getCount() != before.getCount() - amount
                || !left.isEmpty() && !ItemStack.isSameItemSameComponents(left, unit)
                || !ItemStack.matches(bag.getStackInSlot(empty), preview)) return false;
            rack.setChanged();
            committed = true;
            return true;
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.ERROR, "[MCC-HUT] rack transfer failed #" + order.getID(), failure);
            return false;
        } finally {
            if (!committed) {
                stopped = true;
                bag.setStackInSlot(empty, ItemStack.EMPTY);
                source.setStackInSlot(slot, before);
                bag.markDirty();
                rack.setChanged();
                LOG.log(System.Logger.Level.WARNING, "[MCC-HUT] transfer rolled back, session stopped #" + order.getID());
            }
        }
    }
}
