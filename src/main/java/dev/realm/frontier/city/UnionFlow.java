package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.belt.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static dev.realm.frontier.city.PlantMachines.*;
import static dev.realm.frontier.city.TownBook.*;

/** The native belt inventory owns items in transit. The ledger never generates outputs. */
final class UnionFlow {
    static boolean tiered(Town t,int k){
        var s=t.charter.at(k);return s!=null&&s.union()&&s.terraces;
    }
    static int lift(Town t,int k){
        if(!tiered(t,k))return 0;
        var ids=t.charter.at(k).chain();
        for(int i=0;i<ids.length;i++)if(ids[i]==k)return 12-i*3;
        return 0;
    }
    static int priority(Town t,int a,int b){
        if(tiered(t,a)&&t.charter.at(a)==t.charter.at(b)&&Math.abs(lift(t,a)-lift(t,b))==3)return 1;
        return 2;
    }
    static String foundation(ServerLevel w,Town t,int i,Plot p){
        var site=t.charter.at(i);
        if(!site.paid)return "先完成阶梯承台";
        var o=t.origin(i).above(lift(t,i)+site.raised);
        p.rise=site.raised;
        for(int x:new int[]{-2,2,15,19})for(int z:new int[]{-3,3}){
            var at=o.offset(x,0,z);
            if(!Works.free(w,at)||w.getBlockState(at).getCollisionShape(w,at).isEmpty())
                return "检查承台与支座 · "+at.toShortString();
        }
        return null;
    }
    private static final int Z=5,Y=2;
    static void layout(Plant type,PlantMachines.Plan a){
        if(type!=Plant.QUARRY&&type!=Plant.POWER&&type!=Plant.MILL&&type!=Plant.PACK)return;
        boolean raw=type!=Plant.POWER;
        int axle=raw?17:0,head=type==Plant.PACK?13:raw?20:-3,dir=Integer.signum(head-axle);
        int lo=raw?4:-3,hi=raw?head:14;
        for(int x=axle+dir;x!=head;x+=dir)a.add(3,x,Y,0,shaft(Direction.Axis.X));
        a.add(3,head,Y,0,gear(Direction.Axis.Y));
        for(int z=1;z<Z;z++)a.add(3,head,Y,z,raw&&z==2?gear(Direction.Axis.X):shaft(Direction.Axis.Z));
        for(int x=lo;x<=hi;x++){
            var part=x==lo?BeltPart.START:x==hi?BeltPart.END:BeltPart.MIDDLE;
            a.add(3,x,Y,Z,AllBlocks.BELT.getDefaultState().setValue(HORIZONTAL_FACING,Direction.EAST)
               .setValue(BeltBlock.SLOPE,BeltSlope.HORIZONTAL).setValue(BeltBlock.PART,part));
            if(x==lo||x==hi||(x-lo)%4==0)a.add(3,x,1,Z,Blocks.POLISHED_ANDESITE);
        }
        for(int x:new int[]{lo-1,hi+1})a.add(3,x,Y,Z,Blocks.GLASS);
        a.add(3,hi,1,4,Blocks.BARREL.defaultBlockState().setValue(FACING,Direction.SOUTH));
    }
    static Container source(ServerLevel w,Town t,int i,Container export){
        if(!tiered(t,i))return export;
        var bin=PlantLogistics.barrel(w,t,at(t,i,20,1,4));
        if(bin==null)return null;
        carry(w,t,i,4,20,bin,export,"RawBelt");
        return bin;
    }
    static Container plateOutlet(ServerLevel w,Town t,int i,Container export){
        return returnBelt(w,t,i,export,13,"PlateBelt");
    }
    static Container wheelOutlet(ServerLevel w,Town t,int i,Container export){
        return returnBelt(w,t,i,export,20,"WheelBelt");
    }
    private static Container returnBelt(ServerLevel w,Town t,int i,Container export,int end,String name){
        if(!tiered(t,i)||t.plots.get(i).stage!=3)return export;
        var bin=PlantLogistics.barrel(w,t,at(t,i,end,1,4));
        if(bin!=null)carry(w,t,i,4,end,bin,export,name);
        return bin;
    }
    static void receive(ServerLevel w,Town t,int i,BarrelBlockEntity in){
        if(!tiered(t,i)){CentralStores.deposit(w,t,i,in);return;}
        var bin=PlantLogistics.barrel(w,t,at(t,i,14,1,4));
        if(bin!=null){
            carry(w,t,i,-3,14,in,bin,"OutputBelt");
            CentralStores.deposit(w,t,i,bin);
        }
    }
    private static void carry(ServerLevel w,Town t,int i,int lo,int hi,BarrelBlockEntity from,Container to,String key){
        if(!(w.getBlockEntity(at(t,i,lo,Y,Z)) instanceof BeltBlockEntity a)
            ||!(w.getBlockEntity(at(t,i,hi,Y,Z)) instanceof BeltBlockEntity b)||!a.isController()||b.getControllerBE()!=a
            ||a.getSpeed()==0||a.beltLength!=hi-lo+1||b.index!=hi-lo
            ||!w.getBlockState(at(t,i,lo-1,Y,Z)).is(Blocks.GLASS)||!w.getBlockState(at(t,i,hi+1,Y,Z)).is(Blocks.GLASS))return;
        boolean forward=a.getMovementFacing()==Direction.EAST;
        if(forward!=(lo<0))return; // Only accept the two physical endpoints of this line.
        var first=forward?a:b;var last=forward?b:a;
        var take=w.getCapability(Capabilities.ItemHandler.BLOCK,last.getBlockPos(),Direction.UP);
        var feed=w.getCapability(Capabilities.ItemHandler.BLOCK,first.getBlockPos(),Direction.UP);
        if(take==null||feed==null)return;
        var carried=a.getInventory().getStackAtOffset(last.index);
        if(carried!=null&&carried.insertedAt==first.index&&!carried.locked&&!carried.lockedExternally){
            int moved=PressShop.collect(take,0,to);
            if(moved>0){
                var tag=from.getPersistentData();tag.putInt(key,tag.getInt(key)+moved);
                tag.putInt(key+"Dx",forward?1:-1);from.setChanged();a.notifyUpdate();
            }
        }
        for(int n=0;n<from.getContainerSize();n++){
            var stack=from.getItem(n);if(!PlantLogistics.plain(stack))continue;
            if(PressShop.feed(from,stack.getItem(),Math.min(16,stack.getCount()),feed,0)>0)a.notifyUpdate();
            break;
        }
    }
}
