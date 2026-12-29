package mcc.live;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static mcc.live.BladeMesh.*;

/** Cosmetic sword record, rear formation, volleys and descending seal. No client hit tests. */
final class BladeConstellation {
    private static final int SKY=0x39dfff, ICE=0xe4ffff, GOLD=0xffb82c, LIGHT=0xffef9b;
    private static final double TILT=.36;
    private static final int[] SIZE={24,36,48}, OFFSET={0,24,60};
    private static final double[] SPIN={-.16,.147,-.12};
    private static final int[][] SLOTS={slots(24),slots(36),slots(48)};

    static int budget(int kinds) {
        if(kinds<3)return 0;
        if(kinds<=10)return 3+3*(kinds-3);
        if(kinds<=18)return 24+(int)round(4.5*(kinds-10));
        return kinds>=28?108:60+(int)round(4.8*(kinds-18));
    }

    // Three equidistant seeds; each successive trio bisects the widest remaining gaps.
    private static int[] slots(int size) {
        int[] out=new int[size];
        int sector=size/3;
        for(int j=0;j<sector;j++){
            int best=-1,slot=0;
            for(int i=0;i<sector;i++){
                int d=sector;
                for(int k=0;k<j;k++){
                    int delta=abs(i-out[k*3]);
                    d=min(d,min(delta,sector-delta));
                }
                if(d>best){best=d;slot=i;}
            }
            for(int q=0;q<3;q++)out[j*3+q]=slot+q*sector;
        }
        return out;
    }

    static void draw(BladeMesh g,BladeShow.Scene s,double t,Vec3 ownerPos,Vec3 facing) {
        if(s.p==3){judgement(g,s,t);return;}
        int n=budget(s.count);
        if(n==0||g.triangles>=44900)return;
        boolean idle=s.p==0;
        if(idle&&g.first)return;
        Vec3 o=idle?ownerPos:s.o,f=idle?facing:s.dir;
        Vec3 r=f.cross(Y),up=radial(Y,f,TILT);
        double a=ease((n-3)/21.), b=ease((n-24)/36.), c=ease((n-60)/48.);
        Vec3 center=o.subtract(f.scale(2.7)).add(0,2.16+.51*a+.71*b+.8*c,0);
        double fade=ease(t/.32)*ease((4.48-t)/.37);
        double launch=-1;
        // Pair actual cues by cast so a delayed packet cannot empty the formation early.
        if(idle){
            if(fade<=.003)return;
            for(BladeShow.Scene event:BladeShow.show)
                if(event.same(s)&&(event.p==1||event.p==2))launch=max(launch,event.birth-s.birth);
            Vec3 feet=o.add(0,.044,0);
            double spr=ease(t/.37);
            g.ring(feet,X,Z,1.15*spr,.03,SKY,.78*fade);
            g.ring(feet,X,Z,1.24*spr,.016,LIGHT,.73*fade);
            for(int l=0;l<30;l++){
                Vec3 line=radial(X,Z,TAU*l/30.+t*.41);
                g.glow(feet.add(line.scale(1.32*spr)),feet.add(line.scale((l%3==0?1.79:1.49)*spr)),.021,l%3==0?GOLD:SKY,fade);
                double h=(BladeArts.hash(l)+t*.73)%1.;
                Vec3 pos=feet.add(line.scale(.85+.25*sin(1.2*l))).add(0,2.1*h,0);
                g.line(pos,pos.add(0,.13,0),.017,ICE,sin(h*PI)*fade);
            }
            seal(g,center,r,up,(1.11+.55*a+.77*b+.9*c)*(.4+.6*ease(t/.53)),t,fade,n);
        } else {
            launch=round(s.birth-s.cast*.05);
            for(BladeShow.Scene event:BladeShow.show)
                if(event.same(s)&&event.p==0){launch=s.birth-event.birth;break;}
        }
        boolean far=o.distanceToSqr(g.eye)>900||g.triangles>31000;
        for(int j=0;j<3 && n>OFFSET[j];j++){
            int count=min(SIZE[j],n-OFFSET[j]);
            double radius=j==0?1.03+.46*a:j==1?1.94+.46*b:2.78+.54*c;
            double len=j==0?.97-.26*a:j==1?.79:.88;
            Vec3 anchor=center.add(f.scale(.3*(2-j)));
            for(int k=0;k<count && g.triangles<44900;k++){
                int i=SLOTS[j][k];
                // The server resolves all three bands nine ticks after this cue.
                double delay=j*.078+.007*(i%7);
                double age=idle?t-launch-delay:t-delay;
                double duration=.45-.72*delay;
                double strength=1;
                if(idle){
                    strength=fade*ease((t-.13*j-.08*k/SIZE[j])/.36);
                    if(launch>=0&&age>=0)strength*=launch>3.65?0:ease((age-.33)/.29);
                    if(strength<.01)continue;
                }else if(age<0||age>duration+.24)continue;
                double phi=i*TAU/SIZE[j];
                if(phi>=PI)phi-=TAU;
                double theta=PI*.5+phi*(1-.39*ease((18.-n)/15.))+j*.205
                        +.28*ease((16.-n)/13.)+((idle?t:launch+delay)-1.2)*SPIN[j]*ease((n-3.)/12.);
                Vec3 d=radial(r,up,theta),side=radial(r,up,theta+PI*.5);
                Vec3 p=anchor.add(d.scale(radius*(.62+.38*strength)));
                Vec3 dir=f.scale(.43).subtract(d).normalize();
                if(idle){
                    sword(g,p,dir,side,len*strength,strength,far);
                    if(!far&&strength<.93&&k%3==0)g.star(p,.17*(1-strength),ICE,strength);
                }else{
                    flight(g,s,age,duration,p,dir,side,theta,r,f,len,OFFSET[j]+k,far,ownerPos);
                }
            }
        }
    }

    private static void seal(BladeMesh g,Vec3 p,Vec3 r,Vec3 u,double size,double t,double a,int n){
        double fill=ease((n-3.)/21.);
        a*=.28+.72*fill;
        g.ring(p,r,u,size,.024,GOLD,a);
        g.ring(p,r,u,size*1.115,.016,SKY,a*.84);
        if(n<9||p.distanceToSqr(g.eye)>900)return;
        g.ring(p,r,u,size*.96,.011,LIGHT,a*.79);
        g.ring(p,r,u,size*.39,.016,LIGHT,a*.82);
        if(n>24)g.ring(p,r,u,size*.72,.021,SKY,a*.9);
        if(n>60)g.ring(p,r,u,size*.53,.017,GOLD,a*.93);
        for(int i=0;i<12;i++){
            double angle=i*TAU/12-.22*t;
            Vec3 d=radial(r,u,angle);
            Vec3 edge=p.add(d.scale(size));
            if(n>=18)g.line(edge,p.add(radial(r,u,angle+TAU*5/12).scale(size)),.012,SKY,a*.47);
            g.line(edge,p.add(d.scale(size*1.041)),.043,LIGHT,a);
            g.star(edge,.065+.034*sin(i+t*5),GOLD,a);
            Vec3 x=p.add(d.scale(size*.81));
            Vec3 z=p.add(radial(r,u,angle+.35).scale(size*.81));
            g.line(x,z,.024,i%2==0?SKY:GOLD,.9*a);
            g.line(x,p.add(d.scale(size*.76)),.023,LIGHT,a);
        }
    }

    private static void sword(BladeMesh g,Vec3 tip,Vec3 dir,Vec3 side,double len,double a,boolean far){
        a*=ease((tip.distanceTo(g.eye)-.45)/.86);
        if(a<.008)return;
        Vec3 axis=dir.scale(-len), h=tip.add(axis.scale(.75)), handle=tip.add(axis);
        Vec3 width=side.scale(len);
        Vec3 l=h.subtract(width.scale(.055)), r=h.add(width.scale(.055));
        Vec3 mid=h.add(side.cross(dir).scale(.022*len));
        g.line(tip,h,.19*len,SKY,.2*a);
        g.tri(tip,l,mid,ICE,a);g.tri(tip,mid,r,SKY,a);
        g.line(tip,h,.043*len,0xffffff,a);
        g.line(h,handle,.042*len,0x99520e,a);
        Vec3 left=h.subtract(width.scale(.185)),right=h.add(width.scale(.185));
        g.line(left,right,.071*len,GOLD,a);
        if(far)return;
        g.line(left,right,.034*len,LIGHT,a);
        g.line(handle.subtract(axis.scale(.054)),handle,.066*len,LIGHT,a);
        g.line(tip,l,.014*len,ICE,a);g.line(tip,r,.016*len,ICE,a);
    }

    private static Vec3 path(Vec3 p,Vec3 a,Vec3 b,Vec3 goal,double time,Vec3 o) {
        double u=pow(sat(time),1.22),v=1-u;
        Vec3 q=p.scale(v*v*v).add(a.scale(3*v*v*u)).add(b.scale(3*u*u*v)).add(goal.scale(u*u*u));
        double x=q.x-o.x,z=q.z-o.z;
        double lift=max(0,o.y+2.56-q.y)*ease((2.4-x*x-z*z)/1.55);
        return q.add(0,lift,0);
    }

    private static void flight(BladeMesh g,BladeShow.Scene s,double age,double duration,Vec3 p,Vec3 dir,Vec3 side,
                               double theta,Vec3 r,Vec3 f,double len,int id,boolean far,Vec3 ownerPos){
        boolean spread=s.p==2;
        Vec3 at=spread&&!s.points.isEmpty()?s.points.get(id%s.points.size()):s.at;
        if(spread&&s.points.isEmpty())at=at.add(r.scale(1.43*((id*3)%5-2)));
        Vec3 goal=at.add(r.scale(.31*cos(2.4*id))).add(0,.25*sin(2.4*id),0);
        double u=age/duration;
        double visible=g.first?.29+.71*ease((goal.distanceTo(g.eye)-1)/2.5):1;
        if(u>1){
            if(id%3==0||id<s.points.size()){
                double dt=age-duration,k=ease(1-dt/.24)*visible;
                g.star(goal,.28*k,LIGHT,k);
                g.line(goal,goal.add(r.scale(sin(id)*dt*4)).add(0,dt*7,0),.043,SKY,k);
            }
            return;
        }
        Vec3 a=p.add(f.scale(1.76)).add(r.scale(.98*cos(theta)+.35*sin(theta)))
                .add(0,max(.6,s.o.y+4.4-p.y),0);
        Vec3 b=s.o.lerp(goal,.52).add(r.scale(2.6*cos(theta))).add(0,3.81+.72*sin(theta),0);
        Vec3 head=path(p,a,b,goal,u,s.o);
        Vec3 travel=path(p,a,b,goal,u+.008,s.o).subtract(path(p,a,b,goal,u-.008,s.o)).normalize();
        Vec3 axis=dir.lerp(travel,ease(u/.14)).normalize();
        Vec3 tangent=side.subtract(axis.scale(axis.dot(side))).normalize();
        if(tangent.lengthSqr()<.01)tangent=axis.cross(abs(axis.y)<.8?Y:X).normalize();
        // Keep a moving caster clear too, without steering the server-locked trajectory.
        Vec3 delta=head.subtract(ownerPos);
        double alpha=ease((sqrt(delta.x*delta.x+delta.z*delta.z)+max(0,delta.y-1.95)-.45)/.54);
        Vec3 prev=head;
        int steps=far?2:5;
        for(int j=1;j<=steps;j++){
            double v=(double)j/steps;
            Vec3 next=path(p,a,b,goal,u-.29*v,s.o);
            double trail=alpha*visible*(1.11-v)*ease((prev.distanceTo(g.eye)-.67)/1.5);
            int rgb=id%5==0?LIGHT:SKY;
            g.line(next,prev,.094*(1.18-v),rgb,.88*trail);
            if(!far)g.line(next,prev,.22*(1.18-v),rgb,.17*trail);
            prev=next;
            if(u<=.29*v)break;
        }
        // With just three recorded swords, a spread may still select four or five foes.
        if(spread&&s.count==3&&id+3<s.points.size()&&u>.67){
            Vec3 split=path(p,a,b,goal,.67,s.o);
            Vec3 fork=split.lerp(s.points.get(id+3),(u-.67)/.33);
            g.glow(split,fork,.044,SKY,alpha*visible);
        }
        sword(g,head,axis,tangent,len,alpha*visible,far);
    }

    private static void judgement(BladeMesh g,BladeShow.Scene s,double t){
        double scale=ease(t/.21),fade=ease((1.78-t)/.61);
        if(scale*fade<.004)return;
        double a=scale*fade, age=t-.50;
        Vec3 o=s.at.add(0,.08,0);
        Vec3 tip=o.add(0,7.24*(1-pow(ease((t-.18)/.32),2.7))-1.2*ease(age/.2),0);
        Vec3 r=radial(s.dir.cross(Y),s.dir,.19*sin(t*4));
        Vec3 front=r.cross(Y);
        if(front.dot(g.eye.subtract(o))<0)front=front.scale(-1);
        double length=14.3*scale;
        seal(g,o.add(0,14.52,0),X,Z,5.83*scale,t*5,a,108);
        if(age<.36){
            double glow=a*ease((.36-age)/.4);
            g.ring(o,X,Z,5*scale,.074,GOLD,glow);
            g.glow(o,tip,.084,SKY,glow);
            for(int j=0;j<3;j++)
                g.ring(o.add(0,6.55,0),radial(X,Z,j*PI/3+t*.63),Y,(4.83+.36*j)*scale,.031,SKY,.77*glow);
            // Braided filaments travel with the tip, releasing as the seal breaks.
            for(int j=0;j<6;j++){
                double phase=j*TAU/6+t*4;
                Vec3 last=tip;
                for(int k=1;k<=14;k++){
                    double u=k/14.;
                    Vec3 next=tip.add(radial(X,Z,phase-3*u).scale(scale*(.28+4.19*u))).add(0,10.4*u*scale,0);
                    g.line(last,next,.042,j%2==0?SKY:LIGHT,glow*(1-.6*u));
                    last=next;
                }
            }
            for(int j=0;j<24;j++){
                double u=1-(t*1.8+j*.713)%1;
                Vec3 drop=o.add(radial(X,Z,j*2.4).scale(scale*(3.4+1.34*sin(j)))).add(0,14*u*u,0);
                g.line(drop,drop.add(0,.32+1.42*u,0),.037,LIGHT,glow*(1-u*u));
            }
        }
        if(g.first)a*=.18+.82*ease((o.distanceTo(g.eye)-1.4)/3);
        Vec3 guard=tip.add(0,.75*length,0),pommel=tip.add(0,length,0);
        Vec3 spine=guard.add(front.scale(.28*scale));
        Vec3 shoulder=tip.add(0,length*.13,0),root=shoulder.add(front.scale(.21*scale));
        g.glow(tip,guard,.98*scale,GOLD,.75*a);
        g.line(guard,pommel,.42*scale,0x462844,a);
        for(int i=1;i<=7;i++){
            Vec3 pos=guard.lerp(pommel,i/8.);
            g.line(pos.add(0,-.066*scale,0),pos.add(0,.066*scale,0),.44*scale,GOLD,a);
        }
        for(int sign=-1;sign<=1;sign+=2){
            Vec3 d=r.scale(sign*scale);
            Vec3 edge=guard.add(d.scale(.69)),near=shoulder.add(d.scale(.43));
            g.tri(tip,near,root,sign>0?GOLD:LIGHT,a);
            g.quad(near,edge,spine,root,sign>0?0xffab21:0xffedad,a);
            g.quad(near,edge,edge.lerp(spine,.21),near.lerp(root,.21),sign>0?LIGHT:0xffca4c,a);
            g.glow(near,edge,.091*scale,LIGHT,a);
            g.glow(tip,near,.09*scale,LIGHT,a);
            g.line(root.lerp(near,.45),spine.lerp(edge,.43),.044*scale,0xbc6116,a);
            Vec3 wing=guard.add(d.scale(2.03)),end=wing.add(d.scale(.13)).add(0,-1.28*scale,0);
            Vec3 fin=wing.subtract(d.scale(.64)).add(0,-.55*scale,0);
            g.tri(guard,wing,fin,0xd27413,a);g.tri(wing,fin,end,0xffe183,a);
            g.line(guard,fin,.094*scale,SKY,a);g.line(fin,end,.094*scale,SKY,a);
            g.line(guard,wing,.56*scale,0xff950d,a);
            g.glow(guard,wing,.158*scale,LIGHT,a);
            g.line(wing,end,.3*scale,GOLD,a);
            g.glow(wing,end,.094*scale,LIGHT,a);
        }
        g.glow(root,spine,.227*scale,SKY,a);
        for(int i=0;i<7;i++){
            Vec3 pos=root.lerp(spine,.17+i*.11);
            Vec3 side=r.scale(.108*scale),up=Y.scale(.21*scale);
            g.quad(pos.add(side),pos.add(up),pos.subtract(side),pos.subtract(up),LIGHT,a);
        }
        Vec3 v=Y.scale(.79*scale),h=r.scale(.76*scale);
        g.quad(spine.add(v),spine.add(h),spine.subtract(v),spine.subtract(h),0x864114,a);
        g.tri(spine.add(v.scale(.77)),spine.add(h.scale(.77)),spine.subtract(v.scale(.77)),0x0999cb,a);
        g.tri(spine.add(v.scale(.77)),spine.subtract(h.scale(.77)),spine.subtract(v.scale(.77)),SKY,a);
        g.star(spine,1.21*scale,ICE,a);g.star(pommel,.84*scale,GOLD,a);
        if(age<.36)g.star(o,3.8*exp(-abs(age)*8),LIGHT,a);
    }
}
