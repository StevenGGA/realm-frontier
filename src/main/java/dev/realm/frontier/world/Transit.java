package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLife.*;
import static dev.realm.frontier.world.WorldLedger.*;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Loaded, owner-authorised shuttles. A line holds no redeemable cargo, only the expected piece count. */
final class Transit {
    private Transit(){}
    private static final double SPEED=.24;

    static void offer(Panel u,ServerPlayer p,Dock from,Dock to,Entity vehicle) {
        if(!straight(from,to)){
            u.info(Items.CLOCK,"定期班次需要直线","两个同类站位须同高、同 X 或同 Z，至少相距 6 格。可继续手动运输。");return;
        }
        for(Goods g:GOODS)if(item(g)!=Items.AIR)u.add(item(g),"开往返班次 · "+g.label,
            "定期从本站桶装最多 16 件，卸入目的桶后空车返回。要求平直铁轨或三格宽的直水道。班次页可另设回货和自动出售。",s->{
                var a=sim(s);
                if(Port.verify(s,from)==null||!Port.authorized(s,from,vehicle)||vehicle.isVehicle()
                    ||!((Container)vehicle).isEmpty()||!aligned(vehicle,from,to)
                    ||a.schedule(s.getUUID(),vehicle.getUUID(),from,to,g)==null){
                    say(s,"需空车、无人、站位对正、两端可通行且没有其他运单。每人限 8 线。");return;
                }
                dirty(s);board(s,a.towns.get(from.town),0);
            });
    }
    private static boolean aligned(Entity e,Dock a,Dock b){
        double y=a.y+(a.mode==2?1:.1);
        return Math.abs(e.getY()-y)<.65 && (a.x==b.x?Math.abs(e.getX()-a.x-.5):Math.abs(e.getZ()-a.z-.5))<=.36;
    }

    static void board(ServerPlayer player,Town here,int page){
        Panel.open(player,"货运 · 往返班次",(p,u)->{
            var a=sim(p);
            u.add(Items.MAP,"返回站务","",s->Port.menu(s,here));
            u.info(Items.CLOCK,"如何开线","两端登记同高同轴站位，本站部署空车船，点装货、目的站、开往返班次。平地直线，保持线路加载，经营者须在线。");
            var shown=a.lines.values().stream().filter(r->p.getUUID().equals(r.operator)||r.published).toList();
            if(page>0)u.add(Items.ARROW,"上一页","",s->board(s,here,page-1));
            if((page+1)*30<shown.size())u.add(Items.ARROW,"下一页","",s->board(s,here,page+1));
            for(Line r:shown.stream().skip(page*30L).limit(30).toList()){
                Town start=a.towns.get(r.src),end=a.towns.get(r.dst);
                String status=r.paused?"暂停":!a.runs(r)?"封锁":r.hold!=null?r.hold:r.moving?"途中":"停靠";
                String prompt=(r.mode==1?"铁运":"水运")+" · "+start.name+" → "+end.name;
                String details=r.good.label+"，回程"+(r.backhaul==null?"空载":r.backhaul.label)+"，已往返 "+r.trips+" 次。"+
                    (r.returning?"返向":"去向")+"载货 "+r.count+"。"+status+"。停站至少 40 刻。";
                if(p.getUUID().equals(r.operator))u.add(item(r.good),prompt,details+"点击管理。",s->settings(s,here,r));
                else u.add(item(r.good),"公示 · "+prompt,details+"点击导航到始发城。公示不授予开箱或操作权。",s->navigate(s,start));
            }
        });
    }
    private static boolean controls(ServerPlayer p,Line r){
        return p.getUUID().equals(r.operator)&&sim(p).lines.get(r.vehicle)==r&&p.serverLevel()==p.server.overworld();
    }
    private static void edit(Panel ui,Item icon,String label,String description,Line r,Consumer<ServerPlayer> change){
        ui.add(icon,label,description,p->{if(controls(p,r)){change.accept(p);dirty(p);}});
    }
    private static void settings(ServerPlayer player,Town here,Line r){
        Panel.open(player,"班次 · 经营设置",(p,u)->{
            u.add(Items.MAP,"返回班次","",s->board(s,here,0));
            if(!controls(p,r))return;
            var a=sim(p);var origin=a.dock(r.operator,r.src,r.mode);var end=a.dock(r.operator,r.dst,r.mode);
            u.info(Items.COMPASS,"起讫站位",Port.at(origin).toShortString()+" → "+Port.at(end).toShortString()+"。单程 "+
                (int)Math.ceil(Port.at(origin).getCenter().distanceTo(Port.at(end).getCenter())/SPEED)+" 刻起。");
            edit(u,Items.LEVER,r.paused?"恢复运行":"暂停运行","停车保货，保留进度。",r,s->r.paused=!r.paused);
            edit(u,Items.PAPER,"公示班次 · "+on(r.published),"所有人可查看线路、货种和状态。木桶仍按原版权限使用。",r,s->r.published=!r.published);
            edit(u,Items.BARREL,"始发城库供货 · "+on(r.export),"仅始发城主可开启。从商贸城库直接装车，每次最多 16 件，保留目标储备。关闭则从桶取。",r,s->{
                if(!r.export&&!a.towns.get(r.src).owns(s.getUUID())){say(s,"只有始发城主可以动用城库。");return;}
                r.export=!r.export;
            });
            edit(u,Items.EMERALD,"去程到站出售 · "+on(r.sale),"开启后购方按到达时收购价从车中收货，绿宝石放入目的桶。缺款或满桶时等待，关闭改为卸货。",r,s->r.sale=!r.sale);
            edit(u,Items.HOPPER,"返程货 · "+(r.backhaul==null?"空载":r.backhaul.label),"依次选择另一种货物。返程从目的桶装货，无货则空返，途中不可更改。",r,s->{
                if(r.returning&&r.moving){say(s,"回程运送中，卸货后再改。");return;}
                int i=r.backhaul==null?0:r.backhaul.ordinal()+1;
                if(i==r.good.ordinal())i++;
                r.backhaul=i>=GOODS.length?null:GOODS[i];
            });
            for(boolean src:List.of(true,false)){
                Dock d=src?origin:end;
                Long pos=src?r.trainAtSource:r.trainAtTarget;
                edit(u,Items.RAIL,(src?"始发":"目的")+" · Create 接驳"+(pos==null?"关":"开"),
                    pos==null?"站在本人木桶和轨道旁，绑定附近 8 格内的 Create 车站。去程只有在列车停站时才装卸。":"已绑定 "+BlockPos.of(pos).toShortString()+"。点击取消。",r,s->{
                        Long chosen=null;
                        if(pos==null){
                            if(Port.verify(s,d)==null){say(s,"请到该端站台办理。");return;}
                            double best=65;
                            BlockPos b=Port.bin(d);
                            for(BlockPos k:BlockPos.betweenClosed(b.offset(-8,-3,-8),b.offset(8,3,8))){
                                double dist=k.distSqr(s.blockPosition());
                                if(dist<best&&b.distSqr(k)<=64&&s.serverLevel().hasChunkAt(k)
                                    &&s.serverLevel().getBlockEntity(k) instanceof StationBlockEntity && Port.access(s,k)){
                                    best=dist;chosen=k.asLong();
                                }
                            }
                            if(chosen==null){say(s,"附近没有可用的 Create 车站。");return;}
                        }
                        if(src)r.trainAtSource=chosen;else r.trainAtTarget=chosen;
                    });
            }
            edit(u,Items.BARRIER,"撤销班次","即刻解除调度。车上实物留在原地，车辆损毁不补发。",r,s->{a.lines.remove(r.vehicle,r);board(s,here,0);});
        });
    }

    private static boolean train(ServerPlayer p,Dock d,Long loc){
        if(loc==null)return true;
        BlockPos at=BlockPos.of(loc);
        if(Port.bin(d).distSqr(at)>64||!p.serverLevel().hasChunkAt(at)||!Port.access(p,at)
            ||!(p.serverLevel().getBlockEntity(at) instanceof StationBlockEntity station))return false;
        var endpoint=station.getStation();
        return endpoint!=null&&endpoint.getPresentTrain()!=null;
    }
    private static String obstruction(ServerLevel l,BlockPos k,int mode,boolean eastWest){
        for(int dx=-2;dx<=2;dx+=4)for(int dz=-2;dz<=2;dz+=4)
            if(!l.hasChunkAt(k.offset(dx,0,dz)))return "线路尚未加载 "+k.toShortString();
        if(mode==1){
            var state=l.getBlockState(k);
            if(!state.is(Blocks.RAIL)&&!state.is(Blocks.POWERED_RAIL)&&!state.is(Blocks.DETECTOR_RAIL))return "缺少铁轨 "+k.toShortString();
            var shape=state.hasProperty(BlockStateProperties.RAIL_SHAPE)
                ?state.getValue(BlockStateProperties.RAIL_SHAPE):state.getValue(BlockStateProperties.RAIL_SHAPE_STRAIGHT);
            return shape==(eastWest?RailShape.EAST_WEST:RailShape.NORTH_SOUTH)?null:"铁轨未对正 "+k.toShortString();
        }
        for(int i=-1;i<=1;i++){
            BlockPos q=k.offset(eastWest?0:i,0,eastWest?i:0);
            var state=l.getBlockState(q);
            if(state.is(BlockTags.ICE))return "航道结冰，补光化冰或清理 "+q.toShortString();
            if(!state.is(Blocks.WATER))return "请补齐三格宽水道 "+q.toShortString();
            if(!l.isEmptyBlock(q.above()))return "水面有障碍 "+q.above().toShortString();
        }
        return l.getBlockState(k.below()).is(Blocks.WATER)?null:"航道须两格深 "+k.below().toShortString();
    }
    private static int space(Container c,Item item,int n){
        if(item==Items.AIR||n<1)return -1;
        var plain=new ItemStack(item);
        int cap=Math.min(c.getMaxStackSize(),plain.getMaxStackSize());
        int empty=-1;
        for(int i=0;i<c.getContainerSize();i++){
            if(!c.canPlaceItem(i,plain))continue;
            var stack=c.getItem(i);
            if(stack.isEmpty()&&n<=cap)empty=i;
            else if(ItemStack.isSameItemSameComponents(plain,stack)&&stack.getCount()+n<=cap)return i;
        }
        return empty;
    }
    private static void put(Container c,int slot,Item item,int n){
        c.setItem(slot,new ItemStack(item,c.getItem(slot).getCount()+n));
        c.setChanged();
    }
    private static boolean depart(WorldLedger a,Line r,Container car,BarrelBlockEntity b){
        Goods g=r.product();
        if(!car.isEmpty()){r.hold="车内有余物";return false;}
        if(g==null){r.depart(0);return true;}
        int n;
        if(!r.returning&&r.export){
            Town t=a.towns.get(r.src);
            if(!t.owns(r.operator)){r.hold="城库权限已失效";return false;}
            n=Math.min(16,t.units(g)-t.target(g));
            int slot=space(car,item(g),n);
            if(slot<0){r.hold="无可出口余货";return false;}
            t.add(g,-n);put(car,slot,item(g),n);
        }else{
            n=Port.lot(b,g);
            if(n==0&&!r.returning){r.hold="候货";return false;}
            if(n>0&&!Port.move(b,car,item(g),n)){r.hold="装车失败";return false;}
        }
        r.depart(n);return true;
    }
    private static boolean sell(WorldLedger a,Line r,Container car,BarrelBlockEntity b){
        Town t=a.towns.get(r.dst);
        int value=t.bid(r.good)*r.count;
        int cash=space(b,Items.EMERALD,value);
        if(!t.autoTrade||value>t.treasury||cash<0||t.units(r.good)>Integer.MAX_VALUE-r.count)return false;
        Item it=item(r.good);
        if(it==Items.AIR)return false;
        var sample=new ItemStack(it);
        for(int i=0;i<car.getContainerSize();i++){
            var stack=car.getItem(i);
            if(stack.getCount()<r.count||!ItemStack.isSameItemSameComponents(stack,sample))continue;
            car.removeItem(i,r.count);car.setChanged();
            t.add(r.good,r.count);t.treasury-=value;put(b,cash,Items.EMERALD,value);
            t.note(a.step,"定期班次售入 "+r.count+" "+r.good.label+"，支付 "+value+" 绿宝石。");
            return true;
        }
        return false;
    }
    private static void exchange(ServerPlayer p,Entity e,WorldLedger a,Line r,Dock d,long now){
        if(!Port.access(p,Port.at(d))||!Port.access(p,e.blockPosition())){r.hold="站位权限不足";return;}
        BarrelBlockEntity b=Port.barrel(p,Port.bin(d),false);
        if(b==null||!d.seal.equals(b.getPersistentData().getUUID(Port.SEAL))){r.hold="查验木桶";return;}
        if(!r.returning&&!train(p,d,r.moving?r.trainAtTarget:r.trainAtSource)){r.hold="等候 Create 列车";return;}
        Container car=(Container)e;
        if(!r.moving){
            if(!depart(a,r,car,b))return;
        }else{
            if(r.count>0){
                boolean sale=!r.returning&&r.sale;
                if(!(sale?sell(a,r,car,b):Port.move(car,b,item(r.product()),r.count))){
                    r.hold=sale?"待收购或收款槽":"缺货或满桶";return;
                }
            }
            r.arrive(now);
        }
        r.hold=null;dirty(p);
    }
    /** While on autopilot we replace only the enrolled vehicle's propulsion. Collision resolution
     * still runs through Entity.move every step. Never reposition, clone or ticket the entity. */
    static void tick(EntityTickEvent.Pre event,ServerLevel l,WorldLedger a,Entity e,Line r){
        if(e.isVehicle()||e.isPassenger()){r.hold="载具有人";return;}
        event.setCanceled(true);
        e.setDeltaMovement(Vec3.ZERO);
        long now=l.getGameTime();
        if(r.ready>now){r.hold="停站";return;}
        if(!r.moving&&now%10!=0)return;
        ServerPlayer p=l.getServer().getPlayerList().getPlayer(r.operator);
        if(p==null||p.serverLevel()!=l||!p.isAlive()||p.isSpectator()||!p.mayBuild()){r.hold="经营者不在";return;}
        if(!a.runs(r)){r.hold="暂停或封锁";return;}
        Dock from=a.dock(r.operator,r.from(),r.mode),to=a.dock(r.operator,r.to(),r.mode);
        if(!aligned(e,from,to)){r.hold="偏离站线";return;}
        boolean ew=from.z==to.z;
        double x=e.getX(),z=e.getZ();
        BlockPos here=BlockPos.containing(x,from.y,z);
        String obstruction=obstruction(l,here,r.mode,ew);
        if(obstruction!=null){r.hold=obstruction;return;}
        Dock target=r.moving?to:from;
        double dist=ew?target.x+.5-x:target.z+.5-z;
        if(Math.abs(dist)<.09){
            if(now%5==0)exchange(p,e,a,r,target,now);
            return;
        }
        if(!r.moving&&Math.abs(dist)>3.5){r.hold="等待回站";return;}
        double step=Math.copySign(Math.min(SPEED,Math.abs(dist)),dist);
        Vec3 delta=new Vec3(ew?step:0,0,ew?0:step);
        BlockPos next=BlockPos.containing(x+delta.x,from.y,z+delta.z);
        if(!here.equals(next)){
            String ahead=obstruction(l,next,r.mode,ew);
            if(ahead!=null){r.hold=ahead;return;}
        }
        if(!here.equals(next)&&(!Port.access(p,here)||!Port.access(p,next))){r.hold="沿途领地未授权";return;}
        if(!l.getEntities(e,e.getBoundingBox().expandTowards(delta),other->other.isPickable()&&other.isAlive()).isEmpty()){
            r.hold="前方占用";return;
        }
        e.setYRot(ew?(step>0?-90:90):(step>0?0:180));
        e.move(MoverType.SELF,delta);
        r.hold=Math.hypot(e.getX()-x,e.getZ()-z)<.001?"行路受阻":null;
    }
}
