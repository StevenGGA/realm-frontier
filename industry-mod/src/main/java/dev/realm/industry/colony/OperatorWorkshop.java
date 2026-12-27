package dev.realm.industry.colony;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

public final class OperatorWorkshop extends AbstractBuilding {
    private boolean warehouseEnabled;
    private boolean nightShift;

    public OperatorWorkshop(IColony colony, BlockPos pos) { super(colony, pos); }
    @Override public String getSchematicName() { return "operator_hut"; }
    @Override public int getMaxBuildingLevel() { return 1; }
    public boolean isNightShift() { return nightShift; }
    void setNightShift(boolean enabled) {
        nightShift = enabled;
        markDirty();
    }
    public boolean isWarehouseEnabled() { return warehouseEnabled; }
    void setWarehouseEnabled(boolean enabled) {
        warehouseEnabled = enabled;
        markDirty();
    }

    @Override public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = super.serializeNBT(provider);
        tag.putBoolean("RealmWarehouseLogistics", warehouseEnabled);
        tag.putBoolean("RealmNightShift", nightShift);
        return tag;
    }

    @Override public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        super.deserializeNBT(provider, tag);
        warehouseEnabled = tag.getBoolean("RealmWarehouseLogistics");
        nightShift = tag.getBoolean("RealmNightShift"); // Missing in older saves: native day shift.
    }

    @Override public void calculateCorners() {
        // The prototype building is this one hut block; no absent blueprint should be requested from Structurize.
        setCorners(getPosition(), getPosition());
    }
    @Override public void safeUpdateTEDataFromSchematic() {
        // Reload the actual hut's one-block bounds, not data from an unavailable building blueprint.
        calculateCorners();
    }
    @Override public void asyncPrestigeRecalc() {
        // No decorative structure is supplied by this prototype, so it has no blueprint-derived prestige.
        getColony().getServerBuildingManager().clearPendingPrestigeCalc(this);
    }
}
