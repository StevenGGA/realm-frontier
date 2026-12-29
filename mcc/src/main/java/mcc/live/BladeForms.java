package mcc.live;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Moving world-space armour and attack silhouettes. The server owns all hit tests. */
final class BladeForms {
    private static final Vec3 U = new Vec3(0,1,0);
    private static final double TAU = 2 * PI;
    private static final int INK=0x241641, IRIS=0x774dc6, LILAC=0xcc9aff,
        GOLD=0xffb134, IVORY=0xfff6b2, STEEL=0x182946, BRONZE=0xc2662b,
        BRASS=0xffbc57, ICE=0x9fffff, CYAN=0x18caff;
    private final BladeMesh g;
    private final double t;
    private final Vec3 o, at, f, r;

    static void draw(BladeMesh g,int n,int phase,double t,Vec3 o,Vec3 at,Vec3 dir) {
        if (t < 0 || t >= (phase==0 ? 8 : .90)) return;
        BladeForms v = new BladeForms(g,t,o,at,dir);
        if (n==2) {
            if (phase==0) v.avatar();
            if (phase==1) v.sweep();
            if (phase==2 || phase==3) v.quake(phase==3);
        }
        if (n==5) {
            if (phase==0) v.machine();
            if (phase==1 || phase==2) v.fire(phase==2);
            if (phase==3) v.eject();
        }
    }

    private BladeForms(BladeMesh mesh,double seconds,Vec3 origin,Vec3 target,Vec3 facing) {
        g=mesh; t=seconds; o=origin; at=target;
        f=facing.horizontalDistanceSqr()<1e-6 ? new Vec3(0,0,1) : new Vec3(facing.x,0,facing.z).normalize();
        r=f.cross(U);
    }

    private static double sat(double v) { return max(0,min(1,v)); }
    private static double ease(double v) { v=sat(v); return v*v*(3-2*v); }
    private static double out(double v) { v=1-sat(v); return 1-v*v*v; }
    private static Vec3 p(Vec3 a,Vec3 x,double i,Vec3 y,double j) {
        return a.add(x.x*i+y.x*j,x.y*i+y.y*j,x.z*i+y.z*j);
    }
    private static Vec3 spoke(Vec3 x,Vec3 y,double angle) {
        return x.scale(cos(angle)).add(y.scale(sin(angle)));
    }
    private void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,double alpha) {
        g.tri(a,b,c,color,alpha); g.tri(a,c,d,color,alpha);
    }
    private void band(Vec3 a,Vec3 b,Vec3 w,int color,double alpha) {
        quad(a.add(w),b.add(w),b.subtract(w),a.subtract(w),color,alpha);
    }
    private void loop(Vec3 c,Vec3 x,Vec3 y,double radius,double width,int color,double alpha,int count) {
        Vec3 old=c.add(x.scale(radius));
        for(int i=1;i<=count;i++) {
            Vec3 next=c.add(spoke(x,y,i*TAU/count).scale(radius));
            g.line(old,next,width,color,alpha); old=next;
        }
    }
    // Orthogonal half-axes; shade each bevel independently of the world's time of day.
    private void box(Vec3 c,Vec3 x,Vec3 y,Vec3 z,int top,int side,int cap,double a) {
        Vec3 A=c.add(x).add(y),B=c.subtract(x).add(y),C=c.subtract(x).subtract(y),D=c.add(x).subtract(y);
        Vec3 a1=A.add(z),b1=B.add(z),c1=C.add(z),d1=D.add(z);
        Vec3 a2=A.subtract(z),b2=B.subtract(z),c2=C.subtract(z),d2=D.subtract(z);
        quad(a1,b1,c1,d1,cap,a); quad(a2,b2,c2,d2,cap,a);
        quad(a1,b1,b2,a2,top,a); quad(c1,d1,d2,c2,side,a);
        quad(b1,c1,c2,b2,side,a); quad(a1,d1,d2,a2,side,a);
    }
    private void spindle(Vec3 c,Vec3 x,Vec3 y,Vec3 axis,double radius,double end,int side,int lit,double alpha) {
        Vec3 b=c.add(axis),a=c.subtract(axis);
        for(int j=0;j<8;j++) {
            Vec3 v=spoke(x,y,TAU*(j+.5)/8),w=spoke(x,y,TAU*(j+1.5)/8);
            Vec3 v0=a.add(v.scale(radius)),w0=a.add(w.scale(radius));
            Vec3 v1=b.add(v.scale(end)),w1=b.add(w.scale(end));
            quad(v0,w0,w1,v1,j<3 ? lit:side,alpha);
            g.tri(b,v1,w1,side,alpha); g.tri(a,v0,w0,side,alpha);
        }
    }

    // 02 — an armoured, crowned spectre with an eight-spoked solar wheel.
    private void avatar() {
        double unfold=out(t/.44),a=unfold*ease((8-t)/.30),breath=.07*sin(t*3);
        if (g.first) {
            for (int s=-1;s<=1;s+=2) {
                Vec3 side=r.scale(s);
                Vec3 wrist=p(g.eye,f,1.34,side,1.74-.51*unfold).add(0,-.61+breath,0);
                fist(wrist,side,U,f,.63,a*.91);
            }
            return;
        }
        Vec3 head=o.add(0,3.35+1.79*unfold+breath,0).add(f.scale(-.28));
        Vec3 sun=head.add(f.scale(-.66)).add(0,-.12,0);
        double rad=1.85*unfold;
        loop(sun,r,U,rad+.49,.071,GOLD,.82*a,64);
        for(int j=0;j<36;j++){
            Vec3 v=spoke(r,U,j*TAU/36-t*.27);
            Vec3 h=sun.add(v.scale(rad+.43));
            g.glow(h,h.add(v.scale(j%3==0?.63:.23)),.064,j%3==0?IVORY:GOLD,a);
        }
        loop(sun,r,U,rad+.13,.026,GOLD,.76*a,48);
        loop(sun,r,U,rad,.054,IVORY,.90*a,48);
        loop(sun,r,U,rad-.10,.021,LILAC,.80*a,48);
        for (int i=0;i<16;i++) {
            double b=i*TAU/16+t*.23;
            Vec3 v=spoke(r,U,b),cross=spoke(r,U,b+PI*.5);
            Vec3 left=p(sun,v,rad,cross,.103),right=p(sun,v,rad,cross,-.103);
            Vec3 tip=sun.add(v.scale(rad+((i&1)==0?.48:.24)));
            g.tri(tip,left,right,GOLD,.80*a);
            g.tri(tip,left,sun.add(v.scale(rad)),IVORY,.93*a);
            g.line(sun.add(v.scale(rad-.20)),sun.add(v.scale(rad-.37)),.044,GOLD,.86*a);
        }
        Vec3 heart=head.add(0,-1.22,0);
        spindle(heart,r,f,U.scale(.71),.59,1.06,INK,IRIS,.52*a);
        spindle(head,r,f,U.scale(.53),.43,.76,INK,IRIS,.75*a);
        for (int s=-1;s<=1;s+=2) {
            Vec3 side=r.scale(s),drape=head.add(side.scale(1.58)).add(0,-.81,0);
            Vec3 brow=head.add(side.scale(.47)).add(0,.17,0);
            Vec3 crown=head.add(side.scale(1.08)).add(0,1.30,0);
            // Crown, eyes, and pauldrons are cut on both sides for rear/front cameras.
            for (int face=-1;face<=1;face+=2) {
                Vec3 z=f.scale(face*.49), tip=brow.add(z);
                g.tri(tip,head.add(z),crown.add(z),GOLD,.84*a);
                g.line(tip,crown.add(z),.055,IVORY,a);
                g.glow(head.add(z).add(side.scale(.085)).add(0,-.08,0),tip.add(0,-.105,0),.065,IVORY,a);
                for(int j=0;j<3;j++) {
                    Vec3 peak=drape.add(z).add(side.scale(.74-j*.09)).add(0,.43-j*.22,0);
                    Vec3 low=heart.add(z).add(side.scale(.13+j*.13)).add(0,-j*.27,0);
                    g.tri(peak,low,peak.add(0,-.44,0),j==1?IRIS:INK,.72*a);
                    g.line(peak,low,.039,GOLD,.97*a);
                }
            }
            Vec3 elbow=p(drape,side,1.62,f,.10).add(0,-1.24,0);
            Vec3 hand=p(elbow,side,-.16,f,1.80).add(0,.39+.19*sin(2.8*t+s),0);
            band(drape,elbow,side.scale(.34),IRIS,.66*a);
            band(elbow,hand,U.scale(.31),INK,.67*a);
            g.line(elbow.add(0,.32,0),hand.add(0,.32,0),.05,GOLD,a);
            fist(hand,side,U,f,1.58,a);
            // Four outer arms fan out like a temple guardian. Keep the central
            // sightline below the ribs empty so the player remains visible.
            for(int rank=0;rank<2;rank++) {
                double k=rank==0?1:-1;
                Vec3 elbow2=p(drape,side,1.54+unfold*.64,f,-.80)
                        .add(0,k*(.44+unfold*.59),0);
                Vec3 palm=p(elbow2,side,1.03*unfold,f,.64)
                        .add(0,k*1.13*unfold+.26*sin(t*3+s+rank),0);
                band(drape,elbow2,U.scale(.28),IRIS,.87*a);
                band(elbow2,palm,side.scale(.35),INK,.89*a);
                for(int rib=-1;rib<=1;rib+=2) {
                    Vec3 h=U.scale(rib*.25);
                    g.glow(drape.add(h),elbow2.add(h),.052,GOLD,.76*a);
                    g.glow(elbow2.add(h),palm.add(h),.055,GOLD,.79*a);
                }
                fist(palm,side,U,f,1.19,a);
                loop(palm,r,U,.86,.058,GOLD,a,16);
                g.star(palm,.41,IVORY,a);
                for(int j=0;j<6;j++) {
                    Vec3 v=spoke(side,U,t*.64+j*TAU/6);
                    Vec3 gem=palm.add(v.scale(1.01));
                    g.glow(gem,gem.add(v.scale(.31)),.075,IVORY,a);
                }
            }
            for(int j=0;j<7;j++) {
                Vec3 pin=heart.add(side.scale(.36+j*.20));
                Vec3 apex=p(sun,side,2.2+1.8*sin(j*.42),U,2.34-j*.42);
                g.tri(pin,apex,apex.add(0,-.17,0),GOLD,.76*a);
                g.glow(pin,apex,.052,IVORY,.74*a);
            }
            // Tapering ribbons anchor the giant to the caster instead of drawing legs through them.
            Vec3 last=drape;
            for (int j=1;j<=13;j++) {
                double k=j/13.,angle=k*4.8+t*1.7;
                Vec3 mid=p(drape,side,sin(angle)*k*.72,f,cos(angle)*k-.32).add(0,-3*k,0);
                band(last,mid,side.scale(.28*(1-k)),IRIS,.57*(1-k)*a);
                g.line(last,mid,.048*(1-k),GOLD,(1-k)*a); last=mid;
            }
        }
        g.glow(head.add(0,.10,0),head.add(0,1.22,0),.13,IVORY,a);
    }

    private void fist(Vec3 c,Vec3 x,Vec3 y,Vec3 z,double size,double a) {
        Vec3 h=x.scale(size),v=y.scale(size),w=z.scale(size);
        spindle(c.subtract(w.scale(.32)),h,v,w.scale(.25),.58,.47,INK,IRIS,.80*a);
        loop(c.subtract(w.scale(.55)),x,y,size*.55,.061*size,GOLD,a,8);
        loop(c.subtract(w.scale(.08)),x,y,size*.46,.044*size,IVORY,a,8);
        for(int i=0;i<4;i++) {
            Vec3 knuckle=c.add(h.scale((i-1.5)*.216)).add(w.scale(.19)).add(v.scale(.09-.04*abs(i-1)));
            box(knuckle,h.scale(.098),v.scale(.251),w.scale(.24),GOLD,INK,IRIS,.91*a);
            g.line(p(knuckle,v,.17,w,.25),p(knuckle,v,.17,w,.25).add(h.scale(.16)),.05*size,IVORY,a);
        }
        box(c.add(v.scale(-.23)).add(w.scale(.21)).add(h.scale(-.12)),
            h.scale(.25),v.scale(.108),w.scale(.17),GOLD,IRIS,INK,.87*a);
    }

    private void sweep() {
        double k=ease(t/.39),a=1-ease((t-.28)/.57);
        if(a<=0)return;
        // The impact travels from the caster to the full nine-block cone.
        for(int tier=0;tier<3;tier++) {
            double travel=out((t-.063*tier)/.59);
            if(travel<.002)continue;
            Vec3 last=null,trail=null;
            for(int i=0;i<=56;i++){
                double ang=i*2.25/56-1.125;
                Vec3 v=spoke(f,r,ang);
                double h=.19+.22*tier+(.27+.15*tier)*sin(ang*4+t*8);
                Vec3 front=o.add(v.scale(1.3+7.72*travel)).add(0,max(.15,h),0);
                Vec3 back=front.subtract(v.scale(1.6-.32*tier)).add(0,1.1*sin(i*PI/56),0);
                if(last!=null){
                    g.glow(last,front,.22-tier*.042,tier==0?IVORY:GOLD,a);
                    g.quad(last,front,back,trail,tier==1?GOLD:IRIS,.35*a);
                    if(i%4==0)g.glow(front,back.add(0,1.9*sin(i*12.4),0),.076,GOLD,a);
                }
                last=front;trail=back;
            }
        }
        Vec3 base=o.add(0,1.36,0);
        Vec3 prev=null;
        for (int i=0;i<=38;i++) {
            double u=i/38.,th=(k-(1-u)*.68)*2.14-1.07;
            if (th< -1.07)continue;
            Vec3 radial=spoke(f,r,th);
            Vec3 tip=base.add(radial.scale(7.3+.65*k)).add(0,.47*sin(2*th),0);
            if (prev!=null) {
                Vec3 tail=tip.subtract(radial.scale(2.25*u));
                g.tri(prev,tip,tail,IRIS,a*.73*u);
                g.tri(prev,prev.add(0,.66*u,0),tip,GOLD,.5*a*u);
                g.glow(prev,tip,.22*u,IVORY,a*u);
                g.line(prev.add(0,-.30,0),tip.add(0,-.30,0),.061,GOLD,a*u);
            }
            prev=tip;
        }
        Vec3 ray=spoke(f,r,k*2.14-1.07);
        if(prev!=null) fist(prev.subtract(ray.scale(.77)),ray.cross(U),U,ray,3.04,a);
    }

    private void quake(boolean finish) {
        Vec3 c=finish?at.add(0,.19,0):o.add(0,.20,0);
        double drop=finish?.26:.02,d=t-drop;
        if(finish && d<.42) {
            Vec3 hand=c.add(0,2.34+12*(1-pow(sat(t/drop),2.6))+max(0,d)*2,0);
            double a=1-ease(d/.42);
            fist(hand,r,f,U.reverse(),5.54,a);
            for(int j=0;j<4;j++) {
                Vec3 center=hand.add(0,2.32+j*1.08,0);
                g.ring(center,r,f,3.12+.28*j,.135,GOLD,a);
                for(int i=0;i<16;i++){
                    double b=i*TAU/16+j*.13+t*2;
                    Vec3 v=spoke(r,f,b);
                    Vec3 origin=center.add(v.scale(3.12+.28*j));
                    g.glow(origin,origin.add(v.scale(.43)).add(0,.56,0),.11,IVORY,a);
                }
            }
            for(int i=0;i<4;i++) {
                Vec3 j=hand.add(r.scale((i-1.5)*1.20)).add(0,-1.15,0);
                g.glow(j.add(f.scale(-1.2)),j.add(f.scale(1.9)),.45,GOLD,a);
            }
            for(int i=0;i<12;i++) {
                Vec3 v=spoke(f,r,i*TAU/12),p=hand.add(v.scale(2.97));
                g.glow(p,p.add(0,3.2+i%4,0),.18,i%2==0?GOLD:IVORY,.67*a);
            }
        }
        if(d<0)return;
        double k=out(d/.63),a=1-ease(d/.67),height=finish?5.7:3.66;
        for(int j=0;j<3;j++) {
            double w=out((d-.036*j)/.54);
            if(w<.01)continue;
            Vec3 mid=c.add(0,.14+.32*j+.81*sin(w*PI),0);
            g.ring(mid,r,f,w*(6.7-.64*j),.18-.027*j,j==1?IVORY:GOLD,a);
            for(int i=0;i<28;i++) {
                Vec3 v=spoke(f,r,i*TAU/28+j*.175);
                Vec3 b=mid.add(v.scale(w*5.7));
                Vec3 e=b.add(v.scale(2.80*sin(w*PI))).add(0,(1.80+.83*cos(i*3.7))*sin(w*PI),0);
                g.glow(b,e,.118,j==2?LILAC:IVORY,a);
            }
        }
        if(finish)g.star(c.add(0,.81,0),5.55*sin(k*PI),IVORY,a);
        loop(c,r,f,6*k,.13,GOLD,a,48);
        loop(c.add(0,.18,0),r,f,5.63*k,.08,IVORY,a,48);
        for(int i=0;i<28;i++) {
            double angle=i*TAU/28;
            Vec3 v=spoke(r,f,angle),x=spoke(r,f,angle+PI/2);
            Vec3 lower=c.add(v.scale(5.74*k));
            Vec3 tip=lower.add(v.scale(.6*k)).add(0,(1+.39*sin(i*23.))*height*sin(PI*k),0);
            g.tri(tip,lower.add(x.scale(.43)),lower.subtract(x.scale(.43)),i%2==0?IRIS:GOLD,.84*a);
            g.line(lower,tip,.066,IVORY,a);
            if(i%2==0) {
                Vec3 middle=p(c,v,3.27*k,x,.40);
                g.line(c,middle,.065,GOLD,a);g.line(middle,lower,.10,IVORY,a);
            }
        }
    }

    // 05 — two braced induction cannons. In first person the breeches sit below
    // the camera and the open bores clear the reticle. From outside the coils,
    // gimbals and separate compressor vanes are visible from either side.
    private Vec3 mount(int side,double deploy,double bob) {
        return g.first ? p(o,r,side*(1.47-.33*deploy),f,.80).add(0,1.03+bob,0)
                : p(o,r,side*(.67+2.20*deploy),f,-.18).add(0,1.13+deploy*1.59+bob,0);
    }
    // Recover the recent recoil cue for this cast, not another nearby gunner.
    private double recoil() {
        double now=BladeShow.clock(),best=Double.MAX_VALUE;
        BladeShow.Scene owner=null;
        for(var c:BladeShow.show)if(c.n==5&&c.p==0&&abs(now-c.birth-t)<.002) {
            double d=c.o.distanceToSqr(o);
            if(d<best){best=d;owner=c;}
        }
        if(owner==null)return 0;
        double peak=0;
        for(var c:BladeShow.show)if(c.same(owner)&&(c.p==1||c.p==2)){
            double dt=now-c.birth;
            double weight=out(dt/.055)*(1-ease((dt-.065)/.23));
            peak=max(peak,weight*(c.p==2?1:.58));
        }
        return peak;
    }

    private void rack(Vec3 pivot,Vec3 axis,Vec3 side,double k,double kick) {
        Vec3 hinge=pivot.add(side.scale(.42));
        for(int j=0;j<3;j++) {
            double angle=1.16-j*.51+.08*sin(t*3+.76*j);
            Vec3 v=spoke(side,U,angle),w=spoke(side,U,angle+PI/2);
            Vec3 arm=hinge.add(v.scale(k*(2.17-j*.25)));
            Vec3 center=arm.add(axis.scale(.58-j*.47-kick*.72)).add(0,kick*.31,0);
            g.line(hinge,arm,.31,STEEL,k);
            g.glow(hinge,arm,.071,BRASS,k);
            box(center,w.scale(.26),v.scale(.32),axis.scale(.80),BRONZE,STEEL,BRASS,k);
            Vec3 fin=p(center,v,.29,axis,-.31),tip=p(fin,v,.82*k,axis,-1.59*k);
            g.tri(fin,tip,fin.add(axis.scale(.92)),BRONZE,k);
            g.glow(tip,fin.add(axis.scale(.92)),.066,BRASS,k);
            for(int nozzle=-1;nozzle<=1;nozzle+=2) {
                Vec3 exhaust=p(center,v,.15*nozzle,axis,-.85);
                Vec3 muzzle=p(center,v,.15*nozzle,axis,.85);
                loop(exhaust,v,w,.135,.035,STEEL,k,8);
                loop(muzzle,v,w,.13,.031,ICE,k,8);
                Vec3 plume=exhaust.subtract(axis.scale(.47+kick*.78+.13*sin(t*19+j)));
                g.glow(exhaust,plume,.143,CYAN,k);
                g.star(exhaust,.21,ICE,k);
                if(kick>.01)g.star(muzzle,.83,BRASS,kick);
            }
        }
    }

    private void machine() {
        double k=out(t/.48)*ease((8-t)/.24),pulse=.84+.16*cos(11*t),kick=recoil();
        if(k<.005)return;
        if(!g.first) {
            Vec3 core=o.add(0,1.43,0).subtract(f.scale(.48));
            box(core,r.scale(.52),U.scale(.51),f.scale(.19),BRASS,BRONZE,STEEL,.91*k);
            for(int i=0;i<10;i++) {
                double a=i*TAU/10+t;
                Vec3 v=spoke(r,U,a),x=spoke(r,U,a+PI/2);
                Vec3 c=core.add(v.scale(.354)).subtract(f.scale(.22));
                box(c,v.scale(.100),x.scale(.061),f.scale(.076),BRASS,BRONZE,BRASS,k);
            }
            g.star(core.subtract(f.scale(.25)),.34,CYAN,k*pulse);
        }
        for(int side=-1;side<=1;side+=2) {
            Vec3 pivot=mount(side,k,.06*sin(t*4+side)).subtract(f.scale(kick*(g.first?.21:.68)));
            Vec3 beam=f.subtract(r.scale(side*(g.first?.14:.196))).add(0,(g.first?.05:.18)*kick,0).normalize(),x=beam.cross(U).scale(side);
            double s=g.first?.62:1.57;
            Vec3 longAxis=beam.scale(s),wide=x.scale(s),up=U.scale(s);
            Vec3 back=pivot.subtract(longAxis.scale(.68));
            Vec3 muzzle=pivot.add(longAxis.scale(1.21));
            if(!g.first) {
                rack(pivot,beam,x,k,kick);
                Vec3 hinge=p(o,f,-.48,r,.35*side).add(0,1.26,0);
                // Articulated undercarriage and an outboard exhaust turbine.
                Vec3 elbow=p(o,f,-1.32,r,side*1.62).add(0,1.14,0);
                Vec3 hub=back.subtract(beam.scale(.61));
                g.line(hinge,elbow,.32,BRONZE,k);g.line(elbow,hub,.27,STEEL,k);
                g.glow(elbow,hub,.094,CYAN,k);
                for(int j=0;j<12;j++) {
                    double bearing=j*TAU/12+t*2.2*side+kick*.64;
                    Vec3 v=spoke(x,U,bearing),w=spoke(x,U,bearing+PI/2);
                    Vec3 rotor=hub.add(v.scale(.53));
                    box(rotor,v.scale(.18),w.scale(.059),beam.scale(.093),BRASS,BRONZE,BRASS,k);
                }
                loop(hub,x,U,.78,.076,BRASS,k,32);
                loop(hub,x,U,.43,.10,CYAN,k,32);
                g.star(hub,.69,ICE,k*pulse);
                for(int i=-1;i<=1;i+=2) {
                    Vec3 a=hinge.add(0,.12*i,0),b=back.add(0,.12*i,0);
                    g.line(a,b,.19,STEEL,k); g.line(a,b,.091,BRASS,k);
                }
                g.glow(back,back.subtract(f.scale(.79+.17*sin(15*t))),.17,CYAN,k);
            }
            spindle(back,wide,up,longAxis.scale(.34),.27,.40,STEEL,BRONZE,.96*k);
            spindle(pivot,wide,up,longAxis.scale(.42),.39,.32,STEEL,BRASS,.97*k);
            spindle(pivot.add(longAxis.scale(.75)),wide,up,longAxis.scale(.40),.23,.20,STEEL,BRONZE,k);
            for(int j=0;j<4;j++) {
                double angle=j*PI/2+t*side*2.4+side*kick*2.64;
                Vec3 spoke=spoke(wide,up,angle),tangent=spoke(wide,up,angle+PI/2);
                Vec3 c=p(pivot,spoke,.305,longAxis,.72);
                box(c,tangent.scale(.085),spoke.scale(.056),longAxis.scale(.38),BRASS,STEEL,BRONZE,.94*k);
                Vec3 rail=c.add(spoke.scale(.056));
                g.glow(rail.subtract(longAxis.scale(.36)),rail.add(longAxis.scale(.37)),.028*s,CYAN,k*pulse);
            }
            for(int i=0;i<3;i++) {
                Vec3 collar=pivot.add(longAxis.scale(.40+.335*i));
                loop(collar,wide,up,.36,.038*s,BRASS,k,12);
                loop(collar.add(longAxis.scale(.04)),wide,up,.34,.020*s,ICE,pulse*k,12);
            }
            spindle(muzzle,wide,up,longAxis.scale(.11),.31,.29,STEEL,BRASS,k);
            Vec3 aperture=muzzle.add(longAxis.scale(.12));
            loop(aperture,wide,up,.21,.04*s,CYAN,k,12);
            g.star(aperture,.15*s,CYAN,pulse*k);
            // Split armour shields, slit lights and intake louvers on the outer edge.
            for(int j=-1;j<=1;j+=2) {
                Vec3 plate=p(pivot,wide,.37,up,.22*j);
                box(plate,wide.scale(.10),up.scale(.128),longAxis.scale(.50),BRASS,STEEL,BRONZE,.97*k);
                Vec3 vent=plate.add(wide.scale(.112));
                for(int i=0;i<5;i++) {
                    Vec3 l=vent.add(longAxis.scale(i*.156-.31));
                    g.line(l.add(up.scale(.09)),l.subtract(up.scale(.09)).add(longAxis.scale(.081)),.046*s,ICE,k);
                }
                Vec3 fin=p(back,wide,.30,up,j*.23);
                Vec3 tip=p(fin,longAxis,-.72*k,up,j*.36*k);
                g.tri(fin,tip,fin.add(longAxis.scale(.72)),BRONZE,k);
                g.line(tip,fin.add(longAxis.scale(.72)),.048*s,BRASS,k);
            }
        }
    }
    private void rockets(Vec3 source,int side,boolean heavy) {
        int count=heavy?7:4;
        for(int j=0;j<count;j++) {
            double delay=j*.024+(side>0?.026:0);
            double age=t-delay;
            if(age<=0)continue;
            double travel=heavy?.391:.267,progress=age/travel;
            if(progress>1.46)continue;
            double k=min(1,progress),alpha=1-ease((progress-1)/.46);
            // Ballistic fan followed by a converging terminal dive.
            Vec3 begin=g.first?source:source.add(r.scale(side*(.9+j*.19))).add(0,.42+j*.22,0);
            Vec3 end=p(at,r,side*(.27+.33*(j%4)),f,.57*(j%3-1));
            Vec3 bank=r.scale(side*(1.60+.54*j)).add(0,(heavy?2.5:1.7)+1.05*(j%4),0);
            Vec3 tail=begin;
            int hue=(j%2==0?BRASS:ICE);
            for(int i=0;i<=20;i++) {
                double portion=max(0,k-(20-i)/20.*.85);
                Vec3 spot=begin.lerp(end,portion).add(bank.scale(sin(portion*PI)));
                if(i>0&&portion>0) {
                    g.glow(tail,spot,.044+.081*i/20.,hue,alpha*i/20.);
                    if(i==20)g.star(spot,.52,hue,alpha);
                }
                tail=spot;
            }
            if(progress>=1){
                double d=out((progress-1)/.46);
                g.star(end,1.3*d,IVORY,alpha);
                for(int i=0;i<6;i++) {
                    Vec3 v=spoke(r,f,i*TAU/6+j).add(0,1.1+cos(i*2.6),0);
                    g.line(end,end.add(v.scale(1.6*d)),.071,hue,alpha);
                }
            }
        }
    }

    private void fire(boolean heavy) {
        double span=heavy?.86:.53,fade=1-ease(t/span);
        if(fade<.003)return;
        int hue=heavy?CYAN:BRASS;
        for(int side=-1;side<=1;side+=2) {
            Vec3 bore=f.subtract(r.scale(side*(g.first?.14:.196))).normalize();
            Vec3 source=mount(side,1,0).add(bore.scale(g.first?.825:2.09));
            rockets(source,side,heavy);
            Vec3 axis=at.subtract(source);
            if(axis.lengthSqr()<.01)continue;
            Vec3 v=axis.normalize(),x=v.cross(U).normalize();
            if(x.lengthSqr()<.01)x=r;
            Vec3 y=x.cross(v);
            g.star(source,heavy?1.19:.69,hue,fade);
            if(heavy) {
                g.glow(source,at,g.first?.18:.48,CYAN,fade);
                Vec3 last=source;
                for(int i=1;i<=29;i++) {
                    double k=i/29.,a=TAU*3*k-21*t;
                    Vec3 wire=source.lerp(at,k).add(spoke(x,y,a).scale(.81*side*sin(k*PI)));
                    g.glow(last,wire,.092,ICE,fade); last=wire;
                }
                for(int j=0;j<3;j++) {
                    double k=sat(t*3.8-.126*j);
                    loop(source.lerp(at,k),x,y,.69,.044,ICE,fade*(1-k),14);
                }
            } else {
                g.line(source,at,.065,BRONZE,fade);
                for(int j=0;j<3;j++) {
                    double k=sat(t*7-.24*j-(side>0?.11:0));
                    g.glow(source.lerp(at,max(0,k-.28)),source.lerp(at,k),.09,BRASS,fade);
                }
            }
        }
        if(t>.062) {
            double k=out((t-.062)/(span-.07)),size=heavy?3.60:.86;
            g.star(at,size*.69,hue,fade);
            if(heavy) {
                g.ring(at,r,f,size*k,.146,CYAN,fade);
                double blast=out((t-.36)/.48),strength=sin(blast*PI);
                for(int i=0;i<24;i++){
                    Vec3 v=spoke(r,f,i*TAU/24);
                    Vec3 base=at.add(v.scale(3.72*blast)).add(0,-.70,0);
                    Vec3 crown=base.add(v.scale(1.34*strength)).add(0,(3.4+1.9*cos(i*2.12))*strength,0);
                    g.glow(base,crown,.128,i%2==0?BRASS:ICE,strength);
                }
                g.star(at,5.13*strength,ICE,strength);
            }
            for(int i=0;i<16;i++) {
                Vec3 ray=spoke(r,f,TAU*i/16).add(0,.18+sin(i*19),0).normalize();
                Vec3 tail=at.add(ray.scale(.31*size*k));
                g.glow(tail,at.add(ray.scale(size*k)),heavy?.066:.032,i%2==0?hue:IVORY,fade);
            }
        }
    }

    private void eject() {
        double k=out(t/.85),a=1-ease(t/.83);
        // Vent straight up and out, no fake detonation on enemies.
        for(int i=0;i<32;i++) {
            Vec3 v=spoke(r,f,i*TAU/32+t*.61);
            Vec3 root=o.add(v.scale(1.4+k)).add(0,.32,0);
            Vec3 tip=root.add(v.scale(1.37*k)).add(0,(4.5+2.25*cos(i*1.3))*k,0);
            g.glow(root,tip,.135,i%2==0?ICE:BRASS,a);
        }
        g.ring(o.add(0,.23,0),r,f,k*5.7,.21,CYAN,a);
        for(int side=-1;side<=1;side+=2) {
            Vec3 base=mount(side,1,0),x=r.scale(side);
            for(int i=0;i<6;i++) {
                double angle=i*TAU/6+t*(1+i*.71);
                Vec3 v=spoke(x,U,angle),w=spoke(x,U,angle+PI/2);
                Vec3 shell=base.add(x.scale(2.40*k)).add(v.scale(k+.23)).add(f.scale(k*i*.44)).add(0,4.2*sin(k*PI),0);
                box(shell,w.scale(.16),v.scale(.063),f.scale(.29),BRASS,STEEL,BRONZE,a);
                g.glow(shell,shell.subtract(v.scale(.41)),.055,CYAN,a);
            }
        }
    }
}
