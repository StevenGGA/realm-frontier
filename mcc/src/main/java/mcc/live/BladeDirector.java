package mcc.live;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import static mcc.live.BladeShow.*;
import static mcc.live.BladeMesh.*;
import static java.lang.Math.*;

/** Works upstream of the vanilla camera collision pass. No entity or perspective changes. */
final class BladeDirector {
    private BladeDirector(){}
    static boolean cinematic=true;
    static void toggle(Minecraft mc){
        cinematic=!cinematic;
        mc.player.displayClientMessage(Component.literal("奥义运镜 · "+(cinematic?"第三人称电影":"自由视角")),true);
    }
    record Shot(double yaw,double pitch,double roll,double radius){}
    static Shot track(Scene s,double t){
        double out=ease((s.life-t)/.36),in=ease(t/.31);
        if(s.n==6){
            if(s.p==3){
                double drop=ease((t-.42)/.78);
                return new Shot((-10+24*drop)*out,(-4.6+27.6*drop)*out,(-1+1.6*drop)*out,4+(9.5-3.3*sin(drop*PI))*out);
            }
            // Deliberate cuts on the first hand signal and the second launch.
            double cap=BladeConstellation.budget(s.count)/108.;
            if(t<1.03){
                double u=ease(t/1.03);
                return new Shot(143+39*u,-10.5-3.4*cap+1.25*(1-u),2.2*(1-u),3.1+1.96*cap+.53*u);
            }
            if(t<1.94){
                double u=ease((t-1.03)/.91);
                return new Shot(-74+46*u,6+10*u,1.8-3*u,6+6.3*u);
            }
            double k=ease((t-1.94)/1.49), back=ease((t-3.48)/.97);
            if(t<3.45)return new Shot(-9+17*k,20-4*k,-1+2*k,13.5);
            // Over the shoulder for the last two bursts, after showing the full formation.
            return new Shot(18-14*back,4-8*back,.9-2*back,4.5+1.85*back);
        }
        double envelope=out*in;
        double az=0,el=0,range=8.2,tilt=0;
        switch(s.n){
            case 1 -> {az=-42;el=18;range=13;tilt=-4;}
            case 2 -> {az=29*(1-ease(t/1.42));el=4;range=11;}
            case 3 -> {az=-25+22*ease(t/.86);el=9;tilt=-3;range=6.4;}
            case 4 -> {az=12;el=4;range=6.2;tilt=2;}
            case 5 -> {az=-24*(1-ease(t/1.1));el=2.5;range=9.6;}
            case 7 -> {az=-13*(1-ease(t/.87));el=6;range=9;}
            case 8 -> {az=37-48*ease(t/2.4);el=18;range=13.8;}
            case 9 -> {az=-17+21*ease(t/4);el=8;range=10.2;}
            case 10 -> {az=20-35*ease(t/3);el=8;range=8.8;tilt=3;}
            case 11 -> {az=9*(1-ease(t/.83));el=12;range=13.2;}
            case 12 -> {az=29-38*ease(t/5);el=8;range=11.3;}
        }
        return new Shot(az*envelope,el*envelope,tilt*envelope,4+(range-4)*envelope);
    }
    static Shot shot(){
        var mc=Minecraft.getInstance();
        if(!cinematic||world==null||world!=mc.level||mc.player==null||!mc.player.isAlive()
            ||mc.getCameraEntity()!=mc.player||mc.options.getCameraType().isFirstPerson()
            ||mc.options.getCameraType().isMirrored()||mc.options.screenEffectScale().get()<=0)return null;
        double now=clock();
        for(int i=show.size()-1;i>=0;i--){
            Scene s=show.get(i);
            if(!s.local()||s.p!=0&&s.p!=3&&!(s.n==8&&s.p==2)&&!(s.n==11&&s.p==1))continue;
            double t=max(0,now-s.birth);
            if(t>s.life)continue;
            return track(s,t);
        }
        return null;
    }
    static void distance(CalculateDetachedCameraDistanceEvent e){
        if(e.isCameraFlipped())return;
        var shot=shot();
        if(shot!=null)e.setDistance((float)shot.radius);
    }
    static void angles(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();
        if(world!=mc.level||show.isEmpty()||mc.getCameraEntity()!=mc.player
            ||e.getCamera()!=mc.gameRenderer.getMainCamera()||!cinematic)return;
        double scale=mc.options.screenEffectScale().get();
        if(scale<=0)return;
        var shot=shot();
        double now=clock(),kick=0;
        for(Scene s:show)if(s.local()){
            double t=now-s.birth-(s.n==6&&s.p==3?.5:s.n==6&&s.p!=0?.45:0);
            if(t>=0&&t<.3)kick+=(s.p==3?2.95:.79)*sin(t*57)*exp(-12*t);
        }
        kick=clamp(kick,-1.7,1.7)*scale;
        if(shot!=null){
            e.setYaw(e.getYaw()+(float)shot.yaw);
            e.setPitch((float)clamp(e.getPitch()+shot.pitch,-75,75));
            e.setRoll((float)(e.getRoll()+shot.roll*scale));
        }
        e.setRoll(e.getRoll()+(float)kick);
        e.setPitch(e.getPitch()+(float)(kick*.51));
    }
    // No block or entity edits. A tilted terrain surface must never be filled over a void.
    static void impact(BladeMesh g,Scene s,double t){
        if(s.p==0 || g.triangles>39000)return;
        if(s.n==6&&s.p==3)t-=.5;
        if(t<0||t>=1.45)return;
        Vec3 c=s.at;
        double radius=0,power=1;
        int ink=0xff9c2b;
        switch(s.n){
            case 1 -> {if(s.p==3){radius=6;ink=0xff4236;}}
            case 2 -> {if(s.p>=2){radius=s.p==3?9:5;power=s.p==3?1.12:.59;if(s.p==2)c=s.o;}}
            case 3 -> {if(s.p==3){radius=4;ink=0xad75ff;c=c.add(0,-.9,0);power=.58;}}
            case 4 -> {if(s.p==3){radius=6.8;c=c.add(0,-.9,0);}}
            case 5 -> {if(s.p==2){radius=5.2;c=c.add(0,-1,0);power=.65;}}
            case 6 -> {if(s.p==3){radius=7.1+2.75*sat((s.count-3)/25.);power=1.22;}}
            case 7 -> {if(s.p==3){radius=8;ink=0x51c9ff;}}
            case 8 -> {if(s.p==2){radius=10;ink=0x73eeff;}}
            case 9 -> {if(s.p==3){c=s.o.lerp(s.at,.36);radius=7;ink=0x27efbe;}}
            case 10 -> {if(s.p==3){radius=9;ink=0x9840ff;}}
            case 11 -> {if(s.p==3){radius=11;ink=0xbd79ff;c=s.o;}}
        }
        if(radius>0){
            if(s.n==6)flare(g,c,t,power);
            BladeEarth.draw(g,c,t,radius,ink,power);
        }
    }

    static void flare(BladeMesh g,Vec3 c,double t,double power){
        if(t>.87)return;
        double a=ease(1-t/.87),flare=exp(-t*9.4),u=1-exp(-t*10);
        double proximity=ease((c.distanceTo(g.eye)-1.4)/3.);
        if(proximity<.01)return;
        Vec3 heart=c.add(0,.78,0);
        g.star(heart,9.2*(1-.41*u),0xffe794,flare*proximity);
        for(int j=0;j<3;j++){
            double r=(5.1+3.3*j)*u;
            g.ring(c.add(0,.12+.24*j,0),X,Z,r,.069+.08*j, j==1?0x8af8ff:0xffc657,a*proximity);
        }
        for(int i=0;i<64;i++){
            double yaw=TAU*i/64.;
            Vec3 d=radial(X,Z,yaw),x=radial(X,Z,yaw+PI*.5);
            double f=BladeArts.hash(1+i);
            double rise=(1.-exp(-18*t))*ease((.67-t)/.46);
            Vec3 foot=c.add(d.scale(.24+f*4)).add(0,.11,0);
            Vec3 tip=foot.add(0,(1.9+7.4*BladeArts.hash(i*7))*rise,0).add(d.scale((1.7+2.2*f)*rise));
            Vec3 edge=x.scale(.24+.35*f);
            int hue=i%4==0?0x70e7ff:0xffb127;
            if(rise>.001){
                g.tri(foot.add(edge),foot.subtract(edge),tip,hue,.48*a*proximity);
                g.glow(foot,tip,(.052+f*.19)*rise,hue,a*proximity);
            }
            Vec3 ember=heart.add(d.scale((4+9*f)*(1.-exp(-3*t)))).add(0,t*(2+9*BladeArts.hash(i*11))-8*t*t,0);
            g.line(ember,ember.lerp(heart,.14),.049,hue,a*proximity);
        }
    }
}
