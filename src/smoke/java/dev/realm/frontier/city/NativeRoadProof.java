package dev.realm.frontier.city;

import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.HiringMode;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.minecolonies.core.network.messages.server.CreateColonyMessage;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Disposable ocean world only. The island, town hall, hut cores, level-one
 * builder workplace, food, tools and stock are fixtures. No road blocks are
 * placed by this proof. Only the native builder can satisfy the observation.
 */
final class NativeRoadProof {
    private static final BlockPos O=new BlockPos(0,-41,0);
    private static final BlockPos HALL=O.offset(-14,0,13), HUT=O.offset(-6,0,-10), ROAD=O.east(17);
    private static final String PACK="Medieval Oak";
    private static final int EDGE=32;
    private enum Phase { INIT, TERRAIN, CLAIM, HIRE, SUBMIT, OBSERVE, FINISHED, MILL }
    private final NativeMillProof mill=new NativeMillProof();
    private Phase phase=Phase.INIT;
    private long startNanos,start,lastTick=-1,changed,report,entered;
    private String world,orderPath;
    private IColony colony;
    private BuildingBuilder builder;
    private ICitizenData person;
    private IItemHandler store;
    private IBuilderWorkOrder order;
    private int orderId=-1;
    private final Map<BlockPos,BlockState> targets=new LinkedHashMap<>();
    private final Set<BlockPos> seen=new HashSet<>(),witnessed=new HashSet<>();
    private final Set<String> stages=new HashSet<>();
    private int placementTicks,peak,requestPeak;
    private boolean claimed,closePhoto,midPhoto,finishPhoto;
    private long firstPlacement=-1,lastPlacement=-1;

    private static final class Found extends CreateColonyMessage {
        Found(){super(HALL,false,"Road proof",PACK,"fundamentals/townhall1.blueprint");}
        void create(ServerPlayer p){super.onExecute(null,p);}
    }

    private static void log(String line){FoundryProof.log("NATIVE_ROAD "+line);}
    private void require(boolean ok,String issue){
        if(!ok)throw new IllegalStateException("NativeRoadProof "+phase+" "+issue);
    }
    private void enter(Phase next,long now){
        phase=next;
        changed=entered=now;
        log("phase="+next+" t="+(now-start));
    }
    private static void stand(ServerPlayer p,BlockPos at){
        p.getAbilities().flying=true;
        p.onUpdateAbilities();
        p.fallDistance=0;
        p.connection.teleport(at.getX()+.5,at.getY(),at.getZ()+.5,90,10);
    }
    private void island(ServerLevel w){
        for(int x=-EDGE;x<=EDGE;x++)for(int z=-EDGE;z<=EDGE;z++){
            BlockPos top=O.offset(x,0,z);
            require(w.isEmptyBlock(top)&&w.getBlockState(top.below()).is(Blocks.WATER),
                "not empty ocean at "+top);
            for(int i=1;i<=4;i++)require(w.getBlockEntity(top.below(i))==null,"occupied seabed "+top);
        }
        for(int x=-EDGE;x<=EDGE;x++)for(int z=-EDGE;z<=EDGE;z++){
            BlockPos top=O.offset(x,0,z);
            for(int i=4;i>=2;i--)w.setBlock(top.below(i),Blocks.DIRT.defaultBlockState(),18);
            w.setBlock(top.below(),Blocks.GRASS_BLOCK.defaultBlockState(),18);
        }
    }
    private void found(ServerPlayer p){
        var w=p.serverLevel();
        stand(p,HALL.east(2));
        require(w.setBlockAndUpdate(HALL,ModBlocks.blockHutTownHall.defaultBlockState()),"town hall core");
        new Found().create(p);
        colony=IColonyManager.getInstance().getIColonyByOwner(w,p);
        require(colony!=null && colony.getServerBuildingManager().getTownHall()!=null
            && colony.getServerBuildingManager().getTownHall().getPosition().equals(HALL),
            "native colony or hall was not registered");
        log("FIXTURE colony="+colony.getID()+" hall="+HALL.toShortString()+" road="+ROAD.toShortString());
    }
    private boolean claimedAt(ServerLevel w,BlockPos pos){
        var owner=IColonyManager.getInstance().getColonyByPosFromWorld(w,pos);
        return owner!=null && owner.getID()==colony.getID();
    }
    private void hut(ServerPlayer p){
        var w=p.serverLevel();
        stand(p,HUT.east(2).south(2));
        require(w.isEmptyBlock(HUT)&&w.setBlockAndUpdate(HUT,ModBlocks.blockHutBuilder.defaultBlockState()),
            "builder hut core");
        require(w.getBlockEntity(HUT) instanceof TileEntityColonyBuilding,"missing hut tile");
        var tile=(TileEntityColonyBuilding)w.getBlockEntity(HUT);
        tile.setColony(colony);
        tile.setPackName(PACK);
        tile.setBlueprintPath("fundamentals/builder1.blueprint");
        var buildings=colony.getServerBuildingManager();
        var b=buildings.getBuilding(HUT);
        if(b==null)b=buildings.addNewBuilding(tile,w);
        require(b instanceof BuildingBuilder && b.getColony()==colony,"not a native builder hut");
        builder=(BuildingBuilder)b;
        tile.setBuilding(builder);
        builder.getModule(BuildingModules.BUILDER_WORK).setHiringMode(HiringMode.MANUAL);
        // WorkOrderDecoration.canBuild requires a positive building level. This
        // is a workplace fixture, never evidence that the hut itself was built.
        if(!builder.isBuilt() || builder.getBuildingLevel()==0){
            builder.setBuildingLevel(1);
            builder.onUpgradeComplete(null,1);
        }
        builder.markDirty();
        tile.setChanged();
        require(builder.isBuilt() && builder.getBuildingLevel()==1 && buildings.getBuilding(HUT)==builder,
            "level-one workplace not registered");
        store=tile.getItemHandlerCap((net.minecraft.core.Direction)null);
        require(store!=null && store.getSlots()>0,"builder inventory unavailable");
        log("FIXTURE builderHut="+HUT.toShortString()+" level=1 slots="+store.getSlots());
    }

    private static int give(IItemHandler inv,Item item,int amount){
        int left=amount;
        while(left>0){
            int n=Math.min(left,new ItemStack(item).getMaxStackSize());
            ItemStack stack=new ItemStack(item,n);
            for(int slot=0;slot<inv.getSlots()&&!stack.isEmpty();slot++)
                stack=inv.insertItem(slot,stack,false);
            left-=n-stack.getCount();
            if(!stack.isEmpty())break;
        }
        return amount-left;
    }
    private void hire(ServerLevel w){
        var citizens=colony.getCitizenManager();
        var slot=builder.getModule(BuildingModules.BUILDER_WORK);
        person=slot.getFirstCitizen();
        if(person==null){
            person=citizens.getCitizens().stream().filter(c->!c.isChild() && !c.isPaused()
                && c.getJob()==null && c.getEntity().filter(e->e.isAlive()).isPresent()).findFirst().orElse(null);
            if(person==null){
                person=citizens.createAndRegisterCivilianData();
                citizens.spawnOrCreateCitizen(person,w,HUT.east(2).north(2));
            }
            require(!person.isChild() && person.getJob()==null && slot.assignCitizen(person),
                "builder module refused citizen "+person.getId());
        }
        verifyHire();
        person.setSaturation(ICitizenData.MAX_SATURATION);
        var inventory=person.getInventory();
        for(Item tool:List.of(Items.STONE_SHOVEL,Items.STONE_PICKAXE,Items.STONE_AXE,Items.STONE_HOE)){
            require(give(inventory,tool,1)==1,"worker cannot carry "+tool);
            give(store,tool,1);
        }
        require(give(inventory,Items.BREAD,8)==8,"food supply");
        log("HIRED colony="+colony.getID()+" citizen="+person.getId()+" job="+person.getJob().getClass().getSimpleName()
            +" hut="+HUT.toShortString()+" pos="+person.getEntity().orElseThrow().blockPosition().toShortString());
    }
    private void verifyHire(){
        require(person.getJob() instanceof JobBuilder job && job.getWorkBuilding()==builder
            && job.getWorkModule()==builder.getModule(BuildingModules.BUILDER_WORK)
            && job.getWorkModule().hasAssignedCitizen(person)
            && person.getEntity().filter(e->e.isAlive()&&!e.isRemoved()).isPresent(),
            "native builder assignment lost");
    }

    private void submit(ServerPlayer p,IColony colony,BlockPos origin){
        int cell=CivicRules.cell(1,0);
        String issue=NativeDistrict.mark(p,origin);
        require(issue==null,"mark: "+issue);
        issue=NativeDistrict.reserve(p,"WAY",cell);
        require(issue==null,"reserve: "+issue);
        var before=Set.copyOf(colony.getWorkManager().getWorkOrders().keySet());
        issue=NativeDistrict.issue(p,cell);
        require(issue==null,"issue: "+issue);
        String prefix=NativeBuildPack.prefix(colony.getID(),NativeBuildPlot.origin(targets))+"way-";
        var added=colony.getWorkManager().getWorkOrders().values().stream()
            .filter(o->!before.contains(o.getID()) && o instanceof IBuilderWorkOrder
                && NativeBuildPack.PACK.equals(o.getStructurePack()) && o.getStructurePath().startsWith(prefix)).toList();
        require(added.size()==1,"expected one new WAY order; found "+added.size());
        order=(IBuilderWorkOrder)added.getFirst();
        orderId=order.getID();
        orderPath=order.getStructurePath();
        require(NativeBuild.pending(colony,orderId,orderPath),"native receipt missing");
        log("SUBMIT origin="+origin.toShortString()+" cell="+cell+" id="+orderId+" path="+orderPath);
    }

    private void fieldCmd(ServerPlayer p,String command,BlockPos corner){
        if(corner!=null){
            require(p.serverLevel().getBlockState(corner.below()).is(Blocks.GRASS_BLOCK),"survey ground changed");
            stand(p,corner);p.getAbilities().flying=false;p.onUpdateAbilities();p.setOnGround(true);
        }
        try{
            int result=p.server.getCommands().getDispatcher().execute("realmfields "+command,p.createCommandSourceStack());
            require(result==1,"realmfields "+command+" failed at "+p.blockPosition());
        }catch(com.mojang.brigadier.exceptions.CommandSyntaxException err){throw new AssertionError(err);}
    }

    private void survey(ServerPlayer p){
        fieldCmd(p,"farm",null);
        fieldCmd(p,"a",O.offset(-10,0,1));fieldCmd(p,"b",O.offset(-5,0,5));
        fieldCmd(p,"a",O.offset(-10,0,6));fieldCmd(p,"b",O.offset(-8,0,8));
        fieldCmd(p,"wood",null);
        fieldCmd(p,"a",O.offset(-14,0,-6));fieldCmd(p,"b",O.offset(-7,0,-1));
        fieldCmd(p,"pen",null);
        fieldCmd(p,"a",O.offset(1,0,7));fieldCmd(p,"b",O.offset(7,0,13));fieldCmd(p,"show",null);
        var data=NativeFieldsData.get(p.server);
        var identity=new NativeFieldsData.Owner(p.getUUID(),colony.getID(),HALL);
        var plots=data.books.get(identity).plots;
        require(plots.size()==3 && plots.get(0).size()==39 && plots.get(0).parts.size()==2
            && plots.get(1).size()==48 && plots.get(2).size()==49,"land area mismatch");
        var fence=NativeFieldsWork.drawing(plots.get(2));
        require(fence.size()==24&&fence.values().stream().anyMatch(s->s.is(Blocks.OAK_FENCE_GATE)),"pen gate missing");
        require(plots.stream().noneMatch(NativeFieldsData.Plot::issued),"selecting land submitted a job");
        var reservation=NativeDistrict.reserve(p,"HOUSE",CivicRules.cell(0,0));
        require(reservation!=null&&reservation.contains("农林牧"),"district overlaps farm");
        boolean roadProtected=false;
        try{NativeFieldsWork.check(p,colony,NativeFieldsData.Rect.between(ROAD,ROAD.east(2)));}
        catch(IllegalArgumentException expected){roadProtected=expected.getMessage().contains("原生划区");}
        require(roadProtected,"field overlaps road");
        log("RESERVATIONS PASS district and farm mutually exclusive");
        log("SURVEY PASS commands=realmfields farm=39 parts=2 wood=48 pen=49 perimeter="+fence.size()+" selectionOnly=true");
    }

    private int roadStock(IItemHandler items){
        int n=0;
        for(int i=0;i<items.getSlots();i++){
            var s=items.getStackInSlot(i);
            if(!s.isEmpty()&&targets.values().stream().anyMatch(b->s.is(b.getBlock().asItem())))n+=s.getCount();
        }
        return n;
    }

    private void issue(ServerPlayer p){
        var w=p.serverLevel();
        verifyHire();
        targets.putAll(NativeLayout.plan(p,colony,"WAY",ROAD,1));
        Map<Item,Integer> bill=new LinkedHashMap<>();
        for(var entry:targets.entrySet()){
            BlockPos pos=entry.getKey();
            require(w.hasChunkAt(pos) && claimedAt(w,pos),"unclaimed road cell "+pos.toShortString());
            require(w.isEmptyBlock(pos),"site not empty before submission "+pos.toShortString());
            Item item=entry.getValue().getBlock().asItem();
            require(item!=Items.AIR,"unobtainable road block "+entry.getValue());
            bill.merge(item,1,Integer::sum);
        }
        require(targets.size()>1,"no road plan");
        for(var demand:bill.entrySet()){
            int amount=demand.getValue();
            require(give(store,demand.getKey(),amount)==amount,"hut full "+demand);
        }
        log("STOCK nativeHut="+bill+" targets="+targets.size());
        require(roadStock(store)==targets.size(),"insufficient starting road supply");
        submit(p,colony,O);
        require(order.getColony()==colony && order.canBuild(builder),"order does not belong to this builder");
        require(targets.entrySet().stream().noneMatch(e->w.getBlockState(e.getKey()).equals(e.getValue())),
            "submission placed target blocks synchronously");
        // Do not claim the order in the fixture. Observe the builder's own pickup.
        log("ORDER id="+orderId+" type="+order.getWorkOrderType()+" at="+order.getLocation()
            +" path="+order.getStructurePath()+" claimedBy="+order.getClaimedBy());
    }

    private String diagnostics(ServerLevel w,long now){
        var s=new StringBuilder("phase=").append(phase).append(" t=").append(now-start)
            .append(" idle=").append(now-changed).append(" wallSec=").append(elapsedSeconds());
        if(colony!=null)s.append(" active=").append(colony.isActive())
            .append(" claimHut=").append(claimedAt(w,HUT)).append(" claimRoad=").append(claimedAt(w,ROAD))
            .append(" orders=").append(colony.getWorkManager().getWorkOrders().keySet());
        if(person!=null){
            s.append(" citizen=").append(person.getId()).append(" status=").append(person.getJobStatus())
                .append(" working=").append(person.isWorking()).append(" paused=").append(person.isPaused())
                .append(" hunger=").append(person.getSaturation());
            person.getEntity().ifPresent(e->s.append(" pos=").append(e.blockPosition().toShortString())
                .append(" navDone=").append(e.getNavigation().isDone()));
        }
        if(builder!=null && person!=null){
            var progress=builder.getProgress();
            s.append(" task=").append(builder.hasWorkOrder()?builder.getWorkOrder().getID():"none")
                .append(" progress=").append(progress==null?"none":progress.getA()+"/"+progress.getB());
            s.append(" slabsHut=").append(roadStock(store)).append(" slabsWorker=").append(roadStock(person.getInventory()));
            var requests=new java.util.ArrayList<>(builder.getOpenRequests(person.getId()));
            requests.addAll(builder.getOpenRequests(-1));
            s.append(" openRequests=").append(requests.size());
            requests.stream().limit(5).forEach(r->s.append(" [").append(r.getRequest().getClass().getSimpleName())
                .append(" ").append(r.getState()).append(" ").append(r.getShortDisplayString().getString()).append("]"));
            s.append(" needed=");
            builder.getNeededResources().values().stream().limit(7).forEach(r->s.append(r.getItem())
                .append(" ").append(r.getAvailable()).append("/").append(r.getAmount()).append(","));
        }
        if(order!=null){
            s.append(" id=").append(orderId).append(" stage=").append(order.getStage())
                .append(" claimant=").append(order.getClaimedBy()).append(" requested=").append(order.isRequested())
                .append(" targetPeak=").append(peak).append("/").append(targets.size())
                .append(" placementSamples=").append(placementTicks).append(" workerNearby=").append(witnessed.size());
            targets.entrySet().stream().filter(e->!w.getBlockState(e.getKey()).equals(e.getValue())).limit(2)
                .forEach(e->s.append(" missing=").append(e.getKey().toShortString()).append(" ")
                    .append(w.getBlockState(e.getKey())).append(" -> ").append(e.getValue()));
        }
        return s.toString();
    }

    private long elapsedSeconds(){return TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()-startNanos);}

    private void photo(FoundryProof f,ServerPlayer p,String name,BlockPos at,int dx,int dz,double height){
        // FoundryProof's native smoke mode uses O as its camera reference.
        double tx=at.getX()-O.getX(),ty=at.getY()-O.getY(),tz=at.getZ()-O.getZ();
        f.view(p,"native-road-"+name,tx+dx,ty+height,tz+dz,tx,ty+.45,tz,8);
    }

    private void observe(FoundryProof f,ServerPlayer p,long now){
        var w=p.serverLevel();
        verifyHire();
        var worker=person.getEntity().orElseThrow();
        var active=colony.getWorkManager().getWorkOrders().get(orderId);
        require(active==null || NativeBuild.pending(colony,orderId,orderPath),"native order id reused");
        boolean assigned=active!=null && active.getID()==orderId && HUT.equals(active.getClaimedBy())
            && builder.hasWorkOrder() && builder.getWorkOrder().getID()==orderId;
        if(assigned && !claimed){
            changed=now;
            claimed=true;
            log("CLAIM id="+orderId+" worker="+person.getId()+" hut="+HUT.toShortString());
        }
        if(assigned && order.getStage()!=null && stages.add(order.getStage().toString())){
            changed=now;
            log("STAGE id="+orderId+" stage="+order.getStage()+" t="+(now-start));
        }
        int open=builder.getOpenRequests(person.getId()).size();
        if(open>requestPeak){
            requestPeak=open;
            log("REQUEST "+diagnostics(w,now));
        }
        int matched=0;
        BlockPos nearby=null;
        for(var entry:targets.entrySet()){
            BlockPos pos=entry.getKey();
            if(!w.getBlockState(pos).equals(entry.getValue()))continue;
            matched++;
            if(seen.add(pos) && assigned && worker.distanceToSqr(pos.getCenter())<=12*12){
                witnessed.add(pos);
                nearby=pos;
            }
        }
        if(matched>peak){
            changed=now;
            if(firstPlacement<0)firstPlacement=now;
            lastPlacement=now;
            if(nearby!=null)placementTicks++;
            peak=matched;
            log("PLACEMENT id="+orderId+" t="+(now-start)+" matched="+matched+"/"+targets.size()
                +" citizen="+worker.blockPosition().toShortString()+" assigned="+assigned+" near="+nearby);
            if(!closePhoto && nearby!=null && matched<targets.size()){
                closePhoto=true;
                photo(f,p,"building",worker.blockPosition(),4,5,.25);
                return;
            }
        }
        if(active!=null&&matched>=34&&!midPhoto){
            midPhoto=true;f.clip(p,"native-road-mid",17,6.8,10,17,.4,0,68);return;
        }
        if(active!=null&&matched>=83&&!finishPhoto){finishPhoto=true;photo(f,p,"paving",ROAD,5,10,4.2);return;}
        if(active!=null)return;
        if(!claimed || matched!=targets.size() || placementTicks<2 || firstPlacement>=lastPlacement || !closePhoto)
            throw new IllegalStateException("Order disappeared without witnessed multi-tick completion: "+diagnostics(w,now));
        require(NativeBuild.finished(w,colony,orderId,orderPath,targets),"native completion check failed");
        log("FULL "+diagnostics(w,now));
        require(roadStock(store)+roadStock(person.getInventory())==0,"road supplies not spent");
        enter(Phase.FINISHED,now);
        photo(f,p,"complete",ROAD,6,11,1.6);
    }

    boolean run(FoundryProof f,ServerPlayer p,long now){
        if(now==lastTick)return false;
        lastTick=now;
        var w=p.serverLevel();
        if(phase==Phase.INIT){
            startNanos=System.nanoTime();
            start=report=now;
            world=BuildProof.isolated(p);
            require(p.getAbilities().mayfly && TownBook.get(p.server).towns.isEmpty()
                && IColonyManager.getInstance().getIColonyByOwner(w,p)==null,"fresh private creative world required");
            Minecraft client=Minecraft.getInstance();
            client.execute(()->client.options.setCameraType(CameraType.FIRST_PERSON));
            stand(p,O.above(9));
            w.setDayTime(1600);
            w.setWeatherParameters(20000,0,false,false);
            enter(Phase.TERRAIN,now);
            return false;
        }
        require(world.equals(BuildProof.isolated(p)),"test world changed");
        if(phase==Phase.MILL)return mill.run(f,p,now,colony,builder,person,store);
        if(elapsedSeconds()>=600 || now-changed>=1200){
            String info=diagnostics(w,now);
            log("STALL "+info);
            throw new IllegalStateException("Native road timeout "+info);
        }
        if(now-report>=300){
            log("PROGRESS "+diagnostics(w,now));
            report=now;
        }
        if(w.getDayTime()%24000>11000)w.setDayTime(1600);
        switch(phase){
            case TERRAIN -> {
                if(now-entered<35 || !w.hasChunksAt(O.offset(-EDGE,0,-EDGE),O.offset(EDGE,0,EDGE))
                    || !w.isPositionEntityTicking(HALL) || !w.isPositionEntityTicking(HUT))return false;
                island(w);
                found(p);
                p.server.tickRateManager().setTickRate(48);
                enter(Phase.CLAIM,now);
            }
            case CLAIM -> {
                if(now-entered<40 || !colony.isActive() || !claimedAt(w,HUT) || !claimedAt(w,O)
                    || !claimedAt(w,ROAD) || !claimedAt(w,ROAD.east(8)) || !claimedAt(w,ROAD.north(8)))return false;
                hut(p);
                enter(Phase.HIRE,now);
            }
            case HIRE -> {
                if(now-entered<10 || !colony.isActive())return false;
                hire(w);
                enter(Phase.SUBMIT,now);
                photo(f,p,"hired",HUT,5,4,.15);
            }
            case SUBMIT -> {
                if(now-entered<10 || !w.isPositionEntityTicking(ROAD))return false;
                stand(p,O);
                issue(p);
                enter(Phase.OBSERVE,now);
            }
            case OBSERVE -> observe(f,p,now);
            case FINISHED -> {
                verifyHire();
                require(targets.entrySet().stream().allMatch(e->w.getBlockState(e.getKey()).equals(e.getValue())),
                    "road did not survive the final photo");
                p.server.tickRateManager().setTickRate(20);
                survey(p);
                log("PASS colony="+colony.getID()+" order="+orderId+" citizen="+person.getId()
                    +" matched="+peak+" witnessedTicks="+placementTicks+" openRequestPeak="+requestPeak
                    +" elapsedTicks="+(now-start)+" wallSec="+elapsedSeconds());
                enter(Phase.MILL,now);return false;
            }
            default -> throw new IllegalStateException("unexpected phase "+phase);
        }
        return false;
    }
}
