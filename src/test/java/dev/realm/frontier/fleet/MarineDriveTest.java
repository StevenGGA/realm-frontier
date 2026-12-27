package dev.realm.frontier.fleet;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import static dev.realm.frontier.fleet.MarineDrive.*;

/** Arithmetic and coordinate-space tests only. No game, registry bootstrap or native physics. */
public final class MarineDriveTest {
    private static int checks;
    private static void check(boolean value,String reason) {
        if(!value)throw new AssertionError(reason);
        checks++;
    }
    private static void close(double actual,double expected,String reason) {
        check(Math.abs(actual-expected)<1e-8,reason+" expected "+expected+" got "+actual);
    }

    private static void trial(double throttle,double rudder,double speed,double rate) {
        double vx=0,vz=0,yaw=0;
        for(int i=0;i<240;i++){
            var d=steer(0,-1,vx,vz,yaw,throttle,rudder,false);
            check(Math.hypot(d.x(),d.z())<=.120001,"unbounded surge");
            check(Math.abs(d.rightYaw())<=.080001,"unbounded steering");
            vx+=d.x();vz+=d.z();yaw+=d.rightYaw();
            check(Math.hypot(vx,vz)<=SPEED+1e-8,"overspeed");
            check(Math.abs(yaw)<=TURN_RATE+1e-8,"excess yaw");
        }
        close(vx,0,"no lateral acceleration on straight course");
        close(-vz,speed,"surge");
        close(yaw,rate,"positive is right");
        for(int i=0;i<30;i++){
            var d=steer(0,-1,vx,vz,yaw,1,1,true);
            check(Math.hypot(d.x(),d.z())<=.250001,"unbounded brake");
            check(Math.hypot(vx+d.x(),vz+d.z())<=Math.hypot(vx,vz)+1e-8,"brake accelerated");
            vx+=d.x();vz+=d.z();yaw+=d.rightYaw();
        }
        close(Math.hypot(vx,vz),0,"brake stop");
        close(yaw,0,"angular brake");
    }

    public static void main(String[] args) {
        trial(1,1,SPEED,TURN_RATE);
        trial(-7,-2,-REVERSE,-TURN_RATE);
        trial(.5,0,SPEED*.5,0);
        trial(0,1,0,TURN_RATE);
        check(steer(0,-1,0,0,0,Double.NaN,1,false)==null,"NaN input");
        check(steer(0,-1,0,0,0,0,Double.POSITIVE_INFINITY,true)==null,"infinite input");
        check(steer(0,0,0,0,0,1,1,false)==null,"degenerate bow");
        var east=steer(1,0,0,0,0,1,0,false);
        close(east.x(),.12,"eastbound");
        close(east.z(),0,"no cross thrust");
        var idle=steer(0,-1,1,-1,.2,0,0,false);
        check(idle.x()<0&&idle.z()>0&&idle.rightYaw()<0,"damping");
        var collision=steer(0,-1,0,-30,0,1,0,false);
        close(collision.z(),.12,"bounded overspeed correction");
        check(immerses(63.20,62.88)&&immerses(62.5,62.88),"afloat");
        check(!immerses(63.5,63)&&!immerses(60,63)&&!immerses(64,63),"dry or submerged");

        var tilt=new Quaterniond().rotationXYZ(.25,-1.2,.15);
        var step=new Step(.08,-.06,.04);
        for(double scale:new double[]{1,1000}){
            var inertia=new Matrix3d().scaling(2*scale,7*scale,5*scale).m01(.3*scale).m10(.3*scale);
            var impulse=localImpulse(step,tilt,12*scale,inertia);
            Vector3d deltaV=tilt.transform(impulse.linear()).div(12*scale);
            Vector3d deltaW=tilt.transform(inertia.invert().transform(impulse.angular()));
            close(deltaV.x(),.08,"mass-scaled acceleration");
            close(deltaV.y(),0,"no world lift on tilted deck");
            close(deltaV.z(),-.06,"course transformed back");
            close(deltaW.x(),0,"no pitch");
            close(deltaW.y(),-.04,"right yaw in world coordinates");
            close(deltaW.z(),0,"no roll");
        }
        check(localImpulse(step,tilt,0,new Matrix3d())==null,"invalid mass");
        check(localImpulse(step,tilt,5,new Matrix3d().zero())==null,"missing inertia");
        System.out.println("MarineDriveTest OK "+checks+" arithmetic checks, no world or Sable simulation");
    }
}
