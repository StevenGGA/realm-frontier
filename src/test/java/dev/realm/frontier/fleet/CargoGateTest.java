package dev.realm.frontier.fleet;

import com.simibubi.create.foundation.blockEntity.behaviour.inventory.VersionedInventoryWrapper;
import dev.realm.frontier.city.WharfTest;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorSoloInventory;
import dev.simulated_team.simulated.multiloader.inventory.neoforge.ContainerWrapper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

/** Inventory contract tests, not a simulated flight or a connection to a live level. */
public final class CargoGateTest {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static final class Endpoint extends ItemStackHandler {
        private final int simulated,actual;
        Endpoint(int predicted,int available){super(2);simulated=predicted;actual=available;}
        @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){
            check(slot==0,"writing to input only");
            int n=Math.min(simulate?simulated:actual,stack.getCount());
            if(n==0)return stack;
            var left=super.insertItem(slot,stack.copyWithCount(n),simulate);
            return stack.copyWithCount(stack.getCount()-n+left.getCount());
        }
    }
    private static void exchange(){
        var shore=new BlockPos(-44,78,121);
        check(PortExchange.outlet(shore,shore.east(2).above()),"approved dispatch barrel");
        check(!PortExchange.outlet(shore,shore.below(2))&&!PortExchange.outlet(shore,shore.east().above()),"arbitrary source");
        check(PortExchange.aligned(.499,1,1)&&!PortExchange.aligned(.5,1,1)&&!PortExchange.aligned(.78,1,1)
            &&!PortExchange.aligned(0,-1,1)&&!PortExchange.aligned(0,1,-1)&&!PortExchange.aligned(Double.NaN,1,1),"approach limits");
        // Real Simulated solo buffers and NeoForge adapters, mirrored in paired-slot order without a level.
        var ship=new DockingConnectorSoloInventory();
        var pier=new DockingConnectorSoloInventory();
        var local=new ContainerWrapper(ship);var remote=new ContainerWrapper(pier);
        var shipFace=new CombinedInvWrapper(remote,local);
        var shoreFace=new CombinedInvWrapper(local,remote);
        var box=new InvWrapper(new SimpleContainer(27));
        var hold=new VersionedInventoryWrapper(new ItemStackHandler(2));
        var named=new ItemStack(Items.COPPER_INGOT,5);
        named.set(DataComponents.CUSTOM_NAME,Component.literal("返航货单"));
        box.setStackInSlot(24,named.copy());
        check(CargoTransfer.first(box)==24&&CargoTransfer.move(box,24,shoreFace)==0,"undocked source retained");
        check(ItemStack.matches(named,box.getStackInSlot(24)),"failed insertion consumed stock");
        pier.dock();ship.dock();
        check(CargoTransfer.move(box,24,shoreFace)==5&&CargoTransfer.first(box)<0,"load once");
        check(ItemStack.matches(named,shipFace.getStackInSlot(1))&&shipFace.getStackInSlot(0).isEmpty(),"opposite buffer");
        hold.setStackInSlot(0,new ItemStack(Items.COPPER_INGOT,60));
        hold.setStackInSlot(1,new ItemStack(Items.IRON_INGOT,64));
        check(!CargoTransfer.fits(hold,named)&&CargoTransfer.drain(shipFace,hold)==0,"full hold, different components");
        check(ItemStack.matches(named,shipFace.getStackInSlot(1))&&CargoTransfer.count(hold,named)==0,"buffer must persist");
        hold.setStackInSlot(1,named.copyWithCount(60));
        check(CargoTransfer.drain(shipFace,hold)==4&&CargoTransfer.count(hold,named)==64
            &&ItemStack.matches(shipFace.getStackInSlot(1),named.copyWithCount(1)),"partial drain");
        hold.setStackInSlot(0,ItemStack.EMPTY);
        check(CargoTransfer.drain(shipFace,hold)==1&&CargoTransfer.drain(shipFace,hold)==0
            &&CargoTransfer.count(hold,named)==65&&local.getStackInSlot(0).isEmpty(),"drain exactly once");
        check(CargoTransfer.move(hold,0,shipFace)==1&&CargoTransfer.move(hold,1,shipFace)==0,"busy outbound buffer");
        check(CargoTransfer.drain(shipFace,hold)==0&&remote.getStackInSlot(0).getCount()==1,"cannot read own shipment back");
        var bank=new ItemStackHandler(1);
        check(CargoTransfer.drain(shoreFace,bank)==1&&CargoTransfer.count(bank,named)==1
            &&CargoTransfer.count(hold,named)==64&&CargoTransfer.first(box)<0,"separate import and export");
        check(CargoTransfer.drain(new ItemStackHandler(1),hold)==0,"disconnected receiver");
        var changing=new ItemStackHandler(1){
            @Override public ItemStack insertItem(int slot,ItemStack item,boolean simulate){
                if(simulate)return super.insertItem(slot,item,true);
                int n=Math.min(2,item.getCount());
                var rest=super.insertItem(slot,item.copyWithCount(n),false);
                return item.copyWithCount(item.getCount()-n+rest.getCount());
            }
        };
        box.setStackInSlot(26,named.copy());
        check(CargoTransfer.move(box,26,shoreFace)==5&&CargoTransfer.drain(shipFace,changing)==2,"changed capacity");
        check(ItemStack.matches(local.getStackInSlot(0),named.copyWithCount(3))&&CargoTransfer.count(changing,named)==2,
            "partial return restored to native local buffer");
        check(CargoTransfer.drain(shipFace,changing)==2&&CargoTransfer.drain(shipFace,changing)==1
            &&CargoTransfer.count(changing,named)==5&&local.getStackInSlot(0).isEmpty(),"retry only the actual remainder");
    }
    public static void main(String[] args){
        WharfTest.bootstrap();
        int cases=0;
        for(int size:new int[]{1,8,17,32,63,64})for(int predicted:new int[]{0,1,7,16,64})
            for(int actual:new int[]{0,1,8,17,64}){
                var stack=new ItemStack(Items.COPPER_INGOT,size);
                stack.set(DataComponents.CUSTOM_NAME,Component.literal("茶栈三号"));
                var store=new VersionedInventoryWrapper(new CombinedInvWrapper(new ItemStackHandler(20),new ItemStackHandler(20)));
                store.setStackInSlot(33,stack.copy());
                var dock=new Endpoint(predicted,actual);
                dock.setStackInSlot(1,new ItemStack(Items.CLOCK));
                int moved=CargoTransfer.move(store,33,dock);
                int n=Math.min(size,Math.min(predicted,actual));
                var rest=store.getStackInSlot(33);var sent=dock.getStackInSlot(0);
                check(moved==n&&rest.getCount()+sent.getCount()==size&&sent.getCount()==n,"item conservation");
                check(rest.isEmpty()||ItemStack.isSameItemSameComponents(stack,rest),"source components");
                check(sent.isEmpty()||ItemStack.isSameItemSameComponents(stack,sent),"delivery components");
                check(dock.getStackInSlot(1).is(Items.CLOCK),"other direction untouched");
                if(n!=0)check(CargoTransfer.move(store,33,dock)==0,"wait until dock drains");
                check(CargoTransfer.move(store,33,new ItemStackHandler(1))==0,"disconnected");
                cases++;
            }
        var store=new ItemStackHandler(1);
        store.setStackInSlot(0,new ItemStack(Items.DIAMOND_PICKAXE));
        var dock=new Endpoint(64,64);
        check(CargoTransfer.move(store,0,dock)==1&&store.getStackInSlot(0).isEmpty(),"unstackable tool");
        check(CargoTransfer.move(store,0,new Endpoint(64,64))==0,"empty");
        exchange();
        System.out.println("CargoGateTest OK "+cases+" transfer combinations, native buffers, return loads and berth limits");
    }
}
