package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.Zone;
import static net.minecraft.world.level.block.Blocks.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Bootstrap-dependent template checks, without allocating a level or placing a block. */
public final class BlueprintProof {
    private static final BlockPos AT=new BlockPos(29,70,-13);
    private static final Rotation[] TURNS={Rotation.NONE,Rotation.CLOCKWISE_90,Rotation.CLOCKWISE_180,Rotation.COUNTERCLOCKWISE_90};
    private BlueprintProof(){}
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static Map<Item,Integer> expected(Zone z,int phase){
        if(z==Zone.FIELD)return Map.of(Items.DIRT,24,Items.WHEAT_SEEDS,24,Items.WATER_BUCKET,1,Items.OAK_PLANKS,16,Items.TORCH,2);
        if(z==Zone.ROAD)return Map.of(Items.COBBLESTONE,48,Items.OAK_LOG,4,Items.TORCH,2);
        int[] v=switch(phase){
            case 1->new int[]{32,64,64,8};
            case 2->new int[]{16,32,24,4};
            default->new int[]{24,48,48,4};
        };
        Map<Item,Integer> cost=new HashMap<>(Map.of(Items.OAK_LOG,v[0],Items.OAK_PLANKS,v[1],Items.COBBLESTONE,v[2],Items.GLASS,v[3],Items.TORCH,2));
        if(z==Zone.HOME)cost.put(Items.WHITE_BED,2);
        else{cost.put(Items.CRAFTING_TABLE,1);cost.put(Items.FURNACE,1);}
        return cost;
    }
    private static void support(Map<BlockPos,BlockState> blocks,BlockPos pos,Direction face){
        BlockState s=blocks.get(pos);
        if(s==null||!s.isFaceSturdy(EmptyBlockGetter.INSTANCE,pos,face))
            throw new AssertionError("missing support "+pos+" "+face+" "+s);
    }
    private static void grounded(Map<BlockPos,BlockState> blocks){
        var rest=new HashSet<>(blocks.keySet());var todo=new ArrayDeque<BlockPos>();
        for(var b:blocks.keySet())if(b.getY()==AT.getY()){rest.remove(b);todo.add(b);}
        while(!todo.isEmpty()){
            BlockPos here=todo.removeFirst();
            for(Direction d:Direction.values()){
                BlockPos q=here.relative(d);
                if(rest.remove(q))todo.add(q);
            }
        }
        if(!rest.isEmpty())throw new AssertionError("disconnected structure at "+rest.iterator().next());
    }
    private static void check(Zone z,int stage,Rotation rot,Works.Design d,Works.Design base,Works.Design previous){
        var blocks=d.blocks();
        require(!blocks.isEmpty()&&blocks.size()==base.blocks().size(),"empty or lossy rotation");
        if(z!=Zone.WHARF)require(expected(z,stage).equals(d.cost()),"wrong bill");
        require(d.refund()==(z==Zone.FIELD?Items.BUCKET:null),"wrong refund");
        if(previous!=null){
            require(blocks.size()>previous.blocks().size(),"extension is empty");
            previous.blocks().forEach((b,s)->{
                if(blocks.get(b)!=s)throw new AssertionError("extension changes "+b);
            });
        }
        base.blocks().forEach((b,s)->{
            var actual=blocks.get(AT.offset(b.subtract(AT).rotate(rot)));
            if(actual!=s.rotate(rot))throw new AssertionError("wrong orientation "+b);
        });
        if(rot==Rotation.NONE)grounded(blocks);
        int heads=0,feet=0,doors=0,crops=0,water=0,lights=0,benches=0,furnaces=0;
        for(var part:blocks.entrySet()){
            BlockPos b=part.getKey(),off=b.subtract(AT);BlockState s=part.getValue();
            require(Math.abs(off.getX())<=8&&Math.abs(off.getZ())<=8&&off.getY()>=0&&off.getY()<=14,"outside plot");
            require(!s.isAir()&&!s.is(CAMPFIRE)&&!s.is(FIRE),"invalid or burning block");
            if(s.getBlock() instanceof LeavesBlock)require(s.getValue(LeavesBlock.PERSISTENT),"decaying foliage");
            if(s.is(WHITE_BED)){
                Direction f=s.getValue(BedBlock.FACING);
                boolean head=s.getValue(BedBlock.PART)==BedPart.HEAD;
                var mate=blocks.get(b.relative(head?f.getOpposite():f));
                require(mate!=null&&mate.is(WHITE_BED)&&mate.getValue(BedBlock.FACING)==f
                    &&mate.getValue(BedBlock.PART)!=s.getValue(BedBlock.PART),"unpaired bed");
                support(blocks,b.below(),Direction.UP);
                require(!blocks.containsKey(b.above()),"obstructed sleeping space");
                if(head)heads++;else feet++;
            }
            if(s.is(OAK_DOOR)){
                boolean lower=s.getValue(DoorBlock.HALF)==DoubleBlockHalf.LOWER;
                var mate=blocks.get(lower?b.above():b.below());
                require(mate!=null&&mate.is(OAK_DOOR)&&mate.getValue(DoorBlock.FACING)==s.getValue(DoorBlock.FACING)
                    &&mate.getValue(DoorBlock.HALF)!=s.getValue(DoorBlock.HALF),"unpaired door");
                if(lower){
                    doors++;support(blocks,b.below(),Direction.UP);
                    BlockPos porch=b.relative(s.getValue(DoorBlock.FACING).getOpposite());
                    require(!blocks.containsKey(porch)&&!blocks.containsKey(porch.above()),"blocked entrance");
                }
            }
            if(s.is(WALL_TORCH)||s.is(LADDER)){
                var face=s.getValue(BlockStateProperties.HORIZONTAL_FACING);
                support(blocks,b.relative(face.getOpposite()),face);
                if(s.is(WALL_TORCH))lights++;
            }
            if(s.is(TORCH)){lights++;support(blocks,b.below(),Direction.UP);}
            if(s.getFluidState().is(net.minecraft.world.level.material.Fluids.WATER)||s.getFluidState().is(net.minecraft.world.level.material.Fluids.FLOWING_WATER)){water++;require(b.equals(AT),"irrigation misplaced");}
            if(s.is(WHEAT)){
                crops++;require(Math.abs(off.getX())<=2&&Math.abs(off.getZ())<=2&&off.getY()==1
                    &&blocks.get(b.below()).is(FARMLAND),"crop foundation");
            }
            if(s.is(CRAFTING_TABLE))benches++;
            if(s.is(FURNACE))furnaces++;
        }
        require(heads==feet&&heads==(z==Zone.HOME?stage*2:0),"wrong bed count");
        require(doors==(z==Zone.HOME?stage:z==Zone.MILL?stage-1:0),"wrong door count");
        require(furnaces==(z==Zone.MILL?stage:0)&&benches==furnaces+(z==Zone.WHARF?1:0),"workstations");
        require(lights==stage*2,"lighting cost");
        require(crops==(z==Zone.FIELD?24:0)&&water==(z==Zone.FIELD?1:0),"farmland");
    }
    public static void verify(){ verify("REALM_LAB"); }
    static void verify(String scope){
        int total=0;
        for(Zone zone:Zone.values())for(int region=0;region<Architecture.Region.values().length;region++)
            for(int type=0;type<Architecture.TYPES.length;type++)for(int turn=0;turn<4;turn++){
                Works.Design old=null;
                for(int phase=1;phase<=((zone==Zone.HOME||zone==Zone.MILL)?3:1);phase++){
                    try{
                        var base=Architecture.plan(zone,region,type,phase,0,AT);
                        var plan=Architecture.plan(zone,region,type,phase,turn,AT);
                        check(zone,phase,TURNS[turn],plan,base,old);
                        if(zone==Zone.WHARF){
                            Wharf.check(Architecture.Region.values()[region],plan);
                            require(plan.blocks().size()==new int[]{271,287,267,253,269,271}[region],"wharf block count");
                            var plot=new TownBook.Plot(zone);plot.quarterTurns=turn;
                            for(int side:new int[]{-1,1}){
                                BlockPos bin=Landing.bin(AT,plot,side);
                                require(plan.blocks().get(bin).is(BARREL)&&!plan.blocks().containsKey(bin.above()),"bin orientation");
                            }
                        }
                        old=plan;total++;
                    }catch(AssertionError|RuntimeException problem){
                        throw new AssertionError(zone+" region="+region+" model="+type+" turn="+turn+" phase="+phase,problem);
                    }
                }
            }
        require(total==648,"unexpected catalogue size");
        System.out.println(scope+" PASS "+total+" blueprints, rotation, support, doors, beds, crops, costs and additive upgrades");
    }
}
