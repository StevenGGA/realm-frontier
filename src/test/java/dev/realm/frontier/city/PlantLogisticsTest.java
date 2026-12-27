package dev.realm.frontier.city;

import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import static dev.realm.frontier.city.PlantLogistics.*;

/** Vanilla inventories and actual stack components. No world, pathfinder or Create network here. */
public final class PlantLogisticsTest {
    private static int checks;
    private static void check(boolean b,String why){if(!b)throw new AssertionError(why);checks++;}
    private static ItemStack ore(int n){return new ItemStack(Items.IRON_NUGGET,n);}
    private static ItemStack marked(int n){
        var item=ore(n);
        item.set(DataComponents.CUSTOM_NAME,Component.literal("保留样品"));
        return item;
    }
    private static void verifyStorage(){
        var out=new SimpleContainer(27);var in=new SimpleContainer(27);
        var sample=ore(1);
        out.setItem(0,ore(35));in.setItem(5,ore(60));
        check(move(out,0,in,sample,8,64,true)==4,"limited partial stack");
        check(in.getItem(5).getCount()==64&&out.getItem(0).getCount()==31,"first transfer");
        check(move(out,0,in,sample,8,64,true)==0,"stock cap");
        check(move(out,0,in,sample,8,128,true)==8,"next slot");
        check(in.getItem(0).getCount()==8&&out.getItem(0).getCount()==23,"no loss");
        check(move(out,0,out,sample,8,64,false)==0,"loopback");
        check(move(out,-1,in,sample,8,64,false)==0,"bad slot");
        check(move(out,0,in,sample,-1,64,false)==0,"invalid quantity");
        check(move(out,0,in,new ItemStack(Items.COAL),8,128,true)==0,"replaced commodity");
        out.setItem(0,marked(10));
        check(!plain(out.getItem(0))&&plain(sample)&&!plain(ItemStack.EMPTY),"ordinary stacks only");
        check(move(out,0,in,sample,8,128,true)==0,"wrong component refused");
        check(move(out,0,in,marked(1),3,128,false)==3,"component-preserving primitive");
        check(in.getItem(1).getCount()==3&&ItemStack.isSameItemSameComponents(in.getItem(1),marked(1)),"separate named slot");
        for(int i=0;i<27;i++)in.setItem(i,new ItemStack(Items.STONE,64));
        check(move(out,0,in,marked(1),10,Integer.MAX_VALUE,false)==0&&out.getItem(0).getCount()==7,"full station");
        in.setItem(25,ItemStack.EMPTY);in.setItem(26,ItemStack.EMPTY);
        check(space(in,new ItemStack(Items.STONE),9999,true).room()==0,"reserve slots for other inputs");
        check(space(in,sample,64,true).room()==64,"new ingredient fits");
        check(space(in,new ItemStack(Items.STONE),9999,false).room()==64,"ordinary depot may fill");
        check(space(in,new ItemStack(Items.BUCKET),64,true).room()==16,"item stack maximum");
        check(space(in,new ItemStack(Items.IRON_SWORD),64,true).room()==1,"unstackable");
    }
    private static void policy(){
        var p=Policy.read(new CompoundTag());
        check(p.target==AUTO&&p.lot==8&&p.stock==64&&p.filter==Filter.ALL,"default open");
        p.seal=UUID.randomUUID();p.port=new BlockPos(-2047,1017,294);
        p.filter=Filter.EXACT;p.sample="minecraft:iron_nugget";p.lot=16;p.stock=128;p.feed=true;
        p.advance(false,23,1);p.advance(false,26,23);p.advance(true,9,4);
        var n=p.save();
        check(Policy.read(n).save().equals(n),"NBT round trip");
        check(p.slot==0&&p.feedSlot==10&&p.turn==24&&!p.fair&&!p.preferFeed,"round robin state");
        for(int parcel:new int[]{25,99,899}){
            n.putInt("Target",parcel);
            check(Policy.read(n).target==parcel,"lost extended target "+parcel);
        }
        n.putInt("Target",900);n.putInt("Stock",-2);n.putInt("Lot",0);
        var corrupt=Policy.read(n);
        check(corrupt.target==HOLD&&corrupt.stock==64&&corrupt.lot==8,"invalid target fails closed");
        n.putInt("Target",PORT);
        check(!Policy.read(n).feed,"cannot both feed and deliver at a station");
        n.putString("Filter","unknown");
        check(Policy.read(n).target==HOLD,"bad filter stops");
        check(Filter.EXACT.allows(Items.IRON_NUGGET,p.sample)&&!Filter.EXACT.allows(Items.IRON_INGOT,p.sample),"exact filter");
        check(Filter.PIECES.allows(Items.IRON_NUGGET,"")&&Filter.BARS.allows(Items.IRON_INGOT,""),"category filter");
        check(Filter.ROCK.allows(Items.GRAVEL,"")&&!Filter.SHEET.allows(Items.GRAVEL,""),"aggregate filter");
        p=new Policy();
        p.target=14;p.only(Items.IRON_NUGGET);
        check(p.route(Items.IRON_NUGGET)==14&&p.route(Items.FLINT)==HOLD,"exact route with stored byproducts");
        p.othersToTown=true;
        p=Policy.read(p.save());
        check(p.route(Items.IRON_NUGGET)==14&&p.route(Items.FLINT)==CivicRules.CENTRE,"filtered byproducts reach depot after reload");
        p.target=HOLD;
        check(p.route(Items.FLINT)==HOLD&&p.route(Items.IRON_NUGGET)==HOLD,"manual mode also stops byproducts");
        var fork=new Policy();
        fork.target=337;fork.secondary=486;fork.only(Items.COBBLESTONE);
        fork=Policy.read(fork.save());
        check(fork.route(Items.COBBLESTONE)==337&&fork.route(Items.GRANITE)==486
            &&fork.route(Items.ANDESITE)==486,"side ore cannot consume mill space");
        fork.advance(false,2,337);
        check(Policy.read(fork.save()).secondFirst,"alternate line after cobble");
        fork.advance(false,3,486);
        check(!fork.secondFirst,"priority returns to mill");
        var wrongHub=fork.save();wrongHub.putInt("SideHub",CivicRules.CENTRE);
        check(Policy.read(wrongHub).route(Items.GRANITE)==HOLD,"invalid hub cannot trigger a town transfer");
        fork.target=HOLD;
        check(fork.route(Items.COBBLESTONE)==HOLD&&fork.route(Items.GRANITE)==HOLD,"manual stops both frog legs");
        check(parcelSize(Plant.PACK,16,16)==8&&parcelSize(Plant.PACK,32,32)==24,"press can still accept the next parcel with eight nuggets left");
        check(parcelSize(Plant.PACK,64,32)==32&&parcelSize(Plant.WASH,16,16)==16,"unchanged shipping capacities for smaller packages");
        check(fullLoads(32,32,0)==32&&fullLoads(31,32,0)==16,"send complete fan cycles");
        check(fullLoads(12,32,79)==0&&fullLoads(12,32,80)==12,"flush last partial load");
        check(fullLoads(7,8,0)==7&&fullLoads(16,8,0)==8,"small manual lots remain immediate");
        for(int wanted=0;wanted<=64;wanted++)for(int age:new int[]{0,79,80}){
            int dispatch=fullLoads(wanted,32,age);
            check(dispatch>=0&&dispatch<=Math.min(wanted,32),"no overbooking");
            if(age<80)check(dispatch%16==0,"complete cycles before timeout");
        }
        check(Plant.PACK.accepts(Items.IRON_NUGGET)&&Plant.PACK.accepts(Items.ANDESITE)
           &&Plant.PACK.accepts(Items.IRON_INGOT)&&!PlantBuilding.offered(Plant.ALLOY)
           &&!Plant.PACK.accepts(Items.GRAVEL),"combined metalworks replaces standalone alloy hut");
        check(Plant.MILL.accepts(Items.GRAVEL)&&Plant.WASH.accepts(Items.GRAVEL)
           &&Plant.WASH.rank(Items.GRAVEL)<Plant.MILL.rank(Items.GRAVEL),"wash takes priority over crushing gravel");
        p=Policy.read(new CompoundTag());
        int early=0,late=0;
        for(int i=0;i<160;i++){
            int a=score(p,1,Plant.WASH.rank(Items.GRAVEL),48),b=score(p,10,Plant.MILL.rank(Items.GRAVEL),1);
            if(i==0)check(a<b,"recipe priority");
            if(a<b)early++;else late++;
            p.advance(false,i%27,a<b?1:10);
            if(i%7==0)p=Policy.read(p.save());
        }
        check(early==120&&late==40,"weighted fair with reload "+early+" / "+late);
        check(score(p,1,0,16)<score(p,10,0,17),"prefer least stocked");
    }
    private static void stress(){
        var rng=new Random(7191);
        Item[] items={Items.ANDESITE,Items.IRON_NUGGET,Items.COBBLESTONE,Items.IRON_INGOT,Items.CLAY_BALL};
        var a=new SimpleContainer(27);var b=new SimpleContainer(27);
        int[] totals=new int[items.length];
        for(int slot=0;slot<27;slot++){
            for(var bucket:new SimpleContainer[]{a,b}){
                if(rng.nextInt(5)==0)continue;
                int idx=rng.nextInt(items.length),n=rng.nextInt(64)+1;
                bucket.setItem(slot,new ItemStack(items[idx],n));totals[idx]+=n;
            }
        }
        for(int n=0;n<3000;n++){
            boolean forward=rng.nextBoolean();
            var src=forward?a:b;var sink=forward?b:a;
            int index=rng.nextInt(27),cap=rng.nextInt(256)+1,lot=rng.nextInt(32)+1;
            ItemStack sample=src.getItem(index).copy();
            int sent=move(src,index,sink,sample,lot,cap,true);
            check(sent>=0&&sent<=lot&&src.getItem(index).getCount()==sample.getCount()-sent,"partial debit");
            if(sent>0)check(sink.countItem(sample.getItem())<=cap,"stock never exceeded");
            for(int i=0;i<items.length;i++)check(a.countItem(items[i])+b.countItem(items[i])==totals[i],"inventory conservation");
        }
    }
    public static void main(String[] args){
        WharfTest.bootstrap();
        verifyStorage();policy();stress();
        System.out.println("PlantLogisticsTest OK "+checks+" checks on vanilla inventory transfers, components, caps, filtering, dispatch fairness and NBT");
    }
}
