package dev.realm.frontier.city;

import static net.minecraft.world.level.block.Blocks.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Shipyard-centred templates. Ships always point north, regardless of the shoreline orientation. */
final class PierPlan {
    private record Berth(int length,int halfBeam,int halfLength){
        int inner(){return halfBeam+4;}
        // Ten blocks short of the seaward end. The hull is asymmetric about its assembly origin:
        // in the south the far end is the propeller, at (10 + 4 + halfLength) + halfLength.
        int tip(boolean south){return south?4+2*halfLength:length+3;}
    }
    private static final List<Berth> BERTHS=List.of(new Berth(61,10,30),new Berth(125,15,65),new Berth(209,23,108));
    private record Key(int stage,int quarterTurns,int waterDrop){}
    private static final Map<Key,Map<BlockPos,BlockState>> CACHE=new ConcurrentHashMap<>();

    /** A complete pier, not the difference from a smaller slip. Iteration installs supports first. */
    static Map<BlockPos,BlockState> blocks(int stage,int quarterTurns,int waterDrop){
        if(stage<0||stage>3||quarterTurns<0||quarterTurns>3||waterDrop<0||waterDrop>1)
            throw new IllegalArgumentException("Invalid pier stage, direction or water level");
        if(stage==0)return Map.of();
        return CACHE.computeIfAbsent(new Key(stage,quarterTurns,waterDrop),key->new PierPlan(key).build());
    }

    private final Key key;
    private final Map<BlockPos,BlockState> cells=new TreeMap<>();
    private PierPlan(Key key){this.key=key;}

    private Map<BlockPos,BlockState> build(){
        Berth berth=BERTHS.get(key.stage-1);
        if((key.quarterTurns&1)==0){
            pier(berth,-1);
            pier(berth,1);
        }else parallel(berth);
        return Collections.unmodifiableMap(cells);
    }

    private void put(int x,int y,int z,BlockState block){
        // Mirror the shore geometry, never rotate the vessel. Only the stair has a directed face.
        if(key.quarterTurns==2)z=-z;
        if(key.quarterTurns==3)x=-x;
        var b=new BlockPos(x,y,z);
        if(cells.putIfAbsent(b,block)!=null)throw new IllegalStateException("Pier overlap "+b);
    }
    private void put(int x,int y,int z,Block block){put(x,y,z,block.defaultBlockState());}
    private void timber(int x,int y,int z,Direction.Axis axis){
        put(x,y,z,STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,axis));
    }
    private void boards(int x,int z){
        put(x,1,z,SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
    }
    private void pile(int x,int z){
        for(int y=-1-key.waterDrop;y<=0;y++)put(x,y,z,SPRUCE_LOG);
    }

    private void pier(Berth berth,int s){
        int inside=berth.inner(),outer=inside+2;
        // No centre crossbar: the existing chest boat retains a straight approach through both arms.
        for(int d=3;d<=outer;d++){
            if(d<=5){
                put(d*s,0,-9,OAK_PLANKS);
                put(d*s,1,-9,SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,key.quarterTurns==2?Direction.SOUTH:Direction.NORTH));
            }else boards(d*s,-9);
            boards(d*s,-10);
            if(d%7==0||d==outer)pile(d*s,-10);
        }
        int tip=berth.tip(key.quarterTurns==2);
        for(int n=11;n<=tip;n++){
            int z=-n,fromTip=tip-n;
            boolean station=fromTip%12==0;
            for(int d=inside;d<=outer;d++){
                if(station)timber(d*s,1,z,Direction.Axis.X);
                else if(d==inside&&fromTip%6==0)put(d*s,1,z,OAK_PLANKS);
                else boards(d*s,z);
            }
            if(station){
                pile(s*inside,z);
                pile(s*outer,z);
                lamp(s*outer,s,z,fromTip==0);
            }else if(fromTip%12==6){
                pile(s*outer,z);
                put(s*outer,2,z,STRIPPED_SPRUCE_LOG);
                put(s*outer,3,z,POLISHED_BLACKSTONE_SLAB);
            }
        }
    }

    private void lamp(int x,int s,int z,boolean entrance){
        for(int y=2;y<=3;y++)put(x,y,z,SPRUCE_LOG);
        timber(x,4,z,Direction.Axis.X);
        timber(x+s,4,z,Direction.Axis.X);
        put(x+s,5,z,LANTERN);
        put(x,5,z,entrance?(s<0?RED_WOOL:LIME_WOOL):BLUE_WOOL);
        if(entrance){
            put(x,6,z,WHITE_WOOL);
            put(x,6,z+1,s<0?RED_WOOL:LIME_WOOL);
            put(x,5,z+1,WHITE_WOOL);
        }else put(x,6,z,SPRUCE_SLAB);
    }

    /** Eastern berth: turn the yard, never the ship. The two inshore walks meet via the existing apron. */
    private void parallel(Berth berth){
        int inner=18+2*berth.halfBeam;
        int stern=berth.halfLength;
        int tip=stern-berth.length+11; // terminate ten blocks aft of the bow
        int cross=stern+5;            // leave four full rows of water behind the stern
        for(int z=tip;z<cross;z++){
            if(Math.abs(z)>=3){
                // The inner walk fits entirely outside the yard's 17x17 parcel.
                if(Math.abs(z)<=5){
                    put(9,0,z,OAK_PLANKS);
                    put(9,1,z,SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,key.quarterTurns==3?Direction.WEST:Direction.EAST));
                }else boards(9,z);
                boards(10,z);
                if(Math.abs(z)>=8&&Math.abs(z)%12==8){
                    pile(9,z);
                    put(9,2,z,SPRUCE_LOG);
                    put(9,3,z,BLUE_WOOL);
                    put(9,4,z,LANTERN);
                }
            }
            int q=z-tip;
            for(int x=inner;x<=inner+2;x++){
                if(q%12==0)timber(x,1,z,Direction.Axis.X);
                else boards(x,z);
            }
            if(q%12==0){
                pile(inner,z);
                pile(inner+2,z);
                lamp(inner+2,1,z,q==0);
            }else if(q%12==6){
                pile(inner+2,z);
                put(inner+2,2,z,STRIPPED_SPRUCE_LOG);
                put(inner+2,3,z,POLISHED_BLACKSTONE_SLAB);
            }
        }
        // The only cross-connection is behind the propellers. No lintel, headwall or front gate.
        for(int x=9;x<=inner+2;x++){
            boards(x,cross);
            boards(x,cross+1);
            if(x%7==2||x==inner+2){
                timber(x,1,cross+2,Direction.Axis.Z);
                pile(x,cross+2);
                put(x,2,cross+2,STRIPPED_SPRUCE_LOG);
                put(x,3,cross+2,POLISHED_BLACKSTONE_SLAB);
            }else boards(x,cross+2);
        }
    }
}
