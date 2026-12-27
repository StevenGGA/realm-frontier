package dev.realm.frontier.city;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.items.IItemHandler;
import java.util.function.Consumer;

/** A transfer only between two places the operator is touching. Never a warehouse inventory. */
final class NativeFreightCargo {
    private NativeFreightCargo(){}
    static final int BATCH=8;
    static boolean is(ItemStack stack,Item item){
        return stack.is(item)&&PlantLogistics.plain(stack);
    }
    static int count(IItemHandler handler,Item item){
        int n=0;
        for(int i=0;i<handler.getSlots();i++){
            var s=handler.getStackInSlot(i);
            if(is(s,item))n+=s.getCount();
        }
        return n;
    }
    static boolean compatible(IItemHandler handler,Item item){
        for(int i=0;i<handler.getSlots();i++){
            var s=handler.getStackInSlot(i);
            if(!s.isEmpty()&&!is(s,item))return false;
        }
        return true;
    }
    static boolean hasRoom(IItemHandler handler,Item item,int amount){
        if(amount<=0)return false;
        var probe=new ItemStack(item,amount);
        for(int i=0;i<handler.getSlots();i++){
            var here=handler.getStackInSlot(i);
            if(!here.isEmpty()&&!is(here,item))continue;
            if(handler.insertItem(i,probe.copy(),true).isEmpty())return true;
        }
        return false;
    }
    // Simulate a single destination slot. Each call moves at most one stack. If a live
    // inventory refuses a previously acceptable insert, return the actual remainder
    // to its original slot. The final fallback drops that same remainder at the worker.
    static int carry(IItemHandler from,IItemHandler to,Item item,int max,Consumer<ItemStack> spill){
        if(from==to||max<1||item!=Items.COBBLESTONE&&item!=Items.GRAVEL)return 0;
        for(int i=0;i<from.getSlots();i++){
            var offered=from.extractItem(i,Math.min(max,BATCH),true);
            if(!is(offered,item))continue;
            for(int j=0;j<to.getSlots();j++){
                var stored=to.getStackInSlot(j);
                if(!stored.isEmpty()&&!is(stored,item))continue;
                int n=offered.getCount()-to.insertItem(j,offered.copy(),true).getCount();
                if(n<=0)continue;
                var taken=from.extractItem(i,n,false);
                if(taken.isEmpty())return 0;
                boolean ok=is(taken,item)&&taken.getCount()<=n;
                int before=taken.getCount();
                var left=ok?to.insertItem(j,taken,false):taken;
                int moved=before-left.getCount();
                if(!left.isEmpty()){
                    var unused=from.insertItem(i,left,false);
                    if(!unused.isEmpty())spill.accept(unused);
                }
                return moved;
            }
        }
        return 0;
    }

    enum Task { REQUEST, WAIT, PICKUP, LOAD, DROP, FEED, TURN, COLLECT }
    /** Prefer finishing a physical batch before any new request. A full desk or a
     * queued pickup is not evidence of receipt by a warehouse. */
    static Task next(int inHand,int outHand,int raw,int product,boolean processing,int finished,
                     boolean pending,boolean enabled,boolean network,boolean cooled){
        if(outHand>0)return Task.DROP;
        if(inHand>0)return Task.FEED;
        if(!enabled)return Task.WAIT;
        if(finished>=BATCH||finished>0&&!processing)return Task.COLLECT;
        if(processing)return Task.TURN;
        if(raw>0)return Task.LOAD;
        if(pending||!network||!cooled)return Task.WAIT;
        return product>0?Task.PICKUP:Task.REQUEST;
    }
}
