package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/** Prebuilt 6th tier industrial district for the isolated port tour. */
public final class CrownIndustry {
    private CrownIndustry(){}
    private static void require(boolean ok,String reason){
        if(!ok)throw new AssertionError("CrownIndustry: "+reason);
    }
    private static void add(Town t,int tile,Zone zone,int stage,Plant kind){
        require(!t.occupied(tile),"claimed fixture "+tile);
        Plot lot=Works.draft(t,tile,zone);
        lot.plant=kind;lot.built=true;lot.stage=stage;
        if(kind!=null){
            lot.quarterTurns=0;
            require(!t.occupied(PlantBuilding.wing(tile,0)),"claimed adjacent fixture "+tile);
        }
        require(t.plots.putIfAbsent(tile,lot)==null,"duplicate fixture "+tile);
    }
    private static void place(ServerLevel w,BlockPos at,BlockState state,int flags){
        require(w.getBlockState(at).isAir()&&w.getBlockEntity(at)==null,"occupied position "+at);
        require(w.setBlock(at,state,flags),"cannot place "+state+" at "+at);
    }
    private static void check(ServerLevel w,Town t,int tile){
        Plot lot=t.plots.get(tile);
        // A formed pair of Create wheels fails the pre-placement canSurvive predicate.
        // Compare the installed assembly through the same dynamic check as production.
        if(Works.intact(w,t,tile,lot.zone))return;
        for(var entry:Works.completed(t,tile).blocks().entrySet()){
            var actual=w.getBlockState(entry.getKey());
            require(PlantBuilding.aligned(entry.getValue(),actual),
                "tile "+tile+" at "+entry.getKey()+" expected "+entry.getValue()+" got "+actual);
        }
        throw new AssertionError("CrownIndustry: incomplete structure "+tile);
    }
    static Town build(ServerPlayer p,BlockPos c){
        BuildProof.isolated(p);
        ServerLevel w=p.serverLevel();
        require(p.mayBuild()&&p.distanceToSqr(c.getCenter())<=64*64&&w.isPositionEntityTicking(c)&&Works.free(w,c),
            "stand within the loaded exhibit site");
        require(w.hasChunksAt(c.offset(-42,-4,-42),c.offset(42,14,25)),"load entire industrial quarter first");
        TownBook ledger=TownBook.get(p.server);
        require(ledger.towns.values().stream().noneMatch(t->t.centre.distSqr(c)<85*85),"overlapping town");
        Town t=new Town(UUID.randomUUID(),p.getUUID(),c,"澄港");
        t.region=Architecture.Region.RIVER.ordinal();
        for(int tile:new int[]{0,11})add(t,tile,Zone.ROAD,1,null);
        add(t,5,Zone.FIELD,1,null);
        for(int tile:new int[]{10,15,16,17,18,19,20,21,22,23,24})add(t,tile,Zone.HOME,3,null);
        add(t,6,Zone.MILL,3,Plant.QUARRY);
        add(t,1,Zone.MILL,3,Plant.PACK);
        add(t,3,Zone.MILL,3,Plant.WASH);
        add(t,8,Zone.MILL,3,Plant.MILL);
        add(t,13,Zone.MILL,3,Plant.POWER);
        for(int site:new int[]{1,3,6,8,13})require(t.claim(site+1)==site,"east wing "+site);

        int fixture=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
        for(var entry:t.plots.entrySet()){
            int tile=entry.getKey();
            var plan=Works.completed(t,tile);
            plan.blocks().forEach((pos,state)->place(w,pos,state,fixture));
            // Expose the completed machine to its neighbours only after all belt segments,
            // liquid containment, shafts and opposite wheels exist.
            if(entry.getValue().plant!=null)plan.blocks().forEach((pos,state)->{
                if(state.hasBlockEntity())w.updateNeighborsAt(pos,state.getBlock());
            });
            check(w,t,tile);
        }

        place(w,c,Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.UP),Block.UPDATE_ALL);
        var box=(BarrelBlockEntity)w.getBlockEntity(c);
        require(box!=null,"missing depot");
        box.getPersistentData().putUUID(Works.STAMP,t.seal);
        box.setItem(0,new ItemStack(Items.BREAD,64));
        for(int i=1;i<4;i++)box.setItem(i,new ItemStack(Items.BREAD,64));box.setChanged();
        var bed=Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
        place(w,c.east(),bed.setValue(BedBlock.PART,BedPart.FOOT),fixture);
        place(w,Works.campHead(t),bed.setValue(BedBlock.PART,BedPart.HEAD),fixture);
        t.camp=true;
        ledger.towns.put(t.seal,t);
        require(Works.depot(w,t)==box&&Works.campReady(w,t)&&Residents.beds(w,t).size()>=5,"depot, camp and beds");

        for(int i=0;i<22;i++){
            t.nextArrival=w.getGameTime();
            String reason=Residents.arrive(w,t,null);
            require(reason==null,"resident "+i+" "+reason);
            Person resident=new ArrayList<>(t.people.values()).get(i);
            var villager=Residents.present(w,t,resident);
            require(villager!=null,"missing adult "+i);
            var pos=c.offset(-6+2*(i%7),0,3+i/7);
            require(w.getBlockState(pos).isAir()&&w.getBlockState(pos.above()).isAir()
                &&w.getBlockState(pos.below()).isSolid(),"clear fixture near "+pos);
            villager.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,i==0?135:90,0);
            Residents.schedule(villager,w);
            resident.job=i==0?Job.BUILD:i<5?Job.FARM:i<8?Job.BAKE:Job.REST;
            resident.night=!working(w.getDayTime(),false);
        }
        require(t.living()==22&&Works.level(t)==6&&Works.stock(box,Items.CHAIN)==0
             &&t.governor!=null&&City.local(p,t),"population and depot");
        t.log(w.getGameTime(),"澄港 · 东南五厂，西市王庭，东港观舰。");
        ledger.setDirty();
        System.out.println("REALM_CROWN CITY rank="+Works.level(t)+" residents="+t.living()+" beds="+Residents.beds(w,t).size()+" depot="+c);
        return t;
    }
}
