package dev.realm.frontier.city;

import static dev.realm.frontier.city.NativeFieldsData.*;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.compatibility.Compatibility;
import com.minecolonies.api.items.ModTags;
import com.minecolonies.core.colony.buildingextensions.FarmField;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.workerbuildings.*;
import com.minecolonies.core.tileentities.TileEntityScarecrow;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Version 1.1.1420. A joined survey remains a set of actual rectangles, never an
 * invitation to extend a worker's area across unselected cells of the bounding box. */
final class NativeFieldsBinding {
    private NativeFieldsBinding(){}
    private static final Direction[] SIDES={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final int CANOPY=15;
    static final String WOOD_NOTICE="原生限区只按树根选树，树冠和相连原木可能越界。请在木屋与树木间留无木隔离带，斜角也要隔开。";
    record Choice(BlockPos hut,BlockPos marker,String label,String detail){}
    record View(String status,List<Choice> choices){
        View(String text){this(text,List.of());}
    }
    private static boolean ready(IBuilding b,IColony c){
        return b!=null&&b.getColony()==c&&b.isBuilt()&&!b.isDeconstructed()&&b.getBuildingLevel()>0;
    }
    private static List<IBuilding> huts(IColony c,Rect r){
        return c.getServerBuildingManager().getBuildings().values().stream().filter(b->ready(b,c))
            .sorted(Comparator.comparingDouble((IBuilding b)->b.getPosition().distSqr(r.lo()))
                .thenComparing(IBuilding::getPosition)).toList();
    }
    static View inspect(ServerPlayer p,IColony c,Use use,Rect r){
        var huts=huts(c,r);
        return switch(use){
            case WOOD -> forest(p,huts,r);
            case FARM -> farm(p,c,huts,r);
            case PEN -> pasture(huts,r);
        };
    }
    private static View forest(ServerPlayer p,List<IBuilding> huts,Rect r){
        var choices=new ArrayList<Choice>();
        BlockPos low=r.lo(),high=r.hi().above(CANOPY);
        String region=low.toShortString()+" → "+high.toShortString();
        if(p.serverLevel().isOutsideBuildHeight(high))return new View("未绑定 · 树冠高度超过建造上限");
        for(var hut:huts)if(hut instanceof BuildingLumberjack wood){
            BlockPos a=wood.getStartRestriction(),b=wood.getEndRestriction();
            if(a!=null||b!=null){
                if(a!=null&&b!=null&&wood.getSetting(BuildingLumberjack.RESTRICT).getValue()
                    &&low.equals(new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ())))
                    &&high.equals(new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()))))
                    return new View("原生限区已启用 · 伐木工小屋 "+wood.getPosition().toShortString()+"\n"+region+"\n"+WOOD_NOTICE);
                continue; // Never overwrite an old zone, even one manually switched off.
            }
            if(!p.serverLevel().hasChunkAt(wood.getPosition()))continue;
            choices.add(new Choice(wood.getPosition(),null,"伐木工小屋 "+wood.getPosition().toShortString(),
                "启用原生分区，含脚面至上方 "+CANOPY+" 格。\n"+region+"\n"+WOOD_NOTICE
                +"\n仅确认时检查跨界连木。长新树、搭木梁后请重新巡查。已有分区不会改写。"));
        }
        return new View("未匹配启用中的原生限区 · "+region+"\n"+
            (choices.isEmpty()?"请建成并加载空闲伐木工小屋，或用原生分区工具核对旧范围。":"可选一座尚未划区的原生伐木工小屋。"),choices);
    }
    private static int radius(Rect r,BlockPos a,Direction d){
        return switch(d){
            case NORTH -> a.getZ()-r.z();
            case EAST -> r.east()-a.getX();
            case SOUTH -> r.south()-a.getZ();
            case WEST -> a.getX()-r.x();
            default -> throw new IllegalArgumentException("非水平方向");
        };
    }
    private static List<FarmField> markers(IColony c,Rect r){
        return c.getServerBuildingManager().getBuildingExtensions(e->e instanceof FarmField
            &&e.getPosition().getY()==r.y()&&r.has(e.getPosition())).stream().map(FarmField.class::cast).toList();
    }
    private static boolean exact(FarmField f,TileEntityScarecrow tile,Rect r){
        for(Direction d:SIDES){
            int value=radius(r,f.getPosition(),d);
            if(f.getRadius(d)!=value||tile.getFieldSize()[d.get2DDataValue()]!=value)return false;
        }
        return true;
    }
    private static View farm(ServerPlayer p,IColony c,List<IBuilding> huts,Rect r){
        int total=r.east()-r.x()+r.south()-r.z();
        if(total>FarmField.MAX_RANGE)return new View("单张田牌范围超限 · 四向半径合计 "+total+" / "+FarmField.MAX_RANGE+
            "。请分成相邻小段，每段放一张原生田牌。");
        var found=markers(c,r);
        if(found.isEmpty())return new View("未绑定 · 在本段脚面高度放原生田牌（稻草人），右键设置种子。");
        if(found.size()!=1)return new View("本段有 "+found.size()+" 张田牌，无法唯一对应。请按田牌拆段或在原生小屋管理。");
        var f=found.getFirst();
        BlockPos pos=f.getPosition();
        if(!p.serverLevel().hasChunkAt(pos))return new View("待核验 · 请加载田牌 "+pos.toShortString());
        if(!(p.serverLevel().getBlockEntity(pos) instanceof TileEntityScarecrow tile)
            ||tile.getCurrentColony()!=c||tile.getFieldSize().length!=4||!f.isValidPlacement(c))
            return new View("田牌实物或归属不符 · "+pos.toShortString());
        if(f.getSeed().isEmpty())return new View("田牌 "+pos.toShortString()+" 尚未设种，右键选择作物。");
        var choices=new ArrayList<Choice>();
        String title="田牌 "+pos.toShortString();
        String state="未分配";
        for(var b:huts)if(b instanceof BuildingFarmer farmer&&farmer.hasModule(BuildingModules.FARMER_FIELDS)){
            var module=farmer.getModule(BuildingModules.FARMER_FIELDS);
            boolean owned=f.isTaken()&&farmer.getID().equals(f.getBuildingId());
            if(f.isTaken()&&!owned)continue;
            if(owned){
                if(!module.getOwnedExtensions().contains(f))return new View("原生田牌与小屋登记不一致，请在小屋核对。");
                state="已归农夫小屋 "+farmer.getPosition().toShortString();
                if(exact(f,tile,r))return new View("原生已分配且边界相符 · "+title+"\n"+state);
            }else if(!module.canAssignExtension(f))continue;
            if(!p.serverLevel().hasChunkAt(farmer.getPosition()))continue;
            StringBuilder change=new StringBuilder();
            for(Direction d:SIDES)change.append(f.getRadius(d)).append("→").append(radius(r,pos,d)).append("  ");
            choices.add(new Choice(farmer.getPosition(),pos,(owned?"对齐范围 · ":"分配田牌 · ")+farmer.getPosition().toShortString(),
                title+"\n北东南西半径 "+change+"\n保留原种子和小屋分配模式。"));
        }
        if(f.isTaken()&&state.equals("未分配"))return new View("田牌已有其他归属，未重新分配。请在原生农夫小屋核对。");
        return new View(title+" · "+state+(f.isTaken()?"，边界待对齐。":"。")+
            (choices.isEmpty()?"\n请检查小屋加载、等级和空余田位。":""),choices);
    }
    private static String stock(IBuilding b){
        if(b instanceof BuildingCowboy)return "牛";
        if(b instanceof BuildingShepherd)return "羊";
        if(b instanceof BuildingChickenHerder)return "鸡";
        if(b instanceof BuildingSwineHerder)return "猪";
        if(b instanceof BuildingRabbitHutch)return "兔";
        if(b instanceof BuildingStable)return "马";
        return null;
    }
    private static View pasture(List<IBuilding> huts,Rect r){
        // AbstractEntityAIHerder uses WorldUtil.getEntitiesWithinBuilding. Match its
        // corner box for a centre-point estimate, never change the building's corners.
        int best=0;
        String note="附近没有覆盖此段的已建原生牧畜小屋。";
        for(var b:huts){
            var kind=stock(b);
            if(kind==null)continue;
            var bounds=b.getCorners();
            if(bounds==null||bounds.getA()==null||bounds.getB()==null)continue;
            var a=bounds.getA();var z=bounds.getB();
            var box=new AABB(a.getX(),a.getY(),a.getZ(),z.getX(),z.getY(),z.getZ());
            int count=0;
            for(int x=r.x();x<=r.east();x++)for(int k=r.z();k<=r.south();k++)
                if(box.contains(x+.5,r.y()+.5,k+.5))count++;
            if(count>best){
                best=count;
                note=kind+"舍 "+b.getPosition().toShortString()+" · 单舍最大覆盖 "+count+"/"+r.size()+" 格（按格心估算）。";
            }
        }
        return new View("未绑定自定义范围 · "+note+"\n牧民按职业建筑范围找动物。请把对应种畜引入原生栏舍。");
    }

    // A survey can be erased while its native job remains active. Inspect the colony's own
    // records without loading hut/field chunks. District footprints reserve whole X/Z columns.
    static String workAreaConflict(IColony c,int west,int north,int east,int south){
        var manager=c.getServerBuildingManager();
        for(var hut:manager.getBuildings().values()){
            if(!(hut instanceof BuildingLumberjack wood))continue;
            var a=wood.getStartRestriction();
            var b=wood.getEndRestriction();
            if(a==null||b==null||!wood.getSetting(BuildingLumberjack.RESTRICT).getValue())continue;
            if(Math.min(a.getX(),b.getX())<=east&&Math.max(a.getX(),b.getX())>=west
                &&Math.min(a.getZ(),b.getZ())<=south&&Math.max(a.getZ(),b.getZ())>=north)
                return "与已启用的伐木范围重叠，请核对原生伐木工小屋 · "+wood.getPosition().toShortString();
        }
        for(var extension:manager.getBuildingExtensions(e->e instanceof FarmField&&e.isTaken())){
            if(!(extension instanceof FarmField field))continue;
            var p=field.getPosition();
            if(p.getX()-field.getRadius(Direction.WEST)<=east&&p.getX()+field.getRadius(Direction.EAST)>=west
                &&p.getZ()-field.getRadius(Direction.NORTH)<=south&&p.getZ()+field.getRadius(Direction.SOUTH)>=north)
                return "与已认领的农田重叠，请核对原生田牌 · "+p.toShortString();
        }
        return null;
    }
    private static boolean timber(BlockState state){
        return state.is(BlockTags.LOGS)||state.is(ModTags.tree)||Compatibility.isSlimeBlock(state.getBlock());
    }

    // Native Tree.addAndSearch follows all 26 neighbours, including diagonals. Test the first
    // crossing only, once during confirmation. Never walk a tree or force neighbouring chunks.
    private static void checkWoodEdge(ServerLevel w,Rect r,BlockPos cell,BlockState state){
        int top=r.y()+CANOPY;
        if(cell.getX()!=r.x()&&cell.getX()!=r.east()&&cell.getZ()!=r.z()&&cell.getZ()!=r.south()
                &&cell.getY()!=r.y()&&cell.getY()!=top)return;
        if(!timber(state))return;
        for(var b:BlockPos.betweenClosed(cell.offset(-1,-1,-1),cell.offset(1,1,1))){
            if(r.has(b)&&b.getY()>=r.y()&&b.getY()<=top)continue;
            if(w.isOutsideBuildHeight(b))continue;
            if(!w.hasChunkAt(b)||!w.getWorldBorder().isWithinBounds(b))
                throw new IllegalArgumentException("无法检查边木 "+cell.toShortString()+" 外侧 "+b.toShortString()+"，请加载现场或内缩树场");
            if(timber(w.getBlockState(b)))
                throw new IllegalArgumentException("跨界连木 · 区内 "+cell.toShortString()+" 连到区外 "+b.toShortString()+"，请先断开或调整选区");
        }
    }

    private static void checkSite(ServerPlayer p,IColony c,Rect r,BlockPos marker){
        NativeFieldsWork.check(p,c,r);
        int top=marker==null?CANOPY:1;
        var w=p.serverLevel();
        for(int x=r.x();x<=r.east();x++)for(int z=r.z();z<=r.south();z++){
            var a=new BlockPos(x,r.y(),z);
            NativeFieldsWork.requireLand(p,c,a.below());
            NativeFieldsWork.requireLand(p,c,a.above(top));
            for(int y=-1;y<=top;y++){
                var cell=a.above(y);
                var state=w.getBlockState(cell);
                if(!cell.equals(marker)&&state.hasBlockEntity())
                    throw new IllegalArgumentException("作业区与容器或设备相交 · "+cell.toShortString());
                if(marker==null&&y>=0)checkWoodEdge(w,r,cell,state);
            }
        }
        var zone=AABB.encapsulatingFullBlocks(r.lo(),r.hi().above(top));
        var hutBuffer=marker==null?zone.inflate(1):zone;
        for(var hut:c.getServerBuildingManager().getBuildings().values()){
            var corners=hut.getCorners();
            if(hutBuffer.contains(hut.getPosition().getCenter())||
                    corners!=null&&corners.getA()!=null&&corners.getB()!=null
                    &&hutBuffer.intersects(AABB.encapsulatingFullBlocks(corners.getA(),corners.getB())))
                throw new IllegalArgumentException((marker==null?"树场和原生建筑间须至少隔一格 · ":"与原生建筑相交 · ")+hut.getPosition().toShortString());
            if(hut instanceof BuildingLumberjack wood && wood.getStartRestriction()!=null
                &&wood.getEndRestriction()!=null&&wood.getSetting(BuildingLumberjack.RESTRICT).getValue()
                &&zone.intersects(AABB.encapsulatingFullBlocks(wood.getStartRestriction(),wood.getEndRestriction())))
                throw new IllegalArgumentException("与已启用的原生伐木区相交，请先核对原生小屋");
        }
        for(var extension:c.getServerBuildingManager().getBuildingExtensions(e->e instanceof FarmField&&e.isTaken())){
            if(!(extension instanceof FarmField other)||other.getPosition().equals(marker))continue;
            BlockPos a=other.getPosition();
            var low=a.offset(-other.getRadius(Direction.WEST),0,-other.getRadius(Direction.NORTH));
            var high=a.offset(other.getRadius(Direction.EAST),1,other.getRadius(Direction.SOUTH));
            if(zone.intersects(AABB.encapsulatingFullBlocks(low,high)))
                throw new IllegalArgumentException("与另一张已分配的田牌重叠，请先在原生农夫小屋核对");
        }
        for(var order:c.getWorkManager().getWorkOrders().values()){
            var box=order.getBoundingBox();
            if((box!=null&&zone.intersects(box))||(order.getLocation()!=null&&zone.contains(order.getLocation().getCenter())))
                throw new IllegalArgumentException("与在途工单 #"+order.getID()+" 相交，请等营造结束再绑定");
        }
    }
    static String apply(ServerPlayer p,IColony c,Use use,Rect r,Choice choice){
        if(use==Use.PEN||!inspect(p,c,use,r).choices.contains(choice))
            throw new IllegalArgumentException("小屋或田牌状态变动，请重新核对");
        NativeFieldsWork.requireLand(p,c,choice.hut);
        var b=c.getServerBuildingManager().getBuilding(choice.hut);
        if(!ready(b,c))throw new IllegalArgumentException("职业小屋已变化");
        checkSite(p,c,r,choice.marker);
        if(use==Use.WOOD&&b instanceof BuildingLumberjack wood){
            if(wood.getStartRestriction()!=null||wood.getEndRestriction()!=null)
                throw new IllegalArgumentException("原生小屋已有工作区，请先在小屋核对");
            wood.setRestrictedArea(r.lo(),r.hi().above(CANOPY));
            c.markDirty();
            return "已设置原生伐木限区。"+WOOD_NOTICE;
        }
        if(use!=Use.FARM||!(b instanceof BuildingFarmer farmer)||choice.marker==null)
            throw new IllegalArgumentException("职业不匹配");
        var found=markers(c,r);
        if(found.size()!=1||!choice.marker.equals(found.getFirst().getPosition())
            ||!(p.serverLevel().getBlockEntity(choice.marker) instanceof TileEntityScarecrow tile)
            ||tile.getCurrentColony()!=c||tile.getFieldSize().length!=4)
            throw new IllegalArgumentException("请核对田牌归属");
        var f=found.getFirst();
        var module=farmer.getModule(BuildingModules.FARMER_FIELDS);
        if(f.getSeed().isEmpty()||!f.isValidPlacement(c))
            throw new IllegalArgumentException("田牌无种子或位置已变化");
        if(f.isTaken() ? !farmer.getID().equals(f.getBuildingId()) : !module.assignExtension(f))
            throw new IllegalArgumentException("田牌无种子、已被占用或小屋没有田位");
        // Mirror FarmFieldPlotResizeMessage. Shrink before growth so no intermediate
        // update exceeds the native four-direction budget. Never write the seed slot.
        for(int pass=0;pass<2;pass++)for(Direction d:SIDES){
            int amount=radius(r,choice.marker,d);
            if((amount<=tile.getFieldSize()[d.get2DDataValue()])==(pass==0))tile.setFieldSize(d,amount);
            if((amount<=f.getRadius(d))==(pass==0))f.setRadius(d,amount);
        }
        module.markDirty();c.getServerBuildingManager().markBuildingExtensionsDirty();c.markDirty();
        return "田牌已同步原生农夫小屋。请检查雇员、水源、种子和农具。";
    }
}
