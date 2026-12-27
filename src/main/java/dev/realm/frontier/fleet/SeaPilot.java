package dev.realm.frontier.fleet;

/** Steer with exactly the same bounded thrust and rudder as the player. East = 90 degrees. */
final class SeaPilot {
    private SeaPilot(){}
    static final int MAX=12;
    // Do not grind against a missed obstacle until the entire fuel supply runs out.
    static final class Progress {
        private double best=Double.POSITIVE_INFINITY;
        private int idle,point=-1;
        boolean stalled(int next,double range){
            return stalled(next,range,400);
        }
        boolean stalled(int next,double range,int timeout){
            if(next!=point||range<=best-.5){best=range;point=next;idle=0;return false;}
            return ++idle>=timeout;
        }
    }
    enum State { TURN, RUN, SLOW, ARRIVED, UNSAFE }
    record Command(double throttle,double rudder,boolean brake,State state) {}
    static int bearing(double fx,double fz){
        return Math.floorMod((int)Math.round(Math.toDegrees(Math.atan2(fx,-fz))),360);
    }
    static Command navigate(double fx,double fz,double dx,double dz,double speed,double yaw,boolean clear){
        double range=Math.hypot(dx,dz);
        if(!Double.isFinite(range+fx+fz+speed+yaw)||Math.hypot(fx,fz)<.95||!clear)
            return new Command(0,0,true,State.UNSAFE);
        if(range<=2.25)
            return new Command(0,0,true,speed<.22&&Math.abs(yaw)<.06?State.ARRIVED:State.SLOW);
        double error=Math.atan2(-fz*dx+fx*dz,fx*dx+fz*dz);
        double turn=Math.clamp(2.4*error-.42*yaw,-1.0,1.0);
        if(Math.abs(error)>.31){
            return speed>.6?new Command(0,0,true,State.SLOW):new Command(0,turn,false,State.TURN);
        }
        // Begin slowing before the mark. No snapping hull position or orientation.
        double desired=Math.min(4.2,Math.max(.65,(range-1.8)*.59));
        if(speed>desired+1.3)return new Command(0,0,true,State.SLOW);
        return new Command(desired/MarineDrive.SPEED,turn,false,State.RUN);
    }
}
