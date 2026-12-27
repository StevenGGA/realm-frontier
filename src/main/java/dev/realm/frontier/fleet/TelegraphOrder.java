package dev.realm.frontier.fleet;

/** Logical 0..15 shaft demand, independent of which side of a gearbox the receiver sits on. */
record TelegraphOrder(int ahead,int yaw) {
    enum Drive { MAIN, STEER }
    enum Action { STOP, REVERSE, SPEED }
    static final TelegraphOrder NEUTRAL=new TelegraphOrder(0,0);

    static TelegraphOrder from(double throttle,double rudder,boolean brake,double along,double yawRate){
        if(!Double.isFinite(throttle+rudder+along+yawRate))return NEUTRAL;
        // A brake order can only use opposing propellers. Disengage before they accelerate backwards.
        if(brake){
            throttle=Math.abs(along)<.28?0:-Math.copySign(Math.min(.65,Math.abs(along)*.35),along);
            rudder=Math.abs(yawRate)<.025?0:-Math.copySign(Math.min(1,Math.abs(yawRate)*5),yawRate);
        }
        return new TelegraphOrder(step(throttle),step(rudder));
    }
    private static int step(double input){return (int)Math.round(Math.clamp(input,-1.0,1.0)*15);}
    int signal(Drive drive,Action action,boolean inverted){
        int demand=drive==Drive.MAIN?ahead:yaw;
        int level=switch(action){
            case STOP -> demand==0?0:15;
            case REVERSE -> demand<0?15:0;
            case SPEED -> Math.abs(demand);
        };
        return inverted?15-level:level;
    }
    /** Larger arrival circle and earlier braking than a small powered launch. No position correction. */
    static SeaPilot.Command navigate(double fx,double fz,double dx,double dz,double speed,double yaw,int length){
        double distance=Math.hypot(dx,dz);
        if(!Double.isFinite(distance+fx+fz+speed+yaw)||Math.hypot(fx,fz)<.95||speed<0)
            return new SeaPilot.Command(0,0,true,SeaPilot.State.UNSAFE);
        double radius=Math.max(4,length*.07);
        if(distance<=radius)return new SeaPilot.Command(0,0,true,
            speed<.30&&Math.abs(yaw)<.035?SeaPilot.State.ARRIVED:SeaPilot.State.SLOW);
        double cross=-fz*dx+fx*dz,along=fx*dx+fz*dz;
        double error=Math.atan2(cross,along);
        // A block-centred waypoint and a rolling keel can disagree by part of a
        // block. Inside the final approach, hold the existing heading when the
        // present line already crosses the centre of the arrival circle. Preserve
        // yaw damping and the full swept-sector check for actual turns.
        if(along>0 && distance<=radius*3 && Math.abs(cross)<=Math.min(1.25,radius*.2))
            error=0;
        double turn=Math.clamp(2.8*error-2.6*yaw,-1d,1d);
        if(Math.abs(error)>.26)return speed>.65?new SeaPilot.Command(0,0,true,SeaPilot.State.SLOW)
            :new SeaPilot.Command(0,turn,false,SeaPilot.State.TURN);
        double limit=Math.min(3,Math.max(.35,(distance-radius)*.16));
        if(speed>limit+.2)return new SeaPilot.Command(0,0,true,SeaPilot.State.SLOW);
        return new SeaPilot.Command(Math.clamp(.22+(limit-speed)*.32,.12,1.0),turn,false,SeaPilot.State.RUN);
    }
}
