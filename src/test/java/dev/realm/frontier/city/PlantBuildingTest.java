package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import static net.minecraft.world.level.block.Blocks.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Runs after vanilla bootstrap in WharfTest. Machine registry and real work are covered in BuildProof. */
public final class PlantBuildingTest {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError("factory "+why);}
    public static void main(String[] args){
        WharfTest.bootstrap();
        for(var aged:List.of(COPPER_BLOCK,EXPOSED_COPPER,WEATHERED_COPPER,OXIDIZED_COPPER,WAXED_COPPER_BLOCK,
                WAXED_EXPOSED_COPPER,WAXED_WEATHERED_COPPER,WAXED_OXIDIZED_COPPER))
            check(PlantBuilding.aligned(COPPER_BLOCK.defaultBlockState(),aged.defaultBlockState()),"copper age");
        check(!PlantBuilding.aligned(COPPER_BLOCK.defaultBlockState(),AIR.defaultBlockState()),"missing copper");
        check(!PlantBuilding.aligned(COPPER_BLOCK.defaultBlockState(),CUT_COPPER.defaultBlockState()),"cut copper");
        var variants=new HashSet<Map<BlockPos,BlockState>>();
        check(PlantBuilding.types().size()==6&&!PlantBuilding.offered(Plant.PLATE),"supported production lines");
        var ordinary=PlantBuilding.types().stream().filter(kind->kind!=Plant.IRONWORKS).toList();
        for(var region:Architecture.Region.values())for(var kind:ordinary){
            Map<BlockPos,BlockState> prior=Map.of();
            for(int stage=1;stage<=3;stage++){
                var plan=IndustrialHall.shell(region,kind,stage);
                check(plan.size()>prior.size()&&plan.entrySet().containsAll(prior.entrySet()),"non-additive upgrade "+region+" "+kind+" "+stage);
                final var previous=prior;
                check(plan.keySet().stream().anyMatch(pos->pos.getY()==0&&!previous.containsKey(pos)),"missing foundation "+kind+" "+stage);
                for(var pos:plan.keySet()){
                    int x=pos.getX(),z=pos.getZ(),y=pos.getY();
                    int a=Math.abs(x<9?x:x-17),b=Math.abs(z);
                    check(x>=-8&&x<=(stage>=2?25:8)&&b<=8&&y>=0&&y<12,"lot bounds "+pos);
                    check(y!=0||a!=0||z>0||z< -2,"buried shaft "+pos);
                    check(y==0||a>1||b>1,"blocked rooftop line");
                    check(y==0||y>3||a>1&&b>1,"blocked main aisle");
                    check(y==0||y>3||a!=4||z<3,"blocked loading door");
                }
                prior=plan;
            }
            variants.add(prior);
        }
        check(variants.size()==Architecture.Region.values().length*ordinary.size(),"region and factory palettes");
        for(int site=0;site<SIZE;site++)for(int turn=0;turn<4;turn++){
            int wing=PlantBuilding.wing(site,turn);
            BlockPos end=new BlockPos(x(site),0,z(site)).offset(new BlockPos(5,0,0).rotate(Rotation.values()[turn]));
            int expected=valid(site)?cell(end.getX()/5,end.getZ()/5):-1;
            check(wing==(valid(expected)?expected:-1),"wing wrap or town centre "+site+"/"+turn);
        }
        TownBook book=new TownBook();
        Town t=new Town(UUID.randomUUID(),UUID.randomUUID(),new BlockPos(5,64,-3),"云川");
        book.towns.put(t.seal,t);
        Plot q=new Plot(Zone.MILL);q.plant=Plant.QUARRY;q.autoGrow=false;
        q.built=true;q.upgrading=true;q.stage=2;q.rise=2;
        t.plots.put(13,q);
        Plot house=new Plot(Zone.MILL);house.house=TownShops.House.ALCHEMY;house.built=true;house.stage=1;
        t.plots.put(16,house);
        for(Rotation turn:Rotation.values()){
            q.quarterTurns=turn.ordinal();
            var expected=t.spot(13).offset(new BlockPos(-4,1,3).rotate(turn));
            check(expected.equals(PlantBuilding.at(t,13,q,-4,1,3)),"entry rotation "+turn);
            var barrel=BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.SOUTH);
            var rotated=PlantBuilding.orient(barrel,turn);
            check(rotated.getValue(BarrelBlock.FACING)==turn.rotate(Direction.SOUTH),"barrel rotation");
            check(PlantBuilding.aligned(rotated,rotated.setValue(BarrelBlock.OPEN,true)),"open barrel");
            check(!PlantBuilding.aligned(rotated,rotated.setValue(BarrelBlock.FACING,Direction.UP)),"wrong barrel face");
            var hopper=HOPPER.defaultBlockState().setValue(HopperBlock.FACING,Direction.WEST);
            rotated=PlantBuilding.orient(hopper,turn);
            check(rotated.getValue(HopperBlock.FACING)==turn.rotate(Direction.WEST),"restricted direction");
            check(PlantBuilding.aligned(rotated,rotated.setValue(HopperBlock.ENABLED,false)),"powered hopper");
            check(!PlantBuilding.aligned(rotated,rotated.setValue(HopperBlock.FACING,Direction.DOWN)),"wrong hopper face");
            var shaft=OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS,Direction.Axis.Z);
            check(PlantBuilding.orient(shaft,turn).getValue(BlockStateProperties.AXIS)==turn.rotate(Direction.SOUTH).getAxis(),"shaft axis");
        }
        q.quarterTurns=0;
        q.stage=1;q.upgrading=false;
        check(!t.occupied(14)&&t.claim(14)<0,"wing locked before purchase");
        t.districts.put(14,Zone.HOME);
        check(PlantBuilding.expansionIssue(t,13,q)!=null,"zoning collision");
        t.districts.remove(14);
        t.plots.put(14,new Plot(Zone.ROAD));
        check(PlantBuilding.expansionIssue(t,13,q)!=null,"pending road collision");
        t.plots.remove(14);
        check(PlantBuilding.expansionIssue(t,13,q)==null,"available wing");
        check(PlantBuilding.surveyLots(13,q).equals(List.of(14))&&PlantBuilding.height(q)==14,"ordinary expansion footprint");
        q.upgrading=true;
        check(t.occupied(14)&&t.claim(14)==13&&t.plots.size()==2,"merged lot mapping");
        var pad=t.origin(14).above(q.rise-1);
        q.pad.add(pad);
        var tag=book.save(new CompoundTag(),null);
        check(tag.getInt("Version")==9,"later workshop downgraded version");
        var restored=TownBook.load(tag,null).towns.get(t.seal);
        var lot=restored.plots.get(13);
        check(lot.plant==Plant.QUARRY&&!lot.legacyPlant&&!lot.autoGrow&&lot.stage==1&&lot.upgrading&&lot.rise==2
            &&lot.quarterTurns==0&&lot.pad.contains(pad)&&restored.claim(14)==13,"active expansion round trip");
        check(restored.plots.get(16).house==TownShops.House.ALCHEMY&&restored.plots.get(16).plant==null,"workshop collision");
        t.plots.put(14,new Plot(Zone.FIELD));
        try{
            TownBook.load(book.save(new CompoundTag(),null),null);
            throw new AssertionError("overlapping save was accepted");
        }catch(IllegalStateException expected){}
        t.plots.remove(14);
        q.upgrading=false;q.pad.clear();
        check(!t.occupied(14),"cancel releases wing");
        q.stage=2;
        check(t.claim(14)==13,"completed wing");
        q.upgrading=true;q.upgrading=false;
        check(t.claim(14)==13,"cancelling phase three must keep wing");
        var v8=book.save(new CompoundTag(),null);
        v8.putInt("Version",8);
        var former=v8.getList("Towns",10).getCompound(0).getList("Plots",10).getCompound(0);
        former.remove("Wing");former.remove("LegacyPlant");
        var legacy=TownBook.load(v8,null);
        var old=legacy.towns.get(t.seal);
        check(old.plots.get(13).legacyPlant&&!old.occupied(14)&&!old.plots.get(13).pending()&&!Works.grows(old,old.plots.get(13)),"old one-parcel factory frozen");
        check(TownBook.load(legacy.save(new CompoundTag(),null),null).towns.get(t.seal).plots.get(13).legacyPlant,"legacy survives resave");
        growth();
        ironworks();
        t.plots.remove(13);
        var older=book.save(new CompoundTag(),null);
        check(older.getInt("Version")==7&&TownBook.load(older,null).towns.get(t.seal).plots.get(16).autoGrow,"legacy workshop");
        System.out.println("FACTORY_SHELL PASS regions="+variants.size()+" stages=3 rotations=4");
    }
    private static Plot built(Town t,int tile,Zone zone,int stage){
        check(!t.occupied(tile),"test setup overlaps "+tile);
        var lot=new Plot(zone);lot.built=true;lot.stage=stage;t.plots.put(tile,lot);return lot;
    }
    private static void ironworks(){
        for(int turn=0;turn<4;turn++){
            TownBook book=new TownBook();
            Town t=new Town(UUID.randomUUID(),UUID.randomUUID(),new BlockPos(17,80,52),"铁乡");
            book.towns.put(t.seal,t);
            var lot=new Plot(Zone.MILL);
            lot.plant=Plant.IRONWORKS;lot.quarterTurns=turn;lot.rise=-1;
            int tile=6,other=PlantBuilding.wing(tile,turn);
            check(PlantBuilding.expansionIssue(t,tile,lot)!=null,"ironworks below rank three");
            t.plots.put(tile,lot);
            built(t,10,Zone.ROAD,1);built(t,15,Zone.ROAD,1);built(t,20,Zone.FIELD,1);
            built(t,21,Zone.HOME,1);built(t,22,Zone.HOME,1);built(t,13,Zone.MILL,2).plant=Plant.MILL;
            check(Works.level(t)==3&&PlantBuilding.height(lot)==18,"ironworks unlocked");
            check(PlantBuilding.surveyLots(tile,lot).equals(List.of(tile,other)),"both lots surveyed at reservation");
            check(t.claim(other)==tile&&t.occupied(other)&&PlantBuilding.expansionIssue(t,tile,lot)==null,"initial claim");
            t.districts.put(other,Zone.HOME);
            check(PlantBuilding.expansionIssue(t,tile,lot)!=null,"do not replace neighbour district");
            t.districts.remove(other);
            t.plots.put(other,new Plot(Zone.ROAD));
            check(PlantBuilding.expansionIssue(t,tile,lot)!=null,"do not overwrite pending road");
            t.plots.remove(other);
            for(int stage=0;stage<=3;stage++){
                lot.stage=stage;lot.built=stage>0;lot.autoGrow=stage!=1;
                check(lot.assembling()==(stage<3),"commissioning before phase three");
                if(stage==0)lot.pad.add(t.origin(other).above(lot.rise-2));else lot.pad.clear();
                if(stage>0)check(PlantBuilding.surveyLots(tile,lot).isEmpty(),"standing pillars treated as obstruction");
                check(IndustrialTech.unlocks(IndustrialTech.completed(t),Plant.IRONWORKS)==(stage==3),"partial work as evidence");
                for(boolean pending:new boolean[]{false,true}){
                    if(pending&&(stage==0||stage==3))continue;
                    lot.upgrading=pending;
                    var tag=book.save(new CompoundTag(),null);
                    check(tag.getInt("Version")==10,"later regular plant downgraded ledger");
                    var restored=TownBook.load(tag,null).towns.get(t.seal);
                    var line=restored.plots.get(tile);
                    check(line.plant==Plant.IRONWORKS&&line.stage==stage&&line.built==lot.built&&line.upgrading==pending
                        &&line.autoGrow==lot.autoGrow&&line.quarterTurns==turn&&line.rise==lot.rise&&line.pad.equals(lot.pad)
                        &&line.pending()==lot.pending()&&restored.claim(other)==tile&&restored.claim(14)==13,"ironworks mixed save");
                    tag.getList("Towns",10).getCompound(0).getList("Plots",10).getCompound(0).remove("Wing");
                    try{
                        TownBook.load(tag,null);
                        throw new AssertionError("missing ironworks wing accepted");
                    }catch(IllegalStateException expected){}
                }
                lot.upgrading=false;
                check(t.claim(other)==tile,"paused work releases its foundations");
            }
            t.plots.remove(tile);
            check(!t.occupied(other)&&book.save(new CompoundTag(),null).getInt("Version")==9,"removal releases lots");
        }
    }
    private static void population(Town t,int count){
        while(t.living()<count){
            var id=UUID.randomUUID();
            t.people.put(id,new Person(id,"营造工",0,5,5,5));
        }
    }
    private static void growth(){
        var t=new Town(UUID.randomUUID(),UUID.randomUUID(),BlockPos.ZERO,"云川");
        built(t,0,Zone.ROAD,1);built(t,10,Zone.HOME,1);built(t,20,Zone.FIELD,1);
        check(Works.level(t)==1,"settlement");
        built(t,6,Zone.MILL,2).plant=Plant.QUARRY;
        check(Works.level(t)==2,"first workshop");
        built(t,5,Zone.ROAD,1);built(t,15,Zone.HOME,1);
        check(Works.level(t)==3,"chartered town");
        var expansion=built(t,8,Zone.MILL,1);expansion.plant=Plant.MILL;expansion.upgrading=true;
        built(t,11,Zone.ROAD,1);population(t,8);
        check(Works.level(t)==3,"pending upgrade counted twice");
        expansion.stage=2;expansion.upgrading=false;
        check(Works.level(t)==4,"industrial town");
        built(t,3,Zone.MILL,2).plant=Plant.WASH;
        for(int tile:new int[]{1,2,14})built(t,tile,Zone.HOME,1);
        population(t,13);check(Works.level(t)==4,"premature population milestone");
        population(t,14);check(Works.level(t)==5,"trading capital");
        built(t,13,Zone.WHARF,2);
        for(int tile:new int[]{16,17,18,19})built(t,tile,Zone.HOME,1);
        population(t,20);
        check(Works.level(t)==6&&Works.levelName(t).equals("大都会"),"metropolis");
        t.plots.remove(13);check(Works.level(t)==5,"lost industrial berth");
    }
}
