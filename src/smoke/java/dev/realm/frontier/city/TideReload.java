package dev.realm.frontier.city;

import com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity;
import dev.realm.frontier.MotorEntity;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.PlantMachines.*;
import static dev.realm.frontier.city.TownBook.Town;

/** Server-side observations of a closed, exported TideProof world. The visitor
 * may move but never restarts the factory, creates orders or supplies materials. */
public final class TideReload {
    private static final int PORT=24;
    private long started=-1,sampled=-1,nextCheck,report;
    private int[] ids;
    private Sample baseline;
    private boolean ship;
    private String waiting="entry";
    private static void log(String text){System.out.println("REALM_TIDE VISIT "+text);}
    private static void require(boolean ok,String detail){if(!ok)throw new AssertionError("Tidegate "+detail);}

    private static Town town(ServerPlayer p){
        require(p!=null&&p.server.isSameThread()&&p.serverLevel()==p.server.overworld()
            &&p.isCreative()&&p.isAlive()&&!p.isFakePlayer(),"visitor");
        var all=TownBook.get(p.server).towns;
        require(all.size()==1,"towns="+all.size());
        var t=all.values().iterator().next();
        require(t.owner.equals(p.getUUID())&&t.stride==17&&t.centre.equals(TideProof.O),"owner/centre");
        return t;
    }

    private static int[] parcels(Town t){
        var a=t.charter;
        var plan=CapitalPlan.plots();
        require(a.running&&a.creative,"charter flags");
        require(!plan.isEmpty()&&a.sites.size()==plan.size()&&a.complete()==plan.size(),
            "plans="+a.complete()+"/"+a.sites.size()+" expected="+plan.size());
        int reserved=0;
        Map<String,Integer> counts=new HashMap<>();
        for(String[] row:plan){
            int key=cell(Integer.parseInt(row[1]),Integer.parseInt(row[2]));
            var s=a.sites.get(key);
            String kind=Borough.resolve(row[0],counts.merge(row[0],1,Integer::sum)-1);
            require(s!=null&&s.key==key&&s.brush.equals(row[0])&&s.id.equals(kind)
                &&s.stage==s.goal()&&s.cursor==0&&s.w==Borough.span(kind,true)&&s.d==Borough.span(kind,false),
                "lost lot "+kind+" at "+key);
            for(int i=0;i<s.w;i++)for(int j=0;j<s.d;j++){
                require(a.at(s.inner(i,j))==s,"bad footprint "+key);
                reserved++;
            }
            if(Borough.zone(s.id)!=null){
                var q=t.plots.get(key);
                require(q!=null&&q.built&&!q.pending()&&q.zone==Borough.zone(s.id)&&q.stage==s.stage,
                    "native plot "+key+" "+s.id);
            }
        }
        require(a.reservations.size()==reserved,"reserved "+reserved);
        require(Works.level(t)==6&&t.living()>=20&&t.living()<=LIMIT,"population="+t.living()+" tier="+Works.level(t));
        require(a.at(PORT)!=null&&a.at(PORT).harbor()&&HarborSteward.complete(t,PORT),"incomplete harbour");
        var port=t.plots.get(PORT);
        require(port.stage==3&&port.dock.stage==3&&port.ship.id.equals("lu_ying"),"ship order "+port.ship.id);
        var site=a.at(cell(-8,0));
        require(site!=null&&site.union()&&site.routed,"missing union order");
        int[] line=site.chain();
        for(int i=0;i<line.length;i++){
            int key=line[i];
            var q=t.plots.get(key);
            require(q!=null&&q.plant==UnionWorks.kinds[i]&&q.built&&q.stage==3&&!q.pending()
                &&t.claim(PlantBuilding.wing(key,q.quarterTurns))==key,"union plant "+key);
        }
        return line;
    }

    private static BarrelBlockEntity barrel(ServerLevel w,BlockPos pos){
        if(w.getBlockEntity(pos) instanceof BarrelBlockEntity b)return b;
        throw new AssertionError("missing union barrel "+pos);
    }
    private static int counter(ServerLevel w,BlockPos pos,String name){
        return barrel(w,pos).getPersistentData().getInt(name);
    }
    private record Sample(int dispatched,int mill,int belt,int wash,int iron,int press,
                          int ingots,int rolled,int received,int stock,int intakeBelt,int wheelBelt,int billets,int plateBelt,int finalBelt){
        boolean advanced(Sample old){
            return dispatched>old.dispatched&&mill>old.mill&&belt>old.belt&&wash>old.wash
                &&iron>old.iron&&press>old.press&&ingots>old.ingots&&rolled>old.rolled
                &&received>old.received&&stock>old.stock&&intakeBelt>old.intakeBelt&&wheelBelt>old.wheelBelt
                &&billets>old.billets&&plateBelt>old.plateBelt&&finalBelt>old.finalBelt;
        }
    }
    private Sample read(ServerLevel w,Town t){
        BlockPos millIn=input(t,ids[1]),washIn=input(t,ids[2]),packIn=input(t,ids[3]);
        var press=barrel(w,packIn);
        return new Sample(counter(w,output(t,ids[0]),"FrogSent"),
            counter(w,millIn,"FrogReceived"),MillShop.conveyed(barrel(w,millIn)),
            counter(w,washIn,"FrogReceived"),counter(w,washIn,"WashedIron"),
            counter(w,packIn,"FrogReceived"),PressShop.ingots(press),PressShop.sheets(press),
            counter(w,input(t,ids[4]),"FrogReceived"),CentralStores.stock(w,t,ids[4],Plant.item("create:iron_sheet")),
            counter(w,at(t,ids[0],20,1,4),"RawBelt"),counter(w,at(t,ids[1],20,1,4),"WheelBelt"),PressShop.conveyed(press),
            counter(w,at(t,ids[3],13,1,4),"PlateBelt"),counter(w,input(t,ids[4]),"OutputBelt"));
    }

    private static long present(ServerLevel w,Town t){
        return t.people.values().stream().filter(person->Residents.present(w,t,person)!=null).count();
    }
    private String ready(ServerLevel w,Town t){
        if(!w.isPositionEntityTicking(t.centre)||Works.depot(w,t)==null)return "town store";
        if(present(w,t)==0)return "no resident entities in loaded area";
        for(int i:ids)for(int x:new int[]{0,17}){
            BlockPos pos=at(t,i,x,12,0);
            if(!w.isPositionEntityTicking(pos))return "loading wheel "+pos;
            if(!(w.getBlockEntity(pos) instanceof ChainConveyorBlockEntity wheel)
                ||wheel.getSpeed()==0||wheel.connections.isEmpty())return "idle wheel "+pos;
        }
        int links=FrogLine.links(w,t);
        if(links!=9)return "links="+links;
        for(int i:ids)if(!FrogLine.linked(w,t,i)||rpm(w,t,i)<=0||!PlantBuilding.working(w,t,i))
            return "inactive factory "+i;
        if(!(w.getBlockEntity(drive(t,ids[4])) instanceof MotorEntity motor&&motor.runningStation()))
            return "power station";
        return null;
    }

    public boolean island(ServerPlayer p){
        var w=p.serverLevel();long now=w.getGameTime();
        if(started<0){started=now;return false;}
        require(now-started<1800,"island did not restore the colony");
        if(now-started<60)return false;
        var c=com.minecolonies.api.colony.IColonyManager.getInstance().getIColonyByOwner(w,p);
        if(c==null||!c.isActive()||c.getServerBuildingManager().getTownHall()==null)return false;
        var hall=c.getServerBuildingManager().getTownHall().getPosition();
        var owner=new NativeFieldsData.Owner(p.getUUID(),c.getID(),hall);
        var rows=NativeFieldsData.get(p.server).books.get(owner);
        require(rows!=null&&rows.plots.size()==3&&rows.plots.get(0).size()==39&&rows.plots.get(1).size()==48
            &&rows.plots.get(2).size()==49,"survey areas lost");
        var staff=c.getCitizenManager().getCitizens().stream().filter(a->a.getJob() instanceof com.minecolonies.core.colony.jobs.JobBuilder
            &&a.getEntity().isPresent()).count();
        if(staff==0)return false;
        var plan=NativeLayout.plan(p,c,"WAY",TideProof.O.east(17),1);
        require(plan.size()==101&&plan.entrySet().stream().allMatch(e->NativeBuildPlot.matches(w.getBlockState(e.getKey()),e.getValue())),"native road changed");
        var center=new BlockPos(-20,-42,0);
        require(NativeMill.problem(w,center)==null&&barrel(w,NativeMill.output(center)).countItem(net.minecraft.world.item.Items.GRAVEL)==1,"mill lost");
        require(c.getWorkManager().getWorkOrders().isEmpty(),"unexpected pending construction");
        log("ISLAND PASS road=101 farm=39 wood=48 pen=49 mill=8 gravel=1 builders="+staff);
        return true;
    }

    public boolean village(ServerPlayer p){
        Town t=town(p);
        var w=p.serverLevel();
        int m=cell(-1,-1),d=cell(1,-1);
        require(t.charter.limit==2&&t.charter.sites.size()==6&&t.charter.at(m).stage==2&&t.charter.at(d).stage==2,"village plan");
        long now=w.getGameTime();
        if(started<0){started=now;return false;}
        if(now-started<60)return false;
        require(now-started<1800,"waiting for village machinery");
        var depot=Works.depot(w,t);
        if(depot==null||FrogLine.links(w,t)!=3||rpm(w,t,m)!=128||rpm(w,t,d)!=128||present(w,t)<1)return false;
        require(Works.stock(depot,net.minecraft.world.item.Items.GRAVEL)==6,"village gravel");
        log("VILLAGE PASS D03=2 D14=2 links=3 rpm=128 gravel=6 present="+present(w,t));
        return true;
    }

    public boolean tick(ServerPlayer p){
        Town t=town(p);
        ServerLevel w=p.serverLevel();
        long now=w.getGameTime();
        if(started<0){
            ids=parcels(t);started=now;nextCheck=now+50;
            // Keep the union and eastern berth within the same simulation window.
            TideProof.enter(p,-24,34,24);
            log("LOTS PASS tier="+Works.level(t)+" residents="+t.living()+" plans="+t.charter.complete()
                +" cells="+t.charter.reservations.size()+" native="+t.plots.size());
            return false;
        }
        if(now<nextCheck)return false;
        nextCheck=now+20;
        require(now-started<12000,"timeout "+waiting);
        if(!ship){
            var fault=HarborSteward.verify(w,t,PORT);
            if(fault==null){
                ship=true;log("SHIP PASS "+HarborSteward.status(t,PORT));
            }else waiting=fault;
        }
        if(ship){
            waiting=ready(w,t);
            if(waiting==null){
                var current=read(w,t);
                if(baseline==null){
                    require(current.stock>0,"empty exported sheet vault");
                    baseline=current;sampled=now;
                    log("RELOAD PASS links=9 wheels=10 present="+present(w,t)+"/"+t.living()+" "+current);
                }else if(current.advanced(baseline)){
                    parcels(t);
                    log("FLOW PASS elapsed="+(now-sampled)+" links=9 "+current);
                    return true;
                }
                waiting="flow "+current;
            }
        }
        if(now>=report){report=now+400;log("WAIT tick="+(now-started)+" "+waiting);}
        require(baseline!=null||now-started<3000,"not ready "+waiting);
        return false;
    }

    public void visit(ServerPlayer p,double x,double y,double z,float yaw,float pitch,boolean council){
        Town t=town(p);
        require(ship&&baseline!=null,"camera before checks");
        p.getAbilities().flying=true;p.onUpdateAbilities();p.fallDistance=0;
        p.connection.teleport(x+.5,t.centre.getY()+y,z+.5,yaw,pitch);
        if(council)require(City.local(p,t),"not local for town menu");
    }
}
