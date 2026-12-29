package mcc.live;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** Procedural, world-space stage pieces for the three sustained magic arts.
 *  No entity prediction, no block edits. The server supplies the impact positions. */
final class BladeMagic {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final double TURN = 2 * PI;

    static void draw(BladeMesh g, int n, int phase, double t, Vec3 o, Vec3 at, Vec3 dir) {
        if (t < 0 || !Double.isFinite(t)) return;
        Vec3 f = new Vec3(dir.x, 0, dir.z).normalize();
        if (f.lengthSqr() < .5) f = new Vec3(0, 0, 1);
        Vec3 r = new Vec3(-f.z, 0, f.x);
        switch (n) {
            case 7 -> storm(g, phase, t, o, at, f, r);
            case 8 -> winter(g, phase, t, o, at, f, r);
            case 9 -> procession(g, phase, t, o, f, r);
        }
    }

    private static double sat(double x) { return max(0, min(1, x)); }
    private static double smooth(double x) { x=sat(x); return x*x*(3-2*x); }
    private static double out(double x) { x=1-sat(x); return 1-x*x*x; }
    private static double rnd(int i) {
        int k = (i ^ 0x51a7) * 0x1e35a7bd;
        k ^= k >>> 16;
        k *= 0x7feb352d;
        return ((k ^ (k >>> 15)) & 0x7fffffff) / 2147483648.0;
    }
    private static Vec3 radial(Vec3 f, Vec3 r, double a) {
        return f.scale(cos(a)).add(r.scale(sin(a)));
    }
    private static Vec3 p(Vec3 o, Vec3 r, double x, double y) {
        return o.add(x*r.x,y,x*r.z);
    }
    private static void quad(BladeMesh g, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int col, double alpha) {
        g.tri(a,b,c,col,alpha);
        g.tri(c,d,a,col,alpha);
    }
    // Segmented circles give a thin etched edge without overlapping many glow layers.
    private static void arc(BladeMesh g, Vec3 o, Vec3 f, Vec3 r, double radius, double a, double len,
                            int steps, double w, int rgb, double alpha) {
        Vec3 b=o.add(radial(f,r,a).scale(radius));
        for (int j=1;j<=steps;j++) {
            Vec3 c=o.add(radial(f,r,a+len*j/steps).scale(radius));
            g.line(b,c,w,rgb,alpha);
            b=c;
        }
    }

    // 07. A crown of nine thunder seals, forked violet channels and a hot white return stroke.
    private static void bolt(BladeMesh g, Vec3 a, Vec3 b, Vec3 x, Vec3 y, int seed, int steps,
                             double spread, double width, double alpha, int hue) {
        Vec3 prev=a;
        for(int i=1;i<=steps;i++) {
            double q=(double)i/steps;
            double k=spread*sin(q*PI);
            Vec3 v=a.lerp(b,q).add(x.scale(k*(2*rnd(seed+i)-1))).add(y.scale(k*(2*rnd(seed-i)-1)));
            double w=width*(.55+.45*rnd(seed+i+175));
            g.line(prev,v,w*5.2,hue,.18*alpha);
            g.line(prev,v,w*2.05,hue,.72*alpha);
            g.line(prev,v,w,0xF8FCFF,alpha);
            if (steps>=8 && i%3==1 && i<=steps-2) {
                double sign=rnd(seed+i*5)<.5?1:-1;
                Vec3 elbow=v.lerp(b,.17).add(x.scale(sign*spread*1.2));
                Vec3 tip=elbow.lerp(b,.21).add(y.scale(spread*1.8)).add(x.scale(sign*spread*.51));
                g.line(v,elbow,w*.71,0xE6CDFF,alpha*.85);
                g.line(elbow,tip,w*.26,0xCBABFF,alpha*.64);
            }
            prev=v;
        }
    }

    private static void storm(BladeMesh g, int phase, double t, Vec3 o, Vec3 at, Vec3 f, Vec3 r) {
        int seed=(int)floor(t*16)*197;
        int violet=0x9654FF, gold=0xFFE081;
        if (phase==0) {
            double a=smooth(t/.13)*smooth((5-t)/.22);
            if(a<=0) return;
            double u=t<3.5?(t+1)%1.5/1.5:(t-3.5)/1.5;
            double z=smooth((u-.64)/.36);
            double rad=(5.7-z*1.45)*(.32+.68*out(t/.42));
            Vec3 sky=o.add(0,4.4+.3*sin(t*4)+z*1.32,0);
            for(int i=0;i<9;i++) {
                double j=i*TURN/9+t*.62;
                Vec3 d=radial(f,r,j), s=radial(f,r,j+PI/2);
                Vec3 h=sky.add(d.scale(rad));
                arc(g,sky,f,r,rad,j+.075,TURN/9-.15,6,.036,violet,a*.89);
                arc(g,sky,f,r,rad+.16,j+.15,TURN/9-.3,4,.016,gold,a*.81);
                Vec3 top=h.add(0,.71,0), b=h.add(0,-.98-.26*z,0);
                Vec3 left=h.add(s.scale(.33)), right=h.add(s.scale(-.33));
                quad(g,top,left,b,right,0x4D1E98,.62*a);
                g.line(top,left,.033,0xFDF1FF,a);
                g.line(left,b,.033,gold,a);
                g.line(b,right,.036,0xC490FF,a);
                g.line(right,top,.034,0xB590FF,a);
                g.star(h,.31+z*.19,gold,a);
                Vec3 roof=sky.add(d.scale(9.5)).add(0,6.7+.5*sin(t*3+i),0);
                Vec3 head=sky.add(d.scale(5.4)).add(0,1.1,0);
                bolt(g,roof,head,s,d,seed/3+61*i,12,.93,.074+.08*z,.52*a,violet);
                if(i%2==0) bolt(g,roof,sky.add(radial(f,r,j+.9).scale(12)).add(0,6,0),
                    UP,d,seed+i*14,10,.79,.074,.58*a,gold);
                if(i%3==0) {
                    bolt(g,b,o.add(d.scale(rad-.28)).add(0,.12,0),s,d,seed+77*i,9,
                         .69,.071+z*.083,(.57+.43*z)*a,violet);
                }
            }
            arc(g,o.add(0,.09,0),f,r,rad-.28,0,TURN,44,.028,0xAD7CFF,.7*a);
            for(int i=-1;i<=1;i+=2) {
                Vec3 side=o.add(f.scale(3.6)).add(r.scale(i*(2.86-1.1*z)));
                Vec3 high=side.add(0,3.36,0), low=side.add(0,.26,0);
                bolt(g,high,low,r,f,seed+257*i,10,.54,.082+.077*z,a*(.38+.62*z),0x634AFF);
                g.star(low,.27+.26*z,gold,a);
            }
        } else if(phase==1) {
            double a=smooth((.74-t)/.63);
            if(a<=0) return;
            Vec3 d=at.subtract(o);
            if(d.lengthSqr()>.2) {
                Vec3 flank=new Vec3(-d.z,0,d.x).normalize();
                for(int i=-1;i<=1;i++) {
                    Vec3 left=p(o,flank,i*.61,.94+i*.53);
                    Vec3 right=p(at,flank,i*.57,1.0+i*.41);
                    bolt(g,left,right,flank,UP,seed+61*i,17,.94,.156,a,i==0?0xF5BA46:violet);
                }
            }
            // At the arrival point the trail is behind the first-person camera.
            // Bring two arcs forward on the sides, leaving the reticle clear.
            double q=out(t/.62);
            for(int i=-1;i<=1;i+=2) {
                Vec3 start=p(at.add(f.scale(1.48)),r,1.28*i,.22);
                Vec3 stop=p(at.add(f.scale(2+q*5.8)),r,i*(1.6+q*2.24),2.1+q*1.6);
                bolt(g,start,stop,r,UP,seed+14*i,11,.74,.17,a,violet);
                g.star(stop,.56,gold,a);
            }
            arc(g,at.add(0,.14,0),f,r,.65+q*2.65,0,TURN,36,.055,0xF6DBFF,a);
        } else if (phase==3) {
            double a=smooth((1.08-t)/.88);
            if(a<=0) return;
            double q=out(t/.46);
            Vec3 base=o.add(0,.09,0);
            double strike=out(t/.12);
            Vec3 zenith=base.add(0,12,0);
            if(!g.first) {
                Vec3 low=base.add(0,17*(1-strike),0);
                g.glow(o.add(0,29,0),low,.94*a,0x8945FF,.65*a);
                bolt(g,o.add(0,29,0),low,r,f,seed,32,1.94,.59,a,violet);
            }
            // A horizontal fork sweeps the roof of the storm, then runs down all nine channels.
            for(int k=-1;k<=1;k+=2) {
                Vec3 sweep=zenith.add(r.scale(k*(6+24*q))).add(f.scale(4));
                bolt(g,zenith,sweep,UP,f,seed+k*21,26,2.03,.39,a,gold);
                bolt(g,sweep,base.add(r.scale(k*12)).add(f.scale(10)),r,UP,seed+k*42,20,1.32,.27,a,violet);
            }
            arc(g,zenith,f,r,3+15*q,t,TURN,72,.24,gold,.81*a);
            arc(g,zenith,f,r,2+13*q,t,TURN,72,.47,0xA752FF,.67*a);
            for(int i=0;i<9;i++) {
                double j=TURN*(i+.02)/9;
                Vec3 d=radial(f,r,j), side=radial(f,r,j+PI/2);
                Vec3 e=base.add(d.scale(6.1+rnd(i+56)*2.95));
                Vec3 src=base.add(d.scale(10+rnd(i+67)*5)).add(0,19+rnd(i)*12,0);
                double flash=.6+.4*abs(cos(14*t+i));
                Vec3 end=src.lerp(e,out((t-.008*i)/.093));
                double k=g.eye.subtract(e).dot(d)>0?.50:1;
                int color=i%2==0?0xFFBA45:violet;
                g.line(src,end,1.34,color,.18*a*k);
                bolt(g,src,end,side,d,seed+97*i,29,1.93,.47,a*flash*k,color);
                for(int l=-1;l<=1;l+=2){
                    Vec3 branch=src.lerp(end,.57).add(side.scale(l*.7));
                    Vec3 ground=end.add(side.scale(l*2.6)).add(d.scale(.86));
                    bolt(g,branch,ground,side,d,seed+i+37*l,13,1.18,.142,a*k,
                        i%2==0?violet:0xFFBD59);
                }
                Vec3 above=e.add(0,3.4+q*2.5,0);
                for(int l=0;l<7;l++){
                    Vec3 wing=radial(f,r,TURN*l/7);
                    Vec3 flare=e.add(wing.scale(.66+q*.65));
                    g.tri(e,flare,above.add(wing.scale(q*2.5)),color,.39*a*k);
                    g.line(flare,above.add(wing.scale(q*2.5)),.077,BONE,.80*a*k);
                }
                bolt(g,base,e,side,UP,83*i,7,.36,.07,a,0xAE72FF);
                g.star(e,1.73*a+.24,gold,a);
            }
            for(int i=0;i<3;i++) {
                arc(g,base.add(0,.05+i*t*.63,0),f,r,10.2*out(max(0,t-.042*i)/.5)+.01,
                    0,TURN,44,.09-.022*i,i==1?gold:0xCC94FF,a*(1-i*.24));
            }
            for(int i=0;i<30;i++) {
                Vec3 d=radial(f,r,i*2.4);
                Vec3 end=base.add(d.scale(q*(1.6+rnd(i)*3.7))).add(0,(1-t)*t*14*rnd(i+9),0);
                g.line(end,end.add(0,-.16-.4*rnd(i+1),0),.035,i%2==0?gold:0xCFABFF,a);
            }
        }
    }

    // 08. The ice grows from a six-fold frost pattern. Prism facets use cool shadow,
    // glacial turquoise, reflected sky and a narrow white edge rather than flat boxes.
    private static void prism(BladeMesh g, Vec3 foot, Vec3 d, double h, double w, double lean, double a) {
        if(h<.025 || a<.02) return;
        Vec3 r = new Vec3(-d.z,0,d.x);
        Vec3 tip=foot.add(d.scale(lean)).add(0,h,0);
        Vec3 shoulder=foot.lerp(tip,.48);
        Vec3 left=p(shoulder,r,-w,0), right=p(shoulder,r,w,.09*h);
        Vec3 ridge=shoulder.add(d.scale(.86*w)).add(0,-.12*h,0);
        Vec3 back=shoulder.subtract(d.scale(.82*w));
        g.tri(foot,left,back,0x2046BF,.79*a);
        g.tri(foot,right,back,0x4986FF,.74*a);
        g.tri(tip,left,back,0x85DFFF,.62*a);
        g.tri(tip,right,back,0xAEEFFF,.63*a);
        g.tri(foot,left,ridge,0x437CD8,.68*a);
        g.tri(foot,right,ridge,0x299FCF,.63*a);
        g.tri(tip,left,ridge,0x67F5FF,.66*a);
        g.tri(tip,right,ridge,0xD7FEFF,.76*a);
        g.line(tip,right,.037,0xFFFFFF,a);
        g.line(tip,ridge,.021,0xDEFCFF,.81*a);
        g.line(left,ridge,.025,0x93FFF8,.83*a);
        g.line(foot,left,.016,0xB3EEFF,.72*a);
    }

    private static void winter(BladeMesh g, int phase, double t, Vec3 o, Vec3 at, Vec3 f, Vec3 r) {
        int snow=0xE6FFFF, frost=0x55E7FF;
        if (phase==0) {
            double a=smooth(t/.16)*smooth((3.8-t)/.24);
            if(a<=0) return;
            double radius=10*sat(t/.8);
            Vec3 floor=o.add(0,.074,0);
            arc(g,floor,f,r,radius,0,TURN,60,.084,frost,a);
            arc(g,floor,f,r,radius*.94,0,TURN,60,.031,snow,a);
            for(int i=0;i<6;i++) {
                Vec3 d=radial(f,r,i*PI/3), s=radial(f,r,i*PI/3+PI/2);
                Vec3 tip=floor.add(d.scale(radius));
                g.line(floor,tip,.24,0x2965DE,a*.26);
                g.line(floor,tip,.056,snow,a*.89);
                for(int j=-1;j<=1;j+=2) {
                    Vec3 arm=floor.add(d.scale(.32*radius));
                    Vec3 inner=arm.add(s.scale(.23*j*radius)).add(d.scale(.15*radius));
                    Vec3 outer=tip.add(s.scale(.25*j*radius)).subtract(d.scale(.29*radius));
                    g.tri(floor,inner,arm,0x4082DF,a*.17);
                    g.line(arm,inner,.047,frost,a);
                    g.line(inner,outer,.035,snow,a*.81);
                    g.line(outer,tip,.049,frost,a);
                    g.line(arm.lerp(tip,.45),outer,.04,snow,a*.87);
                    g.tri(inner,arm.lerp(tip,.7),outer,0x6AD1FD,a*.23);
                }
                g.star(tip,.32,snow,a);
            }
            for(int i=0;i<24;i++) {
                Vec3 d=radial(f,r,i*TURN/24);
                double h=out((t-.54-rnd(11*i)*.34)/.52);
                double back=smooth((.38-d.dot(g.eye.subtract(o).normalize()))/.74);
                double peak=(i%3==0?12.5:5.8+3.6*rnd(i))*h;
                Vec3 b=floor.add(d.scale(9.55));
                // Lower the foreground lip to frame, rather than hide, the caster.
                double reveal=.13+.87*back;
                prism(g,b,d,peak*reveal,h*1.56,h*(1.53+2.8*rnd(i+31)),a*(.38+.60*back));
                Vec3 s=radial(f,r,i*TURN/24+PI/2);
                for(int k=-1;k<=1;k+=2){
                    Vec3 flank=d.add(s.scale(.74*k)).normalize();
                    Vec3 foot=b.add(s.scale(.77*k)).subtract(d.scale(1.34));
                    double ht=(.36+.44*rnd(i+79*k))*peak*reveal;
                    prism(g,foot,flank,ht,h*.93,h*2.3,a*(.43+.51*back));
                    g.line(foot,foot.add(flank.scale(h*2.3)).add(0,ht,0),.085,0xC6FFFF,a*.72*h);
                }
                if (back>.25 && h>.03) {
                    Vec3 spire=b.add(d.scale(h*(1.53+2.8*rnd(i+31)))).add(0,peak*reveal,0);
                    g.star(spire,.69*h,snow,a);
                    g.glow(b,spire,.116,frost,a*.81);
                    for(int k=0;k<3;k++) {
                        double lift=(t*1.17+rnd(i*12+k))%1;
                        Vec3 spark=b.add(s.scale(k-1)).add(0,lift*peak*reveal,0);
                        g.line(spark,spark.add(s.scale(.12)).add(0,.32+.57*lift,0),
                              .064,snow,a*sin(PI*lift));
                    }
                }
            }
            // Suspended snow leaves the sightline clear around the caster.
            for(int i=0;i<40;i++) {
                double y=(rnd(i+192)+t*.39)%1;
                Vec3 d=radial(f,r,i*2.4+.18*t);
                Vec3 v=floor.add(d.scale(2+7.8*rnd(i*431))).add(0,3.2*(1-y),0);
                double alpha=a*sin(PI*y);
                if(i%4==0) g.star(v,.13,snow,alpha);
                else g.line(v,v.add(.023,-.091,.036),.042,snow,alpha);
            }
        } else if(phase==1) {
            double a=smooth((3-t)/.17);
            double rot=at.x*1.18+at.z*1.77;
            for(int i=0;i<6;i++) {
                double z=out((t-i*.018)/.30);
                Vec3 d=radial(f,r,rot+i*TURN/6);
                boolean near=d.dot(g.eye.subtract(at))>0;
                double h=near?.75+1.15*rnd(i):3.29+2.31*rnd(i);
                Vec3 b=at.add(d.scale(.28)).add(0,-.07,0);
                prism(g,b,d,h*z,.58*z,(.41+1.16*rnd(i+28))*z,a);
                if(i%2==0 && t<.65) g.star(b.add(d.scale((.41+1.16*rnd(i+28))*z)).add(0,h*z,0),
                    .47*z,snow,a*smooth((.65-t)/.34));
            }
            arc(g,at.add(0,.12,0),f,r,.86*out(t/.26),0,TURN,16,.038,frost,a);
        } else if(phase==2) {
            double q=out(t/.69), a=smooth((1.1-t)/.83);
            Vec3 center=o.add(0,.17,0);
            arc(g,center,f,r,14*q,0,TURN,54,.27,snow,a);
            // The mountain caldera blows apart in broad slabs, then sheds its splinters.
            for(int i=0;i<120;i++) {
                Vec3 d=radial(f,r,i*2.4), s=radial(f,r,i*2.4+PI/2);
                double back=smooth((.38-d.dot(g.eye.subtract(o).normalize()))/.74);
                double peak=1.8+back*(6.34*rnd(i)+1.23);
                double rise=t*(1-t)*(11.4+17*rnd(i+49));
                double w=(.37+.99*rnd(i+7))*(1-.37*t);
                Vec3 m=center.add(d.scale(8.45+q*(2.8+6.1*rnd(i+77)))).add(0,peak+rise-9.4*t*t,0);
                Vec3 u=radial(d,UP,i*1.05+t*6.94).scale(w);
                Vec3 l=m.subtract(s.scale(w*.47)), b=m.add(s.scale(w*.4)), cap=m.add(u.scale(1.81)), v=m.subtract(u);
                Vec3 edge=m.add(0,.41*w,.21*w);
                g.tri(cap,l,edge,0x9BFFFE,.87*a);
                g.tri(cap,b,edge,0x61BFFF,.86*a);
                g.tri(edge,l,v,0x325FD3,.85*a);
                g.tri(edge,b,v,0x45BDFF,.88*a);
                g.line(l,cap,.071,snow,a);
                g.line(edge,v,.043,snow,a);
                g.line(v,v.subtract(d.scale(2.7*a)).add(0,-1.44*a,0),.056,frost,a*.81);
                if(i%5==0)g.star(m,.53,snow,a);
            }
            arc(g,center.add(0,.35*t,0),f,r,10*q-.22,0,TURN,54,.07,frost,a);
            for(int i=0;i<24;i++) {
                Vec3 d=radial(f,r,i*TURN/24);
                Vec3 b=center.add(d.scale(q*9.8));
                Vec3 tip=b.add(d.scale(1.8*q)).add(0,3.4*sin(t*PI)*rnd(i),0);
                g.line(b,tip,.039,snow,a);
                if(i%3==1)g.star(tip,.28,snow,a);
            }
        } else if(phase==3) {
            double q=out(t/.79), a=smooth((1.08-t)/.64);
            Vec3 h=at.add(0,1.1,0);
            g.star(h,1.28,frost,smooth((.31-t)/.29));
            for(int i=0;i<22;i++) {
                Vec3 d=radial(f,r,i*2.4);
                Vec3 v=h.add(d.scale(q*(1.04+3.12*rnd(i)))).add(0,t*(3.2+9*rnd(i+32)-10*t),0);
                Vec3 u=radial(d,UP,i*2.7+t*10).scale(.21+.51*rnd(i*3));
                Vec3 s=new Vec3(-d.z,0,d.x).scale(.13+.18*rnd(i*9));
                g.tri(v.add(u),v.subtract(s),v.add(s),0x68DDFF,.81*a);
                g.tri(v.subtract(u.scale(.64)),v.subtract(s),v.add(s),0x577BFF,.77*a);
                g.line(v.add(u),v.subtract(s),.028,snow,a);
                g.line(v,v.lerp(h,.35),.03,frost,.6*a*(1-q));
            }
        }
    }

    // 09. A river gate opens onto ranked, masked spirits. Each wave has independent
    // facing and a lane for every rider. Ribbons and split cloaks trail behind them.
    private static final int JADE=0x4AFFF0, BONE=0xE8FFF3, INDIGO=0x28104F, EMBER=0xFF9763;

    private static void mask(BladeMesh g, Vec3 h, Vec3 f, Vec3 r, double k, double a) {
        Vec3 b=h.add(0,-.51*k,0), crown=h.add(0,.45*k,0);
        Vec3 nose=h.add(f.scale(.19*k)).add(0,-.07*k,0);
        for(int sign=-1;sign<=1;sign+=2) {
            double x=sign*k;
            Vec3 temple=p(h,r,x*.40,.20*k), cheek=p(h,r,x*.27,-.25*k);
            Vec3 point=p(h,r,x*.56,.77*k);
            g.tri(crown,temple,nose,sign<0?0x217C85:0x509E9D,a*.93);
            g.tri(nose,cheek,temple,INDIGO,a*.96);
            g.tri(nose,cheek,b,sign<0?0x11395E:0x255D73,a*.96);
            g.tri(temple,p(crown,r,x*.134,-.07*k),point,0x9CF1D3,a*.93);
            g.line(temple,point,.036*k,BONE,a);
            g.line(cheek,b,.031*k,JADE,a);
            Vec3 eye=p(h,r,x*.31,.135*k), inner=p(nose,r,x*.055,.055*k);
            g.glow(eye,inner,.073*k,EMBER,a);
            g.line(p(cheek,r,-.092*x,.07*k),p(b,r,.145*x,-.09*k),.05*k,BONE,a);
        }
        g.line(crown,nose,.036*k,JADE,a);
    }

    private static void rider(BladeMesh g, Vec3 h, Vec3 f, Vec3 r, double size, double a, double t, int i) {
        Vec3 neck=h.add(0,-.27*size,0);
        for(int sign=-1;sign<=1;sign+=2) {
            double x=sign*size;
            Vec3 pauldron=p(h,r,.63*x,-.43*size).subtract(f.scale(.21*size));
            Vec3 rib=p(h,r,.36*x,-.91*size).subtract(f.scale(.47*size));
            Vec3 tail=p(h,r,x*.64,.25*sin(12*t+i+sign)-.73*size).subtract(f.scale(3.8*size));
            Vec3 waist=h.add(0,-1.56*size,0).subtract(f.scale(.73*size));
            Vec3 plume=p(tail,r,.28*x,-.83*size);
            g.tri(neck,rib,waist,0x15585A,.88*a);
            g.tri(rib,waist,plume,0x066775,.81*a);
            g.tri(waist,tail,plume,INDIGO,.71*a);
            g.line(rib,waist,.055*size,JADE,.85*a);
            g.tri(neck,pauldron,rib,0x125779,a*.79);
            g.tri(rib,pauldron,tail,INDIGO,.78*a);
            g.tri(pauldron,tail,tail.add(0,.49*size,0),0x048F94,a*.42);
            g.line(neck,pauldron,.057*size,JADE,a);
            g.line(pauldron,tail,.039*size,JADE,.82*a);
            Vec3 tip=p(pauldron,r,x*.22,.22*size);
            g.tri(tip,rib,pauldron,0x8EEFC7,a);
            g.line(tip,rib,.023*size,BONE,a);
        }
        // Moon-bladed polearm, carried on alternate sides.
        double side=i%2==0?-1:1;
        Vec3 hand=p(h,r,.52*side*size,-.71*size);
        Vec3 blade=p(hand.add(f.scale(.75*size)),r,side*.46*size,.97*size);
        Vec3 end=blade.add(f.scale(.87*size)).add(0,.36*size,0);
        Vec3 hook=p(blade,r,side*.31*size,.42*size);
        g.line(hand.subtract(f.scale(.7*size)).add(0,-.53*size,0),blade,.05*size,EMBER,a);
        g.tri(blade,hook,end,JADE,.79*a);
        g.line(hook,end,.038*size,BONE,a);
        mask(g,h,f,r,.83*size,a);
    }

    private static void procession(BladeMesh g, int phase, double t, Vec3 o, Vec3 f, Vec3 r) {
        if (phase==0) {
            double appear=out(t/.51), a=smooth(t/.12)*smooth((4.99-t)/1.01);
            if(a<=0)return;
            Vec3 b=o.add(f.scale(10.62)).add(0,.04,0);
            Vec3 cap=b.add(0,9.88*appear,0);
            Vec3 halo=b.add(0,4.78*appear,0);
            arc(g,halo,r,UP,4.43*appear,0,TURN,46,.089,0x9553FC,.76*a);
            arc(g,halo,r,UP,4.15*appear,0,TURN,46,.034,JADE,a);
            for(int i=0;i<12;i++){
                double j=i*TURN/12+t*.53;
                Vec3 v=halo.add(radial(r,UP,j).scale(4.43*appear));
                g.star(v,.35,JADE,a);
                g.line(v,halo.add(radial(r,UP,j).scale(3.86*appear)),.022,BONE,a);
            }
            double open=smooth((t-.47)/.69);
            for(int i=0;i<36;i++){
                Vec3 v=radial(r,UP,i*TURN/36), u=radial(r,UP,(i+1)*TURN/36);
                Vec3 rim=halo.add(v.scale(4.36*appear));
                Vec3 rim2=halo.add(u.scale(4.36*appear));
                Vec3 core=halo.add(f.scale(2.1)).add(radial(r,UP,i*TURN/36+1.18+t).scale(1.64*appear));
                g.tri(halo,rim,rim2,0x1D0638,a*(.61-.38*open));
                g.tri(rim,rim2,core,i%2==0?0x862BB4:0x044F85,.35*a);
                g.line(rim,core,.048,i%3==0?EMBER:JADE,.32*a);
            }
            mask(g,halo.add(0,open*2.39,0),f,r,(4.37-1.83*open)*appear,a*(1-.38*open));
            // Beacons on both banks. The third and fourth ranks arrive through the air.
            for(int i=0;i<16;i++){
                double z=(i%8)*3.36+1; int s=i<8?-1:1;
                Vec3 lantern=p(o.add(f.scale(z)),r,s*6.22,.56+.27*sin(t*6+z));
                Vec3 flame=p(lantern,r,.4*sin(t*7+i),1.73+.41*cos(t*7+z));
                g.glow(lantern,flame,.32,JADE,.76*a);
                g.star(lantern,.51,BONE,a);
            }
            for(int sign=-1;sign<=1;sign+=2) {
                double x=6.86*sign;
                Vec3 lo=p(b,r,x,0), hi=p(cap,r,.90*x,.36);
                Vec3 eave=p(cap,r,1.27*x,.42);
                Vec3 corner=p(cap,r,1.45*x,1.85);
                g.line(lo,hi,1.04,0x170B2A,.97*a);
                for(int j=0;j<7;j++){
                    Vec3 q=lo.lerp(hi,.07+j*.143);
                    g.line(q.subtract(r.scale(.58)),q.add(r.scale(.58)),.162,EMBER,a);
                    if (j%2==0) g.star(q,.33,JADE,a);
                }
                for(int j=0;j<4;j++){
                    Vec3 q=p(cap,r,sign*(3.6+j*1.09),-.54);
                    Vec3 w=p(q,r,-.43,0), v=p(q,r,.43,0);
                    Vec3 tip=q.add(f.scale(.42*sin(t*5+j))).add(0,-(2.19+j*.71)*appear,0);
                    g.tri(w,v,tip,0x852344,.87*a);
                    g.line(w,tip,.066,EMBER,.87*a);
                    g.line(v,tip,.066,EMBER,.87*a);
                }
                g.line(lo.add(r.scale(-.15*sign)),hi.add(r.scale(-.15*sign)),.053,JADE,a);
                g.line(cap,eave,.68,INDIGO,a);
                g.line(cap.add(0,.13,0),eave.add(0,.13,0),.053,JADE,a);
                g.tri(eave,corner,p(cap,r,.81*x,.33),0x55CEC0,a*.8);
                g.line(eave,corner,.045,BONE,a);
                Vec3 lamp=p(cap,r,1.15*x,-1.38+.084*sin(t*6+sign));
                g.line(eave,lamp,.023,EMBER,a);
                g.glow(lamp.add(0,.24,0),lamp.add(0,-.24,0),.53,EMBER,a);
                g.star(lamp,.87,0xFFB486,a);
            }
            g.line(p(cap,r,-7.25,-.52),p(cap,r,7.25,-.52),.15,INDIGO,a);
            g.line(p(cap,r,-7.25,-.60),p(cap,r,7.25,-.60),.033,JADE,a);
        } else if (phase==1 || phase==3) {
            boolean fin=phase==3;
            double a=smooth(t/.078)*smooth((1.095-t)/.3);
            if(a<=0)return;
            // Flow lines weave down the real 10 x 24 block strike corridor.
            for(int i=-5;i<=5;i++) {
                Vec3 last=null;
                for(int j=0;j<=12;j++){
                    double z=j*2;
                    Vec3 v=p(o.add(f.scale(z)),r,i+.19*sin(z*1.4+t*9+i),.13+.06*cos(z*.96-t*6+i));
                    if(last!=null) g.line(last,v,i%2==0?.095:.035,i%2==0?0x11869A:JADE,a*.69);
                    last=v;
                }
            }
            for(int rank=4;rank>=0;rank--) for(int i=-4;i<=4;i++) {
                int id=rank*9+i+2;
                if((fin && abs(i)<=1) || (i==0 && rank!=1) || (rank==4 && i%2==0)) continue;
                double q=sat((t-rank*.072-.013*abs(i)-rnd(id)*.057)/.799);
                double z=24*(q*1.45-.45*q*q);
                if(z<1.72)continue;
                double height=1.61+.44*sin(9*t+i*4+rank)+rank*1.26+.87*rnd(id+7);
                double size=(1.19+.59*rnd(id+191))*(fin?1.52:1.12);
                if(rank==4)size*=1.66;
                Vec3 head=p(o.add(f.scale(z)),r,i*(1.41+.71*q)+sin(id*2.81+t*6)*.47,height);
                rider(g,head,f,r,size,a,t,id);
                if(rank%2==1) {
                    Vec3 base=p(head,r,size*.49,-.78*size);
                    Vec3 high=base.add(0,2.72*size,0);
                    Vec3 pennant=high.subtract(f.scale(3.11*size)).add(0,.48*sin(t*12+i),0);
                    g.line(base,high,.075,EMBER,.93*a);
                    g.tri(high,high.add(0,-1.22*size,0),pennant,0x7E1848,.87*a);
                    g.line(high,pennant,.068,EMBER,.92*a);
                }
            }
            if(fin) {
                Vec3 head=o.add(f.scale(5+19*sat(t/.82))).add(0,4.35+.67*sin(5*t),0);
                arc(g,head,r,UP,4.77,0,TURN,64,.14,EMBER,a);
                mask(g,head,f,r,7.18,a);
                for(int i=0;i<12;i++) {
                    Vec3 ray=radial(r,UP,i*TURN/12+t*.63);
                    Vec3 point=head.add(ray.scale(4.65));
                    g.line(point,point.subtract(f.scale(3.6)).add(ray.scale(1.01)),.075,JADE,a*.83);
                    g.star(point,.43,EMBER,a);
                }
            }
            for(int i=0;i<34;i++) {
                Vec3 v=p(o.add(f.scale(2+21*((t*1.41+rnd(i))%1))),r,9.6*(rnd(i+74)-.5),.18+2.4*rnd(16*i));
                g.line(v,v.subtract(f.scale(.81)).add(0,-.22,0),.038,i%4==0?EMBER:JADE,a*.77);
            }
        }
    }
}
