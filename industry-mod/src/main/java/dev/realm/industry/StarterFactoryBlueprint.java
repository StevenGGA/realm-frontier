package dev.realm.industry;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.core.event.EventHandler;
import com.simibubi.create.AllBlocks;
import dev.realm.industry.colony.ColonyRegistry;
import dev.realm.industry.colony.OperatorWorkshop;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/** Assembles only the supplied components, without clearing terrain or creating a worker. */
public final class StarterFactoryBlueprint extends Item {
    private static final String MESSAGE = "item.realmindustry.starter_factory_blueprint.";
    private static final BlockPos PRESS = new BlockPos(4, 0, 3);
    private static final BlockPos HUT = new BlockPos(4, 0, 1);
    private static final int WIDTH = 5;
    private static final int HEIGHT = 3;

    public StarterFactoryBlueprint(Properties properties) { super(properties); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable(MESSAGE + "layout"));
        lines.add(Component.translatable(MESSAGE + "materials"));
        lines.add(Component.translatable(MESSAGE + "next"));
    }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        // Own the complete placement transaction before ItemStack.useOn starts its snapshot capture.
        if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
        if (!(context.getLevel() instanceof ServerLevel level) || !(context.getPlayer() instanceof ServerPlayer player)
                || player.isFakePlayer() || !player.isAlive() || player.isSpectator() || !player.mayBuild()) {
            return InteractionResult.FAIL;
        }
        if (context.getClickedFace() != Direction.UP) return fail(player, "layout");

        BlockPos origin = context.getClickedPos().above();
        if (!level.hasChunkAt(origin)) return fail(player, "site");
        var colonies = IColonyManager.getInstance();
        IColony colony = colonies.getColonyByPosFromWorld(level, origin);
        if (colony == null || !permitsFactory(colony, player)) return fail(player, "permission");

        // Include the foundations and the air reserved for the resident, wheel and access path.
        for (BlockPos cell : BlockPos.betweenClosed(origin.below(), origin.offset(WIDTH - 1, HEIGHT - 1, WIDTH - 1))) {
            if (level.isOutsideBuildHeight(cell) || !level.hasChunkAt(cell) || !level.getWorldBorder().isWithinBounds(cell)) {
                return fail(player, "site");
            }
            if (!level.mayInteract(player, cell) || colonies.getColonyByPosFromWorld(level, cell) != colony) {
                return fail(player, "permission");
            }
            BlockState state = level.getBlockState(cell);
            if (cell.getY() < origin.getY() ? !state.isFaceSturdy(level, cell, Direction.UP) : !state.isAir()) {
                return fail(player, "site");
            }
        }
        AABB space = new AABB(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + WIDTH, origin.getY() + HEIGHT, origin.getZ() + WIDTH);
        if (!level.getEntities((Entity) null, space, Entity::isAlive).isEmpty()) return fail(player, "occupied");

        BlockPos hut = origin.offset(HUT);
        if (colony.getServerBuildingManager().getBuilding(hut) != null
                || !EventHandler.onBlockHutPlaced(level, player, ColonyRegistry.WORKSHOP_HUT.get(), hut)) {
            return fail(player, "permission");
        }
        List<InventoryCost> costs = costs(player.getInventory());
        if (costs == null) return fail(player, "materials");

        if (!place(level, player, colony, origin, stack, context, costs)) return fail(player, "blocked");
        player.displayClientMessage(Component.translatable(MESSAGE + "placed"), false);
        return InteractionResult.CONSUME;
    }

    private static boolean permitsFactory(IColony colony, ServerPlayer player) {
        var permissions = colony.getPermissions();
        return permissions.hasPermission(player, Action.MANAGE_HUTS)
                && permissions.hasPermission(player, Action.ACCESS_HUTS)
                && permissions.hasPermission(player, Action.PLACE_HUTS)
                && permissions.hasPermission(player, Action.PLACE_BLOCKS);
    }

    private static List<Placement> layout() {
        BlockState cobble = Blocks.COBBLESTONE.defaultBlockState();
        return List.of(
                new Placement(new BlockPos(1, 0, 1), cobble),
                new Placement(new BlockPos(0, 1, 1), cobble), new Placement(new BlockPos(2, 1, 1), cobble),
                new Placement(new BlockPos(1, 1, 0), cobble), new Placement(new BlockPos(0, 2, 1), cobble),
                new Placement(new BlockPos(2, 2, 1), cobble), new Placement(new BlockPos(1, 2, 0), cobble),
                new Placement(new BlockPos(1, 2, 2), cobble),
                new Placement(new BlockPos(1, 1, 2), AllBlocks.WATER_WHEEL.getDefaultState()
                        .setValue(BlockStateProperties.FACING, Direction.EAST)),
                new Placement(new BlockPos(2, 1, 2), onXAxis(AllBlocks.LARGE_COGWHEEL.getDefaultState())),
                new Placement(new BlockPos(2, 0, 3), onXAxis(AllBlocks.COGWHEEL.getDefaultState())),
                new Placement(new BlockPos(3, 0, 3), onXAxis(AllBlocks.SHAFT.getDefaultState())),
                new Placement(PRESS, RealmIndustry.STAMPING_PRESS.get().defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)),
                new Placement(HUT, ColonyRegistry.WORKSHOP_HUT.get().defaultBlockState()),
                new Placement(new BlockPos(1, 1, 1), Fluids.FLOWING_WATER.getFlowing(8, true).createLegacyBlock()),
                new Placement(new BlockPos(1, 2, 1), Blocks.WATER.defaultBlockState()));
    }

    private static BlockState onXAxis(BlockState state) { return state.setValue(BlockStateProperties.AXIS, Direction.Axis.X); }

    private static boolean place(ServerLevel level, ServerPlayer player, IColony colony, BlockPos origin, ItemStack blueprint,
                                 UseOnContext context, List<InventoryCost> costs) {
        if (level.captureBlockSnapshots || !level.capturedBlockSnapshots.isEmpty()) return false;
        List<Placement> placements = layout();
        List<BlockSnapshot> snapshots = new ArrayList<>(placements.size());
        BlockPos hut = origin.offset(HUT);
        var buildings = colony.getServerBuildingManager();
        boolean accepted = false;
        try {
            level.captureBlockSnapshots = true;
            try {
                for (Placement placement : placements) {
                    if (!level.setBlock(origin.offset(placement.offset()), placement.state(), Block.UPDATE_ALL)) return false;
                }
            } finally {
                level.captureBlockSnapshots = false;
                snapshots.addAll(level.capturedBlockSnapshots);
                level.capturedBlockSnapshots.clear();
            }
            // Give block protection listeners the actual new state and the old snapshot of every changed block.
            for (BlockSnapshot snapshot : snapshots) {
                if (EventHooks.onBlockPlace(player, snapshot, Direction.UP)) return false;
            }
            for (Placement placement : placements) {
                if (level.getBlockState(origin.offset(placement.offset())) != placement.state()) return false;
            }
            if (player.getItemInHand(context.getHand()) != blueprint || blueprint.isEmpty()
                    || costs.stream().anyMatch(cost -> !cost.available(player.getInventory()))) return false;

            // Apply normal ownership and hut registration only after the entire placement was permitted.
            finishPlacement(level, player, origin.offset(PRESS), RealmIndustry.STAMPING_PRESS_ITEM.get());
            finishPlacement(level, player, hut, ColonyRegistry.WORKSHOP_ITEM.get());
            if (!(buildings.getBuilding(hut) instanceof OperatorWorkshop)) return false;
            accepted = true;
        } finally {
            if (!accepted) {
                level.restoringBlockSnapshots = true;
                try {
                    if (buildings.getBuilding(hut) instanceof OperatorWorkshop workshop) {
                        buildings.removeBuilding(workshop, Set.of());
                    }
                    for (BlockSnapshot snapshot : snapshots.reversed()) snapshot.restore(Block.UPDATE_CLIENTS);
                } finally {
                    level.restoringBlockSnapshots = false;
                }
            }
        }

        for (BlockSnapshot snapshot : snapshots) {
            BlockPos pos = snapshot.getPos();
            BlockState state = level.getBlockState(pos);
            state.onPlace(level, pos, snapshot.getState(), false);
            level.markAndNotifyBlock(pos, level.getChunkAt(pos), snapshot.getState(), state, snapshot.getFlags(), 512);
        }
        for (InventoryCost cost : costs) cost.consume(player.getInventory());
        blueprint.shrink(1);
        player.getInventory().setChanged();
        return true;
    }

    private static void finishPlacement(ServerLevel level, ServerPlayer player, BlockPos pos, Item placedItem) {
        BlockState state = level.getBlockState(pos);
        state.getBlock().setPlacedBy(level, pos, state, player, new ItemStack(placedItem));
    }

    private static List<InventoryCost> costs(Inventory inventory) {
        List<InventoryCost> costs = new ArrayList<>();
        List<Item> equipment = List.of(RealmIndustry.STAMPING_PRESS_ITEM.get(), ColonyRegistry.WORKSHOP_ITEM.get(),
                AllBlocks.WATER_WHEEL.asItem(), AllBlocks.LARGE_COGWHEEL.asItem(), AllBlocks.COGWHEEL.asItem(),
                AllBlocks.SHAFT.asItem(), Items.WATER_BUCKET);
        for (Item item : equipment) {
            if (!addCost(inventory, costs, item, 1)) return null;
        }
        return addCost(inventory, costs, Items.COBBLESTONE, 8) ? costs : null;
    }

    private static boolean addCost(Inventory inventory, List<InventoryCost> costs, Item item, int remaining) {
        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.is(item)) continue;
            int count = Math.min(remaining, stack.getCount());
            costs.add(new InventoryCost(slot, item, count));
            remaining -= count;
        }
        return remaining == 0;
    }

    private static InteractionResult fail(ServerPlayer player, String reason) {
        player.displayClientMessage(Component.translatable(MESSAGE + reason), true);
        return InteractionResult.FAIL;
    }

    private record Placement(BlockPos offset, BlockState state) {}

    private record InventoryCost(int slot, Item item, int count) {
        boolean available(Inventory inventory) {
            ItemStack stack = inventory.getItem(slot);
            return stack.is(item) && stack.getCount() >= count;
        }

        void consume(Inventory inventory) {
            if (item == Items.WATER_BUCKET) inventory.setItem(slot, new ItemStack(Items.BUCKET));
            else inventory.getItem(slot).shrink(count);
        }
    }
}
