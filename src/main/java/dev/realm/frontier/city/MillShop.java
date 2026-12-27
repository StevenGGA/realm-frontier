package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.crusher.CrushingWheelControllerBlock;
import com.simibubi.create.content.kinetics.crusher.CrushingWheelControllerBlockEntity;
import com.simibubi.create.content.kinetics.millstone.MillstoneBlockEntity;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.RecipeWrapper;

import static dev.realm.frontier.city.PlantMachines.*;
import static dev.realm.frontier.city.TownBook.Town;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Create owns the mill, moving items, grinding controller and its output depot.
 * This adapter moves actual stacks only across the short inventory boundaries. */
final class MillShop {
    private MillShop(){}
    private static final String BELTED="MillConveyed", CRUSHED="MillCrushed", FED="WheelFeed", WAIT="WheelPending";
    record Stats(int used,int made,String state){}
    static int conveyed(BarrelBlockEntity in){return in.getPersistentData().getInt(BELTED);}
    static int crushed(BarrelBlockEntity in){return in.getPersistentData().getInt(CRUSHED);}
    static int crushingInputs(BarrelBlockEntity in){return in.getPersistentData().getInt(FED);}
    private static void add(BarrelBlockEntity in,String key,int n){
        if(n<=0)return;
        var tag=in.getPersistentData();
        tag.putInt(key,(int)Math.min(Integer.MAX_VALUE,(long)tag.getInt(key)+n));in.setChanged();
    }

    static void layout(PlantMachines.Plan a){
        a.add(1,0,1,-2,gear(Direction.Axis.Z));
        a.add(1,0,2,-2,AllBlocks.MILLSTONE.get());
        a.add(2,1,1,-2,gear(Direction.Axis.Y));
        for(int x=1;x<=4;x++){
            var part=x==1?BeltPart.START:x==4?BeltPart.END:BeltPart.MIDDLE;
            a.add(2,x,1,-1,AllBlocks.BELT.getDefaultState().setValue(HORIZONTAL_FACING,Direction.EAST)
                .setValue(BeltBlock.SLOPE,BeltSlope.HORIZONTAL).setValue(BeltBlock.PART,part));
        }
        for(int x:new int[]{0,5})a.add(2,x,1,-1,Blocks.GLASS);
        a.add(2,17,1,-2,shaft(Direction.Axis.Y));
        a.add(2,17,2,-2,shaft(Direction.Axis.Y));
        a.add(2,17,3,-2,gear(Direction.Axis.Z));
        for(int x:new int[]{16,18}){
            a.add(2,x,3,-2,gear(Direction.Axis.Y));
            // Reverse one side to pull down from above when the vertical drive is positive.
            a.add(2,x,3,-1,x==16?gear(Direction.Axis.X):shaft(Direction.Axis.Z));
            a.add(2,x,3,0,shaft(Direction.Axis.Z));
            a.add(2,x,3,1,AllBlocks.CRUSHING_WHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Z));
        }
        // (17,3,1) belongs to Create's automatically generated wheel controller.
        a.add(2,17,2,1,AllBlocks.DEPOT.get());
    }

    private record Lane(BeltBlockEntity controller,BeltBlockEntity start,BeltBlockEntity end,
                        IItemHandler feed,IItemHandler discharge){}
    private static Lane lane(ServerLevel w,Town t,int i){
        var first=at(t,i,1,1,-1);var last=at(t,i,4,1,-1);
        var fromStop=at(t,i,0,1,-1);var toStop=at(t,i,5,1,-1);
        if(!w.hasChunkAt(fromStop)||!w.hasChunkAt(toStop)||!w.getBlockState(fromStop).is(Blocks.GLASS)
            ||!w.getBlockState(toStop).is(Blocks.GLASS)
            ||!(w.getBlockEntity(first) instanceof BeltBlockEntity a)
            ||!(w.getBlockEntity(last) instanceof BeltBlockEntity b)||!a.isController()||b.getControllerBE()!=a
            ||a.beltLength!=4||b.index!=3||a.getSpeed()==0)return null;
        boolean forward=a.getMovementFacing()==a.getBlockState().getValue(HORIZONTAL_FACING);
        var start=forward?a:b;var end=forward?b:a;
        var src=w.getCapability(Capabilities.ItemHandler.BLOCK,start.getBlockPos(),Direction.UP);
        var dst=w.getCapability(Capabilities.ItemHandler.BLOCK,end.getBlockPos(),Direction.UP);
        return src==null||dst==null?null:new Lane(a,start,end,src,dst);
    }
    private static int unload(Lane line,Container out){
        var moving=line.controller.getInventory().getStackAtOffset(line.end.index);
        // A reversed belt can bring a load back to the same endpoint. It must
        // cross all four segments before it can be credited as transported.
        if(moving==null||moving.insertedAt!=line.start.index||moving.locked||moving.lockedExternally)return 0;
        if(!moving.stack.is(Items.GRAVEL)&&!moving.stack.is(Items.RED_SAND))return 0;
        int n=PressShop.collect(line.discharge,0,out);
        if(n>0)line.controller.notifyUpdate();
        return n;
    }
    private static boolean empty(IItemHandler inventory){
        for(int s=0;s<inventory.getSlots();s++)if(!inventory.getStackInSlot(s).isEmpty())return false;
        return true;
    }
    static boolean stone(Item item){
        return item==Items.COBBLESTONE||item==Items.GRANITE||item==Items.TERRACOTTA;
    }
    private static boolean recipe(ServerLevel w,ItemStack s,boolean wheels){
        var probe=new ItemStackHandler(1);
        probe.setStackInSlot(0,s.copyWithCount(1));
        var input=new RecipeWrapper(probe);
        if(!wheels)return AllRecipeTypes.MILLING.find(input,w).isPresent();
        // 6.0.10 CrushingWheelControllerBlockEntity.findRecipe checks CRUSHING then MILLING.
        return AllRecipeTypes.CRUSHING.find(input,w).isPresent()
            ||s.is(Items.COBBLESTONE)&&AllRecipeTypes.MILLING.find(input,w).isPresent();
    }
    static int charge(Item item,boolean wheels,boolean bulk,int available){
        if(available<=0)return 0;
        if(bulk&&item==Items.COBBLESTONE)return Math.min(available,wheels?32:4);
        // Keep ores with multiple possible drops on the original single-feed path.
        return stone(item)==wheels?0:1;
    }
    private static int load(ServerLevel w,BarrelBlockEntity in,IItemHandler machine,boolean wheels,boolean bulk){
        String key=wheels?"WheelCursor":"MillCursor";
        int size=in.getContainerSize();
        int start=Math.floorMod(in.getPersistentData().getInt(key),size);
        for(int i=0;i<size;i++){
            int slot=(start+i)%size;
            var s=in.getItem(slot);
            if(!PlantLogistics.plain(s)||!Plant.MILL.accepts(s.getItem()))continue;
            int n=charge(s.getItem(),wheels,bulk,s.getCount());
            if(n==0||!recipe(w,s,wheels))continue;
            // ProcessingInventory invokes its callback even for simulated inserts.
            // Insert once, then debit only what the real controller took.
            int accepted=n-machine.insertItem(0,s.copyWithCount(n),false).getCount();
            if(accepted<=0)return 0;
            if(in.removeItem(slot,accepted).getCount()!=accepted)throw new IllegalStateException("Changed mill input");
            in.getPersistentData().putInt(key,(slot+1)%size);in.setChanged();
            return accepted;
        }
        return 0;
    }

    private static Stats grind(ServerLevel w,Town t,int i,BarrelBlockEntity in,Container out,boolean belt){
        var pos=mill(t,i);
        if(!w.hasChunkAt(pos)||!(w.getBlockEntity(pos) instanceof MillstoneBlockEntity m)||m.getSpeed()==0)
            return new Stats(0,0,"石磨等待动力");
        Lane line=belt?lane(w,t,i):null;
        if(belt&&line==null)return new Stats(0,0,"检查传送带、轴与两端玻璃");
        int made=0;
        if(line!=null){
            made=unload(line,out);
            add(in,BELTED,made);
        }
        for(int slot=0;slot<m.outputInv.getSlots();slot++){
            if(m.outputInv.getStackInSlot(slot).isEmpty())continue;
            if(line!=null){
                if(!PressShop.transferOne(m.outputInv,slot,line.feed))break;
                m.setChanged();m.sendData();
                break;
            }
            int n=PressShop.collect(m.outputInv,slot,out);
            if(n==0)break;
            made+=n;m.setChanged();m.sendData();
        }
        if(!empty(m.outputInv))return new Stats(0,made,line==null?"石磨等空仓":"石磨等皮带空位");
        int used=0;
        if(m.inputInv.getStackInSlot(0).isEmpty()){
            used=load(w,in,m.inputInv,false,t.plots.get(i).stage==3);
            if(used>0){m.setChanged();m.sendData();}
        }
        return new Stats(used,made,m.inputInv.getStackInSlot(0).isEmpty()?"石磨待料":"石磨运转中");
    }

    private static Stats wheels(ServerLevel w,Town t,int i,BarrelBlockEntity in,Container out){
        var pos=at(t,i,17,3,1);
        if(!w.hasChunkAt(pos)||!(w.getBlockEntity(pos) instanceof CrushingWheelControllerBlockEntity c)
            ||!(w.getBlockEntity(pos.below()) instanceof DepotBlockEntity depot))
            return new Stats(0,0,"检查双轮与下方置物台");
        var surface=w.getCapability(Capabilities.ItemHandler.BLOCK,depot.getBlockPos(),Direction.UP);
        if(surface==null)return new Stats(0,0,"检查粉碎出料台");
        var tag=in.getPersistentData();
        int made=0;
        // Create sends drops to the depot one type at a time. A full depot retains
        // all later results in the controller; never read or replace its output slots.
        if(tag.getBoolean(WAIT)){
            made=PressShop.collect(surface,0,out);
            add(in,CRUSHED,made);
            if(!c.isOccupied()&&empty(surface)){tag.remove(WAIT);in.setChanged();}
        }
        if(!empty(surface))return new Stats(0,made,"粉碎出料台积货");
        var state=c.getBlockState();
        if(!state.getValue(CrushingWheelControllerBlock.VALID)||c.crushingspeed<=0)
            return new Stats(0,made,"双轮等待对转");
        if(state.getValue(FACING)!=Direction.DOWN)return new Stats(0,made,"粉碎轮反向，请反转动力");
        if(c.isOccupied())return new Stats(0,made,"双轮粉碎中");
        int used=load(w,in,c.inventory,true,t.plots.get(i).stage==3);
        if(used>0){
            tag.putBoolean(WAIT,true);add(in,FED,used);
            c.setChanged();c.sendData();
        }
        return new Stats(used,made,used==0?"双轮待料":"双轮进料");
    }

    static Stats tick(ServerLevel w,Town t,int i,BarrelBlockEntity in,Container out){
        var lot=t.plots.get(i);
        if(lot==null||lot.pending()||in==out||in.isRemoved()||in.getPersistentData().getBoolean("PlantOff")
            ||!w.getServer().isSameThread())return new Stats(0,0,"停工");
        var a=grind(w,t,i,in,out,lot.stage>=2);
        if(lot.stage==1)return a;
        var bin=UnionFlow.wheelOutlet(w,t,i,out);
        if(bin==null)return new Stats(a.used,a.made,"检查粉碎轮回料桶");
        var b=wheels(w,t,i,in,bin);
        return new Stats(a.used+b.used,a.made+b.made,a.state+" · "+b.state);
    }
}
