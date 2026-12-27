package dev.realm.industry.colony;

import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

public final class OperatorHutBlockEntity extends TileEntityColonyBuilding {
    public OperatorHutBlockEntity(BlockPos pos, BlockState state) {
        super(ColonyRegistry.WORKSHOP_ENTITY.get(), pos, state);
        registryName = ColonyRegistry.WORKSHOP_ID;
    }
}
