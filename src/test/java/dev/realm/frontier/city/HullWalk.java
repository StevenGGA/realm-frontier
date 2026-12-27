package dev.realm.frontier.city;

import dev.realm.frontier.fleet.Hulls;
import dev.realm.frontier.fleet.Hulls.Design;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import static net.minecraft.world.level.block.Blocks.*;

/** Dry, vanilla-only geometry regression. Called after registry bootstrap in WharfTest. */
public final class HullWalk {
    private HullWalk(){}
    private record Manifest(int width,int height,int length,int parts,int bins,int workstations) {}
    private static final Map<String,Manifest> FLEET=Map.of(
        "lu_ying",new Manifest(9,6,21,306,6,2),
        "chi_yan",new Manifest(13,13,33,1051,16,8),
        "chao_sheng",new Manifest(21,21,61,4486,54,29));

    public static void verify(){
        Set<String> seen=new HashSet<>();
        for(Design d:Hulls.all()){
            Manifest m=FLEET.get(d.id());
            if(m==null||!seen.add(d.id()))throw new AssertionError("Unknown or duplicated hull "+d.id());
            verify(d,m);
        }
        if(!seen.equals(FLEET.keySet()))throw new AssertionError("Missing ship "+seen);
    }

    private static void require(boolean pass,Design d,String issue,BlockPos pos){
        if(!pass)throw new AssertionError(d.id()+" "+issue+" "+pos.toShortString());
    }

    private static void verify(Design d,Manifest m){
        var hull=d.blocks();
        require(hull.size()==m.parts&&m.parts+1<5000,d,"dry part count",BlockPos.ZERO);
        require(solid(hull,BlockPos.ZERO)&&solid(hull,d.assembler().below()),d,"waterline or socket support",BlockPos.ZERO);
        require(!hull.containsKey(d.assembler())&&!hull.containsKey(d.assembler().above()),d,"occupied socket",d.assembler());
        require(hull.get(d.helm()).is(LECTERN)&&hull.get(d.helm()).getValue(LecternBlock.FACING)==Direction.SOUTH
            &&!hull.get(d.helm()).getValue(LecternBlock.HAS_BOOK),d,"helm",d.helm());
        BlockPos chart=d.helm().east(2);
        require(hull.get(chart).is(CARTOGRAPHY_TABLE)&&solid(hull,chart.below())&&!hull.containsKey(chart.above()),
            d,"navigation socket",chart);
        require(d.fuelLeft().getX()<0&&mirror(d.fuelLeft()).equals(d.fuelRight())
            &&hull.get(d.fuelLeft()).is(BARREL)&&hull.get(d.fuelRight()).is(BARREL),d,"paired fuel bins",d.fuelLeft());

        int previous=-1,high=0,wide=0,longest=0,bins=0,workstations=0,helms=0;
        Set<BlockPos> stops=new LinkedHashSet<>();
        for(var part:hull.entrySet()){
            BlockPos b=part.getKey();
            BlockState state=part.getValue();
            require(b.getY()>=0&&b.getY()>=previous,d,"foundations must precede tops",b);
            previous=b.getY();
            high=Math.max(high,b.getY());
            wide=Math.max(wide,Math.abs(b.getX()));
            longest=Math.max(longest,Math.abs(b.getZ()));
            // Exact occupied-cell symmetry. Only an equal-size bench may replace another bench.
            BlockState opposite=hull.get(mirror(b));
            require(opposite!=null&&(state.is(opposite.getBlock())||table(state)&&table(opposite)),d,"port/starboard mismatch",b);
            Block block=state.getBlock();
            require(!state.isAir()&&state.getFluidState().isEmpty()&&block.asItem()!=Items.AIR
                &&!(block instanceof FallingBlock)&&!(block instanceof BedBlock)&&!(block instanceof DoorBlock)
                &&!(block instanceof DoublePlantBlock)&&(!(block instanceof SlabBlock)
                ||state.getValue(SlabBlock.TYPE)!=SlabType.DOUBLE),d,"unstable or multi-part material",b);
            if(state.is(LANTERN))
                require(!state.getValue(LanternBlock.HANGING)&&solid(hull,b.below()),d,"unanchored light",b);
            if(state.is(LECTERN))helms++;
            else if(state.is(BARREL)){
                require(state.getValue(BarrelBlock.FACING)==Direction.UP&&!state.getValue(BarrelBlock.OPEN)
                    &&!hull.containsKey(b.above()),d,"covered or misaligned bin",b);
                bins++;
            }else if(table(state)||state.is(FURNACE)||state.is(SMOKER)||state.is(LOOM))workstations++;
            else continue;
            require(solid(hull,b.below()),d,"unsupported fixture",b);
            stops.add(b);
        }
        require(wide*2+1==m.width&&high+1==m.height&&longest*2+1==m.length,d,"dimensions",BlockPos.ZERO);
        require(helms==1&&bins==m.bins&&workstations==m.workstations,d,"manifest",BlockPos.ZERO);
        connected(d);
        // Future Simulated assembly fills exactly the reserved socket. It cannot serve as a walkway.
        stops.add(d.assembler());
        Set<BlockPos> floor=walk(d,stops);
        for(BlockPos b:stops){
            boolean reachable=false;
            for(Direction side:Direction.Plane.HORIZONTAL)
                reachable|=floor.contains(b.relative(side).below());
            require(reachable,d,"no adjacent standing room",b);
        }
        for(int side:new int[]{-1,1}){
            BlockPos landing=d.assembler().below().offset(side*(m.width/2),0,0);
            require(floor.contains(landing)&&floor.contains(landing.offset(-side,0,0)),d,"blocked boarding cut",landing);
        }
        System.out.println("HullWalk OK "+d.id()+" "+hull.size()+" dry blocks, "+bins+" bins, "
            +workstations+" workstations, "+floor.size()+" reachable floor cells");
    }

    private static BlockPos mirror(BlockPos b){return new BlockPos(-b.getX(),b.getY(),b.getZ());}
    private static boolean table(BlockState s){return s.is(CRAFTING_TABLE)||s.is(CARTOGRAPHY_TABLE)||s.is(SMITHING_TABLE);}
    private static boolean solid(Map<BlockPos,BlockState> hull,BlockPos pos){
        var s=hull.get(pos);
        return s!=null&&s.isFaceSturdy(EmptyBlockGetter.INSTANCE,pos,Direction.UP);
    }
    private static void connected(Design d){
        var missing=new HashSet<>(d.blocks().keySet());
        var queue=new ArrayDeque<BlockPos>();
        queue.add(BlockPos.ZERO);missing.remove(BlockPos.ZERO);
        while(!queue.isEmpty()){
            var b=queue.removeFirst();
            for(Direction dir:Direction.values()){
                var n=b.relative(dir);
                if(missing.remove(n))queue.add(n);
            }
        }
        if(!missing.isEmpty())throw new AssertionError(d.id()+" isolated cell "+missing.iterator().next());
    }

    private static boolean free(Design d,BlockPos p){return !p.equals(d.assembler())&&!d.blocks().containsKey(p);}
    private static Direction stair(BlockState s){
        return s!=null&&s.getBlock() instanceof StairBlock&&s.getValue(StairBlock.HALF)==Half.BOTTOM?
            s.getValue(StairBlock.FACING):null;
    }
    private static boolean clear(Design d,Set<BlockPos> stops,BlockPos p){
        return !stops.contains(p)&&(stair(d.blocks().get(p))!=null||solid(d.blocks(),p))
            &&free(d,p.above())&&free(d,p.above(2));
    }

    /** Feet are tracked by their supporting block. No jumps, diagonals or side-climbing stairs. */
    private static Set<BlockPos> walk(Design d,Set<BlockPos> stops){
        var start=d.helm().south().below();
        require(clear(d,stops,start),d,"helmsman's stance",start);
        Set<BlockPos> reached=new HashSet<>();
        ArrayDeque<BlockPos> queue=new ArrayDeque<>();
        reached.add(start);queue.add(start);
        while(!queue.isEmpty()){
            var b=queue.removeFirst();
            var from=stair(d.blocks().get(b));
            for(Direction dir:Direction.Plane.HORIZONTAL)for(int dy=-1;dy<=1;dy++){
                var n=b.relative(dir).above(dy);
                if(reached.contains(n)||!clear(d,stops,n))continue;
                var to=stair(d.blocks().get(n));
                if(dy>0&&(to!=dir||from!=null&&from!=dir||!free(d,b.above(3))))continue;
                if(dy<0&&(from!=dir.getOpposite()||to!=null&&to!=from||!free(d,n.above(3))))continue;
                if(dy==0&&(from!=null&&from!=dir||to!=null&&to!=dir.getOpposite()))continue;
                reached.add(n);queue.add(n);
            }
        }
        return reached;
    }
}
