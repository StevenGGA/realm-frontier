package dev.realm.industry.colony;

import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.interfaces.IRSComponentBlock;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.core.event.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleMenuProvider;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;

/** A hand-placed, single-block workshop with no Structurize blueprint. */
public final class OperatorHutBlock extends AbstractBlockHut<OperatorHutBlock> implements IRSComponentBlock {
    public OperatorHutBlock() { super(); }
    @Override public String getHutName() { return "operator_hut"; }
    @Override public ResourceLocation getRegistryName() { return ColonyRegistry.WORKSHOP_ID; }
    @Override public BuildingEntry getBuildingEntry() { return ColonyRegistry.WORKSHOP_BUILDING; }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (context.getLevel() instanceof ServerLevel level) {
            Player player = context.getPlayer();
            if (player == null) return null;

            BlockPos target = context.getClickedPos();
            var manager = IColonyManager.getInstance();
            var colony = manager.getColonyByPosFromWorld(level, target);
            if (colony == null) {
                player.displayClientMessage(Component.literal("请将工棚放在殖民地领地内。"), true);
                return null;
            }

            // The single-block marker skips blueprint suggestion and its ACCESS_HUTS check.
            BlockPos clicked = context.replacingClickedOnBlock() ? target : target.relative(context.getClickedFace().getOpposite());
            var clickedColony = clicked.equals(target) ? colony : manager.getColonyByPosFromWorld(level, clicked);
            if (!colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS)
                    || (clickedColony != null && !clickedColony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))) {
                player.displayClientMessage(Component.literal("你没有访问这座殖民地工棚的权限。"), true);
                return null;
            }

            // Validate the actual target, including when vanilla replaces the clicked block.
            if (!EventHandler.onBlockHutPlaced(level, player, this, target)) return null;
        }
        return super.getStateForPlacement(context);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new OperatorHutBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return type == ColonyRegistry.WORKSHOP_ENTITY.get()
                ? (world, pos, blockState, entity) -> ((OperatorHutBlockEntity) entity).tick() : null;
    }
    @Override public ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                                      Player player, InteractionHand hand, BlockHitResult hit) {
        openWorkshop(level, pos, player);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        openWorkshop(level, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
    private static void openWorkshop(Level level, BlockPos pos, Player player) {
        if (!(level instanceof ServerLevel server)) return;
        var colony = IColonyManager.getInstance().getColonyByPosFromWorld(server, pos);
        if (colony == null) {
            player.displayClientMessage(Component.literal("请将工棚放在殖民地领地内。"), true);
            return;
        }
        if (!colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS)) {
            player.displayClientMessage(Component.literal("你没有管理这座殖民地工棚的权限。"), true);
            return;
        }
        player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new OperatorHutMenu(id, inventory, pos),
                Component.literal("冲压工棚")), pos);
    }
}
