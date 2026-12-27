package dev.realm.frontier.city;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity;
import com.simibubi.create.content.kinetics.crank.HandCrankBlockEntity;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.MotorEntity;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static dev.realm.frontier.city.CivicRules.cell;
import static dev.realm.frontier.city.PlantMachines.*;

/** Private ocean proof. Only terrain and supplies are fixtures. Charter crews
 * build both generations. Explicit HOLD keeps the two witnessed batches separate. */
final class LowWorksProof {
    private static final BlockPos O = TideProof.O;
    private static final int GRIND = cell(-1,-1), POWER = cell(1,-1);
    private enum Step {
        LOAD, COAST, FOUND, BUILD, OVERVIEW, CREW, WIRE, CHARGE, SPIN, ROOF, MOTOR,
        PICKUP, DELIVER, SETTLE, GRINDING, COLLECT, RETURN, UPGRADE, DONE
    }
    private Step step = Step.LOAD;
    private TownBook.Town town;
    private int tier = 1, row = -53, used, made, conveyed, returned, chainBefore, turns, priorBuilds;
    private long start, entered, report, mark;
    private boolean campPhoto, millPhoto, observed;
    private int batch() { return tier == 1 ? 2 : 4; }
    private long seconds() { return (System.nanoTime()-start)/1_000_000_000L; }
    private void log(String s) {
        FoundryProof.log("LOW t="+seconds()+"s L"+tier+" "+step+" "+s);
    }
    private void require(boolean condition,String why) {
        if (!condition) throw new AssertionError("LOW L"+tier+" "+step+" "+why);
    }
    private void next(Step s,long now) {
        step=s; entered=System.nanoTime(); mark=now; report=now+160;
        log("begin tick="+now);
    }
    private void rate(ServerPlayer p,int speed) {
        p.server.tickRateManager().setTickRate(speed);
    }
    private BarrelBlockEntity box(ServerLevel w,BlockPos pos) {
        var b=PlantLogistics.barrel(w,town,pos);
        require(b!=null,"missing barrel "+pos);
        return b;
    }
    private BarrelBlockEntity depot(ServerLevel w) {
        var b=Works.depot(w,town);
        require(b!=null,"town depot unloaded");
        return b;
    }
    private void progress(ServerLevel w) {
        if (town==null) { log("island row="+row); return; }
        var a=town.charter;
        StringBuilder text=new StringBuilder("land="+Works.level(town)+" limit="+a.limit+" residents="+town.living());
        for(var s:a.sites.values()) {
            text.append(" ").append(s.id).append('#').append(s.key).append('=').append(s.stage).append('/').append(s.status);
            if(s.crew!=null && w.getEntity(s.crew)!=null)text.append('@').append(w.getEntity(s.crew).blockPosition().toShortString());
        }
        log(text+" note="+a.note);
        var plot=town.plots.get(GRIND);
        if(plot==null||!plot.built)return;
        var in=w.getBlockEntity(input(town,GRIND));
        var out=w.getBlockEntity(output(town,GRIND));
        if(in instanceof BarrelBlockEntity b && out instanceof BarrelBlockEntity c)
            log("shaft="+rpm(w,town,GRIND)+" mill="+speed(w,mill(town,GRIND))+" links="+FrogLine.links(w,town)
                +" cobble="+Works.stock(b,Items.COBBLESTONE)+" taken="+taken(b)+" made="+count(b)
                +" conveyed="+MillShop.conveyed(b)+" gravel="+Works.stock(c,Items.GRAVEL)+" "+state(b));
        var station=town.plots.get(POWER);
        if(station!=null && station.built)
            log("stationRPM="+rpm(w,town,POWER)+" chainStock="+Works.stock(depot(w),Items.CHAIN)
                +" beltRPM="+speed(w,at(town,GRIND,1,1,-1))+" dispatch="+PlantLogistics.status(town,GRIND));
    }

    // Small, irregular island over the untouched proof ocean. No paving or
    // buildings here. The easternmost workshop wing ends at x=42.
    private void land(ServerLevel w,int k) {
        for(int i=-54;i<=62;i++) {
            double rim=Math.hypot(Math.max(0,Math.abs(i-4)-41),Math.max(0,Math.abs(k)-34));
            if(rim>11+2*Math.sin(.21*k)+2*Math.cos(.19*i))continue;
            BlockPos b=O.offset(i,0,k);
            for(int y=4;y>1;y--)w.setBlock(b.below(y),Blocks.DIRT.defaultBlockState(),18);
            w.setBlock(b.below(),(rim>9?Blocks.COARSE_DIRT:Blocks.GRASS_BLOCK).defaultBlockState(),18);
        }
    }
    private void paint(ServerPlayer p,int key,String id) {
        String error=Charter.paint(p,town,key,id);
        require(error==null,"paint "+id+" #"+key+" "+error);
        var s=town.charter.at(key);
        require(s!=null && id.equals(s.id) && s.stage==0,"not a fresh order "+id);
    }
    private void found(ServerPlayer p) {
        var w=p.serverLevel();
        require(p.isCreative() && TownBook.get(p.server).towns.isEmpty(),"expected fresh private creative save");
        p.addItem(new ItemStack(Items.BARREL));
        City.found(p,O,null);
        var towns=TownBook.get(p.server).towns;
        require(towns.size()==1,"City.found did not register the town");
        town=towns.values().iterator().next();
        require(town.centre.equals(O) && town.owner.equals(p.getUUID()) && town.stride==17,"wrong depot");
        town.charter.limit=1;
        paint(p,cell(-1,0),"WAY");
        paint(p,cell(1,0),"WAY");
        paint(p,cell(1,1),"HOUSE");
        paint(p,cell(-1,1),"FOOD");
        paint(p,GRIND,"D03");
        String error=Charter.open(p,town,true);
        require(error==null && town.charter.running && town.charter.creative && Works.campReady(w,town),"open "+error);
        require(town.plots.isEmpty(),"premature buildings");
        log("CITY depot="+O+" bed="+Works.campHead(town)+" orders="+town.charter.sites.size()+" creative supplies");
    }
    private boolean built(ServerLevel w) {
        for(var s:town.charter.sites.values()) {
            if(s.stage<Math.min(tier,s.goal()))return false;
            var plot=town.plots.get(s.key);
            if(plot==null || !plot.built || plot.pending() || plot.stage!=s.stage)return false;
        }
        if(town.living()==0 || Works.level(town)<2 || !ready(w,town,GRIND))return false;
        require(town.plots.get(GRIND).plant==Plant.MILL && town.plots.get(GRIND).stage==tier,"wrong mill");
        require(w.getBlockEntity(mill(town,GRIND)) instanceof MillstoneBlockEntity,"missing Create millstone");
        require(w.getBlockEntity(drive(town,GRIND)) instanceof HandCrankBlockEntity,"missing Create crank");
        int builds=town.people.values().stream().mapToInt(person->person.experience.getOrDefault(CivicRules.Job.BUILD,0)).sum();
        require(builds>priorBuilds,"no new resident construction experience");
        if(tier==1)require(!town.plots.containsKey(POWER) && FrogLine.links(w,town)==0,"premature power");
        else {
            if(!ready(w,town,POWER))return false;
            require(town.plots.get(POWER).plant==Plant.POWER && town.plots.get(POWER).stage==2,"wrong station");
            for(int i:new int[]{GRIND,POWER})
                require(town.claim(PlantBuilding.wing(i,0))==i && FrogLine.port(w,town,i)==null,"wing/port "+i);
        }
        var policy=new PlantLogistics.Policy();
        policy.target=PlantLogistics.HOLD;
        policy.store(box(w,output(town,GRIND)));
        for(var line:town.events)if(line.contains(" 建成 "))log("TOWN "+line);
        log("BUILD PASS residentBuildXP="+priorBuilds+"->"+builds+" sites="+town.charter.sites.size()+" townLevel="+Works.level(town)
            +" D03="+town.spot(GRIND)+" stage="+tier+" mode=HOLD");
        priorBuilds=builds;
        return true;
    }

    private float speed(ServerLevel w,BlockPos pos) {
        return w.getBlockEntity(pos) instanceof KineticBlockEntity k ? k.getSpeed() : 0;
    }
    private boolean spinning(ServerLevel w) {
        if(FrogLine.links(w,town)!=3 || rpm(w,town,POWER)==0 || rpm(w,town,GRIND)==0)return false;
        if(!(w.getBlockEntity(drive(town,POWER)) instanceof MotorEntity motor) || !motor.runningStation())return false;
        for(int i:new int[]{GRIND,POWER})for(int dx:new int[]{0,17}) {
            if(!(w.getBlockEntity(at(town,i,dx,12,0)) instanceof ChainConveyorBlockEntity c)
                    || c.connections.isEmpty() || c.getSpeed()==0)return false;
        }
        return speed(w,mill(town,GRIND))!=0 && speed(w,at(town,POWER,0,2,-2))!=0
            && w.getBlockEntity(at(town,GRIND,1,1,-1)) instanceof BeltBlockEntity belt && belt.getSpeed()!=0;
    }
    private void powerReport(ServerLevel w) {
        StringBuilder s=new StringBuilder("POWER PASS motor="+rpm(w,town,POWER)+" cog="+speed(w,at(town,POWER,0,2,-2)));
        for(int i:new int[]{POWER,GRIND})for(int dx:new int[]{0,17})
            s.append(" chain[").append(i).append('+').append(dx).append("]=").append(speed(w,at(town,i,dx,12,0)));
        log(s+" mill="+speed(w,mill(town,GRIND))+" belt="+speed(w,at(town,GRIND,1,1,-1))+" links="+FrogLine.links(w,town));
    }
    private void charge(ServerLevel w) {
        int paid=chainBefore-Works.stock(depot(w),Items.CHAIN);
        require(paid>0 && rpm(w,town,GRIND)==0 && rpm(w,town,POWER)==0,"unpaid links or residual torque");
        var crystal=new ItemStack(Frontier.CRYSTAL.get());
        CustomData.update(DataComponents.CUSTOM_DATA,crystal,d->d.putInt("rpm",32));
        require(w.getBlockEntity(drive(town,POWER)) instanceof MotorEntity m
            && m.turbine(town.owner,crystal,ratio(2)) && crystal.isEmpty() && m.runningStation(),"D14 socket rejected crystal");
        log("CHAIN PASS paid="+paid+" links="+FrogLine.links(w,town)+" crystal=32 ratio="+ratio(2)+" prechargeRPM=0");
    }

    // Simulate a player carrying ordinary stacks via their actual inventory.
    // The proof moves the camera/player between stops, never a resident or a machine.
    private void near(ServerPlayer p,BlockPos pos) {
        p.getAbilities().flying=true;p.onUpdateAbilities();p.fallDistance=0;
        p.connection.teleport(pos.getX()+.5,pos.getY()+.05,pos.getZ()+.5,180,12);
    }
    private void carry(ServerPlayer p,BarrelBlockEntity b,Item item,boolean take) {
        require(p.distanceToSqr(b.getBlockPos().getCenter())<=16,"player too far from "+b.getBlockPos());
        Container from=take?b:p.getInventory(), to=take?p.getInventory():b;
        int a=Works.stock(from,item),c=Works.stock(to,item);
        int left=batch();
        for(int i=0;i<from.getContainerSize() && left>0;i++) {
            var stack=from.getItem(i);
            if(stack.is(item) && PlantLogistics.plain(stack))
                left-=PlantLogistics.move(from,i,to,stack,left,Integer.MAX_VALUE,false);
        }
        require(left==0 && Works.stock(from,item)==a-batch() && Works.stock(to,item)==c+batch(),"manual transfer "+item);
        log("CARRY "+(take?"take":"put")+" "+item+" x"+batch()+" barrel="+b.getBlockPos().toShortString()
            +" source="+a+"->"+(a-batch())+" target="+c+"->"+(c+batch()));
    }
    private void frame(FoundryProof f,ServerPlayer p,String name,BlockPos o,
                       double dx,double dy,double dz,double tx,double ty,double tz,int delay) {
        BlockPos b=o.subtract(O);
        f.view(p,"low-"+tier+"-"+name,b.getX()+dx,b.getY()+dy,b.getZ()+dz,
            b.getX()+tx,b.getY()+ty,b.getZ()+tz,delay);
    }
    private boolean crew(FoundryProof f,ServerPlayer p) {
        var w=p.serverLevel();
        for(var person:town.people.values()) {
            var v=Residents.present(w,town,person);
            if(v==null || v.isSleeping())continue;
            for(int i=0;i<12;i++) {
                double yaw=i*Math.PI/6;
                Vec3 eye=v.getEyePosition().add(4.4*Math.sin(yaw),.4,4.4*Math.cos(yaw));
                if(!w.getBlockState(BlockPos.containing(eye)).isAir()
                    || !w.getBlockState(BlockPos.containing(eye.add(0,-1,0))).isAir())continue;
                if(w.clip(new ClipContext(eye,v.getEyePosition(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p))
                    .getType()!=HitResult.Type.MISS)continue;
                log("RESIDENT "+person.name+" job="+person.job+" at="+v.blockPosition().toShortString());
                frame(f,p,"crew",O,eye.x-.5,eye.y-1.62-O.getY(),eye.z-.5,
                    v.getX()-.5,v.getY()+1.05-O.getY(),v.getZ()-.5,8);
                return true;
            }
        }
        return false;
    }

    boolean run(FoundryProof f,ServerPlayer p,long now) {
        if(start==0) { start=System.nanoTime();entered=start; }
        try {
            require(seconds()<600,"600s wall clock deadline");
            int budget=switch(step) {
                case BUILD -> 185;
                case GRINDING -> 100;
                case LOAD,COAST -> 65;
                default -> 40;
            };
            require(System.nanoTime()-entered < budget*1_000_000_000L,"phase deadline "+budget+"s");
            if(town!=null) {
                require(town.charter.limit==tier,"limit changed");
                for(var plot:town.plots.values())require(plot.stage<=tier,"unexpected stage "+plot.stage);
                if(now>=report){progress(p.serverLevel());report=now+200;}
            }
            return advance(f,p,now);
        } catch(RuntimeException | AssertionError error) {
            rate(p,20);
            log("FAIL "+error);
            try { progress(p.serverLevel()); } catch(RuntimeException | AssertionError extra) { error.addSuppressed(extra); }
            throw error;
        }
    }
    private boolean advance(FoundryProof f,ServerPlayer p,long now) {
        var w=p.serverLevel();
        long dt=now-mark;
        switch(step) {
            case LOAD -> {
                require(p.isCreative() && TownBook.get(p.server).towns.isEmpty(),"requires separate creative proof world");
                TideProof.enter(p,0,28,0);w.setDayTime(2400);
                next(Step.COAST,now);
            }
            case COAST -> {
                if(dt<45 || !w.hasChunksAt(O.offset(-54,-4,-53),O.offset(62,2,53)))return false;
                if(row==-53)for(int i:new int[]{-40,0,40})for(int k:new int[]{-36,0,36})
                    require(w.isEmptyBlock(O.offset(i,0,k)) && w.getBlockState(O.offset(i,-1,k)).is(Blocks.WATER),"expected empty ocean");
                for(int i=0;i<6 && row<=53;i++)land(w,row++);
                if(row>53){w.setDefaultSpawnPos(O.south(3),180);TideProof.enter(p,0,0,2);next(Step.FOUND,now);}
            }
            case FOUND -> {
                if(dt<16)return false;
                found(p);
                TideProof.enter(p,0,17,8);rate(p,45);next(Step.BUILD,now);
            }
            case BUILD -> {
                if(w.getDayTime()%24000>10500)w.setDayTime(2400);
                if(!campPhoto && town.living()>0) {
                    campPhoto=true;
                    frame(f,p,"camp",O,9,5,9,0,1,0,14);
                    return false;
                }
                if(!built(w))return false;
                rate(p,20);progress(w);next(Step.OVERVIEW,now);
            }
            case OVERVIEW -> {
                if(tier==1)frame(f,p,"village",O,28,40,40,-5,1,0,46);
                else frame(f,p,"village",O,45,48,46,4,2,-4,48);
                next(Step.CREW,now);
            }
            case CREW -> {
                if(!crew(f,p))return false;
                next(tier==1?Step.PICKUP:Step.WIRE,now);
            }
            case WIRE -> {
                require(FrogLine.links(w,town)==0 && Works.stock(depot(w),Items.CHAIN)==0,"unexpected existing chains");
                require(Charter.topUp(depot(w),Map.of(Items.CHAIN,64)),"chain supply");
                chainBefore=Works.stock(depot(w),Items.CHAIN);
                log("WAIT native automatic links chains="+chainBefore);
                next(Step.CHARGE,now);
            }
            case CHARGE -> {
                if(FrogLine.links(w,town)!=3)return false;
                charge(w);next(Step.SPIN,now);
            }
            case SPIN -> {
                if(!spinning(w))return false;
                powerReport(w);next(Step.ROOF,now);
            }
            case ROOF -> {
                frame(f,p,"chain",town.spot(GRIND),-7,17,12,14,12,0,30);
                next(Step.MOTOR,now);
            }
            case MOTOR -> {
                frame(f,p,"motor",town.spot(POWER),4.1,1.08,2.6,.4,2.3,-.8,21);
                next(Step.PICKUP,now);
            }
            case PICKUP -> {
                near(p,O.south(2));
                var b=depot(w);
                require(Works.stock(b,Items.GRAVEL)==returned && Works.stock(b,Items.COBBLESTONE)==0,"dirty batch baseline");
                require(Works.tradeBundle(b,Map.of(),List.of(new ItemStack(Items.COBBLESTONE,batch()))),"raw materials");
                carry(p,b,Items.COBBLESTONE,true);
                next(Step.DELIVER,now);
            }
            case DELIVER -> {
                var b=box(w,input(town,GRIND));
                near(p,b.getBlockPos().north(2));
                require(Works.stock(b,Items.COBBLESTONE)==0 && box(w,output(town,GRIND)).isEmpty(),"mill not empty");
                used=taken(b);made=count(b);conveyed=MillShop.conveyed(b);
                turns=0;millPhoto=false;observed=false;
                carry(p,b,Items.COBBLESTONE,false);
                near(p,at(town,GRIND,3,1,1));
                next(Step.SETTLE,now);
            }
            case SETTLE -> {
                if(dt<12)return false;
                if(tier==1) {
                    require(rpm(w,town,GRIND)==0 && speed(w,mill(town,GRIND))==0
                        && taken(box(w,input(town,GRIND)))==used,"mill ran before crank");
                    log("REST PASS stationary before hand drive");
                } else require(spinning(w),"lost chain drive");
                next(Step.GRINDING,now);
            }
            case GRINDING -> {
                var b=box(w,input(town,GRIND));
                if(tier==1) {
                    var pos=drive(town,GRIND);
                    require(p.distanceToSqr(pos.getCenter())<=25,"hand crank out of reach");
                    ((HandCrankBlockEntity)w.getBlockEntity(pos)).turn(false);turns++;
                } else require(spinning(w) && turns==0,"second mill lost D14 power");
                float millSpeed=speed(w,mill(town,GRIND));
                int shaft=rpm(w,town,GRIND);
                if(shaft>0 && millSpeed!=0 && taken(b)>used && !observed) {
                    observed=true;
                    log("ROTATION drive="+(tier==1?"hand":"D14")+" shaftRPM="+shaft+" millRPM="+millSpeed+" taken="+(taken(b)-used));
                }
                if(observed && !millPhoto) {
                    millPhoto=true;
                    frame(f,p,"mill",town.spot(GRIND),3.45,1.08,1.95,.55,2.08,-1.05,13);
                    return false;
                }
                int delivered=Works.stock(box(w,output(town,GRIND)),Items.GRAVEL);
                if(delivered<batch())return false;
                require(observed && millPhoto && delivered==batch() && Works.stock(b,Items.COBBLESTONE)==0
                    && taken(b)-used==batch() && count(b)-made==batch()
                    && MillShop.conveyed(b)-conveyed==(tier==1?0:batch()),"batch mismatch");
                log("MILL PASS turns="+turns+" cobble="+(taken(b)-used)+" gravel="+delivered+" belt="+(MillShop.conveyed(b)-conveyed));
                next(Step.COLLECT,now);
            }
            case COLLECT -> {
                if(tier==1 && (rpm(w,town,GRIND)!=0 || speed(w,mill(town,GRIND))!=0))return false;
                if(tier==1)log("STOP PASS crank released rpm=0");
                else { require(spinning(w),"lost power before pickup");powerReport(w); }
                var out=box(w,output(town,GRIND));
                near(p,out.getBlockPos().north(2));
                carry(p,out,Items.GRAVEL,true);
                next(Step.RETURN,now);
            }
            case RETURN -> {
                near(p,O.south(2));
                carry(p,depot(w),Items.GRAVEL,false);
                returned+=batch();
                require(Works.stock(depot(w),Items.GRAVEL)==returned && box(w,output(town,GRIND)).isEmpty(),"unbalanced return");
                log("RETURN PASS depotGravel="+returned+" manual inventory transfer");
                next(tier==1?Step.UPGRADE:Step.DONE,now);
            }
            case UPGRADE -> {
                require(Works.level(town)>=2 && town.charter.at(GRIND).stage==1,"upgrade prerequisites");
                town.charter.limit=tier=2;
                paint(p,POWER,"D14");
                TideProof.enter(p,0,17,8);rate(p,45);next(Step.BUILD,now);
            }
            case DONE -> {
                require(returned==6 && spinning(w) && turns==0 && town.charter.at(GRIND).stage==2,"final checks");
                progress(w);rate(p,20);
                log("ACCEPT D03=1->2 D14=2 hand=2 central=4 gravel=6 links=3 logistics=manual noTier3=true");
                return true;
            }
        }
        return false;
    }
}
