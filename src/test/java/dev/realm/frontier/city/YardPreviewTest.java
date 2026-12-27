package dev.realm.frontier.city;

import static net.minecraft.world.level.block.Blocks.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Independent dry-land yards and open-ended, unglued side piers. Origin is the yard centre at water Y=0. */
public final class YardPreviewTest {
    private static final Path OUT=Path.of("build/reports/realm/shipyards");
    private static final int[] SIDES={-1,1};
    private static final BlockPos LAND=new BlockPos(0,0,0);
    private record Berth(int stage,int length,int halfBeam,int halfLength,int yardMinX,int yardMaxX,int yardTop){
        int inner(){return halfBeam+4;}
        int tip(){return length+3;}
    }
    private static final List<Berth> SIZES=List.of(
        new Berth(1,61,10,30,-5,6,9),
        new Berth(2,125,15,65,-8,6,9),
        new Berth(3,209,23,108,-8,8,14));
    private static final Direction[] SEA={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};
    private static final int[] NORTH_COUNT={0,544,1106,1860};
    private static final int[] EAST_COUNT={0,493,947,1562};

    private static void require(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }

    private static void verify(Berth berth,int turn,int drop,Map<BlockPos,BlockState> yard){
        int stage=berth.stage;
        Direction sea=SEA[turn];
        var cells=PierPlan.blocks(stage,turn,drop);
        require(cells==PierPlan.blocks(stage,turn,drop),"missing pier cache");
        require(PierPlan.blocks(0,turn,drop).isEmpty(),"unexpected initial pier");
        var dry=PierPlan.blocks(stage,turn,0);
        if(turn==0)require(dry.size()==NORTH_COUNT[stage],"north preview drift");
        if(turn==1||turn==3)require(dry.size()==EAST_COUNT[stage],"parallel preview drift");
        if(drop==1){
            require(cells.entrySet().containsAll(dry.entrySet()),"low water shifted the deck");
            long feet=dry.keySet().stream().filter(p->p.getY()==-1).count();
            require(cells.size()==dry.size()+feet,"wrong pile extension count");
            for(var p:dry.keySet())if(p.getY()==-1)
                require(cells.get(p.below()).is(SPRUCE_LOG),"missing pile extension "+p);
        }
        var apron=new HashSet<BlockPos>();
        for(var b:yard.keySet())apron.add(b.rotate(Rotation.values()[turn]));
        require(Collections.disjoint(apron,cells.keySet()),"pier overlaps dry yard");
        boolean side=(turn&1)==1;
        var stop=LAND.relative(sea,10).below(drop);
        var centre=stop.relative(sea,4+(side?berth.halfBeam:berth.halfLength));
        int west=centre.getX()-berth.halfBeam,east=centre.getX()+berth.halfBeam;
        int stern=centre.getZ()+berth.halfLength,bow=stern-berth.length+1;
        int minY=Integer.MAX_VALUE,prev=Integer.MIN_VALUE,stairs=0;
        for(var e:cells.entrySet()){
            var b=e.getKey();
            var state=e.getValue();
            int x=b.getX(),z=b.getZ(),depth=sea.getStepX()*x+sea.getStepZ()*z;
            minY=Math.min(minY,b.getY());
            require(b.getY()>=prev,"unstable installation order");
            prev=b.getY();
            require(depth>=9&&!state.isAir(),"pier inside shore or empty cell "+b);
            require(x<west-1||x>east+1||z<bow-1||z>stern+1,"occupied launch envelope "+b);
            if(side){
                require(z>=stern+5||x<=west-4||x>=east+4,"parallel exit obstructed "+b);
                require(Math.abs(z)>2||depth>=18+2*berth.halfBeam,"shore approach blocked "+b);
            }else{
                require(Math.abs(x)>=3&&(depth<=10||Math.abs(x)>=berth.inner()),"longitudinal exit blocked "+b);
            }
            if(state.is(LANTERN)){
                var support=cells.get(b.below());
                require(support!=null&&support.isFaceSturdy(EmptyBlockGetter.INSTANCE,b.below(),Direction.UP),
                    "lantern lacks a sturdy support "+b);
            }
            if(state.is(SPRUCE_SLAB)){
                var expected=b.getY()==1?SlabType.TOP:SlabType.BOTTOM;
                require(state.getValue(SlabBlock.TYPE)==expected,"wrong half slab "+b);
            }
            if(state.is(SPRUCE_STAIRS)){
                stairs++;
                require(state.getValue(StairBlock.FACING)==sea&&cells.get(b.below()).is(OAK_PLANKS)
                    &&apron.contains(b.below().relative(sea.getOpposite())),"stair does not meet yard "+b);
            }
        }
        require(minY==-1-drop&&stairs==6,"water level or shore links");
        for(var b:BlockPos.betweenClosed(stop.offset(-1,-1,-1),stop.offset(1,3,1)))
            require(!cells.containsKey(b)&&!apron.contains(b),"chest boat obstruction "+b);
        if(side){
            int sign=sea.getStepX(),inner=18+2*berth.halfBeam;
            for(int z=bow+10;z<stern+5;z++){
                if(Math.abs(z)>=3)passage(cells,10*sign,z);
                passage(cells,inner*sign,z);
                passage(cells,(inner+1)*sign,z);
            }
            for(int d=9;d<=inner+2;d++){
                passage(cells,d*sign,stern+5);
                passage(cells,d*sign,stern+6);
            }
        }else{
            int sign=sea.getStepZ(),tip=(sign<0?-bow:stern)-10;
            for(int s:SIDES){
                for(int d=3;d<=berth.inner()+1;d++){
                    passage(cells,d*s,9*sign);
                    passage(cells,d*s,10*sign);
                }
                for(int d=11;d<=tip;d++){
                    passage(cells,berth.inner()*s,d*sign);
                    passage(cells,(berth.inner()+1)*s,d*sign);
                }
                require(!cells.containsKey(new BlockPos(berth.inner()*s,1,(tip+1)*sign)),"tip overrun");
            }
        }
        // The two inshore halves of a parallel pier meet through the original loading apron.
        var rest=new HashSet<>(cells.keySet());
        rest.addAll(apron);
        var queue=new ArrayDeque<BlockPos>();
        queue.add(LAND);rest.remove(LAND);
        while(!queue.isEmpty()){
            var b=queue.removeFirst();
            for(var dir:Direction.values()){
                var n=b.relative(dir);
                if(rest.remove(n))queue.add(n);
            }
        }
        require(rest.isEmpty(),"unattached pier section "+rest.stream().limit(3).toList());
    }

    private static void passage(Map<BlockPos,BlockState> cells,int x,int z){
        var floor=new BlockPos(x,1,z);
        require(cells.containsKey(floor)&&!cells.containsKey(floor.above())&&!cells.containsKey(floor.above(2)),
            "unsafe walking lane "+floor);
    }

    private static void export(String id,Map<BlockPos,BlockState> parts,BlockPos expectedMin,BlockPos expectedMax)throws Exception{
        var box=BoundingBox.encapsulatingPositions(parts.keySet()).orElseThrow();
        var lo=new BlockPos(box.minX(),box.minY(),box.minZ());
        var hi=new BlockPos(box.maxX(),box.maxY(),box.maxZ());
        require(lo.equals(expectedMin)&&hi.equals(expectedMax),id+" bounds "+lo+" / "+hi);
        var states=new TreeMap<BlockPos,CompoundTag>();
        var counts=new TreeMap<String,Integer>();
        parts.forEach((p,b)->{
            var tag=NbtUtils.writeBlockState(b);
            states.put(p,tag);
            counts.merge(tag.getString("Name"),1,Integer::sum);
        });
        var file=OUT.resolve(id+".nbt");
        FleetSchematic.write(states,new CompoundTag(),file,16L*1024*1024,Map.of(),new ListTag());
        require(Files.size(file)<=256000,"oversize yard schematic "+id);
        var rows=new ArrayList<String>();
        rows.add("block,occupied_cells");
        counts.forEach((name,total)->rows.add(name+","+total));
        Files.write(OUT.resolve(id+".csv"),rows);
        System.out.println("YARD "+id+" min="+lo.toShortString()+" size="+hi.subtract(lo).offset(1,1,1).toShortString());
    }

    public static void main(String[] args)throws Exception{
        WharfTest.bootstrap();
        Files.createDirectories(OUT);
        for(var berth:SIZES){
            var yard=Wharf.design(Architecture.Region.HARBOR,berth.stage).blocks();
            require(yard.containsKey(LAND),"yard centre");
            for(int turn=0;turn<4;turn++)for(int drop=0;drop<=1;drop++)verify(berth,turn,drop,yard);
            export("yard_"+berth.stage,yard,new BlockPos(berth.yardMinX,0,-8),new BlockPos(berth.yardMaxX,berth.yardTop,8));
            int half=berth.inner()+3;
            export("slip_"+berth.stage,PierPlan.blocks(berth.stage,0,0),
                new BlockPos(-half,-1,-berth.tip()),new BlockPos(half,6,-9));
            export("parallel_"+berth.stage,PierPlan.blocks(berth.stage,1,0),
                new BlockPos(9,-1,berth.halfLength-berth.length+11),
                new BlockPos(21+2*berth.halfBeam,6,berth.halfLength+7));
        }
        System.out.println("YardPreviewTest OK 24 pier variants: shore, water, bins, hull clearance, supports and aisles");
    }
}
