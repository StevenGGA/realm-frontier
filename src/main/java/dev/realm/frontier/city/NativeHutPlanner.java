package dev.realm.frontier.city;

import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.workorders.WorkOrderBuilding;
import dev.realm.frontier.Frontier;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Real occupations use the installed, unrotated Medieval Oak levels.
 * The only placed block is the survival-handler anchor paid for from the owner's inventory.
 * MineColonies owns the remaining work, requests, employees and level. */
final class NativeHutPlanner {
    private NativeHutPlanner(){}
    static final String PACK="Medieval Oak";
    record Spec(String type,String stem,int width,int height,int depth,int dx,int dy,int dz){
        String path(int stage){return stem+stage+".blueprint";}
        Block block(){
            var id=ResourceLocation.fromNamespaceAndPath("minecolonies","blockhut"+type);
            return BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(()->new IllegalArgumentException("缺少原生核心 "+id));
        }
        BlockPos anchor(BlockPos center,int w,int d){
            return center.offset(-8+(w*17-width)/2+dx,0,-8+(d*17-depth)/2+dz);
        }
    }
    private static final Spec HOME=new Spec("citizen","fundamentals/residence",14,19,15,2,2,5);
    private static final Spec DEPOT=new Spec("warehouse","craftsmanship/storage/warehouse",25,28,23,5,3,7);
    static final Map<String,Spec> HUTS=Map.ofEntries(
        Map.entry("HOUSE",HOME),Map.entry("H01",new Spec("citizen","fundamentals/altresidence",14,17,15,8,2,7)),
        Map.entry("I05",new Spec("builder","fundamentals/builder",11,20,14,4,6,2)),
        Map.entry("A01",new Spec("farmer","agriculture/horticulture/farmer",21,24,23,13,3,2)),
        Map.entry("A07",new Spec("lumberjack","fundamentals/lumberjack",14,13,14,9,2,8)),
        Map.entry("A08",new Spec("cowboy","agriculture/husbandry/cowboy",18,15,20,16,1,5)),
        Map.entry("A09",new Spec("shepherd","agriculture/husbandry/shepherd",17,14,23,12,2,3)),
        Map.entry("A10",new Spec("swineherder","agriculture/husbandry/swineherder",15,14,15,9,2,5)),
        Map.entry("A11",new Spec("chickenherder","agriculture/husbandry/chickenherder",16,17,18,13,4,1)),
        Map.entry("E01",DEPOT),Map.entry("E05",DEPOT),
        Map.entry("E02",new Spec("deliveryman","craftsmanship/storage/deliveryman",13,18,9,7,3,5)),
        Map.entry("B03",new Spec("baker","craftsmanship/luxury/baker",13,22,17,4,7,8)),
        Map.entry("B09",new Spec("tavern","fundamentals/tavern",13,20,15,1,6,4)),
        Map.entry("C01",new Spec("sawmill","craftsmanship/carpentry/altsawmill",17,16,11,11,3,7)),
        Map.entry("C08",new Spec("smeltery","craftsmanship/metallurgy/smeltery",17,15,15,13,3,5)),
        Map.entry("C13",new Spec("fletcher","craftsmanship/carpentry/fletcher",11,17,13,9,3,6)),
        Map.entry("C14",new Spec("mechanic","craftsmanship/metallurgy/mechanic",12,23,15,1,6,3)),
        Map.entry("J13",new Spec("guardtower","military/guardtower",7,27,7,3,7,3)));
    static int span(String id,boolean width){
        int n=Borough.span(id,width);Spec spec=HUTS.get(id);
        if(spec==null)return n;
        return Math.max(n,((width?spec.width:spec.depth)+16)/17);
    }
    static String missing(ServerPlayer p,Spec s){
        if(p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL)return "需要生存模式";
        if(p.getInventory().countItem(s.block().asItem())==0)return "随身缺少 "+s.block().getName().getString()+" × 1";
        for(var stack:p.getInventory().items)
            if(!stack.isEmpty()&&"structurize:sceptergold".equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()))return null;
        return "随身需要原生建造工具";
    }
    private static void check(boolean ok,String msg){if(!ok)throw new IllegalArgumentException(msg);}
    static IBuilding building(ServerPlayer p,IColony c,Spec spec,BlockPos at){
        var w=p.serverLevel();
        if(!w.hasChunkAt(at)||!w.getBlockState(at).is(spec.block()))return null;
        var b=c.getServerBuildingManager().getBuilding(at);
        if(b==null||b.getColony()!=c||!b.getPosition().equals(at)||!b.isMatchingBlock(spec.block())
            ||!PACK.equals(b.getStructurePack())||b.getBlueprintPath()==null||!b.getBlueprintPath().startsWith(spec.stem))return null;
        return b;
    }
    static WorkOrderBuilding pending(IColony c,Spec s,BlockPos at,int stage){
        for(var order:c.getWorkManager().getWorkOrders().values())
            if(order instanceof WorkOrderBuilding job&&at.equals(job.getLocation())&&PACK.equals(job.getStructurePack())
                &&s.path(stage).equals(job.getStructurePath())&&job.getTargetLevel()==stage
                &&(job.getWorkOrderType()==WorkOrderType.BUILD||job.getWorkOrderType()==WorkOrderType.UPGRADE))return job;
        return null;
    }
    static void checkSite(ServerPlayer p,IColony c,Spec spec,BlockPos at,int stage){
        var w=p.serverLevel();var lo=at.offset(-spec.dx,-spec.dy,-spec.dz);
        var hi=lo.offset(spec.width-1,spec.height-1,spec.depth-1);
        check(!w.isOutsideBuildHeight(lo)&&!w.isOutsideBuildHeight(hi),"小屋超出世界高度");
        var bp=StructurePacks.getBlueprint(PACK,spec.path(stage),w.registryAccess());
        check(bp!=null&&bp.getSizeX()==spec.width&&bp.getSizeY()==spec.height&&bp.getSizeZ()==spec.depth
            &&new BlockPos(spec.dx,spec.dy,spec.dz).equals(bp.getPrimaryBlockOffset())
            &&bp.getBlockState(bp.getPrimaryBlockOffset()).is(spec.block()),"原生图纸或核心已变动 · "+spec.path(stage));
        for(var other:c.getServerBuildingManager().getBuildings().values()){
            var corners=other.getCorners();var a=other.getPosition();
            if(a.equals(at))continue;
            if(a.getX()>=lo.getX()&&a.getX()<=hi.getX()&&a.getZ()>=lo.getZ()&&a.getZ()<=hi.getZ())
                throw new IllegalArgumentException("已有原生建筑核心 · "+a.toShortString());
            if(corners==null||corners.getA()==null||corners.getB()==null)continue;
            var u=corners.getA();var v=corners.getB();
            if(Math.max(u.getX(),v.getX())>=lo.getX()&&Math.min(u.getX(),v.getX())<=hi.getX()
                &&Math.max(u.getZ(),v.getZ())>=lo.getZ()&&Math.min(u.getZ(),v.getZ())<=hi.getZ())
                throw new IllegalArgumentException("与已有原生建筑重叠 · "+a.toShortString());
        }
        for(var order:c.getWorkManager().getWorkOrders().values()){
            var box=order.getBoundingBox();
            if(box!=null&&box.maxX>=lo.getX()&&box.minX<hi.getX()+1&&box.maxZ>=lo.getZ()&&box.minZ<hi.getZ()+1)
                throw new IllegalArgumentException("与工单 #"+order.getID()+" 重叠");
        }
        var towns=TownBook.get(p.server).towns.values();
        for(int x=lo.getX()-1;x<=hi.getX()+1;x++)for(int z=lo.getZ()-1;z<=hi.getZ()+1;z++){
            var column=new BlockPos(x,at.getY(),z);
            if(!w.hasChunkAt(column)||!w.getWorldBorder().isWithinBounds(column)||Works.protectsSpawn(w,column)
                ||IColonyManager.getInstance().getColonyByPosFromWorld(w,column)!=c||!Frontier.allowed(p,column))
                throw new IllegalArgumentException("工地及外围一格须在已加载、可建设的殖民地内 · "+column.toShortString());
            for(var t:towns)if(t.charter.overlaps(null,t,column)||Dock.protects(w,t,column))
                throw new IllegalArgumentException("与自由镇或船坞重叠 · "+column.toShortString());
            if(stage!=1||x<lo.getX()||x>hi.getX()||z<lo.getZ()||z>hi.getZ())continue;
            for(int y=lo.getY();y<=hi.getY();y++){
                var pos=new BlockPos(x,y,z);
                var b=w.getBlockState(pos);
                if(pos.equals(at)&&b.is(spec.block()))continue;
                if(b.hasBlockEntity()||!b.getFluidState().isEmpty()||(!Works.clear(b)&&!b.is(BlockTags.DIRT)
                    &&!b.is(BlockTags.BASE_STONE_OVERWORLD)&&!b.is(Blocks.SAND)&&!b.is(Blocks.RED_SAND)
                    &&!b.is(Blocks.GRAVEL)&&!b.is(Blocks.CLAY)&&!b.is(Blocks.SNOW_BLOCK)))
                    throw new IllegalArgumentException("小屋内有树木、液体、容器或非自然方块 · "+pos.toShortString());
            }
        }
    }
    static boolean complete(ServerPlayer p,IColony c,Spec s,BlockPos at,int level){
        var building=building(p,c,s,at);
        return building!=null&&building.isBuilt()&&!building.isDeconstructed()&&building.getBuildingLevel()==level;
    }
}
