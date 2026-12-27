package dev.realm.frontier.actions;

/** Pure animation curves. Distances are in hand-camera space, angles in degrees.
 * The rig is authored for a right hand and reflected once for the other side. */
final class ActionMotion {
    private ActionMotion() {}

    record Pose(float x,float y,float z,float pitch,float yaw,float roll,
                float lift,float sweep,float twist,float weight) {
        Pose blend(Pose to,float t) {
            return new Pose(mix(x,to.x,t),mix(y,to.y,t),mix(z,to.z,t),
                mix(pitch,to.pitch,t),mix(yaw,to.yaw,t),mix(roll,to.roll,t),
                mix(lift,to.lift,t),mix(sweep,to.sweep,t),mix(twist,to.twist,t),mix(weight,to.weight,t));
        }
        Pose side(int sign) {
            return sign==1?this:new Pose(-x,y,z,pitch,-yaw,-roll,lift,-sweep,-twist,weight);
        }
    }
    private static float mix(float from,float to,float t){return from+(to-from)*t;}
    private static float ease(float progress) {
        float u=Math.clamp(progress,0f,1f);
        return u*u*(3-2*u);
    }
    static final Pose REST=new Pose(0,0,0,0,0,0,0,0,0,0);
    // Close to the shoulder, push through the line of sight, then float just below it.
    private static final Pose DRAW=new Pose(-.075f,.126f,.065f,9,-12,26,-93,18,27,1);
    private static final Pose PUSH=new Pose(-.325f,.15f,-.181f,-46,16,9,-77,-14,-8,1);
    private static final Pose FLOAT=new Pose(-.241f,.129f,-.09f,-31,9,14,-66,-9,-4,1);
    private static final Pose BREATH=new Pose(-.263f,.157f,-.112f,-34,12,18,-70,-12,-7,1);
    private static final Pose FLICK=new Pose(-.359f,.083f,-.209f,-58,3,37,-60,-30,-29,1);
    static final int RELEASE=7;

    static Pose cast(float ticks,float release) {
        Pose hold;
        if(ticks<4)hold=REST.blend(DRAW,ease(ticks/4));
        else if(ticks<9)hold=DRAW.blend(PUSH,ease((ticks-4)/5));
        else if(ticks<13)hold=PUSH.blend(FLOAT,ease((ticks-9)/4));
        else hold=FLOAT.blend(BREATH,.5f-.5f*(float)Math.cos((ticks-13)*Math.PI/12));
        if(release<=0)return hold;
        // A one-tick tap should not snap to a full-strength flourish.
        Pose flick=REST.blend(FLICK,ease(ticks/6));
        return release<2?hold.blend(flick,ease(release/2)):flick.blend(REST,ease((release-2)/(RELEASE-2)));
    }

    // Draw high, cut diagonally, follow the blade's inertia and take it back outside the reticle.
    // In third person, vanilla already swings the shoulder and turns the torso.
    private static final Pose HIGH=new Pose(.057f,.178f,.016f,14,-22,-23,-29,31,29,1);
    private static final Pose CUT=new Pose(-.454f,.131f,-.206f,-48,30,64,-28,-38,-29,1);
    private static final Pose LOW=new Pose(-.53f,-.078f,-.067f,-62,45,87,8,-45,-38,.9f);
    static Pose slash(float u) {
        if(u<.16f)return REST.blend(HIGH,ease(u/.16f));
        if(u<.47f)return HIGH.blend(CUT,ease((u-.16f)/.31f));
        if(u<.66f)return CUT.blend(LOW,ease((u-.47f)/.19f));
        return LOW.blend(REST,ease((u-.66f)/.34f));
    }

    /** Bits 1 and 2 refer to the main and off hand, regardless of left-handedness. */
    static final class Gesture {
        int hand,held,release=-1;
        boolean update(int using,int equipped,int time) {
            if(using!=0&&(using&equipped)!=0){
                hand=using;held=Math.max(1,time);release=-1;
            }else if(hand==0||(hand&equipped)==0||++release>=RELEASE){
                hand=held=0;release=-1;
            }
            return hand!=0;
        }
        Pose at(float partial){
            return hand==0?REST:release<0?cast(held-1+partial,0):cast(held,release+partial);
        }
    }

    /** Short damped response; no state changes during rendering. */
    static final class Wheel {
        private float oldTurn,turn,oldReach,reach;
        void update(int direction,int throttle,boolean brake) {
            oldTurn=turn;oldReach=reach;
            turn=mix(turn,brake?0:direction,.38f);
            reach=mix(reach,brake?-1:throttle*.62f,.45f);
        }
        float turn(float partial){return mix(oldTurn,turn,partial);}
        float reach(float partial){return mix(oldReach,reach,partial);}
    }
}
