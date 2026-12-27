package dev.realm.frontier.city;

import static dev.realm.frontier.city.NativeFieldsData.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import dev.realm.frontier.Frontier;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Sparse civil works only. No AIR, earthmoving, inventory NBT or hut substitute. */
final class NativeFieldsWork {
    private NativeFieldsWork(){}
    static void requireLand(ServerPlayer p,IColony colony,BlockPos pos){
        var w=p.serverLevel();
        if(w.isOutsideBuildHeight(pos)||!w.hasChunkAt(pos)||!w.getWorldBorder().isWithinBounds(pos)
            ||Works.protectsSpawn(w,pos)||IColonyManager.getInstance().getColonyByPosFromWorld(w,pos)!=colony
            ||!Frontier.allowed(p,pos))
            throw new IllegalArgumentException("须在已加载、允许营造的本殖民地内 · "+pos.toShortString());
    }
    static void check(ServerPlayer p,IColony colony,Rect r){
        NativeDistrict.checkSurvey(p,colony,r);
        for(int x=r.x();x<=r.east();x++)for(int z=r.z();z<=r.south();z++)
            requireLand(p,colony,new BlockPos(x,r.y(),z));
    }
    static boolean exposed(Set<BlockPos> cells,BlockPos at){
        return !cells.contains(at.north())||!cells.contains(at.south())
            ||!cells.contains(at.east())||!cells.contains(at.west());
    }
    private static boolean edge(Set<BlockPos> cells,BlockPos at){
        // Include the inside elbow at concave corners to keep fence arms connected.
        return exposed(cells,at)||!cells.contains(at.offset(1,0,1))||!cells.contains(at.offset(-1,0,1))
            ||!cells.contains(at.offset(1,0,-1))||!cells.contains(at.offset(-1,0,-1));
    }
    static Map<BlockPos,BlockState> drawing(Plot plot){
        var cells=plot.cells();
        Map<BlockPos,BlockState> plan=new LinkedHashMap<>();
        if(plot.use!=Use.PEN){
            var stake=plot.use==Use.WOOD?Blocks.SPRUCE_FENCE:Blocks.OAK_FENCE;
            for(var a:cells)if((!cells.contains(a.north())||!cells.contains(a.south()))
                &&(!cells.contains(a.east())||!cells.contains(a.west())))plan.put(a,stake.defaultBlockState());
            return plan;
        }
        Set<BlockPos> interior=new LinkedHashSet<>();
        for(var a:cells) {
            if(edge(cells,a))plan.put(a,Blocks.OAK_FENCE.defaultBlockState());
            else interior.add(a);
        }
        if(interior.isEmpty())throw new IllegalArgumentException("牧场需留下栏内空间，至少 3×3 格");
        var start=interior.iterator().next();
        var queue=new ArrayDeque<BlockPos>();
        queue.add(start);interior.remove(start);
        while(!queue.isEmpty()){
            var a=queue.remove();
            for(var b:List.of(a.north(),a.south(),a.east(),a.west()))
                if(interior.remove(b))queue.add(b);
        }
        if(!interior.isEmpty())throw new IllegalArgumentException("围栏会把牧场分隔，拼接处请留至少三格宽");
        int south=cells.stream().mapToInt(BlockPos::getZ).max().orElseThrow();
        var gate=plan.keySet().stream().filter(a->a.getZ()==south&&plan.containsKey(a.east())
            &&plan.containsKey(a.west())&&cells.contains(a.north())&&!plan.containsKey(a.north()))
            .min(Comparator.comparingInt(BlockPos::getX)).orElseThrow(
                ()->new IllegalArgumentException("南边没有可通行的三格直边，请加宽门口"));
        plan.put(gate,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH));
        return plan;
    }
    static String bill(Plot plot,Map<BlockPos,BlockState> plan){
        if(plot.use!=Use.PEN)return (plot.use==Use.WOOD?"云杉木栅栏":"橡木栅栏")+" × "+plan.size()
            +"，只立外角桩，留在选区内。";
        var g=plan.entrySet().stream().filter(e->e.getValue().is(Blocks.OAK_FENCE_GATE)).findFirst().orElseThrow().getKey();
        return "橡木栅栏 × "+(plan.size()-1)+"，橡木栅栏门 × 1，门位 "+g.toShortString()+"。";
    }
    static String status(ServerPlayer p,IColony c,Plot plot){
        if(!plot.issued())return "尚未提交营造工单";
        var plan=drawing(plot);
        var state=NativeBuild.inspect(p.serverLevel(),c,plot.order,plot.path,plan);
        if(state.verified()&&plot.use==Use.PEN){
            try{checkSite(p,c,plot,plan,false);}
            catch(IllegalArgumentException ex){return "#"+plot.order+" · 围栏已建 · "+ex.getMessage();}
        }
        return "#"+plot.order+" · "+state.message();
    }
    static boolean hazard(BlockState a){
        return a.is(Blocks.MAGMA_BLOCK)||a.is(Blocks.FIRE)||a.is(Blocks.SOUL_FIRE)
            ||a.is(Blocks.WITHER_ROSE)||a.is(Blocks.SWEET_BERRY_BUSH)||a.is(Blocks.CACTUS)
            ||a.is(Blocks.CAMPFIRE)||a.is(Blocks.SOUL_CAMPFIRE)||a.is(Blocks.POWDER_SNOW);
    }
    private static void checkSite(ServerPlayer p,IColony c,Plot plot,Map<BlockPos,BlockState> plan,boolean fresh){
        var w=p.serverLevel();
        if(plot.use==Use.PEN)for(BlockPos a:plot.cells()){
            if(plan.containsKey(a))continue;
            BlockPos b=a.below();
            requireLand(p,c,b);requireLand(p,c,a.above());
            if(hazard(w.getBlockState(b))||hazard(w.getBlockState(a))||hazard(w.getBlockState(a.above())))
                throw new IllegalArgumentException("牧场有伤害方块 · "+a.toShortString());
            if(!w.getBlockState(b).isFaceSturdy(w,b,Direction.UP)||w.getBlockEntity(b)!=null
                ||!w.getFluidState(a).isEmpty()||!w.getFluidState(a.above()).isEmpty()
                ||!w.getBlockState(a).getCollisionShape(w,a).isEmpty()
                ||!w.getBlockState(a.above()).getCollisionShape(w,a.above()).isEmpty())
                throw new IllegalArgumentException("请填平牧场内的坑洼，清除积水和障碍 · "+a.toShortString());
        }
        for(var e:plan.entrySet()){
            BlockPos a=e.getKey();
            requireLand(p,c,a.below());requireLand(p,c,a.above());
            var ground=w.getBlockState(a.below());
            if(!(ground.is(Blocks.GRASS_BLOCK)||ground.is(Blocks.DIRT)||ground.is(Blocks.PODZOL)
                ||ground.is(Blocks.COARSE_DIRT)||ground.is(Blocks.ROOTED_DIRT)||ground.is(Blocks.STONE)
                ||ground.is(Blocks.SANDSTONE)||ground.is(Blocks.CLAY))
                ||!ground.isFaceSturdy(w,a.below(),Direction.UP)||w.getBlockEntity(a.below())!=null)
                throw new IllegalArgumentException("桩位下方须为稳固的自然地表，避开耕地和容器 · "+a.toShortString());
            if(!w.getBlockState(a.above()).isAir()||w.getBlockEntity(a.above())!=null
                ||fresh&&(!w.getBlockState(a).isAir()||w.getBlockEntity(a)!=null))
                throw new IllegalArgumentException("桩位上有方块，须保留两格净空 · "+a.toShortString());
            if(fresh){
                var occupants=w.getEntities((net.minecraft.world.entity.Entity)null,new AABB(a).expandTowards(0,1,0));
                if(!occupants.isEmpty())throw new IllegalArgumentException("桩位有人或物品 · "
                    +occupants.getFirst().getType().getDescription().getString()+" · "+a.toShortString()+"，让开后再确认");
            }
            if(e.getValue().is(Blocks.OAK_FENCE_GATE)){
                BlockPos out=a.south();
                requireLand(p,c,out);requireLand(p,c,out.above());requireLand(p,c,out.below());
                if(hazard(w.getBlockState(out.below()))||w.getBlockEntity(out.below())!=null||!w.getBlockState(out).isAir()||!w.getBlockState(out.above()).isAir()
                    ||!w.getBlockState(out.below()).isFaceSturdy(w,out.below(),Direction.UP))
                    throw new IllegalArgumentException("南门外需要平整通路 · "+out.toShortString());
            }
        }
    }
    static String submit(ServerPlayer p,IColony c,Plot plot){
        if(plot.parts.isEmpty()||plot.issued())throw new IllegalArgumentException("空选区或重复工单");
        for(var r:plot.parts)check(p,c,r);
        var plan=drawing(plot);
        checkSite(p,c,plot,plan,true);
        var result=NativeBuild.submit(p,c,"FIELD_"+plot.use.name(),plan);
        if(!result.ok())throw new IllegalArgumentException(result.message());
        plot.order=result.orderId();plot.path=result.path();
        return result.message();
    }
}
