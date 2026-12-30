package mcc.live;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.eventbus.EventBus;
import com.minecolonies.api.eventbus.events.colony.ColonyCreatedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyDeletedModEvent;
import com.minecolonies.api.eventbus.events.colony.ColonyPlayerRankChangedModEvent;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingConstructionModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenRemovedModEvent;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.task.AdvancementTask;
import dev.ftb.mods.ftbquests.quest.task.CheckmarkTask;
import dev.ftb.mods.ftbquests.quest.task.DimensionTask;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbquests.quest.task.ObservationTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Server authority for the linked colony. Player NBT contains a replaceable view only. */
public final class Town {
    private Town() {}
    private static EventBus registered;
    private static boolean refresh;

    // Per-save storage survives player deaths, logouts and changes of FTB team.
    private static final class History extends SavedData {
        final CompoundTag records, teams;
        History(CompoundTag tag) {
            records = tag.getCompound("colonies");
            teams = tag.getCompound("earlyByTeam");
        }
        @Override public CompoundTag save(CompoundTag out, HolderLookup.Provider provider) {
            out.put("colonies", records.copy());
            out.put("earlyByTeam", teams.copy());
            return out;
        }
        static final Factory<History> FACTORY = new Factory<>(() -> new History(new CompoundTag()),
            (tag, provider) -> new History(tag), null);
        static History get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "mcc_towns");
        }
        void forget(IColony c) {
            records.remove(key(c));
            setDirty();
        }
        CompoundTag observe(IColony c) {
            String id = key(c);
            CompoundTag r = records.getCompound(id);
            int count = c.getCitizenManager().getCurrentCitizenCount();
            var manager = c.getServerBuildingManager();
            int housed = 0;
            for (var citizen : c.getCitizenManager().getCitizens()) {
                var home = citizen.getHomeBuilding();
                if (home != null && home.getColony() == c && home.getBuildingLevel() > 0
                        && home.isBuilt() && home.getBuildingType() == ModBuildings.home.get()
                        && manager.getBuilding(home.getPosition()) == home) housed++;
            }
            boolean changed = false;
            for (var building : manager.getBuildings().values()) {
                if (building.getColony() != c || !building.isBuilt() || building.getBuildingLevel() < 1) continue;
                var entry = building.getBuildingType();
                if (entry == null || entry.getRegistryName() == null
                        || !entry.getRegistryName().getNamespace().equals("minecolonies")) continue;
                String type = entry.getRegistryName().getPath();
                switch (type) {
                    case "builder", "residence", "lumberjack", "farmer", "warehouse", "deliveryman",
                         "townhall", "sawmill", "stonemason" -> {
                        if (r.getInt(type) < building.getBuildingLevel()) {
                            r.putInt(type, building.getBuildingLevel());
                            changed = true;
                        }
                    }
                }
            }
            // The original advancement accepts either an actual build request or its completion.
            if (!r.getBoolean("builderOrder")) {
                boolean order = r.getInt("builder") > 0;
                if (!order) for (var work : c.getWorkManager().getWorkOrders().values()) {
                    if (work.getWorkOrderType() != WorkOrderType.BUILD || work.getTargetLevel() != 1) continue;
                    var hut = manager.getBuilding(work.getLocation());
                    if (hut != null && hut.getColony() == c && hut.getBuildingType() == ModBuildings.builder.get()) {
                        order = true;
                        break;
                    }
                }
                if (order) {
                    r.putBoolean("builderOrder", true);
                    changed = true;
                }
            }
            if (changed || !records.contains(id) || count != r.getInt("now") || housed != r.getInt("housed")) {
                r.putInt("now", count);
                r.putInt("peak", Math.max(count, r.getInt("peak")));
                r.putInt("housed", housed);
                if (housed > 0) r.putBoolean("occupied", true);
                records.put(id, r);
                setDirty();
            }
            return r;
        }
    }

    static String key(IColony c) {
        return c.getDimension().location() + "/" + c.getID();
    }

    static int recordedPeak(ServerLevel level,IColony c) {
        return History.get(level.getServer()).records.getCompound(key(c)).getInt("peak");
    }

    static boolean allowed(IColony c, ServerPlayer p) {
        if (c == null || c.isRemote()) return false;
        var permissions = c.getPermissions();
        UUID id = p.getUUID();
        if (id.equals(permissions.getOwner())) return true;
        if (!permissions.getPlayers().containsKey(id)) return false;
        var rank = permissions.getRank(id);
        return rank != null && !rank.isHostile() && rank.getId() != permissions.getRankNeutral().getId()
                && permissions.hasPermission(rank, Action.PLACE_BLOCKS);
    }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        refresh = true;
        var bus = IMinecoloniesAPI.getInstance().getEventBus();
        if (registered == bus) return;
        registered = bus;
        bus.subscribe(ColonyCreatedModEvent.class, e -> reset(e.getColony()));
        bus.subscribe(ColonyDeletedModEvent.class, e -> reset(e.getColony()));
        bus.subscribe(ColonyPlayerRankChangedModEvent.class, e -> refresh = true);
        bus.subscribe(BuildingConstructionModEvent.class, e -> refresh = true);
        bus.subscribe(CitizenAddedModEvent.class, e -> {
            var c = e.getColony();
            if (c.getWorld() instanceof ServerLevel level && level.getServer().isSameThread()) {
                History.get(level.getServer()).observe(c);
                refresh = true;
            }
        });
        bus.subscribe(CitizenRemovedModEvent.class, e -> refresh = true);
    }

    private static void reset(IColony c) {
        if (c.getWorld() instanceof ServerLevel level && level.getServer().isSameThread()) {
            History.get(level.getServer()).forget(c);
            Dominion.forget(level.getServer(), c);
            refresh = true;
        }
    }

    static IColony linked(ServerPlayer p, List<IColony> colonies) {
        var manager = IColonyManager.getInstance();
        var local = p.serverLevel().isLoaded(p.blockPosition())
                ? manager.getColonyByPosFromWorld(p.serverLevel(), p.blockPosition()) : null;
        if (allowed(local, p)) return local;
        String previous = Mcc.data(p).getString("colonyKey");
        IColony owned = null;
        for (var c : colonies) {
            if (c.getWorld() instanceof ServerLevel level && level.getServer() == p.server) {
                if (key(c).equals(previous) && allowed(c, p)) return c;
                if (p.getUUID().equals(c.getPermissions().getOwner())) owned = c;
            }
        }
        return owned;
    }

    private static void publish(ServerPlayer p, IColony c, CompoundTag r) {
        CompoundTag d = Mcc.data(p);
        String id = c == null ? "" : key(c);
        if (d.getString("colonyKey").equals(id) && d.getInt("population") == r.getInt("now")
                && d.getInt("housedPopulation") == r.getInt("housed")
                && d.getInt("populationPeak") == r.getInt("peak")
                && d.getBoolean("occupiedHome") == r.getBoolean("occupied")
                && d.getBoolean("crowned") == r.getBoolean("crowned")) return;
        boolean changed = !id.equals(d.getString("colonyKey"));
        boolean firstHome = r.getBoolean("occupied") && !d.getBoolean("occupiedHome");
        d.putString("colonyKey", id);
        d.putInt("population", r.getInt("now"));
        d.putInt("housedPopulation", r.getInt("housed"));
        d.putInt("populationPeak", r.getInt("peak"));
        d.putBoolean("occupiedHome", r.getBoolean("occupied"));
        d.putBoolean("crowned", r.getBoolean("crowned"));
        Mcc.sync(p);
        if (Mcc.ready(p) && changed) {
            Mcc.tell(p, c == null ? "原领地关联已解除。" : "已关联领地 · " + c.getName() + "　/mcc town 查看进度");
        } else if (Mcc.ready(p) && firstHome && !d.getBoolean("ult_12")
                && !"mcc:origin_01".equals(Mcc.origin(p))) {
            Mcc.tell(p, "第一间住宅已有居民入住。夜间在领地中亲手放一支火把，领悟万家灯火。");
        }
    }

    // Each original quest and child task must match the 05.2 definition before replay.
    private enum Kind { ADV, CITY, ITEM, DIMENSION, OBSERVE, SIGN }
    private record Rule(Kind kind, String target, int count) {
        boolean matches(Task t, MinecraftServer server) {
            if (t == null || t.getMaxProgress() != count) return false;
            if (kind == Kind.SIGN) return t instanceof CheckmarkTask;
            if (kind == Kind.ITEM) {
                return t instanceof ItemTask item && !item.consumesResources() && !item.isOnlyFromCrafting()
                        && !item.isTaskScreenOnly() && !item.getItemStack().isEmpty()
                        && target.equals(BuiltInRegistries.ITEM.getKey(item.getItemStack().getItem()).toString());
            }
            var tag = new CompoundTag();
            t.writeData(tag, server.registryAccess());
            return switch (kind) {
                case ADV, CITY -> t instanceof AdvancementTask && target.equals(tag.getString("advancement"))
                        && tag.getString("criterion").isEmpty();
                case DIMENSION -> t instanceof DimensionTask && target.equals(tag.getString("dimension"));
                case OBSERVE -> t instanceof ObservationTask o && o.getTimer() == 20 && tag.getInt("observe_type") == 0
                        && target.equals(tag.getString("to_observe"));
                default -> false;
            };
        }
    }
    private static Rule adv(String id) { return new Rule(Kind.ADV, id, 1); }
    private static Rule city(String id) { return new Rule(Kind.CITY, id, 1); }
    private static Rule item(String id, int count) { return new Rule(Kind.ITEM, id, count); }
    private static Rule see(String id) { return new Rule(Kind.OBSERVE, id, 1); }
    private static Rule nether() { return new Rule(Kind.DIMENSION, "minecraft:the_nether", 1); }
    private static Rule sign() { return new Rule(Kind.SIGN, "", 1); }
    private static long questId(int code) { return 0x4200000000000000L | code; }

    private record Step(int code, String title, int[] parents, Rule... rules) {
        long id() { return questId(code); }
        long child(int i) { return 0x4300000000000000L | ((long) code << 16) | (i + 1); }
        boolean city() { return rules[0].kind() == Kind.CITY; }
        boolean valid(ServerQuestFile file, MinecraftServer server) {
            Quest q = file.getQuest(id());
            if (q == null || !q.isValid() || q.canBeRepeated() || q.getTasks().size() != rules.length
                    || q.streamDependencies().count() != parents.length) return false;
            for (int parent : parents) {
                var dep = file.getQuest(questId(parent));
                if (dep == null || !q.hasDependency(dep)) return false;
            }
            for (int i = 0; i < rules.length; i++) {
                Task task = file.getTask(child(i));
                if (task == null || task.getQuest() != q || !rules[i].matches(task, server)) return false;
            }
            return true;
        }
        boolean open(ServerQuestFile file, TeamData team) {
            Quest q = file.getQuest(id());
            if (q == null || team.isLocked() || team.isCompleted(q) || !team.canStartTasks(q, false)
                    || !q.areDependenciesComplete(team)) return false;
            for (int parent : parents) {
                Quest dep = file.getQuest(questId(parent));
                if (dep == null || !team.isCompleted(dep)) return false;
            }
            return true;
        }
        boolean done(ServerQuestFile file, TeamData team) {
            var q = file.getQuest(id());
            if (q == null || !team.isCompleted(q)) return false;
            for (int i = 0; i < rules.length; i++) {
                Task task = file.getTask(child(i));
                if (task == null || !team.isCompleted(task)) return false;
            }
            return true;
        }
    }

    // In topological order. Only these 61 original tasks belong to the main line.
    private static final List<Step> MAIN = List.of(
        new Step(0x010001, "第一斧", new int[]{}, adv("harbor_chronicle:first_log")),
        new Step(0x010002, "岸上的工作台", new int[]{0x010001}, adv("minecraft:story/root")),
        new Step(0x010003, "择一处安家", new int[]{0x010002}, adv("minecolonies:minecolonies/root")),
        new Step(0x010004, "圈出村心", new int[]{0x010003}, see("minecolonies:blockhuttownhall")),
        new Step(0x010005, "第一张工单", new int[]{0x010004}, city("harbor_chronicle:first_work_order")),
        new Step(0x010006, "有人在替你盖房", new int[]{0x010005}, city("minecolonies:minecolonies/build_builder")),
        new Step(0x020001, "先留住他们", new int[]{0x010006}, city("minecolonies:minecolonies/build_citizen")),
        new Step(0x020002, "林道通了", new int[]{0x020001}, city("minecolonies:production/build_lumberjack")),
        new Step(0x020003, "城外的麦浪", new int[]{0x020001}, city("minecolonies:production/build_farmer")),
        new Step(0x020004, "十字街仓库", new int[]{0x020002, 0x020003}, city("minecolonies:production/build_warehouse")),
        new Step(0x020005, "快递员出门了", new int[]{0x020004}, city("minecolonies:production/build_delivery_person")),
        new Step(0x020006, "市政厅落成", new int[]{0x020005}, city("minecolonies:minecolonies/build_town_hall")),
        new Step(0x020007, "十人议事", new int[]{0x020006}, city("minecolonies:minecolonies/colony_population_10")),
        new Step(0x030001, "开炉前先看石头", new int[]{0x010002}, adv("create:andesite_alloy"), adv("create:andesite_casing")),
        new Step(0x030002, "第一根转轴", new int[]{0x030001}, adv("create:water_wheel")),
        new Step(0x030003, "架空送料线", new int[]{0x030002}, adv("create:belt")),
        new Step(0x030004, "第一张铁板", new int[]{0x030002}, adv("create:mechanical_press")),
        new Step(0x030005, "一批八张", new int[]{0x030004, 0x030003}, item("create:iron_sheet", 8)),
        new Step(0x030006, "让齿轮替你和料", new int[]{0x030005}, adv("create:mechanical_mixer")),
        new Step(0x030007, "厂门外的风", new int[]{0x030006}, adv("create:fan_processing")),
        new Step(0x040001, "留一条回家的路", new int[]{0x010002}, nether()),
        new Step(0x040002, "白色脉络", new int[]{0x040001}, item("minecraft:quartz", 1)),
        new Step(0x040003, "堡垒的长廊", new int[]{0x040001}, adv("minecraft:nether/find_fortress")),
        new Step(0x040004, "把火带回家", new int[]{0x040003}, adv("create:burner")),
        new Step(0x040005, "铜与锌的婚礼", new int[]{0x040004, 0x040002, 0x030007}, adv("create:brass"), adv("create:brass_casing")),
        new Step(0x040006, "双轮咬合", new int[]{0x040005}, adv("create:crushing_wheel")),
        new Step(0x040007, "熔岩压成板", new int[]{0x040006}, adv("create:sturdy_sheet")),
        new Step(0x050001, "重装机壳", new int[]{0x040007}, adv("create:train_casing_00")),
        new Step(0x050002, "轨枕先行", new int[]{0x050001}, adv("create:track_0")),
        new Step(0x050003, "两个站名", new int[]{0x050001}, item("create:track_station", 2)),
        new Step(0x050004, "组装第一列车", new int[]{0x050002, 0x050003}, adv("create:train")),
        new Step(0x050005, "给司机一张表", new int[]{0x050004}, adv("harbor_chronicle:timetable")),
        new Step(0x050006, "靠站才能伸手", new int[]{0x050004}, adv("create:portable_storage_interface")),
        new Step(0x050007, "司机接班", new int[]{0x050005}, adv("create:conductor")),
        new Step(0x050008, "让车站醒来", new int[]{0x050006}, adv("harbor_chronicle:brass_loader")),
        new Step(0x050009, "无人班列", new int[]{0x050007, 0x050008}, nether(), see("create:track_station")),
        new Step(0x05000A, "签收单 · 八枚铜锭", new int[]{0x050009}, item("minecraft:copper_ingot", 8), sign()),
        new Step(0x060001, "陨石之前", new int[]{}, adv("ae2:main/charger"), adv("ae2:main/compass")),
        new Step(0x060002, "陨石的心脏", new int[]{0x060001}, adv("ae2:main/presses")),
        new Step(0x060003, "水面闪过的紫光", new int[]{0x060002}, adv("ae2:main/fluix")),
        new Step(0x060004, "把余火交给眼睛", new int[]{0x040003}, adv("minecraft:story/follow_ender_eye"), adv("minecraft:story/enter_the_end")),
        new Step(0x060005, "让回程之门亮起", new int[]{0x060004}, adv("harbor_chronicle:dragon_or_gateway")),
        new Step(0x060006, "两块来自虚空的石头", new int[]{0x060005}, item("minecraft:end_stone", 2)),
        new Step(0x060007, "控制器点灯", new int[]{0x060006, 0x060003}, adv("ae2:main/controller")),
        new Step(0x060008, "翻遍全城只需一张桌", new int[]{0x060007}, adv("ae2:main/storage_cell"), adv("ae2:main/crafting_terminal")),
        new Step(0x060009, "把合成教给仓库", new int[]{0x060008}, adv("ae2:main/pattern_encoding_terminal"), adv("ae2:main/crafting_cpu")),
        new Step(0x070001, "街巷生长", new int[]{0x020007}, city("minecolonies:minecolonies/colony_population_25")),
        new Step(0x070002, "大学城", new int[]{0x070001}, see("minecolonies:blockhutuniversity")),
        new Step(0x070003, "工匠街的木料", new int[]{0x070001}, city("minecolonies:production/build_sawmill")),
        new Step(0x070004, "石材集散地", new int[]{0x070003}, city("minecolonies:production/build_stonemason")),
        new Step(0x070005, "五十户灯火", new int[]{0x070002}, city("minecolonies:minecolonies/colony_population_50")),
        new Step(0x070006, "五层之上", new int[]{0x070005, 0x070004}, city("minecolonies:minecolonies/build_town_hall_5")),
        new Step(0x070007, "澄港加冕", new int[]{0x070006, 0x05000A, 0x060009}, city("minecolonies:minecolonies/colony_population_75"))
    );

    private static boolean cityProof(int code, CompoundTag r) {
        return switch (code) {
            case 0x010005 -> r.getBoolean("builderOrder");
            case 0x010006 -> r.getInt("builder") >= 1;
            case 0x020001 -> r.getInt("residence") >= 1;
            case 0x020002 -> r.getInt("lumberjack") >= 1;
            case 0x020003 -> r.getInt("farmer") >= 1;
            case 0x020004 -> r.getInt("warehouse") >= 1;
            case 0x020005 -> r.getInt("deliveryman") >= 1;
            case 0x020006 -> r.getInt("townhall") >= 1;
            case 0x020007 -> r.getInt("peak") >= 10;
            case 0x070001 -> r.getInt("peak") >= 25;
            case 0x070003 -> r.getInt("sawmill") >= 1;
            case 0x070004 -> r.getInt("stonemason") >= 1;
            case 0x070005 -> r.getInt("peak") >= 50;
            case 0x070006 -> r.getInt("townhall") >= 5;
            case 0x070007 -> r.getInt("peak") >= 75;
            default -> false;
        };
    }

    private static TeamData teamFor(ServerQuestFile file, UUID member) {
        if (member == null || !FTBTeamsAPI.api().isManagerLoaded()) return null;
        var team = FTBTeamsAPI.api().getManager().getTeamForPlayerID(member).orElse(null);
        return team == null ? null : file.getNullableTeamData(team.getId());
    }

    private static boolean real(ServerPlayer p) {
        return !(p instanceof FakePlayer) && !p.isSpectator() && p.isAlive();
    }

    private static boolean earned(ServerPlayer p, String id) {
        var adv = p.server.getAdvancements().get(ResourceLocation.parse(id));
        return adv != null && p.getAdvancements().getOrStartProgress(adv).isDone();
    }

    // These vanilla criteria match the trip or kill itself. Neither the central
    // exit portal nor the presence of dragon loot proves a kill or gateway trip.
    private static boolean equivalent(Step step, ServerPlayer p) {
        return switch (step.code()) {
            case 0x040001 -> earned(p, "minecraft:story/enter_the_nether") || earned(p, "minecraft:nether/root");
            case 0x060005 -> earned(p, "minecraft:end/kill_dragon") || earned(p, "minecraft:end/enter_end_gateway");
            default -> false;
        };
    }

    private static boolean held(ServerPlayer p, ItemTask item) {
        long count = 0;
        var inv = p.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            var stack = inv.getItem(slot);
            if (!stack.isEmpty() && item.test(stack)) count += stack.getCount();
            if (count >= item.getMaxProgress()) return true;
        }
        return false;
    }

    // Evidence belongs to the team at the time of observation. Never aggregate partial
    // stacks across players or ticks. Do not cache the freight rehearsal or receipt.
    private static boolean retainable(Step s, Rule r) {
        return switch (r.kind()) {
            case ADV -> true;
            case ITEM -> s.code() != 0x05000A;
            case DIMENSION -> s.code() == 0x040001;
            default -> false;
        };
    }

    private static String proofKey(Step s, int i) {
        var r = s.rules()[i];
        return Long.toHexString(s.child(i)) + "/" + r.target() + "/" + r.count();
    }

    private static void remember(History h, TeamData team, Step s, int i, ServerPlayer witness) {
        if (!retainable(s, s.rules()[i]) || team.isLocked()) return;
        String id = team.getTeamId().toString(), key = proofKey(s, i);
        var memory = h.teams.getCompound(id);
        if (memory.hasUUID(key)) return;
        memory.putUUID(key, witness.getUUID());
        h.teams.put(id, memory);
        h.setDirty();
    }

    private static void capture(ServerPlayer p, String advancement) {
        if (!real(p) || !p.server.isSameThread()) return;
        var file = ServerQuestFile.getInstance().orElse(null);
        if (file == null) return;
        var team = teamFor(file, p.getUUID());
        if (team == null || team.isLocked()) return;
        for (Step s : MAIN) for (int i = 0; i < s.rules().length; i++) {
            Rule rule = s.rules()[i];
            if (advancement == null ? s.code() != 0x040001
                    : rule.kind() != Kind.ADV || !advancement.equals(rule.target())) continue;
            if (!s.valid(file, p.server)) return;
            Task t = file.getTask(s.child(i));
            if (!team.isCompleted(t) && (t instanceof AdvancementTask a && a.canSubmit(team, p)
                    || t instanceof DimensionTask d && d.canSubmit(team, p))) {
                remember(History.get(p.server), team, s, i, p);
                refresh = true;
            }
            return;
        }
    }

    @SubscribeEvent
    public static void advancement(AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) capture(p, event.getAdvancement().id().toString());
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getTo() == Level.NETHER) capture(p, null);
    }

    private static final Map<UUID, Integer> revisions = new HashMap<>();
    private static final List<Step> INVENTORY = MAIN.stream()
            .filter(s -> s.rules()[0].kind() == Kind.ITEM && s.code() != 0x05000A).toList();
    private static final List<Step> SIGHTS = MAIN.stream().filter(s ->
            s.rules()[s.rules().length - 1].kind() == Kind.OBSERVE).toList();

    @SubscribeEvent
    public static void sample(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !real(p)) return;
        int revision = p.getInventory().getTimesChanged();
        Integer last = revisions.put(p.getUUID(), revision);
        boolean changed = last == null || last != revision;
        boolean looking = (p.tickCount & 3) == 0;
        if (!changed && !looking) return;
        var file = ServerQuestFile.getInstance().orElse(null);
        if (file == null) return;
        TeamData team = teamFor(file, p.getUUID());
        if (team == null || team.isLocked()) return;
        if (changed) for (Step s : INVENTORY) {
            if (s.done(file, team) || !s.valid(file, p.server)) continue;
            var item = (ItemTask) file.getTask(s.child(0));
            if (!team.isCompleted(item) && held(p, item)) {
                remember(History.get(p.server), team, s, 0, p);
            }
        }
        // FTB's own ray cast and timer remain authoritative, including the track station.
        // Never substitute a registered building for a player's observation.
        if (looking) for (Step s : SIGHTS) {
            if (!s.open(file, team) || !s.valid(file, p.server)) continue;
            var sight = (ObservationTask) file.getTask(s.child(s.rules().length - 1));
            if (!team.isCompleted(sight)) sight.submitTask(team, p);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            revisions.remove(p.getUUID());
            lights.remove(p.getUUID());
            uses.remove(p.getUUID());
        }
    }

    private static void credit(TeamData team, Task task) {
        if (team.isLocked() || team.isCompleted(task) || task instanceof CheckmarkTask
                || task instanceof ObservationTask) return;
        // A pre-unlock max value may lack the completion event. Re-setting an
        // unchanged number is a no-op in FTB, so only re-signal it after fresh proof.
        if (team.getProgress(task) == task.getMaxProgress()) team.markTaskCompleted(task);
        else team.setProgress(task, task.getMaxProgress());
    }

    // A real witness is required even while a quest is locked. Only FTB's own
    // progress API changes a child task. No vanilla advancement is ever issued.
    private static void reconcile(History h, ServerQuestFile file, TeamData team, List<ServerPlayer> players,
                                  Step step, CompoundTag city) {
        if (team.isLocked()) return;
        boolean open = step.open(file, team);
        var memory = h.teams.getCompound(team.getTeamId().toString());
        for (int i = 0; i < step.rules().length; i++) {
            var rule = step.rules()[i];
            if (rule.kind() == Kind.OBSERVE || rule.kind() == Kind.SIGN) continue;
            var t = file.getTask(step.child(i));
            String key = proofKey(step, i);
            if (!team.isCompleted(t)) {
                if (rule.kind() == Kind.CITY) {
                    if (open && city != null && cityProof(step.code(), city)) {
                        credit(team, t);
                    }
                } else if (open && retainable(step, rule) && memory.hasUUID(key)) {
                    credit(team, t);
                } else if (open || retainable(step, rule) && !memory.hasUUID(key)) {
                    for (var p : players) {
                        boolean met = switch (rule.kind()) {
                            case ADV -> ((AdvancementTask)t).canSubmit(team, p);
                            case DIMENSION -> ((DimensionTask)t).canSubmit(team, p);
                            case ITEM -> held(p, (ItemTask)t);
                            default -> false;
                        };
                        if (!met && !equivalent(step, p)) continue;
                        if (!open) remember(h, team, step, i, p);
                        else if (!met || t instanceof ItemTask || team.getProgress(t) == t.getMaxProgress()) credit(team, t);
                        else t.submitTask(team, p);
                        break;
                    }
                }
            }
            if (team.isCompleted(t) && memory.contains(key)) {
                memory.remove(key);
                h.setDirty();
            }
        }
    }

    private static String mismatch = "";
    private static String missingAdvancements = "";
    private static boolean checked;
    private static boolean capitalHall(IColony c) {
        var hall = c.getServerBuildingManager().getTownHall();
        return hall != null && hall.getColony() == c && hall.isBuilt() && hall.getBuildingLevel() >= 5;
    }

    private static void settle(MinecraftServer server, History h, List<IColony> colonies) {
        var file = ServerQuestFile.getInstance().orElse(null);
        if (file == null || !FTBTeamsAPI.api().isManagerLoaded()) return;
        var valid = new ArrayList<Step>();
        var errors = new ArrayList<String>();
        var unavailable = new ArrayList<String>();
        for (Step s : MAIN) {
            if (s.valid(file, server)) valid.add(s);
            else errors.add(s.title());
            for (var rule : s.rules()) {
                if ((rule.kind() == Kind.ADV || rule.kind() == Kind.CITY)
                        && server.getAdvancements().get(ResourceLocation.parse(rule.target())) == null) {
                    unavailable.add(rule.target());
                }
            }
        }
        String warning = String.join("、", errors);
        String absent = String.join("、", unavailable);
        if (!checked || !mismatch.equals(warning) || !missingAdvancements.equals(absent)) {
            checked = true;
            mismatch = warning;
            missingAdvancements = absent;
            System.out.println("[MCC] mainline definitions " + valid.size() + "/53; advancements "
                    + (50 - unavailable.size()) + "/50. " + warning + " " + absent);
        }
        var active = new HashMap<TeamData, List<ServerPlayer>>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!real(p)) continue;
            var team = teamFor(file, p.getUUID());
            if (team != null && !team.isLocked()) active.computeIfAbsent(team, k -> new ArrayList<>()).add(p);
        }
        for (var group : active.entrySet()) {
            for (Step s : valid) if (!s.city()) {
                reconcile(h, file, group.getKey(), group.getValue(), s, null);
            }
        }
        for (IColony c : colonies) {
            if (!(c.getWorld() instanceof ServerLevel level) || level.getServer() != server) continue;
            var team = teamFor(file, c.getPermissions().getOwner());
            if (team == null || team.isLocked()) continue;
            CompoundTag r = h.records.getCompound(key(c));
            boolean complete = valid.size() == MAIN.size() && capitalHall(c);
            for (Step s : valid) {
                if (s.city()) {
                    // Never combine one colony's housing/production with another's population.
                    boolean same = cityProof(s.code(), r);
                    if (!same) complete = false;
                    if (same && (s.code() != 0x070007 || complete)) {
                        reconcile(h, file, team, List.of(), s, r);
                    }
                }
                if (!s.done(file, team)) complete = false;
            }
            if (complete && !r.getBoolean("crowned")) {
                r.putBoolean("crowned", true);
                r.putUUID("crownTeam", team.getTeamId());
                r.putLong("crownTick", server.overworld().getGameTime());
                h.setDirty();
                for (var p : server.getPlayerList().getPlayers()) {
                    if (allowed(c, p)) Mcc.tell(p, "澄港加冕 · " + c.getName() + " 已成为王城。");
                }
                System.out.println("[MCC] crowned " + key(c) + " team=" + team.getTeamId());
            }
        }
    }

    private static String hint(Step s) {
        return switch (s.code()) {
            case 0x010004 -> "建村并注视市政厅方块";
            case 0x010005 -> "给建筑工小屋派建造工单";
            case 0x030005 -> "随身带齐 8 张铁板";
            case 0x040002 -> "带 1 颗下界石英";
            case 0x050003 -> "带齐 2 个列车站点";
            case 0x050009 -> "复查下界线路并注视车站";
            case 0x05000A -> "无人往返核账后取出 8 枚铜锭，亲自勾签收";
            case 0x060005 -> "屠龙或穿过外岛折跃门";
            case 0x060006 -> "随身带齐 2 块末地石";
            case 0x070002 -> "注视大学方块";
            case 0x070007 -> "本城曾达 75 人并完成其余主线";
            default -> s.title();
        };
    }

    private static void progress(ServerPlayer p, IColony c, CompoundTag r) {
        var file = ServerQuestFile.getInstance().orElse(null);
        var team = file == null ? null : teamFor(file, p.getUUID());
        if (team == null) {
            Mcc.tell(p, "FTB 队伍或任务书尚未就绪，请稍后再查。");
            return;
        }
        var memory = History.get(p.server).teams.getCompound(team.getTeamId().toString());
        int finished = 0, nativeDone = 0;
        var next = new ArrayList<String>();
        var pending = new ArrayList<String>();
        var missing = new ArrayList<String>();
        var incomplete = new ArrayList<String>();
        for (Step s : MAIN) {
            if (s.city()) {
                if (cityProof(s.code(), r)) nativeDone++;
                else if (missing.size() < 3) missing.add(s.title());
            }
            if (s.done(file, team)) { finished++; continue; }
            var q = file.getQuest(s.id());
            if (q != null && team.isCompleted(q)) incomplete.add(s.title());
            if (s.open(file, team) && next.size() < 4) next.add(hint(s));
            for (int i = 0; i < s.rules().length; i++) {
                if (memory.hasUUID(proofKey(s, i))) {
                    pending.add(s.title());
                    break;
                }
            }
        }
        Mcc.tell(p, "队伍主线 " + finished + "/53" + (team.isLocked() ? "（进度锁定）" : "")
                + (next.isEmpty() ? "" : " · 可推进 " + String.join("、", next)));
        if (!mismatch.isEmpty()) Mcc.tell(p, "任务定义不符，暂停对应补记和加冕 · " + mismatch);
        if (!missingAdvancements.isEmpty()) Mcc.tell(p, "服务器未加载成就 · " + missingAdvancements);
        if (!incomplete.isEmpty()) Mcc.tell(p, "已完成节点缺子任务记录，请复核迁移 · " + String.join("、", incomplete));
        if (!pending.isEmpty()) Mcc.tell(p, "已留存前置未齐的证据 · " + String.join("、", pending));
        if (c == null) return;
        if (finished == MAIN.size() && !r.getBoolean("crowned") && !capitalHall(c)) {
            Mcc.tell(p, "当前领地尚缺实际完工的五级市政厅。");
        }
        Mcc.tell(p, "本城工单、完工和人口 " + nativeDone + "/15"
                + (missing.isEmpty() ? "" : " · 尚缺 " + String.join("、", missing)));
        if (teamFor(file, c.getPermissions().getOwner()) != team) {
            Mcc.tell(p, "当前队伍与领主队伍不同。王城按领主队伍的主线验收。");
        }
    }

    public static void status(ServerPlayer p) {
        IColony c = linked(p, IColonyManager.getInstance().getAllColonies());
        var r = c == null ? new CompoundTag() : History.get(p.server).observe(c);
        publish(p, c, r);
        progress(p, c, r);
        if (c == null) {
            Mcc.tell(p, "尚未关联领地。建村，或获领地方块放置权限后进入该领地。");
            return;
        }
        var hall = c.getServerBuildingManager().getTownHall();
        Mcc.tell(p, c.getName() + " #" + c.getID() + " · 登记人口 " + r.getInt("now")
                + "，曾达 " + r.getInt("peak") + "，正式住宅在住 " + r.getInt("housed")
                + " · 市政厅 " + (hall == null ? 0 : hall.getBuildingLevel())
                + " 级 · " + (r.getBoolean("crowned") ? "已加冕" : "未加冕"));
        Mcc.tell(p, !r.getBoolean("occupied") ? "等一位居民入住已建好的正式住宅。"
                : Mcc.data(p).getBoolean("ult_12") ? "住宅已有入住记录，已领悟万家灯火。"
                : "mcc:origin_01".equals(Mcc.origin(p)) ? "住宅已有入住记录。天厌无法领悟万家灯火。"
                : "住宅已有入住记录。夜间回到领地，亲手放置火把。");
    }

    private record Use(int tick, BlockPos clicked, boolean soul) {}
    private record Light(ServerLevel level, BlockPos pos, BlockState state, String colony) {}
    private static final Map<UUID, Use> uses = new HashMap<>();
    private static final Map<UUID, Light> lights = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hand(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer || p.isSpectator()
                || e.isCanceled() || !Mcc.ready(p) || Mcc.data(p).getBoolean("ult_12")) return;
        boolean soul = e.getItemStack().is(Items.SOUL_TORCH);
        if (soul || e.getItemStack().is(Items.TORCH)) {
            uses.put(p.getUUID(), new Use(p.server.getTickCount(), e.getPos().immutable(), soul));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void place(BlockEvent.EntityPlaceEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer
                || e.getLevel() != p.serverLevel() || p.isSpectator()) return;
        Use use = uses.remove(p.getUUID());
        BlockPos pos = e.getPos();
        if (use == null || use.tick() != p.server.getTickCount() || use.clicked().distManhattan(pos) > 1
                || !p.canInteractWithBlock(pos, 1.0)) return;
        var state = e.getPlacedBlock();
        if (e.getBlockSnapshot().getState().equals(state)) return;
        if (use.soul() ? !(state.is(Blocks.SOUL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH))
                       : !(state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH))) return;
        var level = p.serverLevel();
        long time = Math.floorMod(level.getDayTime(), 24000L);
        if (!level.isNight() || time < 13000 || time >= 23000) return;
        var c = IColonyManager.getInstance().getColonyByPosFromWorld(level, pos);
        if (!allowed(c, p) || !c.isCoordInColony(level, p.blockPosition())) return;
        if (!History.get(p.server).observe(c).getBoolean("occupied")) return;
        lights.put(p.getUUID(), new Light(level, pos.immutable(), state, key(c)));
    }

    // A later listener can cancel placement. Verify the final block before awarding anything.
    private static void confirm(MinecraftServer server, UUID id, Light light) {
        var p = server.getPlayerList().getPlayer(id);
        if (p == null || !p.isAlive() || p.serverLevel() != light.level() || !Mcc.ready(p)
                || Mcc.data(p).getBoolean("ult_12") || !light.level().isLoaded(light.pos())
                || !light.level().getBlockState(light.pos()).equals(light.state())) return;
        var c = IColonyManager.getInstance().getColonyByPosFromWorld(light.level(), light.pos());
        if (!allowed(c, p) || !key(c).equals(light.colony())) return;
        var r = History.get(server).observe(c);
        if (!r.getBoolean("occupied")) return;
        publish(p, c, r);
        Mcc.unlock(p, "mcc:ult_12");
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        var server = e.getServer();
        uses.clear();
        lights.forEach((id, light) -> confirm(server, id, light));
        lights.clear();
        if (!refresh && server.getTickCount() % 20 != 0) return;
        refresh = false;
        var history = History.get(server);
        var colonies = IColonyManager.getInstance().getAllColonies();
        for (var c : colonies) {
            if (c.getWorld() instanceof ServerLevel level && level.getServer() == server) {
                history.observe(c);
            }
        }
        settle(server, history, colonies);
        for (var p : server.getPlayerList().getPlayers()) {
            if (p instanceof FakePlayer) continue;
            var c = linked(p, colonies);
            publish(p, c, c == null ? new CompoundTag() : history.records.getCompound(key(c)));
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        mismatch = "";
        missingAdvancements = "";
        checked = false;
        revisions.clear();
        uses.clear();
        lights.clear();
        refresh = false;
    }
}
