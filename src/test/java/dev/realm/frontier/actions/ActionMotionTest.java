package dev.realm.frontier.actions;

import static dev.realm.frontier.actions.ActionMotion.*;

/** Standalone Java 21 executable, no client classpath or enabled assertions needed. */
public final class ActionMotionTest {
    private static void check(boolean pass,String message){if(!pass)throw new AssertionError(message);}
    private static void near(float a,float b){check(Math.abs(a-b)<.0001f,"different values "+a+" vs "+b);}
    private static void bound(Pose a){
        check(Math.abs(a.x())<=.55f&&Math.abs(a.y())<=.21f&&Math.abs(a.z())<=.22f,"camera offset");
        check(Math.abs(a.pitch())<90&&Math.abs(a.yaw())<90&&Math.abs(a.roll())<90,"camera angles");
        check(Math.abs(a.lift())<=95&&Math.abs(a.sweep())<=50&&Math.abs(a.twist())<=40,"joint travel");
        check(a.weight()>=0&&a.weight()<=1,"weight");
        var left=a.side(-1);
        near(a.x(),-left.x());near(a.y(),left.y());near(a.z(),left.z());
        near(a.pitch(),left.pitch());near(a.yaw(),-left.yaw());near(a.roll(),-left.roll());
        near(a.lift(),left.lift());near(a.sweep(),-left.sweep());near(a.twist(),-left.twist());
    }
    public static void main(String[] args){
        for(int i=0;i<=1000;i++){
            float u=i/1000f;
            bound(slash(u));bound(cast(u*48,0));bound(cast(22,u*RELEASE));bound(cast(1,u*RELEASE));
        }
        near(slash(0).weight(),0);near(slash(1).weight(),0);
        near(cast(0,0).weight(),0);near(cast(33,RELEASE).weight(),0);
        near(cast(13,0).x(),cast(37,0).x());near(cast(13,0).x(),cast(13,.00001f).x());
        check(cast(2,2).weight()<.3f&&cast(8,2).weight()==1,"short taps");
        check(slash(.16f).x()>0&&slash(.47f).x()<0&&slash(.66f).y()<0,"diagonal cut");
        for(int hand:new int[]{1,2}){
            var state=new Gesture();
            check(!state.update(0,hand,0),"idle");
            for(int tick=1;tick<=14;tick++)check(state.update(hand,3,tick)&&state.hand==hand,"active hand");
            var held=state.at(1);
            check(state.update(0,3,0),"release");near(held.lift(),state.at(0).lift());
            for(int t=1;t<RELEASE;t++)check(state.update(0,3,0),"release ended early");
            check(!state.update(0,3,0)&&state.at(0)==REST,"return to rest");
            state.update(hand,3,10);
            check(!state.update(0,3-hand,0),"hand swapped");
            state.update(hand,3,12);state.update(0,3,0);
            check(state.update(3-hand,3,1)&&state.hand==3-hand&&state.release==-1,"new gesture");
        }
        var left=new Wheel();var right=new Wheel();
        for(int n=0;n<15;n++){
            float old=left.turn(1);
            left.update(-1,1,false);right.update(1,1,false);
            near(old,left.turn(0));near(left.turn(.6f),-right.turn(.6f));
            check(left.turn(1)<old&&left.turn(1)>-1&&left.reach(1)>0,"steering damping");
        }
        for(int n=0;n<20;n++)left.update(-1,1,true);
        near(left.turn(1),0);near(left.reach(1),-1);
        System.out.println("ActionMotionTest OK cast, cut, mirrored hands, swaps, release and helm damping");
    }
}
