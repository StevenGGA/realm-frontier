package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.*;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.MotorEntity;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static dev.realm.frontier.city.TownBook.*;
import static dev.realm.frontier.city.Plant.*;

final class PlantMachines {
    private PlantMachines(){}
    static BlockPos at(Town t,int i,int x,int y,int z){return PlantBuilding.at(t,i,t.plots.get(i),x,y,z);}
    static boolean foundry(Town t,int i){var p=t.plots.get(i);return p!=null&&p.plant==Plant.IRONWORKS;}
    static BlockPos input(Town t,int i){return foundry(t,i)?at(t,i,6,5,4):at(t,i,-4,1,3);}
    static BlockPos output(Town t,int i){return foundry(t,i)?at(t,i,19,2,8):at(t,i,4,1,3);}
    static BlockPos drive(Town t,int i){return foundry(t,i)?at(t,i,9,3,6):at(t,i,1,2,0);}
    static BlockPos engine(Town t,int i){return foundry(t,i)?at(t,i,9,3,5):at(t,i,0,0,-2);}
    static BlockPos mill(Town t,int i){return at(t,i,0,2,-2);}
    static boolean ready(ServerLevel w,Town t,int i){
        if(!PlantBuilding.working(w,t,i))return false;
        var b=PlantLogistics.barrel(w,t,input(t,i));
        return b!=null&&!b.getPersistentData().getBoolean("PlantOff")&&PlantLogistics.barrel(w,t,output(t,i))!=null;
    }
    static boolean movable(BlockState a,BlockState b){
        if(a.getBlock()!=b.getBlock())return false;
        if(a.getBlock() instanceof BeltBlock)return a.getValue(BeltBlock.PART)==b.getValue(BeltBlock.PART)
            &&a.getValue(HORIZONTAL_FACING)==b.getValue(HORIZONTAL_FACING)&&a.getValue(BeltBlock.SLOPE)==b.getValue(BeltBlock.SLOPE);
        return false;
    }
    record Plan(Map<BlockPos,BlockState> out,Map<Item,Integer> cost,int stage){
        void add(int tier,int x,int y,int z,BlockState state){
            if(stage<tier)return;
            var pos=new BlockPos(x,y,z);
            if(out.putIfAbsent(pos,state)!=null)throw new IllegalStateException("fixture overlap "+pos);
            if(stage!=tier)return;
            if(state.getBlock() instanceof BeltBlock){
                var part=state.getValue(BeltBlock.PART);
                if(part==BeltPart.START)cost.merge(AllItems.BELT_CONNECTOR.get(),1,Integer::sum);
                if(part!=BeltPart.MIDDLE)cost.merge(AllBlocks.SHAFT.asItem(),1,Integer::sum);
                return;
            }
            Item item=state.getBlock().asItem();
            if(AllBlocks.GEARBOX.has(state)&&state.getValue(AXIS)!=Direction.Axis.Y)item=AllItems.VERTICAL_GEARBOX.get();
            if(state.is(Blocks.LAVA))item=Items.LAVA_BUCKET;
            if(state.is(Blocks.WATER))item=Items.WATER_BUCKET;
            if(state.hasProperty(WATERLOGGED)&&state.getValue(WATERLOGGED))cost.merge(Items.WATER_BUCKET,1,Integer::sum);
            if(item==Items.AIR)throw new IllegalArgumentException("no item "+state);
            cost.merge(item,1,Integer::sum);
        }
        void add(int tier,int x,int y,int z,Block block){add(tier,x,y,z,block.defaultBlockState());}
    }
    static BlockState shaft(Direction.Axis axis){return AllBlocks.SHAFT.getDefaultState().setValue(AXIS,axis);}
    static BlockState gear(Direction.Axis axis){return AllBlocks.GEARBOX.getDefaultState().setValue(AXIS,axis);}
    private static void tower(Plan a,int x,int min){
        a.add(min,x,0,0,gear(Direction.Axis.X));
        a.add(min,x,0,-1,shaft(Direction.Axis.Z));
        a.add(min,x,0,-2,gear(Direction.Axis.X));
        for(int y=1;y<=11;y++)a.add(y<=2?min:2,x,y,0,y==2?gear(Direction.Axis.Z):shaft(Direction.Axis.Y));
        a.add(2,x,12,0,AllBlocks.CHAIN_CONVEYOR.get());
    }
    static void layout(Town t,int i,Plot p,int stage,Map<BlockPos,BlockState> out,Map<Item,Integer> cost){
        Plan a=new Plan(out,cost,stage);
        for(int s:new int[]{-1,1}){
            a.add(1,s*4,1,3,Blocks.BARREL.defaultBlockState().setValue(FACING,Direction.SOUTH));
            a.add(1,s*4,1,4,s<0?Blocks.BLUE_CONCRETE:Blocks.ORANGE_CONCRETE);
            a.add(3,s*4,1,2,AllBlocks.PACKAGER.getDefaultState().setValue(FACING,Direction.NORTH));
        }
        a.add(2,4,2,3,Blocks.HOPPER);
        tower(a,0,1);tower(a,17,2);
        a.add(3,0,8,1,Blocks.IRON_BLOCK);
        a.add(3,0,9,1,AllBlocks.PACKAGE_FROGPORT.get());
        if(p.plant==Plant.POWER){
            a.add(1,1,2,0,Frontier.MOTOR.get().defaultBlockState().setValue(HORIZONTAL_FACING,Direction.WEST));
            a.add(1,1,1,0,Blocks.POLISHED_ANDESITE);
            a.add(1,0,1,-2,shaft(Direction.Axis.Y));
            a.add(1,0,2,-2,AllBlocks.LARGE_COGWHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Y));
            a.add(2,17,1,-2,shaft(Direction.Axis.Y));
            a.add(2,17,2,-2,AllBlocks.LARGE_COGWHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Y));
            for(int x:new int[]{14,20}){
                a.add(2,x,1,-2,Blocks.WAXED_CHISELED_COPPER);a.add(2,x,2,-2,Blocks.LIGHTNING_ROD);
            }
            if(stage==3)for(var pos:CentralStores.footprint(UnionFlow.tiered(t,i)))
                a.add(3,pos.getX(),pos.getY(),pos.getZ(),AllBlocks.ITEM_VAULT.getDefaultState().setValue(HORIZONTAL_AXIS,Direction.Axis.X));
        }else a.add(1,1,2,0,AllBlocks.HAND_CRANK.getDefaultState().setValue(FACING,Direction.EAST));
        switch(p.plant){
            case MILL -> MillShop.layout(a);
            case WASH -> {
                WindShop.layout(a);
                if(stage==3&&UnionFlow.tiered(t,i))WindShop.extra(a);
            }
            case PACK -> PressShop.layout(a,UnionFlow.tiered(t,i));
            case QUARRY -> {
                for(int x:new int[]{0,17}){
                    int tier=x==0?1:2;
                    a.add(tier,x,1,-2,shaft(Direction.Axis.Y));
                    a.add(tier,x,2,-2,AllBlocks.LARGE_COGWHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Y));
                    a.add(tier,x+2,1,-2,Blocks.COBBLESTONE);a.add(tier,x+3,1,-2,Blocks.ANDESITE);
                    a.add(tier,x+3,2,-2,Blocks.TUFF);a.add(tier,x+2,2,-2,Blocks.POLISHED_ANDESITE);
                    a.add(tier,x+2,3,-2,Blocks.LANTERN);
                }
            }
            default -> {}
        }
    }
    static int rpm(ServerLevel w,Town t,int i){
        BlockPos b=engine(t,i);
        return w.hasChunkAt(b)&&w.getBlockEntity(b) instanceof KineticBlockEntity k?(int)Math.abs(k.getSpeed()):0;
    }
    static int ratio(int stage){return stage>=3?8:stage==2?4:1;}
    static int count(BarrelBlockEntity box){return box.getPersistentData().getInt("PlantCount");}
    static int taken(BarrelBlockEntity box){return box.getPersistentData().getInt("PlantTaken");}
    static String state(BarrelBlockEntity b){return b.getPersistentData().getString("PlantState");}
    private static void record(BarrelBlockEntity box,String message,int used,int made){
        var d=box.getPersistentData();
        if(used==0&&made==0&&state(box).equals(message))return;
        d.putString("PlantState",message);d.putInt("PlantCount",count(box)+made);
        d.putInt("PlantTaken",taken(box)+used);box.setChanged();
    }
    static int sourceBatch(int tier,int rate,int waiting){
        // The tier-two hopper holds four pieces in service. A tier-three outlet can
        // stage two stacks across the local belt buffer, including side products.
        int room=tier==1?1:tier==2?Math.min(2,4-waiting):Math.min(16,128-waiting);
        return Math.max(0,Math.min(rate,room));
    }
    static void tick(ServerLevel w,Town t,int i,long now){
        Plot p=t.plots.get(i);
        if(!ready(w,t,i))return;
        var in=(BarrelBlockEntity)w.getBlockEntity(input(t,i));
        var export=(BarrelBlockEntity)w.getBlockEntity(output(t,i));
        Container out=export;
        if(p.stage>=2){
            if(!(w.getBlockEntity(output(t,i).above()) instanceof HopperBlockEntity h))return;
            // Stage three discharges into the real barrel behind its packager.
            // The old hopper remains live and drains any stock from the upgrade.
            if(p.stage==2)out=h;
        }
        int speed=rpm(w,t,i);
        if(p.plant==Plant.POWER){
            if(w.getBlockEntity(drive(t,i)) instanceof MotorEntity m&&m.runningStation())m.gear(t.owner,ratio(p.stage));
            if(p.stage>=3&&speed>0)UnionFlow.receive(w,t,i,in);
            record(in,speed==0?"等待正转晶核或检查应力过载":"向链网供能 · "+speed+" RPM",0,0);return;
        }
        if(!NativeStaff.ready(w,t,i)){record(in,"派驻工人未到岗 · 查看工厂派驻",0,0);return;}
        if(speed==0&&(p.plant!=QUARRY||p.stage>=2)){
            record(in,p.stage==1?"按住主轴手柄，手动驱动":"动力中断 · 检查动力总厂与链轮",0,0);return;
        }
        if(p.plant==QUARRY&&p.stage==3){
            out=UnionFlow.source(w,t,i,out);
            if(out==null){record(in,"检查高架原料带起点的木桶与归属",0,0);return;}
        }
        switch(p.plant){
            case MILL -> {var s=MillShop.tick(w,t,i,in,out);record(in,s.state(),s.used(),s.made());}
            case PACK -> {var s=PressShop.tick(w,t,i,in,out);record(in,s.state(),s.used(),s.made());}
            case WASH -> {var s=WindShop.tick(w,t,i,in,out);record(in,s.state(),s.used(),s.made());}
            case QUARRY -> {
                if(now%20!=0||speed==0&&now%80!=0)return;
                int backlog=0;
                if(p.stage>=2)for(int slot=0;slot<out.getContainerSize();slot++)backlog+=out.getItem(slot).getCount();
                int n=sourceBatch(p.stage,Math.max(1,speed/8),backlog);
                if(n==0){record(in,p.stage==3?"等待出料缓存腾空":"等待漏斗排料",0,0);return;}
                var data=in.getPersistentData();
                Item rock=data.contains("Sample")?item(data.getString("Sample")):Quarry.draw(w,t.spot(i));
                if(rock==Items.AIR){data.remove("Sample");in.setChanged();return;}
                if(!Works.tradeBundle(out,Map.of(),List.of(new ItemStack(rock,n)))){
                    data.putString("Sample",BuiltInRegistries.ITEM.getKey(rock).toString());record(in,"出口已满",0,0);return;
                }
                data.remove("Sample");record(in,"开采 "+rock.getDescription().getString()+" ×"+n,0,n);
                var pos=at(t,i,2,3,-2);w.sendParticles(ParticleTypes.POOF,pos.getX()+.5,pos.getY()+.6,pos.getZ()+.5,5,.2,.2,.2,.04);
            }
            default -> {}
        }
        for(Container box:new Container[]{out,in})for(int k=0;k<box.getContainerSize();k++){
            var s=box.getItem(k);
            if(!s.isEmpty())IndustrialTech.observe(w,t,s.getItem());
        }
    }
}
