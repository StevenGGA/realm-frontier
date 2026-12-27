package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static dev.realm.frontier.city.TownShops.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.Potions;

/** Run under WharfTest's vanilla bootstrap. No chunks, actors, files or wall clock. */
final class WorkshopProof {
    private static void check(boolean yes,String why){
        if(!yes)throw new AssertionError("Workshop: "+why);
    }
    private static Plot mill(int stage,House house){
        var p=new Plot(Zone.MILL);
        p.built=true;p.stage=stage;p.house=house;
        return p;
    }
    private static Person resident(){
        return new Person(UUID.randomUUID(),"青禾",-30*YEAR,8,7,6);
    }
    private static Town town(){
        return new Town(UUID.randomUUID(),UUID.randomUUID(),new BlockPos(39,62,-4),"新桥");
    }
    private static void fixtures(){
        var t=town();
        for(var region:Architecture.Region.values())for(int turn=0;turn<4;turn++)for(House h:House.values()){
            t.region=region.ordinal();
            var p=mill(1,h);
            p.quarterTurns=turn;p.rise=-2;
            t.plots.put(7,p);
            for(int stage=1;stage<=3;stage++){
                p.stage=stage;p.cached=null;
                BlockPos counter=bench(t,7,p);
                var base=Architecture.plan(Zone.MILL,t.region,0,stage,turn,t.spot(7));
                var full=Works.completed(t,7);
                check(!base.blocks().containsKey(counter)&&base.blocks().containsKey(counter.below()),"blocked or floating "+h);
                check(full.blocks().size()==base.blocks().size()+1&&full.blocks().get(counter).is(h.block.get()),"missing counter");
                if(stage<3)check(!Works.next(t,7).blocks().containsKey(counter),"repainted counter on upgrade");
            }
        }
    }
    private static void legacy(){
        var book=new TownBook();var t=town();book.towns.put(t.seal,t);
        var worker=resident();t.people.put(worker.id,worker);
        t.plots.put(7,mill(1,null));
        for(int version=1;version<=6;version++){
            if(version>=5){
                var wharf=new Plot(Zone.WHARF);wharf.built=true;wharf.stage=2;wharf.detached=version==6;
                t.plots.put(8,wharf);
            }
            var root=book.save(new CompoundTag(),null);
            check(root.getInt("Version")==Math.max(4,version),"unexpected old writer version");
            root.putInt("Version",version);
            var encoded=root.getList("Towns",Tag.TAG_COMPOUND).getCompound(0);
            if(version==1){
                encoded.remove("ParcelSize");
                encoded.getList("Plots",Tag.TAG_COMPOUND).getCompound(0).remove("Stage");
            }else if(version==2)encoded.putInt("ParcelSize",9);
            var restored=TownBook.load(root,null).towns.get(t.seal);
            Plot p=restored.plots.get(7);
            check(p.house==null&&p.order==null&&p.built&&p.stage==1,"legacy shop mutated");
            check(restored.stride==(version==1?5:version==2?9:17),"old plot dimensions");
            check(restored.people.get(worker.id).trades.isEmpty(),"invented xp");
        }
        t.plots.get(7).house=House.KITCHEN;
        var mixed=book.save(new CompoundTag(),null);
        check(mixed.getInt("Version")==7,"later wharf downgraded v7");
        var restored=TownBook.load(mixed,null).towns.get(t.seal);
        check(restored.plots.get(8).detached&&restored.plots.get(7).house==House.KITCHEN,"mixed dock and shop");
    }
    private static void commission(){
        TownBook book=new TownBook();Town t=town();book.towns.put(t.seal,t);
        var worker=resident();t.people.put(worker.id,worker);
        var plot=mill(2,House.ARMORY);t.plots.put(7,plot);
        var box=new SimpleContainer(4);
        box.setItem(0,new ItemStack(Items.FEATHER,8));
        box.setItem(1,new ItemStack(Items.STICK,8));
        box.setItem(2,new ItemStack(Items.FLINT,7));
        check(!prepay(box,plot,worker,Recipe.ARROWS,8)&&Works.stock(box,Items.FEATHER)==8,"partial debit");
        box.setItem(2,new ItemStack(Items.FLINT,8));
        check(!prepay(box,plot,worker,Recipe.ARROWS,9),"ignored level cap");
        check(!prepay(box,plot,worker,Recipe.PLATE,1),"ignored unlock");
        check(prepay(box,plot,worker,Recipe.ARROWS,8)&&box.isEmpty()&&busy(t,worker),"prepay");
        Order order=plot.order;
        check(!order.update(worker,99999)&&order.done==0,"produced without arrival");
        check(!deliver(box,plot,order),"premature payout");
        order.start=100000;
        long midway=order.start+order.cycle*5L;
        check(order.update(worker,midway)&&order.done==5&&skill(worker,House.ARMORY)==1,"offline batches");
        check(!order.update(worker,midway)&&!order.update(worker,midway-2000),"double counted clock");
        var save=book.save(new CompoundTag(),null);
        var restored=TownBook.load(save,null).towns.get(t.seal);
        var copy=restored.plots.get(7);var resumed=copy.order;var artisan=restored.people.get(worker.id);
        check(skill(artisan,House.ARMORY)==1&&resumed.done==5&&resumed.start==100000&&resumed.cycle==order.cycle,"restart");
        check(!resumed.update(artisan,midway)&&busy(restored,artisan),"replayed after reload");
        check(resumed.update(artisan,Long.MAX_VALUE)&&resumed.done==8&&!busy(restored,artisan),"unbounded catchup");
        check(deliver(box,copy,resumed)&&Works.stock(box,Items.ARROW)==32&&!deliver(box,copy,resumed),"duplicate delivery");
        box.clearContent();

        // Branch from the earlier checkpoint, interrupt, then retry after a full-barrel failure.
        worker.sick=true;
        check(order.update(worker,midway+9999)&&order.cancelled&&order.done==5,"illness");
        box.setItem(3,new ItemStack(Items.STONE,64));
        check(!deliver(box,plot,order)&&Works.stock(box,Items.ARROW)==0&&plot.order==order,"partial payout");
        box.clearContent();
        var cancelled=TownBook.load(book.save(new CompoundTag(),null),null).towns.get(t.seal).plots.get(7);
        check(deliver(box,cancelled,cancelled.order)&&cancelled.order==null,"retry cancelled order");
        check(Works.stock(box,Items.ARROW)==20&&Works.stock(box,Items.FLINT)==3&&Works.stock(box,Items.FEATHER)==3
            &&Works.stock(box,Items.STICK)==3,"cancellation balance");

        var other=mill(2,House.ARMORY);
        other.order=new Order(Recipe.ARROWS,worker.id,1,200);
        restored.plots.put(3,other);
        copy.order=new Order(Recipe.ARROWS,worker.id,1,200);
        try{validate(restored);throw new AssertionError("accepted overlapping active jobs");}
        catch(IllegalStateException expected){}
        var malformed=save.getList("Towns",Tag.TAG_COMPOUND).getCompound(0)
            .getList("Plots",Tag.TAG_COMPOUND).getCompound(0).getCompound("Commission");
        malformed.putInt("Done",12);
        try{TownBook.load(save,null);throw new AssertionError("accepted fabricated yield");}
        catch(IllegalStateException expected){}
    }
    private static void goods(){
        var box=new SimpleContainer(12);
        for(Recipe r:Recipe.values())if(r.enabled()){
            box.clearContent();
            r.cost(1).forEach((item,n)->box.addItem(new ItemStack(item,n)));
            check(Works.tradeBundle(box,r.cost(1),r.payout(1,0))&&ItemStack.matches(box.getItem(0),r.output.get()),
                "wrong output "+r);
        }
        var tiny=new SimpleContainer(1);
        var marked=new ItemStack(Items.WHEAT,3);
        marked.set(DataComponents.CUSTOM_NAME,Component.literal("保种"));
        tiny.setItem(0,marked);
        check(!Works.tradeBundle(tiny,Recipe.BREAD.cost(1),Recipe.BREAD.payout(1,0))&&marked.getCount()==3,"named materials");
        tiny.clearContent();
        check(!Works.tradeBundle(tiny,Map.of(),Recipe.HEAL.payout(2,0))&&tiny.isEmpty(),"stacked potions");
        check(Works.tradeBundle(tiny,Map.of(),Recipe.HEAL.payout(1,0))&&
            tiny.getItem(0).get(DataComponents.POTION_CONTENTS).potion().orElseThrow().equals(Potions.HEALING),"lost potion data");
        tiny.setItem(0,new ItemStack(Items.MUSHROOM_STEW));
        check(meal(tiny)&&tiny.getItem(0).is(Items.BOWL),"supper bowl");
        tiny.setItem(0,new ItemStack(Items.BAKED_POTATO));
        check(meal(tiny)&&tiny.isEmpty(),"potato rations");
    }
    static void verify(){
        fixtures();legacy();commission();goods();
        System.out.println("WORKSHOP_PROOF OK 5 trades / 360 fixtures, v1–7, offline prepayment, restart, refunds, item components");
    }
    private WorkshopProof(){}
}
