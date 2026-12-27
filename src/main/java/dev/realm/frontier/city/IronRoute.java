package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.logistics.funnel.BeltFunnelBlock;
import com.simibubi.create.content.processing.basin.BasinBlock;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import static dev.realm.frontier.city.PlantMachines.at;
import static dev.realm.frontier.city.TownBook.Town;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED;

/** Assembly and commissioning only. Create owns the entire material path, including
 * the belt hand-offs, sorting, processing times, output buffers and back pressure. */
final class IronRoute {
    private IronRoute(){}
    private final Map<BlockPos,BlockState> parts=new LinkedHashMap<>();
    private void put(int x,int y,int z,BlockState state){
        var pos=new BlockPos(x,y,z);
        if(parts.putIfAbsent(pos,state)!=null)throw new IllegalStateException("Iron route overlap "+pos);
    }
    private void put(int x,int y,int z,Block block){put(x,y,z,block.defaultBlockState());}
    private void barrel(int x,int y,int z){
        put(x,y,z,Blocks.BARREL.defaultBlockState().setValue(FACING,SOUTH));
    }
    private void sorter(int x,int y,int z){
        // SmartChuteBlock defaults to POWERED=true when not placed by a player.
        put(x,y,z,AllBlocks.SMART_CHUTE.getDefaultState().setValue(POWERED,false));
    }
    private void funnel(int x,int y,int z,Direction side,BeltFunnelBlock.Shape shape){
        put(x,y,z,AllBlocks.BRASS_BELT_FUNNEL.getDefaultState().setValue(HORIZONTAL_FACING,side)
            .setValue(BeltFunnelBlock.SHAPE,shape).setValue(POWERED,false));
    }
    private void belt(int x,int y,int z,Direction travel,int rise,int length){
        var slope=rise>0?BeltSlope.UPWARD:rise<0?BeltSlope.DOWNWARD:BeltSlope.HORIZONTAL;
        var state=AllBlocks.BELT.getDefaultState().setValue(HORIZONTAL_FACING,travel).setValue(BeltBlock.SLOPE,slope);
        for(int j=0;j<length;j++){
            var part=j==0?BeltPart.START:j==length-1?BeltPart.END:BeltPart.MIDDLE;
            put(x+travel.getStepX()*j,y+rise*j,z+travel.getStepZ()*j,state.setValue(BeltBlock.PART,part));
        }
    }

    /** Build downstream first. Never place a belt funnel before its support or a
     * liquid before all six sides of its channel have been assembled. */
    static Map<BlockPos,BlockState> layout(){
        var a=new IronRoute();
        a.put(19,1,8,Blocks.GLASS);
        a.barrel(19,2,8);
        a.belt(19,1,5,SOUTH,0,3);
        a.funnel(19,2,7,NORTH,BeltFunnelBlock.Shape.RETRACTED);
        a.belt(19,4,1,SOUTH,-1,4);
        a.belt(19,4,-3,SOUTH,0,4);
        a.sorter(19,5,-3);
        a.put(19,6,-3,AllBlocks.DEPOT.get());
        var ram=AllBlocks.MECHANICAL_PRESS.getDefaultState().setValue(HORIZONTAL_FACING,SOUTH);
        a.put(19,8,-3,ram);
        // The basin's east spout needs an empty (19,7,-3) directly above the plate depot.
        a.put(18,7,-3,AllBlocks.BASIN.getDefaultState().setValue(BasinBlock.FACING,EAST));
        a.put(18,9,-3,ram);
        a.belt(11,7,-3,EAST,0,7);
        a.sorter(11,8,-3);

        a.barrel(11,2,-2);
        for(int y=3;y<=7;y++)a.put(11,y,-2,AllBlocks.CHUTE.get());
        a.put(11,8,-2,AllBlocks.DEPOT.get());
        a.put(11,9,-3,AllBlocks.DEPOT.get());
        a.funnel(11,9,-2,SOUTH,BeltFunnelBlock.Shape.PUSHING);
        a.put(11,9,-6,Blocks.GLASS);
        a.put(10,10,-6,Blocks.GLASS);
        a.put(12,10,-6,Blocks.GLASS);
        a.put(11,11,-6,Blocks.GLASS);
        a.put(11,10,-5,Blocks.IRON_BARS);
        a.put(11,10,-7,AllBlocks.ENCASED_FAN.getDefaultState().setValue(FACING,SOUTH));
        a.put(11,10,-6,Blocks.WATER);

        a.belt(-6,9,-3,EAST,0,17);
        a.belt(-6,9,4,NORTH,0,7);
        a.sorter(-6,10,4);
        a.put(-6,11,4,AllBlocks.MILLSTONE.get());
        a.belt(3,3,4,WEST,1,9);
        a.belt(6,3,4,WEST,0,3);
        a.sorter(6,4,4);
        a.barrel(6,5,4);
        return a.parts;
    }

    private static boolean fail(ServerLevel w,int tile,BlockPos pos,String issue){
        var state=w.hasChunkAt(pos)?w.getBlockState(pos).toString():"unloaded";
        System.out.println("REALM_IRON_TUNE tile="+tile+" pos="+pos.toShortString()+" state="+state+" issue="+issue);
        return false;
    }
    private static boolean filter(ServerLevel w,int tile,BlockPos pos,Item item,int amount,boolean upTo){
        var f=BlockEntityBehaviour.get(w,pos,FilteringBehaviour.TYPE);
        if(f==null||!f.isActive())return fail(w,tile,pos,"filter missing or inactive");
        if(!f.getFilter().is(item)||f.getAmount()!=amount||f.upTo!=upTo){
            // setFilter also resets the native inventory tracker and syncs the BE.
            f.count=amount;f.upTo=upTo;
            if(!f.setFilter(new ItemStack(item)))return fail(w,tile,pos,"filter rejected "+item);
        }
        var other=item==Items.GRAVEL?Items.COBBLESTONE:Items.GRAVEL;
        if(!f.getFilter().is(item)||f.getAmount()!=amount||f.upTo!=upTo||!f.test(new ItemStack(item))
            ||f.test(new ItemStack(other))||!upTo&&!f.isCountVisible())
            return fail(w,tile,pos,"expected="+item+" actual="+f.getFilter()+" amount="+f.getAmount()
                +" upTo="+f.upTo+" visible="+f.isCountVisible());
        return true;
    }
    private static boolean chute(ServerLevel w,int i,BlockPos pos,Item item,int amount,boolean upTo){
        if(!w.hasChunkAt(pos)||!AllBlocks.SMART_CHUTE.has(w.getBlockState(pos))||w.getBlockState(pos).getValue(POWERED))
            return fail(w,i,pos,"expected unlocked smart chute");
        return filter(w,i,pos,item,amount,upTo);
    }
    private static boolean mouth(ServerLevel w,int i,BlockPos pos,Direction face,BeltFunnelBlock.Shape shape,Item item){
        if(!w.hasChunkAt(pos))return fail(w,i,pos,"unloaded funnel");
        var state=w.getBlockState(pos);
        if(!AllBlocks.BRASS_BELT_FUNNEL.has(state)||state.getValue(POWERED)||state.getValue(HORIZONTAL_FACING)!=face
            ||state.getValue(BeltFunnelBlock.SHAPE)!=shape||!BeltFunnelBlock.isOnValidBelt(state,w,pos))
            return fail(w,i,pos,"expected unlocked brass funnel "+face+" "+shape+" on belt/depot");
        return filter(w,i,pos,item,64,true);
    }
    private static boolean spout(ServerLevel w,int i,BlockPos pos,Direction east){
        var target=pos.relative(east).below();
        if(!w.hasChunkAt(pos)||!w.hasChunkAt(target)||!(w.getBlockEntity(pos) instanceof BasinBlockEntity basin))
            return fail(w,i,pos,"missing basin or unloaded outlet");
        if(!AllBlocks.DEPOT.has(w.getBlockState(target))||!BasinBlock.canOutputTo(w,pos,east))
            return fail(w,i,target,"expected reachable plate depot with empty block overhead");
        if(!filter(w,i,pos,Items.IRON_INGOT,64,true))return false;
        if(w.getBlockState(pos).getValue(BasinBlock.FACING)!=east){
            basin.onWrenched(east);
            basin.notifyUpdate();
        }
        return w.getBlockState(pos).getValue(BasinBlock.FACING)==east||fail(w,i,pos,"basin outlet expected "+east);
    }

    /** Called by the server after assembly. A retry repairs only missing settings.
     * Do not call this on ordinary production ticks or overwrite player adjustments. */
    static boolean tune(ServerLevel w,Town t,int tile){
        if(!w.getServer().isSameThread()||!t.plots.containsKey(tile))return false;
        var sheet=AllItems.IRON_SHEET.get();
        // Resolve directions from the same rotated points as the building plan.
        var origin=at(t,tile,0,0,0);
        var dx=at(t,tile,1,0,0).subtract(origin);
        var east=Direction.getNearest(dx.getX(),dx.getY(),dx.getZ());
        var south=east.getClockWise();
        // Configure all gates even when a later retry is needed for another BE.
        boolean ok=mouth(w,tile,at(t,tile,19,2,7),south.getOpposite(),BeltFunnelBlock.Shape.RETRACTED,sheet);
        ok&=chute(w,tile,at(t,tile,19,5,-3),sheet,64,true);
        ok&=spout(w,tile,at(t,tile,18,7,-3),east);
        ok&=mouth(w,tile,at(t,tile,11,9,-2),south,BeltFunnelBlock.Shape.PUSHING,Items.FLINT);
        ok&=chute(w,tile,at(t,tile,11,8,-3),Items.IRON_NUGGET,64,true);
        ok&=chute(w,tile,at(t,tile,-6,10,4),Items.GRAVEL,8,false);
        ok&=chute(w,tile,at(t,tile,6,4,4),Items.COBBLESTONE,8,true);
        return ok;
    }
}
