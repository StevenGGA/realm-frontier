package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import dev.realm.frontier.Panel;
import dev.realm.frontier.HarborManual;
import java.util.*;
import java.util.function.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class City {
    private City() {}
    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(City::tick);
        NeoForge.EVENT_BUS.addListener(City::joined);
        NeoForge.EVENT_BUS.addListener(City::left);
        NeoForge.EVENT_BUS.addListener(City::breaking);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,City::pierBreak);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,City::pierPlace);
        NeoForge.EVENT_BUS.addListener(City::interact);
        NeoForge.EVENT_BUS.addListener(City::attacked);
        NeoForge.EVENT_BUS.addListener(Conversation::meet);
        NeoForge.EVENT_BUS.addListener(Conversation::commands);
    }

    private static void tick(ServerTickEvent.Post event) {
        ServerLevel level=event.getServer().overworld();
        long now=level.getGameTime();
        if (now%20!=0) return;
        TownBook data=TownBook.get(event.getServer());
        if (data.lastTick==now) return;
        data.lastTick=now;
        for (Town town:data.towns.values()) {
            if (TownShops.advance(level,town,now)) data.setDirty();
            if (!level.hasChunkAt(town.centre)) continue;
            Charter.advance(level,town,now);
            Residents.tick(level,town,now);
            data.setDirty();
        }
    }
    private static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Villager v
            && v.getPersistentData().hasUUID(Works.STAMP)) Residents.schedule(v,level);
    }
    private static void left(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Villager v)
            || !v.getPersistentData().hasUUID(Works.STAMP) || v.getRemovalReason()==null || !v.getRemovalReason().shouldDestroy()) return;
        TownBook book=TownBook.get(level.getServer());
        Town town=book.towns.get(v.getPersistentData().getUUID(Works.STAMP));
        if (town==null) return;
        Person p=town.people.get(v.getUUID());
        if (p!=null) { Residents.departed(town,p,level.getServer().overworld().getGameTime()); book.setDirty(); }
    }
    private static Town barrel(ServerLevel level,BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity box) || !box.getPersistentData().hasUUID(Works.STAMP)) return null;
        Town town=TownBook.get(level.getServer()).towns.get(box.getPersistentData().getUUID(Works.STAMP));
        return town!=null && town.centre.equals(pos) && level==level.getServer().overworld() ? town : null;
    }
    /** Limit protection to the chartered barrel and blocks actually in completed plans. */
    public static boolean mayModify(ServerPlayer p,BlockPos pos) {
        ServerLevel level=p.serverLevel();
        if (level!=p.server.overworld()) return true;
        if (!level.hasChunkAt(pos)) return false;
        if (PlantBuilding.protectedAt(p,pos)) return false;
        if (level.getBlockState(pos).is(Blocks.BARREL)) {
            Town t=barrel(level,pos);
            if (t!=null) return !p.isFakePlayer() && t.owner.equals(p.getUUID());
        }
        for (Town town:TownBook.get(p.server).towns.values()) {
            int dx=pos.getX()-town.centre.getX(), dz=pos.getZ()-town.centre.getZ(), dy=pos.getY()-town.centre.getY();
            if(town.manages(p.getUUID())&&!p.isFakePlayer())continue;
            if(dy>=-8&&dy<=12&&Dock.protects(level,town,pos))return false;
            if(town.charter.protectedAt(town,pos))return false;
            if (dy < -8 || dy>20 || Math.abs(dx)>263 || Math.abs(dz)>263) continue;
            if (dy==0 && dx==1 && (dz==0 || dz==-1) && Works.campReady(level,town)) return false;
            int tile=parcel(dx,dz,town.stride);
            Plot plot=town.plots.get(tile);
            if (plot==null || !plot.built) continue;
            // Freight stations and factory machinery stay claimed if the town depot unloads.
            if (plot.zone!=Zone.WHARF && plot.plant==null && Works.depot(level,town)==null) continue;
            var target=Works.completed(town,tile).blocks().get(pos);
            if (target!=null && level.getBlockState(pos).is(target.getBlock())) return false;
        }
        return true;
    }
    private static void breaking(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p && !mayModify(p,event.getPos())) event.setCanceled(true);
    }
    private static void pierBreak(BlockEvent.BreakEvent event){
        if(!event.isCanceled()&&event.getLevel() instanceof ServerLevel level)edited(level,event.getPos());
    }
    private static void edited(ServerLevel level,BlockPos pos){
        Dock.edited(level,pos);
        PlantBuilding.touch(level,pos,null);
    }
    private static void pierPlace(BlockEvent.EntityPlaceEvent event){
        if(event.isCanceled()||!(event.getLevel() instanceof ServerLevel level))return;
        if(event.getEntity() instanceof ServerPlayer p && (PlantBuilding.protectedAt(p,event.getPos())
            ||event instanceof BlockEvent.EntityMultiPlaceEvent multi
               &&multi.getReplacedBlockSnapshots().stream().anyMatch(s->PlantBuilding.protectedAt(p,s.getPos())))){
            event.setCanceled(true);
            return;
        }
        if(event instanceof BlockEvent.EntityMultiPlaceEvent multi)
            for(var snap:multi.getReplacedBlockSnapshots())edited(level,snap.getPos());
        else edited(level,event.getPos());
    }
    private static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer p)) return;
        var state=level.getBlockState(event.getPos());
        Town town=state.is(Blocks.BARREL) ? barrel(level,event.getPos()) : null;
        if (state.hasBlockEntity()&&PlantBuilding.protectedAt(p,event.getPos())
            || !PlantBuilding.touch(level,event.getPos(),p)
            || town!=null && (p.isFakePlayer() || !town.manages(p.getUUID()))
            || (state.is(Blocks.WHITE_BED) || state.is(Blocks.BARREL) && town==null) && !mayModify(p,event.getPos())) {
            event.setCancellationResult(InteractionResult.FAIL); event.setCanceled(true);
        }
    }
    private static void attacked(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Villager v) || !(event.getSource().getEntity() instanceof ServerPlayer p)
            || !v.getPersistentData().hasUUID(Works.STAMP)) return;
        Town t=TownBook.get(p.server).towns.get(v.getPersistentData().getUUID(Works.STAMP));
        if (t!=null && t.people.containsKey(v.getUUID()) && (p.isFakePlayer() || !p.getUUID().equals(t.owner))) event.setCanceled(true);
    }
    /** A standing order only applies at the same physical depot, under the same owner, while loaded. */
    public static int transferGrain(ServerLevel level, UUID owner, int x, int z, int available, int policy){
        if(owner==null||policy<1||policy>2||!level.getServer().isSameThread()||level!=level.getServer().overworld())return 0;
        for(Town t:TownBook.get(level.getServer()).towns.values()){
            if(!owner.equals(t.owner)||x!=t.centre.getX()||z!=t.centre.getZ()||!level.isPositionEntityTicking(t.centre)
                    ||!Works.free(level,t.centre))continue;
            var depot=Works.depot(level,t);
            if(depot==null)return 0;
            int stored=Works.stock(depot,Items.WHEAT);
            int reserve=Math.max(9,6*t.living());
            if(policy==1&&stored>=reserve+3&&available<=Integer.MAX_VALUE-3&&Works.trade(depot,Map.of(Items.WHEAT,3),null,0)){
                t.log(level.getGameTime(),"余粮入市 · 镇仓运出 3 小麦");
                TownBook.get(level.getServer()).setDirty();
                return 3;
            }
            if(policy==2&&stored<=reserve-3&&available>=3&&Works.trade(depot,Map.of(),Items.WHEAT,3)){
                t.log(level.getGameTime(),"商栈补粮 · 镇仓收到 3 小麦");
                TownBook.get(level.getServer()).setDirty();
                return -3;
            }
        }
        return 0;
    }
    public record Guide(BlockPos centre,int stride,boolean road,boolean home,boolean field,boolean mill,
                        boolean wharf,boolean pending,boolean staffed,boolean camp) {}
    /** Summary of planning records, never a block scan or a construction permission. */
    public static Optional<Guide> guide(ServerPlayer p) {
        return TownBook.get(p.server).towns.values().stream().filter(t -> t.manages(p.getUUID()))
            .min(Comparator.comparingDouble(t -> p.distanceToSqr(t.centre.getCenter()))).map(t -> {
                Set<Zone> built=EnumSet.noneOf(Zone.class);
                boolean pending=false;
                for (var plot:t.plots.values()) {
                    if(plot.built&&plot.plant==null)built.add(plot.zone);
                    if(plot.pending())pending=true;
                }
                return new Guide(t.centre,t.stride,built.contains(Zone.ROAD),built.contains(Zone.HOME),
                    built.contains(Zone.FIELD),built.contains(Zone.MILL),built.contains(Zone.WHARF),pending,t.living()>0,t.camp);
            });
    }
    public static Optional<BlockPos> home(ServerPlayer p) {
        return TownBook.get(p.server).towns.values().stream().filter(t -> t.owner.equals(p.getUUID())).map(t -> t.centre).findFirst();
    }
    static void say(ServerPlayer p,String message) {
        if (message!=null) p.sendSystemMessage(Component.literal("自由镇 · "+message));
    }
    static boolean local(ServerPlayer p, Town t) {
        return p.serverLevel()==p.server.overworld() && p.isAlive() && !p.isSpectator() && !p.isFakePlayer() && p.mayBuild()
            && p.distanceToSqr(t.centre.getCenter())<=64*64 && t.manages(p.getUUID())
            && TownBook.get(p.server).towns.get(t.seal)==t && Works.free(p.serverLevel(),t.centre)
            && p.serverLevel().mayInteract(p,t.centre);
    }
    static Consumer<ServerPlayer> act(Town t, boolean owner, Consumer<ServerPlayer> command) {
        return p -> {
            if (!local(p,t) || owner && !t.owner.equals(p.getUUID()) || Works.depot(p.serverLevel(),t)==null) {
                say(p,"请回到自己的镇仓附近，检查权限与领地。"); return;
            }
            command.accept(p);
            TownBook.get(p.server).setDirty();
        };
    }
    private static void main(ServerPlayer p) { Panel.open(p,"自由镇 · 规划与家系",City::page); }
    static void back(Panel ui) { ui.add(Items.ARROW,"返回自由镇","查看生产与治理",City::main); }
    private static String on(boolean value) { return value?"开":"关"; }
    private static String coord(BlockPos point) { return point.toShortString(); }
    private static Item icon(Zone zone) {
        return switch (zone) {
            case ROAD -> Items.COBBLESTONE_SLAB; case HOME -> Items.WHITE_BED;
            case FIELD -> Items.WHEAT; case MILL -> Items.CRAFTING_TABLE; case WHARF -> Items.OAK_CHEST_BOAT;
        };
    }

    static void found(ServerPlayer p, BlockPos pos, Town restore) {
        ServerLevel level=p.serverLevel(); TownBook book=TownBook.get(p.server);
        if (level!=p.server.overworld() || !p.mayBuild() || p.isFakePlayer() || !p.isAlive() || p.isSpectator()
            || p.distanceToSqr(pos.getCenter())>25) { say(p,"请在主世界走近预定仓址。"); return; }
        if (restore!=null && (!local(p,restore) || !restore.owner.equals(p.getUUID()) || !restore.centre.equals(pos))) return;
        long count=book.towns.values().stream().filter(t -> t.owner.equals(p.getUUID())).count();
        if (restore==null && count>=4) { say(p,"每位领主最多管理四座自由镇。"); return; }
        for (Town other:book.towns.values()) if (other!=restore &&
            Math.max(Math.abs(pos.getX()-other.centre.getX()),Math.abs(pos.getZ()-other.centre.getZ()))<85) {
            say(p,"离其他自由镇太近，请将仓址相隔至少85格。"); return;
        }
        for(Town other:book.towns.values())if(other!=restore){
            for(int n:other.charter.reservations.keySet()){
                var spot=other.origin(n);
                if(Math.abs(pos.getX()-spot.getX())<=50&&Math.abs(pos.getZ()-spot.getZ())<=50){
                    say(p,"该位置与已规划街区重叠。");return;
                }
            }
        }
        String problem=Works.survey(level,pos,0,2,p);
        if (problem!=null) { say(p,problem); return; }
        Town t=restore!=null ? restore : new Town(UUID.randomUUID(),p.getUUID(),pos,p.getGameProfile().getName()+"镇"+(count+1));
        if(restore==null)t.region=Architecture.Region.local(level,pos).ordinal();
        problem=Works.place(level,p,p.getInventory(),new Works.Design(Map.of(pos,Blocks.BARREL.defaultBlockState()),Map.of(Items.BARREL,1),null));
        if (problem!=null) { say(p,problem); return; }
        if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity box)) { say(p,"仓址已变化"); return; }
        box.getPersistentData().putUUID(Works.STAMP,t.seal); box.setChanged();
        book.towns.put(t.seal,t); book.setDirty();
        t.log(level.getGameTime(),restore==null?"镇仓落成。可先放入白床和3面包，在居民页搭营床迎接开拓者。":"镇仓修复，未补发物品。");
        say(p,t.notice);
    }

    public static void page(ServerPlayer p,Panel ui) {
        TownBook book=TownBook.get(p.server);
        Town t=book.towns.values().stream().filter(a -> local(p,a))
            .min(Comparator.comparingDouble(a -> p.distanceToSqr(a.centre.getCenter()))).orElse(null);
        if (t==null) {
            BlockPos point=p.blockPosition().relative(p.getDirection(),2);
            ui.info(Items.MAP,"野外独立建镇","选主世界殖民地外的平地。自由镇与市政厅各管自己的居民。无需任何雇工。木桶四周各留42格发展空间。");
            ui.add(Items.BARREL,"消耗1木桶 · 建镇","仓址 "+coord(point)+"，脚前两格。请先清理草和杂物。不同城镇至少间隔85格。",u -> found(u,point,null));
            for (Town own:book.towns.values()) if (own.manages(p.getUUID()) && ui.size()<42)
                ui.info(Items.COMPASS,own.name,coord(own.centre)+" · 请回到仓址64格内。若原生殖民地已覆盖镇仓，将暂停自由镇运行。");
            HarborManual.link(ui);
            return;
        }
        ServerLevel level=p.serverLevel();
        var box=Works.depot(level,t);
        if (box==null) {
            ui.add(Items.BARREL,"镇仓丢失 · 原址重建","领主在 "+coord(t.centre)+" 旁消耗1木桶，原地须为空。",u -> found(u,t.centre,t));
            HarborManual.link(ui);
            return;
        }
        ui.info(Items.BARREL,t.name+" · "+Works.levelName(t)+" · "+t.living()+"人","镇仓 "+coord(t.centre)+"，右键木桶存取。\n可用床位 "+Residents.beds(level,t).size()+" · 面包 "+Works.stock(box,Items.BREAD)+"\n"+t.notice);
        if(t.stride==17)CharterPage.link(ui,t);
        ui.add(Items.MAP,"内城 · 精确下单","上北下南，每格"+t.stride+"×"+t.stride+"。圈定住宅、麦田和加工棚候选地，再开自动规划。工商业镇可在路和水之间圈出货亭。道路和精确下单可直接派工。",u -> map(u,t,Zone.HOME));
        ui.add(Items.CRAFTING_TABLE,"工单与生产","缺料请查材料清单。加工棚和田地可亲自值守，也可招居民轮班。",u -> orders(u,t));
        ui.add(Items.EMERALD,"居民 · 家系与轮班","镇仓放入1白床、3面包。先搭营床，再迎开拓者。首人担任镇长，开启自动规划后自行选址与调岗。",u -> roster(u,t));
        ui.info(Items.WRITABLE_BOOK,"拜访居民","手持领主手册右键镇民，或在他身旁输入 /问 缺什么材料、/问 工期、/问 家庭、/问 工作。只查询本镇账册。");
        ui.add(Items.WRITABLE_BOOK,"治理 · "+t.personName(t.governor),"自动规划、人口政策与委任。迁入和婚育默认关闭。",u -> government(u,t));
        if(t.stride==17){
            var region=Architecture.Region.values()[t.region];
            ui.info(Items.BRICKS,region.title+" · "+Works.levelName(t),region.note+
                "\n工商业镇需建成道路、住宅、麦田各一，另需加工坊或工厂一座。\n自治城再需第二条道路、第二栋住宅，并有一栋完成扩建。"+
                "\n住宅、加工坊、工厂和船厂可在工单详情扩建。住宅每期增两床。工商业镇可建小船厂并扩建至蒸汽船厂，自治城可建远洋造船厂。\n"+Works.progress(t));
        }
        ui.add(Items.BOOK,"城镇年表","记录最近16件大事及历代族谱。",u -> history(u,t));
        HarborManual.link(ui);
        if(t.stride==17){
            ui.add(Items.IRON_PICKAXE,"工厂 · 建造与生产","选一座工厂、圈定整块厂址。备料后可由营造工施工，也能亲建。\n工厂独立于百工坊。地块详情可管理自动扩建。",Factories::open);
            ShopPanel.link(ui,t);
        }
    }

    private static void map(ServerPlayer p,Town t,Zone brush) {
        map(p,t,brush,true);
    }
    private static void map(ServerPlayer p,Town t,Zone brush,boolean district) {
        boolean zoning=district && brush!=Zone.ROAD;
        Panel.open(p,"自由镇地图 · "+(zoning?"圈区":"下单")+" · "+brush.title,(user,ui) -> {
            if (!local(user,t)) { back(ui); return; }
            ui.grid(5,25);
            for (int n=0;n<WINDOW;n++) {
                final int tile=n;
                String pos=coord(t.spot(tile));
                int anchor=t.claim(tile);
                Plot plot=t.plots.get(anchor);
                if (tile==CENTRE) ui.info(Items.BARREL,"镇仓 · "+pos,"北在上方。每格以图示坐标为中心，向外各"+(t.stride/2)+"格。");
                else if(plot!=null&&anchor!=tile)ui.add(Items.IRON_BARS,"厂房侧翼 · "+plot.plant.title,
                    pos+"\n已并入 #"+(anchor+1)+"，点击管理主厂。",q->detail(q,t,anchor));
                else if (plot!=null) ui.add(plot.built ? icon(plot.zone) : Items.PAPER,(Dock.pending(plot)?Dock.progress(plot):plot.upgrading?"扩建 · ":plot.built?"已建 · ":"工单 · ")+Works.label(t,plot),pos+"\n"+Works.bill(t,plot),q -> detail(q,t,tile));
                else {
                    var quote=Works.quote(user.serverLevel(),t,tile,brush,user);
                    String issue=quote.issue();
                    Zone marked=t.districts.get(tile);
                    String hint = zoning ? (marked==brush ? "再次点击取消圈区" : "标为"+brush.title+"候选，自动规划按需选一格") : "点击下工单，再点此格可亲建";
                    ui.add(marked!=null ? icon(marked) : issue==null ? Items.LIME_STAINED_GLASS_PANE : Items.GRAY_STAINED_GLASS_PANE,
                        (marked==null ? "空地" : marked.title+"候选")+" · "+coord(quote.centre()),hint+"\n"+(issue==null ? quote.description() : issue),act(t,false,q -> {
                            if (t.occupied(tile)||t.charter.at(tile)!=null) return;
                            if (!zoning) reserve(q,t,tile,brush);
                            else if (t.districts.get(tile)==brush) t.districts.remove(tile);
                            else t.districts.put(tile,brush);
                        }));
                }
            }
            ui.add(Items.COMPASS,district?"圈区 → 精确下单":"下单 → 圈区","点此切换。圈区后镇长只在指定候选地内选址；未圈定的用途可选空地。道路始终逐格下单。",q -> map(q,t,brush,!district));
            for (Zone z:Zone.values()) {
                if(z==Zone.WHARF&&t.stride!=17)continue;
                String brief=z==Zone.WHARF?"一级小船厂 · 工商业镇解锁，前接道路，背靠 3×3 水面。岸厂落成后自动派工建坞，另备水上材料。\n":"";
                ui.add(icon(z),(z==brush?"✓ ":"")+z.title,brief+Works.bill(t,z),q -> map(q,t,z,district));
            }
            ui.add(Items.COMPASS,"自动选址","优先靠近镇仓与道路，下一张"+brush.title+"工单。",act(t,false,q -> {
                int tile=Works.choose(q.serverLevel(),t,brush,q);
                if (tile<0) say(q,"没有合适地块。查看灰格提示，清树或平整超过两格的高差。"); else reserve(q,t,tile,brush);
            }));
            ui.add(Items.PAPER,"施工队列","逐项检查用料与进度",q -> orders(q,t)); back(ui);
        });
    }

    private static void reserve(ServerPlayer p,Town t,int tile,Zone zone) {
        if (t.occupied(tile)||t.charter.at(tile)!=null) { say(p,"此格已有规划。"); return; }
        String issue=Works.survey(p.serverLevel(),t,tile,zone,p);
        if (issue!=null) { say(p,issue); return; }
        if(Works.reserve(p.serverLevel(),t,tile,zone,p)==null){say(p,"地块已变化，请刷新");return;} t.log(p.serverLevel().getGameTime(),"已规划"+zone.title+" · "+coord(t.spot(tile)));
        say(p,t.notice);
    }

    static void orders(ServerPlayer p,Town t) {orders(p,t,0);}
    static void orders(ServerPlayer p,Town t,int page) {
        Panel.open(p,"自由镇 · 工单与生产",(u,ui) -> {
            if (local(u,t)) {
                ui.add(Items.MAP,"新增规划","镇仓支出只接受未改名的普通材料。",q -> map(q,t,Zone.HOME));
                var box=Works.depot(u.serverLevel(),t);
                if(page>0)ui.add(Items.ARROW,"上一页","",q->orders(q,t,page-1));
                if((page+1)*40<t.plots.size())ui.add(Items.ARROW,"下一页","",q->orders(q,t,page+1));
                t.plots.entrySet().stream().skip(page*40L).limit(40).forEach(e -> {int n=e.getKey();Plot o=e.getValue();ui.add(icon(o.zone),(Dock.pending(o)?Dock.progress(o):o.upgrading?"扩建 · ":o.built?"已建 · ":"待建 · ")+Works.label(t,o),
                    coord(t.spot(n))+"\n"+Works.bill(t,o)+(!o.pending() || box==null ? "" : "\n"+Works.shortage(box, Works.plan(t,n,o.zone))),q -> detail(q,t,n));});
            }
            back(ui);
        });
    }

    static void detail(ServerPlayer p,Town t,int n) {
        Panel.open(p,"地块 · "+coord(t.spot(n)),(u,ui) -> {
            Plot o=t.plots.get(n);
            if (!local(u,t) || o==null) { back(ui); return; }
            if(o.legacyPlant){
                ui.info(Items.BARRIER,Works.label(t,o),PlantBuilding.LEGACY);
                back(ui);return;
            }
            boolean intact=o.built && Works.intact(u.serverLevel(),t,n,o.zone);
            var box=Works.depot(u.serverLevel(),t);
            String reason=Works.survey(u.serverLevel(),t,n,o.zone,u);
            String status=o.pending()?(box==null?"镇仓不可用":Works.shortage(box,Works.plan(t,n,o.zone)))+(reason==null?"\n请站在门前或地块外围，留出通道。":"\n"+reason)
                :intact?(o.assembling()?"本期完工，三期竣工后投产。":"已完工"):"建筑受损或未加载，请修复原结构";
            ui.info(icon(o.zone),Works.label(t,o),Works.bill(t,o)+"\n"+status);
            if(o.plant!=null)ui.info(Items.FILLED_MAP,"工厂占地",PlantBuilding.footprint(t,n,o));
            if(o.pending()){
                job(ui,t,n,o,Job.BUILD,o.upgrading?"亲自扩建 · 只支付本期增量":"亲建 · 从镇仓支付完整材料");
                if(o.upgrading)ui.add(Items.OAK_DOOR,"取消扩建","撤销本次工单，保留已完工的建筑和货物。"+(o.plant==null?"":"同时关闭工厂自动扩建。"),act(t,false,q->{
                    if(t.plots.get(n)==o&&o.upgrading){o.upgrading=false;o.pad.clear();if(o.plant!=null)o.autoGrow=false;}
                }));
            }
            if(o.built&&Works.grows(t,o)&&!o.upgrading&&o.stage<3){
                int target=o.stage+1;
                String upgrade=o.assembling()?"安排"+PlantBuilding.phase(target):"扩建至 "+(o.zone==Zone.WHARF?Wharf.title(target):target+" 级");
                int required=o.assembling()?2:target;
                String need=Architecture.LEVELS[required]+"解锁 · "+(o.plant==null?Works.bill(t,o.zone,target):PlantBuilding.bill(t,o.plant,target))+(o.zone==Zone.WHARF&&!o.detached?"\n岸厂完工后自动派工改建栈桥，水上另计材料。":"")+"\n保留原建筑。若需垫地基，工单将另列泥土。";
                if(o.ship!=null)ui.info(Items.IRON_BARS,upgrade,"请先完成或取消造船订单。\n"+need);
                else if(o.order!=null)ui.info(Items.IRON_BARS,upgrade,"请先结清百工坊委托。\n"+need);
                else if(Dock.pending(o))ui.info(Items.IRON_BARS,upgrade,"本期船坞仍在施工，请先完工或解除托管。");
                else if(Works.level(t)<required)ui.info(Items.IRON_BARS,upgrade,need);
                else ui.add(Items.BRICKS,upgrade,need,act(t,false,q->{
                    if(t.plots.get(n)!=o||o.stage+1!=target)return;
                    String err=Works.upgrade(q.serverLevel(),t,n,q);
                    say(q,err==null?t.notice:err);
                }));
            }
            if(intact&&o.zone==Zone.WHARF)Landing.controls(ui,u,t,n,o);
            if(o.built&&o.zone==Zone.WHARF){
                if(o.upgrading)ui.info(Items.IRON_BARS,"船厂扩建中","竣工或取消扩建后可接新船单。现有货桶和水运登记照常使用。");
                else {
                    Dock.controls(ui,u,t,n,o);
                    if(Dock.pending(o)&&o.ship==null)ui.info(Items.IRON_BARS,"水上船坞施工中","完工后开放船位。若要自行布置，领主可先暂停施工再解除托管。");
                    else Shipyard.controls(ui,u,t,n,o);
                }
            }
            if (o.built&&o.zone==Zone.FIELD) job(ui,t,n,o,Job.FARM,"收一株成熟小麦并留种");
            else if(o.plant!=null){
                ui.add(Items.IRON_PICKAXE,"工厂与生产","查看机器、订单和物料。",Factories::open);
                if(o.stage<3)ui.add(Items.LEVER,"自动扩建 · "+on(o.autoGrow),"领主可切换。镇级达标且镇仓备齐后，自动申请下一期。已下单的工程请点「取消扩建」。",act(t,true,q->{
                    if(t.plots.get(n)==o&&o.stage<3)o.autoGrow=!o.autoGrow;
                }));
            }
            else if (o.built&&o.zone==Zone.MILL) {
                job(ui,t,n,o,Job.SAW,"锯木 · 每份 1 原木制 4 木板");
                job(ui,t,n,o,Job.BAKE,"烘焙 · 每份 3 小麦制 1 面包");
                if(t.stride==17)ShopPanel.shopLink(ui,t,n,o,u.serverLevel().getGameTime());
            }
            ui.add(Items.BARRIER,o.built?"注销地块":"撤销工单","只清除登记，原有方块与物资不动，床位将失效。",act(t,o.built,q -> {
                if(o.ship!=null){say(q,"先在船坞取消或完成在建订单。");return;}
                if(o.order!=null){say(q,"请先结清百工坊委托，领回成品和余料。");return;}
                if(Dock.pending(o)){say(q,"请先完成本期船坞或解除托管。");return;}
                if (t.plots.get(n)==o && (!o.built || t.owner.equals(q.getUUID()))) {
                    t.plots.remove(n);
                    if(o.zone==Zone.WHARF)t.districts.remove(n);
                    t.log(q.serverLevel().getGameTime(),"注销"+o.zone.title); orders(q,t);
                }
            }));
            ui.add(Items.MAP,"返回地图","继续规划",q -> map(q,t,o.zone)); back(ui);
        });
    }

    private static void job(Panel ui,Town t,int n,Plot expected,Job job,String title) {
        ui.add(Items.IRON_AXE,title,"请靠近地块中心12格内，材料和产物都走镇仓。",act(t,false,p -> {
            if (t.plots.get(n)!=expected || !PlantBuilding.near(t,n,p)) { say(p,"请靠近目标中心12格内，再打开工单。"); return; }
            String problem=Residents.operate(p.serverLevel(),t,n,job,p);
            say(p,problem==null?"已完成"+job.title:problem);
        }));
    }

    private static void roster(ServerPlayer p,Town t) {
        Panel.open(p,"居民与家庭",(u,ui) -> {
            if (local(u,t)) {
                if (!Works.campReady(u.serverLevel(),t)) ui.add(Items.WHITE_BED,"搭开拓营床","镇仓放1白床，领主在镇仓5格内确认。在木桶东侧搭床，居民可从这里起步。",act(t,true,q -> say(q,Works.shelter(q,t))));
                ui.add(Items.BREAD,t.living()==0?"迎接首位开拓者":"迎接一名移民","需要1张空床和镇仓3面包，镇仓南侧留空。每2游戏日可迁入一人。",act(t,true,q -> {
                    String problem=Residents.arrive(q.serverLevel(),t,null); say(q,problem==null?t.notice:problem);
                }));
                for (Person r:t.people.values()) if (r.alive()) ui.add(Items.PLAYER_HEAD,
                    r.name+" · "+r.age(u.serverLevel().getGameTime())+"岁 · "+r.job.title,r.task,q -> person(q,t,r));
            }
            back(ui);
        });
    }

    private static String kin(Town t,Person r) {
        return "双亲 "+t.personName(r.parentA)+"、"+t.personName(r.parentB)+"\n伴侣 "+t.personName(r.spouse)
            +"\n体魄 "+r.health+" · 手艺 "+r.craft+" · 悟性 "+r.insight;
    }

    static void person(ServerPlayer p,Town t,Person r) {
        Panel.open(p,r.name+" · 居民档案",(u,ui) -> {
            if (!local(u,t) || !r.alive()) { back(ui); return; }
            long now=u.serverLevel().getGameTime();
            ui.info(Items.PLAYER_HEAD,r.name+" · "+r.age(now)+"岁",kin(t,r)+"\n"+r.task);
            ShopPanel.skills(ui,t,r);
            if (r.age(now)>=18) {
                ui.add(Items.IRON_PICKAXE,"调岗 · "+r.job.title+" Lv."+r.level(),"下一岗位 "+r.job.next().title+"。手动调岗后锁定岗位。每5次成果升一级，保留旧技艺。",act(t,false,q -> {
                    if (r.alive()) { r.job=r.job.next(); r.pinned=true; r.task="等待新班次"; }
                }));
                ui.add(Items.LEVER,"固定岗位 · "+on(r.pinned),"解除锁定后，开启自动规划的镇长可以按需调岗。",act(t,false,q -> r.pinned=!r.pinned));
                ui.add(Items.CLOCK,r.night?"夜班":"日班","切换上班与回家时段。",act(t,false,q -> r.night=!r.night));
                ui.add(Items.GOLDEN_HELMET,"委任镇长","镇长负责自治规划。去世后优先由成年子女继任，其次为最长者。",act(t,true,q -> {
                    if (r.alive()) { t.governor=r.id; t.log(q.serverLevel().getGameTime(),r.name+"受任镇长"); }
                }));
                if (r.spouse==null) ui.add(Items.POPPY,"与领主结为伴侣","领主本人在镇内确认。",act(t,true,q -> {
                    if (Residents.present(q.serverLevel(),t,r)==null || TownBook.get(q.server).towns.values().stream()
                        .flatMap(a -> a.people.values().stream()).anyMatch(a -> a.alive() && q.getUUID().equals(a.spouse))
                        || !Residents.marry(t,r,q.getUUID(),q.serverLevel().getGameTime())) say(q,"伴侣已婚、未在场或为近亲");
                }));
                else ui.add(Items.WHEAT,"迎接新生儿","双亲须在镇内，需1空床与3面包。每镇两游戏日至多一次。",act(t,true,q -> {
                    String problem=Residents.arrive(q.serverLevel(),t,r); say(q,problem==null?t.notice:problem);
                }));
            }
            ui.add(Items.HONEY_BOTTLE,"照料居民","镇仓消耗1面包，患病加用1蜂蜜瓶，返玻璃瓶。",act(t,false,q -> {
                var box=Works.depot(q.serverLevel(),t);
                Villager v=Residents.present(q.serverLevel(),t,r);
                if (box==null || v==null || (!r.sick && r.missed==0 && v.getHealth()>=v.getMaxHealth())) { say(q,"无需照料或居民未到场"); return; }
                if (!Works.trade(box,r.sick?Map.of(Items.BREAD,1,Items.HONEY_BOTTLE,1):Map.of(Items.BREAD,1),r.sick?Items.GLASS_BOTTLE:null,1)) {
                    say(q,"缺少食物或药物"); return;
                }
                r.sick=false; r.missed=0; v.heal(6); r.task="恢复健康";
            }));
            ui.add(Items.BOOK,"居民名册","查看其他人",q -> roster(q,t)); back(ui);
        });
    }

    static void government(ServerPlayer p,Town t) {
        Panel.open(p,"自由镇 · 治理",(u,ui) -> {
            if (!local(u,t) || !u.getUUID().equals(t.owner)) { ui.info(Items.BARRIER,"领主专属","只有领主可以调整政策"); back(ui); return; }
            ui.add(Items.MAP,"自动规划 · "+on(t.autonomy),"镇长按床位、耕地与储粮选址派岗，备料后可自动扩建。镇仓备料，施工格外保持通道。",act(t,true,q -> t.autonomy=!t.autonomy));
            ui.add(Items.BREAD,"自动迁入 · "+on(t.migration),"有2张空床和3面包时迎接一人，间隔2日。",act(t,true,q -> t.migration=!t.migration));
            ui.add(Items.POPPY,"自主婚育 · "+on(t.families),"无共同祖先的成年居民结伴，储粮足够时育儿。玩家家庭手动确认。",act(t,true,q -> t.families=!t.families));
            t.deputies.forEach((id,name) -> ui.add(Items.RED_DYE,"撤销 "+name,"撤销镇仓、规划和调岗权。",act(t,true,q -> {
                t.deputies.remove(id);
                var deputy=q.server.getPlayerList().getPlayer(id);
                if (deputy!=null) deputy.closeContainer();
            })));
            for (ServerPlayer friend:u.serverLevel().players()) {
                UUID id=friend.getUUID();
                if (ui.size()>38 || t.manages(id) || friend.isFakePlayer() || friend.isSpectator() || friend.distanceToSqr(t.centre.getCenter())>144) continue;
                ui.add(Items.GREEN_DYE,"委任 "+friend.getGameProfile().getName(),"可支用镇仓、规划施工、调岗。未获原生殖民地权利。",act(t,true,q -> {
                    if (friend.isAlive() && friend.level()==q.level() && friend.distanceToSqr(t.centre.getCenter())<=144 && t.deputies.size()<12)
                        t.deputies.put(id,friend.getGameProfile().getName());
                }));
            }
            back(ui);
        });
    }

    private static void history(ServerPlayer p,Town t) {
        Panel.open(p,"自由镇 · 年表",(u,ui) -> {
            if (local(u,t)) {
                for (String line:t.events) ui.info(Items.PAPER,"镇务录",line);
                List<Person> dead=t.people.values().stream().filter(q -> !q.alive()).toList();
                for (Person r:dead.reversed()) {
                    if (ui.size()>=42) break;
                    ui.info(Items.BOOK,r.name+" · 享年"+r.age(r.death),kin(t,r));
                }
            }
            back(ui);
        });
    }
}
