package dev.realm.frontier.city;
import static dev.realm.frontier.city.PlantMachines.*;
import static dev.realm.frontier.city.FoundryProof.log;
import static dev.realm.frontier.city.TownBook.*;
import static dev.realm.frontier.city.CivicRules.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import dev.realm.frontier.*;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import java.util.*;

public final class WorksTest {
    private int original;
    public boolean visitTick(ServerPlayer p){
        var w=p.serverLevel();var book=TownBook.get(p.server);
        if(t==null){
            t=book.towns.values().iterator().next();
            check(book.towns.size()==1&&t.claim(7)==SITE&&t.plots.get(SITE).plant==Plant.IRONWORKS,"reloaded lots");
            check(t.owner.equals(p.getUUID()),"owner");
            check(PlantBuilding.working(w,t,SITE)&&IronWorks.commissioned(w,t,SITE),"reloaded factory");
            inspect(w);check(driveReport(w),"reloaded power");check(sheets(w)>0,"missing product");
            mark=w.getGameTime();original=stock(w,6,5,4,Items.COBBLESTONE);
            goods(w,0);return false;
        }
        long elapsed=w.getGameTime()-mark;
        if(elapsed<40)return false;
        check(elapsed<1450,"no feed on reload");
        if(stock(w,6,5,4,Items.COBBLESTONE)>=original)return false;
        goods(w,elapsed);
        log("RELOAD PASS feed "+original+" -> "+stock(w,6,5,4,Items.COBBLESTONE)+" in "+elapsed);return true;
    }
    private int phase,shots;private long mark;private Town t;private static final int SITE=6;
    private boolean powered;
    private static void check(boolean b,String why){if(!b)throw new IllegalStateException(why);}
    private static final int[][] BELTS={{6,3,4},{3,3,4},{-6,9,4},{-6,9,-3},{17,7,-3},{19,4,-3},{19,4,1},{19,1,5}};
    private static final Direction[] EXPECT={Direction.WEST,Direction.WEST,Direction.NORTH,Direction.EAST,Direction.EAST,Direction.SOUTH,Direction.SOUTH,Direction.SOUTH};
    private void fixture(ServerPlayer p,BlockPos base){
        var w=p.serverLevel();var centre=base.offset(17,0,17);
        t=new Town(UUID.randomUUID(),p.getUUID(),centre,"云川");t.stride=17;
        var plot=Works.draft(t,SITE,Zone.MILL);
        plot.stage=3;plot.plant=Plant.IRONWORKS;plot.quarterTurns=0;plot.built=true;
        t.plots.put(SITE,plot);
        var plan=IronWorks.design(t,SITE,plot,3);
        w.setBlockAndUpdate(centre,Blocks.BARREL.defaultBlockState());
        ((BarrelBlockEntity)w.getBlockEntity(centre)).getPersistentData().putUUID(Works.STAMP,t.seal);
        for(int x=-10;x<=27;x++)for(int z=-10;z<=12;z++)
            w.setBlock(base.offset(x,-1,z),Blocks.STONE.defaultBlockState(),18);
        plan.blocks().forEach((b,s)->check(w.setBlock(b,s,18),"place "+b+" "+s));
        plan.blocks().forEach((b,s)->w.updateNeighborsAt(b,s.getBlock()));
        TownBook.get(p.server).towns.put(t.seal,t);
        log("BENCH parts="+plan.blocks().size()+" stage3="+IronWorks.cost(3));
    }
    private int stock(ServerLevel w,int x,int y,int z,Item item){
        return Works.stock((BarrelBlockEntity)w.getBlockEntity(at(t,SITE,x,y,z)),item);
    }
    private int sheets(ServerLevel w){return stock(w,19,2,8,Plant.item("create:iron_sheet"));}
    private void inspect(ServerLevel w){
        var m=IronWorks.design(t,SITE,t.plots.get(SITE),3);int n=0;
        for(var e:m.blocks().entrySet()){
            var b=e.getKey();var state=w.getBlockState(b);
            if(!IronWorks.aligned(e.getValue(),state)&&n++<10)log("DIFF "+b.subtract(t.spot(SITE))+" expected "+e.getValue()+" got "+state);
        }
        log("GEOMETRY mismatches="+n+" commissioned="+IronWorks.commissioned(w,t,SITE));
    }
    private boolean driveReport(ServerLevel w){
        boolean ok=true;StringBuilder b=new StringBuilder("BELTS");
        for(int i=0;i<BELTS.length;i++){
            var a=BELTS[i];
            if(w.getBlockEntity(at(t,SITE,a[0],a[1],a[2])) instanceof BeltBlockEntity belt){
                b.append(" ").append(i).append("=").append(belt.getMovementFacing()).append("/").append(belt.getSpeed());
                ok&=belt.getSpeed()!=0&&belt.getMovementFacing()==EXPECT[i];
            }else {b.append(" NO_BELT_").append(i);ok=false;}
        }
        log(b.toString());
        String machines="RPM";
        for(int[] a:new int[][]{{9,3,5},{6,6,5},{12,6,5},{-6,11,4},{11,10,-7},{18,9,-3},{19,8,-3}}){
            var entity=w.getBlockEntity(at(t,SITE,a[0],a[1],a[2]));
            if(entity instanceof KineticBlockEntity k){
                machines+=" "+k.getBlockState().getBlock()+"="+k.getSpeed();ok&=k.getSpeed()!=0;
                if(k instanceof EncasedFanBlockEntity fan){machines+=":"+fan.getAirFlowDirection();ok&=fan.getAirFlowDirection()==Direction.SOUTH;}
            }else {machines+=" ABSENT";ok=false;}
        }
        log(machines);return ok;
    }
    private void goods(ServerLevel w,long elapsed){
        StringBuilder s=new StringBuilder("FLOW t="+elapsed);
        for(int[] a:new int[][]{{6,5,4},{6,4,4},{-6,11,4},{-6,10,4},{11,9,-3},{11,8,-3},{11,2,-2},{18,7,-3},{19,6,-3},{19,5,-3},{19,2,8}}){
            var b=at(t,SITE,a[0],a[1],a[2]);var inv=w.getCapability(Capabilities.ItemHandler.BLOCK,b,Direction.UP);
            if(inv==null)continue;
            for(int j=0;j<inv.getSlots();j++)if(!inv.getStackInSlot(j).isEmpty())s.append(" ").append(b.subtract(t.spot(SITE)).toShortString()).append("=").append(inv.getStackInSlot(j));
        }
        log(s+" stock="+sheets(w));
    }
    private void start(ServerPlayer p,int amount){
        var w=p.serverLevel();inspect(w);
        check(IronWorks.commissioned(w,t,SITE),"filter calibration");
        var crystal=new ItemStack(Frontier.CRYSTAL.get());
        CustomData.update(DataComponents.CUSTOM_DATA,crystal,d->d.putInt("rpm",32));
        check(w.getBlockEntity(drive(t,SITE)) instanceof MotorEntity m&&m.turbine(t.owner,crystal,4),"socket");
        var entry=(BarrelBlockEntity)w.getBlockEntity(input(t,SITE));
        for(int i=0;amount>0;i++,amount-=64)entry.setItem(i,new ItemStack(Items.COBBLESTONE,Math.min(64,amount)));
        entry.setChanged();log("RAW cobble="+Works.stock(entry,Items.COBBLESTONE)+" sheet="+sheets(w));
    }
    private boolean cargo(ServerLevel w,int n){
        var a=BELTS[n];
        var belt=(BeltBlockEntity)w.getBlockEntity(at(t,SITE,a[0],a[1],a[2]));
        var items=belt.getInventory().getTransportedItems();
        if(items.isEmpty())return false;
        log("BELT_CHARGE n="+n+" carrying "+items.get(0).stack);return true;
    }
    private int row=-50,angle;
    private static void rate(ServerLevel w,float n){w.getServer().tickRateManager().setTickRate(n);}
    private void brake(ServerLevel w,boolean on){
        var box=(BarrelBlockEntity)w.getBlockEntity(input(t,SITE));
        box.getPersistentData().putBoolean("FoundryBrake",on);box.setChanged();
    }
    boolean run(FoundryProof scene,ServerPlayer p,BlockPos base,String mode,long now){
        var w=p.serverLevel();long dt=now-mark;boolean filming=mode.equals("district");
        if(phase==0){
            if(mode.equals("bench")||mode.equals("section")){fixture(p,base);phase=1;mark=now;return false;}
            if(row<=50){
                for(int z=0;z<5&&row<=50;z++)ValleyProof.grade(w,row++,base.offset(17,0,17),false);
                return false;
            }
            p.teleportTo(base.getX()+13.5,base.getY()+2,base.getZ()+15.5);
            w.setDefaultSpawnPos(base.offset(9,0,14),180);
            t=IronDistrict.prepare(p,base);phase=10;return false;
        }
        if(phase==10){
            if(IronDistrict.step(p)){phase=1;mark=now;}
            return false;
        }
        if(phase==1){
            if(dt<35)return false;
            if(mode.equals("section")){
                switch(angle++){
                    case 0->scene.view(p,"rev",2,10,22,8,8,1,35);
                    case 1->scene.view(p,"rev-eye",9,0,20,8,7,1,18);
                    case 2->scene.view(p,"test-lift",3.6,4.6,10.5,1,5,4,14);
                    case 3->scene.view(p,"test-mill",-1,10,10,-4.5,10.7,4,14);
                    case 4->scene.view(p,"test-power",10,3,11.5,9,4.2,5,14);
                    case 5->scene.view(p,"test-bridge",0,11,2,1,9,-3,14);
                    case 6->scene.view(p,"test-wash",14,10,0,11,9,-3,14);
                    case 7->scene.view(p,"test-press",16.2,8,0,18.8,7.3,-3,14);
                    case 8->scene.view(p,"test-out",16,3.7,5,19,3,2,14);
                    case 9->{
                        inspect(w);
                        var drive=IronDrive.layout();var route=IronRoute.layout();
                        for(var b:IronHall.shell(3).keySet())if(b.getY()>=10&&!drive.containsKey(b)&&!route.containsKey(b))
                            w.setBlock(base.offset(b),Blocks.AIR.defaultBlockState(),18);
                        scene.view(p,"section",15,21,20,8,6,-1,35);
                    }
                    case 10->scene.view(p,"section-alt",-2,18,17,8,6,0,20);
                    case 11->scene.view(p,"section-top",8,25,11,8,6,0,24);
                    default->{return true;}
                }
                return false;
            }
            switch(angle++){
                case 0->scene.view(p,"hero",18,12.25,22,8,7,1,30);
                case 1->scene.view(p,"eye",8.5,0,20,8,7,1,14);
                case 2->scene.view(p,"back",0,15,-20,9,6,0,17);
                case 3->scene.view(p,"front",4.25,9.0,22.5,8,7.8,1,18);
                case 4->scene.view(p,"aerial",28,23,19,8,7,0,18);
                default->{start(p,filming?512:256);phase=2;mark=now;
                    if(filming)scene.clip(p,"lift",3.8,5.8,11.6,1,6.2,4,38);
                }
            }
            return false;
        }
        if(phase==2){
            if(dt<40)return false;
            inspect(w);
            check(driveReport(w),"power");phase=3;
            if(filming)scene.clip(p,"mill",-3.5,11.6,7.35,-5.05,11.3,4,38);
            else rate(w,80f);
            return false;
        }
        if(phase==3&&filming){
            scene.clip(p,"power",10,3,11.5,9,4.2,5,36);phase=4;return false;
        }
        if(phase==4){
            if(!cargo(w,3)&&dt<1500)return false;
            goods(w,dt);
            scene.clip(p,"bridge",-1.5,9.8,0.5,0,9.7,-3,44);phase=5;return false;
        }
        if(phase==5){
            scene.clip(p,"wash",8.6,9.7,-1.35,11.1,9.95,-3.8,65);phase=6;return false;
        }
        if(phase==6){phase=7;rate(w,65);}
        if(phase==7&&w.getBlockEntity(at(t,SITE,18,9,-3)) instanceof MechanicalPressBlockEntity r&&r.getPressingBehaviour().running){
            rate(w,20);phase=8;log("FIRST RAM t="+dt);goods(w,dt);
            scene.clip(p,"press",18.25,7.1,0.34,18.5,7.75,-3,21);return false;
        }
        if(phase==8){
            if(!cargo(w,5)&&sheets(w)==0&&dt<10500)return false;
            scene.clip(p,"out",15.3,3.55,3.75,19,3,2.6,40);phase=9;return false;
        }
        if(phase==3||phase==7||phase==9){
            if(dt>=shots*400){shots++;goods(w,dt);}
            if(sheets(w)>0){
                goods(w,dt);log("SHEET PASS");
                rate(w,20);brake(w,true);mark=now;phase=11;return false;
            }
            check(dt<12000,"no sheets");
        }
        if(phase==11&&dt>=30){
            for(int[] a:BELTS)check(w.getBlockEntity(at(t,SITE,a[0],a[1],a[2])) instanceof BeltBlockEntity b&&b.getSpeed()==0,"brake");
            log("BRAKE PASS");brake(w,false);mark=now;phase=12;return false;
        }
        if(phase==12&&dt>=35){
            check(driveReport(w),"restart");log("RESTART PASS");
            var entry=(BarrelBlockEntity)w.getBlockEntity(input(t,SITE));
            int count=0;
            for(int i=0;i<entry.getContainerSize()&&count<4;i++)if(entry.getItem(i).isEmpty()){
                entry.setItem(i,new ItemStack(Items.COBBLESTONE,64));count++;
            }
            entry.setChanged();log("DEMO refill="+64*count);
            w.setDayTime(2400);
            phase=13;mark=now;
            scene.view(p,"entry",8,0,14,8,5.8,3,26);return false;
        }
        if(phase==13&&dt>=40){
            p.getAbilities().flying=false;p.onUpdateAbilities();return true;
        }
        return false;
    }
}
