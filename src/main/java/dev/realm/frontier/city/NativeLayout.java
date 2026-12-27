package dev.realm.frontier.city;

import com.minecolonies.api.colony.IColony;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import static dev.realm.frontier.city.CivicRules.*;

/** Converts only civil works to a builder job. Live factory calibration stays a separate operation. */
final class NativeLayout {
    private NativeLayout(){}
    static Map<BlockPos,BlockState> plan(ServerPlayer p,IColony colony,String id,BlockPos center,int stage){
        if(colony==null||!Borough.names.containsKey(id)||stage<1||stage>Borough.cap(id))throw new IllegalArgumentException("请检查殖民地、图纸及期数");
        int style=Architecture.Region.local(p.serverLevel(),center).ordinal();
        BlockPos base=center.offset(-8,0,-8);
        var blocks=new LinkedHashMap<BlockPos,BlockState>();
        var plant=Borough.plant(id);
        if(plant!=null){
            var shell=plant==Plant.IRONWORKS?IronHall.shell(stage):IndustrialHall.shell(Architecture.Region.values()[style],plant,stage);
            shell.forEach((off,state)->blocks.put(center.offset(off),state));
        }else if(id.equals("UNION")){
            blocks.putAll(UnionDeck.plan(base,style));
            blocks.putAll(UnionDesign.plan(base,style));
        }else if(Borough.zone(id)!=null){
            var zone=Borough.zone(id);
            int type=zone==Zone.HOME?Math.floorMod(center.getX()/17+center.getZ()/17,Architecture.TYPES.length):0;
            blocks.putAll(Architecture.plan(zone,style,type,stage,0,center).blocks());
        }else{
            if(!id.equals("BANK")&&!id.matches("[A-K][0-9]{2}"))throw new IllegalArgumentException("请选择具体设施图纸");
            blocks.putAll(Borough.draw(id,stage,base,17*Borough.span(id,true),17*Borough.span(id,false),style));
        }
        blocks.values().removeIf(NativeLayout::service);
        if(blocks.isEmpty())throw new IllegalArgumentException("没有可供建筑工施工的土建部分");
        return Collections.unmodifiableMap(blocks);
    }
    private static boolean service(BlockState s){
        return s.isAir()||!BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft")
            ||!s.getFluidState().isEmpty()||s.getBlock() instanceof CropBlock||s.getBlock() instanceof SaplingBlock
            ||s.is(Blocks.FARMLAND)||s.is(Blocks.NETHER_WART)||s.is(Blocks.FIRE)||s.is(Blocks.SOUL_FIRE);
    }
}
