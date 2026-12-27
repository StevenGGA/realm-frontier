package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WorldLife.*;
import dev.realm.frontier.Panel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.Items;

final class Freight {
    private Freight() {}
    private static boolean aboard(ServerPlayer p,int type) {
        return (type==1&&(p.getVehicle() instanceof Minecart || (p.getVehicle()!=null&&
            BuiltInRegistries.ENTITY_TYPE.getKey(p.getVehicle().getType()).toString().equals("create:carriage_contraption"))))
            ||(type==2&&p.getVehicle() instanceof Boat);
    }
    private static boolean atStop(ServerPlayer p,Town t) {
        BlockPos pos=new BlockPos(t.sx,t.sy,t.sz);
        return t.station!=0&&near(p,t)&&pos.distSqr(p.blockPosition())<=64&&Guild.stopAt(p,pos)==t.station;
    }
    static boolean track(ServerPlayer p,WorldLedger a){
        Booking b=a.freight.get(p.getUUID());
        if(b==null||!aboard(p,b.station)||!p.getVehicle().getUUID().equals(b.vehicle))return false;
        double d=Math.hypot(p.getX()-b.x,p.getZ()-b.z);
        if(d<.1)return false;
        if(d<=24 && count(p,item(b.good))>=b.count)b.travelled+=d;
        b.x=p.getX();b.z=p.getZ();return true;
    }
    static void menu(ServerPlayer player,Town town){
        Panel.open(player,"货运 · 随车押运",(p,u)->{
            back(u);var a=sim(p);
            if(!admitted(a,p,town))return;
            u.info(Items.CHEST_MINECART,"真实货物随身押运","在登记站点 8 格内骑乘矿车或船起运，持有原货，抵达同类站点后交货。必须亲自修好通路。中转先卸入自己的城库，再换交通工具。");
            Booking b=a.freight.get(p.getUUID());
            if(b!=null){
                Town src=a.towns.get(b.src);
                u.info(item(b.good),src.name+"发运 · "+b.count+" "+b.good.label,"已乘行 "+(int)b.travelled+" 格。货物仍在背包内。须原车抵达，计入里程至少达到两站直线距离的八成。");
                if(ready(p,town,src,b,a)){
                    int unit=town.owns(p.getUUID())?0:town.bid(b.good);
                    local(u,Items.HOPPER,"卸货至"+town.name,"收到 "+(unit*b.count)+" 绿宝石。自己的据点只办理入库。",town,s->{
                        if(a.freight.get(s.getUUID())!=b||!ready(s,town,src,b,a))return;
                        int total=(town.owns(s.getUUID())?0:town.bid(b.good))*b.count;
                        if(total!=unit*b.count||total>town.treasury||(total>0&&!fits(s,Items.EMERALD,total))){say(s,"城库不足、报价已变或背包满。");return;}
                        if(!consume(s,item(b.good),b.count))return;
                        a.freight.remove(s.getUUID());town.add(b.good,b.count);
                        if(total>0){town.treasury-=total;give(s,Items.EMERALD,total);}
                        town.note(a.step,src.name+"运入 "+b.count+" "+b.good.label);
                    });
                } else u.info(Items.IRON_BARS,"尚不能卸货","校验车船、站点、里程、过境与泊位许可。");
                u.add(Items.BARRIER,"作废运单","不会增减背包中的货物。",s->{a.freight.remove(s.getUUID(),b);dirty(s);});
                return;
            }
            if(!atStop(p,town)||!aboard(p,town.station)){
                u.info(Items.RAIL,"在本站乘坐载具",town.station==0?"城主尚未登记本站。":"坐标 "+town.sx+", "+town.sy+", "+town.sz+"。");return;
            }
            for(Goods g:GOODS)if(count(p,item(g))>0)local(u,item(g),"发运 "+g.label,"一次押运最多 8 件。",town,s->{
                if(!atStop(s,town)||!aboard(s,town.station)||a.freight.containsKey(s.getUUID()))return;
                if(town.station==2&&!town.berth&&!town.governs(s.getUUID()))return;
                int n=Math.min(8,count(s,item(g)));if(n==0)return;
                Booking leg=new Booking();leg.good=g;leg.count=n;leg.vehicle=s.getVehicle().getUUID();
                leg.src=town.id;leg.station=town.station;leg.x=s.getX();leg.z=s.getZ();leg.departed=a.step;
                a.freight.put(s.getUUID(),leg);
            });
        });
    }
    private static boolean ready(ServerPlayer p,Town t,Town src,Booking b,WorldLedger a){
        return t!=src && (t.owner==null||t.owns(p.getUUID())||t.autoTrade) && atStop(p,t)&&t.station==b.station&&aboard(p,b.station)&&b.vehicle.equals(p.getVehicle().getUUID())
            && a.open(src,t) && (b.station==1||t.berth||t.governs(p.getUUID()))
            && b.travelled>=Math.hypot(t.sx-src.sx,t.sz-src.sz)*.8;
    }
}
