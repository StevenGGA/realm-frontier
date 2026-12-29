package mcc.live;

import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;
import static mcc.live.BladeMesh.*;
import static mcc.live.BladeShow.Scene;

/** Geometry of the blade, bow, orbit and city arts. All coordinates are world-space. */
final class BladeArts {
    static final int CYAN=0x49ecff, WHITE=0xf7ffff, GOLD=0xffc550, ROSE=0xff3667, INK=0x181530;
    static double hash(double seed){double v=sin(seed*127.17+1.92)*43758.545;return v-floor(v);}
    static void draw(BladeMesh g,Scene s,double t) {
        Vec3 f=s.dir,r=f.cross(Y);
        switch(s.n){
            case 1 -> dawn(g,s,t,r,f);
            case 3 -> tempest(g,s,t,r,f);
            case 4 -> sun(g,s,t,r,f);
            case 10 -> abyss(g,s,t,r,f);
            case 11 -> astral(g,s,t,r,f);
            case 12 -> lanterns(g,s,t,r,f);
        }
    }
    static void burst(BladeMesh g,Vec3 at,double t,double r,int rgb,int count){
        if(t<0||t>1)return;
        for(int i=1;i<=count;i++){
            double y=2*hash(i)-1, z=sqrt(1-y*y), a=TAU*hash(182+i);
            Vec3 d=new Vec3(cos(a)*z,y,sin(a)*z);
            double m=(.28+.72*hash(i+50))*r;
            Vec3 tip=at.add(d.scale(m*(1-pow(1-t,3)))).add(0,-1.8*t*t,0);
            Vec3 root=tip.subtract(d.scale((.04+.23*hash(i+78))*m*(1-t)));
            int color=i%4==0?WHITE:rgb;
            g.line(root,tip,.023*(1-t),color,sat((1-t)*1.6));
            if(i%7==0) g.star(tip,.13*(1-t),color,1-t);
        }
    }
    // A tapered ribbon, darker cutting plane, coloured penumbra, and a white-hot leading edge.
    static void crescent(BladeMesh g,Vec3 c,Vec3 a,Vec3 b,Vec3 depth,double len,double curve,double w,
                         double lo,double hi,int rgb,int rim,double alpha){
        if(hi<=lo||alpha<.005)return;
        Vec3 last=null,oldEdge=null,oldTail=null;
        for(int i=0;i<=24;i++){
            double u=lo+(hi-lo)*i/24., k=u*2-1,q=sin(PI*i/24.);
            Vec3 pos=c.add(a.scale(k*len)).add(b.scale(curve*(1-k*k))).add(depth.scale(.24*len*k*k));
            Vec3 edge=pos.add(b.scale(w*q)),tail=pos.subtract(b.scale(1.7*w*q*q));
            if(last!=null){
                g.quad(last,oldTail,tail,pos,rim,.32*alpha);
                g.quad(last,oldEdge,edge,pos,rgb,.83*alpha);
                g.line(last,pos,w*q*2.6,rgb,.15*alpha);
                g.line(last,pos,w*q*.52+.004,WHITE,alpha);
                g.line(oldEdge,edge,.014,rgb,.86*alpha);
            }
            last=pos;oldEdge=edge;oldTail=tail;
        }
    }
    static void dawn(BladeMesh g,Scene s,double t,Vec3 r,Vec3 f){
        Vec3 a=s.o.add(0,1.06,0),b=s.at.add(0,1.06,0);
        Vec3 z=b.lerp(a,.42);
        double fade=ease(1-t/s.life);
        if(s.p==0){
            for(int i=-1;i<=1;i++)g.glow(a.add(r.scale(i*.14)),b.add(r.scale(i*.14)),i==0?.088:.017,i==0?WHITE:ROSE,fade);
            g.star(b,2*fade,0xffc8a7,fade);
            if(g.first)z=b.add(f.scale(4));
            Vec3 axis=r.add(0,.18,0).normalize();
            Vec3 edge=Y.subtract(r.scale(.18)).normalize();
            crescent(g,z,axis,edge,f,8.6,.32,.1,0,ease(t/.19),ROSE,0xb90029,fade);
            return;
        }
        if(g.first)z=b.add(f.scale(4));
        double k=1-pow(1-t/s.life,4);
        for(int i=0;i<2;i++){
            double sign=i==0?1:-1;
            Vec3 edge=Y.subtract(r.scale(.18)).normalize().scale(sign);
            Vec3 axis=r.add(0,.18,0).normalize().scale(sign);
            Vec3 c=z.add(edge.scale(.12+.95*k));
            crescent(g,c,axis,edge,f,8.4,-.47,.19*(1-k*.75),0,1,0xff364f,0x730524,fade);
            for(int j=0;j<6;j++){
                double d=hash(5*j+1);
                Vec3 x=c.add(edge.scale((.33+2*d)*k-.42));
                g.line(x.add(axis.scale(-8+3*d)),x.add(axis.scale(4+4*d)),.014,j%2==0?0xff4258:0xffdfaa,fade*.75);
            }
        }
        g.star(z,2.8*fade,0xffb678,fade);
        for(int j=0;j<6;j++)burst(g,a.lerp(b,j/5.),t,2.1,0xff6545,10);
    }
    static void tempest(BladeMesh g,Scene s,double t,Vec3 r,Vec3 f){
        boolean end=s.p==3;
        double scale=max(.57,min(1.35,s.at.distanceTo(g.eye)/4.3));
        Vec3 center=s.at.subtract(f.scale(.30*scale));
        int n=end?13:7;
        double duration=end?.96:.68;
        for(int j=0;j<n;j++){
            double age=t-(end?.012:.07)*j;
            if(age<0||age>duration)continue;
            double spin=j*2.39996+(s.p==1?.6:0);
            Vec3 axis=radial(r,Y,spin),side=radial(r,Y,spin+PI*.5);
            double bend=(.24+.69*hash(j+30))*scale;
            double span=(end?3.3:1.76+.83*hash(j))*scale;
            Vec3 c=center.add(side.scale((hash(j+1)-.5)*scale-bend)).add(f.scale((hash(j+23)-.65)*.59));
            double alpha=ease((duration-age)/(duration*.76));
            int rgb=j%3==0?0xb686ff:j%3==1?0x25c5ff:0x5cfff5;
            double head=ease(age/.102),tail=ease((age-.18)/(duration-.16))*.96;
            crescent(g,c,axis,side,f,span,bend,(end?.16:.096)*scale*(.3+.7*alpha),tail,head,rgb,0x4622bd,alpha);
            double k=head*2-1;
            if(age<.18)g.star(c.add(axis.scale(k*span)).add(side.scale(bend*(1-k*k))).add(f.scale(span*.24*k*k)),.25*scale,rgb,alpha);
        }
        if(end){
            double fade=ease((s.life-t)/.86);
            for(int i=0;i<2;i++)g.ring(center,r,radial(Y,f,i==0?.51:-.51),scale*(.1+3.5*(1-exp(-5*t))),.033,0x80daff,fade);
            g.star(center,scale*(1.92*fade+.15),WHITE,fade);
            burst(g,center,t,3.58*scale,CYAN,72);
        } else {
            burst(g,center,t*1.41,scale*2.4,0xbddfff,24);
        }
    }
    static void sun(BladeMesh g,Scene s,double t,Vec3 r,Vec3 f){
        Vec3 at=s.at;
        Vec3 a=s.o.add(0,1.42,0).add(r.scale(.33)).add(f.scale(1.35));
        Vec3 forward=at.subtract(a).normalize();
        Vec3 b=at.add(forward.scale(17));
        double alpha=ease(1-t/s.life);
        if(s.p==0){
            g.glow(a,a.lerp(b,ease(t/.115)),.23*alpha,0xff5911,alpha);
            for(int i=0;i<4;i++){
                Vec3 c=a.lerp(at,.18+i*.24);
                double rad=(.4+.21*i)*(.35+.8*ease(t/.28));
                g.ring(c,r,Y,rad,.046,GOLD,alpha);
                g.ring(c,r,Y,rad*.81,.015,0xff4420,alpha);
                for(int j=0;j<10;j++){
                    Vec3 d=radial(r,Y,TAU*j/10.+t+i*.5);
                    g.line(c.add(d.scale(rad*.78)),c.add(d.scale(rad*(j%2==0?1.16:1.02))),.022,0xffef88,alpha);
                }
            }
            for(int i=0;i<2;i++){
                Vec3 prev=a;
                for(int j=1;j<=52;j++){
                    double k=j/52.;
                    Vec3 next=a.lerp(b,k).add(radial(r,Y,k*27-t*16+i*PI).scale((.06+.7*sqrt(k))*alpha));
                    g.glow(prev,next,.036,i==0?GOLD:0xff5721,alpha);prev=next;
                }
            }
        } else {
            for(int j=0;j<13;j++){
                Vec3 d=radial(r,Y,TAU*j/13+t*.44);
                g.glow(at.add(d.scale(t*1.8)),at.add(d.scale((.3+ease(t/.26))*(1.2+hash(j)*2.4))),.09*alpha,0xff6412,alpha);
            }
            g.ring(at,r,Y,3.6*ease(t/.45),.075,GOLD,alpha);
            g.star(at,2.65*alpha,0xffb32b,alpha);burst(g,at,t,4.5,0xffb827,50);
        }
    }
    static void abyss(BladeMesh g,Scene s,double t,Vec3 r,Vec3 f){
        Vec3 c=s.at.add(0,1.87,0);
        if(s.p==3){
            double k=1-exp(-4.7*t),alpha=ease(1-t/s.life);
            for(int i=0;i<3;i++)g.ring(c,r,radial(Y,f,.86+i*.43),(.25+6.1*k)*(1-i*.1),.13*alpha,0xac69ff,alpha);
            burst(g,c,t,6.75,0xd970ff,110);g.star(c,alpha*4.9,0xf8aaff,alpha);return;
        }
        double k=ease(t/.42),rad=k*(1.11+.13*cos(t*5))*(.45+.55*ease((s.life-t)/.53));
        Vec3 x=radial(r,Y,.21),y=radial(Y,r,-.21);
        for(int i=0;i<60;i++){
            double u=t*2+i*TAU/60;
            Vec3 edge=radial(x,y,u),end=radial(x,y,u+TAU/60);
            g.tri(c,c.add(edge.scale(rad)),c.add(end.scale(rad)),0x030011,.997);
            Vec3 h=c.add(edge.scale(rad));
            g.glow(h,c.add(end.scale(rad)),.083,0xc570ff,.94);
        }
        g.ring(c,x,y,rad*1.18,.025,0xb755ff,k);
        for(int i=0;i<14;i++){
            double angle=TAU*(.13*t+i*.618);
            Vec3 prev=null;
            boolean front=sin(angle)>.0;
            for(int j=0;j<42;j++){
                double q=j/41.,a=angle+q*2.61,rr=rad*(1+q*(2.1+hash(i)));
                Vec3 v=c.add(x.scale(cos(a)*rr)).add(y.scale(sin(a)*rr*.29)).add(f.scale(sin(a)*rr*.92));
                if(prev!=null&&(sin(a)<0||abs(cos(a))*rr>rad)) {
                    int col=i%3==0?0xff99d5:i%3==1?0x815aff:0xc871ff;
                    g.line(prev,v,(.038+.061*hash(i))*(1-q),col,(1-q)*.88);
                    g.line(prev,v,.18*(1-q),col,.16*(1-q));
                }
                prev=v;
            }
        }
        for(int i=0;i<88;i++){
            double q=1-(t*.64+hash(i))%1,angle=6.3*(hash(i+5)+q*.23-t*.07);
            Vec3 v=c.add(radial(x,y,angle).scale(rad*(1+3.2*q*q)));
            g.line(v,v.lerp(c,.04+q*.07),.023,i%2==0?0xe0ceff:0x9c52ff,k*(1-q));
        }
        g.star(c.add(x.scale(rad*1.25)),.6,0xe5adff,k);
    }
    static void astral(BladeMesh g,Scene s,double t,Vec3 r,Vec3 f){
        double fade=ease((s.life-t)/.56);
        if(s.p<2){
            Vec3 prev=null;
            for(Vec3 point:s.points){
                Vec3 h=point.add(0,.15,0),high=h.add(0,4.4,0);
                g.glow(h,high,.052,0xb194ff,fade);
                g.star(high,.89+.26*sin(5*t),GOLD,fade);
                g.ring(h,X,Z,.65+.19*sin(3*t),.046,CYAN,fade);
                if(prev!=null)g.glow(prev,h,.052,0x6fe7fc,fade);
                prev=h;
            }
            if(s.points.size()==3)g.glow(prev,s.o.add(0,.15,0),.05,CYAN,fade);
            Vec3 sky=s.o.add(0,4.64,0);
            for(int i=0;i<3;i++)g.ring(sky,X,Z,4.5+i*.42,.032,i==0?GOLD:0x9986ff,fade);
            for(int j=0;j<12;j++){
                double a=TAU*j/12+.17*t;
                Vec3 x=sky.add(radial(X,Z,a).scale(4.9));
                Vec3 y=sky.add(radial(X,Z,a+TAU*5/12).scale(4.9));
                g.line(x,y,.018,0x83beff,.73*fade);
                g.star(x,.36,GOLD,fade);
            }
            for(int j=0;j<78;j++){
                double a=TAU*hash(j)+t*.16;
                Vec3 pos=sky.add(radial(X,Z,a).scale(1+hash(j+7)*7)).add(0,1.64*sin(6*a),0);
                g.star(pos,.08+.22*hash(j+17),j%2==0?CYAN:WHITE,fade*(.65+.35*cos(t*4+j)));
            }
        }else {
            for(int j=0;j<9;j++){
                double k=ease((t-j*.043)/.36);
                Vec3 dst=s.o.add(radial(X,Z,TAU*hash(j+8)).scale(4*hash(j+17))).add(0,.22,0);
                Vec3 pos=dst.add(4*(1-k),11*(1-k),-2*(1-k));
                g.glow(pos,pos.add(1.1,3,-.55),.11,j%2==0?GOLD:CYAN,fade);
                g.star(pos,.76,GOLD,fade);
                if(k>=1)burst(g,dst,t-j*.043-.36,1.8,CYAN,8);
            }
        }
    }
    static void lanterns(BladeMesh g,Scene s,double t,Vec3 r,Vec3 f){
        double fade=ease((s.life-t)/.76)*ease(t/.52);
        var center=s.o.add(0,.16,0);
        for(int j=0;j<58;j++){
            double a=hash(j+61)*TAU+t*.09;
            double height=.43+((10+hash(j)*7+t*(.52+.71*hash(9+j)))%7);
            double v=fade*ease(height-.42)*ease((7.42-height)*1.4);
            Vec3 p=center.add(radial(X,Z,a).scale(2+9*hash(j+37))).add(0,height,0);
            double w=.12+.11*hash(j+35);
            Vec3 top=p.add(0,w*1.36,0),bottom=p.add(0,-w*1.23,0);
            for(int i=0;i<4;i++){
                Vec3 u=radial(r,f,i*PI/2+.4*t).scale(w),z=radial(r,f,(i+1)*PI/2+.4*t).scale(w);
                g.quad(top.add(u),top.add(z),bottom.add(z),bottom.add(u),i%2==0?0xffb233:0xf25822,v*.87);
                g.line(top.add(u),top.add(z),.038,0x902314,v);
                g.line(bottom.add(u),bottom.add(z),.03,0xff9d22,v);
            }
            g.glow(p.add(0,.07,0),bottom,.14,0xffc54c,v);
            g.line(bottom,bottom.add(0,-w*1.52,0),.024,0xff5042,v);
            g.star(p,.38,GOLD,.68*v);
        }
        for(int j=0;j<3;j++){
            double k=(t*.5+j/3.)%1;
            g.ring(center,X,Z,.5+k*(s.p==3?7:13),.07,0xfcb445,fade*(1-k));
        }
        if(s.p==3){
            for(int i=0;i<8;i++){
                Vec3 a=radial(r,f,i*PI/8);
                Vec3 last=center.add(a.scale(4.3));
                for(int j=1;j<=22;j++){
                    Vec3 v=center.add(radial(a,Y,PI*j/22).scale(4.3));
                    g.line(last,v,.03,0xffdc7f,fade);last=v;
                }
            }
            g.star(center.add(0,4.3,0),1.5,GOLD,fade);
        }
    }
}
