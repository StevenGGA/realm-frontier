package dev.realm.frontier.fleet;

import static dev.realm.frontier.fleet.TelegraphOrder.Action.*;
import static dev.realm.frontier.fleet.TelegraphOrder.Drive.*;
import java.util.HashSet;

/** Pure command and manifest checks only. No level, game process, physics simulator or player. */
public final class TelegraphTest {
    static void check(boolean ok,String cause){if(!ok)throw new AssertionError(cause);}
    public static void main(String[] args){
        for(var rig:FreightRig.all()){
            check(rig.docks().size()==2&&rig.docks().getFirst().getX()==-rig.docks().getLast().getX()&&rig.heaters().size()==2&&rig.ports().size()==12,"two plants and four shafts");
            var seen=new HashSet<String>();
            for(var c:rig.ports()){
                check(seen.add(""+Integer.signum(c.pos().getX())+c.drive()+c.action()),"port missing");
                check(TelegraphOrder.NEUTRAL.signal(c.drive(),c.action(),c.inverted())==(c.action()==REVERSE?0:15),"fail safe");
            }
            var n=rig.size().halfLength();
            check(n==65||n==108,"stern envelope");
            check(Lookout.scan(.5,.5,0,-1,rig.size().halfBeam(),n,rig.size().top(),true,1,true,
                (x,z,d,h)->d>=rig.draftLimit()&&h>rig.size().top()),"insufficient deep water envelope");
            check(!Lookout.scan(.5,.5,0,-1,rig.size().halfBeam(),n,rig.size().top(),false,0,false,
                (x,z,d,h)->x!=0||z!=-n-12),"forward obstruction");
            for(int side:new int[]{-1,1}){
                double approach=n*.07+1;
                var straight=TelegraphOrder.navigate(0,-1,.56*side,-approach,.28,0,n);
                check(straight.state()==SeaPilot.State.RUN&&straight.rudder()==0,"do not slew for sub-block drift");
                check(TelegraphOrder.navigate(0,-1,.56*side,-approach,.28,.08*side,n).rudder()*side<0,"damp yaw on approach");
                check(TelegraphOrder.navigate(0,-1,2.5*side,-approach,.28,0,n).rudder()*side>.1,"correct real offset");
                check(TelegraphOrder.navigate(0,-1,.5*side,approach,.28,0,n).state()==SeaPilot.State.TURN,"turn for point behind");
            }
            check(TelegraphOrder.navigate(0,-1,90,0,0,0,n).rudder()>0,"turn to starboard");
            check(TelegraphOrder.navigate(0,-1,-90,0,0,0,n).rudder()<0,"turn to port");
            check(TelegraphOrder.navigate(0,-1,0,-99,0,0,n).throttle()>0,"open throttle");
            check(TelegraphOrder.navigate(0,-1,0,-2,1,0,n).brake(),"coast into approach");
            check(TelegraphOrder.navigate(0,-1,0,-2,.1,0,n).state()==SeaPilot.State.ARRIVED,"arrival");
            check(TelegraphOrder.navigate(0,-1,Double.NaN,0,0,0,n).state()==SeaPilot.State.UNSAFE,"invalid target");
        }
        for(int surge=-15;surge<=15;surge++)for(int turn=-15;turn<=15;turn++){
            var order=TelegraphOrder.from(surge/15d,turn/15d,false,0,0);
            for(var axis:TelegraphOrder.Drive.values()){
                int target=axis==MAIN?surge:turn;
                check(order.signal(axis,STOP,true)==(target==0?15:0),"clutch");
                check(order.signal(axis,SPEED,true)==15-Math.abs(target),"analog");
                check(order.signal(axis,REVERSE,false)==(target<0?15:0),"gear");
            }
        }
        check(TelegraphOrder.from(1,1,true,0,0).equals(TelegraphOrder.NEUTRAL),"brake near zero");
        check(TelegraphOrder.from(1,0,true,2,0).ahead()<0,"counter thrust");
        check(TelegraphOrder.from(1,0,true,-2,0).ahead()>0,"brake reverse");
        check(TelegraphOrder.from(Double.NaN,0,false,0,0).equals(TelegraphOrder.NEUTRAL),"NaN");
        System.out.println("TelegraphTest OK 2 hulls, 24 ports, 961 command pairs, arrival, deep-water clearance and braking");
    }
}
