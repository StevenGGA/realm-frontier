package dev.realm.frontier.world;

import java.nio.file.Files;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** Separate save domain: legacy worlds can still use their ledger, but cannot opt into retroactive structures. */
final class SiteBook extends SavedData {
    private static final String NAME = "realm_frontier_sites";
    boolean fresh;
    transient boolean building;
    final Map<Integer, Site> sites = new HashMap<>();
    final Set<Long> edits = new HashSet<>();
    record Site(BlockPos plaza, UUID trader, UUID clerk, UUID builder, boolean built) {}

    static SiteBook get(ServerLevel level) {
        MinecraftServer server = level.getServer();
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(() -> {
            if (!Files.notExists(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat")))
                throw new IllegalStateException("Unreadable site register");
            return new SiteBook();
        }, SiteBook::load), NAME);
    }
    static long column(int x, int z) { return ((long)x << 32) | (z & 0xffffffffL); }
    static SiteBook load(CompoundTag tag, HolderLookup.Provider lookup) {
        if (tag.getInt("version") != 1) throw new IllegalStateException("Unknown civic site version");
        SiteBook book = new SiteBook();
        book.fresh = tag.getBoolean("fresh");
        for (long column : tag.getLongArray("edits")) book.edits.add(column);
        for (int i = 0; i < 6; i++) {
            String key = "site" + i;
            if (!tag.contains(key)) continue;
            CompoundTag t = tag.getCompound(key);
            if (!t.contains("pos") || !t.hasUUID("owner")) throw new IllegalStateException("Invalid site " + i);
            book.sites.put(i, new Site(BlockPos.of(t.getLong("pos")), uuid(t,"trader"), uuid(t,"clerk"),
                t.getUUID("owner"), t.getBoolean("built")));
        }
        return book;
    }
    private static UUID uuid(CompoundTag tag, String key) { return tag.hasUUID(key) ? tag.getUUID(key) : null; }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        tag.putInt("version", 1);
        tag.putBoolean("fresh", fresh);
        tag.putLongArray("edits", edits.stream().mapToLong(Long::longValue).toArray());
        sites.forEach((i, site) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("pos", site.plaza.asLong());
            t.putBoolean("built", site.built);
            t.putUUID("owner", site.builder);
            if (site.trader != null) t.putUUID("trader", site.trader);
            if (site.clerk != null) t.putUUID("clerk", site.clerk);
            tag.put("site" + i, t);
        });
        return tag;
    }
}
