package dev.realm.industry.colony;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.core.colony.jobs.AbstractJob;
import dev.realm.industry.StampingPressBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

/** The job and its actual workshop are serialized by MineColonies, including normal load/reassign lifecycle. */
public final class PressOperatorJob extends AbstractJob<PressOperatorAI, PressOperatorJob> {
    private BlockPos pressPos;
    private String pressDimension = "";
    private long lastWorkTick = -1;

    public PressOperatorJob(ICitizenData citizen) { super(citizen); }
    @Override public PressOperatorAI generateAI() { return new PressOperatorAI(this); }
    public BlockPos pressPos() { return pressPos; }
    public boolean matches(ServerLevel level, BlockPos pos) {
        return pos.equals(pressPos) && level.dimension().location().toString().equals(pressDimension);
    }
    public void bind(ServerLevel level, BlockPos pos) {
        pressPos = pos.immutable();
        pressDimension = level.dimension().location().toString();
        lastWorkTick = -1;
        getCitizen().markDirty(0);
    }
    public void heartbeat(long gameTime) { lastWorkTick = gameTime; }
    public void stopWorking() { lastWorkTick = -1; getCitizen().setWorking(false); }
    public boolean hasRecentHeartbeat(long gameTime) {
        return lastWorkTick >= 0 && gameTime >= lastWorkTick && gameTime - lastWorkTick <= 20;
    }
    @Override public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        if (pressPos != null) { tag.putLong("RealmPress", pressPos.asLong()); tag.putString("RealmDimension", pressDimension); }
        return tag;
    }
    @Override public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        super.deserializeNBT(provider, tag);
        pressPos = tag.contains("RealmPress") ? BlockPos.of(tag.getLong("RealmPress")) : null;
        pressDimension = tag.getString("RealmDimension");
        lastWorkTick = -1; // Fresh server AI work is mandatory after loading.
    }
    @Override public void onRemoval() {
        stopWorking();
        if (getColony().getWorld() instanceof ServerLevel level && pressPos != null && level.hasChunkAt(pressPos)
                && level.getBlockEntity(pressPos) instanceof StampingPressBlockEntity press
                && press.colonyId() == getColony().getID() && press.citizenId() == getCitizen().getId()) {
            press.assign(0, 0);
        }
        super.onRemoval();
    }
}
