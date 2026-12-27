package dev.realm.frontier.fleet;

import net.minecraft.world.phys.Vec3;

/**
 * Deterministic controller checks. The trajectory model has a two-tick drivetrain delay,
 * independent propeller spool and hull drag. This is not a Sable or in-game docking test.
 */
public final class BerthPilotTest {
    private static final Vec3 NORTH=new Vec3(0,0,-1);
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}

    public static void main(String[] args){
        check(BerthPilot.tipGap(new Vec3(3,0,0),Vec3.ZERO,new Vec3(1,0,0)).lengthSqr()==0,"parallel tips");
        var roll=BerthPilot.tipGap(new Vec3(2.55495,.367487,.281241),Vec3.ZERO,
            new Vec3(.99822337788,-.059577825,.000755382));
        check(Math.abs(roll.length()-.694896)<.0001,"rolled starboard tip");
        check(new BerthPilot().steer(new Vec3(0,0,-1),Vec3.ZERO,NORTH,0,
            Math.cos(Math.toRadians(10.1)),false).issue()!=null,"reject >20 degrees");
        var bad=new BerthPilot().steer(new Vec3(Double.NaN,0,0),Vec3.ZERO,NORTH,0,1,true);
        check(bad.issue()!=null&&bad.order().equals(TelegraphOrder.NEUTRAL),"invalid pose");
        check(new BerthPilot().steer(new Vec3(0,0,-1),Vec3.ZERO,NORTH,0,-1,true).order().ahead()>0,
            "negative equivalent quaternion");
        check(new BerthPilot().steer(new Vec3(0,0,1),Vec3.ZERO,NORTH,0,1,false).order().ahead()<0,
            "back down without a turn");
        for(int dir:new int[]{-1,1}){
            var rudder=new BerthPilot().steer(new Vec3(.22,0,-40*dir),Vec3.ZERO,NORTH,0,1,false);
            check(rudder.order().yaw()==dir,"correct eastward while sailing or backing");
        }
        var missed=new BerthPilot();
        for(int t=0;t<=601;t++){
            var r=missed.steer(new Vec3(.3,.4,0),Vec3.ZERO,NORTH,0,1,true);
            check(!r.arrived()&&r.order().equals(TelegraphOrder.NEUTRAL),"strict half-block tolerance");
            if(t==601)check(r.issue()!=null,"do not wait forever for a bad height");
        }
        var stalled=new BerthPilot();
        for(int i=0;i<=601;i++){
            var r=stalled.steer(new Vec3(0,0,10),Vec3.ZERO,NORTH,0,1,false);
            if(i==601)check(r.issue()!=null&&r.order().equals(TelegraphOrder.NEUTRAL),"stalled drive");
        }
        check(BerthPilot.engine(-14,-2.317,.13,false)>-4,"begin slowing before stern walkway");
        var observed=new Vec3(-375.47932,58.23222,574.07639);
        var heading=new Vec3(.00159847,.08830846,-.99609189);
        var up=new Vec3(-.000047,.996093,.08830849);
        var medium=new FleetPlans.Size(15,65,30);
        for(double speed:new double[]{1.35,2.35}){
            boolean safe=BerthPilot.corridor(observed,heading,up,medium,13,2,.12,2,BerthPilot.horizon(9.80418,speed),
                (x,z,depth,top)->z!=654);
            check(safe==(speed<2),"observed pitch, walkway and braking speed="+speed);
        }
        int count=0;
        for(boolean large:new boolean[]{false,true}){
            clearance(large);
            for(int dir:new int[]{-1,1}){
                for(double distance:new double[]{.25,1,large?60:120}){
                    for(double gain:new double[]{.7,1,1.35}){
                        sail(large,dir*distance,0,gain);
                        count++;
                    }
                }
                // Passing the target under residual motion must not arm the dock.
                sail(large,0,dir*.75,1);
                count++;
            }
        }
        System.out.println("BerthPilotTest OK "+count+" trajectories, north/south clearance, tilt and neutral faults");
    }

    private static void clearance(boolean large){
        int beam=large?20:13,length=large?108:65;
        var size=new FleetPlans.Size(large?23:15,length,large?47:30);
        var centre=new Vec3(-375.5,53,584.5);
        var up=new Vec3(0,1,0);
        for(int dir:new int[]{-1,1}){
            int mask=dir>0?1:2;
            int obstacle=584-dir*(length+12);
            check(!BerthPilot.corridor(centre,NORTH,up,size,beam,mask,.12,(x,z,d,h)->x!=-376||z!=obstacle),
                "missed obstacle in direction "+dir);
            check(BerthPilot.corridor(centre,NORTH,up,size,beam,mask,.12,(x,z,d,h)->
                d==(large?16:10)&&h==size.top()+1&&x< -376+beam+3&&(x!=-376||z!=584+dir*(length+12))),
                "opposite end or pier incorrectly included");
            check(!BerthPilot.corridor(centre,NORTH,up,size,beam,mask,.12,(x,z,d,h)->x!=-376+beam||z!=584),
                "clear both sides");
        }
        // Closing on a terminal, the pitched ship leaves four rows before the builder's walkway.
        for(double pitch:new double[]{-.055,.055}){
            var heading=new Vec3(0,pitch,-Math.cos(pitch));
            var vertical=new Vec3(0,Math.cos(pitch),pitch);
            double remaining=17.58;
            var returning=centre.add(0,0,-remaining-pitch*(large?14:6));
            check(BerthPilot.corridor(returning,heading,vertical,size,beam,2,.12,0,BerthPilot.horizon(remaining,2.35),
                (x,z,d,h)->z!=584+length+5),"project the actual stern rather than the funnel");
            check(!BerthPilot.corridor(returning,heading,vertical,size,beam,2,.12,0,BerthPilot.horizon(remaining,2.35),
                (x,z,d,h)->z!=584+length),"detect a wall at the stopping point");
        }
        var departing=BerthPilot.horizon(-60,.06);
        check(BerthPilot.corridor(centre,NORTH,up,size,beam,3,.12,20,departing,(x,z,d,h)->z!=584+length+5),
            "stern walkway beyond stopping area");
        check(!BerthPilot.corridor(centre,NORTH,up,size,beam,3,.12,20,departing,(x,z,d,h)->z!=584+length+2),
            "near stern must still be checked");
        check(!BerthPilot.corridor(centre,NORTH,up,size,beam,3,.12,20,BerthPilot.horizon(.1,2),(x,z,d,h)->z!=584+length+5),
            "high speed at berth requires braking room");
        check(!BerthPilot.corridor(centre,NORTH,up,size,beam,3,.12,(x,z,d,h)->z!=584+length+10),
            "braking into the rear scan");
    }

    private static void sail(boolean large,double distance,double speed,double gain){
        var pilot=new BerthPilot();
        double d=distance,v=speed,shaft=0;
        double alpha=.4/Math.sqrt(large?168:126);
        int previous=0,delayed=0,coast=0;
        boolean corrected=false;
        for(int t=0;t<3000;t++){
            var gap=new Vec3(.03,large?.26:.20,-d);
            var r=pilot.steer(gap,new Vec3(0,0,-v),NORTH,0,1,large);
            int demand=r.order().ahead();
            check(r.issue()==null&&Math.abs(demand)<=(large?7:5)&&r.order().yaw()==0,
                "drive fault "+r.issue()+" at "+d);
            check(demand*previous>=0,"reverse requires neutral");
            if(demand*speed<0)corrected=true;
            coast=demand==0?coast+1:0;
            if(r.arrived()){
                check(coast>=20&&Math.abs(v)<.05&&gap.length()<.48&&Math.abs(d)<=.131,"premature arrival");
                check(speed==0||corrected,"did not counter residual motion");
                return;
            }
            shaft+=alpha*(delayed-shaft);
            delayed=previous;
            previous=demand;
            v+=.25*((large?.27:.42)*gain*shaft-v);
            d-=v/20;
        }
        throw new AssertionError("did not converge: large="+large+", distance="+distance+", gain="+gain);
    }
}
