package mcc.live;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.WeakHashMap;
import mcc.b.Cultivation.Activity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Placement provenance is shared by players, separate per dimension, never sent to clients. */
final class GrowthLand extends SavedData {
    private final LongOpenHashSet placed = new LongOpenHashSet();
    private static final Factory<GrowthLand> FACTORY = new Factory<>(GrowthLand::new, (tag, registries) -> {
        var marks = new GrowthLand();
        for (long pos : tag.getLongArray("places")) marks.placed.add(pos);
        return marks;
    }, null);

    private static GrowthLand get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY,"mcc_growth_land");
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("places",placed.toLongArray());
        return tag;
    }

    private record Site(ResourceKey<Level> dim, BlockPos pos, Block block, long due) {}
    private record Visit(ResourceKey<Level> dim, BlockPos pos) {}
    private static final Map<ServerPlayer,ArrayDeque<Site>> pending = new WeakHashMap<>();
    private static final Map<ServerPlayer,Visit> locations = new WeakHashMap<>();

    static void place(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var land = get(level);
        var builder = event.getEntity() instanceof ServerPlayer p && Growth.eligible(p) ? p : null;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var snapshot : multi.getReplacedBlockSnapshots()) land.mark(level, builder, snapshot);
        } else land.mark(level, builder, event.getBlockSnapshot());
    }

    private void mark(ServerLevel level, ServerPlayer player, BlockSnapshot snapshot) {
        var state = snapshot.getCurrentState();
        if (state.isAir() || state.is(snapshot.getState().getBlock()) || state.canBeReplaced()) return;
        var pos = snapshot.getPos().immutable();
        // Credit a site once, even if somebody else tears it down and rebuilds after relog.
        if (!placed.add(pos.asLong())) return;
        setDirty();
        if (player == null || state.getCollisionShape(level,pos).isEmpty()) return;
        var queue = pending.computeIfAbsent(player,k -> new ArrayDeque<>());
        if (queue.size() < 32) queue.addLast(new Site(level.dimension(),pos,state.getBlock(),level.getGameTime()+100));
    }

    static void harvest(BlockDropsEvent event) {
        if (!(event.getBreaker() instanceof ServerPlayer p) || !Growth.eligible(p) || Mcc.casting()
                || event.getDrops().isEmpty()) return;
        var state = event.getState();
        if (!state.is(BlockTags.LOGS) && !state.is(BlockTags.BASE_STONE_OVERWORLD)
                && !state.is(BlockTags.BASE_STONE_NETHER) && !state.is(Tags.Blocks.ORES)) return;
        if (get(event.getLevel()).placed.contains(event.getPos().asLong())) return;
        Growth.activity(p,Activity.GATHER);
    }

    static void tick(ServerPlayer p) {
        var world = p.serverLevel();
        var queue = pending.get(p);
        while (queue != null && !queue.isEmpty() && queue.peekFirst().due() <= world.getGameTime()) {
            var job = queue.removeFirst();
            if (!world.dimension().equals(job.dim()) || !world.isLoaded(job.pos())
                    || !world.getBlockState(job.pos()).is(job.block())) continue;
            String mod = BuiltInRegistries.BLOCK.getKey(job.block()).getNamespace();
            Growth.activity(p,mod.equals("create") || mod.equals("ae2") ? Activity.MACHINE_WORK : Activity.BUILD);
        }
        if (queue != null && queue.isEmpty()) pending.remove(p);

        // Remember the starting biome without paying for spawning or standing still.
        var pos = p.blockPosition();
        var previous = locations.get(p);
        boolean moved = previous != null && previous.dim().equals(world.dimension());
        if (moved && previous.pos().distSqr(pos) < 64) return;
        if (!world.isLoaded(pos)) return;
        locations.put(p,new Visit(world.dimension(),pos));
        world.getBiome(pos).unwrapKey().ifPresent(biome -> {
            String key = "biome_" + biome.location();
            CompoundTag data = Mcc.data(p);
            if (data.getBoolean(key)) return;
            data.putBoolean(key,true);
            if (moved) Growth.activity(p,Activity.EXPLORE);
        });
    }
}
