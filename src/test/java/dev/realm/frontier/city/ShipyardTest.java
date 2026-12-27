package dev.realm.frontier.city;

import dev.realm.frontier.city.CivicRules.Zone;
import dev.realm.frontier.fleet.FleetPlans;
import dev.realm.frontier.fleet.Hulls;
import dev.realm.frontier.fleet.ShipClass;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Offline checks use the vanilla hulls only. Runtime machine blocks and placement need an integrated world. */
public final class ShipyardTest {
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        WharfTest.bootstrap();
        verify();
        System.out.println("ShipyardTest OK 7 entitlements, 3 vanilla hulls, 64 cells / 27 slots, paired beds, six buckets, save/resume and cancellation");
    }
    static void verify(){
        var box=new SimpleContainer(1);
        var oak=new Works.Design(Map.of(),Map.of(Items.OAK_PLANKS,3),null);
        box.setItem(0,new ItemStack(Items.BIRCH_PLANKS,3));
        check(!Works.canAffordExact(box,oak)&&box.getItem(0).getCount()==3,"wrong timber accepted or removed");
        box.setItem(0,new ItemStack(Items.OAK_PLANKS,3));
        check(Works.canAffordExact(box,oak)&&box.getItem(0).getCount()==3,"stock check changed the barrel");
        for(var d:Hulls.all())verify(d);
        grades();
        batches();
    }
    private static void grades(){
        var wharf=new TownBook.Plot(Zone.WHARF);
        for(String id:List.of("lu_ying","chi_yan","chao_sheng","lu_jiang","lu_jiang_silk","han_yue","han_yue_tea")){
            int grade=id.startsWith("han_")?3:id.startsWith("lu_jiang")?2:1;
            int depth=grade==3?16:grade==2?10:id.equals("chao_sheng")?3:2;
            check(ShipClass.of(id).depth==depth,"wrong draft "+id);
            for(int stage=0;stage<=4;stage++){
                wharf.stage=stage;wharf.built=true;wharf.upgrading=false;
                check(Shipyard.accepts(wharf,id)==(stage>=grade&&stage<=3),"bad unlock "+id+" in yard "+stage);
                wharf.upgrading=true;
                check(!Shipyard.accepts(wharf,id),"stale order while upgrading");
                wharf.upgrading=false;wharf.built=false;
                check(!Shipyard.accepts(wharf,id),"unbuilt yard");
            }
        }
        wharf.built=true;wharf.stage=3;
        check(!Shipyard.accepts(wharf,"other"),"unknown design");
        var home=new TownBook.Plot(Zone.HOME);home.stage=3;home.built=true;
        check(!Shipyard.accepts(home,"han_yue"),"home accepted ship");
        wharf.ship=new Shipyard.Order("han_yue_tea",BlockPos.ZERO,88);
        wharf.ship.scanned=500;wharf.ship.surveyed=true;
        var save=new CompoundTag();Shipyard.save(wharf,save);Shipyard.load(wharf,save);
        check(wharf.ship.pendingSurvey()&&wharf.ship.scanned==0,"stale survey persisted");
        wharf.ship.done=551;Shipyard.save(wharf,save);Shipyard.load(wharf,save);
        check(!wharf.ship.pendingSurvey()&&wharf.ship.done==551&&wharf.ship.id.equals("han_yue_tea"),"resume partial freighter");
    }
    private static void batches(){
        var cells=new ArrayList<Map.Entry<BlockPos,BlockState>>();
        var order=new Shipyard.Order("han_yue",BlockPos.ZERO,42);
        var foot=Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.PART,BedPart.FOOT);
        for(int i=0;i<63;i++)cells.add(Map.entry(new BlockPos(i,0,0),Blocks.OAK_PLANKS.defaultBlockState()));
        for(int i=0;i<28;i++){
            var b=new BlockPos(i,1,0);
            cells.add(Map.entry(b,foot));
            cells.add(Map.entry(b.relative(foot.getValue(BedBlock.FACING)),foot.setValue(BedBlock.PART,BedPart.HEAD)));
        }
        for(int i=0;i<6;i++)cells.add(Map.entry(new BlockPos(i,2,0),Blocks.WATER.defaultBlockState()));
        var first=Shipyard.batch(cells,order);
        check(first.blocks().size()==63&&first.cost().equals(Map.of(Items.OAK_PLANKS,63)),"split bed at cell 64");
        order.done+=first.blocks().size();
        for(int n:new int[]{27,1}){
            var beds=Shipyard.batch(cells,order);
            check(beds.blocks().size()==2*n&&beds.cost().equals(Map.of(Items.WHITE_BED,n))&&beds.refund()==null,
                "bed billing / depot overflow");
            order.done+=beds.blocks().size();
        }
        var water=Shipyard.batch(cells,order);
        check(water.blocks().size()==6&&water.cost().equals(Map.of(Items.WATER_BUCKET,6))&&water.refund()==Items.BUCKET,"partial tank fill");
    }
    private static void verify(Hulls.Design d){
        var at=new BlockPos(19,72,-5);
        var origin=FleetPlans.origin(at.offset(-10,-1,-17),Direction.WEST,d);
        int width=2*FleetPlans.size(d).halfBeam()+1;
        check(Shipyard.overlaps(origin,d,origin.east(width),d),"reserved clearance not protected");
        check(!Shipyard.overlaps(origin,d,origin.west(width+1),d),"empty lane blocked");
        var cells=d.blocks().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList();
        var book=new TownBook();
        var town=new TownBook.Town(UUID.randomUUID(),UUID.randomUUID(),at,"石桥埠");
        book.towns.put(town.seal,town);
        var plot=new TownBook.Plot(Zone.WHARF);
        plot.quarterTurns=3;plot.rise=-1;plot.built=true;plot.stage=1;
        town.plots.put(7,plot);
        plot.ship=new Shipyard.Order(d.id(),origin,42);
        check(plot.ship.paused,"auto-started order");
        plot.ship.manual=true;plot.ship.paused=false;
        var seen=new HashSet<BlockPos>();
        while(plot.ship.done<cells.size()){
            var part=Shipyard.batch(cells,plot.ship);
            check(part.blocks().size()==Math.min(64,cells.size()-seen.size()),"batch size");
            var counts=new HashMap<Item,Integer>();
            part.blocks().forEach((b,s)->{
                var local=b.subtract(origin);
                check(seen.add(local)&&d.blocks().get(local)==s,"replayed or moved "+local);
                counts.merge(s.getBlock().asItem(),1,Integer::sum);
            });
            check(counts.equals(part.cost())&&part.refund()==null,"batch bill");
            plot.ship.done+=part.blocks().size();
            if(plot.ship.done==64){
                book=TownBook.load(book.save(new CompoundTag(),null),null);
                plot=book.towns.get(town.seal).plots.get(7);
                var o=plot.ship;
                check(o!=null&&o.done==64&&o.id.equals(d.id())&&o.stamp==42&&o.origin.equals(origin)
                    &&o.manual&&!o.paused,"resumed a different order");
            }
        }
        check(seen.equals(d.blocks().keySet())&&Shipyard.batch(cells,plot.ship).blocks().isEmpty(),"unfinished hull");
        plot.ship=null;
        var copy=TownBook.load(book.save(new CompoundTag(),null),null);
        check(copy.towns.get(town.seal).plots.get(7).ship==null,"cancelled order resurrected");
    }
}
