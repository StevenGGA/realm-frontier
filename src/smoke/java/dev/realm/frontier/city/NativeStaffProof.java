package dev.realm.frontier.city;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.core.network.messages.server.CreateColonyMessage;
import com.steven.realmcore.ColonyBridge;
import com.steven.realmcore.RealmItems;
import com.steven.realmcore.RealmSavedData;
import dev.realm.frontier.Panel;
import dev.realm.industry.WorkerBinding;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static dev.realm.frontier.city.PlantMachines.*;

/** Separate disposable world. Use real charter, factory, hut, hiring and processing paths.
 * The elevated street, building supplies and new citizen are fixtures. Only the negative
 * attendance check relocates the worker. Arrival and hand-cranking are exclusively native AI. */
public final class NativeStaffProof {
    private NativeStaffProof(){}
    private static final int MILL=7;
    private static final BlockPos HALL=new BlockPos(8,192,8);
    private static final InteractionHand HAND=InteractionHand.MAIN_HAND;
    private static String world;
    private static IColony colony;
    private static Town town;
    private static ICitizenData person;
    private static NativeStaff.Ticket ticket;
    private static BlockPos hut,centre;
    private static int phase;
    private static long start,mark,last=-1,report=-1;
    private static boolean reached,turned;
    private static void log(String msg){System.out.println("REALM_STAFF "+msg);}
    private static void check(boolean ok,String msg){
        if(!ok)throw new IllegalStateException("NativeStaffProof phase="+phase+" "+msg);
    }
    // Same upstream creation handler as ColonyTestSupport in the Core integration suite.
    private static final class Found extends CreateColonyMessage {
        Found(){super(HALL,false,"Staff proof","Medieval Oak","fundamentals/townhall1.blueprint");}
        void run(ServerPlayer p){super.onExecute(null,p);}
    }
    private static void stand(ServerPlayer p,BlockPos pos){
        p.connection.teleport(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
        p.fallDistance=0;
    }
    private static void watch(ServerPlayer p){
        var crank=drive(town,MILL);
        var eye=at(town,MILL,3,2,4);
        double x=eye.getX()+.25,y=eye.getY(),z=eye.getZ()+.75;
        double dx=x-(crank.getX()+1),dz=crank.getZ()+.5-z;
        p.closeContainer();p.getAbilities().flying=true;p.onUpdateAbilities();
        p.connection.teleport(x,y,z,(float)Math.toDegrees(Math.atan2(dx,dz)),
            (float)Math.toDegrees(Math.atan2(y+1.62-crank.getY()-.45,Math.hypot(dx,dz))));
        p.fallDistance=0;
    }
    private static void floor(ServerLevel w,int from,int to,int z0,int z1){
        for(int x=from;x<=to;x++)for(int z=z0;z<=z1;z++){
            var ground=new BlockPos(x,HALL.getY()-1,z);
            check(w.hasChunkAt(ground)&&w.getBlockEntity(ground)==null,"street blocked "+ground);
            w.setBlock(ground,Blocks.GRASS_BLOCK.defaultBlockState(),18);
        }
    }
    private static void use(ServerPlayer p,ItemStack held,BlockPos clicked,boolean sneak){
        var old=p.getMainHandItem();
        p.setItemInHand(HAND,held);p.setShiftKeyDown(sneak);
        try{
            var hit=new BlockHitResult(Vec3.atCenterOf(clicked).add(0,.5,0),Direction.UP,clicked,false);
            var result=p.gameMode.useItemOn(p,p.serverLevel(),held,HAND,hit);
            check(result.consumesAction(),"interaction failed "+clicked+" "+result);
        }finally{
            p.setShiftKeyDown(false);p.setItemInHand(HAND,old);
        }
    }
    private static void click(ServerPlayer p,String label){
        check(p.containerMenu instanceof Panel,"missing panel "+label);
        Panel ui=(Panel)p.containerMenu;
        var seen=new ArrayList<String>();
        for(int i=0;i<ui.size();i++){
            var name=ui.icon(i).getHoverName().getString();seen.add(name);
            if(name.contains(label)){check(ui.clickMenuButton(p,i),"button refused "+label);return;}
        }
        throw new IllegalStateException("Missing "+label+" in "+seen);
    }
    private static BarrelBlockEntity bin(ServerLevel w,BlockPos pos){
        var b=PlantLogistics.barrel(w,town,pos);
        check(b!=null,"factory barrel unavailable "+pos);return b;
    }
    private static void makeMill(ServerPlayer p){
        ServerLevel w=p.serverLevel();
        var old=p.getMainHandItem();
        p.setItemInHand(HAND,new ItemStack(Items.BARREL));
        try{
            Panel.open(p,"自由镇",City::page);
            click(p,"消耗1木桶");
        }finally{p.closeContainer();p.setItemInHand(HAND,old);}
        town=TownBook.get(p.server).towns.values().stream().filter(t->t.centre.equals(centre)&&t.owner.equals(p.getUUID()))
            .findFirst().orElseThrow(()->new IllegalStateException("free town creation failed at "+centre));
        var reason=PlantBuilding.order(p,town,MILL,Plant.MILL,0);
        check(reason==null,"mill order "+reason);
        var supplies=new ArrayList<ItemStack>();
        Works.next(town,MILL).cost().forEach((item,n)->supplies.add(new ItemStack(item,n)));
        check(Works.tradeBundle(Works.depot(w,town),Map.of(),supplies),"mill supplies");
        stand(p,town.spot(MILL).south(10));
        reason=Residents.operate(w,town,MILL,Job.BUILD,p);
        check(reason==null&&PlantMachines.ready(w,town,MILL),"mill construction "+reason);
        var policy=new PlantLogistics.Policy();
        policy.target=PlantLogistics.HOLD;policy.store(bin(w,output(town,MILL)));
        stand(p,at(town,MILL,-4,1,2));
    }
    private static void hire(ServerPlayer p){
        var w=p.serverLevel();
        var citizens=colony.getCitizenManager();
        person=citizens.createAndRegisterCivilianData();
        citizens.spawnOrCreateCitizen(person,w,hut.west(3).north(3));
        var worker=person.getEntity().orElseThrow();
        check(!person.isChild()&&person.getJob()==null&&worker.isAlive()&&worker.distanceToSqr(hut.getCenter())<=1024,
            "expected nearby unemployed adult");
        check(!WorkerBinding.canReachPress(w,drive(town,MILL),worker),"worker started at crank");
        use(p,ItemStack.EMPTY,hut,false);
        click(p," · #"+person.getId());
        p.closeContainer();
        var box=bin(w,input(town,MILL));
        ticket=NativeStaff.Ticket.read(box.getPersistentData().getCompound(NativeStaff.KEY));
        check(ticket!=null&&ticket.citizen()==person.getId()&&ticket.colony()==colony.getID()
                &&ticket.hut().equals(hut)&&ticket.tile()==MILL&&NativeStaff.site(w,ticket)==town
                &&person.getJob() instanceof NativeOperator job&&ticket.equals(job.ticket)
                &&NativeStaff.operator(w,ticket)==job&&job.lastWork<0,"no two-sided contract");
        check(town.people.isEmpty()&&rpm(w,town,MILL)==0&&box.isEmpty(),"pre-existing labour, power or materials");
        box.setItem(0,new ItemStack(Items.COBBLESTONE));box.setChanged();
        log("HIRED native="+person.getId()+" from="+worker.blockPosition()+" drive="+drive(town,MILL)+" freeTownWorkers="+town.living());
    }
    private static void barrier(ServerLevel w,boolean closed){
        var pos=hut.west(4).south(3);
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)if(Math.abs(x)==2||Math.abs(z)==2)
            for(int y=0;y<=2;y++)w.setBlockAndUpdate(pos.offset(x,y,z),(closed?Blocks.GLASS:Blocks.AIR).defaultBlockState());
    }
    private static void absent(ServerLevel w){
        // A physical separation fixture tests a still-bound operator, not a fired worker.
        var pos=hut.west(4).south(3);
        barrier(w,true);
        var worker=person.getEntity().orElseThrow();
        worker.getNavigation().stop();
        worker.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
        check(!WorkerBinding.canReachPress(w,drive(town,MILL),worker),"separation failed");
        var box=bin(w,input(town,MILL));
        check(box.isEmpty(),"first cobblestone not consumed");
        box.setItem(0,new ItemStack(Items.COBBLESTONE));box.setChanged();
    }
    public static boolean step(ServerPlayer p){
        check(Boolean.getBoolean("realm.staffproof")&&Boolean.getBoolean("realm.valley"),"staff proof flags required");
        String name=BuildProof.isolated(p);
        var w=p.serverLevel();long now=w.getGameTime();
        if(world!=null)check(name.equals(world),"wrong test world");
        if(last==now)return false;
        last=now;
        if(phase==0){
            check(TownBook.get(p.server).towns.isEmpty()&&IColonyManager.getInstance().getIColonyByOwner(w,p)==null
                &&RealmSavedData.get(p.server).membership(p.getUUID()).isEmpty(),"fresh private world required");
            world=name;start=mark=now;
            w.setDayTime(2500);
            w.setWeatherParameters(6000,0,false,false);
            check(p.getAbilities().mayfly,"creative proof owner required");
            p.getAbilities().flying=true;p.onUpdateAbilities();stand(p,HALL.above(3));
            phase=1;return false;
        }
        check(now-start<3100,"timeout after "+(now-start)+" ticks");
        long dt=now-mark;
        if(phase==1){
            if(dt<20||!w.hasChunksAt(HALL.offset(-8,0,-8),HALL.offset(8,0,8))||!w.isPositionEntityTicking(HALL))return false;
            floor(w,0,16,0,16);
            stand(p,HALL.east(2));
            check(w.isEmptyBlock(HALL),"occupied hall");
            w.setBlockAndUpdate(HALL,BuiltInRegistries.BLOCK.get(ColonyBridge.TOWN_HALL).defaultBlockState());
            new Found().run(p);
            colony=IColonyManager.getInstance().getIColonyByOwner(w,p);
            check(colony!=null&&colony.getServerBuildingManager().getTownHall()!=null,"native town hall creation");
            use(p,new ItemStack(RealmItems.FOUNDING_CHARTER.get()),HALL,true);
            var data=RealmSavedData.get(p.server);
            var kingdom=data.kingdom(data.membership(p.getUUID()).orElseThrow().kingdomId()).orElseThrow();
            check(data.colonyBinding(kingdom.firstTownId()).orElseThrow().colony().colonyId()==colony.getID(),"charter binding");
            log("BOUND colony="+colony.getID()+" hall="+HALL);
            stand(p,HALL.east(40).above(3));
            phase=2;mark=now;return false;
        }
        if(phase==2){
            if(dt<40||!colony.isActive())return false;
            // Find the loaded east claim edge. Neither factory nor depot may overlap it.
            int edge=-1;
            for(int dx=1;dx<=126;dx++){
                BlockPos point=HALL.east(dx);
                if(!w.hasChunkAt(point))return false;
                if(IColonyManager.getInstance().getColonyByPosFromWorld(w,point)==null){edge=point.getX();break;}
            }
            if(edge<16)return false;
            hut=new BlockPos(edge-3,HALL.getY(),HALL.getZ()+3);
            centre=new BlockPos(edge+11,HALL.getY(),HALL.getZ()+17);
            if(!w.hasChunksAt(HALL.offset(-6,0,-12),centre.offset(11,14,4)))return false;
            floor(w,0,edge+22,-4,29);
            stand(p,hut.east(1).south(2));
            check(NativeStaff.authorized(p,hut)==colony&&Works.free(w,centre)&&Works.free(w,centre.north(17)),"bad border");
            use(p,new ItemStack(NativeOffice.BLOCK.get()),hut.below(),false);
            check(w.getBlockEntity(hut) instanceof NativeOffice.Marker,"hut placement");
            log("BORDER hut="+hut+" town="+centre+" mill="+centre.north(17));
            phase=3;mark=now;return false;
        }
        if(phase==3){
            if(dt<10)return false;
            use(p,ItemStack.EMPTY,hut,false);
            if(!(colony.getServerBuildingManager().getBuilding(hut) instanceof NativeOffice.Post post)||!post.isBuilt())
                click(p,"登记派驻工棚");
            p.closeContainer();
            check(colony.getServerBuildingManager().getBuilding(hut) instanceof NativeOffice.Post office&&office.isBuilt()
                &&office.getBuildingLevel()==1,"unregistered hut");
            check(Works.free(w,centre)&&Works.free(w,centre.north(17).west(8)),"office claimed the factory land");
            stand(p,centre.north(2));phase=4;mark=now;return false;
        }
        if(phase==4){
            if(dt<10||!w.isPositionEntityTicking(centre)||!w.isPositionEntityTicking(centre.north(17)))return false;
            makeMill(p);phase=5;mark=now;return false;
        }
        if(phase==5){
            if(dt<8)return false;
            Factories.detail(p,town,MILL);
            click(p,"选作派驻工厂");
            check(bin(w,input(town,MILL)).getPersistentData().hasUUID("RealmFactoryOffer"),"factory offer");
            stand(p,hut.east(1).south(2));phase=6;mark=now;return false;
        }
        if(phase==6){
            if(dt<10||!colony.isActive())return false;
            hire(p);watch(p);phase=7;mark=now;return false;
        }
        var box=bin(w,input(town,MILL));
        var exit=bin(w,output(town,MILL));
        var worker=person.getEntity().orElseThrow();
        var job=(NativeOperator)person.getJob();
        check(job!=null&&ticket.equals(job.ticket)&&ticket.equals(NativeStaff.Ticket.read(box.getPersistentData().getCompound(NativeStaff.KEY))),
            "lost operator contract");
        int speed=rpm(w,town,MILL);
        boolean here=WorkerBinding.canReachPress(w,drive(town,MILL),worker);
        if(report<0||now-report>=100){
            log("phase="+phase+" dt="+dt+" worker="+worker.blockPosition()+" job="+person.getJobStatus()+" active="+colony.isActive()
                +" lastWork="+job.lastWork+" reach="+here+" rpm="+speed+" used="+taken(box)+" made="+count(box)+" "+state(box));
            report=now;
        }
        if(phase==7){
            if(here&&job.lastWork>=mark&&now-job.lastWork<=20&&NativeStaff.operator(w,ticket)==job)reached=true;
            if(!reached)check(taken(box)==0&&count(box)==0&&speed==0,"work began before arrival");
            if(reached&&speed>0)turned=true;
            if(count(box)==0)return false;
            check(reached&&turned&&taken(box)==1&&Works.stock(exit,Items.GRAVEL)>0,"native attendance or real output missing");
            log("ARRIVAL PASS ticks="+dt+" rpm="+speed+" native="+person.getId()+" gravel="+Works.stock(exit,Items.GRAVEL));
            absent(w);phase=8;mark=now;return false;
        }
        if(phase==8){
            check(!here&&taken(box)==1&&Works.stock(box,Items.COBBLESTONE)==1,"second batch entered while worker was away");
            if(dt<120)return false;
            check(speed==0&&job.lastWork<=mark&&Works.stock(exit,Items.GRAVEL)>0,"crank still driven without attendance");
            log("ABSENCE PASS isolatedTicks="+dt+" waitingCobble=1 rpm=0");
            barrier(w,false);watch(p);mark=now;phase=9;return false;
        }
        if(!here||job.lastWork<mark||now-job.lastWork>20||speed==0||taken(box)!=2||count(box)<2)return false;
        check(NativeStaff.operator(w,ticket)==job&&Works.stock(exit,Items.GRAVEL)>=2,"operator or output missing on return");
        watch(p);
        log("PASS colony="+colony.getID()+" citizen="+person.getId()+" hiredViaPanel=true walked=true handCrank=true"
            +" offsiteFixture=true returned=true gravel="+Works.stock(exit,Items.GRAVEL)+" rpm="+speed);
        return true;
    }
}
