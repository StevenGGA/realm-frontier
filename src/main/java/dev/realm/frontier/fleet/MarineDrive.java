package dev.realm.frontier.fleet;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/** Hull-local -Z is the bow. Only the controller selects ships, owns fuel and authorizes input. */
public final class MarineDrive {
    private MarineDrive() {}

    /** World helm centre, horizontal heading, world COM velocity (blocks/s), right yaw (rad/s). */
    public record Sample(UUID id,Vec3 position,Vec3 forward,Vec3 velocity,double yawRate,boolean wet) {}
    private record Body(ServerSubLevel ship,RigidBodyHandle handle,Sample sample) {}
    // Multiple helms must not stack thrust on one hull. Server-thread only, no chunk retention.
    private static final WeakHashMap<ServerSubLevel,Long> APPLIED=new WeakHashMap<>();
    public static final double SPEED=6, REVERSE=2.5, TURN_RATE=Math.toRadians(35);
    private static final double DT=1.0/20, ACCEL=2.4, BRAKING=5, TURN_ACCEL=1.6;

    public static Sample sample(ServerLevel level,BlockPos localHelm) {
        return sample(level,localHelm,localHelm.below());
    }

    /** Use an occupied hull block at the design waterline for raised bridges. No chunk tickets. */
    public static Sample sample(ServerLevel level,BlockPos localHelm,BlockPos localWaterline) {
        Body body=read(level,localHelm,localWaterline);
        return body==null?null:body.sample;
    }

    static Sample freighterSample(ServerLevel level,BlockPos helm,BlockPos keel,int draftLimit) {
        var body=read(level,helm,keel,draftLimit);
        return body==null?null:body.sample;
    }
    private static Body read(ServerLevel level,BlockPos helm,BlockPos waterline) {
        return read(level,helm,waterline,0);
    }
    private static Body read(ServerLevel level,BlockPos helm,BlockPos waterline,int draftLimit) {
        if(!level.getServer().isSameThread()||!level.hasChunkAt(helm)
                ||!(Sable.HELPER.getContaining(level,helm) instanceof ServerSubLevel ship)
                ||ship.isRemoved()||ship.getLevel()!=level||level.isEmptyBlock(helm))return null;
        var handle=RigidBodyHandle.of(ship);
        if(handle==null||!handle.isValid())return null;
        var pose=ship.logicalPose();
        Vec3 position=pose.transformPosition(helm.getCenter());
        Vec3 bow=pose.transformNormal(new Vec3(0,0,-1));
        var linear=handle.getLinearVelocity();
        var angular=handle.getAngularVelocity();
        if(!linear.isFinite()||!angular.isFinite()||!finite(position)||!finite(bow))return null;
        var velocity=new Vec3(linear.x(),linear.y(),linear.z());
        Vec3 forward=new Vec3(bow.x,0,bow.z).normalize();
        boolean wet=pose.transformNormal(new Vec3(0,1,0)).y>.5
                &&level.hasChunkAt(waterline)&&Sable.HELPER.getContaining(level,waterline)==ship
                &&!level.isEmptyBlock(waterline);
        if(wet){
            Vec3 point=pose.transformPosition(waterline.getCenter());
            wet=draftLimit==0?touchesWater(level,point):surface(level,point,draftLimit)!=null;
        }
        // Positive world omega.Y turns -Z towards -X. Right turns are defined as positive here.
        return new Body(ship,handle,new Sample(ship.getUniqueId(),position,forward,velocity,-angular.y(),wet));
    }

    private static boolean finite(Vec3 v) {
        return Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z);
    }

    /** Deep freighters reference the submerged keel. Read the external main-world water column. */
    static Vec3 surface(ServerLevel level,Vec3 point,int draftLimit){
        if(!finite(point))return null;
        var keel=BlockPos.containing(point);
        if(!level.hasChunkAt(keel)||!level.getWorldBorder().isWithinBounds(keel))return null;
        for(int i=-1;i<=draftLimit;i++){
            var pos=keel.above(i);
            if(!level.getBlockState(pos).is(Blocks.WATER)){
                if(i<0)continue;
                return null;
            }
            if(level.isEmptyBlock(pos.above())){
                double height=pos.getY()+level.getFluidState(pos).getHeight(level,pos);
                return height>point.y-.5?new Vec3(point.x,pos.getY()+.5,point.z):null;
            }
        }
        return null;
    }
    private static boolean touchesWater(ServerLevel w,Vec3 hull) {
        if(!finite(hull))return false;
        // The highest open water block near the hull centre can be one below or one above it.
        BlockPos centre=BlockPos.containing(hull);
        if(!w.hasChunkAt(centre)||!w.getWorldBorder().isWithinBounds(centre))return false;
        for(int offset=1;offset>=-1;offset--){
            BlockPos p=centre.above(offset);
            if(!w.getBlockState(p).is(Blocks.WATER)||!w.isEmptyBlock(p.above()))continue;
            double surface=p.getY()+w.getFluidState(p).getHeight(w,p);
            return immerses(hull.y,surface);
        }
        return false;
    }

    static boolean immerses(double hullY,double surface) {
        // Bottom of this block must actually touch water. Reject a fully submerged bridge.
        return surface>hullY-.5&&surface<=hullY+1.5;
    }

    public static boolean apply(ServerLevel level,BlockPos localHelm,double throttle,double rudder,boolean brake) {
        return apply(level,localHelm,localHelm.below(),throttle,rudder,brake);
    }

    /** One impulse per game tick, including coasting. Returns false for dry, missing or invalid hulls. */
    public static boolean apply(ServerLevel level,BlockPos localHelm,BlockPos localWaterline,
                                double throttle,double rudder,boolean brake) {
        Body body=read(level,localHelm,localWaterline);
        if(body==null||!body.sample.wet)return false;
        long now=level.getGameTime();
        if(APPLIED.getOrDefault(body.ship,Long.MIN_VALUE)==now)return false;
        Sample s=body.sample;
        Step step=steer(s.forward.x,s.forward.z,s.velocity.x,s.velocity.z,s.yawRate,throttle,rudder,brake);
        if(step==null)return false;
        var mass=body.ship.getMassTracker();
        if(mass==null||mass.isInvalid())return false;
        Impulse impulse=localImpulse(step,body.ship.logicalPose().orientation(),mass.getMass(),mass.getInertiaTensor());
        if(impulse==null)return false;
        // Sable velocities are in world space, while RigidBodyHandle takes body-space impulses.
        if(impulse.linear.lengthSquared()>0||impulse.angular.lengthSquared()>0)
            body.handle.applyLinearAndAngularImpulse(impulse.linear,impulse.angular);
        APPLIED.put(body.ship,now);
        return true;
    }

    /** Delta velocity for a single server tick. Bounds apply to our drive, never erase a collision. */
    record Step(double x,double z,double rightYaw) {}
    static Step steer(double fx,double fz,double vx,double vz,double yaw,double throttle,double rudder,boolean brake) {
        if(!Double.isFinite(throttle)||!Double.isFinite(rudder)||!Double.isFinite(yaw)
                ||!Double.isFinite(vx)||!Double.isFinite(vz))return null;
        double norm=Math.hypot(fx,fz);
        if(!Double.isFinite(norm)||norm<1e-6)return null;
        fx/=norm;fz/=norm;
        throttle=brake?0:Math.clamp(throttle,-1d,1d);
        rudder=brake?0:Math.clamp(rudder,-1d,1d);
        double target=throttle*(throttle<0?REVERSE:SPEED);
        double along=vx*fx+vz*fz;
        double drift=vx*(-fz)+vz*fx;
        double surge=(target-along)*(brake?1:target==0?.03:.22);
        double sway=-drift*(brake?1:.18);
        double dx=fx*surge-fz*sway,dz=fz*surge+fx*sway;
        double speed=Math.hypot(vx,vz);
        if(!Double.isFinite(speed))return null;
        if(speed>SPEED){
            // Slow external overspeed gradually, even under a full-speed turn.
            dx=-vx;dz=-vz;
        }
        double length=Math.hypot(dx,dz), limit=(brake?BRAKING:ACCEL)*DT;
        if(length>limit){dx=dx/length*limit;dz=dz/length*limit;}
        double turn=(rudder*TURN_RATE-yaw)*(brake?1:.25);
        double maxTurn=TURN_ACCEL*DT;
        return new Step(dx,dz,Math.clamp(turn,-maxTurn,maxTurn));
    }

    record Impulse(Vector3d linear,Vector3d angular) {}
    static Impulse localImpulse(Step step,Quaterniondc orientation,double mass,Matrix3dc inertia) {
        if(!(mass>0)||!Double.isFinite(mass)||inertia==null||!inertia.isFinite()
                ||!orientation.isFinite()||Math.abs(orientation.lengthSquared()-1)>.001)return null;
        // Firing along a pitched deck would create lift. Start with a horizontal world impulse
        // at COM, then rotate to local space. I_local * deltaOmega_local also handles uneven loads.
        Vector3d linear=orientation.transformInverse(new Vector3d(step.x,0,step.z)).mul(mass);
        Vector3d axis=orientation.transformInverse(new Vector3d(0,1,0));
        Vector3d angular=inertia.transform(axis,new Vector3d());
        if(!(angular.dot(axis)>0))return null;
        angular.mul(-step.rightYaw);
        return linear.isFinite()&&angular.isFinite()?new Impulse(linear,angular):null;
    }
}
