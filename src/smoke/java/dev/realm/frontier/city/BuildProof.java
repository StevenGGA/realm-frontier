package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.storage.LevelResource;

/** Only in the disposable industrial smoke world. The fixture supplies materials and selects a
 * builder. Worksite selection, navigation, placement and payment run through the live scheduler. */
public final class BuildProof {
    private BuildProof(){}
    private static final int LOT=6,WING=7;
    private record Witness(String world,UUID town,UUID worker,Job job,boolean pinned,boolean night,
                           long start,WeakReference<Town> previous){}
    private static Witness run;
    private static int stage,experience;
    private static Map<Item,Integer> remaining;
    private static void require(boolean ok,String message){
        if(!ok)throw new AssertionError("BuildProof: "+message);
    }
    static String isolated(ServerPlayer p){
        var server=p.server;
        require(server.isSameThread(),"server thread");
        String name=server.getWorldData().getLevelName();
        require(Boolean.getBoolean("realm.smoke")&&server.isSingleplayer()&&!server.isPublished()
            &&server.getPlayerCount()==1&&server.isSingleplayerOwner(p.getGameProfile())
            &&name.matches("Proof-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
            &&server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                .endsWith(Path.of("smoke-game-dev4","saves",name))
            &&p.serverLevel()==server.overworld()&&p.isAlive()&&!p.isSpectator()&&p.mayBuild(),"private smoke owner only");
        return name;
    }
    private static int buildXp(Town t){
        return t.people.values().stream().mapToInt(r->r.experience.getOrDefault(Job.BUILD,0)).sum();
    }
    private static void supply(Town t,BarrelBlockEntity box){
        Works.Design design=Works.next(t,LOT);
        var supplies=new ArrayList<ItemStack>();
        design.cost().forEach((item,count)->{
            int missing=count-Works.stock(box,item);
            while(missing>0){
                var supplied=new ItemStack(item);
                int amount=Math.min(missing,supplied.getMaxStackSize());
                supplied.setCount(amount);supplies.add(supplied);
                missing-=amount;
            }
        });
        require(!design.cost().containsKey(Items.CHAIN)&&Works.stock(box,Items.CHAIN)==0,"premature network material");
        int free=0;
        for(int i=0;i<box.getContainerSize();i++)if(box.getItem(i).isEmpty())free++;
        require(Works.tradeBundle(box,Map.of(),supplies)&&Works.canAfford(box,design),
            "depot stage "+(stage+1)+" free="+free+" supplyStacks="+supplies.size()+" "+Works.shortage(box,design));
        remaining=new LinkedHashMap<>();
        design.cost().forEach((item,count)->remaining.put(item,Works.stock(box,item)-count));
        if(design.refund()==Items.BUCKET)
            remaining.put(Items.BUCKET,Works.stock(box,Items.BUCKET)+design.cost().getOrDefault(Items.WATER_BUCKET,0)
                +design.cost().getOrDefault(Items.LAVA_BUCKET,0));
        experience=buildXp(t);
    }
    public static void prepare(ServerPlayer p){
        String world=isolated(p);
        ServerLevel w=p.serverLevel();
        Town t=TownBook.get(p.server).towns.values().stream()
            .filter(candidate->candidate.owner.equals(p.getUUID())&&City.local(p,candidate)&&Works.level(candidate)>=3)
            .min(Comparator.comparingDouble(candidate->p.distanceToSqr(candidate.centre.getCenter())))
            .orElseThrow(()->new AssertionError("BuildProof: local rank 3 town required"));
        var box=Works.depot(w,t);
        require(box!=null&&!t.occupied(LOT)&&!t.occupied(WING)&&p.mayBuild(),"depot and two free lots 6/7");
        long now=w.getGameTime();
        Person r=t.people.values().stream()
            .filter(a->a.alive()&&a.age(now)>=18&&!a.sick&&a.missed==0&&!TownShops.busy(t,a)&&Residents.present(w,t,a)!=null)
            .findFirst().orElseThrow(()->new AssertionError("BuildProof: healthy, present adult required"));
        String reason=PlantBuilding.order(p,t,LOT,Plant.QUARRY,0);
        require(reason==null,"cannot order quarry "+reason);
        Plot lot=t.plots.get(LOT);
        require(lot.autoGrow&&lot.pending()&&!lot.built&&lot.stage==0&&lot.plant==Plant.QUARRY
            &&lot.quarterTurns==0&&!t.occupied(WING),"new single-parcel order");
        require(PlantBuilding.order(p,t,LOT,Plant.MILL)!=null&&lot==t.plots.get(LOT),"duplicate order");
        run=new Witness(world,t.seal,r.id,r.job,r.pinned,r.night,now,new WeakReference<>(t));
        r.job=Job.BUILD;r.pinned=true;r.night=!working(w.getDayTime(),false);r.nextWork=0;
        stage=0;
        lot.autoGrow=false;
        supply(t,box);
        require(!PlantBuilding.working(w,t,LOT),"production while pending");
        System.out.println("REALM_BUILD START lot=6 worker="+r.name+" site="+t.spot(LOT)+" turns="+lot.quarterTurns);
    }
    private static Town current(ServerPlayer p){
        String world=isolated(p);
        require(run!=null&&world.equals(run.world),"world changed");
        Town t=TownBook.get(p.server).towns.get(run.town);
        require(t!=null&&t.owner.equals(p.getUUID())&&t.plots.containsKey(LOT),"missing town or order");
        return t;
    }
    private static void intact(ServerLevel w,Town t){
        if(!Works.intact(w,t,LOT,Zone.MILL)){
            for(var e:Works.completed(t,LOT).blocks().entrySet()){
                var state=w.getBlockState(e.getKey());
                require(PlantBuilding.aligned(e.getValue(),state),"mismatch "+e.getKey()+" expected "+e.getValue()+" got "+state);
            }
            throw new AssertionError("BuildProof: incomplete or unloaded plot 6/7");
        }
        require(PlantBuilding.working(w,t,LOT),"inactive completed plant");
    }
    private static void merged(ServerPlayer p,Town t){
        int size=t.plots.size();
        require(t.claim(LOT)==LOT&&t.claim(WING)==LOT&&!t.plots.containsKey(WING)
            &&t.occupied(WING)&&t.plots.get(LOT).merged(),"missing east wing");
        require(Works.reserve(p.serverLevel(),t,WING,Zone.ROAD,p)==null,"road overwrote east wing");
        require(PlantBuilding.order(p,t,WING,Plant.QUARRY,0)!=null&&t.claim(WING)==LOT
            &&t.plots.size()==size&&!t.plots.containsKey(WING),"duplicate order entered east wing");
    }
    /** Poll after resident ticks. The script shortens cooldowns, never invokes Works.build or places blocks. */
    public static boolean step(ServerPlayer p){
        Town t=current(p);
        require(t==run.previous.get(),"unexpected reload");
        if(stage==3)return true;
        var w=p.serverLevel();
        var box=Works.depot(w,t);
        Plot lot=t.plots.get(LOT);
        Person r=t.people.get(run.worker);
        require(box!=null&&r!=null&&r.alive()&&lot.plant==Plant.QUARRY,"builder, quarry or depot lost");
        r.night=!working(w.getDayTime(),false);
        if(lot.pending()){
            long elapsed=w.getGameTime()-run.start;
            if(elapsed%100<5)System.out.println("REALM_BUILD WAIT stage="+stage+" ticks="+elapsed+" task="+r.task+" notice="+t.notice);
            require(elapsed<1800,"timed out "+r.task+" / "+t.notice);
            return false;
        }
        require(lot.built&&lot.stage==stage+1&&buildXp(t)>experience,"resident did not earn build XP for this stage");
        remaining.forEach((item,count)->require(Works.stock(box,item)==count,
            "depot debit "+item+" expected "+count+" got "+Works.stock(box,item)));
        intact(w,t);
        stage=lot.stage;
        if(stage==1)require(!t.occupied(WING),"premature east wing claim");
        else merged(p,t);
        System.out.println("REALM_BUILD STAGE "+stage+" paid=true xp="+buildXp(t)+" elapsed="+(w.getGameTime()-run.start));
        if(stage==3){
            lot.autoGrow=true;
            r.job=run.job;r.pinned=run.pinned;r.night=run.night;
            TownBook.get(p.server).setDirty();
            System.out.println("REALM_BUILD PASS resident quarry 1-2-3 lot=6 wing=7 overlapRejected=true");
            return true;
        }
        supply(t,box);
        PlantBuilding.expand(w,t,box);
        require(!lot.pending(),"expansion ignored disabled switch");
        lot.autoGrow=true;
        PlantBuilding.expand(w,t,box);
        require(lot.upgrading&&!PlantBuilding.working(w,t,LOT),"no automatic upgrade or still producing: "+t.notice);
        merged(p,t);
        lot.autoGrow=false; // let this probe observe the next completion before the governor can request more
        r.nextWork=0;
        TownBook.get(p.server).setDirty();
        return false;
    }
    public static void reload(ServerPlayer p){
        Town t=current(p);
        Plot lot=t.plots.get(LOT);
        require(t!=run.previous.get()&&stage==3&&lot.plant==Plant.QUARRY&&lot.stage==3&&lot.autoGrow&&!lot.pending()
            &&lot.quarterTurns==0&&!lot.legacyPlant,
            "saved quarry state");
        merged(p,t);
        intact(p.serverLevel(),t);
        System.out.println("REALM_BUILD RELOAD PASS lot=6 wing=7 stage=3");
    }
}
