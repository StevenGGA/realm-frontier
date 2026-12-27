package dev.realm.frontier.fleet;

import static dev.realm.frontier.fleet.HelmPackets.*;
import dev.realm.frontier.HarborManual;
import dev.realm.frontier.Panel;
import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.nav_table.NavTableBlockEntity;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Server owns helm identity, route, command, crew, fuel and physics. Only a registered captain line leases chunks. */
public final class Fleet {
    private Fleet(){}
    static final String OWNER="RealmHelmOwner";
    private enum Mode { HAND, COMPASS, CHART, RETURN, CREW, LINE, STOP }
    private static final Map<UUID,Voyage> voyages=new HashMap<>();

    private record Vessel(Hulls.Design launch,FreightRig rig){
        boolean freight(){return rig!=null;}
        String title(){return freight()?rig.title():launch.title();}
        BlockPos assembler(){return freight()?rig.assembler():launch.assembler();}
        boolean advanced(){return freight()||FleetPlans.advanced(launch);}
        FleetPlans.Size size(){return freight()?rig.size():FleetPlans.size(launch);}
        int reserve(ServerLevel w,BlockPos origin,BlockPos helm){
            return freight()?rig.seconds(w,origin):Hold.seconds(w,origin,launch,w.getBlockEntity(helm));
        }
        MarineDrive.Sample sample(ServerLevel w,BlockPos helm,BlockPos origin){
            return freight()?MarineDrive.freighterSample(w,helm,origin,rig.draftLimit()):MarineDrive.sample(w,helm,origin);
        }
    }
    private record Bridge(BlockPos helm,BlockPos origin,Vessel design,MarineDrive.Sample sample){}
    private static final class Voyage {
        final UUID player,ship,crew;
        final BlockPos helm,origin;
        final Vessel d;
        final List<BlockPos> route;
        final int session;
        final SeaPilot.Progress progress=new SeaPilot.Progress();
        Mode mode;
        CaptainLine line;
        int next,bits=BRAKE,braking;
        long last,preflightUntil;
        Voyage(ServerPlayer p,Bridge b,Mode mode,List<BlockPos> route,Villager captain){
            this.player=p.getUUID();this.ship=b.sample.id();this.d=b.design;this.helm=b.helm;this.origin=b.origin;
            this.mode=mode;this.route=List.copyOf(route);this.crew=captain==null?null:captain.getUUID();
            this.last=p.serverLevel().getGameTime();
            if(d.freight()&&mode!=Mode.HAND&&mode!=Mode.STOP)preflightUntil=last+1800;
            this.session=p.getRandom().nextInt(Integer.MAX_VALUE-1)+1;
        }
        void stop(ServerPlayer p,String reason){
            if(mode==Mode.STOP)return;
            if(line!=null){line.close(p,reason);line=null;}
            if(p!=null){
                if(mode==Mode.HAND)status(p,0,"",0,0,0);
                tell(p,d.title()+" · "+reason);
            }
            mode=Mode.STOP;
        }
    }
    public static void register(){
        var bus=NeoForge.EVENT_BUS;
        bus.addListener(Fleet::interact);
        bus.addListener(Fleet::placed);
        bus.addListener(Fleet::tick);
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p)for(var v:voyages.values())
                if(v.line!=null&&v.player.equals(p.getUUID()))v.stop(p,"船主离线，班次暂停，请复查接头后重新派船");
        });
        bus.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e)->{
            for(var v:voyages.values())if(v.line!=null)v.stop(e.getServer().getPlayerList().getPlayer(v.player),"停服结航");
        });
        bus.addListener((ServerStoppedEvent e)->voyages.clear());
    }
    public static String launch(ServerPlayer owner,BlockPos origin,Hulls.Design design){
        return Launch.checked(owner,origin,design);
    }
    static void stamp(BlockEntity be,ServerPlayer p){
        if(be!=null){be.getPersistentData().putUUID(OWNER,p.getUUID());be.setChanged();}
    }
    private static void placed(BlockEvent.EntityPlaceEvent event){
        if(event.getEntity() instanceof ServerPlayer owner&&event.getPlacedBlock().hasBlockEntity()
            &&owner.serverLevel().getBlockEntity(event.getPos()) instanceof dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity)
            PortRegistry.placed(owner,event.getPos());
        if(event.getEntity() instanceof ServerPlayer p&&event.getPlacedBlock().is(Blocks.LECTERN)
            &&!p.isFakePlayer()&&p.serverLevel()==p.server.overworld())
            stamp(p.serverLevel().getBlockEntity(event.getPos()),p);
    }
    private static void tell(ServerPlayer p,String message){p.sendSystemMessage(Component.literal(message));}
    private static boolean present(ServerPlayer p,ServerLevel w){
        return p!=null&&p.serverLevel()==w&&w==p.server.overworld()&&p.isAlive()&&!p.isSpectator()
            &&!p.isFakePlayer()&&p.mayBuild()&&!p.hasDisconnected();
    }
    private static Vec3 world(ServerLevel w,Vec3 position){
        return Sable.HELPER.projectOutOfSubLevel(w,position);
    }
    private static boolean owned(BlockEntity be,ServerPlayer p){
        var data=be.getPersistentData();
        return data.hasUUID(OWNER)&&data.getUUID(OWNER).equals(p.getUUID());
    }
    private static boolean authorized(ServerPlayer p,BlockPos helm,BlockPos origin,Vessel d){
        var w=p.serverLevel();
        var wheel=w.getBlockEntity(helm);
        var assembler=w.getBlockEntity(origin.offset(d.assembler()));
        if(wheel==null||assembler==null||wheel.isRemoved()||assembler.isRemoved())return false;
        if(assembler.getPersistentData().hasUUID(OWNER))return owned(assembler,p);
        return owned(wheel,p);
    }
    private static boolean sameHardware(ServerLevel w,BlockPos helm,BlockPos origin,Vessel d){
        var ship=Sable.HELPER.getContaining(w,helm);
        if(ship==null||!w.hasChunkAt(helm)||!w.getBlockState(helm).is(Blocks.LECTERN))return false;
        if(d.freight())return d.rig.matches(w,origin);
        for(var off:new BlockPos[]{BlockPos.ZERO,d.launch.fuelLeft(),d.launch.fuelRight(),d.assembler()}){
            var b=origin.offset(off);
            if(!w.hasChunkAt(b)||Sable.HELPER.getContaining(w,b)!=ship
                ||!w.getBlockState(b).is(FleetPlans.blocks(d.launch).get(off).getBlock()))return false;
        }
        return true;
    }
    private static Bridge bridge(ServerPlayer p,BlockPos helm){
        var w=p.serverLevel();
        if(!present(p,w)||!w.hasChunkAt(helm))return null;
        // Check the separate, full-size bridge before the launch catalogue.
        if(w.hasChunkAt(helm.east())&&w.getBlockState(helm.east()).is(Blocks.LEVER)){
            for(var rig:FreightRig.all()){
                var origin=helm.subtract(rig.helm());
                if(!rig.matches(w,origin))continue;
                var d=new Vessel(null,rig);
                var sample=d.sample(w,helm,origin);
                if(sample==null||world(w,p.position()).distanceToSqr(sample.position())>25)return null;
                return new Bridge(helm,origin,d,sample);
            }
        }
        for(var launch:FleetPlans.all()){
            var d=new Vessel(launch,null);
            var origin=helm.subtract(launch.helm());
            if(!sameHardware(w,helm,origin,d))continue;
            var sample=MarineDrive.sample(w,helm,origin);
            if(sample==null||world(w,p.position()).distanceToSqr(sample.position())>25)return null;
            return new Bridge(helm,origin,d,sample);
        }
        return null;
    }
    private static void interact(PlayerInteractEvent.RightClickBlock event){
        if(event.getHand()!=InteractionHand.MAIN_HAND||!(event.getEntity() instanceof ServerPlayer p)
            ||!event.getLevel().getBlockState(event.getPos()).is(Blocks.LECTERN))return;
        var b=bridge(p,event.getPos().immutable());
        if(b==null)return;
        event.setCancellationResult(InteractionResult.SUCCESS);event.setCanceled(true);
        if(!authorized(p,b.helm,b.origin,b.design)){
            tell(p,"此船只允许船主掌舵。自建蓝图请由船主亲手放置讲台。");return;
        }
        if(p.getMainHandItem().isEmpty())start(p,b,Mode.HAND);else menu(p,b);
    }
    private static boolean nav(ServerLevel w,BlockPos helm){
        var b=helm.east(2);
        return w.hasChunkAt(b)&&Sable.HELPER.getContaining(w,b)==Sable.HELPER.getContaining(w,helm)
            &&w.getBlockEntity(b) instanceof NavTableBlockEntity;
    }
    private static BlockPos compass(ServerLevel w,BlockPos helm){
        if(!nav(w,helm))return null;
        var table=(NavTableBlockEntity)w.getBlockEntity(helm.east(2));
        var target=table.getHeldItem().get(DataComponents.LODESTONE_TRACKER);
        if(target==null)return null;
        return target.target().filter(g->g.dimension().equals(w.dimension())).map(g->g.pos()).orElse(null);
    }
    private static void menu(ServerPlayer p,Bridge b){
        Panel.open(p,b.design.title()+" · 驾驶台",(u,ui)->{
            var current=bridge(u,b.helm);
            if(current==null||!current.sample.id().equals(b.sample.id())||!authorized(u,b.helm,b.origin,b.design))return;
            var w=u.serverLevel();
            var active=voyages.get(b.sample.id());
            var fuel=b.design.reserve(w,b.origin,b.helm);
            if(b.design.freight()){
                var registered=PortRegistry.route(u);
                ui.add(Items.BELL,"船长跑商 · 往返 1 趟",registered.issue()!=null?registered.issue():
                    "右舷对母港，北上换货，倒航交货。船长需坐在舵旁的机械动力座椅上。母港停稳后付一颗绿宝石。\n船主可离船，须在主世界在线。港务图册可查进度、停船。",q->{
                        if(registered.equals(PortRegistry.route(q)))start(q,b,Mode.LINE);
                    });
                PortRegistry.entry(u,ui);
                var berth=b.design.rig.docking(w,b.origin);
                ui.info(Items.CHEST,"卸货与离港 · "+(berth==null?"两舷已收回":berth),
                    "装货箱接本舷仓库，木桶只存随船补给。青杆对接，红杆通电锁货。岸端锁稳后关闭红杆自动交货。");
                ui.add(Items.SPRUCE_BOAT,"亲自掌舵 · 两炉共同余热 "+fuel+" 秒",
                    "两舷分别给引炁炉座装刻录晶体，给水辅机装煤。先启侧推，后启主桨。\n移动键操纵，跳跃键反推减速。G 离舵切断动力，仍会滑行。",q->start(q,b,Mode.HAND));
                ui.info(Items.LEVER,"自动舵许可 · "+(b.design.rig.automatic(w,b.helm)?"开":"关"),
                    "拉起讲台和导航桌之间的开关，再选指针、航点或船长。关闭即切断自动推进。空手右击讲台可接管。");
            }else ui.add(Items.SPRUCE_BOAT,"亲自掌舵 · 燃料约 "+fuel+" 秒",
                "空手右键讲台可直接接管。移动键前后左右，跳跃键制动，默认 G 离舵。\n煤或木炭放入船尾双燃料桶。",q->start(q,b,Mode.HAND));
            ui.add(Items.IRON_TRAPDOOR,"停车 · 解除控制",active==null?"当前没有航行任务":b.design.freight()?"中断推进，船体仍会滑行。":"中止航程，制动后交还船舵。",q->start(q,b,Mode.STOP));
            if(b.design.advanced()){
                var point=compass(w,b.helm);
                ui.add(Items.COMPASS,"自动航行 · 磁石指针",point==null?"把主世界磁石指针放进讲台旁的导航台。"
                    :"目标 "+point.toShortString()+"，取水平坐标。靠岸前留足停车距离。取出指针会中止。",q->start(q,b,Mode.COMPASS));
                ui.add(Items.MAP,"自动航行 · "+Chart.marks(u).size()+" 个航点","依次驶向勘测好的水面坐标。需要导航台。末点停车，不自动绕礁。",q->start(q,b,Mode.CHART));
                if(Chart.marks(u).size()>=2)ui.add(Items.FILLED_MAP,"自动返航 · 倒序走航点","从末点驶向首点。请先把出发港外的深水区记为第一点，抵达后手动靠岸。",q->start(q,b,Mode.RETURN));
            }
            ui.add(Items.EMERALD,"雇船长 · 一航次 1 绿宝石","驾驶台四格内需有乘坐中的成年普通村民。按你的航点依次航行。船主需随船，接管不退费。",q->start(q,b,Mode.CREW));
            ui.add(Items.WRITABLE_BOOK,"航海图","记录、撤销与查看航点。",Chart::open);
        });
    }
    private static boolean seated(Villager v,ServerLevel w,Vec3 wheel){
        return v.isAlive()&&!v.isBaby()&&v.isPassenger()&&!v.getPersistentData().hasUUID("RealmFrontierTown")
            &&world(w,v.position()).distanceToSqr(wheel)<=16;
    }
    static CaptainLine line(ServerPlayer p){
        for(var v:voyages.values())if(v.line!=null&&v.player.equals(p.getUUID()))return v.line;
        return null;
    }
    static void recall(ServerPlayer p,CaptainLine line){
        if(line!=null)for(var v:voyages.values())if(v.line==line&&v.player.equals(p.getUUID())){
            v.stop(p,"已断驱动，请检查缓存与双端拉杆");return;
        }
    }
    private static boolean chair(Villager v){
        return v.getVehicle() instanceof com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
    }
    private static Villager captain(ServerLevel w,Bridge b,boolean line){
        for(var point:new Vec3[]{b.sample.position(),b.helm.getCenter()}){
            for(var v:w.getEntitiesOfClass(Villager.class,AABB.ofSize(point,9,9,9)))
                if((!line||chair(v))&&seated(v,w,b.sample.position())&&voyages.values().stream()
                    .noneMatch(x->(x.mode==Mode.CREW||x.mode==Mode.LINE)&&v.getUUID().equals(x.crew)))return v;
        }
        return null;
    }
    private static void start(ServerPlayer p,Bridge old,Mode mode){
        var b=bridge(p,old.helm);
        if(b==null||!old.sample.id().equals(b.sample.id())||!authorized(p,b.helm,b.origin,b.design))return;
        var w=p.serverLevel();
        var current=voyages.get(b.sample.id());
        if(current!=null&&current.mode!=Mode.STOP&&!current.player.equals(p.getUUID()))return;
        if(mode==Mode.STOP){
            if(current!=null)current.stop(p,b.design.freight()?"已切断动力，留意滑行距离":"正在停车");
            else voyages.put(b.sample.id(),new Voyage(p,b,mode,List.of(),null));
            p.closeContainer();return;
        }
        if(!b.sample.wet()){tell(p,"请等船底入水，船身扶正后再试。");return;}
        if(voyages.values().stream().anyMatch(v->v.mode!=Mode.STOP&&v.player.equals(p.getUUID())&&!v.ship.equals(b.sample.id()))){
            tell(p,"请先结束上一航次。");return;
        }
        if(b.design.freight()){
            var berth=b.design.rig.docking(w,b.origin);
            if(berth!=null){tell(p,berth);return;}
            if(mode!=Mode.HAND&&!b.design.rig.automatic(w,b.helm)){tell(p,"先打开讲台旁的自动舵许可开关。");return;}
            if(b.design.reserve(w,b.origin,b.helm)==0){tell(p,"请用刻录晶体为两舷锅炉补热。");return;}
            if(!b.design.rig.connected(w,b.origin)){tell(p,"船用传令器或传动机构缺失，请检查接线。");return;}
        }
        List<BlockPos> route=List.of();
        Villager v=null;
        CaptainLine run=null;
        if(mode==Mode.LINE){
            if(!b.design.freight()||!nav(w,b.helm))return;
            if(current!=null&&current.mode!=Mode.STOP){tell(p,"请先解除当前控制。");return;}
            if(voyages.values().stream().filter(x->x.line!=null).count()>=CaptainLine.MAX_ACTIVE){
                tell(p,"本服两条船长航线均在运行，请稍后派船。");return;
            }
            var pair=PortRegistry.route(p);
            String issue=CaptainLine.check(p,b.design.rig,b.origin,pair);
            if(issue!=null){tell(p,issue);return;}
            v=captain(w,b,true);
            if(v==null){tell(p,"请让成年普通村民坐在舵旁四格内的机械动力座椅上。");return;}
            if(p.getInventory().items.stream().noneMatch(i->i.is(Items.EMERALD)&&i.getComponentsPatch().isEmpty())){
                tell(p,"请备好一颗普通绿宝石。");return;
            }
            run=new CaptainLine(w,b.sample.id(),b.design.rig,b.origin,pair);
        }else if(mode!=Mode.HAND){
            if(mode!=Mode.CREW&&(!b.design.advanced()||!nav(w,b.helm))){tell(p,"需要高级船与导航台。");return;}
            if(mode==Mode.COMPASS){
                var mark=compass(w,b.helm);
                if(mark==null){tell(p,"请在导航台放入主世界磁石指针。");return;}
                route=List.of(mark);
            }else{
                route=Chart.marks(p);
                if(mode==Mode.RETURN){
                    if(route.size()<2){tell(p,"返航需要至少两个航点。");return;}
                    route=route.reversed();
                }
            }
            if(route.isEmpty()){tell(p,"先在航海图记录目的地。");return;}
            if(route.stream().anyMatch(bm->!w.getWorldBorder().isWithinBounds(bm))){tell(p,"航点位于边界外。");return;}
            if(!b.design.freight()&&b.design.reserve(w,b.origin,b.helm)==0){tell(p,"请给船尾燃料桶加煤或木炭。");return;}
            if(mode==Mode.CREW){
                v=captain(w,b,false);
                if(v==null){tell(p,"请安排一名乘坐中的成年普通村民在舵旁四格内候命。");return;}
                var fee=p.getInventory().items.stream().filter(s->s.is(Items.EMERALD)&&s.getComponentsPatch().isEmpty()).findFirst();
                if(fee.isEmpty()){tell(p,"需要一颗普通绿宝石付给船长。");return;}
                fee.get().shrink(1);p.getInventory().setChanged();
            }
        }
        if(current!=null)current.stop(p,"已交舵");
        stamp(w.getBlockEntity(b.origin.offset(b.design.assembler())),p);
        var order=new Voyage(p,b,mode,route,v);
        order.line=run;
        voyages.put(order.ship,order);
        p.closeContainer();
        if(mode==Mode.HAND)hud(p,order,b.sample);
        else if(run!=null)tell(p,"已派船长跑商，可离船。港务图册 → 船长跑商可查看进度、紧急停船。");
        else tell(p,(mode==Mode.CREW?"已雇船长":"已启用自动舵")+" · 空手右键讲台随时接管，持物右键停车。");
    }

    public static void input(ServerPlayer p,int session,int bits){
        if(!p.server.isSameThread())return;
        for(var v:voyages.values()){
            if(v.mode!=Mode.HAND||v.session!=session||!v.player.equals(p.getUUID()))continue;
            if((bits&EXIT)!=0)v.stop(p,v.d.freight()?"离舵，已切断动力":"离舵制动");
            else{v.bits=normalize(bits);v.last=p.serverLevel().getGameTime();}
            return;
        }
    }
    private static void hud(ServerPlayer p,Voyage v,MarineDrive.Sample s){
        var w=p.serverLevel();
        status(p,v.session,v.d.title(),(int)Math.round(s.velocity().horizontalDistance()*10),
            SeaPilot.bearing(s.forward().x,s.forward().z),v.d.reserve(w,v.origin,v.helm));
    }
    private static boolean nearDeck(ServerLevel w,ServerPlayer p,Voyage v,Vec3 centre,Vec3 forward){
        var offset=world(w,p.position()).subtract(centre);
        var size=v.d.size();
        return Math.abs(offset.dot(forward))<=size.halfLength()+1
            &&Math.abs(offset.x*forward.z-offset.z*forward.x)<=size.halfBeam()+1
            &&offset.y>=-.5&&offset.y<=size.top()+3;
    }
    private static void tick(ServerTickEvent.Post event){
        if(voyages.isEmpty())return;
        var w=event.getServer().overworld();
        var it=voyages.values().iterator();
        while(it.hasNext()){
            Voyage v=it.next();
            var p=w.getServer().getPlayerList().getPlayer(v.player);
            if(!step(w,p,v))it.remove();
        }
    }
    private static boolean step(ServerLevel w,ServerPlayer p,Voyage v){
        var s=v.d.sample(w,v.helm,v.origin);
        if(s==null||!s.id().equals(v.ship)||!s.wet()){
            v.stop(p,"船体未加载或离水，已停止推进");return false;
        }
        var centre=world(w,v.origin.getCenter());
        var now=w.getGameTime();
        if(v.line!=null){
            String issue;
            if(!present(p,w)||!sameHardware(w,v.helm,v.origin,v.d)||!authorized(p,v.helm,v.origin,v.d))
                issue="船主离线、权限或硬件变化";
            else if(!nav(w,v.helm)||!v.d.rig.automatic(w,v.helm))issue="自动舵许可已关闭";
            else if(!(w.getEntity(v.crew) instanceof Villager crew)||!chair(crew)||!seated(crew,w,s.position()))issue="船长已离席";
            else issue=v.line.tick(p,s,centre);
            if(issue==null)return true;
            v.stop(p,issue);return false;
        }
        if(v.mode!=Mode.STOP){
            if(!present(p,w)||!sameHardware(w,v.helm,v.origin,v.d)||!authorized(p,v.helm,v.origin,v.d))
                v.stop(p,"权限、舵位或船载设备已变化");
            else if(v.d.freight()&&v.d.rig.docking(w,v.origin)!=null)v.stop(p,"对接器动作或失联，已切断推进");
            else if(v.mode==Mode.HAND){
                if(now-v.last>20||world(w,p.position()).distanceToSqr(s.position())>25)v.stop(p,"离开舵位或输入中断");
            }else if(!nearDeck(w,p,v,centre,s.forward()))v.stop(p,"船主已离船");
            else if(v.d.freight()&&!v.d.rig.automatic(w,v.helm))v.stop(p,"自动舵许可关闭，已切断推进");
            else if(v.mode==Mode.CREW){
                if(!(w.getEntity(v.crew) instanceof Villager captain)||!seated(captain,w,s.position()))v.stop(p,"船长已离席");
            }else if(!nav(w,v.helm)||v.mode==Mode.COMPASS&&!v.route.getFirst().equals(compass(w,v.helm)))v.stop(p,"导航台或目标已变化");
        }
        double throttle=0,rudder=0;
        boolean brake=false;
        if(v.mode==Mode.HAND){
            if(now%5==0)hud(p,v,s);
            brake=(v.bits&BRAKE)!=0;
            throttle=(v.bits&FORWARD)!=0?1:(v.bits&BACK)!=0?-1:0;
            rudder=(v.bits&RIGHT)!=0?1:(v.bits&LEFT)!=0?-1:0;
        }else if(v.mode!=Mode.STOP){
            // The stern bridge of the 209-block ship is farther from the bow than some view distances.
            // Stay in neutral until the owner can walk amidships. Never acquire chunk tickets.
            if(v.preflightUntil!=0){
                if(now>=v.preflightUntil){v.stop(p,"船首水域仍未加载，取消开航");}
                else if(!Lookout.loadedAhead(w,centre,s.forward(),v.d.size())){
                    if(now%20==0)p.displayClientMessage(Component.literal("自动舵待命 · 请前往船中甲板，前方水域加载并通过检查后自动开航"),true);
                    if(!v.d.rig.order(w,v.origin,TelegraphOrder.NEUTRAL)){v.stop(p,"机舱失联");return false;}
                    return true;
                }
                if(v.mode==Mode.STOP){v.d.rig.order(w,v.origin,TelegraphOrder.NEUTRAL);return false;}
                v.preflightUntil=0;
            }
            var goal=v.route.get(v.next).getCenter().subtract(centre);
            var command=v.d.freight()?TelegraphOrder.navigate(s.forward().x,s.forward().z,goal.x,goal.z,
                s.velocity().horizontalDistance(),s.yawRate(),v.d.size().halfLength()):SeaPilot.navigate(s.forward().x,s.forward().z,goal.x,goal.z,s.velocity().horizontalDistance(),s.yawRate(),true);
            throttle=command.throttle();rudder=command.rudder();brake=command.brake();
            if(command.state()==SeaPilot.State.ARRIVED){
                if(++v.next==v.route.size())v.stop(p,"已抵达末点，停车");
                else tell(p,"已抵达第 "+v.next+" 个航点");
            }else if(command.state()==SeaPilot.State.UNSAFE)v.stop(p,"导航数据异常");
            else if(v.progress.stalled(v.next,goal.horizontalDistance(),v.d.freight()?1800:400))v.stop(p,"长时间未接近航点，已结束自动航行");
            else if(!brake){
                if(v.last<=now){
                    v.last=now+(v.d.freight()?10:4);
                    boolean turning=Math.abs(s.yawRate())>.07||Math.abs(rudder)>.1;
                    var surface=v.d.freight()?MarineDrive.surface(w,centre,v.d.rig.draftLimit()):centre;
                    String issue=surface==null?"未找到当前水线":Lookout.obstruction(w,surface,s.forward(),v.d.size(),turning,
                        Math.abs(s.yawRate())>.07?s.yawRate():rudder,
                        command.state()==SeaPilot.State.TURN&&s.velocity().horizontalDistance()<=.6);
                    if(issue!=null)v.stop(p,issue);
                }
                if(v.mode!=Mode.STOP&&now%10==0)p.displayClientMessage(Component.literal(v.d.title()
                    +(v.mode==Mode.CREW?" · 船长":" · 自动舵")+" · "+(v.next+1)+"/"+v.route.size()
                    +" · 余 "+Math.round(goal.horizontalDistance())+" 格 · 空手右击接管"),true);
            }
        }
        if(v.d.freight()){
            if(v.mode!=Mode.STOP&&v.d.reserve(w,v.origin,v.helm)==0)v.stop(p,"锅炉余热耗尽，请补充刻录晶体");
            var order=v.mode==Mode.STOP?TelegraphOrder.NEUTRAL:TelegraphOrder.from(throttle,rudder,brake,
                s.velocity().dot(s.forward()),s.yawRate());
            if(!v.d.rig.order(w,v.origin,order)){v.stop(p,"传令器或机舱失联，已切断推进");return false;}
            return v.mode!=Mode.STOP;
        }
        if(v.mode!=Mode.STOP&&!brake&&(throttle!=0||rudder!=0)
            &&!Hold.power(w,v.origin,v.d.launch,w.getBlockEntity(v.helm)))v.stop(p,"燃料耗尽");
        if(v.mode==Mode.STOP){brake=true;throttle=rudder=0;}
        if(!MarineDrive.apply(w,v.helm,v.origin,throttle,rudder,brake)){
            v.stop(p,"驱动暂不可用");return false;
        }
        return v.mode!=Mode.STOP||(++v.braking<40&&(s.velocity().horizontalDistance()>.08||Math.abs(s.yawRate())>.02));
    }
    public static void catalogue(ServerPlayer p){
        Panel.open(p,"船厂 · 选船看材料",(u,ui)->{
            for(var d:FleetPlans.all()){
                var size=FleetPlans.size(d);
                ui.add(Items.SPRUCE_BOAT,d.title()+" · "+d.role(),
                    ShipClass.of(d.id()).label()+"\n"+
                    (2*size.halfBeam()+1)+" 宽 × "+(2*size.halfLength()+1)+" 长 · "+FleetPlans.blocks(d).size()+" 格"
                    +"\n"+(FleetPlans.advanced(d)?"手动 / 雇船长 / 自动舵":"手动 / 雇船长")
                    +"\n清空桶后组装。浮稳后在船尾双桶放普通煤或木炭，每颗约 "+Hold.unit(d)/20+" 秒。"
                    +"\n燃料桶相对船底中心 "+d.fuelLeft().toShortString()+" 和 "+d.fuelRight().toShortString()
                    +"\n空手右键讲台掌舵，持物右键打开驾驶台。",q->manifest(q,d));
            }
            for(var d:YardPlans.freighters()){
                var type=ShipClass.of(d.id());
                ui.add(Items.COMPASS,d.title()+" · "+type.size+"蒸汽货轮",
                    type.label()+" · "+YardPlans.blocks(d).size()+" 格\n"+d.id()+" · 船首向北，不镜像。下水需"+type.glue()+"。\n"
                    +"空船组装，浮稳后给水辅机装煤，两舷锅炉各投一枚刻录晶体。启动侧推和主桨。\n"
                    +"空手右键讲台掌舵，持物选航线。打开旁边的拉杆才允许自动驾驶。点击查看分项材料。",q->manifest(q,d));
            }
            ui.add(Items.SPYGLASS,"返回港务图册","航海图位于港务图册。",HarborManual::open);
        });
    }
    private static final Map<String,List<Map.Entry<Item,Integer>>> MANIFESTS=new java.util.concurrent.ConcurrentHashMap<>();
    public static void manifest(ServerPlayer p,Hulls.Design d){manifest(p,d,0);}
    private static void manifest(ServerPlayer p,Hulls.Design d,int page){
        var rows=MANIFESTS.computeIfAbsent(d.id(),id->{
            var counts=new LinkedHashMap<Item,Integer>();
            for(var state:YardPlans.blocks(d).values()){
                var item=YardPlans.material(state);
                if(item!=Items.AIR)counts.merge(item,1,Integer::sum);
            }
            return counts.entrySet().stream().sorted(Map.Entry.<Item,Integer>comparingByValue().reversed()).toList();
        });
        int limit=Panel.MAX-3,from=page*limit;
        Panel.open(p,d.title()+" · 整船用料 "+(page+1)+"/"+Math.ceilDiv(rows.size(),limit),(u,ui)->{
            ui.add(Items.BOOK,"返回选船","从镇仓逐批扣料，领主另备"+ShipClass.of(d.id()).glue()+"。",Fleet::catalogue);
            if(from>0)ui.add(Items.ARROW,"上一页","查看较大用量。",q->manifest(q,d,page-1));
            if(from+limit<rows.size())ui.add(Items.ARROW,"下一页","继续查看余下用料。",q->manifest(q,d,page+1));
            for(var e:rows.subList(from,Math.min(from+limit,rows.size()))){
                var item=e.getKey();
                ui.info(item,item.getDescription().getString()+" × "+e.getValue(),
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item)+"\n背包有 "+u.getInventory().countItem(item)+" · 施工按原材料分批领料");
            }
        });
    }
}
