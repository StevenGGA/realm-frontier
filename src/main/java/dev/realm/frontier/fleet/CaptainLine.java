package dev.realm.frontier.fleet;

import dev.ryanhcode.sable.Sable;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** One paid, attended-by-crew trip. No saved motion orders, offline actors or synthetic cargo. */
final class CaptainLine {
    private static final TicketType<UUID> TYPE=TicketType.create("realm_captain",Comparator.<UUID>naturalOrder());
    static final int MAX_ACTIVE=2,MAX_CHUNKS=120;
    private final Set<ChunkPos> held=new HashSet<>();
    private final ServerLevel level;
    private final UUID ship;
    private final FreightRig rig;
    private final BlockPos origin;
    private final PortRegistry.Route route;
    private BerthPilot pilot=new BerthPilot();
    private PortExchange exchange;
    private int stop,age,settling,waiting,outbound,inbound,delivered,returned;
    private boolean paid,closed;
    private BlockPos lastCentre;
    private int heat;
    private String detail="等待航道加载";
    private String last="";
    private final String[] stages={"母港装货","北港换货","母港交货","往返完成"};

    CaptainLine(ServerLevel level,UUID ship,FreightRig rig,BlockPos origin,PortRegistry.Route route){
        this.level=level;this.ship=ship;this.rig=rig;this.origin=origin;this.route=route;
    }
    static String check(ServerPlayer p,FreightRig rig,BlockPos origin,PortRegistry.Route route){
        if(route.issue()!=null)return route.issue();
        var w=p.serverLevel();
        for(var e:List.of(route.a(),route.b()))
            if(!w.getWorldBorder().isWithinBounds(e.shore())||w.isOutsideBuildHeight(e.shore()))return "码头超出世界范围";
        if(w.hasChunksAt(route.a().shore(),route.a().barrel())&&!PortRegistry.authorized(p,route.a().shore(),route.a().barrel()))return "请核对母港登记和权限";
        var offset=rig.docks().stream().filter(d->d.getX()>0).findFirst().orElseThrow();
        var point=Sable.HELPER.projectOutOfSubLevel(w,origin.offset(offset).getCenter());
        if(point.add(3,0,0).distanceToSqr(route.a().shore().getCenter())>9)return "请将右舷接头对准母港，船首朝北";
        return null;
    }
    static void cover(Set<ChunkPos> out,BlockPos centre,int x,int z){
        for(int i=(centre.getX()-x)>>4;i<=(centre.getX()+x)>>4;i++)
            for(int j=(centre.getZ()-z)>>4;j<=(centre.getZ()+z)>>4;j++)out.add(new ChunkPos(i,j));
    }
    private boolean lease(Vec3 centre){
        var needed=new HashSet<ChunkPos>();
        cover(needed,BlockPos.containing(centre),rig.size().halfBeam()+7,rig.size().halfLength()+32);
        cover(needed,route.a().shore().east(2),6,3);cover(needed,route.b().shore().east(2),6,3);
        if(needed.size()>MAX_CHUNKS)return false;
        var source=level.getChunkSource();
        held.removeIf(cp->{
            if(needed.contains(cp))return false;
            source.removeRegionTicket(TYPE,cp,2,ship,true);return true;
        });
        for(var cp:needed)if(held.add(cp))source.addRegionTicket(TYPE,cp,2,ship,true);
        return true;
    }
    int tickets(){return held.size();}
    private boolean ready(){
        for(var cp:held)if(!level.isPositionEntityTicking(cp.getMiddleBlockPosition(64)))return false;
        return true;
    }
    private void note(String msg){
        if(!last.equals(msg)){
            last=msg;
            com.mojang.logging.LogUtils.getLogger().info("REALM_CAPTAIN {} t={} tickets={} {}",stages[stop],age,held.size(),msg);
        }
    }
    String report(){return stages[stop]+" · "+detail;}
    String position(){
        return rig.title()+" · "+report()+"\n"+(lastCentre==null?"待出发":"船底中心 "+lastCentre.toShortString()+" · 双炉余热 "+heat+" 秒")
            +"\n"+tally();
    }
    private String tally(){return "去程装 "+outbound+" 卸 "+delivered+" · 返程装 "+inbound+" 卸 "+returned;}
    void close(ServerPlayer p,String reason){
        if(closed)return;
        closed=true;
        try{
            if(exchange!=null)exchange.stop(p);
            if(level.hasChunkAt(origin))rig.order(level,origin,TelegraphOrder.NEUTRAL);
        }finally{
            for(var cp:held)level.getChunkSource().removeRegionTicket(TYPE,cp,2,ship,true);
            held.clear();
        }
        String end=reason+(stop==3?"":" · "+tally())+(lastCentre==null?"":" · 船底中心 "+lastCentre.toShortString())+" · "+(paid?"已付 1 绿宝石":"未扣费");
        if(p!=null)PortRegistry.receipt(p,end);
        note(end);
    }
    // Null keeps control. Any other value ends this voyage and releases all of its tickets.
    String tick(ServerPlayer p,MarineDrive.Sample s,Vec3 centre){
        lastCentre=BlockPos.containing(centre);
        heat=rig.seconds(level,origin);
        if(++age>20*1800)return "航程超时";
        if((age==1||age%8==0)&&!lease(centre))return "航道加载预算不足";
        if(!ready()){
            if(!rig.order(level,origin,TelegraphOrder.NEUTRAL))return "机舱失联";
            if(++waiting>600)return "等待水域加载超时";
            detail="等待航道加载";return null;
        }
        waiting=0;
        if(!paid||age%20==0){
            if(!route.equals(PortRegistry.route(p)))return "登记航线变更";
            for(var e:List.of(route.a(),route.b())){
                if(!PortRegistry.authorized(p,e.shore(),e.barrel()))return "岸端或发货桶印记、授权变化";
                var issue=PortExchange.validate(p,e.shore(),e.barrel());
                if(issue!=null)return issue;
            }
        }
        if(heat<=0)return "锅炉余热耗尽";
        var here=stop==1?route.b():route.a();
        if(settling>0){settling--;return rig.order(level,origin,TelegraphOrder.NEUTRAL)?null:"机舱失联";}
        if(exchange==null){
            String dock=rig.docking(level,origin);
            if(dock!=null)return dock;
            var r=pilot.tick(level,origin,rig,s,here.shore());
            if(r.issue()!=null)return r.issue();
            if(!rig.order(level,origin,r.arrived()?TelegraphOrder.NEUTRAL:r.order()))return "传令器失联";
            detail="余 "+Math.round(r.gap().length()*10)/10.0+" 格";
            if(age%80==0||r.arrived()||age==1)
                note(String.format(Locale.ROOT,"gap=%.3f,%.3f,%.3f vz=%.3f yaw=%.4f cmd=%d,%d",r.gap().x,r.gap().y,r.gap().z,
                    s.velocity().z,s.yawRate(),r.order().ahead(),r.order().yaw()));
            if(!r.arrived())return null;
            if(!paid){
                var fee=p.getInventory().items.stream().filter(i->i.is(Items.EMERALD)&&i.getComponentsPatch().isEmpty()).findFirst();
                if(fee.isEmpty())return "需要一颗普通绿宝石付给船长";
                fee.get().shrink(1);p.getInventory().setChanged();paid=true;
            }
            exchange=new PortExchange(p,rig,origin,here.shore(),here.barrel(),stop!=0,stop!=2);
        }
        if(!rig.order(level,origin,TelegraphOrder.NEUTRAL))return "机舱失联";
        boolean done=exchange.tick(p);
        if(stop==0)outbound=exchange.loaded();
        else if(stop==1){delivered=exchange.unloaded();inbound=exchange.loaded();}
        else returned=exchange.unloaded();
        detail=exchange.message();note(detail);
        if(exchange.failed())return detail;
        if(!done)return null;
        p.sendSystemMessage(Component.literal(stages[stop]+"完成 · "+tally()));
        stop++;settling=40;exchange=null;pilot=new BerthPilot();detail="准备开航";
        return stop==3?"往返完成 · "+tally():null;
    }
}
