package dev.realm.frontier.fleet;

public class SeaPilotTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        check(SeaPilot.bearing(0,-1)==0&&SeaPilot.bearing(1,0)==90&&SeaPilot.bearing(0,1)==180
            &&SeaPilot.bearing(-1,0)==270,"cardinal bearings");
        check(SeaPilot.navigate(0,-1,8,0,0,0,true).rudder()>0,"turn right");
        check(SeaPilot.navigate(0,-1,-8,0,0,0,true).rudder()<0,"turn left");
        check(SeaPilot.navigate(0,-1,0,-60,4,0,false).brake(),"blocked stops");
        check(SeaPilot.navigate(0,-1,0,-1,4,0,true).state()==SeaPilot.State.SLOW,"no premature arrival");
        check(SeaPilot.navigate(0,-1,Double.NaN,0,1,0,true).brake(),"invalid mark");
        var blocked=new SeaPilot.Progress();
        for(int tick=0;tick<400;tick++)check(!blocked.stalled(0,15),"stopped too soon");
        check(blocked.stalled(0,15),"missed stationary obstacle");
        check(!blocked.stalled(1,95),"new leg");
        for(int tick=0;tick<2000;tick++)check(!blocked.stalled(1,95-tick*.01),"slow progress");
        int arrivals=0;
        for(int degrees=0;degrees<360;degrees+=15){
            var voyage=new SeaPilot.Progress();
            double a=Math.toRadians(degrees),x=0,z=0,vx=0,vz=0,omega=0;
            for(double[] goal:new double[][]{{0,-52},{64,-52},{-9,4},{0,0}}){
                boolean arrived=false;
                for(int n=0;n<1300;n++){
                    double fx=Math.sin(a),fz=-Math.cos(a);
                    var c=SeaPilot.navigate(fx,fz,goal[0]-x,goal[1]-z,Math.hypot(vx,vz),omega,true);
                    check(Math.abs(c.rudder())<=1&&Math.abs(c.throttle())<=1,"bounded control");
                    if(c.state()==SeaPilot.State.ARRIVED){arrived=true;arrivals++;break;}
                    check(!voyage.stalled(arrivals,Math.hypot(goal[0]-x,goal[1]-z)),"false stall");
                    var d=MarineDrive.steer(fx,fz,vx,vz,omega,c.throttle(),c.rudder(),c.brake());
                    vx+=d.x();vz+=d.z();omega+=d.rightYaw();a+=omega/20;x+=vx/20;z+=vz/20;
                }
                check(arrived,"failed approach "+degrees+" x="+x+" z="+z);
            }
        }
        System.out.println("SeaPilotTest OK "+arrivals+" waypoint arrivals in numerical steering model; no world or physics engine");
    }
}
