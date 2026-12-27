package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static net.minecraft.world.level.block.Blocks.*;

import java.util.*;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.RailShape;

/** A disposable settlement beside the freight siding. The fixture supplies one bill at a time.
 * The live town scheduler owns both upgrades, pathfinding, placement, payment and experience. */
public final class IronDistrict {
    public static final int TILE=6;
    private static final int WING=7, FIXTURE=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
    private IronDistrict(){}
    private record Witness(String world,UUID town,UUID builder,long tick,long time){}
    private static Witness run;
    private static int stage,xp;
    private static long report;
    private static Works.Design order;
    private static Map<Item,Integer> expected;

    private static void check(boolean ok,String issue){
        if(!ok)throw new AssertionError("IronDistrict: "+issue);
    }
    private static void place(ServerLevel w,BlockPos pos,BlockState state){
        check(w.getBlockState(pos).isAir()&&w.getBlockEntity(pos)==null&&Works.free(w,pos),"fixture occupied "+pos);
        check(w.setBlock(pos,state,FIXTURE),"fixture placement failed "+pos+" "+state);
    }
    private static void plot(ServerLevel w,Town t,int tile,Zone zone,int tier){
        check(!t.occupied(tile),"fixture plot conflict "+tile);
        var lot=Works.draft(t,tile,zone);
        lot.built=true;lot.stage=tier;
        t.plots.put(tile,lot);
        Works.completed(t,tile).blocks().forEach((pos,state)->place(w,pos,state));
        check(Works.intact(w,t,tile,zone),"incomplete fixture plot "+tile);
    }
    private static void pavement(ServerLevel w,BlockPos pos,Block block){
        check(w.getBlockState(pos).is(GRASS_BLOCK)&&Works.free(w,pos),"expected grass "+pos);
        check(w.setBlock(pos,block.defaultBlockState(),FIXTURE),"paving "+pos);
    }
    private static void streets(ServerLevel w,BlockPos o){
        // Flush stone paving keeps the builder's south approach open at both work sites.
        for(int x=-11;x<=25;x++)for(int z=9;z<=14;z++){
            Block stone=z==9||z==14?STONE_BRICKS:(x+z)%7==0?ANDESITE:POLISHED_ANDESITE;
            pavement(w,o.offset(x,-1,z),stone);
        }
        for(int x=23;x<=25;x++)for(int z=15;z<=18;z++)pavement(w,o.offset(x,-1,z),STONE_BRICKS);
        for(int x=-1;x<=1;x++)for(int z=15;z<=25;z++)pavement(w,o.offset(x,-1,z),x==0?ANDESITE:STONE_BRICKS);
        // A low rail siding wraps the west and north edges, outside the reserved 34 by 17.
        for(int z=-13;z<=32;z++){
            for(int dx=-1;dx<=1;dx++)pavement(w,o.offset(-14+dx,-1,z),z%2==0?SPRUCE_PLANKS:TUFF);
            place(w,o.offset(-14,0,z),RAIL.defaultBlockState().setValue(RailBlock.SHAPE,
                z==-13?RailShape.SOUTH_EAST:RailShape.NORTH_SOUTH));
        }
        for(int x=-13;x<=56;x++){
            if(x>-13)for(int dz=-1;dz<=1;dz++)pavement(w,o.offset(x,-1,-13+dz),x%2==0?SPRUCE_PLANKS:TUFF);
            place(w,o.offset(x,0,-13),RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST));
        }
        for(int x=-18;x<=-16;x++)for(int z=-7;z<=7;z++)
            place(w,o.offset(x,0,z),(x==-16?STONE_BRICKS:SPRUCE_PLANKS).defaultBlockState());
        for(int z:new int[]{-6,6}){
            for(int y=1;y<=3;y++)place(w,o.offset(-18,y,z),DARK_OAK_FENCE.defaultBlockState());
            place(w,o.offset(-18,4,z),LANTERN.defaultBlockState());
        }
    }
    private static UUID settle(ServerLevel w,Town t,BarrelBlockEntity box){
        int[][] points={{17,14},{21,16},{20,20},{13,19},{25,13}};
        box.setItem(0,new ItemStack(Items.BREAD,points.length*3));
        UUID worker=null;
        for(int i=0;i<points.length;i++){
            t.nextArrival=w.getGameTime();
            String reason=Residents.arrive(w,t,null);
            check(reason==null,"arrival "+i+" "+reason);
            Person resident=new ArrayList<>(t.people.values()).get(i);
            var v=Residents.present(w,t,resident);
            check(v!=null&&resident.age(w.getGameTime())>=18,"missing adult "+i);
            var at=t.origin(TILE).offset(points[i][0],0,points[i][1]);
            v.moveTo(at.getX()+.5,at.getY(),at.getZ()+.5,180,0);
            check(w.noCollision(v)&&w.getBlockState(at.below()).isFaceSturdy(w,at.below(),Direction.UP),
                "bad resident starting point "+at);
            Residents.schedule(v,w);
            resident.job=i==0?Job.BUILD:Job.REST;
            resident.pinned=true;
            resident.night=!working(w.getDayTime(),false);
            if(i==0)worker=resident.id;
        }
        check(worker!=null&&t.living()==5&&box.isEmpty(),"five arrivals and bread debit");
        return worker;
    }
    private static void stock(Town t,BarrelBlockEntity box,Person worker){
        order=Works.next(t,TILE);
        var supplies=new ArrayList<ItemStack>();
        expected=new LinkedHashMap<>();
        order.cost().forEach((item,count)->{
            int needed=count-Works.stock(box,item);
            expected.put(item,Math.max(0,-needed));
            while(needed>0){
                var stack=new ItemStack(item);
                int n=Math.min(needed,stack.getMaxStackSize());
                stack.setCount(n);supplies.add(stack);needed-=n;
            }
        });
        check(Works.tradeBundle(box,Map.of(),supplies)&&Works.canAfford(box,order),
            "bill "+(stage+1)+" stacks="+supplies.size()+" "+Works.shortage(box,order));
        if(order.refund()==Items.BUCKET)
            expected.put(Items.BUCKET,Works.stock(box,Items.BUCKET)+order.cost().getOrDefault(Items.WATER_BUCKET,0)
                +order.cost().getOrDefault(Items.LAVA_BUCKET,0));
        xp=worker.experience.getOrDefault(Job.BUILD,0);
        System.out.println("REALM_IRON SUPPLY phase="+(stage+1)+" stacks="+supplies.size()+" blocks="+order.blocks().size());
    }
    public static Town prepare(ServerPlayer p,BlockPos origin){
        String name=BuildProof.isolated(p);
        var w=p.serverLevel();
        var c=origin.offset(17,0,17);
        var ledger=TownBook.get(p.server);
        check(p.distanceToSqr(c.getCenter())<=64*64&&w.isPositionEntityTicking(c)&&Works.free(w,c)
            &&w.hasChunksAt(c.offset(-42,-2,-42),c.offset(42,18,42)),"load full town and stand by depot "+c);
        check(ledger.towns.values().stream().noneMatch(old->old.centre.distSqr(c)<85*85),"overlapping district");
        var t=new Town(UUID.randomUUID(),p.getUUID(),c,"石梁镇");
        t.region=Architecture.Region.RIVER.ordinal();
        check(t.origin(TILE).equals(origin)&&t.origin(WING).equals(origin.east(17)),"site alignment");
        plot(w,t,8,Zone.ROAD,1);plot(w,t,13,Zone.ROAD,1);
        plot(w,t,9,Zone.HOME,3);plot(w,t,14,Zone.HOME,2);
        plot(w,t,18,Zone.FIELD,1);plot(w,t,19,Zone.MILL,2);
        streets(w,origin);
        place(w,c,BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.UP));
        var box=(BarrelBlockEntity)w.getBlockEntity(c);
        check(box!=null,"missing town depot");
        box.getPersistentData().putUUID(Works.STAMP,t.seal);
        var bed=WHITE_BED.defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
        place(w,c.east(),bed.setValue(BedBlock.PART,BedPart.FOOT));
        place(w,Works.campHead(t),bed.setValue(BedBlock.PART,BedPart.HEAD));
        t.camp=true;ledger.towns.put(t.seal,t);
        check(City.local(p,t)&&Works.depot(w,t)==box&&Works.campReady(w,t)&&Residents.beds(w,t).size()>=5,"camp");
        var worker=settle(w,t,box);
        check(Works.level(t)==3&&!t.occupied(TILE)&&!t.occupied(WING),"rank and free parcels");
        Item sheet=Plant.item("create:iron_sheet");
        check(sheet!=Items.AIR&&!IndustrialTech.known(w,t,Plant.IRONWORKS),"expected new settlement without sheet knowledge");
        box.setItem(0,new ItemStack(sheet));
        IndustrialTech.demonstrate(p,t);
        check(IndustrialTech.known(w,t,Plant.IRONWORKS)&&Works.stock(box,sheet)==1
            &&Works.trade(box,Map.of(sheet,1),null,0)&&box.isEmpty(),"demonstrate and retrieve sample");
        String reason=PlantBuilding.order(p,t,TILE,Plant.IRONWORKS,0);
        check(reason==null,"ironworks order: "+reason);
        var lot=t.plots.get(TILE);
        check(lot.pending()&&lot.stage==0&&lot.autoGrow&&lot.merged()&&t.claim(WING)==TILE
            &&Works.reserve(w,t,WING,Zone.ROAD,p)==null,"two-lot reservation");
        run=new Witness(name,t.seal,worker,w.getGameTime(),System.nanoTime());
        stage=0;report=0;
        stock(t,box,t.people.get(worker));
        ledger.setDirty();
        System.out.println("REALM_IRON START rank=3 residents=5 builder="+t.people.get(worker).name+" lot=6 wing=7 origin="+origin);
        return t;
    }
    public static boolean step(ServerPlayer p){
        String name=BuildProof.isolated(p);
        check(run!=null&&run.world.equals(name),"world changed");
        var t=TownBook.get(p.server).towns.get(run.town);
        check(t!=null&&t.owner.equals(p.getUUID())&&t.claim(WING)==TILE&&!t.plots.containsKey(WING),"district or wing lost");
        if(stage==3)return true;
        var w=p.serverLevel();
        var box=Works.depot(w,t);
        var worker=t.people.get(run.builder);
        var lot=t.plots.get(TILE);
        check(box!=null&&worker!=null&&worker.alive()&&worker.job==Job.BUILD&&lot!=null&&lot.plant==Plant.IRONWORKS
            &&lot.autoGrow&&lot.quarterTurns==0,"phase "+(stage+1)+" missing depot, order or builder");
        worker.night=!working(w.getDayTime(),false);
        long elapsed=w.getGameTime()-run.tick;
        if(lot.stage==stage){
            check(!PlantBuilding.working(w,t,TILE),"premature production phase "+(stage+1));
            boolean timeout=elapsed>=1800||System.nanoTime()-run.time>=TimeUnit.SECONDS.toNanos(90);
            if(elapsed>=report||timeout){
                var v=Residents.present(w,t,worker);
                String status="phase="+(stage+1)+" ticks="+elapsed+" pending="+lot.pending()+" task="+worker.task+
                    " at="+(v==null?"missing":v.blockPosition())+" stock="+Works.shortage(box,order)+" notice="+t.notice;
                if(timeout)throw new AssertionError("IronDistrict timeout "+status+" survey="+Works.survey(w,t,TILE,lot.zone,p));
                System.out.println("REALM_IRON WAIT "+status);report=elapsed+100;
            }
            return false;
        }
        int earned=worker.experience.getOrDefault(Job.BUILD,0);
        check(lot.built&&!lot.pending()&&lot.stage==stage+1&&earned>xp,"no worker completion phase "+(stage+1));
        expected.forEach((item,count)->check(Works.stock(box,item)==count,
            "phase "+(stage+1)+" debit "+item+" expected "+count+" got "+Works.stock(box,item)));
        if(!Works.intact(w,t,TILE,Zone.MILL)){
            Works.completed(t,TILE).blocks().forEach((pos,state)->check(IronWorks.aligned(state,w.getBlockState(pos)),
                "phase "+lot.stage+" mismatch "+pos+" expected "+state+" got "+w.getBlockState(pos)));
            throw new AssertionError("IronDistrict structure incomplete phase "+lot.stage);
        }
        stage=lot.stage;
        check(PlantBuilding.working(w,t,TILE)==(stage==3),"commissioning gate phase "+stage);
        System.out.println("REALM_IRON BUILT phase="+stage+" paid=true xp="+earned+" ticks="+elapsed);
        if(stage<3){
            stock(t,box,worker);
            return false;
        }
        var people=new ArrayList<>(t.people.values());
        people.get(1).job=Job.FARM;people.get(2).job=Job.BAKE;
        check(Works.tradeBundle(box,Map.of(),List.of(new ItemStack(Items.BREAD,48))),"restore town food");
        order=null;expected=null;
        t.log(w.getGameTime(),"石梁镇 · 双脊铁工场三期竣工。");
        TownBook.get(p.server).setDirty();
        System.out.println("REALM_IRON PASS 3 resident phases, sheet sample withdrawn, two lots active");
        return true;
    }
}
