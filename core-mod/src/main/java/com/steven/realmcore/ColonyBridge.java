package com.steven.realmcore;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.ITownHall;
import com.minecolonies.api.eventbus.events.colony.ColonyCreatedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyDeletedModEvent;
import com.steven.realmcore.domain.RealmRegistry.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Public MineColonies API only: never grants colony ranks or bypasses native founding rules. */
public final class ColonyBridge {
    public static final ResourceLocation TOWN_HALL = ResourceLocation.fromNamespaceAndPath("minecolonies", "blockhuttownhall");
    public static final ResourceLocation SUPPLY_CAMP = ResourceLocation.fromNamespaceAndPath("minecolonies", "supplycampdeployer");
    static final ResourceLocation STARTER_FACTORY_BLUEPRINT = ResourceLocation.fromNamespaceAndPath("realmindustry", "starter_factory_blueprint");
    private ColonyBridge() {}

    public static void registerEvents() {
        IMinecoloniesAPI.getInstance().getEventBus().subscribe(ColonyCreatedModEvent.class, ColonyBridge::onColonyCreated);
        IMinecoloniesAPI.getInstance().getEventBus().subscribe(ColonyDeletedModEvent.class, event -> {
            IColony colony = event.getColony();
            if (colony.getWorld() instanceof ServerLevel level) {
                RealmSavedData.get(level.getServer()).retireColony(colony.getDimension().location().toString(), colony.getID());
            }
        });
    }

    public static boolean isTownHallBlock(Level level, BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).equals(TOWN_HALL);
    }

    public static void issueStarterOrGuide(ServerPlayer player) {
        RealmSavedData data;
        try {
            data = RealmSavedData.get(player.server);
            var membership = data.membership(player.getUUID());
            if (membership.isPresent() && membership.get().role() != Role.FOUNDER) {
                tell(player, "你已加入王国。成员可请殖民地所有者在市政厅的「权限」页授予施工权限。");
                return;
            }
            if (IColonyManager.getInstance().getIColonyByOwner(player.serverLevel(), player) != null) {
                tell(player, "你已有殖民地：先空手右键市政厅确认建城，再持凭证潜行右键市政厅绑定首城，或用 /realm bind <x> <y> <z>。");
                return;
            }
            Item blueprint = BuiltInRegistries.ITEM.get(STARTER_FACTORY_BLUEPRINT);
            boolean includesBlueprint = blueprint != Items.AIR;
            if (!data.starterClaimed(player.getUUID())) {
                Item camp = BuiltInRegistries.ITEM.get(SUPPLY_CAMP);
                if (camp == Items.AIR) throw new IllegalStateException("Pinned MineColonies supply camp item is missing");
                // Reserve space for the entire kit before recording the durable one-time claim.
                int slotsNeeded = includesBlueprint ? 2 : 1;
                int freeSlots = 0;
                for (ItemStack stack : player.getInventory().items) {
                    if (stack.isEmpty() && ++freeSlots == slotsNeeded) break;
                }
                if (freeSlots < slotsNeeded) {
                    player.sendSystemMessage(Component.translatable("message.realmcore.starter.need_slots", slotsNeeded));
                    return;
                }
                if (!data.claimStarterBeforeDelivery(player.getUUID())) return;
                boolean campDelivered = player.getInventory().add(new ItemStack(camp));
                boolean blueprintDelivered = !includesBlueprint || player.getInventory().add(new ItemStack(blueprint));
                if (!campDelivered || !blueprintDelivered) {
                    RealmCore.LOGGER.error("Starter kit delivery failed after durable entitlement for {} (camp={}, blueprint={})",
                            player.getUUID(), campDelivered, blueprintDelivered);
                    player.sendSystemMessage(Component.translatable("message.realmcore.starter.delivery_failed"));
                    return;
                }
                player.containerMenu.broadcastChanges();
                player.sendSystemMessage(Component.translatable(includesBlueprint
                        ? "message.realmcore.starter.claimed_with_blueprint" : "message.realmcore.starter.claimed"));
            } else {
                player.sendSystemMessage(Component.translatable(includesBlueprint
                        ? "message.realmcore.starter.already_claimed_with_blueprint" : "message.realmcore.starter.already_claimed"));
            }
            guide(player);
        } catch (IllegalStateException ex) {
            RealmCore.LOGGER.error("Cannot issue Realm Core starter", ex);
            tell(player, "王国存档不可用，开局包未发放；请查看服务端日志。");
        }
    }

    private static void guide(ServerPlayer player) {
        tell(player, "先放置补给营地，从箱子取出市政厅和建造工具。用工具选择蓝图和位置，然后空手右键市政厅创建殖民地。建城后会自动绑定王国首城。");
        tell(player, "想自定王国/首城名，可先 /realm found \"王国名\" \"首城名\"。旧首城会保留 UUID，并把锚点迁到真实市政厅。失败可持凭证潜行右键市政厅重试。");
        tell(player, "无需外来雇工：本城初始居民会迁入；先放建筑工小屋，安排本城居民做建筑工，建自己的小屋，再建设市政厅。单靠手放方块不会提升 MineColonies 建筑等级。");
    }

    private static void onColonyCreated(ColonyCreatedModEvent event) {
        IColony colony = event.getColony();
        if (!(colony.getWorld() instanceof ServerLevel level)) return;
        UUID owner = colony.getPermissions().getOwner();
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
        if (player == null) return;
        try {
            if (!RealmSavedData.get(level.getServer()).starterClaimed(owner)) return;
            ITownHall townHall = colony.getServerBuildingManager().getTownHall();
            if (townHall == null) {
                tell(player, "殖民地已创建，但市政厅还未登记；持凭证潜行右键真实市政厅重试绑定。");
                return;
            }
            tryBind(player, townHall.getPosition());
        } catch (RuntimeException ex) {
            // The external colony already exists. Never imply a rollback or consume the charter.
            RealmCore.LOGGER.error("Colony {} created but realm binding needs retry", colony.getID(), ex);
            tell(player, "殖民地已经建立，王国绑定未完成；凭证未消耗。修复原因后在市政厅执行 /realm bind <x> <y> <z>。");
        }
    }

    public static boolean tryBind(ServerPlayer player, BlockPos pos) {
        try {
            ColonyBinding binding = bind(player, pos);
            tell(player, "首城已绑定 MineColonies #" + binding.colony().colonyId() + " (" + binding.colony().dimension()
                    + ")，首城 UUID " + binding.townId() + "。/realm me 查询；重复绑定不会重复建国或消费凭证。");
            tell(player, "殖民地领地权限由所有者在市政厅的「权限」页授予。");
            return true;
        } catch (RealmException ex) {
            tell(player, "绑定失败：" + RealmCommands.errorMessage(ex) + " 凭证与现有存档已保留。");
            return false;
        } catch (IllegalArgumentException ex) {
            tell(player, "绑定失败：" + ex.getMessage() + "；未消费凭证，殖民地与旧王国记录保留。");
            return false;
        } catch (IllegalStateException ex) {
            RealmCore.LOGGER.error("Realm colony binding unavailable", ex);
            tell(player, "绑定存档不可用；未消费凭证，请查看服务端日志。");
            return false;
        }
    }

    public static ColonyBinding bind(ServerPlayer player, BlockPos pos) {
        RealmSavedData.requireThread(player.server);
        ServerLevel level = player.serverLevel();
        if (player.distanceToSqr(pos.getCenter()) > 64) throw new IllegalArgumentException("请站到市政厅 8 格以内");
        IColony colony = validatedColony(level, pos);
        UUID owner = colony.getPermissions().getOwner();
        if (!player.getUUID().equals(owner)) throw new IllegalArgumentException("只有这个殖民地的真实所有者可以绑定，不接受访客或官员权限代替所有权");
        RealmSavedData data = RealmSavedData.get(player.server);
        Anchor anchor = new Anchor(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
        if (data.membership(player.getUUID()).isEmpty()) {
            String name = player.getGameProfile().getName();
            data.foundWithColony(player.getUUID(), name + "的王国", name + "的首城", owner, colony.getID(), anchor);
        } else {
            data.attachColony(player.getUUID(), owner, colony.getID(), anchor);
        }
        Kingdom kingdom = data.kingdom(data.membership(player.getUUID()).orElseThrow().kingdomId()).orElseThrow();
        return data.colonyBinding(kingdom.firstTownId()).orElseThrow();
    }

    private static IColony validatedColony(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !isTownHallBlock(level, pos) || level.getBlockEntity(pos) == null)
            throw new IllegalArgumentException("目标必须是已加载的真正 MineColonies 市政厅方块");
        IBuilding building = IColonyManager.getInstance().getBuilding(level, pos);
        if (!(building instanceof ITownHall))
            throw new IllegalArgumentException("市政厅还没有创建殖民地；先空手右键，在原生界面完成建城");
        IColony colony = building.getColony();
        if (colony == null || colony.getID() <= 0 || !colony.getDimension().equals(level.dimension())
                || IColonyManager.getInstance().getColonyByWorld(colony.getID(), level) != colony
                || colony.getServerBuildingManager().getTownHall() != building || !building.getPosition().equals(pos))
            throw new IllegalArgumentException("市政厅、殖民地管理器与建筑归属不一致，拒绝绑定");
        return colony;
    }

    public static String describeBinding(RealmSavedData data, Town town, net.minecraft.server.MinecraftServer server) {
        var optional = data.colonyBinding(town.id());
        if (optional.isEmpty()) return "首城已登记，尚未绑定。城主可在市政厅用 /realm bind 绑定。";
        ColonyBinding binding = optional.get();
        String prefix = "殖民地 " + binding.colony().dimension() + " #" + binding.colony().colonyId() + "：";
        if (binding.retired()) return prefix + "已删除，保留原编号";
        var dimension = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                ResourceLocation.parse(binding.colony().dimension()));
        IColony colony = IColonyManager.getInstance().getColonyByDimension(binding.colony().colonyId(), dimension);
        if (colony == null) return prefix + "未找到或未加载";
        UUID founder = data.kingdom(town.kingdomId()).orElseThrow().founder();
        if (!founder.equals(colony.getPermissions().getOwner())) return prefix + "殖民地所有者已变更";
        ITownHall hall = colony.getServerBuildingManager().getTownHall();
        BlockPos expected = new BlockPos(binding.townHall().x(), binding.townHall().y(), binding.townHall().z());
        if (hall == null || !hall.getPosition().equals(expected)) return prefix + "市政厅已搬迁，请在新位置重新绑定";
        ServerLevel level = server.getLevel(dimension);
        if (level == null || !level.hasChunkAt(expected)) return prefix + "绑定已保存，市政厅所在区块未加载";
        return prefix + (isTownHallBlock(level, expected) ? "已绑定" : "市政厅方块缺失");
    }

    private static void tell(ServerPlayer player, String message) { player.sendSystemMessage(Component.literal(message)); }
}
