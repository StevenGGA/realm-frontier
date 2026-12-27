package dev.realm.frontier.fleet;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Terrain only. A null obstruction means every required column was loaded and clear. */
final class Lookout {
    private Lookout(){}

    static boolean loadedAhead(ServerLevel w,Vec3 centre,Vec3 forward,FleetPlans.Size size){
        for(int side:new int[]{-1,0,1}){
            double across=side*(size.halfBeam()+2);
            var bow=centre.add(forward.scale(size.halfLength()+21)).add(-across*forward.z,0,across*forward.x);
            var p=BlockPos.containing(bow);
            if(w.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)==null)return false;
        }
        return true;
    }

    static String obstruction(ServerLevel w,Vec3 centre,Vec3 forward,FleetPlans.Size size,boolean turn,double rudder,boolean pivot){
        return obstruction(w,centre,turn?"回转":"前方",column->scan(centre.x,centre.z,forward.x,forward.z,
            size.halfBeam(),size.halfLength(),size.top(),turn,rudder,pivot,column));
    }

    @FunctionalInterface
    interface Sweep { boolean scan(Column column); }

    /** A berthing run sweeps either end and both sides, with the same world and water checks. */
    static String obstruction(ServerLevel w,Vec3 centre,String label,Sweep sweep){
        if(!w.getServer().isSameThread()||!Double.isFinite(centre.y))return "无法核对船位";
        var base=BlockPos.containing(centre);
        var chunk=w.getChunkSource().getChunkNow(base.getX()>>4,base.getZ()>>4);
        if(chunk==null||!w.getWorldBorder().isWithinBounds(base))return "船位未加载或越界 · "+base.toShortString();
        for(int i=1;i>=-1;i--){
            var here=base.above(i);
            if(!chunk.getBlockState(here).is(Blocks.WATER)||!chunk.getBlockState(here.above()).isAir())continue;
            int water=here.getY();
            var cursor=base.mutable();
            boolean clear=sweep.scan((x,z,depth,headroom)->{
                    cursor.set(x,water,z);
                    if(!w.getWorldBorder().isWithinBounds(cursor)||w.isOutsideBuildHeight(water-depth+1)
                        ||w.isOutsideBuildHeight(water+headroom))return false;
                    // Look only at a currently loaded full chunk. No requests or chunk tickets.
                    var loaded=w.getChunkSource().getChunkNow(x>>4,z>>4);
                    if(loaded==null)return false;
                    for(int dy=0;dy<depth;dy++){
                        var state=loaded.getBlockState(cursor.set(x,water-dy,z));
                        if(!state.is(Blocks.WATER)||!state.getFluidState().isSource())return false;
                    }
                    for(int dy=1;dy<=headroom;dy++)
                        if(!loaded.getBlockState(cursor.set(x,water+dy,z)).isAir())return false;
                    return true;
                });
            if(clear)return null;
            String reason;
            if(!w.getWorldBorder().isWithinBounds(cursor)||w.isOutsideBuildHeight(cursor))
                reason="航道越界";
            else if(w.getChunkSource().getChunkNow(cursor.getX()>>4,cursor.getZ()>>4)==null)
                reason="航道区块未加载";
            else reason=cursor.getY()>water?"水面上方受阻":"静水深度或水源不符";
            return label+" · "+reason+" · "+cursor.toShortString();
        }
        return "船底附近无开阔水面 · "+base.toShortString();
    }

    @FunctionalInterface
    interface Column {
        boolean clear(int x,int z,int depth,int headroom);
    }

    private static final int STEPS=10;
    private static final double SWEEP=.30, RUN=6, PIVOT_DRIFT=1;
    private static final double[] COS=new double[STEPS+1], SIN=new double[STEPS+1];
    static {
        for(int i=0;i<=STEPS;i++){
            COS[i]=Math.cos(i*SWEEP/STEPS);
            SIN[i]=Math.sin(i*SWEEP/STEPS);
        }
    }

    /**
     * Rasterize the moving end faces and the turning hull's swept perimeter in world columns.
     * Each block is a unit square, including at negative coordinates. Only the outer rectangle
     * needs testing; the already occupied interior was cleared at launch. Each probe runs once.
     */
    static boolean scan(double cx,double cz,double fx,double fz,int halfBeam,int halfLength,int top,
                        boolean turn,double rudder,boolean pivot,Column column){
        double norm=Math.hypot(fx,fz);
        if(!Double.isFinite(norm)||norm<.95||!Double.isFinite(rudder)||!Double.isFinite(cx)||!Double.isFinite(cz)
            ||Math.abs(cx)>30_000_000||Math.abs(cz)>30_000_000
            ||halfBeam<1||halfBeam>32||halfLength<1||halfLength>112||top<1||top>64)return false;
        fx/=norm;fz/=norm;
        double length=halfLength+.5,beam=halfBeam+.5;
        int depth=halfLength>90?16:halfLength>50?10:halfLength>=30?3:2,headroom=top+1;
        double run=turn&&pivot?PIVOT_DRIFT:halfLength>50?20:RUN;
        // Half the projection of a unit square onto either local hull axis.
        double support=.5*(Math.abs(fx)+Math.abs(fz));
        double reach=Math.hypot(length,beam);
        double sign=Math.copySign(1,rudder);
        // Round the gap between angular samples outwards, including the tips of deep-draft hulls.
        double pad=(reach+run)*SWEEP/(2*STEPS);
        double[] tolerance=turn?new double[STEPS+1]:null;
        if(turn)for(int i=0;i<=STEPS;i++){
            double x=fx*COS[i]-fz*sign*SIN[i],z=fz*COS[i]+fx*sign*SIN[i];
            tolerance[i]=.5*(Math.abs(x)+Math.abs(z))+pad;
        }
        double mx=turn?cx:cx+fx*(length+run*.5);
        double mz=turn?cz:cz+fz*(length+run*.5);
        double rx=turn?reach+run+1:Math.abs(fx)*run*.5+Math.abs(fz)*(beam+.25);
        double rz=turn?reach+run+1:Math.abs(fz)*run*.5+Math.abs(fx)*(beam+.25);
        int x0=(int)Math.floor(mx-rx),x1=(int)Math.ceil(mx+rx);
        int z0=(int)Math.floor(mz-rz),z1=(int)Math.ceil(mz+rz);
        for(int z=z0;z<z1;z++)for(int x=x0;x<x1;x++){
            double dx=x+.5-cx,dz=z+.5-cz;
            double ahead=dx*fx+dz*fz,side=dz*fx-dx*fz;
            if(!turn){
                // The world-axis bounds and these two projections are the separating axes.
                if(ahead+support<length||ahead-support>length+run||Math.abs(side)>beam+.25+support)continue;
            }else{
                // Leave both rotating end faces and the entering half of each side in the scan.
                if(Math.abs(ahead)<length*COS[STEPS]-beam*SIN[STEPS]-support
                    &&Math.abs(side)<beam*COS[STEPS]-support)continue;
                if(Math.abs(side)>beam+(length+run)*SIN[STEPS]+2)continue;
                boolean hit=false;
                for(int i=0;i<=STEPS;i++){
                    // Forward motion can lag the yaw. Include the wedge between old and new headings.
                    double a=ahead*COS[i]+side*sign*SIN[i];
                    if(a< -length-tolerance[i]||a>length+run+tolerance[i])continue;
                    double s=side*sign*COS[i]-ahead*SIN[i];
                    if(s>= -beam-run*SIN[i]-tolerance[i]&&s<=beam+tolerance[i]){
                        hit=true;
                        break;
                    }
                }
                if(!hit)continue;
            }
            if(!column.clear(x,z,depth,headroom))return false;
        }
        return true;
    }
}
