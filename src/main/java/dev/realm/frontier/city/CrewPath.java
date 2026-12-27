package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Server-side navigation for the charter. A trip only remembers navigation hints, never progress or goods. */
final class CrewPath {
    private CrewPath(){}
    private static final Map<Villager,Trip> TRIPS=new WeakHashMap<>();
    private static final int[] HEIGHTS={0,1,-1,2,-2,3,-3,4,-4,5,-5};
    private static final int[] OFFSETS={0,-5,5,-11,11,-20,20};
    private static final int[] RINGS={2,1,3};

    private record Site(BlockPos corner,int width,int depth){
        int left(){return corner.getX();}
        int right(){return left()+width-1;}
        int north(){return corner.getZ();}
        int south(){return north()+depth-1;}
        boolean reached(Villager v){
            int x=v.getBlockX(),z=v.getBlockZ();
            if(x<left()-3||x>right()+3||z<north()-3||z>south()+3
                    ||Math.abs(v.getY()-corner.getY())>=6||!v.onGround())return false;
            // A worker standing *inside* an as-yet empty house is its first obstruction.
            // Use the actual bounding box so a shoulder just across the wall does not count.
            var box=v.getBoundingBox();
            return box.maxX<=left()||box.minX>=right()+1||box.maxZ<=north()||box.minZ>=south()+1;
        }
        double distance(BlockPos p){
            int dx=p.getX()-Math.clamp(p.getX(),left()-2,right()+2);
            int dz=p.getZ()-Math.clamp(p.getZ(),north()-2,south()+2);
            return Math.hypot(dx,dz);
        }
    }
    private static final class Trip {
        final Site site;
        Vec3 observed;
        long last,stalledSince,retry;
        int attempt;
        BlockPos destination;
        Trip(Site site,Villager v,long now){
            this.site=site;observed=v.position();last=stalledSince=now;
        }
    }

    static boolean approach(Villager v,BlockPos b,int width,int depth,long waited){
        if(v==null||!(v.level() instanceof ServerLevel w)||!w.getServer().isSameThread()
            ||!v.isAlive()||v.isSleeping()||v.isPassenger()||width<1||depth<1
            ||!w.isPositionEntityTicking(v.blockPosition()))return false;
        Site site=new Site(b.immutable(),width,depth);
        var nav=v.getNavigation();
        if(site.reached(v)){
            TRIPS.remove(v);
            nav.stop();
            return true;
        }
        long now=w.getGameTime();
        Trip trip=TRIPS.get(v);
        if(trip==null||!trip.site.equals(site)||now<trip.last||now-trip.last>100){
            trip=new Trip(site,v,now);
            TRIPS.put(v,trip);
            nav.stop();
        }
        trip.last=now;
        if(v.position().distanceToSqr(trip.observed)>.36){
            trip.observed=v.position();
            trip.stalledSince=now;
        }
        Path path=nav.getPath();
        if(path!=null&&nav.isInProgress()&&path.getTarget().equals(trip.destination)
                &&now-trip.stalledSince<60&&loaded(w,path,path.getNextNodeIndex(),12))return false;
        if(now<trip.retry)return false;
        // Stop an abandoned job before createPath; vanilla otherwise reuses the old target.
        nav.stop();
        if(now-trip.stalledSince>=60){
            trip.attempt++;trip.stalledSince=now;
        }
        var targets=edges(w,site,v.blockPosition(),trip.attempt);
        if(targets.isEmpty()){trip.retry=now+40;return false;}
        double distance=site.distance(v.blockPosition());
        boolean longLeg=distance>34;
        // The single-point overload accepts an explicit search radius; a villager's ordinary
        // 48-block follow range cannot span a large borough. PathNavigationRegion reads chunks
        // with getChunkNow on this NeoForge version. No chunk tickets, movement or AI overrides.
        int radius=Math.clamp((int)Math.ceil(distance)+40,64,waited>=220?192:128);
        int tries=0;
        if(!longLeg){
            path=nav.createPath(targets,0);
            if(start(w,v,trip,path,distance))return false;
        }
        for(var target:targets){
            if(++tries>2)break;
            path=nav.createPath(target,0,radius);
            if(start(w,v,trip,path,distance))return false;
        }
        trip.attempt++;
        trip.retry=now+40;
        return false;
    }
    private static boolean start(ServerLevel w,Villager v,Trip trip,Path path,double distance){
        if(path==null||path.getEndNode()==null||path.getNodeCount()<2)return false;
        // Shorten a very long journey only to an actual reachable node selected by the pathfinder.
        // The next dispatch will choose a new leg. An unreachable wall face never counts as arrival.
        if(!path.canReach()&&(distance<20||trip.site.distance(path.getEndNode().asBlockPos())>distance-8))return false;
        if(!loaded(w,path,0,path.getNodeCount()))return false;
        if(!v.getNavigation().moveTo(path,1.0))return false;
        trip.destination=path.getTarget();
        return true;
    }
    private static boolean loaded(ServerLevel w,Path path,int from,int limit){
        int lastX=Integer.MIN_VALUE,lastZ=Integer.MIN_VALUE;
        for(int n=from;n<Math.min(from+limit,path.getNodeCount());n++){
            var p=path.getNodePos(n);
            int x=p.getX()>>4,z=p.getZ()>>4;
            if(x==lastX&&z==lastZ)continue;
            if(!w.hasChunkAt(p)||!w.isPositionEntityTicking(p))return false;
            lastX=x;lastZ=z;
        }
        return true;
    }
    private static LinkedHashSet<BlockPos> edges(ServerLevel w,Site s,BlockPos from,int attempt){
        var sides=new ArrayList<List<BlockPos>>();
        for(int side=0;side<4;side++){
            boolean eastWest=side<2;
            int min=eastWest?s.north():s.left(),max=eastWest?s.south():s.right();
            int near=Math.clamp(eastWest?from.getZ():from.getX(),min,max);
            var points=new LinkedHashSet<Integer>();
            points.add(near);points.add((min+max)/2);
            for(int delta:OFFSETS)points.add(Math.clamp(near+delta,min,max));
            points.add(min);points.add(max);
            var options=new ArrayList<BlockPos>();
            for(int along:points){
                for(int ring:RINGS){
                    int x=eastWest?(side==0?s.left()-ring:s.right()+ring):along;
                    int z=eastWest?along:(side==2?s.north()-ring:s.south()+ring);
                    var target=stand(w,x,s.corner.getY(),z);
                    if(target!=null){options.add(target);break;}
                }
            }
            if(!options.isEmpty()){
                options.sort(Comparator.comparingDouble(p->p.distSqr(from)));
                sides.add(options);
            }
        }
        sides.sort(Comparator.comparingDouble(line->line.getFirst().distSqr(from)));
        var targets=new LinkedHashSet<BlockPos>();
        if(sides.isEmpty())return targets;
        // Retry other frontages as well as other offsets on the same frontage. Do not pin
        // every villager to the exact centre behind an inaccessible wall.
        Collections.rotate(sides,-Math.floorMod(attempt,sides.size()));
        for(int j=0;j<3;j++)for(var side:sides)
            targets.add(side.get(Math.floorMod(attempt+j,side.size())));
        return targets;
    }
    private static BlockPos stand(ServerLevel w,int x,int y,int z){
        var center=new BlockPos(x,y,z);
        if(!w.hasChunksAt(center.offset(-1,0,-1),center.offset(1,0,1))||
            !w.isPositionEntityTicking(center)||!w.getWorldBorder().isWithinBounds(center))return null;
        for(int dy:HEIGHTS){
            var feet=center.above(dy);
            if(w.isOutsideBuildHeight(feet.below())||w.isOutsideBuildHeight(feet.above()))continue;
            var floor=w.getBlockState(feet.below());
            if(floor.isAir()||floor.is(Blocks.MAGMA_BLOCK)||floor.is(Blocks.CAMPFIRE)||floor.is(Blocks.SOUL_CAMPFIRE)
                    ||floor.getBlock() instanceof FenceBlock||floor.getBlock() instanceof FenceGateBlock
                    ||floor.getBlock() instanceof WallBlock||floor.getCollisionShape(w,feet.below()).isEmpty())continue;
            var low=w.getBlockState(feet);
            if(!low.getFluidState().isEmpty()||!Works.clear(low)||!Works.clear(w.getBlockState(feet.above())))continue;
            if(!Works.free(w,feet))continue;
            return feet;
        }
        return null;
    }
}
