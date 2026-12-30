"""白垒圣国 W04–W06 · deterministic YZX block models. Python 3.12 + NumPy.
Run west.py [W04 W05 W06] [--out DIR]. y=0 is the walkable ground block.
All boxes are inclusive. No buildings, inventories or jobs are faked in hut reservations.
"""
import argparse
import json
import math
from pathlib import Path
import numpy as np

MATERIALS = """air calcite white_concrete polished_diorite diorite stone_bricks
chiseled_stone_bricks smooth_stone andesite polished_andesite deepslate_tiles
polished_deepslate blue_concrete blue_terracotta light_blue_concrete cyan_terracotta
ochre_froglight gold_block yellow_terracotta yellow_concrete orange_terracotta
white_stained_glass light_blue_stained_glass blue_stained_glass purple_stained_glass
yellow_stained_glass red_stained_glass orange_stained_glass cyan_stained_glass
dark_oak_planks spruce_planks stripped_dark_oak_log red_terracotta nether_bricks
red_nether_bricks polished_blackstone blackstone gray_concrete light_gray_concrete
moss_block green_terracotta flowering_azalea_leaves[persistent=true]
chiseled_quartz_block quartz_pillar sea_lantern smooth_quartz purple_concrete""".split()
(A, C, W, D, IV, S, CH, SS, AND, P, ROOF, DEEP, BLUE, INK, SKY, TEAL, LAMP, GOLD,
 OLD, YEL, OCH, GW, GL, GB, GP, GY, GR, GO, GC, OAK, SP, LOG, RED, NETH, BLOOD,
 BLACK, BAS, GRAY, LGRAY, MOSS, HERB, FLOWER, SEAL, QP, SEA, QUARTZ, PUR) = range(len(MATERIALS))
SPEC = {
    'W04': ('慈悲之手', 173,145,102, (24,377)),
    'W05': ('千圣大教堂', 201,193,148, (217,377)),
    'W06': ('神之遗骸', 281,249,242, (80,24)),
}
Y0 = -6


class Model:
    def __init__(self, code):
        self.code = code
        self.name, self.w, self.d, self.h, self.origin = SPEC[code]
        self.b = np.zeros((self.h, self.d, self.w), np.uint8)
        self.reserves, self.huts, self.routes, self.notes = [], [], [], []

    def box(self, x, X, y, Y, z, Z, mat):
        if X < x or Y < y or Z < z:
            return
        assert 0 <= x <= X < self.w and Y0 <= y <= Y < self.h+Y0 and 0 <= z <= Z < self.d, (x,X,y,Y,z,Z)
        self.b[y-Y0:Y-Y0+1,z:Z+1,x:X+1] = mat

    def at(self, x, y, z, mat):
        assert 0 <= x < self.w and Y0 <= y < self.h+Y0 and 0 <= z < self.d, (x,y,z)
        self.b[y-Y0,z,x] = mat

    def ball(self, p, radii, mat, wall=0, clip=None):
        x,y,z = p
        a,b,c = radii
        x0,y0,z0,X,Y,Z = clip or (0,Y0,0,self.w-1,Y0+self.h-1,self.d-1)
        i,j,k = max(x0,math.ceil(x-a)), max(y0,math.ceil(y-b)), max(z0,math.ceil(z-c))
        I,J,K = min(X,math.floor(x+a)), min(Y,math.floor(y+b)), min(Z,math.floor(z+c))
        if i>I or j>J or k>K:
            return
        v,u,t = np.ogrid[j:J+1,k:K+1,i:I+1]
        m = ((t-x)/a)**2+((v-y)/b)**2+((u-z)/c)**2 <= 1.000001
        if wall and min(radii)>wall:
            m &= ((t-x)/(a-wall))**2+((v-y)/(b-wall))**2+((u-z)/(c-wall))**2 >= 1
        self.b[j-Y0:J-Y0+1,k:K+1,i:I+1][m] = mat

    def tube(self, nodes, mat, clip=None):
        """Sphere/elliptic sweeps, linearly interpolated radii in world axes."""
        for a,b in zip(nodes,nodes[1:]):
            n = math.ceil(max(abs(a[i]-b[i]) for i in range(3)))
            for i in range(n+1):
                t=i/max(1,n)
                q=[u+(v-u)*t for u,v in zip(a,b)]
                self.ball(q[:3], q[3:]*3 if len(q)==4 else q[3:], mat, clip=clip)

    def line(self, nodes, mat, width=0):
        for a,b in zip(nodes,nodes[1:]):
            n=max(abs(u-v) for u,v in zip(a,b))
            for j in range(n+1):
                x,y,z=(round(u+(v-u)*j/max(n,1)) for u,v in zip(a,b))
                self.box(x-width,x+width,y-width,y+width,z-width,z+width,mat)

    def wall(self,x,X,y,Y,z,Z,m,t=1):
        self.box(x,X,y,Y,z,z+t-1,m)
        self.box(x,X,y,Y,Z-t+1,Z,m)
        self.box(x,x+t-1,y,Y,z,Z,m)
        self.box(X-t+1,X,y,Y,z,Z,m)

    def path(self,x,X,z,Z,axis='z',m=SS):
        self.box(x,X,-1,-1,z,Z,S)
        self.box(x,X,0,0,z,Z,m)
        if axis=='z':
            for i in (x,X):
                self.box(i,i,0,0,z,Z,P)
                for j in range(z+3,Z+1,12): self.at(i,0,j,LAMP)
        else:
            for j in (z,Z):
                self.box(x,X,0,0,j,j,P)
                for i in range(x+3,X+1,12): self.at(i,0,j,LAMP)

    def floor(self,x,X,z,Z,y,center,mid):
        self.box(x,X,y-1,y-1,z,Z,S)
        for u in range(x,X+1):
            for v in range(z,Z+1):
                dx,dz=abs(u-center),abs(v-mid)
                m = (D if (dx//3+dz//3)%2 else SS)
                if dx in (6,7): m=BLUE if dx==6 else OLD
                elif dx<6: m=INK if dx==5 else BLUE
                if dx+dz in (3,11,19,27): m = OLD
                if dx==0 and dz%9==0:m=LAMP
                self.at(u,y,v,m)

    def arch(self, axis, center, width, lo, spring, apex, back, front, glass=A, trim=D, border=1):
        """Pointed opening. 'axis' gives the normal to the flank or facade."""
        box=self.box
        def slab(u,a,b,m):
            if axis=='z': box(u,u,a,b,back,front,m)
            else: box(back,front,a,b,u,u,m)
        def curve(d):
            return spring+round((apex-spring)*(max(0,1-(d/(width+.4))**1.35))**.65)
        for offset in range(-width-border,width+border+1):
            u=center+offset
            d=abs(offset)
            if d>width:
                slab(u,lo,curve(width)+border,trim)
                continue
            top=curve(d)
            slab(u,lo,top,glass)
            slab(u,top+1,curve(max(d-1,0))+border,trim)
            if glass and width>=2:
                if d==0 or (width>=5 and d==width//2):
                    slab(u,lo,top-1,trim)
                elif d==width:
                    slab(u,lo,top,GW)
                else:
                    for v in range(lo+1,top,5):
                        slab(u,v,v,GL if (d+v//5)%2 else GY)
                    if d==1:slab(u,spring-1,spring,GP)

    def rose(self,x,y,z,rx,ry,depth,n=12):
        """Ribbed stone rim, deeply inset glass, alternating lancets and an eight-point seal."""
        for i in range(-rx,rx+1):
            for j in range(-ry,ry+1):
                r=math.hypot(i/rx,j/ry)
                if r>1.015:continue
                t=math.atan2(j/ry,i/rx)
                l=abs(math.sin(n*t/2))
                if r>.956: m,d=D,depth
                elif r>.91: m,d=CH if l<.3 else W,depth
                elif r>.868: m,d=OLD,depth-1
                elif r<.18: m,d=(GOLD if r<.052 else (GY if abs(math.cos(4*t))>.5 else GL)),depth
                elif r<.22: m,d=W,depth
                elif l*r*rx*2/n<.52: m,d=C,depth-1
                elif abs(r-(.57+.19*l))<.031 or abs(r-.35)<.023:m,d=OLD,depth-2
                else:
                    m=(GP if r>.56 else GL) if int((t+math.pi)*n/(2*math.pi))%2 else (GB if r>.50 else GC)
                    if abs(r-.48)<.065 and l>.75:m=GY
                    d=1
                self.box(x+i,x+i,y+j,y+j,z,z+max(1,d)-1,m)

    def spike(self,x,z,base,top,r):
        for y in range(base,top+1):
            t=(top-y)/(top-base)
            a=round(r*t)
            for dx in range(-a,a+1):
                dz=min(a,round(1.42*a)-abs(dx))
                if dz<0: continue
                m=OLD if y>=top-2 else (ROOF if abs(dx)==a else BLUE)
                self.box(x+dx,x+dx,y,y,z-dz,z+dz,m)
                if dz>=3 and abs(dx)<a-1:
                    self.box(x+dx,x+dx,y,y,z-dz+2,z+dz-2,A)
                if dx==0 and a>=2:
                    for s in (-1,1): self.at(x,y,z+s*dz,OLD if y%7==0 else INK)
        self.at(x,top,z,GOLD)

    def hut(self,name,lo,hi,anchor,service,blueprint):
        self.reserves.append(dict(name=name,min=lo,max=hi))
        x,y,z=service
        self.reserves.append(dict(name=name+'服务接口',min=[x,y,z],max=[x,y+3,z]))
        self.huts.append(dict(name=name,anchor=anchor,service=service,style='fortress',family=blueprint))
        self.path(lo[0]-3,hi[0]+3,lo[2]-3,hi[2]+3)
        self.box(lo[0]-1,hi[0]+1,-3,-3,lo[2]-1,hi[2]+1,S)
        self.wall(lo[0]-1,hi[0]+1,-2,-2,lo[2]-1,hi[2]+1,S)

    def save(self,out):
        for a in self.reserves:
            x,y,z=a['min']; X,Y,Z=a['max']
            self.box(x,X,y,Y,z,Z,A)
        # Verify planned access points by feet location, with a three-block headroom envelope.
        for x,y,z in self.routes:
            assert self.b[y-Y0-1,z,x] and not self.b[y-Y0:y-Y0+3,z,x].any(), (self.code,x,y,z)
        ids=np.unique(self.b)
        mats=np.array(['minecraft:'+MATERIALS[i] for i in ids])
        remap=np.zeros(len(MATERIALS),np.uint8)
        remap[ids]=np.arange(len(ids))
        n=int(np.count_nonzero(self.b))
        info=dict(code=self.code,name=self.name,entrance=self.routes[0],reserves=self.reserves,
                  size=[self.w,self.d,self.h],ymin=Y0,originXZ=self.origin,huts=self.huts,
                  waypoints=self.routes,notes=self.notes,blockCount=n)
        out.mkdir(parents=True, exist_ok=True)
        np.savez_compressed(out/(self.code+'.npz'),blocks=remap[self.b],palette=mats,ymin=Y0)
        (out/(self.code+'.json')).write_text(json.dumps(info,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
        print(f'{self.code} {self.name}: {n:,} blocks, {len(mats)-1} materials, {len(self.reserves)} reserves',flush=True)


def west_paths(m, last):
    m.path(0,4,8,last)
    m.path(27,31,8,last)
    m.path(0,33,8,11,'x')
    for z in (32,66,99,last-7):
        m.path(0,32,z-2,z+2,'x')



def sweep(m, nodes, mat, clip=None):
    """Cardinal cubic through each joint; rounded interpolating loft."""
    a=np.array([(*p[:3],p[3],p[3],p[3]) if len(p)==4 else p for p in nodes],float)
    s=np.vstack((a[:1],a,a[-1:]))
    out=[a[0]]
    for i in range(len(a)-1):
        p,q,r,t=s[i:i+4]
        n=max(2,math.ceil(np.linalg.norm((r-q)[:3])/3))
        for k in range(1,n+1):
            u=k/n
            out.append(q+(u/2)*((r-p)+u*((2*p-5*q+4*r-t)+u*(3*(q-r)+t-p))))
    m.tube(out,mat,clip)


def promenade(m,points,width=3):
    """Stone garden path with rounded ends. Slopes and raised terraces are independent."""
    for (x,z),(u,v) in zip(points,points[1:]):
        n=max(abs(x-u),abs(z-v))
        for j in range(n+1):
            a=x+round((u-x)*j/n)
            c=z+round((v-z)*j/n)
            for k in range(-width,width+1):
                r=round((width**2-k**2)**.5)
                if 0<=c+k<m.d:
                    m.box(max(0,a-r),min(m.w-1,a+r),-1,0,c+k,c+k,SS)


def abbey_base(m):
    # A single stepped crypt takes the weight of both wrists. The scalloped south
    # skirt rises in folds towards the palms, instead of ending with two round stumps.
    for y in range(-6,20):
        t=max(0,y)/20
        a=45-14*t+2*math.cos(6*t)
        c=35-12*t
        _section(m,86,y,66,a,c,S if y<1 else (IV if y<13 else D),
                 4 if y not in (-1,0,18,19) else 0)
    for side in (-1,1):
        def sx(q):return 86+side*(86-q)
        for j in range(8):
            theta=.13+j*.24
            curve=[]
            for y in (0,4,10,15,19):
                u=1-y/22
                a=31+18*u+math.cos(6*y/20)*2
                c=25+12*u
                angle=theta+.2*u
                curve.append((86+side*a*math.sin(angle),y,66+c*math.cos(angle),2+u*1.6,2,2+u*1.8))
            sweep(m,curve,C if j%3 else D,clip=(0,0,0,172,19,144))
            if j in (1,5):sweep(m,[(x,y,min(z+2,110),1.05) for x,y,z,*_ in curve],OLD)
        for i in range(3):
            u=sx([44,51,54][i])
            z=90+i*7
            m.box(u-3,u+3,-1,3,z-3,z+3,S)
            m.box(u-2,u+2,4,9,z-2,z+2,CH)
            m.box(u-1,u+1,10,15,z-1,z+1,D)
            m.spike(u,z,16,22,2)
            sweep(m,[(u,6,z,2.2),(u+side*2,12,z-5,2),(sx(54+i*8),17,z-13,2),
                     (sx(66+i*7),19,78,2)],C)
        # An outlying arched gable supports the metacarpus from below.
        for z in (52,66,86):
            u=sx(37)
            m.box(u-2,u+2,-1,6,z-2,z+2,S)
            m.box(u-1,u+1,7,13,z-1,z+1,D)
            m.at(u,10,z+2,LAMP)
            for y in (4,11):
                sweep(m,[(u,y,z,1.8),(sx(41),y+5,z,1.7),(sx(51),y+8,z,2.1),
                         (sx(63),18,z,2.3)],W)
            m.spike(u,z,13,19,2)
        for u in (sx(71),sx(101)):
            m.box(u-5,u+5,0,16,90,96,D)
            m.arch('z',u,3,3,10,14,94,96,GB,C)
            m.at(u,11,97,LAMP)
            m.line([(u-6,13,96),(u,18,96),(u+6,13,96)],C,1)


def hand_sculpture(m, sign):
    # Inward-facing thumb in front, index through little finger receding to the north.
    def loft(points,mat,clip=None):
        sweep(m,[(86+sign*(86-x),y,z,*r) for x,y,z,*r in points],mat,clip)
    # A swept saddle, broad across the knuckles with two distinct thenar pads.
    loft([(75,14,66,12,6,16),(61,17,64,13,7,22),(46,23,63,11,9,24),
          (36,30,58,8,9,20)],C)
    loft([(65,17,74,12,5,10),(52,23,77,11,8,12),(43,31,74,7,7,10)],W)
    loft([(67,17,52,9,6,9),(48,24,48,9,8,12),(39,31,43,7,7,9)],IV)
    # Four bent digits. Each has a narrower distal phalanx, a small visible pad and
    # an independent plane of flexion. Their negative spaces also read from the south.
    fingers=[
        [(40,32,45,5.3),(41,41,41,4.4),(42,50,40,3.9),(44,56,41,3.5),(47,61,44,2.85)],
        [(33,32,54,5.4),(30,45,52,4.55),(30,56,52,4.15),(31,66,54,3.7),(33,72,58,3.05)],
        [(31,31,65,5.6),(21,42,65,4.6),(18,51,64,4.1),(18,60,65,3.6),(19,65,68,2.95)],
        [(35,28,75,5.1),(19,32,77,4.05),(11,38,78,3.55),(8,45,78,3.05),(7,50,78,2.55)]]
    for k,curve in enumerate(fingers):
        loft(curve,C)
        # Soft, partial grey crescent on flexing joints, never a cylinder or a ring.
        for j in (1,2):
            x,y,z,r=curve[j]
            loft([(x-1,y+1,z+r*.67,r*.39),(x+1,y,z+r*.76,r*.32),
                  (x+r*.62,y-1,z+r*.39,r*.32)],IV)
        loft([(x+1,y+1,z-.35,r*.8) for x,y,z,r in curve[2:]],W)
        x,y,z,r=curve[-1]
        loft([(x-1,y-1,z+r*.69,r*.43),(x,y,z+r*.69,r*.47)],D)
        root=curve[0]
        loft([(59,16,65,2),(48,21,root[2],2.3),(root[0],root[1]-2,root[2],2.9),
              (curve[1][0],curve[1][1]-1,curve[1][2],2.7)],IV)
    # The scalloped blue chasuble wraps obliquely around the base of the thumb,
    # with gold piping and raised vertical ribs continuing directly into the crypt.
    for y in range(1,25):
        t=y/24
        cx=86+sign*(30+t*9)
        a=17-3*t+max(0,y-18)*.65
        c=25+4*t
        _section(m,cx,y,61,a,c,YEL if y in (5,21,22) else
                 OLD if y in (4,6,20,23) else BLUE if y>=7 else INK,3)
    for j in range(11):
        ang=-.1+math.pi*j/10
        loft([(56-9*t-(17-3*t)*math.sin(ang),y,61+(25+4*t)*math.cos(ang),1.5)
              for y in (2,5,11,16,20) for t in [y/24]],D if j%2 else OLD)
    # Opposed thumb cups the southern arch. Its tip is below the side lancets.
    loft([(47,22,78,8,7,10),(46,29,86,7.3,7.5,8),(52,36,91,6,6,6.5),
          (61,39,91,5,5.5,5.4),(68,39,87,4.1,4.4,4.2)],C)
    loft([(49,25,87,3),(52,33,94,3.2),(60,36,95,2.6),(67,36,90,1.8)],IV)
    loft([(52,38,91,4.1),(61,42,91,3.1),(68,41,87,2.6)],W)
    loft([(63,39,95,1.2),(66,39,93,1.5),(68,39,91,1.4)],D)


def hands():
    m=Model('W04')
    b=m.box
    m.hut('食堂',[5,-2,12],[26,15,25],[20,2,18],[27,1,18],'fundamentals/cook')
    m.hut('医院',[146,-2,12],[167,16,25],[161,2,19],[145,1,19],'fundamentals/hospital')
    m.hut('主厨厨房',[5,-2,42],[26,19,55],[20,1,48],[27,1,48],'craftsmanship/luxury/kitchen')
    abbey_base(m)
    for side in (-1,1):
        hand_sculpture(m,side)
        def sx(x):return 86+side*(86-x)
        # Separate supply and visitor approaches, with no perimeter frame.
        for curve in ([(2,144),(2,133),(12,118),(17,99),(13,88),(2,62),(2,10),(30,10)],
                      [(2,58),(30,58),(30,10)],[(2,28),(30,28)],
                      [(2,39),(30,39)],[(30,58),(28,75),(36,101),(51,118),(72,132),(86,133)],
                      [(40,80),(43,90),(43,99),(37,103)]):
            promenade(m,[(sx(x),z) for x,z in curve],2 if curve[0][0]==2 else 3)
        promenade(m,[(sx(x),z) for x,z in ((18,98),(30,110),(53,115),(67,126))],5)
        for x,z in ((14,123),(29,123),(45,127),(63,131),(10,134)):
            for y in (-2,-1,0):
                _section(m,sx(x),y,z,min(x,14),min(144-z,14),S if y<0 else SS)
        for x,z in ((14,121),(45,128)):
            for r,mat in ((6,OLD),(5,INK),(4,D),(2,SEAL)):
                _section(m,sx(x),0,z,r,r,mat)
        if side==1:
            for y in (-1,0):_section(m,sx(16),y,48,15,12,D if y==0 else S)
            for r,mat in ((10,INK),(9,W),(8,OLD),(7,BLUE),(3,SEAL)):
                _section(m,sx(16),0,48,r,r,mat)
        for x,z,r in ((23,128,4),(15,68,5),(20,80,5),(25,94,6),(30,112,5),(43,116,4),(59,134,4)):
            for y in (-1,0,1):
                _section(m,sx(x),y,z,r+1-y,r+2-y,S if y==-1 else MOSS)
            for u,v in ((-1,1),(1,-2),(2,1)):
                m.ball((sx(x+u),2,z+v),(1.8,1.6,1.8),HERB)
                m.at(sx(x+u),3,z+v,W if v==1 else LAMP)
        u=sx(40)
        b(min(sx(28),sx(43)),max(sx(28),sx(43)),0,0,78,82,S)
        b(min(sx(28),sx(43)),max(sx(28),sx(43)),1,4,78,82,A)
        b(u-4,u+4,0,0,74,83,S)
        for v in (u-4,u+4): b(v,v,1,6,75,76,QP)
        b(u-4,u+4,6,6,74,78,INK)
        b(u-3,u+3,1,2,75,76,OAK)
        b(u-2,u+2,3,4,75,75,GY)
        b(u,u,5,5,76,76,LAMP)
        # Floral paving unifies the lower altar and the side stair landings.
        for x,z in ((55,113),(66,123),(76,130),(38,99),(9,132),(34,133)):
            u=sx(x)
            b(u-1,u+1,-1,1,z-1,z+1,P)
            b(u,u,2,4,z,z,QP)
            m.at(u,5,z,LAMP)
            m.at(u,6,z,OLD)
    promenade(m,[(86,144),(86,121)],8)
    for y in range(-1,1):
        _section(m,86,y,128,33,10,S if y<0 else D)
    for y in range(20):
        z=121-2*y
        r=7+(19-y)//4
        b(86-r,86+r,0,y,z-1,z,S)
        b(86-r,86+r,y,y,z-1,z,D)
        for s in (-1,1):
            b(86+s*r,86+s*r,y+1,y+1,z-1,z,OLD)
    # Carve the sanctuary footprint out of the wrist caps below the full-width floor.
    b(62,110,21,30,42,81,A)
    b(62,110,19,19,42,81,D)
    m.floor(62,110,42,81,20,86,62)
    for x in (61,86,111):
        for z in range(82,123):
            y=(123-z)//2
            b(x-3,x+3,y-1,y,z,z,D)
            b(x-2,x+2,y,y,z,z,SS)
            b(x-3,x+3,y+1,y+4,z,z,A)
            if (z-82)%8==0 or z==122:
                b(x-3,x+3,0,y-1,z,z,S)
            for u in (x-3,x+3):
                b(u,u,y+1,y+1,z,z,OLD if z%5==0 else P)
                if z%10==4: b(u,u,y+1,y+2,z,z,LAMP)
        b(x-4,x+4,-1,0,122,132,S)
        b(x-2,x+2,0,0,122,132,SS)
    for r,mat in ((8,OLD),(7,INK),(5,D),(4,BLUE),(2,OLD),(1,LAMP)):
        _section(m,86,0,132,r,r,mat)
    for i in range(-6,7):
        for x in (-1,1): m.at(86+x*(6-abs(i)),0,132+i,C)
    b(58,114,19,20,80,82,D)
    b(58,114,21,25,80,82,A)
    b(64,108,20,20,79,81,SS)
    # Two-tier cloister and recessed south porch; the high roof rises out of the aisles.
    m.wall(62,110,21,31,42,81,C,2)
    for x in (62,109):
        for z in range(48,80,7):
            m.arch('x',z,2,23,27,29,x,x+1,GL,W)
    for x in (67,76,96,105):
        m.arch('z',x,2,22,27,30,80,81,GY,W)
    m.arch('z',86,4,21,26,31,79,81,A,CH)
    for x in (62,71,81,91,101,110):
        b(x,x,21,33,81,82,D)
        m.at(x,30,83,LAMP)
    for i in range(6):
        m.wall(62+i,110-i,32+i,32+i,42+i,81-i,INK if i==0 else BLUE,2)
    m.wall(72,100,21,43,48,75,C,2)
    for x in (72,99):
        for z in (52,58,64,70):
            m.arch('x',z,2,23,28,31,x,x+1,A,D)
            m.arch('x',z,2,36,39,42,x,x+1,GB,W)
    for x in (72,100):
        for z in (48,55,62,69,75):
            b(x-1,x+1,21,43,z,z,D)
            b(x,x,22,42,z,z,QP)
    for z in (48,74):
        m.arch('z',86,4,21,28,33,z,z+1,A,W)
        for x in (77,95):m.arch('z',x,2,23,30,33,z,z+1,GB,W)
    for y in range(44,63):
        r=round((62-y)*14/18)
        for z in (48,74):b(86-r,86+r,y,y,z,z+1,C)
        for s in (-1,1):
            x=86+s*r
            b(x-1,x+1,y,y,47,76,BLUE)
            for z in (47,54,61,68,76):b(x-1,x+1,y,y,z,z,INK if z!=76 else D)
    b(85,87,62,62,47,76,OLD)
    m.rose(86,44,74,8,8,4,8)
    m.rose(86,44,47,7,7,3,8)
    for x in (73,99):
        b(x-1,x+1,36,44,74,76,W)
        m.spike(x,75,45,56,2)
    for z in range(53,71,4):
        for x in (75,92):b(x,x+5,21,21,z,z,OAK)
    for x in (81,91):
        b(x,x,21,23,76,78,OAK)
        m.at(x,24,77,LAMP)
    for x in (62,71,81,91,101,110):
        b(x,x,22,28,82,82,QP)
        m.at(x,29,82,OLD)
    # Keystones and a warm reveal at the foot of the front arch.
    for x in (82,90):
        m.at(x,26,82,LAMP)
    b(85,87,32,32,81,81,OLD)
    m.at(86,32,82,SEAL)
    m.wall(83,89,59,76,48,54,W,2)
    for z in (48,53):m.arch('z',86,1,65,71,74,z,z+1,A,D)
    for x in (83,88):m.arch('x',51,1,65,71,74,x,x+1,A,D)
    b(85,87,68,71,50,52,OLD)
    b(86,86,72,76,51,51,GOLD)
    b(82,90,76,76,47,55,INK)
    m.spike(86,51,77,94,4)
    m.reserves.append(dict(name='领主救济台操作位',min=[85,21,76],max=[87,24,78]))
    m.routes=[(86,1,144),(86,1,133),(86,21,81),(86,21,77),(86,21,62),(2,1,140),(170,1,140)]
    m.notes=['双掌从褶袍基座向上拢合，病患走地面。中央阶和两条侧阶每两格升一级。',
             '服务接口与救济台留空，预留盒外已铺地面环路。原生小屋、动力及交互另接。']
    return m





def belfry(m, x):
    b=m.box
    z=153
    # Towers occupy the two independent 24-wide strips outside the central rose.
    m.wall(x-11,x+12,1,76,140,165,C,3)
    for y in (1,24,49,76):
        m.wall(x-11,x+12,y,y+1,140,165,D,3)
        m.wall(x-11,x+12,y+2,y+2,140,165,OLD,2)
    for y in (4,29,54):
        for u in (-4,5):
            m.arch('z',x+u,3,y,y+10,y+16,163,165,GB,D)
            for a in (x-11,x+10):
                m.arch('x',z+u-1,3,y,y+10,y+16,a,a+2,GB,D)
        for i in (-9,0,1,10):
            b(x+i,x+i,y-1,y+17,165,166,W)
            m.at(x+i,y+17,167,LAMP)
    for u in (x-10,x+11):
        for v in (141,164):
            b(u-1,u+1,1,79,v-1,v+1,D)
            b(u,u,4,80,v-2,v+2,W)
            for y in (22,47,72,79):
                b(u-1,u+1,y,y,v-1,v+1,CH)
            m.spike(u,v,80,98,2)
    # Narrow lantern, recessed bells and a faceted high slate needle.
    b(x-10,x+11,76,77,142,163,D)
    m.wall(x-7,x+8,78,103,145,160,W,3)
    for v in (145,158):m.arch('z',x,4,81,94,100,v,v+2,A,D)
    for u in (x-7,x+6):m.arch('x',152,4,81,94,100,u,u+2,A,D)
    for u in (x-7,x+8):
        for v in (145,160):b(u-1,u+1,78,105,v-1,v+1,D)
    b(x-8,x+9,103,104,144,161,INK)
    b(x-7,x+8,105,105,145,160,OLD)
    b(x-1,x+1,93,102,151,153,LOG)
    for h,w in ((95,2),(94,3),(93,3),(92,3),(91,4),(90,4),(89,5)):
        m.wall(x-w,x+w,h,h,152-w,152+w,OLD if h!=89 else YEL,2)
    b(x-2,x+2,95,95,150,154,OLD)
    b(x,x,88,94,152,152,OLD)
    m.spike(x,152,106,140,8)
    for u in (x-8,x+8):
        for v in (144,160):m.spike(u,v,105,117,2)
    # South vestibule and entrance to the nave; open stair spirals around a stone core.
    m.arch('z',x,2,1,8,12,162,166,A,CH)
    m.arch('z',x,2,1,8,12,140,142,A,D)
    b(x-2,x+2,1,6,140,166,A)
    for h in (24,49,75):
        b(x-8,x+9,h,h,143,162,SS)
    for h in range(1,76):
        step=(h-1)%48
        t=step%12
        dx,dz=[(-6+t,6),(6,6-t),(6-t,-6),(-6,-6+t)][step//12]
        u,v=x+dx,152+dz
        if step//12%2==0:
            b(u,u,h+1,h+4,v-1,v+1,A)
            b(u,u,h-1,h,v-1,v+1,D)
        else:
            b(u-1,u+1,h+1,h+4,v,v,A)
            b(u-1,u+1,h-1,h,v,v,D)
    b(x-2,x+2,1,75,150,154,S)
    b(x-2,x+2,1,5,150,154,A)


def cathedral():
    m=Model('W05')
    b=m.box
    m.hut('图书馆',[5,-2,15],[26,18,36],[20,1,26],[27,1,26],'education/library')
    west_paths(m,192)
    m.path(0,33,10,14,'x')
    m.path(0,66,42,48,'x')
    m.path(28,172,174,180,'x')
    m.path(86,114,151,192)
    m.path(28,170,12,16,'x')
    m.path(168,172,12,192)
    # Plinth, aisle carpet, foundation grid and mosaic fields.
    m.floor(52,148,24,150,0,100,55)
    for u in (53,83,100,117,147):b(u-1,u+1,-6,-2,24,150,S)
    for v in range(24,151,18):b(52,148,-6,-2,v,v+2,S)
    for x in (63,136):
        b(x-11,x+12,-6,0,140,165,S)
        m.path(x-5,x+5,161,176)
    for s in (-1,1):
        w=100+s*28
        for z in range(39,143,6):
            b(w-4,w+4,0,0,z-1,z+1,INK)
            for i in range(-3,4):
                for j in (-1,1):
                    m.at(w+i,0,z+j,GL if (i+z)%2 else GP)
            m.at(w,0,z,SEA)
        for x in (100+s*15,100+s*38):
            b(x,x,0,0,32,142,OLD)
    # The nave is open. The high gabled roof grows out of the masonry spring line.
    m.wall(53,147,1,64,24,150,C,3)
    for y in (1,27,30,61,63):
        m.wall(53,147,y,y+1,24,150,D,3)
    for y in range(64,101):
        r=round(47*(100-y)/36)
        b(100-r,100+r,y,y,24,26,C)
        b(100-r,100+r,y,y,148,150,C)
        for s in (-1,1):
            u=100+s*r
            b(u-1,u+1,y,y,24,150,BLUE if y%9 else INK)
            b(u-1,u+1,y,y,24,25,D)
            b(u-1,u+1,y,y,149,150,D)
    b(99,101,100,100,24,150,OLD)
    # Cross ribs, clustered piers, high lancets and external flying buttresses.
    for z in range(36,145,18):
        for side in (-1,1):
            def sx(r):return 100+side*r
            x=sx(47)
            b(x-2,x+2,1,64,z-2,z+2,D)
            b(x-3,x+3,1,6,z-3,z+3,S)
            for a in (-2,2):b(x-2,x+2,8,63,z+a,z+a,W)
            u=sx(17)
            b(u-2,u+2,1,5,z-2,z+2,CH)
            b(u-1,u+1,5,45,z-1,z+1,QP)
            b(u-2,u+2,42,45,z-2,z+2,D)
            for a in (-2,2):b(u+a,u+a,4,43,z,z,W)
            # Ribbed inner vault. It touches the sloping roof rather than sealing the upper void.
            m.line([(u,44,z),(sx(13),61,z),(sx(8),73,z),(100,80,z)],D,1)
            m.line([(u,44,z),(sx(29),54,z),(sx(47),61,z)],IV,1)
            for r in range(48):
                h=round(100-36*r/47)
                b(sx(r),sx(r),h-2,h,z-1,z+1,D)
                b(sx(r),sx(r),h,h,z,z,INK)
                b(sx(r),sx(r),h+1,h+1,z,z,ROOF)
            if z<=126:
                v=sx(58)
                b(v-2,v+2,-1,28,z-2,z+2,S)
                b(v-1,v+1,29,37,z-1,z+1,D)
                m.spike(v,z,38,51,2)
                for top in (40,56):
                    m.line([(v,top-22,z),(sx(54),top-9,z),(sx(49),top,z)],C,1)
                for a in (-1,1):
                    m.at(v+a,28,z+2,LAMP)
                for y,spring,apex in ((5,17,24),(33,46,58)):
                    m.arch('x',z+9,5,y,spring,apex,x-1 if side<0 else x-3,x+3 if side<0 else x+1,
                           (GB,GC,GP)[(z//18)%3],W)
                m.arch('x',z+9,6,1,19,28,u-1,u+1,A,D,2)
        b(99,101,79,97,z-1,z+1,CH)
        b(99,101,75,78,z-1,z+1,GY)
        m.at(100,74,z,LAMP)
    # Recessed side chapels at six-block spacing. Two aisles are left behind the reading desks.
    for s in (-1,1):
        x=100+s*37
        b(x-1,x,1,26,39,138,C)
        for j,z in enumerate(range(42,137,6)):
            m.arch('x',z,2,4,15,20,x-1,x,(GB,GP,GC)[j%3],D)
            for k in (-1,1):
                b(x-1,x+1,1,23,z+3*k,z+3*k,D)
            b(x-s*2,x-s*2,1,2,z-1,z+1,LOG)
            m.at(x-s*2,3,z,LAMP)
            m.at(x-s*2,4,z,CH)
        b(x-2,x+2,23,25,39,138,D)
        b(x-1,x+1,26,27,39,138,OLD)
        for z in range(76,136,6):
            if z in (88,106,124): continue
            b(87 if s<0 else 108,92 if s<0 else 113,1,1,z,z,OAK)
            b(87 if s<0 else 108,92 if s<0 else 113,1,2,z+1,z+1,SP)
    # Processional aisles, west service gate, north ambulatory.
    for x in (53,63,83,117,137,147):
        for z in (45,77,124,139):
            if x in (53,147) and z!=45:continue
            b(x-3,x+3,1,6,z-2,z+2,A)
    b(56,86,1,6,42,48,A)
    m.path(27,54,42,48,'x')
    b(60,140,1,5,32,38,A)
    for x in (70,85,115,130):
        m.arch('z',x,5,12,41,56,24,26,GB,W)
    m.rose(100,49,24,12,12,3)
    for j in range(4):
        b(83+j,117-j,1,j+1,43+j,67-j,SS if j%2==0 else D)
    for x in (86,114):
        b(x-1,x+1,5,11,48,50,QP)
        m.spike(x,49,12,19,2)
    b(96,104,5,6,48,50,CH)
    b(95,105,7,7,48,50,OLD)
    b(99,101,8,8,48,50,LAMP)
    # Independent lanceted entrance. The entire rose aperture and its backlighting stay open.
    for depth in range(5):
        w=4+depth
        m.arch('z',100,w,1,17,30+depth,148+depth,151+depth,A,(D,W,OLD,CH,W)[depth],2)
    for s in (-1,1):
        for i in (13,20):
            x=100+s*i
            m.arch('z',x,2,4,22,33,148,150,GB,W)
            for k in (-3,3):b(x+k,x+k,1,36,151,152,D)
            m.spike(x,151,34,42,2)
        m.line([(100+s*22,37,151),(100,42,151)],D,1)
        m.line([(100+s*22,37,152),(100,42,152)],OLD)
    for x in range(-24,25):
        for y in range(-25,26):
            if (x/24)**2+(y/25)**2<=1.0:
                b(x+100,x+100,y+68,y+68,146,155,A)
    m.rose(100,68,151,24,25,5)
    for x in (63,136):belfry(m,x)
    # The entry apron has the same twelve rays as the rose above it.
    for x in range(87,114):
        for z in range(165,192):
            dx,dz=x-100,z-178
            r=math.hypot(dx,dz)
            if r>13.25:continue
            a=math.atan2(dz,dx)
            t=abs(math.sin(6*a))
            color=SS
            if r<12.5:color=D
            if r<10.5:color=INK if t>.46 else BLUE
            if r<3.1 or abs(r-11.5)<.5:color=OLD
            if r<1.1 or (r>8 and r<10 and t<.23):color=LAMP
            m.at(x,0,z,color)
    for side in (-1,1):
        for i in range(6):
            x=100+side*(9+i)
            b(x,x,2,4,153,153,CH)
            b(x,x,5,6,153,153,OLD if i in (0,5) else D)
        for x in (100+side*10,100+side*22):
            b(x,x,1,32,153,153,QP)
            b(x,x,33,34,153,153,OLD)
            m.at(x,33,154,LAMP)
    # Keep the portal, walkway around the apse and named stations clear.
    b(96,104,1,17,142,168,A)
    for x,z in ((72,125),(128,76),(112,140)):
        b(x-2,x+2,1,5,z-2,z+2,A)
        b(x-2,x+2,1,1,z-3,z-3,OAK)
        m.at(x,2,z-3,LAMP)
    m.routes=[(100,1,192),(100,1,144),(72,1,125),(100,1,35),(128,1,76),(100,5,55),(112,1,140),(2,1,188)]
    m.notes=['窗环内为十二辐彩玻璃，封圣铭牌与拨盘留作交互接入。西侧图书馆独立施工。',
             '塔身内缘与前墙相交处留双塔独立体量。外侧支撑拱超出中殿墙线，不占图书馆预留。']
    return m



def _section(m,x,y,z,a,c,mat,wall=0):
    """Horizontal elliptical ring, radii in X/Z."""
    i,j=math.floor(x-a),math.floor(z-c)
    I,J=math.ceil(x+a),math.ceil(z+c)
    v,u=np.ogrid[j:J+1,i:I+1]
    mask=((u-x)/a)**2+((v-z)/c)**2<=1
    if wall and min(a,c)>wall:
        mask &= ((u-x)/(a-wall))**2+((v-z)/(c-wall))**2>=1
    m.b[y-Y0,j:J+1,i:I+1][mask]=mat


def robe(m, sections, colors, flutes, phase=0, width=5, opening=None):
    """Hollow fluted cloth. Vary both the fold depth and its angular drift down the skirt."""
    controls=np.array(sections,float)
    for y in range(sections[0][0],sections[-1][0]+1):
        x,z,a,c,depth=[np.interp(y,controls[:,0],col) for col in controls.T[1:]]
        drift=(y-controls[0,0])/(controls[-1,0]-controls[0,0])
        i,j=max(0,int(x-a-depth-3)),max(0,int(z-c-depth-3))
        u,v=min(m.w,int(x+a+depth+4)),min(m.d,int(z+c+depth+4))
        zz,xx=np.ogrid[j:v,i:u]
        dx,dz=xx-x,zz-z
        theta=np.arctan2(dx/a,dz/c)
        r=np.hypot(dx/a,dz/c)
        phi=theta*flutes+phase+drift*2.4+1.25*np.sin(theta*3+drift*5)
        wave=.65*np.cos(phi)+.2*np.cos(2*phi+.5)+.15*np.cos(3*theta+phase)
        gap=(r-1)*min(a,c)-depth*wave
        mask=(gap<=0)&(gap>=-width)
        if opening:
            radius,shift=opening(y)
            mask&=~((dz>0)&(np.abs(dx-shift)<radius))
        paint=m.b[y-Y0,j:v,i:u]
        paint[mask]=colors[1]
        paint[mask&(wave<-.26)]=colors[0]
        paint[mask&(wave>.27)]=colors[2]


def relief(m):
    """Retain the visible shell and all edge/corner bonds. Do not hollow the plaza."""
    b=m.b
    opaque=(b!=A)&(b!=GY)&(b!=GO)
    for axis in range(3):
        a=np.swapaxes(opaque,0,axis)
        a[1:-1] &= a[:-2] & a[2:]
        a[0]=False
        a[-1]=False
    opaque[:8-Y0]=False
    b[opaque]=A


def nimbus(m):
    # Eclipsed gold and blackstone arcs, keyed to the rear of the hood by tapered spokes.
    def pt(angle,r,z,rad):
        a=math.radians(angle)
        return 140+math.sin(a)*r,164+math.cos(a)*r,z,rad
    for r,z,t,arcs in (
        (68,39,2.5,[(-123,-78),(-71,-25),(-18,11),(19,30),(36,72),(82,125)]),
        (58,34,3.4,[(-119,-48),(-44,3),(8,65),(69,118)]),
        (50,42,1.7,[(-110,-6),(0,29),(38,113)])):
        for lo,hi in arcs:
            arc=[pt(j,r,z,t) for j in range(lo,hi+1)]
            m.tube(arc,BLACK if r==58 else OLD)
            m.tube([pt(j,r,z+t-.25,1.35) for j in range(lo,hi+1)],LAMP if r==50 else YEL)
            for j in (lo+1,hi-1):
                m.ball(pt(j,r,z,0)[:3],(t+.6,t+.6,t+.6),YEL)
    for j in (-109,-90,-62,-41,-10,9,25,46,61,91,108):
        m.tube([pt(j,26,76,3.2),pt(j,51,42,2),pt(j,58,34,1.9),pt(j,68,39,1.5)],OLD)
        m.tube([pt(j,61,40,2),pt(j,68,41,3.3),
                pt(j,70 if abs(j)<25 else (79 if j%2 else 87),42,1.05)],YEL)
        m.ball(pt(j,68,44,0)[:3],(2,2,2),LAMP)


def cowl(m):
    # Hood slumps forward over the heart. The only light in its shadow is a long
    # shard with a short cross-ray, framed by a deep pointed arch of cloth.
    def edge(y):
        return (np.interp(y,[128,145,159,176,189,199,205,214],
                          [30,22,20,21,16,9,0,0]),(y-184)*.085)
    def hood(y):
        return tuple(np.interp(y,controls[:,0],c) for c in controls.T[1:])
    rows=[(129,139,82,46,32,5),(144,139,90,41,37,5),(162,140,96,34,34,4),
          (181,141,95,32,32,4),(196,142,90,29,30,3),(207,143,84,22,23,2),
          (215,144,77,10,12,2),(219,144,75,2,3,1)]
    controls=np.array(rows)
    robe(m,rows,(P,D,C),12,1.8,6,edge)
    # Recessed black lining, open at the bottom. Faceted instead of a flat face.
    for y in range(136,205):
        x,z,a,c,d=hood(y)
        r,f=edge(y)
        for u in range(-int(r)-7,int(r)+8):
            X=round(x+f+u)
            k=round(z+10+abs(u)*.53+(y-161)*.17)
            m.box(X,X,y,y,k-5,k,BLACK if abs(u)>r*.64 else BAS)
    for s in (-1,1):
        border=[]
        for y in range(135,206):
            x,z,a,c,d=hood(y)
            r,f=edge(y)
            u=f+s*r
            k=z+c*math.sqrt(max(0,1-(u/a)**2))
            border.append((x+u,y,k,3.2 if y<190 else 2.7))
        sweep(m,border[::3]+border[-1:],C)
        m.tube([(x-s*1.7,y,z+1.2,1.45) for x,y,z,r in border],OLD)
        m.tube([(x-s*1.9,y,z+2.3,1.1) for x,y,z,r in border],YEL)
        for l in (0,1,2):
            pts=[(143+s*(14+l*3),202,103-l*8,3),(141+s*(25+l*3),180,113-l*9,4),
                 (140+s*(26+l*4),163,117-l*9,3.6),(140+s*(32+l*4),147,113-l*9,4),
                 (140+s*(44+l*5),137,105-l*9,3),(140+s*(55+l*4),125,104-l*9,1.3)]
            sweep(m,pts,W if l==0 else D)
    m.tube([(138,149,114,1.25),(140,172,116,5.7),(142,195,115,1.5)],YEL)
    m.tube([(138,151,115,1.15),(140,172,120,3.3),(142,191,116,1.15)],LAMP)
    m.tube([(126,173,116,1.15),(140,172,119,2.4),(153,173,116,1.2)],LAMP)
    # Shattered, oblique diadem; deliberately unequal blade heights and missing teeth.
    def coronet(q):
        a=math.radians(q)
        return 142+31*math.sin(a),199-5*math.sin(a)+2*math.cos(a),89+31*math.cos(a)
    for lo,hi in ((-146,-85),(-78,-30),(-21,36),(48,119),(129,214)):
        for dy,t,mat in ((1,3.6,OLD),(-2,1.7,YEL),(4,1.6,YEL)):
            m.tube([(u,y+dy,z,t) for u,y,z in map(coronet,range(lo,hi+1,2))],mat)
    for j,h in ((-131,20),(-102,11),(-69,25),(-47,14),(-12,23),(13,12),
                (29,9),(57,21),(83,8),(110,17),(144,14),(187,11)):
        x,y,z=coronet(j)
        dx,dz=(x-142)*.27,(z-89)*.24
        m.tube([(x,y+1,z,3.8),(x+dx*.3,y+h*.38,z+dz*.3,3.15),
                (x+dx,y+h,z+dz,1.15)],YEL)
        m.ball((x+dx*.42,y+1,z+dz*.42),(2.1,2.6,2.1),LAMP)


def god(m):
    nimbus(m)
    # A torn, tapered chasuble above deep indigo pleats. Loops of mantle sweep
    # away from the axial wound onto the two heavy cascades of side cloth.
    def rift(y):
        r=np.interp(y,[0,51,63,76,98,113,125,139,161],[0,0,9,21,29,26,21,0,0])
        return r+2.1*math.sin(y*.61),3*math.sin(y*.34)
    robe(m,[(0,139,79,101,64,9),(22,138,77,86,58,9),(50,139,73,69,53,7),
            (90,140,70,62,47,6),(118,140,69,65,45,4),(132,140,69,57,39,4),
            (144,140,73,35,34,3),(156,140,78,20,21,3)],
         (ROOF,INK,GRAY),25,.8,7,rift)
    for s in (-1,1):
        def x(u):return 140+s*u
        def fold(data,mat):
            sweep(m,[(x(u),y,z,*args) for u,y,z,*args in data],mat)
        robe(m,[(0,x(62),104,38,51,9),(32,x(57),106,32,42,6),
                (54,x(54),100,27,40,6),(68,x(52),93,19,29,6),
                (76,x(49),88,10,21,3),(81,x(48),86,2,4,1)],
             (DEEP,GRAY,P),12,s,6)
        # Long sleeves, with an uneven shoulder line, kink at the elbow and wide hems.
        dh=4 if s>0 else 0
        robe(m,[(0,x(81),74,34,57,9),(22,x(76),70,33,51,9),(55,x(72),73,30,47,8),
                (91,x(69),79,26,37,6),(119+dh,x(62),75,24,33,6),
                (131+dh,x(56),71,22,28,4),(141+dh,x(46),71,18,23,3),
                (150+dh,x(30),72,10,14,2),(155+dh,x(25),72,4,6,1)],
             (DEEP,P,IV),13,s,6)
        for k in range(5):
            d=k*8
            edge=[(18,153-k*6,96+k*2,4),(44,146-k*5+dh,103+k,5.7),
                  (66,134-k*5+dh,101-k,5),(79,115-k*5+dh,92-k*4,4),
                  (89,88-k*6,79-d*.53,3.7),(96,53-k*6,79-d*.7,2.1),
                  (101,23-k*4,85-d,1.4)]
            fold(edge,C if k<2 else D)
            if k==1:
                fold([(u+2,y,z+3,1.85) for u,y,z,_ in edge],OLD)
        for k in range(4):
            fold([(46+k*3,75,94+k*3,3.5),(59+k*5,54,127-4*k,4.4),
                  (64+8*k,32,147-6*k,4),(74+k*8,11,150-k*7,4),
                  (89+k*7,1,143-k*9,2.1)],D if k%2==0 else P)
        # Ragged edges of the rent, old gold showing under flaking ivory ribs.
        seam=[]
        for y in range(59,138):
            r,shift=rift(y)
            z=114+.09*(118-y)-r*r/165
            seam.append((x(r)+shift,y,z,3.1))
        m.tube(seam,OLD)
        m.tube([(u-s*1.5,y,z+1.5,1.5) for u,y,z,_ in seam],YEL)
        for i in range(5):
            h=124-12*i
            u=12+1.7*(4-i)+5*math.sin(i*2+s)
            fold([(59-i,h+3,89,4.3),(45,h+3,106,4.5),(30-i,h-1,117,3.8),
                  (u,h-6,121,1.35)],D if i%2 else C)
        fold([(36,135,110,4.8),(26,126,119,3),(17,120,116,1.6),
              (6,111,116,1.25)],YEL)
    # Bridge two diagonal tips where the top of a fluted sleeve turns back into itself.
    m.at(189,149,87,IV)
    m.at(186,75,85,DEEP)
    cowl(m)
    # An amber reliquary with a lit core, held by two diagonals and a buried rear pin.
    m.tube([(140,104,28,2.2),(140,104,116,2.2)],OLD)
    for y in range(90,122):
        r=round(np.interp(y,[90,105,112,121],[1,12,9,1]))
        for dx in range(-r,r+1):
            reach=round((r-abs(dx))*.65)
            k=120+reach
            m.box(140+dx,140+dx,y,y,119-reach,k,RED if dx<0 else OCH)
            m.at(140+dx,y,k,OLD if abs(dx)>=r-1 else (LAMP if abs(dx)<=r*.5 else YEL))


def wings(m):
    # Three fan-shaped pairs at different depths. Each primary curves away from its
    # leading edge, and is backed in slate to keep its silhouette legible against cloth.
    for side in (-1,1):
        def point(u,y,z,r):return 140+side*u,y,z,r
        def plume(a,b,c,depth,shade,light):
            def layer(dz,scale,mat):
                sweep(m,[point(x,y,z+depth+dz,max(1.18,r*scale))
                         for x,y,z,r in (a,b,c)],mat)
            layer(-1.55,1.14,shade)
            layer(0,1,light)
            layer(1.45,.47,W)
        for k,depth in enumerate((0,9,19)):
            if k==0:
                edge=[(10,47,169,6),(29,56,161,7.6),(41,83,150,6.5),
                      (62,104,136,6),(86,117,126,4),(102,139,122,1.35)]
            elif k==1:
                edge=[(11,43,167,5),(35,52,162,7),(60,67,156,6),
                      (95,70,148,4),(117,81,141,2.9),(129,91,133,1.35)]
            else:
                edge=[(12,40,165,6),(37,41,162,7),(58,34,157,5),
                      (88,34,150,4),(109,43,144,1.4)]
            shade=INK if k==1 else GRAY
            for i in range(9):
                t=i/8
                if k==0:
                    a=(31+37*t,58+46*t,159-22*t,4.8)
                    b=(44+49*t,65+40*t,155-29*t,5.1)
                    c=(61+42*t+24*math.sin(t*math.pi),65+73*t,147-26*t,1.15)
                elif k==1:
                    a=(26+61*t,46+22*t,164-14*t,5.2)
                    b=(50+55*t,41+24*t,160-18*t,5.05)
                    c=(70+59*t+14*math.sin(t*math.pi),34+57*t,151-18*t,1.12)
                else:
                    a=(23+47*t,39-7*t,163-10*t,5)
                    b=(39+55*t,20+8*t,160-15*t,4.6)
                    c=(48+65*t,5+38*t,150-12*t,1.15)
                plume(a,b,c,depth,shade,C if i%3 else D)
            sweep(m,[point(x,y,z+depth,r) for x,y,z,r in edge],C)
            sweep(m,[point(x-2,y+1,z+depth+3,r*.42+.85) for x,y,z,r in edge],OLD)
            sweep(m,[point(x-1,y+1,z+depth+4,r*.36+.75) for x,y,z,r in edge],YEL)
            for i in range(6):
                t=i/5
                if k==0:
                    a=(20+29*t,50+40*t,168-19*t,4.5)
                    b=(29+30*t,52+35*t,165-15*t,4.4)
                    c=(38+30*t,57+30*t,162-14*t,1.1)
                elif k==1:
                    a=(21+34*t,44+20*t,166-6*t,4)
                    b=(32+34*t,42+17*t,164-6*t,4.4)
                    c=(41+35*t,40+18*t,164-7*t,1.1)
                else:
                    a=(19+34*t,39-5*t,166-6*t,4)
                    b=(25+37*t,32-6*t,164-6*t,4.3)
                    c=(32+38*t,26-6*t,163-9*t,1.1)
                plume(a,b,c,depth+4,TEAL,C)


def wolf(m):
    # The sentinel braces both forelegs, with its far hind leg held back. Its spine
    # turns south-west; the long muzzle then projects past the near edge of the ruff.
    def shape(q,mat):
        sweep(m,q,mat,clip=(0,0,0,280,95,248))
    shape([(182,38,152,12,13,12),(171,41,162,16,11,15),(158,42,175,17,16,16),
           (149,44,184,16,19,14),(148,51,188,14,17,13)],D)
    shape([(180,50,149,6),(163,52,161,10),(151,56,176,12),(147,62,184,11)],P)
    shape([(186,44,150,6),(198,33,156,7.5),(206,19,168,7.7),
           (219,12,176,6),(230,17,183,3),(234,23,184,1.25)],D)
    shape([(200,29,156,3),(208,18,165,6),(217,14,172,4),
           (229,17,182,3.5),(234,23,184,1.4)],C)
    def paw(x,z):
        shape([(x+1,4,z-2,4.8,4.3,5),(x-1,3,z+2,5.8,3.6,6)],C)
        for u in (-3,0,3):
            shape([(x+u-1,3,z+4,2.3),(x+u-2,1.6,z+7,2,1.8,2.5)],W)
            m.at(x+u-2,1,z+9,GRAY)
    for s in (-1,1):
        x=178+11*s
        z=151+8*s
        shape([(x-3*s,40,z,10,12,10),(x-4,29,z+5,8,10,8),
               (x+5,16,z-3,4.5,5,4.5),(x+6,10,z-5,3.4),(x+5,4,z-4,3.5)],D)
        paw(x+5,z-3)
        x=148+12*s
        z=189+3*s
        shape([(x,43,z-5,7.5,10,8),(x+1,32,z-3,5.6,8,6),
               (x-1,20,z+1,3.8,5,4),(x-2,8,z+3,3.7),(x-3,4,z+4,4.4)],C)
        shape([(x-2,33,z,4),(x-2,22,z+3,2.7),(x-3,8,z+5,2.5)],W)
        paw(x-3,z+5)
    # Cheek and chest ruff, individually pointed tufts.
    for j in range(-4,5):
        u=j/4
        shape([(148+14*u,55,190-5*u*u,5.1),(147+18*u,45,197-7*u*u,5),
               (146+20*u,30+9*u*u,201-10*u*u,1.15)],C if j%2 else W)
    # Local coordinates across the skull, vertically, and along the nose.
    def pt(u,y,f):
        return 145+.63*u-.777*f,y,191+.777*u+.63*f
    def head(points,mat):
        shape([(*pt(u,y,f),*r) for u,y,f,*r in points],mat)
    head([(0,59,-6,12.5,13,12), (0,63,0,12.8,11.5,12.8),(0,61,9,9,8,9)],D)
    for s in (-1,1):
        head([(s*7,68,-4,6,6,5.5),(s*9,75,-6,4,5,4),
              (s*12,84,-8,1.35)],C)
        head([(s*8,71,.1,3.5),(s*10,76,-2.7,2.2),(s*12,82,-6,1.1)],GRAY)
        for j in range(3):
            head([(s*8,64-j*4,4,4.6),(s*(13+j),60-j*4,-1,4.2),
                  (s*(19+j),53-j*5,-8,1.25)],C if j!=1 else W)
        head([(s*9,62,6,3.7),(s*6,59,13,3.5),(s*4,57,20,2.2)],W)
        head([(s*11,66,6,1.9),(s*8,64,10,2.1),(s*5,63,13,1.3)],BLACK)
        head([(s*8,64,11.5,1.45),(s*7,64,12.1,1.25)],GOLD)
        head([(s*11,68,5,2.3),(s*7,67,10,2.4),(s*4,65,12,1.5)],C)
    head([(0,54,9,6.5,4,6.5),(0,53,20,4.5,2.6,4.5),(0,54,24,3.5,2.5,3.5)],W)
    head([(0,56,9,6,1.5,6),(0,55,19,5.2,1.5,5.2),(0,56,25,4,1.4,4)],BLACK)
    head([(0,62,8,7,5.2,7),(0,59,17,5.4,4.1,5.4),(0,59,25,4,3.8,4)],C)
    head([(0,66,6,4),(0,62,16,3.5),(0,61,23,2.6)],D)
    head([(0,60,25,4.3,3.65,4.3),(0,59,27,3,3,3)],BLACK)


def relic():
    m=Model('W06')
    b=m.box
    for y in range(-6,1):
        _section(m,140,y,108,110+(y+6),98+(y+6),S if y<-1 else P,
                 6 if y<-1 else 0)
        for side in (-1,1):
            _section(m,140+side*80,y,75,38+(y+6),62+y,D if y==0 else S,6 if y<-1 else 0)
    for i in (1,4):
        _section(m,140,0,108,116-i,104-i,OLD if i==1 else BLACK,1.5)
    god(m)
    wings(m)
    wolf(m)
    for s in (-1,1):
        # Overlapping apses around the altar form broad processional terraces;
        # no lines tracing the lot edges, no isolated lanterns.
        for x,z,a,c in ((60,214,41,29),(99,196,32,42),(113,159,18,33)):
            for y in range(-3,0):
                _section(m,140+s*x,y,z,a+y,c+y,S,4 if y < -1 else 0)
            for dr,mat in ((0,DEEP),(2,OLD),(3,P),(6,SS)):
                _section(m,140+s*x,0,z,a-dr,c-dr,mat)
        promenade(m,[(140,230),(140+s*48,235),(140+s*75,241),(140+s*99,235),
                      (140+s*116,215),(140+s*128,185),(140+s*124,143),
                      (140+s*99,138),(140+s*84,138)],4)
        promenade(m,[(140+s*40,235),(140+s*40,247)],5)
        for x,z in ((52,233),(116,211),(122,162),(114,130)):
            u=140+s*x
            b(u-2,u+2,-1,1,z-2,z+2,DEEP)
            b(u-1,u+1,2,4,z-1,z+1,CH)
            b(u-1,u+1,5,5,z-1,z+1,OLD)
            m.at(u,6,z,LAMP)
    promenade(m,[(140,202),(140,232)],24)
    # Processional steps run beside a flat accessible loop, never through the wolf or the fire.
    for y in range(-3,1):
        b(116,164,y,y,215,248,BLACK if y==0 else DEEP)
    for x in (118,123,133,147,157,162):
        b(x,x,0,0,215,248,OLD if x in (123,157) else P)
    for x in (117,161):
        for y in range(1,5):
            b(x,x+2,y,y,222,246-4*y,D)
    for side in (-1,1):
        u=140+side*19
        b(u,u,1,2,215,229,DEEP)
        b(min(u,140),max(u,140),1,2,229,229,DEEP)
        for z in (215,222,229):
            b(u-1,u+1,1,3,z-1,z+1,CH)
            m.at(u,4,z,LAMP)
        for i in range(7):
            x=140+side*(4+i)
            b(x,x,0,0,220+i,220+i,OLD)
    for i in range(3):
        b(137+i,143-i,1+i,1+i,217+i,223-i,OLD if i==2 else BLACK)
    m.ball((140,5,220),(2,2,2),LAMP)
    for x in (138,142):b(x,x,4,6,220,221,GO)
    m.at(140,7,220,GY)
    for s in (-1,1):
        u=140+s*21
        b(u-4,u+4,1,5,231,239,A)
        for u,v in ((60,214),(99,196)):
            x=140+s*u
            for r,mat in ((18,DEEP),(16,OLD),(15,GRAY),(11,BLACK)):
                _section(m,x,0,v,r,r,mat)
            for j in range(8):
                t=math.pi*j/4
                def ray(a,c):
                    return (x+round(a*math.cos(t)+c*math.sin(t)),0,
                            v+round(a*math.sin(t)-c*math.cos(t)))
                m.line([ray(0,0),ray(6,3),ray(15 if j%2==0 else 11,0),
                        ray(6,-3),ray(0,0)],YEL)
            _section(m,x,0,v,3,3,LAMP)
    for px in range(97,104):
        m.at(px,0,247-abs(px-100),OLD)
    m.at(100,0,247,LAMP)
    promenade(m,[(41,98),(41,138)],3)
    b(38,44,1,5,95,142,A)
    b(15,59,1,5,135,141,A)
    relief(m)
    m.routes=[(140,1,248),(140,1,232),(100,1,247),(41,1,235),(41,1,138),(56,1,138)]
    m.notes=['破冠与日轮接于兜帽后，三对翼由狼肩向身后展开。余火和心火使用静态发光块。',
             '向西到金色地灯可仰望心火，西膝设地面步道。神像无内部通路。']
    return m


def verify(m):
    """Optional offline checks. A route passing this test is not a MineColonies AI test."""
    from collections import deque
    b=m.b
    assert b.dtype==np.uint8 and b.shape==(m.h,m.d,m.w) and b.max()<len(MATERIALS)
    for reserve in m.reserves:
        x,y,z=reserve['min']
        X,Y,Z=reserve['max']
        assert not b[y-Y0:Y-Y0+1,z:Z+1,x:X+1].any(), reserve
    # Label nonempty X-runs, unioning only face-adjacent runs in the previous row/layer.
    edges=np.diff(b!=0,axis=2,prepend=False,append=False)
    y,z,u=np.nonzero(edges)
    del edges
    line=y[::2]*m.d+z[::2]
    lo,hi=u[::2],u[1::2]-1
    parent=list(range(len(lo)))

    def root(idx):
        while parent[idx]!=idx:
            parent[idx]=parent[parent[idx]]
            idx=parent[idx]
        return idx

    for axis,step in ((z[::2],1),(y[::2],m.d)):
        prev=(line-step)*m.w
        starts=np.searchsorted(line*m.w+hi,prev+lo)
        stops=np.searchsorted(line*m.w+lo,prev+hi,'right')
        for i in np.flatnonzero((axis>0)&(starts<stops)).tolist():
            for j in range(starts[i],stops[i]):
                parent[root(j)]=root(i)
    assert len({root(i) for i in range(len(parent))})==1, "disconnected components"
    # Test a three-lane route with three air blocks above each supporting surface.
    # Changes in elevation are limited to one block per step.
    foot=(b[:-3]!=0)&(b[1:-2]==0)&(b[2:-1]==0)&(b[3:]==0)
    x,y,z=m.routes[0]
    seen={(x,y-Y0-1,z)}
    queue=deque(seen)
    while queue:
        x,y,z=queue.popleft()
        for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
            i,k=x+dx,z+dz
            if not abs(dz)<=i<m.w-abs(dz) or not abs(dx)<=k<m.d-abs(dx): continue
            for j in (y,y+1,y-1):
                if not 0<=j<len(foot) or (i,j,k) in seen or not foot[j,k,i]:continue
                if not (foot[j,k+dx,i+dz] and foot[j,k-dx,i-dz]):continue
                if j!=y and b[max(y,j)+3,z if j>y else k,x if j>y else i]:continue
                queue.append((i,j,k))
                seen.add((i,j,k))
    extra={'W04':[(2,1,11),(4,1,11),(168,1,11),(170,1,11),(4,1,41),
                  (61,21,81),(111,21,81),(40,1,80),(132,1,80)],
           'W05':[(4,1,14),(2,1,14),(61,1,45),(100,1,127)],
           'W06':[(41,1,98)]}
    targets=m.routes+[a['service'] for a in m.huts]+extra[m.code]
    missing=[(x,y,z) for x,y,z in targets if (x,y-Y0-1,z) not in seen]
    assert not missing, ('unreachable',missing)
    if m.code=='W06':
        for eye in ((140,8,448),(100,2,247)):
            points=np.rint(np.linspace(eye,(140,104,120),1500)).astype(int)
            x,y,z=points[points[:,2]<m.d].T
            hit=np.flatnonzero(b[y-Y0,z,x])
            assert hit.size and y[hit[0]]>=100, ('heart obstructed',eye)
    print('  checked: one component, all reservations empty,',len(targets),'accessible targets')



def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='Check face connectivity, reserves and walking routes')
    parser.add_argument('codes', nargs='*', help='W04 W05 W06 (default all)')
    parser.add_argument('--out', type=Path, default=Path.cwd()/'outputs/sovereign/WondersV3/West')
    args = parser.parse_args()
    if any(p.lower() in ("wondersv2","preview-3") for p in args.out.resolve().parts):
        parser.error("Preserve prior version")
    builders = {'W04': hands, 'W05': cathedral, 'W06': relic}
    for code in args.codes or builders:
        m = builders[code]()
        m.save(args.out)
        if args.check:
            verify(m)
        del m


if __name__ == '__main__':
    main()
