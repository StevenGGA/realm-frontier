package mcc.live;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static mcc.live.BladeMesh.*;

/**
 * A visual disturbance confined to the supplied tangent plane. Stable indexed
 * trajectories allow playback at arbitrary frame rates without world mutations.
 */
final class BladeEarth {
    private final BladeMesh g;
    private final Vec3 o;
    private final double t, radius, power, scale, waveTime, fade;
    private final int hue, hot, stone, soot, limit;
    private final boolean light;

    static void draw(BladeMesh g,Vec3 floor,double age,double radius,int rgb,double weight) {
        if (!(age>=0 && age<1.45 && radius>0 && weight>0) || floor.distanceToSqr(g.eye)>128*128) return;
        new BladeEarth(g,floor,age,radius,rgb,weight).show();
    }

    private BladeEarth(BladeMesh mesh,Vec3 origin,double age,double r,int rgb,double weight) {
        g=mesh; o=origin.add(0,.038,0); t=age; radius=clamp(r,4.,16.); power=clamp(weight,.35,1.3);
        light=power<.7;
        limit=g.triangles+(light?1296:5996);
        waveTime=.18+.014*radius;
        scale=(.52+.039*radius)*sqrt(power);
        fade=ease((1.45-t)/.43);
        hue=rgb&0xffffff;
        hot=mix(hue,0xfff9da,.69);
        stone=mix(0x707177,hue,.15);
        soot=mix(0x1c1b22,hue,.075);
    }

    private static double noise(int k) {
        int h=k*0x9e3779b9+0x667014;
        h=(h^h>>>16)*0x7feb352d; h=(h^h>>>15)*0x846ca68b;
        return ((h^h>>>16)&65535)/65535.;
    }
    private static int mix(int a,int b,double blend) {
        int u=(int)(sat(blend)*256),v=256-u;
        return ((((a&0xff00ff)*v+(b&0xff00ff)*u)>>>8)&0xff00ff)
              |((((a&0x00ff00)*v+(b&0x00ff00)*u)>>>8)&0x00ff00);
    }
    private static Vec3 dir(double a){return new Vec3(cos(a),0,sin(a));}
    private static Vec3 perp(Vec3 v){return new Vec3(-v.z,0,v.x);}
    private double arrive(double fraction){return waveTime*(.61*fraction+.39*fraction*fraction);}
    private double view(Vec3 p){return g.first?ease((p.distanceTo(g.eye)-.85)/1.95):1;}
    private boolean room(int count){return g.triangles+count<=limit;}

    private void show() {
        cracks();
        pressure();
        dust();
        // Render broad tilted plates first. Flying tiles and chips silhouette against them.
        rocks(0,light?6:21);
        rocks(1,light?11:47);
        rocks(2,light?18:74);
        sparks();
    }

    // Tapered strips lie flat, so the split is legible from an overhead camera.
    private void split(Vec3 a,Vec3 b,double w,double delay,double span) {
        if(t<=delay || !room(8))return;
        double q=sat((t-delay)/span), pulse=ease((delay+.43-t)/.36);
        Vec3 end=a.lerp(b,q), n=perp(b.subtract(a)).normalize();
        Vec3 x=n.scale(w), y=x.scale(1-.46*q);
        double vis=fade*(.73+.24*pulse);
        g.quad(a.subtract(x),a.add(x),end.add(y),end.subtract(y),0x100f19,vis);
        g.quad(a.add(x),a.add(x.scale(1.35)),end.add(y.scale(1.35)),end.add(y),stone,vis*.88);
        x=x.scale(.46); y=y.scale(.42);
        g.quad(a.subtract(x),a.add(x),end.add(y),end.subtract(y),hue,vis*(.53+.47*pulse));
        if(pulse>0){
            Vec3 h=x.scale(.47);
            g.tri(a.subtract(h),a.add(h),end,hot,pulse*.98);
            g.tri(a.add(x.scale(4)),a.subtract(x.scale(4)),end,hue,pulse*.17);
        }
    }

    private void cracks(){
        int count=light?6:15, steps=light?5:7;
        for(int i=0;i<count;i++){
            int s=i*197+71;
            double a=TAU*(i+.62*noise(s))/count;
            double length=radius*(.72+.31*noise(s+1));
            double width=(.13+.14*noise(s+2))*scale;
            Vec3 v=dir(a),k=perp(v),start=o;
            for(int j=1;j<=steps;j++){
                double f=j/(double)steps, at=arrive((j-1.)/steps)*.84;
                if(t<=at)break;
                double span=arrive(f)*.84-at;
                Vec3 p=o.add(v.scale(f*length)).add(k.scale((noise(s+j*9)-.5)*length*.108));
                split(start,p,width*(1.16-.89*f),at,span);
                if(j==2 || !light&&j==5){
                    double sign=noise(s+j)<.5?-1:1;
                    Vec3 branch=p;
                    int n=light?2:3;
                    for(int b=0;b<n;b++){
                        Vec3 tip=branch.add(dir(a+sign*(.29+.91*noise(s+j*5+b))).scale(length*(.06+.07*noise(s+j*13+b))));
                        split(branch,tip,width*(.45-.14*b),at+span*(1+.67*b),span*.69);
                        branch=tip;
                    }
                }
                start=p;
            }
        }
    }

    // The front has a near-vertical fractured lip and a receding sheet of compressed air.
    private void pressure(){
        if(t>waveTime+.21)return;
        double q=sat(t/waveTime);
        double r=radius*q*(1.39-.39*q);
        double alpha=power*ease((waveTime+.17-t)/.21);
        int count=light?24:75;
        Vec3 last=null,top=null,back=null;
        for(int i=0;i<=count;i++){
            int h=(i%count)*19;
            Vec3 v=dir(i*TAU/count);
            double d=r*(.965+.071*noise(h));
            double height=(.12+.91*noise(h+3))*scale*(1.35-.64*q);
            Vec3 p=o.add(v.scale(d)),tip=p.add(v.scale(height*.53)).add(0,height,0);
            Vec3 inner=o.add(v.scale(d*(.72+.13*noise(h+9)))).add(0,.05,0);
            if(last!=null && room(8)){
                double air=alpha*view(p);
                g.quad(last,p,inner,back,hue,.18*air);
                g.tri(last,p,tip,hot,.43*air);
                g.tri(last,tip,top,hue,.16*air);
                g.line(last,p,.10*scale,hot,.94*air);
                if(!light)g.line(last,p,.42*scale,hue,.27*air);
            }
            last=p;top=tip;back=inner;
        }
    }

    // Distinct blocky, stepped puffs. Expansion trails the stone fronts and rises in vortices.
    private void dust(){
        int count=light?10:43;
        for(int i=0;i<count;i++){
            int s=i*67+4021;
            double a=TAU*(i+noise(s))/count;
            double band=.47+.47*noise(s+1), age=t-arrive(band)-.04-.10*noise(s+2);
            if(age<0)continue;
            double u=age/(.65+.49*noise(s+3));
            if(u>=1)continue;
            Vec3 v=dir(a);
            double r=radius*band+scale*1.67*(1-exp(-4*u));
            double size=scale*(.44+.50*noise(s+4))*(.44+1.52*sqrt(u));
            Vec3 p=o.add(v.scale(r)).add(0,scale*(.10+u*(.51+1.52*noise(s+5))),0);
            double alpha=.51*fade*view(p)*ease(u*7)*ease((1-u)*1.6);
            int tone=mix(stone,0xcfbfac,.15+.32*noise(s+6));
            if(alpha<.012)continue;
            for(int j=0;j<(light?2:3)&&room(6);j++) {
                double k=size*(1-.23*j);
                Vec3 c=p.add(perp(v).scale((noise(s+7+j)-.5)*size)).add(0,k*(.16+j*.49),0);
                Vec3 x=g.right.scale(k),y=Y.scale(k*.53),u1=x.scale(.64);
                g.quad(c.subtract(x),c.add(x),c.add(x).add(y),c.subtract(x).add(y),tone,alpha*.82);
                g.quad(c.subtract(u1).add(y),c.add(u1).add(y),c.add(u1).add(y.scale(1.66)),c.subtract(u1).add(y.scale(1.66)),mix(tone,hot,.19),alpha*.69);
                g.quad(c.subtract(u1),c.add(u1),c.add(u1).subtract(y.scale(.57)),c.subtract(u1).subtract(y.scale(.57)),soot,alpha*.47);
            }
        }
    }

    private void rocks(int tier,int count) {
        for(int i=0;i<count && room(22);i++){
            int s=i*97+883*tier;
            double angle=(i+noise(s)*.93)*TAU/count;
            Vec3 v=dir(angle),across=perp(v);
            double f=tier==0?.41+.40*noise(s+2):.13+.73*noise(s+2);
            double time=t-arrive(f)-.080*noise(s+3);
            if(time<0)continue;
            double duration=tier==0?.93+.24*noise(s+4):.53+.47*noise(s+4);
            double u=time/duration;
            if(u>1.22)continue;
            double size=scale*(tier==0?.39:tier==1?.19:.072)*(.62+.73*noise(s+5));
            double peak=scale*(tier==0?.74:tier==1?2.2:3.48)*(.43+.91*noise(s+6));
            double lift= u<1 ? 4*u*(1-u)*peak : peak*.1*sin((u-1)*PI/.22);
            double travel=tier==0?.92:1.65+2.45*noise(s+7);
            double drift=travel*scale*(u<1?u*(1.43-.43*u):1+.36*(u-1));
            Vec3 foot=o.add(v.scale(f*radius+drift));
            Vec3 c=foot.add(0,lift+size*.36-size*.7*ease((u-1)/.20),0);
            double alpha=fade*view(c)*ease((1.22-u)/.23);
            if(alpha<.018)continue;
            double spin=(tier==0?.36:1)*(2.0+6.8*noise(s+8))*u;
            double roll=tier==0?-.93*sin(PI*min(u,1)):(noise(s+9)-.5)*13*u;
            Vec3 axis=v.scale(cos(spin)).add(across.scale(sin(spin)));
            Vec3 x=axis.scale(cos(roll)).add(Y.scale(sin(roll)));
            Vec3 y=Y.scale(cos(roll)).subtract(axis.scale(sin(roll)));
            Vec3 z=perp(axis);
            if(tier<2){
                Vec3 h=v.scale(size*1.41),k=across.scale(size);
                g.quad(foot.subtract(h).subtract(k),foot.add(h).subtract(k),foot.add(h).add(k),foot.subtract(h).add(k),0x110f1c,alpha*.51/(1+lift));
            }
            x=x.scale(size*(tier==0?1.32:1));
            y=y.scale(size*(tier==0?.47:.93));
            z=z.scale(size*(.72+.42*noise(s+10)));
            int color=mix(soot,stone,.48+.51*noise(s+11));
            face(c,x,y,z,color,alpha,s,tier,u);
            face(c,y,z,x,color,alpha,s+3,tier,u);
            face(c,z,x,y,color,alpha,s+5,tier,u);
        }
    }

    // Only emit camera-facing sides. Discrete directional shading and small palette
    // variations make the larger fragments read as chipped voxel stone at close range.
    private void face(Vec3 c,Vec3 normal,Vec3 a,Vec3 b,int color,double alpha,int s,int tier,double u){
        double side=g.eye.subtract(c).dot(normal);
        if(abs(side)<=normal.lengthSqr())return;
        if(side<0)normal=normal.scale(-1);
        Vec3 at=c.add(normal),unit=normal.normalize();
        double light=.47+.38*unit.y-.14*unit.x+.14*unit.z;
        int tile=mix(soot,mix(color,0xd6cdc2,.32),light);
        int fill=mix(tile,hue,.22*sat(1-u*1.6));
        g.quad(at.subtract(a).subtract(b),at.add(a).subtract(b),at.add(a).add(b),at.subtract(a).add(b),fill,alpha);
        if(tier>1)return;
        Vec3 edge=at.add(a),clip=a.scale(.19);
        g.quad(edge.subtract(b),edge.add(b),edge.add(b).subtract(clip),edge.subtract(b).subtract(clip),
                mix(tile,hot,.48),alpha*(.24+.67*sat(1-u*1.7)));
        if(tier==1)return;
        Vec3 start=at.add(a.scale(-.83+.39*noise(s))).add(b.scale(-.83+.69*noise(s+1)));
        Vec3 dx=a.scale(.32+.45*noise(s+2)),dy=b.scale(.27+.21*noise(s+3));
        g.quad(start,start.add(dx),start.add(dx).add(dy),start.add(dy),soot,alpha*.43);
    }

    private void sparks(){
        int count=light?18:85;
        for(int i=0;i<count && room(4);i++){
            int s=i*41+2702;
            double f=.13+.71*noise(s),u=(t-arrive(f))/(.28+.45*noise(s+1));
            if(u<0||u>=1)continue;
            Vec3 v=dir(i*2.39996);
            double h=(.50+2.06*noise(s+2))*scale;
            Vec3 p=o.add(v.scale(f*radius+u*scale*3.72)).add(0,4*h*u*(1-u),0);
            Vec3 tail=p.subtract(v.scale(.61*scale)).add(0,-.66*h*(1-2*u),0);
            double a=view(p)*(1-u)*fade;
            g.line(tail,p,.078*scale,hue,a*.52);
            g.line(tail.lerp(p,.46),p,.036*scale,hot,a);
        }
    }
}
