package dev.realm.frontier.fleet;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * One straight leg per instance. Bow stays north, shore west-facing on the starboard side.
 * The voyage owns authority, leases, interlocks and rig.order(), including the final neutral.
 * Never move a body or operate a connector here. Samples and velocities are world-space.
 */
final class BerthPilot {
    record Result(TelegraphOrder order,boolean arrived,String issue,Vec3 gap){}
    private static final Vec3 STARBOARD=new Vec3(1,0,0), NORTH=new Vec3(0,0,-1), UP=new Vec3(0,1,0);
    private static final double MIN_ALIGNMENT=Math.cos(Math.toRadians(10)); // half-angle in quaternion
    private static final int SCAN_TICKS=8, HORIZON=20;
    private Vec3 lastTip;
    private BlockPos target;
    private double best=Double.POSITIVE_INFINITY;
    private int stagnant,stable,neutral,hold,trimCooldown,yawCooldown,yawPulse,checked,scanTTL;
    private int gear;

    private static Result stop(String why,Vec3 gap){
        return new Result(TelegraphOrder.NEUTRAL,false,why,gap);
    }

    Result tick(ServerLevel w,BlockPos origin,FreightRig rig,MarineDrive.Sample s,BlockPos shore){
        if(w==null||!w.getServer().isSameThread()||origin==null||rig==null||shore==null||s==null||!s.wet()
            ||!w.hasChunkAt(origin)||!(Sable.HELPER.getContaining(w,origin) instanceof ServerSubLevel ship)
            ||ship.isRemoved()||!ship.getUniqueId().equals(s.id()))
            return stop("船体未加载或已离水",Vec3.ZERO);
        if(target==null)target=shore.immutable();
        if(!target.equals(shore)||!w.getWorldBorder().isWithinBounds(shore)||w.isOutsideBuildHeight(shore))
            return stop("目标泊位变更或越界",Vec3.ZERO);
        var offset=rig.docks().getLast().getX()>0?rig.docks().getLast():rig.docks().getFirst();
        var port=origin.offset(offset);
        if(offset.getX()<=0||!w.hasChunkAt(port)||Sable.HELPER.getContaining(w,port)!=ship
            ||!(w.getBlockEntity(port) instanceof DockingConnectorBlockEntity dock)
            ||dock.isRemoved()||w.getBlockState(port).getOptionalValue(BlockStateProperties.FACING).orElse(null)!=Direction.EAST)
            return stop("右舷接头缺失或朝向不符",Vec3.ZERO);
        var pose=ship.logicalPose();
        var normal=pose.transformNormal(STARBOARD);
        var centre=pose.transformPosition(origin.getCenter());
        var gap=tipGap(shore.getCenter(),pose.transformPosition(port.getCenter()),normal);
        if(Math.abs(gap.z)<=24&&(!w.hasChunkAt(shore)||Sable.HELPER.getContaining(w,shore)!=null
            ||!(w.getBlockEntity(shore) instanceof DockingConnectorBlockEntity fixed)||fixed.isRemoved()
            ||w.getBlockState(shore).getOptionalValue(BlockStateProperties.FACING).orElse(null)!=Direction.WEST))
            return stop("岸侧接头未加载、缺失或朝向不符",gap);
        boolean large=rig.size().halfLength()>90;
        var result=steer(gap,s.velocity(),s.forward(),s.yawRate(),pose.orientation().w(),large);
        if(result.arrived||result.issue!=null)return result;

        // Include travel under residual rotation during a counter-order. A change in direction
        // always requires a fresh scan before sending power, including a small overshoot correction.
        int sweep=result.order.yaw()!=0?3:(result.order.ahead()>0||s.velocity().z<-.015?1:0)
                 |(result.order.ahead()<0||s.velocity().z>.015?2:0);
        if(sweep!=0&&(--scanTTL<=0||(checked&sweep)!=sweep)){
            var surface=MarineDrive.surface(w,centre,rig.draftLimit());
            if(surface==null)return stop("未找到实际水线",gap);
            var up=pose.transformNormal(UP);
            var bow=pose.transformNormal(NORTH);
            var size=rig.size();
            double sway=.12+.75*(Math.abs(s.velocity().x)+Math.abs(s.yawRate())*size.halfLength());
            double ahead=horizon(-gap.z,-s.velocity().z),astern=horizon(gap.z,s.velocity().z);
            String issue=Lookout.obstruction(w,surface,sweep==1?"船首":sweep==2?"船尾":"进退",
                column->corridor(centre,bow,up,size,offset.getX(),sweep,sway,ahead,astern,column));
            if(issue!=null){
                com.mojang.logging.LogUtils.getLogger().warn("Berth sweep {} gap={} centre={} bow={} up={} horizon={},{}",issue,gap,centre,bow,up,ahead,astern);
                return stop(issue,gap);
            }
            for(int side:new int[]{-1,1}){
                // SteamPlant: broadside 3x3 rotors are high and aft, not a full-length keel.
                var hub=pose.transformPosition(origin.offset(side*(large?21:14),large?19:13,large?90:49).getCenter());
                if(large)hub=hub.add(normal.scale(side*.5));
                var rotor=rotorIssue(w,hub,normal,large?2:1.5,sway,sweep,ahead,astern);
                if(rotor!=null)return stop((side>0?"右":"左")+"舷侧推桨 · "+rotor,gap);
            }
            checked=sweep;scanTTL=SCAN_TICKS;
        }
        return result;
    }

    // Simulated checks the two tips, each 1.5 blocks out along its own transformed normal.
    static Vec3 tipGap(Vec3 fixed,Vec3 port,Vec3 normal){
        return fixed.add(-1.5,0,0).subtract(port.add(normal.scale(1.5)));
    }

    /** The near-north restriction makes a conservative world-aligned swept box inexpensive.
     * Check the entering end(s) and a strip along each side, not just the centreline.
     * The occupied interior was already checked at launch. No special exemption for a pier.
     */
    // The stern walkway is four clear rows behind a moored hull. Sweep to the actual berth
    // plus one row, or the braking run plus two rows if longer, even under counter-thrust.
    static double horizon(double remaining,double speed){
        double v=Math.max(0,speed);
        return Math.min(HORIZON,Math.max(remaining+1,2+v*2+v*v*1.25));
    }
    static boolean corridor(Vec3 centre,Vec3 bow,Vec3 up,FleetPlans.Size size,int beam,
                            int sweep,double sway,Lookout.Column column){
        return corridor(centre,bow,up,size,beam,sweep,sway,HORIZON,HORIZON,column);
    }
    static boolean corridor(Vec3 centre,Vec3 bow,Vec3 up,FleetPlans.Size size,int beam,
                            int sweep,double sway,double ahead,double astern,Lookout.Column column){
        int half=size.halfLength(),depth=half>90?16:10;
        double reach=half+.5;
        double width=beam+.5+Math.abs(bow.x)*reach+Math.abs(up.x)*(size.top()+.5)+sway;
        // Only the stern propeller cages occupy the final six rows (from the order NBT).
        // The funnel height must not be projected onto the screws as the bow pitches up.
        double rotation=Math.abs(bow.x)*(beam+.5)+.15;
        double end=reach+rotation+Math.abs(up.z)*(size.top()+.5);
        double aftTop=(half>90?20:14)+.5;
        double aft=rotation+Math.max(reach+Math.max(.5*Math.abs(up.z),up.z*aftTop),
            reach-6+Math.abs(up.z)*(size.top()+.5));
        if(!Double.isFinite(width+end+centre.x+centre.z)||width>32||end>116||sweep<1||sweep>3)return false;
        int x0=(int)Math.floor(centre.x-width),x1=(int)Math.ceil(centre.x+width);
        int z0=(int)Math.floor(centre.z-end-((sweep&1)!=0?ahead:0));
        int z1=(int)Math.ceil(centre.z+aft+((sweep&2)!=0?astern:0));
        for(int z=z0;z<z1;z++){
            double dz=z+.5-centre.z;
            boolean entering=dz<=-reach+2&&(sweep&1)!=0||dz>=reach-2&&(sweep&2)!=0;
            for(int x=x0;x<x1;x++){
                if(!entering&&Math.abs(x+.5-centre.x)<beam-1)continue;
                if(!column.clear(x,z,depth,size.top()+1))return false;
            }
        }
        return true;
    }

    private static String rotorIssue(ServerLevel w,Vec3 hub,Vec3 axis,double half,double sway,int sweep,double ahead,double astern){
        // Circle swept by the corners of a 3x3 sail, plus attitude and drift allowance.
        double radius=Math.sqrt(4.5);
        double dx=half+radius*Math.hypot(axis.y,axis.z)+sway;
        double dy=radius+half*Math.abs(axis.y)+.45;
        double dz=radius+half*Math.abs(axis.z)+.25;
        int z0=(int)Math.floor(hub.z-dz-((sweep&1)!=0?ahead:0));
        int z1=(int)Math.ceil(hub.z+dz+((sweep&2)!=0?astern:0));
        var cursor=new BlockPos.MutableBlockPos();
        for(int x=(int)Math.floor(hub.x-dx);x<hub.x+dx;x++)for(int z=z0;z<z1;z++){
            var chunk=w.getChunkSource().getChunkNow(x>>4,z>>4);
            cursor.set(x,(int)Math.floor(hub.y),z);
            if(chunk==null)return "区块未加载 "+cursor.toShortString();
            if(!w.getWorldBorder().isWithinBounds(cursor))return "航道越界 "+cursor.toShortString();
            for(int y=(int)Math.floor(hub.y-dy);y<hub.y+dy;y++){
                cursor.set(x,y,z);
                if(w.isOutsideBuildHeight(y))return "高度越界 "+cursor.toShortString();
                var state=chunk.getBlockState(cursor);
                if(!state.isAir())return "受阻 "+cursor.toShortString()+" "+state.getBlock().getName().getString();
            }
        }
        return null;
    }

    /** One 20 Hz observation. Positive distance and speed are both north, including on return. */
    Result steer(Vec3 gap,Vec3 velocity,Vec3 forward,double yaw,double qw,boolean large){
        if(!Double.isFinite(gap.lengthSqr()+velocity.lengthSqr()+forward.lengthSqr()+yaw+qw)
            ||Math.abs(qw)<MIN_ALIGNMENT||Math.abs(qw)>1.00001||forward.z>-.99||Math.abs(forward.x)>.022
            ||Math.abs(yaw)>.009||Math.abs(gap.x)>1.25||Math.abs(gap.y)>2||velocity.horizontalDistance()>5)
            return stop("船位、横偏或倾角超出直航范围",gap);
        double distance=-gap.z,remaining=Math.abs(distance),speed=-velocity.z;
        if(remaining<best-.075){best=remaining;stagnant=0;}
        else if(++stagnant>600)return stop(remaining<.5?"泊位高度或横距不合，请核对右舷尖点":"长时间未接近泊位，请检查蒸汽和桨轴",gap);

        double drift=lastTip==null?Double.POSITIVE_INFINITY:gap.distanceTo(lastTip);
        lastTip=gap;
        // Allow a sub-block correction after launch, even when the ship is initially at A.
        double tolerance=Math.min(.13,Math.max(.035,Math.sqrt(Math.max(0,.47*.47-gap.x*gap.x-gap.y*gap.y))));
        boolean aligned=remaining<=tolerance&&gap.lengthSqr()<.48*.48;
        if(trimCooldown>0)trimCooldown--;
        if(aligned&&Math.abs(speed)<.115){
            gear=0;
            hold=yawPulse=0;
        }else if(--hold<=0){
            int step=engine(distance,speed,tolerance,large);
            hold=remaining<.45?3:5;
            if(remaining>tolerance&&remaining<.43&&Math.abs(speed)<.21){
                // Give one pulse time to spool before deciding that the position is still short.
                if(trimCooldown>0||speed*distance>0&&Math.abs(speed)>.06)step=0;
                else {step=distance>0?1:-1;trimCooldown=13;hold=4;}
            }
            if(gear*step<0){step=0;hold=3;} // unload before engaging opposite gear
            gear=step;
        }

        // Very small, spaced side-thruster pulses. A starboard correction while backing
        // calls for the opposite heading. Never slew beside a connector on final approach.
        if(yawCooldown>0)yawCooldown--;
        if(remaining<=3)yawPulse=0;
        else if(yawCooldown==0){
            double course=Math.clamp(gap.x*Math.signum(distance)/Math.max(50,remaining),-.004,.004);
            double deviation=course-forward.x-1.25*yaw;
            if(Math.abs(deviation)>.0012){
                yawPulse=deviation>0?4:-4;
                yawCooldown=16;
            }
        }
        int rudder=Integer.signum(yawPulse);
        yawPulse-=rudder;
        var order=new TelegraphOrder(gear,rudder);
        boolean stopped=order.equals(TelegraphOrder.NEUTRAL);
        neutral=stopped?neutral+1:0;
        stable=stopped&&aligned&&drift<.004&&velocity.horizontalDistance()<.05&&Math.abs(yaw)<.001?stable+1:0;
        return new Result(order,stable>=12&&neutral>=20,null,gap);
    }

    // Steam rotors spool rather than stopping with their shafts. Reduce demand early,
    // coast at walking pace, and allow a single low gear to take the final fraction.
    static int engine(double distance,double speed,double tolerance,boolean large){
        double d=Math.abs(distance);
        // Bleed speed before entering the braking envelope. At 2.35 b/s the bow-up
        // return needs over thirteen rows, even if the berth is only ten rows away.
        double limit=Math.min(large?1.85:2.1,Math.min(.38+.082*d,Math.min(.24+.20*d,.70*d)));
        double desired=d<=tolerance?0:Math.copySign(limit,distance);
        double unit=large?.27:.42;
        int gear=(int)Math.round((desired+.95*(desired-speed))/unit);
        if(gear==0&&d>tolerance&&Math.abs(speed)<.045)gear=distance>0?1:-1;
        return Math.clamp(gear,large?-7:-5,large?7:5);
    }
}
