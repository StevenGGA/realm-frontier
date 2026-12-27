package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static dev.realm.frontier.city.PlantMachines.*;
import static dev.realm.frontier.city.TownBook.Town;

/** A fan blows through the actual catalyst. Only the depot capabilities touch stacks, never a recipe roll. */
final class WindShop {
    record Stats(int used,int made,String state){}
    static final String MODE="WindMode";
    static void layout(Plan a){
        for(int x:new int[]{0,17}){
            int tier=x==0?1:2;
            a.add(tier,x,1,-2,shaft(Direction.Axis.Y));
            a.add(tier,x,2,-2,gear(Direction.Axis.Z));
            for(int s:new int[]{1,-1}){
                if(x==0&&s<0)continue;
                a.add(tier,x+s,2,-2,AllBlocks.ENCASED_FAN.getDefaultState().setValue(FACING,s>0?Direction.EAST:Direction.WEST));
                a.add(tier,x+2*s,1,-2,Blocks.POLISHED_BLACKSTONE);
                a.add(tier,x+3*s,1,-2,Blocks.POLISHED_ANDESITE);
                a.add(tier,x+4*s,1,-2,AllBlocks.DEPOT.get());
                a.add(tier,x+5*s,2,-2,Blocks.GLASS);
                a.add(tier,x+3*s,2,-2,Blocks.IRON_BARS);
                for(int z:new int[]{-3,-1})a.add(tier,x+2*s,2,z,Blocks.GLASS);
                a.add(tier,x+2*s,3,-2,Blocks.GLASS);
                a.add(tier,x+2*s,2,-2,x==0?Blocks.WATER:s>0?Blocks.LAVA:Blocks.SOUL_CAMPFIRE);
            }
        }
    }
    /** The upper pair of wet stations on each wing belongs only to a tiered union.
     * Two successive through-gearboxes restore the lower fan bank's rotational sign.
     * All trays, catalysts and shafts are included in the actual third-stage bill. */
    static void extra(Plan a){
        for(int x:new int[]{0,17}){
            a.add(3,x,3,-2,gear(Direction.Axis.X));
            a.add(3,x,4,-2,shaft(Direction.Axis.Y));
            a.add(3,x,5,-2,gear(Direction.Axis.Z));
            for(int s:new int[]{-1,1}){
                a.add(3,x+s,5,-2,AllBlocks.ENCASED_FAN.getDefaultState().setValue(FACING,s>0?Direction.EAST:Direction.WEST));
                a.add(3,x+2*s,4,-2,Blocks.POLISHED_BLACKSTONE);
                a.add(3,x+3*s,4,-2,Blocks.POLISHED_ANDESITE);
                a.add(3,x+4*s,4,-2,AllBlocks.DEPOT.get());
                a.add(3,x+5*s,5,-2,Blocks.GLASS);
                a.add(3,x+3*s,5,-2,Blocks.IRON_BARS);
                for(int z:new int[]{-3,-1})a.add(3,x+2*s,5,z,Blocks.GLASS);
                a.add(3,x+2*s,6,-2,Blocks.GLASS);
                a.add(3,x+2*s,5,-2,Blocks.WATER);
            }
        }
    }
    // One normal Create fan cycle handles at most 16 pieces. Keep the rest in the
    // input barrel for another free tray. A short last delivery must still drain.
    static int waterBatch(int available,long age){
        return available>=16?16:age>=80?Math.max(0,available):0;
    }
    private static final String WAIT="WindGravelSince";
    private static int gravel(BarrelBlockEntity in,long now){
        int available=PressShop.stock(in,Items.GRAVEL);
        var d=in.getPersistentData();
        if(!d.contains(WAIT)||d.getLong(WAIT)>now){d.putLong(WAIT,now);in.setChanged();}
        return waterBatch(available,now-d.getLong(WAIT));
    }
    private static int line(Item item,int mode,boolean wing){
        if(item==Items.SAND)return !wing?0:mode==1?1:mode==2?2:0;
        if(item==Items.CLAY)return 1;
        if(item==Items.GRAVEL||item==Items.RED_SAND||item==Items.SOUL_SAND)return 0;
        return wing&&mode!=3?1:0;
    }
    static Stats tick(ServerLevel w,Town t,int i,BarrelBlockEntity in,Container out){
        int used=0,made=0,streams=0;
        int stage=t.plots.get(i).stage;
        boolean wing=stage>=2,parallel=stage==3&&UnionFlow.tiered(t,i);
        int mode=in.getPersistentData().getInt(MODE);
        for(int k=0;k<(parallel?7:wing?3:1);k++){
            boolean upper=k>=3;
            int x=k==0||k==3||k==4?0:17,s=k==2||k==4||k==6?-1:1,y=upper?5:2;
            var fp=at(t,i,x+s,y,-2);var dp=at(t,i,x+4*s,y-1,-2);
            if(!w.hasChunkAt(fp)||!w.hasChunkAt(dp))continue;
            if(!(w.getBlockEntity(fp) instanceof EncasedFanBlockEntity fan)||fan.getSpeed()==0||
                    fan.getAirFlowDirection()!=fan.getAirflowOriginSide()||!AllBlocks.DEPOT.has(w.getBlockState(dp)))continue;
            var inv=w.getCapability(Capabilities.ItemHandler.BLOCK,dp,Direction.UP);
            if(inv==null)continue;
            streams++;
            boolean empty=true;
            for(int j=0;j<inv.getSlots();j++){
                ItemStack stack=inv.getStackInSlot(j);
                if(stack.isEmpty())continue;
                if(j==0&&Plant.WASH.accepts(stack.getItem())&&!(k==2&&stack.is(Items.SOUL_SAND))){empty=false;continue;}
                var product=stack.getItem();
                int n=PressShop.collect(inv,j,out);
                if(n>0){
                    IndustrialTech.observe(w,t,product);
                    var d=in.getPersistentData();
                    d.putInt("FanGoods"+k,d.getInt("FanGoods"+k)+n);
                    if(product==Items.IRON_NUGGET)d.putInt("WashedIron",d.getInt("WashedIron")+n);
                    made+=n;
                }
                if(!inv.getStackInSlot(j).isEmpty())empty=false;
            }
            if(!empty)continue;
            for(int j=0;j<in.getContainerSize();j++){
                var stack=in.getItem(j);
                if(!PlantLogistics.plain(stack)||!Plant.WASH.accepts(stack.getItem()))continue;
                if(upper?!stack.is(Items.GRAVEL):line(stack.getItem(),mode,wing)!=k)continue;
                boolean bulk=stage==3&&stack.is(Items.GRAVEL);
                int requested=bulk?gravel(in,w.getGameTime()):Math.min(16,stack.getCount());
                if(requested==0)continue;
                IndustrialTech.observe(w,t,stack.getItem());
                int n=PressShop.feed(in,stack.getItem(),requested,inv,0);
                if(n>0){
                    if(bulk){in.getPersistentData().remove(WAIT);in.setChanged();}
                    used+=n;break;
                }
            }
        }
        return new Stats(used,made,streams==0?"检查风向 · 手柄反向时改用另一方向":"运行风道 "+streams+" · 原生置物台处理");
    }
}
