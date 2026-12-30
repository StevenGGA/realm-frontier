package mcc.live;

import com.minecolonies.api.colony.IColony;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

/**
 * Snapshot for the layout planner; call once per planning pass on the server thread.
 * The caller gets detached, inclusive world-space XZ rectangles, in site order.
 * Add the construction-tape margin at the consumer, before intersecting house footprints.
 * This is neither a world claim nor a filter on individual hut construction.
 */
public final class WestReservations {
    private WestReservations() {}

    public static List<int[]> plots(IColony c) {
        if (c == null || c.isRemote() || !(c.getWorld() instanceof ServerLevel level))
            return List.of();
        var server = level.getServer();
        if (!server.isSameThread())
            throw new IllegalStateException("Snapshot wonder plots on the server thread before planning");
        if (server.getLevel(level.dimension()) != level || !level.dimension().equals(c.getDimension()))
            return List.of();
        return surveyed(Dominion.snapshot(server, c));
    }

    // The ledger key already includes dimension and colony ID. Do not infer surveys
    // from the workshop position, the current builder order, or a client's view.
    static List<int[]> surveyed(CompoundTag ledger) {
        int nation = Dominion.country(ledger);
        if (nation < 0 || nation >= CivicWork.nationCount()) return List.of();
        List<int[]> result = new ArrayList<>(3);
        for (int i = 0; i < 3; i++) {
            String key = "survey" + i;
            if (!ledger.contains(key, Tag.TAG_LONG)) continue; // zero is a valid packed position
            BlockPos entrance = BlockPos.of(ledger.getLong(key));
            WonderPlan plan = WonderPlan.of(nation, i);
            int west = entrance.getX() - plan.width() / 2;
            int south = entrance.getZ();
            result.add(new int[] {west, south + 1 - plan.depth(), west + plan.width() - 1, south});
        }
        return List.copyOf(result);
    }
}
