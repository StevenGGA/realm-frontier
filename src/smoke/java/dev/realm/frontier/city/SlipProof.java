package dev.realm.frontier.city;

import dev.realm.frontier.Panel;
import dev.realm.frontier.fleet.FleetPlans;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import static dev.realm.frontier.city.CivicRules.Zone;
import static dev.realm.frontier.city.TownBook.*;

/** Disposable sky fixture. Use live city detail menus and world placement, advancing only the work clock. */
public final class SlipProof {
    private static final int TILE=7;
    private static final String BUY="下单 · 芦影号", WATCH="亲自连续值守";
    private SlipProof(){}
    private static void check(boolean ok,String msg){
        if(!ok)throw new AssertionError("SlipProof: "+msg);
    }
    private static void put(ServerLevel w,BlockPos b,Block block){
        check(w.isEmptyBlock(b)&&w.setBlock(b,block.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE),
            "fixture occupied "+b);
    }
    private static void basin(ServerLevel w,BlockPos water,int rx,int rz){
        // Retaining walls keep the little pools local even if work continues for many ticks.
        for(int y=-2;y<=0;y++)for(int x=-rx-1;x<=rx+1;x++)for(int z=-rz-1;z<=rz+1;z++){
            var b=water.offset(x,y,z);
            if(y==-2||Math.abs(x)>rx||Math.abs(z)>rz){
                if(w.isEmptyBlock(b))put(w,b,Blocks.STONE);
            }else put(w,b,Blocks.WATER);
        }
    }
    private static void stand(ServerPlayer p,BlockPos feet){
        p.teleportTo(feet.getX()+.5,feet.getY(),feet.getZ()+.5);
    }
    private static void menu(ServerPlayer p,Town t,String prefix,boolean click){
        try{
            var m=City.class.getDeclaredMethod("detail",ServerPlayer.class,Town.class,int.class);
            m.setAccessible(true);
            m.invoke(null,p,t,TILE);
        }catch(ReflectiveOperationException e){throw new AssertionError("open city lot",e);}
        check(p.containerMenu instanceof Panel,"expected city panel");
        var ui=(Panel)p.containerMenu;
        for(int i=0;i<ui.size();i++){
            if(!ui.icon(i).getHoverName().getString().startsWith(prefix))continue;
            if(click)check(ui.clickMenuButton(p,i),"button rejected "+prefix);
            p.closeContainer();
            return;
        }
        throw new AssertionError("SlipProof: missing button "+prefix);
    }
    private static void click(ServerPlayer p,Town t,String prefix){menu(p,t,prefix,true);}
    private static Map<Item,Integer> bill(List<Map.Entry<BlockPos,BlockState>> cells,int from,int to){
        var counts=new LinkedHashMap<Item,Integer>();
        for(var e:cells.subList(from,to))counts.merge(e.getValue().getBlock().asItem(),1,Integer::sum);
        return counts;
    }
    private static void supply(BarrelBlockEntity box,Map<Item,Integer> counts){
        check(box.isEmpty(),"test refuses to replace stock");
        int slot=0;
        for(var e:counts.entrySet()){
            var item=e.getKey();
            for(int left=e.getValue();left>0;){
                int n=Math.min(left,item.getDefaultMaxStackSize());
                check(slot<box.getContainerSize(),"fixture material overflow");
                box.setItem(slot++,new ItemStack(item,n));left-=n;
            }
        }
        box.setChanged();
    }
    private static void stock(BarrelBlockEntity box,Map<Item,Integer> want){
        var actual=new HashMap<Item,Integer>();
        for(int i=0;i<box.getContainerSize();i++){
            var s=box.getItem(i);
            if(!s.isEmpty())actual.merge(s.getItem(),s.getCount(),Integer::sum);
        }
        check(want.equals(actual),"expected "+want+" in depot, got "+actual);
    }
    private static void verifyHull(ServerLevel w,BlockPos origin,List<Map.Entry<BlockPos,BlockState>> cells,int done){
        for(int i=0;i<cells.size();i++){
            var cell=cells.get(i);
            var at=origin.offset(cell.getKey());
            check(i<done?w.getBlockState(at).is(cell.getValue().getBlock()):w.isEmptyBlock(at),"hull cell "+i+" at "+at);
        }
    }

    public static void verify(ServerPlayer p,BlockPos centre){
        var w=p.serverLevel();
        var lo=centre.offset(-9,-2,-53);var hi=centre.offset(9,16,1);
        check(p.server.isSameThread()&&w==p.server.overworld()&&centre.getY()>=120&&w.hasChunksAt(lo,hi),"loaded sky fixture required");
        for(var b:BlockPos.betweenClosed(lo,hi))if(!w.isEmptyBlock(b))
            throw new AssertionError("SlipProof: refusing occupied sky fixture "+b);
        var book=TownBook.get(p.server);
        var t=new Town(UUID.randomUUID(),p.getUUID(),centre,"船坞验收");
        var plot=new Plot(Zone.WHARF);plot.built=true;plot.stage=1;
        t.plots.put(TILE,plot);
        var gate=t.spot(TILE);
        check(gate.equals(centre.north(17)),"north lot");
        var d=FleetPlans.get("lu_ying");
        var cells=List.copyOf(FleetPlans.blocks(d).entrySet());
        int total=cells.size();
        var berth=gate.north(10);
        var origin=FleetPlans.origin(berth,Direction.NORTH,d);
        var size=FleetPlans.size(d);
        check(origin.equals(centre.north(41).above(2))&&size.halfBeam()==4&&size.halfLength()==10&&size.top()<=12&&total>64,"unexpected test hull");
        put(w,centre.south().below(),Blocks.STONE);
        stand(p,centre.south());
        put(w,centre.below(),Blocks.STONE);
        put(w,centre,Blocks.BARREL);
        var box=(BarrelBlockEntity)w.getBlockEntity(centre);
        box.getPersistentData().putUUID(Works.STAMP,t.seal);box.setChanged();
        book.towns.put(t.seal,t);book.setDirty();
        check(Works.depot(w,t)==box,"chartered depot");
        var wharf=Works.completed(t,TILE);
        for(var b:wharf.blocks().keySet())if(b.getY()==gate.getY())put(w,b.below(),Blocks.STONE);
        supply(box,wharf.cost());
        var err=Works.place(w,p,box,wharf);
        check(err==null&&Works.intact(w,t,TILE,Zone.WHARF)&&box.isEmpty(),"paid wharf / "+err);
        Landing.commission(w,t,TILE);
        basin(w,berth,1,1);
        basin(w,origin.below(2),size.halfBeam(),size.halfLength());
        check(berth.equals(Landing.berth(w,gate,plot)),"usable landing");
        stand(p,gate.above());
        long now=w.getGameTime();
        click(p,t,BUY);
        var order=plot.ship;
        check(order!=null&&order.paused&&order.pendingSurvey()&&order.scanned==0
            &&order.origin.equals(origin)&&order.id.equals(d.id()),"paused unsurveyed order");
        click(p,t,WATCH);
        stand(p,centre.south());
        Shipyard.tick(w,t,now+=20);
        check(order.pendingSurvey()&&order.scanned==0&&order.done==0&&box.isEmpty(),"unattended survey");
        stand(p,gate.above());
        int columns=(2*size.halfBeam()+3)*(2*size.halfLength()+3);
        Shipyard.tick(w,t,now+=20);
        check(order.surveyed&&order.scanned==columns&&order.done==0&&box.isEmpty(),"free survey / "+order.note);
        Shipyard.tick(w,t,now+=20);
        check(!order.paused&&order.manual&&order.done==0&&order.note.contains("缺"),"missing materials / "+order.note);
        var first=bill(cells,0,64);
        supply(box,first);
        stand(p,centre.south());
        Shipyard.tick(w,t,now+=20);
        check(order.done==0,"unattended debit");stock(box,first);
        stand(p,gate.above());
        var obstacle=origin.offset(cells.get(3).getKey());
        put(w,obstacle,Blocks.STONE);
        Shipyard.tick(w,t,now+=20);
        check(order.done==0&&w.getBlockState(obstacle).is(Blocks.STONE),"placed over obstacle");stock(box,first);
        check(w.setBlock(obstacle,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS),"remove test obstacle");
        Shipyard.tick(w,t,now+=20);
        check(order.done==64&&box.isEmpty(),"initial build / "+order.note);
        click(p,t,"取消造船工单");
        check(plot.ship==null&&box.isEmpty(),"cancellation refunded or retained the order");
        verifyHull(w,origin,cells,64);
        // A quote may now be registered before surveying. With the entire bill available,
        // the unfinished hull must still veto construction with no change to stock or blocks.
        var full=bill(cells,0,total);
        supply(box,full);
        click(p,t,BUY);
        var blocked=plot.ship;
        check(blocked!=null&&blocked.paused&&blocked.pendingSurvey(),"missing survey for occupied slip");
        click(p,t,WATCH);
        for(int attempt=0;attempt<2;attempt++){
            Shipyard.tick(w,t,now+=20);
            check(blocked.pendingSurvey()&&blocked.done==0&&blocked.note.contains("清空船坞"),
                "reordered over unfinished hull / "+blocked.note);
            stock(box,full);verifyHull(w,origin,cells,64);
        }
        click(p,t,"取消造船工单");
        check(plot.ship==null,"blocked quote not cancelled");stock(box,full);
        // Simulate the owner clearing only the 64 test blocks just verified. No other positions are touched.
        for(var e:cells.subList(0,64))check(w.setBlock(origin.offset(e.getKey()),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS),"clear test hull");
        click(p,t,BUY);
        var retry=plot.ship;
        check(retry!=null&&retry.paused&&retry.done==0&&retry!=order,"fresh order after cleanup");
        Shipyard.tick(w,t,now+=20);
        check(retry.pendingSurvey()&&retry.scanned==0&&retry.done==0,"order started without a worker");stock(box,full);
        click(p,t,WATCH);
        Shipyard.tick(w,t,now+=20);
        check(retry.surveyed&&retry.scanned==columns&&retry.done==0,"paid before survey completed / "+retry.note);
        stock(box,full);verifyHull(w,origin,cells,0);
        Shipyard.tick(w,t,now+19);
        check(retry.done==0,"survey bypassed first batch interval");stock(box,full);
        for(int before=0;before<total;before+=64){
            int end=Math.min(total,before+64);
            Shipyard.tick(w,t,now+=20);
            check(retry.done==end,"batch "+before+" / "+retry.note);
            Shipyard.tick(w,t,now+19);
            check(retry.done==end,"early second batch");
            stock(box,bill(cells,end,total));
            verifyHull(w,origin,cells,end);
            if(before==0){
                click(p,t,"暂停造船");
                Shipyard.tick(w,t,now+=20);
                check(retry.paused&&retry.done==end,"pause ignored");stock(box,bill(cells,end,total));
                var copy=TownBook.load(book.save(new CompoundTag(),w.registryAccess()),w.registryAccess());
                var saved=copy.towns.get(t.seal).plots.get(TILE).ship;
                check(saved!=null&&saved.matches(d)&&saved.paused&&saved.manual&&saved.done==end
                    &&saved.origin.equals(origin),"ledger roundtrip");
                click(p,t,WATCH);
            }
        }
        check(retry.paused&&box.isEmpty()&&w.getBlockEntity(origin.offset(d.assembler()))!=null
            &&w.getBlockEntity(origin.offset(d.helm()))!=null,"finished dry hull and machinery");
        menu(p,t,d.title()+" · 组装下水",false);
        check(plot.ship==retry&&retry.done==total,"unexpected assembly");
        System.out.println("REALM_LAB PASS SlipProof lu_ying exact debit="+total+" in "+((total+63)/64)
            +" batches; "+columns+" surveyed columns, withheld on shortage/absence/blockage/pause, paid cancellation + retry, NBT, waiting for launch at "+origin);
    }
}

