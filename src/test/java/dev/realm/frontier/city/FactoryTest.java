package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;

/** Verify material boundaries without starting a world. Real powered stages run in the integrated client. */
public final class FactoryTest {
    private static int assertions;
    static void check(boolean ok,String why){assertions++;if(!ok)throw new AssertionError(why);}
    private static void warehouses(){
        var old=CentralStores.footprint(false);
        check(old.equals(List.of(new BlockPos(14,1,3),new BlockPos(20,1,3))),"legacy vault anchors");
        var cells=CentralStores.footprint(true);
        check(cells.size()==101&&new HashSet<>(cells).size()==101&&cells.containsAll(old),"physical vault cost");
        for(var p:cells){
            int x=p.getX(),y=p.getY(),z=p.getZ();
            check(y>=1&&z<=3&&((x>=8&&x<=16&&y<=3&&z>=1)||(x>=18&&x<=22&&y<=2&&z>=2)),
                "out of bounds or blocked access aisle "+p);
        }
        var buffer=new SimpleContainer(3);
        var bulk=new ItemStackHandler(1);
        var sheets=new ItemStackHandler(1);
        buffer.setItem(0,new ItemStack(Items.FLINT,21));
        buffer.setItem(1,new ItemStack(Items.IRON_INGOT,22));
        sheets.setStackInSlot(0,new ItemStack(Items.IRON_INGOT,60));
        check(CentralStores.sort(buffer,bulk,sheets,Items.IRON_INGOT)==4
            &&sheets.getStackInSlot(0).getCount()==64&&buffer.getItem(1).getCount()==18
            &&bulk.getStackInSlot(0).isEmpty(),"plate priority and partial fit");
        check(CentralStores.sort(buffer,bulk,sheets,Items.IRON_INGOT)==16
            &&bulk.getStackInSlot(0).getCount()==16&&buffer.getItem(0).getCount()==5,"independent bulk lane");
        bulk.setStackInSlot(0,new ItemStack(Items.FLINT,64));
        check(CentralStores.sort(buffer,bulk,sheets,Items.IRON_INGOT)==0
            &&buffer.getItem(0).getCount()==5&&buffer.getItem(1).getCount()==18,"full vault conservation");
        sheets.setStackInSlot(0,ItemStack.EMPTY);
        check(CentralStores.sort(buffer,bulk,sheets,Items.IRON_INGOT)==16
            &&sheets.getStackInSlot(0).getCount()==16&&buffer.getItem(1).getCount()==2,"plate lane resumes");
    }
    public static void main(String[] args){
        WharfTest.bootstrap();
        warehouses();
        check(PlantBuilding.types().size()==6&&PlantBuilding.offered(Plant.IRONWORKS),"missing factory");
        check(Plant.IRONWORKS.accepts(Items.COBBLESTONE)&&Plant.IRONWORKS.inputs.size()==1,"ironworks raw input");
        check(!IndustrialTech.unlocks(0,Plant.IRONWORKS)
            &&!IndustrialTech.unlocks(IndustrialTech.proof("minecraft:iron_nugget"),Plant.IRONWORKS)
            &&IndustrialTech.unlocks(IndustrialTech.proof("create:iron_sheet"),Plant.IRONWORKS),"sheet prerequisite");
        check(Works.slots(Map.of(Items.DIRT,64*25+1,Items.WATER_BUCKET,1))==27
            &&Works.slots(Map.of(Items.DIRT,64*25+1,Items.WATER_BUCKET,2))==28,"depot stack sizes");
        check(PlantMachines.sourceBatch(1,2,0)==1&&PlantMachines.sourceBatch(2,8,0)==2,"tier rate");
        check(PlantMachines.sourceBatch(3,32,0)==16&&PlantMachines.sourceBatch(3,4,0)==4,"powered output");
        check(PlantMachines.sourceBatch(3,32,125)==3&&PlantMachines.sourceBatch(3,32,128)==0,"buffer capacity");
        check(PlantMachines.sourceBatch(3,0,0)==0&&PlantMachines.sourceBatch(3,32,1728)==0,"blackout/full barrel");
        int waiting=0,discharged=0;
        for(int tick=0;tick<2000;tick++){
            if(tick%20==0)waiting+=PlantMachines.sourceBatch(2,18,waiting);
            if(tick%8==0&&waiting>0){waiting--;discharged++;}
            check(waiting<=4,"hopper flooded");
        }
        check(discharged==200,"tier two retains its original rate");
        check(MillShop.charge(Items.COBBLESTONE,true,false,64)==0,"no legacy wheel fallback");
        check(MillShop.charge(Items.COBBLESTONE,false,true,64)==4,"mill buffer");
        check(MillShop.charge(Items.COBBLESTONE,true,true,64)==32,"bulk crushing");
        check(MillShop.charge(Items.COBBLESTONE,true,true,5)==5,"short stack");
        check(MillShop.charge(Items.TUFF,true,true,64)==1,"multi-drop inputs remain single");
        check(MillShop.charge(Items.GRANITE,true,true,64)==0,"no unintended processing path");
        check(WindShop.waterBatch(15,79)==0&&WindShop.waterBatch(15,80)==15,"washing tail");
        check(WindShop.waterBatch(16,0)==16&&WindShop.waterBatch(64,80)==16,"one fan cycle");
        // Exercise dispatch scheduling with a cold start, a blocked receiver,
        // a power cut and a final partial stack. No conversion is simulated.
        int raw=0,quarried=0,sent=0;
        for(int second=0;second<120;second++){
            int prior=raw;
            boolean power=second<40||second>=60;
            int rate=!power||second>=90?0:second==89?7:32;
            int mined=PlantMachines.sourceBatch(3,rate,raw);
            raw+=mined;quarried+=mined;
            int dispatched=power&&second>=20?PlantLogistics.fullLoads(raw,32,Math.max(0,second-89)*20L):0;
            raw-=dispatched;sent+=dispatched;
            check(raw>=0&&raw<=128&&raw+sent==quarried,"staging buffer conservation");
            if(!power)check(prior==raw&&dispatched==0&&mined==0,"power cut");
            if(second==19)check(raw==128&&sent==0,"backpressure at the production limit");
            if(second==92)check(raw==7,"tail remains in the buffer until timeout");
        }
        check(raw==0&&quarried==sent&&sent==903,"bulk dispatch recovers after a stop");
        check(Plant.MILL.accepts(Items.COBBLESTONE)&&Plant.WASH.accepts(Items.GRAVEL)
            &&Plant.PACK.accepts(Items.IRON_NUGGET)&&Plant.PACK.accepts(Items.IRON_INGOT),"iron line");
        for(Plant kind:Plant.values()){
            check(!kind.accepts(Items.AIR),"air");
            check(!kind.accepts(Items.DIAMOND),"wrong goods");
        }
        var hopper=new SimpleContainer(5);
        for(int i=0;i<4;i++)hopper.setItem(i,new ItemStack(Items.STONE,64));
        hopper.setItem(4,new ItemStack(Items.IRON_NUGGET,63));
        var nugget=new ItemStack(Items.IRON_NUGGET);
        check(!Works.tradeBundle(hopper,Map.of(),List.of(nugget,new ItemStack(Items.FLINT))),"jam rollback");
        check(hopper.countItem(Items.IRON_NUGGET)==63&&hopper.countItem(Items.FLINT)==0,"partial insert");
        check(Works.tradeBundle(hopper,Map.of(),List.of(nugget))&&hopper.countItem(Items.IRON_NUGGET)==64,"last slot");
        check(!Works.tradeBundle(hopper,Map.of(Items.IRON_NUGGET,9),List.of(new ItemStack(Items.IRON_INGOT))),"blocked output");
        check(hopper.countItem(Items.IRON_NUGGET)==64,"lost payment");
        var box=new SimpleContainer(3);
        box.setItem(0,new ItemStack(Items.IRON_NUGGET,8));
        var named=nugget.copy();named.set(DataComponents.CUSTOM_NAME,Component.literal("留样"));
        box.setItem(1,named);
        var pay=Map.of(Items.IRON_NUGGET,9);
        var ingot=List.of(new ItemStack(Items.IRON_INGOT));
        check(!Works.tradeBundle(box,pay,ingot),"used marked item");
        box.setItem(2,nugget.copy());
        check(Works.tradeBundle(box,pay,ingot)&&box.countItem(Items.IRON_INGOT)==1&&box.getItem(1).getHoverName().getString().equals("留样"),"nine plain inputs");
        check(!Works.tradeBundle(box,pay,ingot),"double payout");
        System.out.println("FactoryTest PASS checks="+assertions);
    }
}
