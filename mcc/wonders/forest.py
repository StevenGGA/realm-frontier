"""Build Cui Ting W13-W15 for MCC V3. Python 3.12 + NumPy, no external assets."""
import argparse
import json
from pathlib import Path
from math import ceil, cos, hypot, pi, sin, sqrt

import numpy as np

DEFAULT = Path.cwd() / "outputs/sovereign/WondersV3/Forest"
A, OAK, WOOD, BARK = "air", "oak_planks", "jungle_planks", "jungle_wood"
DARK, GOLD, PALE = "dark_oak_planks", "yellow_terracotta", "birch_planks"
ROCK, COBBLE, OLD = "stone_bricks", "cobblestone", "mossy_stone_bricks"
MOSS, LEAF, DEEP = "moss_block", "green_terracotta", "dark_prismarine"
GLASS, LIME, GLOW = "green_stained_glass", "lime_stained_glass", "shroomlight"
BONE, CALC, IVORY = "bone_block", "calcite", "white_terracotta"
LILAC, PURPLE = "magenta_terracotta", "purple_terracotta"
WATER, ICE = "cyan_stained_glass", "light_blue_stained_glass"
POST = "stripped_jungle_log"


class Build:
    def __init__(self, code, name, size, low, entrance, origin):
        self.w, self.d, h = size
        self.lo, self.hi = low, low + h - 1
        self.b = np.zeros((h, self.d, self.w), dtype=np.uint8)
        self.ids = {A: 0}
        self.info = dict(code=code, name=name, entrance=entrance, reserves=[], notes=[],
                         cityOrigin=origin, sizeXZY=size, ymin=low)

    def id(self, name):
        if not isinstance(name, str):
            return name
        if name not in self.ids:
            assert len(self.ids) < 256
            self.ids[name] = len(self.ids)
        return self.ids[name]

    def view(self, a, b):
        x, y, z = a
        X, Y, Z = b
        return self.b[max(y-self.lo, 0):max(Y-self.lo+1, 0), max(0,z):max(0,Z+1), max(0,x):max(0,X+1)]

    def box(self, a, b, material):
        self.view(a, b)[:] = self.id(material)

    def reserve(self, name, a, b):
        self.info["reserves"].append(dict(name=name, min=a, max=b))

    def points(self, x, y, z, material):
        x, y, z = (np.rint(t).astype(np.int32) for t in np.broadcast_arrays(x,y,z))
        ok = (x>=0)&(x<self.w)&(y>=self.lo)&(y<=self.hi)&(z>=0)&(z<self.d)
        self.b[y[ok]-self.lo,z[ok],x[ok]] = self.id(material) if np.isscalar(material) else material[ok]

    def oval(self, center, radii, material, shell=None, limit=None):
        cx,cy,cz = center
        rx,ry,rz = radii
        lx,ly,lz = (0,self.lo,0)
        hx,hy,hz = self.w-1,self.hi,self.d-1
        if limit:
            (lx,ly,lz),(hx,hy,hz) = limit
        x0,y0,z0 = max(lx,ceil(cx-rx)),max(ly,ceil(cy-ry)),max(lz,ceil(cz-rz))
        x1,y1,z1 = min(hx,int(cx+rx)),min(hy,int(cy+ry)),min(hz,int(cz+rz))
        if x1<x0 or y1<y0 or z1<z0:
            return
        y,z,x = np.ogrid[y0:y1+1,z0:z1+1,x0:x1+1]
        def test(t):
            return ((x-cx)/(rx-t))**2+((y-cy)/(ry-t))**2+((z-cz)/(rz-t))**2 <= 1
        mask = test(0)
        if shell and min(radii)>shell:
            mask &= ~test(shell)
        self.view((x0,y0,z0),(x1,y1,z1))[mask] = self.id(material)

    def tube(self, pts, diam, material, depth=None, limit=None):
        """Piecewise tapered elliptical sweep. Round joints, tiled bounding boxes."""
        p = np.array(pts, float)
        width = np.broadcast_to(diam, (len(p),)) * .5
        thick = width if depth is None else np.broadcast_to(depth, (len(p),)) * .5
        lo,hi = np.array((0,self.lo,0)),np.array((self.w-1,self.hi,self.d-1))
        if limit:
            lo,hi = np.maximum(lo,limit[0]),np.minimum(hi,limit[1])
        for i,(a,b) in enumerate(zip(p,p[1:])):
            diff = b-a
            length = np.linalg.norm(diff)
            if length<.01:
                continue
            t = diff/length
            n = np.array([-t[2],0,t[0]])
            n = n/np.linalg.norm(n) if np.linalg.norm(n)>1.e-6 else np.array([1.,0,0])
            v = np.cross(t,n)
            r0,r1 = width[i:i+2]
            s0,s1 = thick[i:i+2]
            pad = np.ceil(np.abs(n)*max(r0,r1)+np.abs(v)*max(s0,s1)+np.abs(t)*max(min(r0,s0),min(r1,s1))).astype(int)
            start = np.maximum(np.floor(np.minimum(a,b)).astype(int)-pad, lo)
            stop = np.minimum(np.ceil(np.maximum(a,b)).astype(int)+pad, hi)
            x0,y0,z0 = start
            x1,y1,z1 = stop
            if np.any(stop < start):
                continue
            for yb in range(y0,y1+1,12):
                ye = min(y1,yb+11)
                y,z,x = np.ogrid[yb:ye+1,z0:z1+1,x0:x1+1]
                x,y,z = x-a[0],y-a[1],z-a[2]
                def dot(w):
                    return x*w[0]+y*w[1]+z*w[2]
                d = dot(t)
                u = np.clip(d/length,0.,1.)
                r = np.maximum(.8,r0+(r1-r0)*u)
                s = np.maximum(.8,s0+(s1-s0)*u)
                m = (dot(n)/r)**2 + (dot(v)/s)**2 + ((d-u*length)/np.minimum(r,s))**2 <= 1.
                self.view((x0,yb,z0),(x1,ye,z1))[m] = self.id(material)

    def save(self, folder):
        for spec in self.info["reserves"]:
            self.box(spec["min"], spec["max"], A)
        for spec in self.info["reserves"]:
            assert not self.view(spec["min"],spec["max"]).any()
        folder.mkdir(exist_ok=True, parents=True)
        prefix = folder/self.info["code"]
        count = int(np.count_nonzero(self.b))
        self.info["count"] = count
        # bincount converts to native integers; cap its temporary array at four layers.
        totals = sum(np.bincount(self.b[y:y+4].ravel(),minlength=len(self.ids))
                     for y in range(0,len(self.b),4))
        self.info["materialCounts"] = {"minecraft:"+name: int(n) for name,n in
            zip(self.ids,totals) if name!=A and n}
        np.savez_compressed(prefix.with_suffix(".npz"), blocks=self.b,
                            palette=np.array(["minecraft:"+key for key in self.ids]), ymin=self.lo)
        prefix.with_suffix(".json").write_text(json.dumps(self.info, ensure_ascii=False, indent=2)+"\n",
                                               encoding="utf-8")
        print(prefix.name, self.info["name"], self.b.shape, count, "blocks,", len(self.ids)-1, "materials",flush=True)


def path(g, x0,z0,x1,z1, y=0, mat=WOOD, rim=DARK):
    g.box((x0,y-1,z0),(x1,y,z1),rim)
    if z1-z0>x1-x0:
        g.box((x0+1,y,z0),(x1-1,y,z1),mat)
    else:
        g.box((x0,y,z0+1),(x1,y,z1-1),mat)


def courtyards(g, specs):
    # Two forest lanes bow inwards between the actual service pads and the south access.
    # Rock benches follow every turn, avoiding the old free-standing outline rectangle.
    long=g.w>180
    bank(g,g.w//2,g.d//2+3,g.w//2-14,g.d//2-1,-g.lo,-1,4)
    for i,(name, a,b,service) in enumerate(specs):
        x,_,z=a
        X,_,Z=b
        g.reserve(name,a,b)
        sx,_,sz = service
        g.reserve(name+"服务箱", service, (sx,4,sz))
        def mirror(t):
            return t if i==0 else g.w-1-t
        bank(g,(x+X)//2,(z+Z)//2,21,22,5,-1,5+i)
        for y in (0,):
            for u in (x-4,X+1):
                path(g,u,9,u+3,Z+3,y,mat=OAK,rim=OLD)
            path(g,x-4,z-4,X+4,z-1,y,mat=OAK,rim=OLD)
            path(g,x-4,Z+1,X+4,Z+4,y,mat=OAK,rim=OLD)
        route=[(2,8),(2,Z+4),(16,56),(21 if long else 17,83),(14,g.d-32),(2,g.d-5)]
        for u,v in zip(route,route[1:]):
            for h in range(u[1],v[1]+1):
                p=round(np.interp(h,[u[1],v[1]],[u[0],v[0]]))
                t=mirror(p)
                g.box((t-3,-2,h),(t+3,-1,h),OLD)
                g.box((t-2,0,h),(t+2,0,h),OAK)
                if h%13==6 and h>Z+5:
                    bank(g,t,h,9,12,5,-1,h)
                    post(g,mirror(p+3),0,h,3)
        for u in range(2,g.w//2+1):
            v=g.d-5-round((10 if long else 8)*sin(pi*(u-2)/(g.w//2-2)))
            t=mirror(u)
            g.box((t,-2,v-3),(t,-1,v+3),OLD)
            g.box((t,0,v-2),(t,0,v+2),WOOD)
            if u%18==6:
                bank(g,t,v,15,10,4,-1,u)


def leaves(g,c,r,h,seed):
    """Cloud of small permanent leaves with a bright crown and dark understorey."""
    x,y,z=c
    g.oval(c,(r,h,r*.88),LEAF,1.8)
    g.oval((x,y+h*.36,z),(r*.88,h*.85,r*.85),MOSS,1.5)
    for j in range(9):
        a=seed+j*2.4
        p=x+.83*r*cos(a)
        q=z+.75*r*sin(a)
        k=y+sin(a*3)*h*.32
        g.oval((p,k,q),(.4*r,.67*h,.41*r),MOSS if j%4 else "green_concrete",1.55)
        if j%3==0:
            g.oval((p,k+h*.43,q),(.3*r,.38*h,.33*r),"lime_terracotta",1.5)


def woodland(g,x,y,z,h,r,k):
    bank(g,x,z,r+2,r+3,5,-1,k)
    g.oval((x,y,z),(r*.76,3,r*.7),OLD)
    g.oval((x,y+2,z),(r*.65,2.5,r*.65),MOSS)
    g.tube([(x,y,z),(x+2,y+h*.57,z-2),(x-1,y+h,z)], [6,4,2],BARK)
    for j in range(3):
        a=k+2.1*j
        end=x+cos(a)*r*.8,y+h*(.51+.14*j),z+sin(a)*r*.8
        g.tube([(x,y+h*.31,z),end],[3,2],"oak_wood")
        leaves(g,end,r*.72,r*.39,k+j)
    leaves(g,(x-1,y+h,z),r,r*.52,k)
    for j in range(4):
        a=k+.5+j*1.54
        u,v=round(x+r*.75*cos(a)),round(z+r*.66*sin(a))
        g.box((u,y+h-6-j,v),(u,y+h,v),LEAF)
        g.box((u,y+h-7-j,v),(u,y+h-7-j,v),GLOW)


def post(g,x,y,z,h,mat=POST):
    g.box((x,y,z),(x,y+h,z),mat)
    g.box((x,y+h,z),(x,y+h,z),GLOW)
    g.box((x,y+h+1,z),(x,y+h+1,z),DARK)


def disk(g, x,y,z,rx,rz, layers,mat,trim):
    for v in range(-rz,rz+1):
        w = int(rx*sqrt(max(0,1-(v/rz)**2)))
        g.box((x-w,y-layers+1,z+v),(x+w,y,z+v),trim)
        if abs(v)<rz-1 and w>=3:
            g.box((x-w+2,y,z+v),(x+w-2,y,z+v),mat)


def steps(g,c,z0,z1,height,width=5,base=0):
    """Southern approach with two-tread rises, side balustrades and struts."""
    half=width//2
    for j,z in enumerate(range(z0,z1-1,-1)):
        y=base+min(height,j//2)
        g.box((c-half,y-2,z),(c+half,y,z),DARK)
        g.box((c-half,y,z),(c+half,y,z),PALE if j%2==0 else OAK)
        for x in (c-half-1,c+half+1):
            g.box((x,y-2,z),(x,y+1,z),BARK)
            g.box((x,y+1,z),(x,y+1,z),POST)
            if j%8==0:
                g.box((x-1,base-2,z-1),(x+1,base,z+1),OLD)
                post(g,x,base,z,y-base+2)
    return base+height


def bloom(g,center,a,rise,reach,width,curl,layer,k):
    """Swept tepal. A recurved tip, rippling raised edge and flutes share the same parameter grid."""
    t,u=np.mgrid[0:1:196j,-1:1:90j]
    wave=np.sin(np.pi*t)
    half=width*(.09+.89*np.maximum(0,np.sin(np.pi*t**1.25))**.66)
    half*=1+.055*np.sin(16*t+k*.91)
    along=reach*(.13+.87*t**1.25)-curl*.15*t**5
    side=u*half+wave*reach*.06*sin(k)
    x=center[0]+cos(a)*along-sin(a)*side
    z=center[2]+sin(a)*along+cos(a)*side
    top=np.sin(.5*pi*t)*rise
    y=center[1]+top-curl*t**4+wave*(3.9*u*u+1.65*np.cos(2*pi*u+k*.27))
    y+=1.7*np.sin(3*pi*t+5*u+k)*u*u*wave
    if y.max()>104.8:
        y=center[1]+(y-center[1])*(104.8-center[1])/(y.max()-center[1])
    if layer==0:
        mat=np.where(abs(u)>.65,g.id(LEAF),g.id(MOSS))
        mat=np.where(t>.70,g.id("lime_terracotta"),mat)
        edge="green_stained_glass"
    else:
        cm=[("magenta_stained_glass","pink_stained_glass","pink_terracotta"),
            ("magenta_terracotta","pink_stained_glass","white_stained_glass"),
            ("orange_stained_glass","pink_stained_glass","pink_concrete")][layer-1]
        mat=np.where(t<.34,g.id(cm[0]),g.id(cm[1]))
        mat=np.where((t>.72)&(abs(u)>.53),g.id(cm[2]),mat)
        mat=np.where((t<.64)&(abs(u)>.81),g.id("magenta_stained_glass"),mat)
        edge=IVORY if layer==2 else "white_stained_glass"
    for h in (-1,0):
        g.points(x,y+h,z,mat)
    ridge=(abs(u)>.93)|(t>.982)
    vein=(abs(u)<.045)|((abs(u)<.88)&(abs((t-.18*abs(u))*4-np.rint((t-.18*abs(u))*4))<.027))
    g.points(x[ridge],y[ridge],z[ridge],edge)
    g.points(x[vein],np.minimum(y[vein]+.66,105),z[vein],LIME if not layer else "white_stained_glass")


def blossom(g):
    for k in range(10):
        a=pi*(k+.3)/5
        bloom(g,(85,43,65),a,20+4*sin(k),37+5*cos(k*4),10,14,0,k)
    g.oval((85,52,65),(17,13,17),MOSS,2)
    g.oval((85,54,65),(14,11,14),LIME,1.4)
    for k in range(10):
        a=2*pi*k/10+.19
        bloom(g,(85,53,65),a,23-9*sin(a)+4*cos(3*a),55+4*sin(4*a),17,13+4*sin(a),1,k)
    # Tall petals on the north side expose the centre from the southern entrance.
    for k in range(7):
        a=2*pi*k/7-.29
        bloom(g,(85,54,65),a,40-17*sin(a)+2*sin(4*a),41+3*cos(k),16,7,2,k)
    for k in range(7):
        a=2*pi*k/7+.16
        bloom(g,(85,56,65),a,26-9*sin(a),25,9,5,3,k)
    g.oval((85,65,65),(12,11,12),"orange_stained_glass")
    g.oval((85,69,65),(10,8,10),GLOW,2)
    for k in range(17):
        a=k*2*pi/17
        x,z=85+13*cos(a),65+13*sin(a)
        y=80+(k*7)%9-3*sin(a)
        g.tube([(85,63,65),(85+9*cos(a),76,65+9*sin(a)),(x,y,z)],[2.5,2,1.65],GOLD)
        g.oval((x,y,z),(2.15,2.9,2.15),"yellow_stained_glass")
        g.oval((x,y,z),(1.5,2.2,1.5),GLOW)
    for k in range(9):
        a=2*pi*k/9
        xx,zz=round(85+24*cos(a)),round(65+24*sin(a))
        y=38+int(5*cos(3*a))
        g.box((xx,y,zz),(xx,55,zz),LEAF)
        g.tube([(xx,55,zz),(85+13*cos(a),54,65+13*sin(a))],[2,3],MOSS)
        g.oval((xx,y,zz),(1.9,3.1,1.9),"yellow_stained_glass")
        g.oval((xx,y,zz),(1.2,2.4,1.2),GLOW)


def flower():
    g=Build("W13","萤火花冠",(171,151,113),-6,[85,1,150],[24,529])
    courtyards(g,[
        ("花匠",(5,-2,12),(29,29,36),(30,1,25)),
        ("养蜂人",(138,-2,12),(165,29,36),(137,1,26))])
    g.reserve("育苗操作净空",(75,22,63),(95,25,85))
    g.reserve("东侧蜂群飞行净空",(99,22,60),(109,28,78))
    g.reserve("采蜜操作",(96,22,76),(98,25,78))
    g.reserve("装瓶操作",(75,22,90),(77,25,92))
    g.reserve("地面缓存",(65,1,124),(65,4,124))
    # A shallow glass brook, stepped banks and radial root buttresses.
    for x in range(0,171):
        z=round(90+9*sin(x/18)+5*cos(x/9))
        g.box((x,-3,z-8),(x,-2,z+8),OLD)
        g.box((x,-1,z-7),(x,-1,z+7),WATER)
        g.box((x,-1,z+1),(x,-1,z+3),ICE)
        for v in (z-8,z+8):
            g.box((x,-1,v),(x,0,v),MOSS)
    disk(g,85,0,75,22,25,4,MOSS,OLD)
    for k in range(7):
        a=2*pi*k/7
        g.tube([(85,8,77),(85+18*cos(a),3,76+18*sin(a)),(85+35*cos(a),-2,76+32*sin(a))],
               [8,5,2],BARK)
    path(g,80,130,90,150,mat=PALE)
    path(g,63,140,107,147,mat=OAK)
    path(g,29,124,65,128)
    path(g,29,37,33,128)
    path(g,135,37,139,145)
    for k,(x,z,h,r) in enumerate([(45,54,19,9),(43,73,13,6),(124,50,24,10),(123,93,17,8),
            (53,110,10,6),(118,120,12,7),(48,23,18,8),(94,25,22,9)]):
        woodland(g,x,0,z,h,r,k)
    for side in (-1,1):
        for k in range(4):
            bloom(g,(81,27,71),(.2+.52*k)+(pi if side<0 else 0),16+3*sin(k),33+4*k,8,9,0,k)
    stem=    stem=[(85,-4,78),(79,18,75),(84,37,66),(85,55,65)]
    g.tube(stem,[18,14,11,8],LEAF)
    g.tube(stem,[12,8,5,2],A)
    g.tube(stem,[4,4,3,2],GLOW)
    for j in range(10):
        angle=j*pi/5
        line=[]
        for k,(x,y,z) in enumerate(stem):
            r=(8.6,6.5,5,3.6)[k]
            line.append((x+r*cos(angle+k*.36),y,z+r*sin(angle+k*.36)))
        g.tube(line,[3,2,2,1.8],GLASS if j%2 else MOSS)
    for x,z in [(71,63),(72,84),(91,60),(98,83)]:
        g.tube([(79,14,75),(x,20,z),(x,28,z),(83,37,66)],[5,3,3,4],BARK)
    for tip in [(54,27,94),(119,36,92)]:
        g.tube([(79,18,75),tip],[20,3],LEAF,depth=2)
        g.tube([(79,19,75),(tip[0],tip[1]+1,tip[2])],[3,1.5],LIME)
    disk(g,85,21,70,24,29,2,OAK,DARK)
    disk(g,85,21,70,19,24,1,WOOD,PALE)
    for x in (69,101):
        steps(g,x,144,96,21)
        path(g,x-3,88,x+3,96,21)
        for u in [x-3,x+3]:
            g.box((u,22,89),(u,22,96),POST)
        path(g,min(85,x)-3,86,max(85,x)+3,92,21,PALE,DARK)
        g.box((min(x,85)-3,22,84),(max(x,85)+3,25,94),A)
        g.tube([(83,6,78),(x,14,91),(x,19,96)],[5,3,3],BARK)
    for ang in np.linspace(0,2*pi,360):
        x,z=round(85+23.4*cos(ang)),round(70+28.4*sin(ang))
        if x>=98 and 59<=z<=79 or z>=84 and (66<=x<=72 or 98<=x<=104):
            continue
        g.box((x,22,z),(x,22,z),POST)
    for x,z in [(67,61),(69,56),(73,52),(80,47),(88,47),(96,51),(64,71),(67,80)]:
        g.box((x-1,22,z-1),(x+1,22,z+1),WOOD)
        g.box((x,23,z),(x,23,z),MOSS)
        g.box((x,24,z),(x,24,z),LILAC)
    g.box((98,22,60),(98,24,75),"lime_stained_glass")
    blossom(g)
    g.box((74,18,84),(74,18,84),LEAF)
    g.info["notes"]=["花茎穿工作台处用侧撑让出净高四格。双梯上端补连廊衔接椭圆台。",
        "玻璃示意溪面，蜂箱、缓存与装瓶设备由外部安装。两地面职业屋另挂。"]
    return g

def smooth(pts, widths, detail=5):
    """Hermite segments through every design knot, with interpolated diameter."""
    p=np.column_stack((pts,widths)).astype(float)
    tangent=np.gradient(p,axis=0)
    u=np.arange(detail)[:,None]/detail
    segments=[a+(b-a)*u**2*(3-2*u)+tangent[i]*u*(1-u)**2-tangent[i+1]*u**2*(1-u)
              for i,(a,b) in enumerate(zip(p,p[1:]))]
    c=np.vstack(segments+[p[-1]])
    return c[:,:3],c[:,3]


def sapling(g,x,y,z,h,r):
    """A compact stationary canopy. Moss replaces ticking or decaying leaves."""
    g.tube([(x,y,z),(x,y+h*.63,z),(x+1,y+h,z)], [3.2,2.7,1.7],BARK)
    for i in range(4):
        a=1.8*i+x*.4
        tip=(x+cos(a)*r*.7,y+h-2+(i%2),z+sin(a)*r*.7)
        g.tube([(x,y+h*.52,z),tip],[2.5,1.5],POST)
        g.oval(tip,(r*.72,r*.44,r*.71),LEAF)
        g.oval((tip[0],tip[1]+1,tip[2]),(r*.68,r*.44,r*.68),MOSS)
    g.oval((x+1,y+h+1,z),(r*.72,r*.56,r*.75),MOSS)


def animal_gate(g, x,z,label):
    for u in (x-2,x+2):
        g.box((u,0,z),(u,5,z),BARK)
        g.box((u,4,z),(u,4,z),GLOW)
    g.box((x-3,5,z),(x+3,5,z),DARK)
    g.box((x-1,6,z),(x+1,6,z),LEAF)
    g.reserve(label,(x-1,1,z),(x+1,4,z))


def paddock(g,x0,z0,x1,z1,index):
    name=["西湾","中湾","东湾"][index]
    cx=(x0+x1)//2
    # Cross-pen access remains level. The northern knolls have one-block contours.
    g.box((x0,-2,z0),(x1,-1,z1),OLD)
    g.box((x0,0,z0),(x1,0,z1),MOSS)
    tx,tz=cx+(-6 if index!=2 else 6),z0+15
    for i in range(1,6):
        disk(g,tx,i,tz,10-i,13-i,1,MOSS,LEAF)
    sapling(g,tx,5,tz,10+index,5)
    for d in (-1,1):
        px=cx+d*8
        z=z1-13
        if d==(1 if index!=2 else -1):
            disk(g,px,0,z,5,8,1,WATER,COBBLE)
            disk(g,px,0,z,3,5,1,ICE,WATER)
        else:
            for i in range(3):
                g.box((px-1,1,z+i),(px+1,1+(i==1),z+i),"hay_block")
    for x in (x0,x1):
        g.box((x,1,z0),(x,2,z1),GLASS)
        g.box((x,2,z0),(x,2,z1),OAK)
        for z in range(z0,z1+1,5):
            g.box((x,1,z),(x,3,z),BARK)
    for z in (z0,z1):
        g.box((x0,1,z),(x1,1,z),GLASS)
        g.box((x0,2,z),(x1,2,z),OAK)
        for x in range(x0,x1+1,5):
            g.box((x,1,z),(x,3,z),BARK)
    for x in (cx-2,cx+2):
        g.box((x,0,z1),(x,2,z1+5),POST)
    path(g,cx-1,z1-6,cx+1,z1+8,mat=PALE,rim=OAK)
    animal_gate(g,cx,z1,name+"内门")
    animal_gate(g,cx,z1+5,name+"外门")


def skeleton(g):
    spine=[(96,70,28),(104,98,65),(116,111,105),(125,83,146)]
    knots=np.array(spine)
    limit=((47,0,22),(173,111,152))
    g.tube(spine,[10,14,12,9],BONE,depth=7,limit=limit)
    g.tube([(x,y-3,z) for x,y,z in spine],[4,6,6,3],IVORY,limit=limit)
    for k in range(9):
        z=32+14*k
        x,y=(float(np.interp(z,knots[:,2],axis)) for axis in knots[:,:2].T)
        g.oval((x,y,z),(8,5,5),CALC,limit=limit)
        g.oval((x,y+3,z),(6,3,4),OLD if k%3==1 else BONE,limit=limit)
        for side in (-1,1):
            # Fit only the outermost joint to C01. Keep a separate, rooted bone foot.
            end=round(np.clip(x-56,48,53)) if side<0 else min(172,x+56)
            reach=abs(end-x)
            pts=[(x,y,z)]
            for dx,dy,dz in [(9,0,0),(30,14,2),(49,44,5),(56,62,8)]:
                pts.append((x+side*min(dx,reach-(56-dx)*.55),y-dy,min(151,z+dz)))
            pts[-1]=(end,y-62,min(151,z+8))
            pts.extend([(end-.8*side,max(5,(y-62)*.52),min(150,z+7)),(end,1,min(150,z+8))])
            pts,w=smooth(pts,[10,9,7.6,6.4,4.6,4.2,7],4)
            g.tube(pts,w,BONE,limit=limit)
            g.tube(pts+[0,0,1.3],w*.6,IVORY,limit=limit)
            g.tube(pts+[0,1,0],w*.68,CALC,limit=limit)
            # Moss caps and a narrow hanging runner at occasional joints.
            if (k+side)%3!=0:
                g.tube(pts[3:10]+[0,2,0], [3,3,3,2.9,2.6,2,1.6],MOSS,limit=limit)
                base=pts[9]+[0,0,2]
                g.tube([base,base+[0,-6-k%4,0]],[1.9,1.6],LEAF)
                g.oval(base+[0,-7-k%4,0],(1.4,1.7,1.4),GLOW)
            for j in (3,11):
                g.oval(pts[j],(3.7,3.4,3),CALC,limit=limit)
            u,v=round(end),min(z+8,150)
            disk(g,u,1,v,4,4,3,OLD,COBBLE)
            g.oval((u,2,v),(2.7,3,2.7),BONE)
            g.oval((u,0,v),(2.9,6.5,2.9),OLD)
    # Lichen on the exposed spinal ridge, saplings anchored in the weathered joints.
    for k in range(9):
        z=32+14*k
        x,y=(float(np.interp(z,knots[:,2],axis)) for axis in knots[:,:2].T)
        for s in (-1,1):
            end=round(np.clip(x-56,48,53)) if s<0 else min(172,x+56)
            px,pz=round(end),min(150,z+8)
            g.oval((px,2,pz),(8,6,7),OLD)
            g.oval((px,5,pz),(7,5,6),MOSS)
            for t in (-1,1):
                g.tube([(px,13,pz),(px+s*4,5,pz+4*t),(px+s*9,-1,pz+9*t)],[4,4,2],BARK)
            if (k+s)%3==0 or s>0 and k%2:
                a=x+s*(27+5*(k%2))
                b=min(100,y-12)
                leaves(g,(a,b,z+3),10+k%4,7,k+2*s)
                for j in range(3):
                    xx,zz=round(a+j*3*s),round(z+7)
                    v=round(b-9-j*4)
                    g.box((xx,v,zz),(xx,round(b),zz),LEAF)
                    g.box((xx,v-1,zz),(xx,v,zz),GLOW)
            if k in (1,3,5,7):
                g.tube([(px,3,pz),(px+3*s,18,pz+4),(px+6*s,37+k,pz+2)],[6,4,2.5],POST)
                leaves(g,(px+6*s,37+k,pz+2),10,7,k)
        if k in (0,2,4,6,8):
            leaves(g,(x,min(104,y+3),z),11,6,k)
    for i,(x,z,h,r) in enumerate([(176,48,32,12),(176,78,53,15),(175,107,39,14),(174,137,24,10),
            (44,55,43,13),(44,95,24,11),(48,116,16,9),(128,24,37,12),(143,19,55,15),
            (91,22,32,12),(72,22,45,12)]):
        woodland(g,x,0,z,h,r,i)


def hall():
    g=Build("W14","万兽圣庭",(221,197,120),-7,[110,1,196],[244,529])
    courtyards(g,[("牧羊人",(5,-2,12),(29,16,31),(30,1,21)),
                  ("养牛人",(186,-2,12),(215,15,31),(185,1,22))])
    # Outer ring, culverts and three independent feeding approaches.
    for x in (34,186):
        g.box((x-3,-4,37),(x+3,-3,185),DEEP)
        g.box((x-2,-2,37),(x+2,-2,185),WATER)
        path(g,x-3,32,x+3,192,mat=OAK)
    path(g,31,185,189,190,mat=OAK)
    bank(g,110,153,76,35,6,-1,8)
    path(g,31,124,189,131,mat=ROCK,rim=OLD)
    path(g,31,32,189,36,mat=OAK)
    disk(g,110,-1,84,77,64,2,OLD,COBBLE)
    for x in (85,133):
        path(g,x-1,37,x+2,124)
    for x in (65,109,154):
        path(g,x-2,96 if x==109 else 120,x+2,143)
    for i,rect in enumerate([(49,45,83,115),(89,38,130,90),(137,45,171,115)]):
        paddock(g,*rect,i)
    skeleton(g)
    for x in (66,109,154):
        z=90 if x==109 else 115
        g.box((x-1,1,z-8),(x+1,4,131),A)
    g.box((31,1,126),(189,4,128),A)
    # Quarantine airlock. Portals stay clear for the separately installed gate machinery.
    g.box((53,-2,144),(77,0,171),OLD)
    g.box((54,0,145),(76,0,170),OAK)
    for x in (53,77):
        g.box((x,1,144),(x,3,171),GLASS)
        g.box((x,4,144),(x,4,171),BARK)
        for z in (144,150,157,164,171):
            post(g,x,0,z,5)
    for z in (144,171):
        g.box((53,1,z),(77,3,z),BARK)
        g.box((53,4,z),(77,4,z),OAK)
        animal_gate(g,65,z,"检疫南门" if z==171 else "检疫北门")
    path(g,63,131,67,191,mat=PALE)
    g.reserve("检疫缓冲",(63,1,155),(67,4,159))
    # Veterinary canopy: timber bents, moss ridgeline, and a central receiving aisle.
    g.box((141,-2,148),(162,0,169),ROCK)
    g.box((142,0,149),(161,0,168),PALE)
    for z in (148,155,162,169):
        for x in (141,162):
            g.box((x,1,z),(x,7,z),BARK)
            g.tube([(x,5,z),(152,11,z)],[2,1.8],POST)
        g.box((141,7,z),(162,7,z),WOOD)
    for x in range(140,164):
        y=12-int(abs(x-151.5)*.42)
        g.box((x,y-1,147),(x,y,170),DARK if x%5==0 else LEAF)
        if x%5:
            g.box((x,y,147),(x,y,170),MOSS)
    for x in [144,158]:
        g.box((x,1,152),(x+2,1,164),WOOD)
        g.box((x,2,153),(x+2,2,163),IVORY)
    g.reserve("兽医操作",(149,1,155),(153,4,161))
    path(g,149,130,153,191,mat=PALE)
    # Ceremonial deck and fenced terraces either side of the visitors' approach.
    g.box((94,5,144),(126,6,166),DARK)
    g.box((95,6,145),(125,6,165),OAK)
    for x in (95,102,110,118,125):
        for z in (145,155,165):
            g.box((x-1,-2,z-1),(x+1,4,z+1),OLD)
    for x in (94,126):
        g.box((x,7,144),(x,7,166),POST)
        for z in (144,151,159,166):
            post(g,x,6,z,3)
    for z in (144,166):
        for x in (94,114):
            g.box((x,7,z),(x+12,7,z),POST)
    disk(g,110,6,154,10,9,1,WOOD,IVORY)
    disk(g,110,6,154,6,5,1,LILAC,GOLD)
    disk(g,110,6,154,4,3,1,PALE,IVORY)
    path(g,106,178,114,196,mat=OAK)
    steps(g,110,180,166,6)
    for j in range(15):
        y=min(6,j//2)
        path(g,108,130+j,112,130+j,y,PALE,OAK)
        for x in (107,113):
            g.box((x,y-2,130+j),(x,y+1,130+j),BARK)
    for side in (-1,1):
        for i in range(4):
            x=110+side*(19+i*2)
            g.box((x-1,-1,148),(x+1,1+i,165),DARK)
            g.box((x-1,1+i,148),(x+1,1+i,165),WOOD)
    g.reserve("缔约礼台",(108,7,151),(112,10,157))
    g.info["notes"]=["九对兽肋按外框收肩，末对脚落z150。栖地三湾和检疫各留双门，门体与联锁另装，安装前禁止放兽。",
        "玻璃代排水。两座职业屋另挂，兽医、缔约为操作净空。"]
    return g


# W15 control sections: base elevation, x, z, exterior width, depth.
TREE = np.array([[-20,220,200,132,138],[0,220,200,140,140],[55,212,192,114,110],
                 [115,194,180,92,90],[185,210,169,80,78],[245,244,156,66,64],
                 [300,267,150,44,40],[330,282,158,22,20]],float)
DECKS = [(145,270,261,30,25),(310,290,155,30,25),(250,310,242,25,22)]
CROWN = ((26,183,22),(414,420,380))


def section(y):
    return tuple(np.interp(y,TREE[:,0],v) for v in TREE[:,1:].T)


def bank(g, x, z, rx, rz, depth, y=-1, seed=0, mat=MOSS):
    """Torn bank with a two-layer walkable crust and a stepped rock skirt."""
    X,Z=np.meshgrid(np.arange(max(0,x-rx-4),min(g.w,x+rx+5)),
                    np.arange(max(0,z-rz-4),min(g.d,z+rz+5)))
    a,b=(X-x)/rx,(Z-z)/rz
    wave=.041*np.sin(9*a+4*b+seed)+.044*np.cos(6*b-7*a)+.03*np.sin(X*.74+Z*.43)
    r=np.hypot(a,b)+wave
    bottom=np.maximum(g.lo, y-np.rint(depth*np.clip(1.15-r,0,1)**.42).astype(int))
    for i in range(0,depth+1):
        cut=(r<=1)&(y-i>=bottom)
        if i>1:
            cut&=(r>.87)
        surface=np.where(r>.946,g.id(OLD),g.id(mat)) if i==0 else g.id(COBBLE if i>2 else OLD)
        g.points(X[cut],y-i,Z[cut],surface[cut] if i==0 else surface)


def root_system(g):
    # A single irregular living hill, part rock shelf, part interwoven roots.
    z,x=np.ogrid[:g.d,:g.w]
    dx,dz=x-216,z-197
    ang=np.arctan2(dz,dx)
    r=np.hypot(dx/184,dz/168)
    contour=r+.055*np.cos(7*ang+.4)+.044*np.sin(5*ang+r*2)+.027*np.cos(16*ang+3*r)
    contour+=.018*np.sin(x*.22+z*.16)*np.cos(z*.17)
    valid=(contour<1)&(x>5)&(x<435)&(z>6)&(z<393)
    floor=np.maximum(-20,np.rint(-21+10*r**3)).astype(int)
    top=np.rint(57*np.maximum(0,1.04-contour)**1.7+2.1*np.sin(dx*.076)*np.cos(dz*.1)-9*r**4).astype(int)
    top=np.minimum(50,top)
    # Graded clearing around the guardian. The ceremonial stair stays at grade.
    clearing=np.clip((np.hypot((x-220)/42,(z-308)/38)-1)*2,0,1)
    top=np.rint(top*clearing).astype(int)
    for y in range(-20,51):
        crust=(top>=y)&(floor<=y)&valid&((top-y<=3)|(y-floor<2)|(contour>.935))
        mat=np.where(top==y,g.id(MOSS),np.where(top-y<=2,g.id(LEAF),g.id("deepslate_tiles")))
        mat[(top==y)&(np.sin(z*.37)+np.cos(x*.27)>1.34)]=g.id(OLD)
        g.b[y-g.lo][crust]=mat[crust]
    ends=[(20,-8,105),(75,-12,24),(208,-20,20),(398,-10,60),
          (421,-8,202),(351,-16,380),(75,-12,355)]
    limits=((9,-20,7),(434,156,390))
    for i,end in enumerate(ends):
        p=np.array(end,float)
        vec=p-[220,0,200]
        vec[1]=0
        n=vec/np.linalg.norm(vec)
        side=np.array([-n[2],0,n[0]])
        pts=[]
        for u,h,w in [(0,118+i%3*12,-15),(.15,88,6),(.29,50,17),(.47,28,0),
                      (.63,17,-15),(.79,6,9),(1,end[1],0)]:
            pts.append(np.array([210+10*u,h,181+19*u])+vec*u+side*w*(-1)**i)
        curve,width=smooth(pts,[16,27,35,31,23,13,3],4)
        g.tube(curve,width,BARK,depth=width*.72,limit=limits)
        for s in (-1,1):
            off=curve+width[:,None]*(side*.33*s+np.array([0,.18,0]))
            g.tube(off,width*.24,"oak_wood" if s==1 else "stripped_jungle_wood",limit=limits)
            fork=curve[15]
            arm=[fork,fork+side*21*s+n*11+[0,-7,0],fork+side*36*s+n*37+[0,-20,0],
                 fork+side*63*s+n*47+[0,-32,0]]
            q,diam=smooth(arm,[12,11,7,2])
            g.tube(q,diam,"oak_wood",limit=limits)
            g.tube(q+diam[:,None]*[0,.4,0],diam*.32,MOSS,limit=limits)
        g.tube(curve+width[:,None]*[0,.315,0],width*.48,MOSS,depth=width*.18,limit=limits)
    bank(g,220,320,47,47,13,-1)
    bank(g,220,365,35,35,9,0)
    bank(g,220,358,40,39,7,0,5)
    for x,z,h,r in [(111,292,30,14),(318,267,32,18),(341,228,25,17),(306,297,23,11),
                    (131,250,36,20),(147,315,18,9),(68,178,19,10),(296,110,34,19)]:
        sapling(g,x,int(top[z,x])-1,z,h,r)


def trunk(g):
    # Ring per height, hollow elliptical trunk with fluted grain and climbing moss.
    for y in range(-20,331):
        cx,cz,w,d=section(y)
        r,s=w/2,d/2
        wall=9-5*(y+20)/350
        x0,x1=int(cx-r),ceil(cx+r)
        z0,z1=int(cz-s),ceil(cz+s)
        z,x=np.ogrid[z0:z1+1,x0:x1+1]
        dx,dz=x-cx,z-cz
        u=np.arctan2(dz/s,dx/r)
        bend=u+.045*np.sin(y*.042+u*5)+.065*np.sin(y*.014+u*3)
        groove=np.sin(23*bend+1.1*np.sin(u*5+y*.034))
        shape=np.sqrt((dx/r)**2+(dz/s)**2)
        inside=(dx/(r-wall))**2+(dz/(s-wall))**2 < 1
        band=(shape<=1)&~inside
        mat=np.full(band.shape,g.id(BARK),np.uint8)
        mat[groove<-.55]=g.id("dark_oak_wood")
        mat[(groove>.5) & (np.sin(7*bend)<.65)]=g.id("oak_wood")
        mat[(groove>.87) & (np.cos(y*.035+bend*6)<.52)]=g.id("stripped_jungle_wood")
        moss=(np.sin(8*bend+y*.016)+.52*np.sin(15*bend+y*.047)+.22*np.sin(y*.13+4*bend))
        mat[(moss>1.17)&(shape>.9)] = g.id(LEAF)
        mat[(moss>1.32)&(shape>.94)] = g.id(MOSS)
        row=g.b[y-g.lo,z0:z1+1,x0:x1+1]
        row[band]=mat[band]
        row[inside]=0
    for i in range(14):
        ridges=[]
        for y in range(0,301,12):
            x,z,w,d=section(y)
            a=2*pi*i/14+y*.0015+.06*sin(y*.03+i)
            ridges.append((x+w*.49*cos(a),y,z+d*.49*sin(a)))
        g.tube(ridges,np.linspace(7,2,len(ridges)),["oak_wood",BARK,"dark_oak_wood"][i%3])


# Interpenetrating crown lobes. Each row is (x,y,z, radius x,y,z); the surface is
# extracted from the whole union, so no inaccessible pile of nested solid crowns.
LOBES = [
    (178,372,165,82,45,65),(213,364,208,64,42,65),(149,350,225,85,48,72),
    (152,331,100,82,40,61),(241,323,101,79,52,70),(299,321,199,77,42,67),
    (110,299,203,76,44,86),(118,294,283,54,42,53),(222,311,294,81,44,58),
    (259,292,256,61,42,75),(336,284,238,67,43,50),(321,279,120,68,45,68),
    (221,281,160,92,55,84),(197,270,72,58,29,43),(81,258,119,57,35,56),
    (113,246,275,74,38,52),(180,232,261,61,31,57),(185,236,117,66,38,57),
    (279,244,222,80,33,57),(345,225,198,48,39,72),(135,215,185,68,34,49),
    (252,209,114,68,32,41),(289,229,302,43,26,44),(87,294,320,35,24,34),
    (247,364,293,36,29,36),(318,306,80,38,30,49),(368,276,201,43,29,45),
    (164,405,116,34,14,33),(253,257,333,36,26,33),(75,228,154,45,22,54),
]


def crown(g):
    rng=np.random.default_rng(125158)
    low=150
    cover=np.zeros((g.hi-low+1,g.d,g.w),bool)
    def cloud(cx,cy,cz,rx,ry,rz):
        # Offset volume lobes, nested scales down to twig-sized tufts.
        x0,x1=max(11,int(cx-rx)),min(430,ceil(cx+rx))
        z0,z1=max(10,int(cz-rz)),min(390,ceil(cz+rz))
        y0,y1=max(low,int(cy-ry)),min(420,ceil(cy+ry))
        if x0>x1 or z0>z1 or y0>y1:
            return
        y,z,x=np.ogrid[y0:y1+1,z0:z1+1,x0:x1+1]
        cover[y0-low:y1-low+1,z0:z1+1,x0:x1+1] |= ((x-cx)/rx)**2+((y-cy)/ry)**2+((z-cz)/rz)**2<=1
    for cx,cy,cz,rx,ry,rz in LOBES:
        cloud(cx,cy,cz,rx,ry,rz)
        for j in range(26):
            a=j*2.39996+cx
            b=rng.uniform(-.93,.96)
            q=sqrt(1-b*b)
            r=rng.uniform(.16,.34)
            x=cx+rx*.91*q*cos(a)
            z=cz+rz*.91*q*sin(a)
            y=cy+ry*b
            if x<20 or x>420 or z<20 or z>380 or y>413:
                continue
            cloud(x,y,z,r*rx,r*ry*1.12,r*rz)
            for _ in range(5):
                u=rng.uniform(0,2*pi)
                f=r*rng.uniform(.28,.62)
                clx=x+rx*r*cos(u)*.92
                clz=z+rz*r*sin(u)*.92
                cloud(clx,y+ry*r*rng.uniform(-.56,.56),clz,f*rx,f*ry,f*rz)
    # Wind shelves: scoop between layers before skinning, never saw a flat profile
    # across the entire tree. Deep side notches retain individual low shelves.
    z,x=np.ogrid[:g.d,:g.w]
    wave=np.sin(x*.055+z*.027)*5+np.sin(z*.071-x*.026)*4+np.sin(z*.156+x*.138)*2
    heart=228+wave+31*np.exp(-((x-207)/76)**2)+14*np.sin(z*.036+x*.016)
    for j,row in enumerate(cover):
        y=j+low
        row[y<heart]=False
        left=(x<169+wave*1.45)&(np.abs(y-(255+wave+.155*(x-113)))<np.maximum(5,22-.12*x))
        right=(x>290+wave)&(np.abs(y-(267+wave-.18*(x-362)))<10+.11*(x-290))
        side=(z>257+wave)&(np.abs(y-(285-.24*(z-254)+wave))<7+.12*(z-260))
        upper=(x<174+wave)&(abs(y-(318+.21*(x-106)+wave))<30-.18*x)
        north=(z<118-wave)&(abs(y-(330+.26*(z-140)+wave))<26-.19*z)
        row[left|right|side|upper|north]=False
        row[(x<135)&(abs(y-276-.28*(x-74)-wave*.33)<(134-x)*.32)]=False
        row[(z<159)&(abs(y-306+.14*(z-113)-wave*.6)<(160-z)*.24)]=False
        if y>328:
            # A crown swept westward with a tall summit and sloping eastern shoulder.
            row[(x>256)&(y>398-.445*(x-235)+wave)]=False
            row[(z>239)&(y>390-.6*(z-242)+wave)]=False
    # Narrow broken tiers supported by their own low-hanging lateral branches.
    supports=[
      (129,(77,190,246),41,15,39),
      (152,(153,219,324),38,14,33),
      (121,(157,174,282),25,10,23),
      (137,(127,210,92),32,12,41),
      (138,(207,184,59),35,14,33),
      (158,(284,215,89),44,16,35),
      (166,(359,237,147),49,17,35),
      (113,(334,169,224),38,14,31),
      (166,(329,229,293),35,17,38),
      (158,(219,211,327),36,13,34),
      (181,(69,231,169),40,15,44),
      (146,(297,185,199),25,11,30),
    ]
    for i,(h,(cx,cy,cz),rx,ry,rz) in enumerate(supports):
        tx,tz,_,_=section(h)
        start=np.array([tx,h,tz])
        end=np.array([cx,cy,cz])
        vec=end-start
        across=np.array([vec[2],0,-vec[0]])/hypot(vec[0],vec[2])
        elbow=start+vec*.42+across*16*(-1)**i-[0,8+5*(i%3),0]
        joint=start+vec*.73+[0,7,0]
        p,d=smooth([start,elbow,joint,end],[19,15,9,3],4)
        g.tube(p,d,BARK)
        g.tube(p+d[:,None]*[0,.37,0],d*.28,"oak_wood")
        g.tube(p+d[:,None]*[0,.45,0],d*.18,MOSS)
        cloud(cx,cy,cz,rx,ry,rz)
        for k in range(15):
            a=2.4*k+i
            px=cx+.77*rx*cos(a)
            pz=cz+.75*rz*sin(a)
            py=cy+ry*.4*sin(4*a)
            cloud(px,py,pz,rx*.44,ry*.7,rz*.45)
            for j in range(4):
                u=j*pi*.5
                cloud(px+rx*.37*cos(u),py+ry*rng.uniform(-.7,.7),pz+rz*.36*sin(u),
                      rx*.21,ry*.39,rz*.22)
            if k in (0,4,8):
                g.tube([joint,(px,py,pz)],[6.5,2],BARK)
    for tip in [(280,382,300),(362,322,48),(169,414,110),(254,394,292),(365,333,91),
                (242,405,284),(184,401,166),(114,341,289),(55,278,138),(376,330,167)]:
        cx,cy,cz=tip
        for k in range(5):
            cloud(cx+8*cos(1.7*k),cy-3+3*sin(k),cz+7*sin(1.7*k),10,6,8)
    # The two camera rays meet in a natural hollow. Stage clearances precede bark and bridges.
    z,x=np.ogrid[:g.d,:g.w]
    for y in range(150,421):
        row=cover[y-low]
        for px,py,pz,rx,rz in DECKS:
            if py-6<=y<=py+30:
                row[((x-px)/(rx+2))**2+((z-pz)/(rz+2))**2<1]=False
        front=(x-312)**2+(y-374)**2
        iso=(x-312-.5*(z-150))**2+(y-374-.47*(z-150))**2
        # Clear residual twigs across the halo, retaining the separate moon cradle.
        if y>344:
            g.b[y-g.lo][(front<31**2)&(z>170)]=0
        vista=(x-312+.204*(z-150))**2+(y-374+.804*(z-150))**2
        row[((front < (33+2*np.sin(z*.11))**2) & (z>111))|((iso<35**2)&(z>120))
            |((vista<(28-.033*(z-150))**2)&(z>172))]=False
    # Extract a mottled, perforated 1-2 voxel skin. The understory is deep teal,
    # with warm chartreuse sun-facing flecks. No decaying leaves or block entities.
    mats=np.array([g.id(t) for t in ["cyan_terracotta","warped_wart_block","green_concrete",
                                      LEAF,MOSS,"lime_terracotta","lime_concrete"]],np.uint8)
    vines=[]
    for j,row in enumerate(cover):
        if not row.any():
            continue
        y=j+low
        up=cover[j+1] if j+1<len(cover) else np.zeros_like(row)
        dn=cover[j-1] if j else np.zeros_like(row)
        # The 18-neighbour shell closes diagonal cracks without solidifying the canopy.
        across=up&dn&row
        interior=across&np.roll(across,1,0)&np.roll(across,-1,0)
        interior&=np.roll(across,1,1)&np.roll(across,-1,1)
        interior&=np.roll(row,(1,1),(0,1))&np.roll(row,(-1,-1),(0,1))
        mask=row&~interior
        z,x=np.nonzero(mask)
        noise=(np.sin(.138*x+.09*y-.09*z)+np.sin(.07*x-.19*y+.14*z)
               +np.cos(.26*x+.07*y+.21*z)+.7*np.cos(.49*x-.43*y+.36*z))
        micro=rng.random(len(x))
        brightness=(~up[z,x])*1.35-(~dn[z,x])*.95+(y-270)/180
        tint=np.clip(np.floor(3.75+noise*.61+brightness+micro*.76-.44).astype(int),0,6)
        holes=(micro<.021)&(noise<.42)
        ids=mats[tint]
        ids[holes]=0
        ids[micro>.9985]=g.id("pearlescent_froglight")
        ids[(noise>2.3)&(micro>.93)]=g.id("pink_terracotta")
        g.b[y-g.lo,z,x]=ids
        # Pick real underside contacts for hanging foliage instead of floating vines.
        indices=np.flatnonzero((~dn[z,x])&~holes&(micro<.0078))
        vines.extend((int(x[i]),y,int(z[i])) for i in indices)
    del cover
    for x,y,z in vines:
        if y<179 or y>352 or z<40:
            continue
        if any(abs(px-x)<rx+6 and abs(pz-z)<rz+6 and abs(y-py)<65 for px,py,pz,rx,rz in DECKS):
            continue
        length=int(rng.integers(9,45))
        end=max(136,y-length)
        if g.b[end-g.lo:y-g.lo,z,x].any():
            continue
        g.box((x,end,z),(x,y,z),LEAF)
        for i in range(y-1,end,-3):
            side=1 if (x+i)%2 else -1
            g.box((x+side,i-1,z),(x+side,i,z),MOSS)
        if length>23 and (x+z)%4==0:
            g.oval((x,end,z),(1.65,2.1,1.65),"yellow_stained_glass")
            g.oval((x,end,z),(1,1.25,1),GLOW)


def branches(g):
    ends=[(32,260,83),(78,304,345),(362,322,48),(414,285,218),(280,382,300),(166,420,109)]
    for i,(end,y0,diam) in enumerate(zip(ends,[185,220,255,220,292,255],[38,34,30,26,22,18])):
        x0,z0,w,d=section(y0)
        start=np.array([x0,y0,z0])
        vector=np.array(end)-start
        side=np.array([-vector[2],0,vector[0]])/hypot(vector[0],vector[2])
        along=np.array([side[2],0,-side[0]])
        p=[start+t*vector+[0,lift,0] for t,lift in zip([0,.4,.7,1],[0,18,10,0])]
        curve,diameters=smooth(p,[diam,diam*.65,diam*.35,2],7)
        g.tube(curve,diameters,BARK,limit=CROWN)
        for sign in [-1,1]:
            ridge=curve+diameters[:,None]*(sign*side*.38+np.array([0,.22,0]))
            g.tube(ridge,diameters*.22,"oak_wood" if sign<0 else "stripped_jungle_wood",limit=CROWN)
        g.tube(curve+diameters[:,None]*[0,.42,0],diameters*.26,MOSS,limit=CROWN)
        for j,(u,length,lift) in enumerate([(.43,35,15),(.68,25,25)]):
            idx=int(round(np.interp(u,[0,.4,.7,1],[0,7,14,21])))
            fork=curve[idx]
            for sign in (-1,1):
                b=fork+side*sign*length+[0,lift,0]
                b[1]=min(417,b[1])
                d2=diameters[idx]*.55
                second=[fork,(fork+b)/2+[0,5,0],b]
                g.tube(second,[d2,d2*.75,2],"oak_wood",limit=CROWN)
                for tip in (-1,1):
                    v=b+(side*sign*.72+along*tip*.69)*(16+((i+j+tip)%9))+[0,10+tip*4,0]
                    v[1]=min(v[1],401)
                    g.tube([b,v],[d2*.55,2],BARK,limit=CROWN)
    # Independent boughs carry each soil terrace, leaving the open sky above it.
    for i,(x,y,z,rx,rz) in enumerate(DECKS):
        ax,az,_,_=section(y-47)
        g.tube([(ax,y-47,az),((x+ax)/2,y-15,(z+az)/2),(x,y-5,z)],[16,13,9],BARK)
        for k in range(5):
            a=k*2*pi/5
            g.tube([(x,y-9,z),(x+rx*.84*cos(a),y-4,z+rz*.84*sin(a))],[7,3],"oak_wood")
        disk(g,x,y-3,z,rx,rz,2,WOOD,BARK)
        disk(g,x,y,z,rx,rz,3,MOSS,POST)
        for k in range(360):
            a=k*pi/180
            u,v=round(x+(rx-1)*cos(a)),round(z+(rz-1)*sin(a))
            g.box((u,y+1,v),(u,y+1,v),BARK)
        for k in range(4):
            a=.68+k*pi/2
            sx,sz=round(x+rx*.68*cos(a)),round(z+rz*.67*sin(a))
            if i==1 and k==1:
                sx,sz=301,174  # The westbound bridge crosses the original root.
            sapling(g,sx,y,sz,12+(k*5+i)%8,6)
        disk(g,x,y,z,9,8,1,OAK,OLD)


def stag(g):
    """A cream guardian in three-quarter profile, one foreleg lifted above the clearing."""
    tan="stripped_oak_wood"
    light="birch_planks"
    shade="stripped_spruce_wood"
    coal="black_terracotta"
    # A tucked waist, deeper chest, powerful hindquarters and a sweeping throat.
    g.oval((210,25,294),(12,12,10),tan)
    g.oval((222,26,301),(17,10,11),tan)
    g.oval((232,27,308),(9,13,10),light)
    g.tube([(207,23,294),(221,21,303),(234,25,311)],[10,9,11],IVORY)
    g.tube([(205,33,294),(219,34,301),(232,36,307)],[9,8,8],shade)
    g.tube([(205,30,291),(198,31,285),(195,36,281)],[5,5,2],IVORY)
    for x,z,sign in [(205,296,-1),(214,288,1)]:
        path=[(x,26,z),(x+2,18,z+2),(x-3,10,z-1),(x+2*sign-2,2,z+1)]
        g.tube(path,[9,6,3.5,2.5],tan)
        g.oval((path[-1][0],1,z+2),(2.4,1.6,2.7),coal)
    g.tube([(226,28,313),(225,17,314),(227,9,314),(226,2,316)],[7,4,3,2.6],light)
    g.oval((226,1,317),(2,1.4,2.6),coal)
    g.tube([(237,29,309),(237,20,311),(244,16,317),(242,10,319)],[6,4.4,3.3,2.5],light)
    g.oval((242,9,319),(2,2,2),coal)
    g.tube([(232,31,308),(236,42,315),(236,54,321)],[15,11,8],tan)
    g.tube([(234,25,315),(236,39,322),(236,51,325)],[8,6,4],IVORY)
    for k in range(4):
        g.tube([(231,43-k*3,319),(229-k,39-k*4,321)],[4,1.9],IVORY)
    for k in range(11):
        x=204+k*2
        y=26+3*sin(k*4)+k%3
        z=304+(x-209)*.56
        g.oval((x,y,z),(1.35,1.25,1.25),IVORY)
    # Cheeks, narrow bridge, alert ears and the glint below the brow.
    g.oval((236,55,322),(7.2,8,6.3),light)
    g.tube([(236,55,325),(233,51,331)],[9,6],IVORY)
    g.oval((233,51,333),(3.3,1.9,1.7),coal)
    for side in (-1,1):
        x=236+side*5
        g.oval((x,56,326),(1.55,1.8,1.55),coal)
        g.box((x,57,327),(x,57,327),GLOW)
        g.tube([(x,58,322),(236+side*14,64,317)],[4,1.8],tan)
        g.tube([(x,58,324),(236+side*13,63,319)],[2.4,1.6],LILAC)
        # Forks are staggered vertically; endpoints carry tiny glass buds.
        base=236
        shape=[(4,60,321),(8,66,319),(17,69,316),(26,74,316),(29,82,317)]
        def horn(points, diam):
            pts=[(base+side*x,y,z) for x,y,z in points]
            g.tube(pts,diam,CALC)
            x,y,z=pts[-1]
            g.oval((x,y,z),(1.45,1.8,1.45),"pink_stained_glass")
            g.box((x,y,z),(x,y,z),GLOW)
        horn(shape,[4.2,3.7,3,2.3,1.8])
        horn([(9,66,319),(8,73,318),(3,79,315)],[3,2.3,1.8])
        horn([(16,69,316),(15,76,313),(19,85,311)],[3,2.5,1.7])
        horn([(26,74,316),(31,76,313),(33,79,311)],[2.7,2,1.7])
        horn([(15,76,313),(12,80,311),(10,85,309)],[2.3,1.8,1.6])
    g.tube([(230,43,317),(236,39,323),(242,43,317)],2.4,GOLD)
    g.oval((236,38,324),(2,3,1.7),"cyan_stained_glass")
    g.oval((236,38,324),(1,2,1),GLOW)


def moon(g):
    g.tube([(280,330,158),(294,343,152),(312,349,150)],[8,5,4],"oak_wood")
    g.oval((312,374,150),(24,24,24),"white_stained_glass",3)
    # A narrow luminous quartz crescent on the shell, leaving the centre dim.
    y,z,x=np.ogrid[-24:25,-24:25,-24:25]
    d=x*x+y*y+z*z
    shell=(d<=24**2)&(d>21**2)
    region=g.view((288,350,126),(336,398,174))
    region[shell & (x<0) & ((x-5)**2+(y-3)**2>22**2)]=g.id("quartz_block")
    region[shell & (x<0) & (abs(z)<2)]=g.id("sea_lantern")


def traverse(g, *routes):
    # Rasterise stairs as overlapping five-wide treads. Build the rail first,
    # then reopen the headroom inside every bend, including the elevated deck mouths.
    points=[]
    for route in routes:
        for (x,y,z),(X,Y,Z) in zip(route,route[1:]):
            n=max(abs(X-x),abs(Y-y),abs(Z-z),1)
            for i in range(n):
                points.append((round(x+i*(X-x)/n),round(y+i*(Y-y)/n),round(z+i*(Z-z)/n)))
        points.append(route[-1])
    for x,y,z in points:
        g.box((x-3,y-2,z-3),(x+3,y+1,z+3),BARK)
    for x,y,z in sorted(points,key=lambda t:t[1]):
        g.box((x-2,y+1,z-2),(x+2,y+4,z+2),A)
        g.box((x-2,y,z-2),(x+2,y,z+2),OAK if y%16 else PALE)
    for i,(x,y,z) in enumerate(points):
        if i%6==0:
            g.box((x,y-2,z),(x,y-2,z),GLOW)


def stairs_in_tree(g):
    # Tune the angular rate to meet each terrace along a radial, level landing.
    # This keeps the bridges from crossing the preceding turns of the spiral.
    turns=[]
    angle=2.25
    for y in range(3,311):
        x,z,w,d=section(y)
        wall=9-5*(y+20)/350
        r,s=w/2-wall-6,d/2-wall-6
        for j in range(3 if y%16==0 else 1):
            if turns:
                angle+=2.35/hypot(r*sin(angle),s*cos(angle))
            turns.append((angle,y,x,z,w,d,r,s,j))
    goals=[v[0] for v in turns if v[1] in (3,270,290,310)]
    a=2.4+ceil((goals[1]-2.4)/(2*pi))*2*pi
    targets=[2.25,a,a+2*pi-2.4,a+4*pi-2.4+pi/2]
    walk=[]
    exits={}
    for raw,y,x,z,w,d,r,s,j in turns:
        angle=np.interp(raw,goals,targets)
        px,pz=round(x+r*cos(angle)),round(z+s*sin(angle))
        walk.append((px,y,pz))
        if j==0 and y%16==0:
            g.tube([(px,y-2,pz),(x+w*.46*cos(angle),y-4,z+d*.46*sin(angle))],[4,3],BARK)
            g.oval((px,y-3,pz),(4,1.5,4),POST)
        if y in (270,290,310):
            exits[y]=walk[-1]
    # Form the union before placing the rails, so a landing cannot wall off the stairs.
    spokes=[[exits[y],(x,y,z)] for x,y,z,_,_ in DECKS]
    traverse(g,walk,[(197,3,355),(181,3,355),(181,3,253),walk[0]],*spokes,
             [(145,270,261),(173,270,242),(220,280,207),(285,290,180),(310,290,155)],
             [(310,290,155),(307,290,180),(270,310,218),(270,310,242)])
    return [walk[0],*exits.values()]


def terrace(g):
    # The southern visitor balcony frames the deer, with a separate west path into the tree.
    g.box((190,1,340),(250,3,400),OLD)
    g.box((192,3,342),(248,3,398),WOOD)
    for x in (190,250):
        for z in range(340,401,6):
            g.box((x-1,-3,z-1),(x+1,2,z+1),ROCK)
        g.box((x,4,340),(x,4,400),BARK)
    for z in (340,400):
        g.box((190,4,z),(250,4,z),BARK)
    for r,mat in [(22,OLD),(20,PALE),(18,OAK),(13,LEAF),(11,MOSS),(7,IVORY)]:
        disk(g,220,3,368,r,r,1,mat,mat)
    for x in [199,208,232,241]:
        g.box((x,3,342),(x,3,397),POST)
    g.box((215,-2,394),(225,4,400),A)
    for j in range(7):
        y=j//2
        g.box((215,-1,400-j),(225,y,400-j),PALE if j%2 else OAK)
        for x in (215,225):
            g.box((x,0,400-j),(x,y+1,400-j),BARK)


def lunar_sightline(g):
    # A funnel of light towards the authored ground camera (220,12,600).
    # Protect the third forest floor, its railing and approach at all times.
    for z in range(174,389):
        f=(z-150)/450
        cx,cy=312-92*f,374-362*f
        r=(1-f)*25.4
        x0,x1=int(cx-r-1),int(cx+r+2)
        y0,y1=int(cy-r-1),int(cy+r+2)
        y,x=np.ogrid[y0:y1,x0:x1]
        aperture=(x-cx)**2+(y-cy)**2<=r*r
        if 207<=z<=268:
            aperture&=~((y>=305)&(y<=312)&(x<=296))
        if 176<=z<=218:
            aperture&=~((y>=286)&(y<=311)&(x<=316))
        g.b[y0-g.lo:y1-g.lo,z,x0:x1][aperture]=0


def prune(g):
    """Drop any detached detail fragments after clearance cuts. Run lengths keep memory bounded."""
    from array import array
    parent=array('I')
    volume=array('I')
    depth,width=g.b.shape[1:]
    def runs(layer):
        z,x=np.nonzero(np.diff(np.pad(layer!=0,((0,0),(1,1))),axis=1))
        return zip(z[::2].tolist(),x[::2].tolist(),x[1::2].tolist())
    def root(i):
        while parent[i]!=i:
            parent[i]=parent[parent[i]]
            i=parent[i]
        return i
    prev=[[] for _ in range(depth)]
    for layer in g.b:
        curr=[[] for _ in range(depth)]
        for z,x,x1 in runs(layer):
            i=len(parent)
            parent.append(i)
            volume.append(x1-x)
            curr[z].append((x,x1,i))
            for line in (prev[z],curr[z-1] if z else ()):
                for u,u1,j in line:
                    if u>=x1:
                        break
                    if u1<=x:
                        continue
                    a,b=root(i),root(j)
                    if a==b:
                        continue
                    if volume[b]>volume[a]:
                        a,b=b,a
                    parent[b]=a
                    volume[a]+=volume[b]
        prev=curr
    core=volume.index(max(volume))
    i=0
    for layer in g.b:
        for z,x,x1 in runs(layer):
            if root(i)!=core:
                layer[z,x:x1]=0
            i+=1
    assert np.count_nonzero(g.b)==volume[core]


def crown_report(g):
    ids=np.zeros(256,bool)
    mats=[MOSS,LEAF,"green_concrete","lime_terracotta","lime_concrete","warped_wart_block","cyan_terracotta"]
    for material in mats:
        ids[g.id(material)]=True
    top=np.zeros((g.d,g.w),bool)
    front=np.zeros((g.hi-150+1,g.w),bool)
    for i in range(len(front)):
        leaf=ids[g.b[i+150-g.lo]]
        top |= leaf
        front[i]=leaf.any(axis=0)
    x=np.flatnonzero(top.any(axis=0))
    # Also report a dense cross-section to exclude a few vines from height claims.
    full=np.flatnonzero(front.sum(axis=1)>=g.w*.30)
    ratio=round(float(100*top.mean()),2)
    g.info["crown"]=dict(projection=int(top.sum()),width=int(x[-1]-x[0]+1),coveragePct=ratio,
                         denseBottom=int(full[0]+150),denseTop=int(full[-1]+150),
                         denseRows=int(len(full)),denseHeightPct=round(100*len(full)/len(g.b),2),
                         materials=mats)
    print("Canopy",g.info["crown"],flush=True)


def world_tree():
    g=Build("W15","世界树",(441,401,441),-20,[220,1,400],[24,24])
    root_system(g)
    trunk(g)
    branches(g)
    crown(g)
    stag(g)
    moon(g)
    terrace(g)
    anchors=stairs_in_tree(g)
    g.info["spiral"]=anchors
    lunar_sightline(g)
    prune(g)
    crown_report(g)
    g.info["notes"]=["主世界超高版，最高枝420、根底-20。地坪以上需再预留428格。",
        "南根坛西口通树腹，螺旋步道在270、290、310层分出三座林台。枝冠用永久苔藓与陶瓦，月光仅沿弧边。",
        "第三层同尺寸林台西移20格至(250,310,242)，避开南面低视角月窗，原观景点仍在台面。",
        "神鹿、树月为静态实体。无职业屋，无触发器和强载；高空通行仍需现场验收。"]
    return g


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=DEFAULT)
    parser.add_argument("codes", nargs="*")
    args=parser.parse_args()
    if any(part.lower()=="wondersv2" for part in args.out.resolve().parts):
        parser.error("The V2 archive is read-only. Choose a V3 output directory.")
    builders={"W13":flower, "W14":hall, "W15":world_tree}
    for key in args.codes or builders:
        builders[key]().save(args.out)


if __name__=="__main__":
    main()
