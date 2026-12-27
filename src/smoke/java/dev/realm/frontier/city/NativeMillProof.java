package dev.realm.frontier.city;

import com.ldtteam.structurize.api.RotationMirror;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.minecolonies.core.colony.workorders.WorkOrderDecoration;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Equipment-only proof appended to NativeRoadProof. Uses the existing proof island, builder,
 * and empty grass floor; supplies exactly eight parts to the hut and one cobble to the player.
 * No D03 shell, district entitlement, UI installation flow or native warehouse is being tested.
 */
final class NativeMillProof {
    private enum Phase { SETUP, BUILD, FEED, TURN, CHECK }
    private Phase phase=Phase.SETUP;
    private String world;
    private BlockPos center;
    private Map<BlockPos,BlockState> parts;
    private final Map<Item,Integer> bill=new LinkedHashMap<>();
    private WorkOrderDecoration order;
    private long start,changed,report,nanos,last=-1,firstPlaced=-1,lastPlaced=-1,lastTurn=-1;
    private int peak,pickup,nearTicks,turns,maxTimer,oldSlot;
    private boolean claimed,buildingPhoto,sawInput,turnPhoto;
    private float peakSpeed;

    private static void log(String text){FoundryProof.log("NATIVE_MILL "+text);}
    private void check(boolean ok,String reason){
        if(!ok)throw new IllegalStateException("NativeMillProof "+phase+" "+reason);
    }
    private void photo(FoundryProof f,ServerPlayer p,String name,double side,double south,double height){
        // FoundryProof.view uses the road proof's origin (0,-41,0) as the camera base.
        p.getAbilities().flying=true;
        p.onUpdateAbilities();
        double x=center.getX()+2, y=center.getY()+41+2.3, z=center.getZ()-2;
        f.view(p,"native-mill-"+name,x+side,y+height,z+south,x,y,z,6);
    }
    private int stock(IItemHandler inv){
        int total=0;
        for(int i=0;i<inv.getSlots();i++){
            ItemStack stack=inv.getStackInSlot(i);
            if(bill.containsKey(stack.getItem()))total+=stack.getCount();
        }
        return total;
    }
    private NativeBuildPlot site(ServerPlayer p,IColony colony){
        var w=p.serverLevel();
        String reason="no clear ground";
        // NativeMill's first layer is center.y+1. Use the grass itself as floor, west of
        // the forestry survey (x=-14..-7). Keep the rig and its tape clear of both huts.
        for(int x:new int[]{-20,-19,-22,-24,-26})for(int z:new int[]{0,-3,-6,-9}){
            var b=new BlockPos(x,-42,z);
            if(!w.hasChunksAt(b.offset(-1,0,-4),b.offset(6,6,5))||!w.isPositionEntityTicking(b))continue;
            var plan=NativeMill.plan(b);
            if(plan.size()!=8||plan.keySet().stream().anyMatch(pos->!w.isEmptyBlock(pos)))continue;
            boolean clear=true;
            for(int dx=0;dx<=4;dx++)for(int dz=-3;dz<=1;dz++){
                var tile=b.offset(dx,0,dz);
                if(!w.getBlockState(tile).is(Blocks.GRASS_BLOCK)||!w.isEmptyBlock(tile.above()))clear=false;
            }
            if(!clear)continue;
            try{
                var plot=NativeBuildPlot.mill(p,colony,b);
                if(!plot.blocks().equals(plan))continue;
                center=b;
                parts=plan;
                return plot;
            }catch(IllegalArgumentException ex){reason=ex.getMessage();}
        }
        throw new IllegalStateException("NativeMillProof no valid equipment plot: "+reason);
    }

    private void submit(ServerPlayer p,IColony colony,BuildingBuilder builder,ICitizenData person,IItemHandler store){
        var w=p.serverLevel();
        var site=site(p,colony);
        for(var state:parts.values()){
            Item item=state.getBlock().asItem();
            check(item!=Items.AIR,"no survival item for "+state);
            bill.merge(item,1,Integer::sum);
        }
        check(stock(store)==0&&stock(person.getInventory())==0,"unexpected spare parts before fixture");
        for(var item:bill.entrySet()){
            var rest=new ItemStack(item.getKey(),item.getValue());
            for(int i=0;i<store.getSlots()&&!rest.isEmpty();i++)rest=store.insertItem(i,rest,false);
            check(rest.isEmpty(),"builder inventory full: "+rest);
        }
        check(stock(store)==8,"wrong starting stock");
        log("FIXTURE equipmentOnly=true D03Shell=false districtUI=false floor=grass center="+center+" hut="+bill);
        // The public district action requires a completed D03. Bypass only that prerequisite
        // in this isolated proof, never grant a claim or invoke builder placement manually.
        NativeBuildPack.Drawing drawing;
        try{drawing=NativeBuildPack.publish(w,colony.getID(),NativeMill.ID,site);}
        catch(IOException ex){throw new IllegalStateException("NativeMillProof blueprint",ex);}
        order=WorkOrderDecoration.create(WorkOrderType.BUILD,NativeBuildPack.PACK,drawing.path(),
            NativeMill.TITLE,drawing.anchor(),RotationMirror.NONE,0);
        order.setColony(colony);
        order.setBlueprint(drawing.blueprint(),w);
        check(order.canBuild(builder),"builder not eligible");
        colony.getWorkManager().addWorkOrder(order,false);
        check(NativeBuild.pending(colony,order.getID(),drawing.path()),"native order rejected");
        check(parts.keySet().stream().allMatch(w::isEmptyBlock),"placement occurred at submission");
        log("SUBMIT id="+order.getID()+" anchor="+drawing.anchor()+" path="+drawing.path());
    }

    private String diagnostic(ServerLevel w,BuildingBuilder b,ICitizenData citizen,IItemHandler store){
        var requests=new java.util.ArrayList<>(b.getOpenRequests(-1));
        requests.addAll(b.getOpenRequests(citizen.getId()));
        String missing=parts.entrySet().stream().filter(e->!NativeBuildPlot.matches(w.getBlockState(e.getKey()),e.getValue()))
            .limit(2).map(e->e.getKey().toShortString()+" "+w.getBlockState(e.getKey())+" -> "+e.getValue()).toList().toString();
        var stone=w.getBlockEntity(NativeMill.stone(center));
        return "phase="+phase+" id="+order.getID()+" claimant="+order.getClaimedBy()+" stage="+order.getStage()
            +" worker="+citizen.getEntity().orElseThrow().blockPosition().toShortString()+" status="+citizen.getJobStatus()
            +" hutParts="+stock(store)+" carried="+stock(citizen.getInventory())+" placed="+peak+"/8"
            +" requests="+requests.stream().limit(5).map(r->r.getState()+" "+r.getShortDisplayString().getString()).toList()
            +" missing="+missing+" turns="+turns+" rpm="+peakSpeed
            +(stone instanceof MillstoneBlockEntity mill?" timer="+mill.timer+" input="+mill.inputInv.getStackInSlot(0):"");
    }

    private void observe(FoundryProof f,ServerPlayer p,long now,IColony colony,BuildingBuilder b,ICitizenData person,IItemHandler store){
        var w=p.serverLevel();
        var active=colony.getWorkManager().getWorkOrder(order.getID());
        check(active==null||NativeBuild.pending(colony,order.getID(),order.getStructurePath()),"order ID reused");
        boolean assigned=active!=null&&b.getPosition().equals(active.getClaimedBy())
            &&b.hasWorkOrder()&&b.getWorkOrder().getID()==order.getID();
        if(assigned&&!claimed){
            claimed=true;
            changed=now;
            log("CLAIM citizen="+person.getId()+" hut="+b.getPosition()+" order="+order.getID());
        }
        int carried=stock(person.getInventory());
        if(assigned&&carried>pickup){
            pickup=carried;
            changed=now;
            log("PICKUP hut="+stock(store)+" worker="+carried+" t="+(now-start));
        }
        int built=0;
        boolean nearby=false;
        var worker=person.getEntity().orElseThrow();
        for(var entry:parts.entrySet()){
            var pos=entry.getKey();
            if(!NativeBuildPlot.matches(w.getBlockState(pos),entry.getValue()))continue;
            built++;
            if(worker.distanceToSqr(pos.getCenter())<=12*12)nearby=true;
        }
        if(built>peak){
            if(firstPlaced<0)firstPlaced=now;
            lastPlaced=changed=now;
            if(nearby&&assigned)nearTicks++;
            peak=built;
            log("PLACEMENT t="+(now-start)+" count="+built+"/8 assigned="+assigned+" near="+nearby+" pos="+worker.blockPosition());
            if(nearTicks>=2&&assigned&&nearby&&!buildingPhoto&&built<8){
                buildingPhoto=true;
                photo(f,p,"building",4,6,.5);
                return;
            }
        }
        if(active!=null)return;
        check(claimed&&pickup>0&&nearTicks>=2&&lastPlaced>firstPlaced&&built==8&&stock(store)==0&&carried==0,
            "missing staged placement, withdrawal or consumption evidence: "+diagnostic(w,b,person,store));
        check(NativeBuild.finished(w,colony,order.getID(),order.getStructurePath(),parts),"site verification failed");
        checkRig(w);
        log("BUILT witnessedTicks="+nearTicks+" pickupPeak="+pickup+" materialsConsumed=8 actual="+
            parts.keySet().stream().map(pos->w.getBlockState(pos).toString()).toList());
        phase=Phase.FEED;
        changed=now;
        photo(f,p,"installed",-3,6,.65);
    }

    private void checkRig(ServerLevel w){
        String problem=NativeMill.problem(w,center);
        check(problem==null,"equipment: "+problem);
        for(var at:new BlockPos[]{NativeMill.stone(center).above(),NativeMill.stone(center).below()})
            check(w.getBlockState(at).getValue(HopperBlock.ENABLED),"hopper locked at "+at);
        check(w.getBlockEntity(NativeMill.crank(center)) instanceof HandCrankBlockEntity,"missing crank");
    }
    private BarrelBlockEntity barrel(ServerLevel w,BlockPos at){
        check(w.getBlockEntity(at) instanceof BarrelBlockEntity,"missing barrel "+at);
        return (BarrelBlockEntity)w.getBlockEntity(at);
    }
    private void stand(ServerPlayer p){
        p.getAbilities().flying=false;
        p.onUpdateAbilities();
        p.setShiftKeyDown(false);
        p.fallDistance=0;
        p.connection.teleport(center.getX()+3.5,center.getY()+1,center.getZ()+.5,180,-21);
        p.setOnGround(true);
    }
    private void use(ServerPlayer p,BlockPos at){
        check(p.getMainHandItem().isEmpty()&&!p.isShiftKeyDown(),"expected empty hand");
        var hit=new BlockHitResult(at.getCenter().add(0,0,.49),Direction.SOUTH,at,false);
        check(p.getEyePosition().distanceToSqr(hit.getLocation())<4.5*4.5,"interaction out of range");
        var result=p.gameMode.useItemOn(p,p.serverLevel(),p.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
        check(result.consumesAction(),"player interaction failed "+at+" "+result);
    }
    private void feed(ServerPlayer p){
        var w=p.serverLevel();
        checkRig(w);
        var stone=NativeMill.stone(center);
        var mill=(MillstoneBlockEntity)w.getBlockEntity(stone);
        var input=barrel(w,NativeMill.input(center));
        var output=barrel(w,NativeMill.output(center));
        check(input.isEmpty()&&output.isEmpty()&&mill.inputInv.getStackInSlot(0).isEmpty()
            &&mill.outputInv.getStackInSlot(0).isEmpty()&&mill.getSpeed()==0,"expected an empty stopped mill");
        for(var at:new BlockPos[]{stone.above(),stone.below()})
            check(w.getBlockEntity(at) instanceof HopperBlockEntity hopper&&hopper.isEmpty(),"hopper not empty");
        stand(p);
        var inv=p.getInventory();
        oldSlot=inv.selected;
        for(int i=0;i<9;i++)if(inv.getItem(i).isEmpty()){inv.selected=i;break;}
        check(p.containerMenu==p.inventoryMenu&&p.getMainHandItem().isEmpty(),"player must have an empty hand and no menu");
        int source=-1;
        for(int i=9;i<36;i++)if(inv.getItem(i).isEmpty()){source=i;break;}
        check(source>=0,"no room for single proof cobble");
        inv.setItem(source,new ItemStack(Items.COBBLESTONE));
        use(p,NativeMill.input(center));
        try{
            check(p.containerMenu instanceof ChestMenu chest&&chest.getContainer()==input,"upper barrel did not open");
            var menu=p.containerMenu;
            for(var slot:menu.slots)if(slot.container==inv&&slot.getContainerSlot()==source){
                menu.clicked(slot.index,0,ClickType.QUICK_MOVE,p);
                break;
            }
            check(inv.getItem(source).isEmpty()&&input.countItem(Items.COBBLESTONE)==1,"actual player deposit failed");
        }finally{
            p.closeContainer();
        }
        log("FEED input="+input.getBlockPos()+" playerQuickMove=1xcobblestone initialRPM=0");
    }
    private void turn(FoundryProof f,ServerPlayer p,long now){
        var w=p.serverLevel();
        checkRig(w);
        var mill=(MillstoneBlockEntity)w.getBlockEntity(NativeMill.stone(center));
        var input=barrel(w,NativeMill.input(center));
        var output=barrel(w,NativeMill.output(center));
        if(!sawInput&&mill.inputInv.getStackInSlot(0).is(Items.COBBLESTONE)){
            sawInput=true;
            log("INTAKE upperHopper=true stoneInput="+mill.inputInv.getStackInSlot(0));
        }
        if(output.countItem(Items.GRAVEL)>0){
            check(turns>1&&peakSpeed>0&&sawInput&&maxTimer>0,"output without observed Create processing");
            check(output.countItem(Items.GRAVEL)==1&&input.isEmpty()&&mill.inputInv.getStackInSlot(0).isEmpty(),
                "one cobble must produce exactly one gravel");
            log("OUTPUT barrel="+output.getBlockPos()+" gravel=1 turns="+turns+" peakRPM="+peakSpeed+" maxTimer="+maxTimer);
            p.getInventory().selected=oldSlot;
            phase=Phase.CHECK;
            changed=now;
            photo(f,p,"output",2.7,5,-.1);
            return;
        }
        if(turns==0||now-lastTurn>=4){
            use(p,NativeMill.crank(center));
            turns++;
            lastTurn=now;
        }
        peakSpeed=Math.max(peakSpeed,Math.abs(mill.getSpeed()));
        maxTimer=Math.max(maxTimer,mill.timer);
        if(!turnPhoto&&sawInput&&peakSpeed>0&&mill.timer>0){
            turnPhoto=true;
            log("TURN speed="+mill.getSpeed()+" timer="+mill.timer);
            // Keep the camera in reach so subsequent right clicks hit the same crank.
            photo(f,p,"turn",1,2,-1.3);
        }
    }

    boolean run(FoundryProof f,ServerPlayer p,long now,IColony colony,BuildingBuilder builder,ICitizenData person,IItemHandler store){
        String proof=BuildProof.isolated(p);
        if(last==now)return false;
        last=now;
        var w=p.serverLevel();
        check(p.isCreative()&&colony!=null&&colony.getWorld()==w&&colony.getPermissions().getOwner().equals(p.getUUID())
            &&IColonyManager.getInstance().getIColonyByOwner(w,p)==colony&&builder.getColony()==colony
            &&person.getJob() instanceof JobBuilder job&&job.getWorkBuilding()==builder
            &&job.getWorkModule().hasAssignedCitizen(person)&&person.getEntity().filter(e->e.isAlive()).isPresent(),
            "road proof builder or colony lost");
        if(w.getDayTime()%24000>11000)w.setDayTime(1600);
        if(phase==Phase.SETUP){
            if(world==null){
                world=proof;
                start=changed=report=now;
                nanos=System.nanoTime();
            }
            check(world.equals(proof),"proof world changed");
            check(now-start<600,"builder did not release the earlier road");
            if(builder.hasWorkOrder()||!colony.isActive())return false;
            submit(p,colony,builder,person,store);
            phase=Phase.BUILD;
            changed=now;
            return false;
        }
        check(world.equals(proof),"proof world changed");
        if(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()-nanos)>480||now-changed>1800){
            var info=diagnostic(w,builder,person,store);
            log("STALL "+info);
            throw new IllegalStateException("NativeMillProof timeout "+info);
        }
        if(now-report>=200){
            report=now;
            log("PROGRESS t="+(now-start)+" "+diagnostic(w,builder,person,store));
        }
        switch(phase){
            case BUILD -> observe(f,p,now,colony,builder,person,store);
            case FEED -> { feed(p);phase=Phase.TURN;changed=now; }
            case TURN -> turn(f,p,now);
            case CHECK -> {
                checkRig(w);
                var output=barrel(w,NativeMill.output(center));
                check(output.countItem(Items.GRAVEL)==1,"gravel missing after final picture");
                log("PASS equipmentOnly=true districtUI=false shell=false order="+order.getID()+" citizen="+person.getId()
                    +" parts=8 pickupPeak="+pickup+" witnessTicks="+nearTicks+" rpm="+peakSpeed+" cobble=1 gravel=1 t="+(now-start));
                return true;
            }
            default -> throw new IllegalStateException("unexpected phase "+phase);
        }
        return false;
    }
}
