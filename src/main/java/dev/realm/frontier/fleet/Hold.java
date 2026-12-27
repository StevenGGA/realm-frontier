package dev.realm.frontier.fleet;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

final class Hold {
    private Hold(){}
    private static final String BURN="RealmBurnV1";
    static int unit(Hulls.Design d){
        return switch(d.id()){case "lu_ying"->600;case "chi_yan"->400;default->200;};
    }
    static boolean fuel(ItemStack stack){
        return (stack.is(Items.COAL)||stack.is(Items.CHARCOAL))&&stack.getComponentsPatch().isEmpty();
    }
    static BarrelBlockEntity bin(ServerLevel w,BlockPos b){
        return w.hasChunkAt(b)&&w.getBlockEntity(b) instanceof BarrelBlockEntity box
            &&!box.isRemoved()&&box.getLootTable()==null?box:null;
    }
    static int remaining(BlockEntity be,Hulls.Design d){
        return Math.clamp(be.getPersistentData().getInt(BURN),0,unit(d));
    }
    static int seconds(ServerLevel w,BlockPos origin,Hulls.Design d,BlockEntity be){
        int ticks=remaining(be,d);
        for(var loc:new BlockPos[]{d.fuelLeft(),d.fuelRight()}){
            var box=bin(w,origin.offset(loc));
            if(box!=null)for(int i=0;i<box.getContainerSize();i++){
                var stack=box.getItem(i);
                if(fuel(stack))ticks+=unit(d)*stack.getCount();
            }
        }
        return (ticks+19)/20;
    }
    static boolean power(ServerLevel w,BlockPos origin,Hulls.Design d,BlockEntity be){
        int ticks=remaining(be,d);
        if(ticks==0){
            outer:for(var loc:new BlockPos[]{d.fuelLeft(),d.fuelRight()}){
                var box=bin(w,origin.offset(loc));
                if(box==null)continue;
                for(int i=0;i<box.getContainerSize();i++)if(fuel(box.getItem(i))){
                    if(!box.removeItem(i,1).isEmpty()){box.setChanged();ticks=unit(d);break outer;}
                }
            }
        }
        if(ticks==0)return false;
        be.getPersistentData().putInt(BURN,ticks-1);
        be.setChanged();
        return true;
    }
}
