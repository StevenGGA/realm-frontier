package com.steven.realmcore;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blockentities.interfaces.IBlueprintDataProviderBE;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.placement.handlers.placement.IPlacementHandler;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingConstructionModEvent;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.util.LoadOnlyStructureHandler;
import com.minecolonies.core.colony.workorders.WorkOrderBuilding;
import com.minecolonies.core.entity.ai.workers.util.ConstructionTapeHelper;
import com.minecolonies.api.blocks.ModBlocks;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Read-only blueprint inspection, then native completion without placing building materials. */
public final class ManualConstruction {
    public static final int MAX_VOLUME = 32_768;
    private static final int MAX_PENDING = 4;
    private static final int COOLDOWN_TICKS = 20;
    private static final double MAX_DISTANCE_SQUARED = 64;
    // These BE policies intentionally preserve player inventories. Native handlers compare structural
    // state/materials (including DO textures); blueprint inventories and cooking state are not materials.
    private static final Set<String> SUPPORTED_BLOCK_ENTITIES = Set.of(
            "minecolonies:colonybuilding", "minecolonies:warehouse", "minecolonies:rack",
            "domum_ornamentum:materially_retexturable", "minecraft:chest", "minecraft:campfire",
            "minecraft:furnace", "minecraft:bed");
    private static final Map<MinecraftServer, Requests> REQUESTS = new WeakHashMap<>();

    private ManualConstruction() {}

    public static void onServerStopped(ServerStoppedEvent event) {
        REQUESTS.remove(event.getServer());
    }

    /** True means queued, not passed. A final Chinese system message reports every outcome. */
    public static boolean request(ServerPlayer player, BlockPos hut, boolean finish) {
        MinecraftServer server = player.server;
        if (!server.isSameThread()) throw new IllegalStateException("Construction requests must originate on the server thread");
        try {
            IBuilding building = eligible(player, hut);
            Requests requests = REQUESTS.computeIfAbsent(server, ignored -> new Requests());
            long now = player.serverLevel().getGameTime();
            if (requests.pending.containsKey(player.getUUID())) throw rejected("上一项施工检查尚未结束。");
            if (requests.pending.size() >= MAX_PENDING) throw rejected("服务器已有四项施工检查，请稍后重试。");
            Long previous = requests.lastRequest.get(player.getUUID());
            if (previous != null && now - previous < COOLDOWN_TICKS) throw rejected("施工检查每秒最多一次，请稍后重试。");
            WorkOrderBuilding order = WorkOrderBuilding.create(WorkOrderType.BUILD, building);
            order.setColony(building.getColony());
            Request request = new Request(player.serverLevel(), hut.immutable(), building, order,
                    building.getStructurePack(), building.getBlueprintPath(), order.getRotationMirror(), finish);
            requests.pending.put(player.getUUID(), request);
            requests.lastRequest.put(player.getUUID(), now);
            player.sendSystemMessage(Component.literal("已受理施工检查，正在读取原生蓝图；检查不会补方块或扣材料。"));
            // Only resource loading is asynchronous. All world reads and every mutation stay in one
            // server callback, so moving blocks between incremental passes cannot fake completion.
            StructurePacks.getBlueprintFuture(order.getStructurePack(), order.getStructurePath(), request.level.registryAccess())
                    .orTimeout(20, TimeUnit.SECONDS)
                    .whenComplete((blueprint, failure) -> server.execute(() -> {
                        try {
                            if (failure != null || blueprint == null) throw rejected("原生蓝图读取失败或超时，请确认服务器已安装所选风格包。");
                            inspectAndComplete(player, request, blueprint);
                        } catch (Rejected rejection) {
                            tellRejected(player, rejection.getMessage());
                        } catch (Exception exception) {
                            RealmCore.LOGGER.error("Manual construction failed at {} for {}", hut, player.getUUID(), exception);
                            tellRejected(player, "检查或原生登记发生错误，请查看服务端日志；不会自动重试提交。");
                        } finally {
                            requests.pending.remove(player.getUUID(), request);
                        }
                    }));
            return true;
        } catch (Rejected rejection) {
            tellRejected(player, rejection.getMessage());
            return false;
        } catch (Exception exception) {
            RealmCore.LOGGER.error("Could not queue manual construction for {}", player.getUUID(), exception);
            Requests requests = REQUESTS.get(server);
            if (requests != null) requests.pending.remove(player.getUUID());
            tellRejected(player, "无法读取这座建筑的原生施工信息，请查看服务端日志。");
            return false;
        }
    }

    private static IBuilding eligible(ServerPlayer player, BlockPos hut) {
        ServerLevel level = player.serverLevel();
        if (player.server.getPlayerList().getPlayer(player.getUUID()) != player || !player.isAlive())
            throw rejected("施工者已离线或不在可施工状态。");
        if (player.distanceToSqr(hut.getCenter()) > MAX_DISTANCE_SQUARED) throw rejected("请站在建筑核心方块八格以内。");
        if (!level.hasChunkAt(hut)) throw rejected("建筑所在区块尚未加载。");
        IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(level, hut);
        if (colony == null || !colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS))
            throw rejected("需要本殖民地的建筑管理权限。");
        IBuilding building = colony.getServerBuildingManager().getBuilding(hut);
        if (building == null || !(level.getBlockState(hut).getBlock() instanceof AbstractBlockHut)
                || !(level.getChunkAt(hut).getBlockEntity(hut, LevelChunk.EntityCreationType.CHECK) instanceof AbstractTileEntityColonyBuilding tile)
                || tile.getBuilding() != building)
            throw rejected("这里不是已登记的原生建筑核心。");
        if (building.getBuildingLevel() != 0 || building.isBuilt())
            throw rejected("当前手工验收只支持未建成建筑从零级升到一级；已完成的建筑不会再次结算。");
        if (building.hasParent() || building.getMaxBuildingLevel() < 1)
            throw rejected("附属建筑或无等级建筑尚不支持独立手工验收。");
        if (colony.getWorkManager().getWorkOrders().values().stream().anyMatch(order -> hut.equals(order.getLocation())))
            throw rejected("这座建筑已有原生施工订单，请先在原生界面取消，避免与建筑工重复施工。");
        String path = building.getBlueprintPath();
        if (building.getStructurePack().isBlank() || path == null || !path.matches(".+[0-9]\\.blueprint"))
            throw rejected("缺少有效原生风格或分级蓝图，请先用建造工具选择蓝图。");
        return building;
    }

    private static void inspectAndComplete(ServerPlayer player, Request request, Blueprint blueprint) {
        long started = System.nanoTime();
        if (player.serverLevel() != request.level || eligible(player, request.hut) != request.building)
            throw rejected("读取蓝图期间建筑或维度发生变化，请重新检查。");
        IBuilding building = request.building;
        if (!request.pack.equals(building.getStructurePack()) || !request.path.equals(building.getBlueprintPath())
                || !request.rotation.equals(building.getTileEntity().getRotationMirror()))
            throw rejected("读取蓝图期间风格、蓝图或方向发生变化，请重新检查。");
        long volume = (long) blueprint.getSizeX() * blueprint.getSizeY() * blueprint.getSizeZ();
        if (volume <= 0 || volume > MAX_VOLUME) throw rejected("蓝图体积超出单次验收预算（最多 " + MAX_VOLUME + " 格）。");
        if (blueprint.getMissingMods() != null && blueprint.getMissingMods().length != 0
                || blueprint.getRequiredMods().stream().anyMatch(mod -> !ModList.get().isLoaded(mod)))
            throw rejected("蓝图依赖的模组不完整，不能验收。");
        if (blueprint.getEntities().length != 0) throw rejected("这份蓝图包含额外实体；实体匹配尚未支持，不能跳过验收。");
        if (blueprint.getFilePath() == null || !request.pack.equals(blueprint.getPackName()))
            throw rejected("蓝图来源信息不完整或与建筑风格不一致。");

        // Native rotation transforms block states, coordinates and structural BE data together.
        blueprint.setRotationMirror(request.rotation, request.level);
        LoadOnlyStructureHandler context = new LoadOnlyStructureHandler(request.level, request.hut, blueprint, request.rotation);
        if (!context.isReady()) throw rejected("蓝图变换尚未就绪。");
        BlockPos anchor = blueprint.getPrimaryBlockOffset();
        BlockPos origin = request.hut.subtract(anchor);
        BlockPos end = origin.offset(blueprint.getSizeX() - 1, blueprint.getSizeY() - 1, blueprint.getSizeZ() - 1);
        if (origin.getY() < request.level.getMinBuildHeight() || end.getY() >= request.level.getMaxBuildHeight()
                || !request.level.getWorldBorder().isWithinBounds(origin) || !request.level.getWorldBorder().isWithinBounds(end))
            throw rejected("蓝图超出世界边界或建筑高度。");
        for (int x = origin.getX() >> 4; x <= end.getX() >> 4; x++) {
            for (int z = origin.getZ() >> 4; z <= end.getZ() >> 4; z++) {
                if (!request.level.getChunkSource().hasChunk(x, z)) throw rejected("整栋建筑必须处于已加载区块内；请靠近后重试。");
            }
        }
        CompoundTag anchorTag = blueprint.getTileEntities()[anchor.getY()][anchor.getZ()][anchor.getX()];
        String targetPath = request.order.getStructurePath();
        String targetName = targetPath.substring(targetPath.lastIndexOf('/') + 1).replace(".blueprint", "");
        if (!(blueprint.getBlockState(anchor).getBlock() instanceof AbstractBlockHut)
                || blueprint.getBlockState(anchor).getBlock() != request.level.getBlockState(request.hut).getBlock()
                || anchorTag == null || !anchorTag.contains(IBlueprintDataProviderBE.TAG_BLUEPRINTDATA, Tag.TAG_COMPOUND)
                || !targetName.matches(".+[^0-9]1")
                || !anchorTag.getCompound(IBlueprintDataProviderBE.TAG_BLUEPRINTDATA)
                        .getString(IBlueprintDataProviderBE.TAG_SCHEMATIC_NAME).equals(targetName))
            throw rejected("蓝图缺少与本建筑对应的一级原生完工元数据。");

        validateTapePerimeter(request, request.building.getCorners().getA(), request.building.getCorners().getB());
        validateTapePerimeter(request, origin, end);
        int mismatches = 0;
        String firstMismatch = "";
        String firstMismatchStates = "";
        for (int y = 0; y < blueprint.getSizeY(); y++) {
            for (int z = 0; z < blueprint.getSizeZ(); z++) {
                for (int x = 0; x < blueprint.getSizeX(); x++) {
                    BlockPos local = new BlockPos(x, y, z);
                    BlockPos world = origin.offset(local);
                    var expected = blueprint.getBlockState(local);
                    CompoundTag tag = blueprint.getTileEntities()[y][z][x];
                    if (expected == null) throw rejected("蓝图含无法解析的方块状态。");
                    if (expected.getBlock() instanceof AbstractBlockHut && !local.equals(anchor))
                        throw rejected("蓝图含附属建筑核心，尚不支持连带验收。");
                    validateBlockEntityPolicy(request, local, world, anchor, tag);
                    // Mirroring can leave a blueprint's stored stair SHAPE inconsistent with its
                    // neighbours. Survival stairs derive that property from their surroundings.
                    // Recompute only this derived property; block, facing, half and waterlogging
                    // still have to match, and all neighbouring blueprint blocks are inspected too.
                    if (expected.getBlock() instanceof StairBlock) {
                        BlockState dryStair = Blocks.OAK_STAIRS.defaultBlockState()
                                .setValue(StairBlock.FACING, expected.getValue(StairBlock.FACING))
                                .setValue(StairBlock.HALF, expected.getValue(StairBlock.HALF));
                        BlockState derived = dryStair.updateShape(Direction.NORTH, request.level.getBlockState(world.north()), request.level, world, world.north());
                        expected = expected.setValue(StairBlock.SHAPE, derived.getValue(StairBlock.SHAPE));
                    }
                    if (!IPlacementHandler.doesWorldStateMatchBlueprintState(new BlockInfo(local, expected, tag), world, context)) {
                        mismatches++;
                        if (firstMismatch.isEmpty()) {
                            firstMismatch = world.toShortString() + "（需要 " + expected.getBlock().getName().getString() + "）";
                            firstMismatchStates = "expected=" + expected + " actual=" + request.level.getBlockState(world);
                        }
                    }
                }
            }
        }
        long micros = (System.nanoTime() - started) / 1000;
        RealmCore.LOGGER.info("MANUAL_CONSTRUCTION_INSPECT owner={} hut={} pack={} path={} volume={} mismatch={} micros={} finish={} first={}",
                player.getUUID(), request.hut, request.pack, request.order.getStructurePath(), volume, mismatches, micros, request.finish, firstMismatchStates);
        if (mismatches > 0) throw rejected("仍有 " + mismatches + " 处方块、方向或材质不匹配；第一处 " + firstMismatch + "。空气位置也必须留空。");
        if (!request.finish) {
            player.sendSystemMessage(Component.literal("检查完成：整栋一级蓝图已匹配，共检查 " + volume + " 格。可提交施工验收；提交时会重新核对整栋建筑。"));
            return;
        }
        // No tick boundary, queued task or asynchronous work occurs between this full scan and commit.
        complete(request, blueprint);
        player.sendSystemMessage(Component.literal("施工验收完成：原生建筑已从零级升到一级，床位、货架和建筑功能已登记；未补方块或扣除背包材料。"));
    }

    private static void validateTapePerimeter(Request request, BlockPos a, BlockPos b) {
        // Native add/complete places and clears construction tape. Do not let this lifecycle
        // replace plants or remove another site's tape, or load unseen perimeter chunks.
        int minX = Math.min(a.getX() - 1, b.getX() + 1);
        int maxX = Math.max(a.getX() - 1, b.getX() + 1);
        int minZ = Math.min(a.getZ() - 1, b.getZ() + 1);
        int maxZ = Math.max(a.getZ() - 1, b.getZ() + 1);
        int minY = Math.min(a.getY(), b.getY()) - 5;
        int maxY = Math.max(a.getY(), b.getY());
        for (int x = minX; x <= maxX; x++) {
            validateTapeColumn(request, x, minZ, minY, maxY);
            validateTapeColumn(request, x, maxZ, minY, maxY);
        }
        for (int z = minZ + 1; z < maxZ; z++) {
            validateTapeColumn(request, minX, z, minY, maxY);
            validateTapeColumn(request, maxX, z, minY, maxY);
        }
    }

    private static void validateTapeColumn(Request request, int x, int z, int minY, int maxY) {
        if (!request.level.getChunkSource().hasChunk(x >> 4, z >> 4)) throw rejected("施工围栏外圈区块尚未加载，请靠近后重试。");
        for (int y = Math.max(minY, request.level.getMinBuildHeight()); y <= Math.min(maxY + 1, request.level.getMaxBuildHeight() - 1); y++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (request.level.getBlockState(pos).is(ModBlocks.blockConstructionTape))
                throw rejected("施工围栏外圈已有胶带，请先确认并清理，避免影响其他施工：" + pos.toShortString());
        }
        BlockPos target = ConstructionTapeHelper.firstValidPosition(new BlockPos(x, maxY, z), request.level, maxY - minY - 5);
        if (target != null && !request.level.getBlockState(target).isAir())
            throw rejected("原生施工围栏会替换外圈植物或其他可替换方块，请先自行清理：" + target.toShortString());
    }

    private static void validateBlockEntityPolicy(Request request, BlockPos local, BlockPos world, BlockPos anchor, CompoundTag tag) {
        if (tag == null) return;
        String expectedId = tag.getString("id");
        if (!SUPPORTED_BLOCK_ENTITIES.contains(expectedId))
            throw rejected("蓝图方块实体尚无安全验收规则：" + expectedId + "（" + world.toShortString() + "）。");
        if (tag.contains(IBlueprintDataProviderBE.TAG_BLUEPRINTDATA) && !local.equals(anchor))
            throw rejected("蓝图含额外结构控制器元数据，尚不支持连带验收。");
        // CHECK avoids Minecraft's lazy creation of a missing block entity while merely inspecting.
        BlockEntity actual = request.level.getChunkAt(world).getBlockEntity(world, LevelChunk.EntityCreationType.CHECK);
        // BE presence and type are mandatory even if a native specialized matcher only compares states.
        if (actual == null || !BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(actual.getType()).toString().equals(expectedId))
            throw rejected("方块实体类型不匹配：" + world.toShortString() + "，需要 " + expectedId + "。");
    }

    private static void complete(Request request, Blueprint blueprint) {
        IBuilding building = request.building;
        IColony colony = building.getColony();
        WorkOrderBuilding order = request.order;
        order.setBlueprint(blueprint, request.level);
        // Register and finish the actual native BUILD order in this one server callback. No NPC can
        // claim it between these operations. Native admission still enforces colony boundaries.
        try {
            colony.getWorkManager().addWorkOrder(order, false);
            if (order.getID() == 0 || colony.getWorkManager().getWorkOrders().get(order.getID()) != order)
                throw rejected("原生施工管理器拒绝登记订单，请确认整栋建筑位于殖民地范围内。");
            for (int y = 0; y < blueprint.getSizeY(); y++) {
                for (int z = 0; z < blueprint.getSizeZ(); z++) {
                    for (int x = 0; x < blueprint.getSizeX(); x++) {
                        BlockPos local = new BlockPos(x, y, z);
                        BlockPos world = request.hut.subtract(blueprint.getPrimaryBlockOffset()).offset(local);
                        // Match the native builder's triggerSuccess: register the blueprint state,
                        // not arbitrary containers a player left inside a substitution/ignored region.
                        building.registerBlockPosition(blueprint.getBlockState(local), world, request.level);
                    }
                }
            }
            // Pinned MineColonies 1.1.1420's WorkOrderBuilding + AbstractWorkOrder completion does not
            // dereference citizen. There is deliberately no fake resident. It applies only structural
            // blueprint metadata, invokes the native level/module lifecycle and removes this order.
            order.onCompleted(colony, null);
            if (building.getBuildingLevel() != 1 || !building.isBuilt())
                throw new IllegalStateException("Native metadata completion did not establish level one");
            building.calculatePrestige(blueprint);
            building.markDirty();
            IMinecoloniesAPI.getInstance().getEventBus().post(new BuildingConstructionModEvent(building, order));
            RealmCore.LOGGER.info("MANUAL_CONSTRUCTION_COMPLETE colony={} hut={} level=1 order={}", colony.getID(), request.hut, order.getID());
        } finally {
            // No abandoned native task may cause an NPC to build or charge materials after an error.
            if (colony.getWorkManager().getWorkOrders().get(order.getID()) == order)
                colony.getWorkManager().removeWorkOrder(order);
        }
    }

    private static Rejected rejected(String message) { return new Rejected(message); }
    private static void tellRejected(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal("验收未通过：" + message));
    }
    private static final class Rejected extends RuntimeException {
        Rejected(String message) { super(message); }
    }
    private static final class Requests {
        final Map<UUID, Request> pending = new HashMap<>();
        final Map<UUID, Long> lastRequest = new HashMap<>();
    }
    private record Request(ServerLevel level, BlockPos hut, IBuilding building, WorkOrderBuilding order,
                           String pack, String path, RotationMirror rotation, boolean finish) {}
}
