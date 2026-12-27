package dev.realm.frontier.fleet;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** One server-thread hop. Native paired slot 0 writes the remote buffer, slot 1 reads the local one. */
final class CargoTransfer {
    private CargoTransfer(){}
    static int first(IItemHandler store){
        for(int i=0;i<store.getSlots();i++)if(!store.getStackInSlot(i).isEmpty())return i;
        return -1;
    }
    static int count(IItemHandler store,ItemStack sample){
        int n=0;
        for(int i=0;i<store.getSlots();i++){
            var item=store.getStackInSlot(i);
            if(ItemStack.isSameItemSameComponents(item,sample))n+=item.getCount();
        }
        return n;
    }
    static boolean fits(IItemHandler store,ItemStack stack){
        return !stack.isEmpty()&&ItemHandlerHelper.insertItemStacked(store,stack.copy(),true).isEmpty();
    }
    static int move(IItemHandlerModifiable vault,int slot,IItemHandler dock){
        // Simulated compares only item types on a nonempty slot. Never merge distinct component patches.
        if(dock.getSlots()!=2||!dock.getStackInSlot(0).isEmpty())return 0;
        return hop(vault,slot,dock,false);
    }
    static int drain(IItemHandlerModifiable dock,IItemHandler vault){
        return dock.getSlots()==2?hop(dock,1,vault,true):0;
    }
    private static ItemStack put(IItemHandler dest,ItemStack item,boolean intoHold,boolean simulate){
        return intoHold?ItemHandlerHelper.insertItemStacked(dest,item,simulate):dest.insertItem(0,item,simulate);
    }
    private static int hop(IItemHandlerModifiable source,int slot,IItemHandler dest,boolean intoHold){
        if(slot<0||slot>=source.getSlots()||source==dest)return 0;
        var sample=source.extractItem(slot,64,true);
        if(sample.isEmpty())return 0;
        int available=sample.getCount()-put(dest,sample.copy(),intoHold,true).getCount();
        if(available<=0||available>sample.getCount())return 0;
        var taken=source.extractItem(slot,available,false);
        if(taken.isEmpty())return 0;
        // No persistent buffer. A partial accept returns to the same source slot before the tick ends.
        int count=taken.getCount();
        var rest=put(dest,taken,intoHold,false);
        int moved=count-rest.getCount();
        if(!rest.isEmpty()){
            var current=source.getStackInSlot(slot);
            source.setStackInSlot(slot,rest.copyWithCount(current.getCount()+rest.getCount()));
        }
        return moved;
    }
}
