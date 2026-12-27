package dev.realm.frontier.world;

/** A trial is private, short lived and never saved. Only a finished challenge can award a seal. */
final class StarPath {
    static final int PREP=30, LENGTH=52, WAVES=5, HOLD=6;
    static final int LIMIT=PREP+LENGTH*WAVES;
    // Yaw offsets from the player's facing on entry. Each school teaches a different footwork.
    private static final int[][] ARC={
        {0,-27,24,-24,0}, {-21,0,25,5,-22}, {26,-21,16,-26,8},
        {-30,20,-25,30,0}, {0,33,-17,-37,15}, {-36,32,-30,35,0}
    };
    private static final int[][] HEIGHT={
        {0,-7,0,-6,0}, {6,-12,-23,-13,6}, {-4,3,-10,3,-4},
        {6,-8,8,-6,0},{-20,4,-15,5,-18},{-9,7,-19,1,-17}
    };
    private static final int[] CROUCH={0b01010,0b01001,0b00110,0b10101,0b11010,0b01101};
    final int town;
    final float startYaw;
    final long battle;
    final int round;
    int elapsed, wins, held;
    boolean taken;

    StarPath(int town, float yaw, WarFront.Battle b) {
        this.town=town;
        startYaw=yaw;
        battle=b!=null&&b.target==town ? b.number : 0;
        round=battle==0?-1:b.wave;
    }
    int wave() { return Math.clamp((elapsed-PREP)/LENGTH,0,WAVES-1); }
    int phase() {return Math.max(0,elapsed-PREP)%LENGTH;}
    boolean crouch() { return (CROUCH[town] & 1 << wave())!=0; }
    float yaw() {
        float drift=(float)Math.sin(2*Math.PI*phase()/LENGTH)*(town+1);
        return startYaw+ARC[town][wave()]+drift;
    }
    float pitch() {return HEIGHT[town][wave()];}
    boolean cleared() {return elapsed>=LIMIT && wins>=3;}
    boolean sample(float turn, float tilt, boolean low) {
        if (elapsed<PREP || elapsed>=LIMIT || taken) return false;
        boolean aimed=turn*turn+tilt*tilt<=100;
        held=aimed&&crouch()==low?held+1:0;
        if (held<HOLD) return false;
        wins++;
        taken=true;
        return true;
    }
    boolean advance() {
        if (elapsed>=LIMIT) return true;
        int old=wave();
        elapsed++;
        if (wave()!=old) {held=0;taken=false;}
        return elapsed>=LIMIT;
    }
}
