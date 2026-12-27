package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.Vec3;
import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;

/** One-use, private exhibit before construction. The fixture supplies the two loads;
 * all walking, hopper movement, sorting and delivery must occur on natural server ticks. */
public final class CarryProof {
    private CarryProof(){}
    private static final int FOOT=8, BELT=18;
    private static final String DESK="RealmPlantDispatch";
    private static final class Run {
        String world; Town t; Person builder;
        BarrelBlockEntity foot,belt,depot; HopperBlockEntity hopper;
        boolean growFoot,growBelt,arrived,through;
        Vec3 last; double walked; long start;
    }
    private static Run run;
    private static void check(boolean ok,String text){
        if(!ok)throw new AssertionError("CarryProof: "+text);
    }
    private static void stage(ServerLevel w,Town t,int i,int rank,boolean grow){
        Plot lot=t.plots.get(i);
        lot.stage=rank;lot.autoGrow=grow;lot.cached=null;lot.lastInspection=Long.MIN_VALUE;
        check(Works.intact(w,t,i,Zone.MILL)&&PlantMachines.ready(w,t,i),"not intact at "+i+" stage "+rank);
    }
    private static Run begin(ServerPlayer p,String world){
        var w=p.serverLevel();
        var r=new Run();r.world=world;r.start=w.getGameTime();
        var t=r.t=TownBook.get(p.server).towns.values().stream()
            .filter(x->x.owner.equals(p.getUUID())&&City.local(p,x)&&!x.plots.containsKey(13)
                &&x.plots.size()==18&&x.people.size()==5&&!x.autonomy)
            .findFirst().orElseThrow(()->new AssertionError("CarryProof: fresh exhibit required"));
        Plot a=t.plots.get(FOOT),b=t.plots.get(BELT);
        check(a!=null&&a.plant==Plant.MILL&&a.stage==3&&b!=null&&b.plant==Plant.ALLOY&&b.stage==3,"fixture layout");
        r.growFoot=a.autoGrow;r.growBelt=b.autoGrow;
        r.builder=t.people.values().iterator().next();
        var v=Residents.present(w,t,r.builder);
        check(r.builder.job==Job.BUILD&&!r.builder.pinned&&v!=null,"first builder");
        r.last=v.position();
        r.foot=PlantLogistics.barrel(w,t,PlantMachines.output(t,FOOT));
        r.belt=PlantLogistics.barrel(w,t,PlantMachines.output(t,BELT));
        r.depot=Works.depot(w,t);
        check(r.foot!=null&&r.belt!=null&&r.depot!=null&&r.foot.isEmpty()&&r.belt.isEmpty()
            &&!r.foot.getPersistentData().contains(DESK)&&!r.belt.getPersistentData().contains(DESK),"fresh outlets");
        check(r.last.distanceTo(r.foot.getBlockPos().getCenter())>9,"worker must travel");
        check(w.getBlockEntity(r.belt.getBlockPos().above()) instanceof HopperBlockEntity,"physical hopper");
        r.hopper=(HopperBlockEntity)w.getBlockEntity(r.belt.getBlockPos().above());
        check(r.hopper.isEmpty()&&r.depot.countItem(Items.EMERALD)==0&&r.depot.countItem(Items.LAPIS_LAZULI)==0,"clean inventory");
        stage(w,t,FOOT,1,false);stage(w,t,BELT,2,false);
        r.foot.setItem(0,new ItemStack(Items.EMERALD,3));r.foot.setChanged();
        r.hopper.setItem(0,new ItemStack(Items.LAPIS_LAZULI,6));r.hopper.setChanged();
        System.out.println("REALM_CARRY START builder="+r.builder.name+" start="+r.last+" foot="+r.foot.getBlockPos()+" hopper="+r.hopper.getBlockPos());
        return r;
    }
    public static boolean step(ServerPlayer p){
        String world=BuildProof.isolated(p);
        if(run==null){run=begin(p,world);return false;}
        Run r=run;var t=r.t;var w=p.serverLevel();
        check(world.equals(r.world)&&TownBook.get(p.server).towns.get(t.seal)==t&&t.owner.equals(p.getUUID()),"session changed");
        check(Works.depot(w,t)==r.depot&&!r.foot.isRemoved()&&!r.belt.isRemoved()&&!r.hopper.isRemoved(),"endpoint replaced");
        var v=Residents.present(w,t,r.builder);
        check(v!=null&&v.isAlive()&&r.builder.job==Job.BUILD,"lost builder");
        long age=w.getGameTime()-r.start;
        check(age<2000,"timeout "+v.position()+" "+r.builder.task+" "+PlantLogistics.status(t,FOOT)+" / "+PlantLogistics.status(t,BELT));
        double distance=v.position().distanceTo(r.last);
        check(distance<8,"worker discontinuity "+distance);
        r.walked+=distance;r.last=v.position();
        int hand=r.foot.countItem(Items.EMERALD),sent=r.depot.countItem(Items.EMERALD);
        int hopper=r.hopper.countItem(Items.LAPIS_LAZULI),mid=r.belt.countItem(Items.LAPIS_LAZULI),delivered=r.depot.countItem(Items.LAPIS_LAZULI);
        check(hand+sent==3&&hopper+mid+delivered==6,"lost or duplicated cargo");
        if(mid>0&&hopper<6)r.through=true;
        if(!r.arrived&&v.getEyePosition().distanceTo(r.foot.getBlockPos().getCenter())<=3.3&&hand==3&&r.builder.task.startsWith("已取货待送")){
            r.arrived=true;
            System.out.println("REALM_CARRY PICKUP builder="+r.builder.name+" pos="+v.position()+" reserved="+hand+" tick="+age);
        }
        if(sent==0)return false;
        check(sent==3&&r.arrived&&r.walked>16&&v.getEyePosition().distanceTo(t.centre.getCenter())<4
            &&r.builder.task.startsWith(r.builder.name+"送达"),"missing physical delivery "+r.builder.task);
        check(r.through&&delivered==6&&r.hopper.isEmpty()&&r.foot.isEmpty()&&r.belt.isEmpty(),"mechanical transit incomplete");
        check(Works.tradeBundle(r.depot,Map.of(Items.EMERALD,3,Items.LAPIS_LAZULI,6),List.of()),"withdraw witness loads");
        check(r.depot.countItem(Items.EMERALD)==0&&r.depot.countItem(Items.LAPIS_LAZULI)==0,"leftover cargo");
        for(var bin:List.of(r.foot,r.belt)){bin.getPersistentData().remove(DESK);bin.setChanged();}
        stage(w,t,FOOT,3,r.growFoot);stage(w,t,BELT,3,r.growBelt);
        TownBook.get(p.server).setDirty();
        System.out.println("REALM_CARRY PASS ticks="+age+" walked="+r.walked+" foot=3 hopper=6 clean=true");
        run=null;return true;
    }
}
