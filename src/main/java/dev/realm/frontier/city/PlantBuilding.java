package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static net.minecraft.world.level.block.Blocks.*;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Factories share the town's parcel, materials, placement and resident labour rules.
 * Local plans face south, with the second parcel to the east. Coordinates start on the first floor. */
final class PlantBuilding {
    private PlantBuilding(){}
    private static final List<Plant> TYPES=List.of(Plant.QUARRY,Plant.MILL,Plant.WASH,Plant.PACK,Plant.POWER,Plant.IRONWORKS);
    static List<Plant> types(){return TYPES;}
    static boolean offered(Plant kind){return kind!=null&&types().contains(kind);}
    static final String LEGACY="这是 1.2 旧厂，保留原地块和仓储，不再自动生产或扩建。请另选空地新建，若要继续旧厂请在 1.2 加载升级前备份。";
    static String direction(int turn){return switch(turn){case 0->"东";case 1->"南";case 2->"西";case 3->"北";default->"?";};}
    static int wing(int tile,int turn){
        return turn<0||turn>3?-1:front(tile,(turn+3)&3);
    }
    static int height(Plot p){return p.plant==Plant.IRONWORKS?18:14;}
    static String phase(int stage){
        return switch(stage){case 1->"一期地基";case 2->"二期厂房";case 3->"三期装机";default->throw new IllegalArgumentException("Invalid phase");};
    }
    /** Parcels on which the entire planned height must be clear before construction. */
    static List<Integer> surveyLots(int tile,Plot p){
        int other=wing(tile,p.quarterTurns);
        if(p.plant==Plant.IRONWORKS)return p.stage==0?List.of(tile,other):List.of();
        return switch(p.stage){case 0->List.of(tile);case 1->List.of(other);default->List.of();};
    }
    static String expansionIssue(Town t,int tile,Plot p){
        if(p.legacyPlant)return LEGACY;
        if(p.plant==null||p.stage==0&&p.plant!=Plant.IRONWORKS)return null;
        if(p.assembling()&&Works.level(t)<2)return "双脊铁工场须镇级二级以上才能施工。";
        int other=wing(tile,p.quarterTurns);
        if(!valid(other))return "扩建方向越界或指向镇仓。";
        if(t.charter.at(other)!=null&&t.charter.at(tile)!=t.charter.at(other))return "相邻地块已规划";
        int anchor=t.claim(other);
        if(anchor>=0&&anchor!=tile)return "扩建所需的 #"+(other+1)+" 已有建筑或工单。";
        if(t.districts.containsKey(other))return "请先在城镇地图取消 #"+(other+1)+" 的候选划区。";
        return null;
    }

    static String footprint(Town t,int tile,Plot p){
        if(p.legacyPlant)return LEGACY;
        int other=wing(tile,p.quarterTurns);
        return (p.merged()?"34×17 · 已合并":"17×17 · 二级将合并")+" "+direction(p.quarterTurns)+"侧 "
            +(valid(other)?"#"+(other+1):"（无地块）");
    }
    static BlockPos at(Town t,int tile,Plot p,int x,int y,int z){
        return t.origin(tile).above(p.rise+UnionFlow.lift(t,tile)).offset(new BlockPos(x,y,z).rotate(Rotation.values()[p.quarterTurns]));
    }

    private static String prepare(ServerPlayer p,Town t,int tile,Plot lot) {
        if(!City.local(p,t)||Works.depot(p.serverLevel(),t)==null)return "请回到有管理权限的镇仓附近。";
        if(!offered(lot.plant)||t.stride!=17||!valid(tile))return "请选择镇仓外的 17×17 地块。";
        if(t.occupied(tile)||t.charter.at(tile)!=null)return "该地块已有建筑、工单或扩建厂房。";
        if(!valid(wing(tile,lot.quarterTurns)))return "扩建方向不能越界或指向镇仓，请切换方向。";
        return Works.prepare(p.serverLevel(),t,tile,lot,p);
    }
    static Works.Quote quote(ServerPlayer p,Town t,int tile,Plant kind){
        return quote(p,t,tile,kind,0);
    }
    static Works.Quote quote(ServerPlayer p,Town t,int tile,Plant kind,int turn){
        if(!valid(tile)||kind==null)return new Works.Quote("中心留给镇仓",t.centre,"");
        Plot lot=Works.draft(t,tile,Zone.MILL);lot.plant=kind;lot.quarterTurns=turn;
        if(!offered(kind)||turn<0||turn>3)return new Works.Quote("无效的厂型或方向",t.origin(tile),"");
        String reason=prepare(p,t,tile,lot);
        var point=t.origin(tile).above(lot.rise);
        return new Works.Quote(reason,point,Works.label(t,lot)+" · 地基 Y="+point.getY()+"\n"+Works.bill(t,lot));
    }
    static String order(ServerPlayer p,Town t,int tile,Plant kind){
        return order(p,t,tile,kind,0);
    }
    static String order(ServerPlayer p,Town t,int tile,Plant kind,int turn){
        if(!valid(tile)||!offered(kind)||turn<0||turn>3)return "请另选一块空地、厂型与方向。";
        Plot lot=Works.draft(t,tile,Zone.MILL);lot.plant=kind;lot.quarterTurns=turn;
        String reason=prepare(p,t,tile,lot);
        if(reason!=null)return reason;
        IndustrialTech.demonstrate(p,t);
        if(!IndustrialTech.known(p.serverLevel(),t,kind))return IndustrialTech.requirement(kind);
        t.plots.put(tile,lot);
        t.districts.remove(tile);
        t.log(p.serverLevel().getGameTime(),kind.title+"工单已下达 · "+t.spot(tile).toShortString()
            +(lot.assembling()?"。两格已锁定，分三期从镇仓备料。":"。工单与生产页可查缺料、亲建、切换自动扩建。"));
        TownBook.get(p.server).setDirty();
        return null;
    }
    /** Called once per governance cycle, including towns that only opt into factory growth. */
    static void expand(ServerLevel w,Town t,BarrelBlockEntity depot){
        if(t.stride!=17||t.living()==0)return;
        int rank=Math.min(3,Works.level(t));
        if(rank<2)return;
        ServerPlayer owner=w.getServer().getPlayerList().getPlayer(t.owner);
        if(owner==null||owner.serverLevel()!=w||!owner.mayBuild())return;
        for(var e:t.plots.entrySet()){
            Plot p=e.getValue();
            if(p.plant==null||p.legacyPlant||!p.autoGrow||p.pending()||p.stage>=rank)continue;
            int tile=e.getKey();
            if(expansionIssue(t,tile,p)!=null)continue;
            if(!Works.canAfford(depot,Works.next(t,tile)))continue;
            // The second affordability check inside upgrade includes terrain-specific foundation costs.
            if(Works.upgrade(w,t,tile,null)==null)return;
        }
    }
    static boolean working(ServerLevel w,Town t,int tile){
        Plot p=t.plots.get(tile);
        if(p==null||p.plant==null||p.legacyPlant||p.pending()||p.assembling())return false;
        var c=t.spot(tile);
        if(!loaded(w,t,tile,p,p.stage)||!w.isPositionEntityTicking(c)||
            p.stage>=2&&!w.isPositionEntityTicking(t.origin(wing(tile,p.quarterTurns)))){
            p.lastInspection=Long.MIN_VALUE;
            return false;
        }
        long now=w.getGameTime();
        if(p.lastInspection==Long.MIN_VALUE||now<p.lastInspection||now-p.lastInspection>=40){
            p.inspected=Works.intact(w,t,tile,Zone.MILL);
            p.lastInspection=now;
        }
        return p.inspected;
    }
    static boolean loaded(ServerLevel w,Town t,int tile,Plot p,int stage){
        var c=t.origin(tile).above(p.rise);
        if(!w.hasChunksAt(c.offset(-8,-4,-8),c.offset(8,height(p),8)))return false;
        if(stage<2&&p.plant!=Plant.IRONWORKS)return true;
        int other=wing(tile,p.quarterTurns);
        if(!valid(other))return false;
        var wing=t.origin(other).above(p.rise);
        return w.hasChunksAt(wing.offset(-8,-4,-8),wing.offset(8,height(p),8));
    }

    static boolean near(Town t,int tile,net.minecraft.world.entity.Entity worker){
        if(worker.distanceToSqr(t.spot(tile).getCenter())<=144)return true;
        Plot p=t.plots.get(tile);
        return p!=null&&p.merged()&&worker.distanceToSqr(at(t,tile,p,17,0,0).getCenter())<=144;
    }

    // Parcel protection includes both shafts and the roof drive, including any temporary
    // controller created by the machines. Only a reserved order or a built site has a claim.
    static boolean protectedAt(ServerPlayer actor,BlockPos pos){
        if(actor.serverLevel()!=actor.server.overworld())return false;
        for(Town t:TownBook.get(actor.server).towns.values()){
            if(!actor.isFakePlayer()&&t.manages(actor.getUUID()))continue;
            int tile=t.claim(parcel(pos.getX()-t.centre.getX(),pos.getZ()-t.centre.getZ(),t.stride));
            Plot p=t.plots.get(tile);
            if(p==null||p.plant==null)continue;
            int y=pos.getY()-t.centre.getY()-p.rise;
            if(y>=-4&&y<=height(p))return true;
        }
        return false;
    }

    // Invalidate promptly for player edits, including direct wrench rotations. A periodic check
    // still handles explosions and block changes that do not generate a player event.
    static boolean touch(ServerLevel w,BlockPos at,ServerPlayer actor){
        if(w!=w.getServer().overworld())return true;
        for(Town t:TownBook.get(w.getServer()).towns.values()){
            int tile=t.claim(parcel(at.getX()-t.centre.getX(),at.getZ()-t.centre.getZ(),t.stride));
            Plot p=t.plots.get(tile);
            if(p==null||p.plant==null||!p.built)continue;
            if(p.legacyPlant)continue;
            var block=Works.completed(t,tile).blocks().get(at);
            if(block==null)continue;
            if(actor!=null&&block.hasBlockEntity()&&w.getBlockState(at).is(block.getBlock())
                &&(actor.isFakePlayer()||!t.manages(actor.getUUID())))return false;
            p.lastInspection=Long.MIN_VALUE;
        }
        return true;
    }
    // The hopper and some Create blocks use restricted variants of the direction properties.
    // Read from the original state even when the block's own rotate() already handled them.
    static BlockState orient(BlockState original,Rotation turn){
        BlockState result=original.rotate(turn);
        for(Property<?> property:original.getProperties())
            result=orientProperty(original,result,property,turn);
        return result;
    }
    private static <T extends Comparable<T>> BlockState orientProperty(BlockState original,BlockState result,Property<T> property,Rotation turn){
        T value=original.getValue(property);
        if(value instanceof Direction direction)
            return result.setValue(property,property.getValueClass().cast(turn.rotate(direction)));
        if(value instanceof Direction.Axis axis && axis!=Direction.Axis.Y &&
                (turn==Rotation.CLOCKWISE_90||turn==Rotation.COUNTERCLOCKWISE_90))
            return result.setValue(property,property.getValueClass().cast(axis==Direction.Axis.X?Direction.Axis.Z:Direction.Axis.X));
        return result;
    }
    // Power, running, open and linked flags are transient.
    static boolean aligned(BlockState design,BlockState actual){
        if(design==actual)return true;
        if(PlantMachines.movable(design,actual))return true;
        if(design.getBlock() instanceof com.simibubi.create.content.kinetics.belt.BeltBlock)return false;
        // Exposure changes colour, never the function of the plain copper counterweights.
        if(design.is(COPPER_BLOCK))return actual.is(EXPOSED_COPPER)||actual.is(WEATHERED_COPPER)
            ||actual.is(OXIDIZED_COPPER)||actual.is(WAXED_COPPER_BLOCK)||actual.is(WAXED_EXPOSED_COPPER)
            ||actual.is(WAXED_WEATHERED_COPPER)||actual.is(WAXED_OXIDIZED_COPPER);
        if(design.getBlock()!=actual.getBlock())return false;
        var waterlogged=net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
        if(design.hasProperty(waterlogged)&&design.getValue(waterlogged)&&!actual.getValue(waterlogged))return false;
        for(Property<?> property:design.getProperties()){
            Object value=design.getValue(property);
            if((value instanceof Direction||value instanceof Direction.Axis)&&value!=actual.getValue(property))return false;
        }
        return true;
    }

    private static final int[][] MATERIALS={{},{16,32,128,12,4},{8,16,32,4,2},{12,24,48,8,2}};
    private static Map<Item,Integer> shellCost(int stage){
        int[] n=MATERIALS[stage];
        Map<Item,Integer> bill=new LinkedHashMap<>();
        bill.put(Items.OAK_LOG,n[0]);bill.put(Items.OAK_PLANKS,n[1]);
        bill.put(Items.COBBLESTONE,n[2]);bill.put(Items.GLASS,n[3]);bill.put(Items.TORCH,n[4]);
        return bill;
    }
    static String bill(Town t,Plant plant,int stage){
        if(plant==Plant.IRONWORKS)return phase(stage)+" · "+materials(IronWorks.cost(stage));
        Plot sample=new Plot(Zone.MILL);sample.plant=plant;
        Map<Item,Integer> cost=shellCost(stage);
        var parts=new LinkedHashMap<BlockPos,BlockState>();
        var fees=new LinkedHashMap<Item,Integer>();
        PlantMachines.layout(t,13,sample,stage,parts,fees);
        fees.forEach((k,v)->cost.merge(k,v,Integer::sum));
        return "本期材料 · "+materials(cost);
    }
    private static String materials(Map<Item,Integer> cost){
        StringJoiner list=new StringJoiner("、");
        cost.forEach((item,n)->list.add(Wharf.name(item)+" ×"+n));
        return list.toString();
    }

    static Works.Design design(Town town,int tile,Plot lot,int stage){
        if(lot.legacyPlant||!offered(lot.plant))throw new IllegalArgumentException("Unsupported factory plan");
        if(lot.plant==Plant.IRONWORKS){
            var plan=IronWorks.design(town,tile,lot,stage);
            var origin=town.origin(tile).above(lot.rise);
            var inverse=Rotation.values()[(-lot.quarterTurns)&3];
            for(var pos:plan.blocks().keySet()){
                var local=pos.subtract(origin).rotate(inverse);
                if(local.getX() < -8||local.getX()>25||Math.abs(local.getZ())>8||local.getY()<0||local.getY()>height(lot))
                    throw new IllegalArgumentException("Ironworks outside reserved lots "+local);
            }
            return plan;
        }
        boolean steps=UnionFlow.tiered(town,tile);
        Map<BlockPos,BlockState> shell=steps?Map.of():IndustrialHall.shell(Architecture.Region.values()[town.region],lot.plant,stage);
        Map<Item,Integer> materials=steps?new LinkedHashMap<>():shellCost(stage);
        Map<BlockPos,BlockState> machines=new LinkedHashMap<>();
        Map<Item,Integer> equipment=new LinkedHashMap<>();
        PlantMachines.layout(town,tile,lot,stage,machines,equipment);
        if(steps&&stage==3)UnionFlow.layout(lot.plant,new PlantMachines.Plan(machines,equipment,stage));
        equipment.forEach((item,n)->materials.merge(item,n,Integer::sum));
        Rotation rotation=Rotation.values()[lot.quarterTurns];
        BlockPos origin=town.origin(tile).above(lot.rise+UnionFlow.lift(town,tile));
        Map<BlockPos,BlockState> all=new LinkedHashMap<>();
        shell.entrySet().stream().sorted(Comparator.comparingInt(e->e.getKey().getY()))
            .forEach(e->all.put(origin.offset(e.getKey().rotate(rotation)),e.getValue().rotate(rotation)));
        // Keep equipment order intact, including paired blocks, kinetic inputs and fluids.
        machines.forEach((local,state)->{
            boolean shaft=local.getY()==0&&local.getZ()>=-2&&local.getZ()<=0&&(local.getX()==0||local.getX()==17);
            if(local.getX() < -8||local.getX()>(stage==1?8:25)||Math.abs(local.getZ())>8
                    ||(local.getY()<1&&!shaft)||local.getY()>14)
                throw new IllegalArgumentException("Machine outside industrial lot "+local);
            if(all.putIfAbsent(origin.offset(local.rotate(rotation)),orient(state,rotation))!=null)
                throw new IllegalArgumentException("Machine intersects factory shell at "+local);
        });
        Item refund=materials.containsKey(Items.WATER_BUCKET)||materials.containsKey(Items.LAVA_BUCKET)?Items.BUCKET:null;
        return new Works.Design(Collections.unmodifiableMap(all),Collections.unmodifiableMap(materials),refund);
    }
}
