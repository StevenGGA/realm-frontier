package mcc.live;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.client.event.*;
import static java.lang.Math.*;
import static mcc.live.BladeMesh.*;

/** Animation timelines use the local world clock. No damage, hit checks or teleports here. */
public final class BladeShow {
    static final List<Scene> show=new ArrayList<>();
    static ClientLevel world;
    static double handStart=-100;
    static int handArt;
    static double clock(){
        var mc=Minecraft.getInstance();
        return mc.level==null?0:(mc.level.getGameTime()+mc.getTimer().getGameTimeDeltaPartialTick(true))*.05;
    }
    static final class Scene {
        final int n,p,who,count;
        final long cast;
        final double birth,life;
        final Vec3 o,at,dir;
        final List<Vec3> points=new ArrayList<>();
        int sound=-1;
        Scene(CompoundTag d){
            birth=clock();n=d.getInt("n");p=d.getInt("p");who=d.getInt("who");cast=d.getLong("start");count=d.getInt("count");
            o=BladeSignals.read(d,"a");at=BladeSignals.read(d,"b");dir=Vec3.directionFromRotation(0,d.getFloat("yaw"));
            for(int i=0;i<(n==6?5:3) && d.contains("s"+i+"x");i++)points.add(BladeSignals.read(d,"s"+i));
            life=switch(n){
                case 1->p==0?1.12:1.04;
                case 2,5->p==0?8.35:.94;
                case 3->p==3?1.04:.78;
                case 4->1.15;
                case 6->p==0?5.1:p==3?1.98:1;
                case 7,8,9->p==0?(n==8?3.85:5.1):n==8&&p==1?3:1.1;
                case 10->p==0?3.1:1.38;
                case 11->p<=1?9.65:1.35;
                case 12->p==0?8.1:3;
                default->0;
            };
        }
        boolean local(){var player=Minecraft.getInstance().player;return player!=null&&who==player.getId();}
        boolean same(Scene b){return n==b.n&&who==b.who&&cast==b.cast;}
        void draw(BladeMesh g,double t,float partial){
            g.first=local()&&Minecraft.getInstance().options.getCameraType().isFirstPerson();
            var owner=world.getEntity(who);
            Vec3 pos=owner==null?o:owner.getPosition(partial);
            Vec3 forward=owner==null?dir:Vec3.directionFromRotation(0,owner.getViewYRot(partial));
            boolean follow=p==0&&(n==2||n==5||n==7);
            if(n==6) BladeConstellation.draw(g,this,t,pos,forward);
            else if(n==2||n==5) BladeForms.draw(g,n,p,t,follow?pos:o,at,follow?forward:dir);
            else if(n>=7&&n<=9) BladeMagic.draw(g,n,p,t,follow?pos:o,at,follow?forward:dir);
            else BladeArts.draw(g,this,t);
            BladeDirector.impact(g,this,t);
        }
    }
    static void receive(CompoundTag d){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null)return;
        if(world!=mc.level){show.clear();world=mc.level;handStart=-100;}
        Scene s=new Scene(d);
        if(s.n<1||s.n>12 || (!s.local()&&mc.player.distanceToSqr(s.o)>4096))return;
        if(s.p==3 && s.n!=1 && s.n!=4 && s.n!=8 || s.n==8&&s.p==2 || s.n==11&&s.p==1)
            show.removeIf(old->s.same(old)&&(old.p==0||s.n==11&&old.p==1||s.n==8&&old.p==1));
        if(show.size()>=80)show.removeFirst();
        show.add(s);
        if(Boolean.getBoolean("mcc.traceArts")) System.out.println("[MCC-CUE] "+System.nanoTime()+" "+s.n+" "+s.p+" "+s.count+" "+s.points.size()+" "+s.who+" "+s.cast);
        BladeScore.play(s);
        if(s.n==1 || s.n==3){
            if(s.local()&&s.p==0){handStart=s.birth;handArt=s.n;}
            BladeAudio.play(s.p==3?4:s.p==0?0:2,s.n==1?s.at:s.at.lerp(s.o,.28));
        }
    }
    @SubscribeEvent public static void clear(ClientPlayerNetworkEvent.LoggingOut e){show.clear();world=null;handStart=-100;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        if(world==null)return;
        if(world!=Minecraft.getInstance().level){show.clear();world=null;return;}
        double now=clock();
        show.removeIf(s->now-s.birth>s.life||now<s.birth-.25);
        for(Scene s:show)if(s.n==3&&s.p!=3){
            double t=now-s.birth;
            int k=t>=.46?3:t>=.31?2:t>=.15?1:0;
            if(k>0 && k>s.sound){BladeAudio.play(k,s.at);s.sound=k;}
        }
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL||show.isEmpty()||world!=Minecraft.getInstance().level)return;
        if(e.getCamera()!=Minecraft.getInstance().gameRenderer.getMainCamera())return;
        double now=clock();
        try(BladeMesh g=new BladeMesh(e)){
            for(Scene s:show){
                double t=max(0,now-s.birth);
                if(t<=s.life)s.draw(g,t,e.getPartialTick().getGameTimeDeltaPartialTick(true));
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void hands(RenderHandEvent e){
        if(world==null||world!=Minecraft.getInstance().level)return;
        float t=(float)(clock()-handStart);
        if(t<0||t>1.2f)return;
        if(handArt==1)BladeHand.single(e,t);
        else BladeHand.render(e,t);
    }
    @SubscribeEvent public static void lens(CalculateDetachedCameraDistanceEvent e){BladeDirector.distance(e);}
    @SubscribeEvent public static void angles(ViewportEvent.ComputeCameraAngles e){BladeDirector.angles(e);}
}
