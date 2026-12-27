package dev.realm.frontier.world;

import java.nio.file.Files;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

final class WorldStore extends SavedData {
    static final String NAME = "realm_frontier_world";
    final WorldLedger sim;
    private WorldStore(WorldLedger ledger) { sim=ledger; }
    static WorldStore get(MinecraftServer server) {
        if(!server.isSameThread()) throw new IllegalStateException("Server thread required");
        var world=server.overworld();
        return world.getDataStorage().computeIfAbsent(new Factory<>(()->{
            if(!Files.notExists(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME+".dat")))
                throw new IllegalStateException("Refusing to overwrite unreadable "+NAME+".dat");
            BlockPos start=world.getSharedSpawnPos();
            WorldStore fresh=new WorldStore(WorldLedger.fresh(world.getSeed(),start.getX(),start.getZ(),world.getGameTime()));
            fresh.setDirty();
            return fresh;
        },WorldStore::read),NAME);
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider) {
        tag.putInt("version",1);
        tag.putByteArray("ledger", LedgerCodec.encode(sim));
        return tag;
    }
    private static WorldStore read(CompoundTag tag,HolderLookup.Provider provider) {
        if(tag.getInt("version")!=1) throw new IllegalStateException("Unknown frontier schema");
        return new WorldStore(LedgerCodec.decode(tag.getByteArray("ledger")));
    }
}

