"""MCC V3 W10-W12. Deterministic, no game instance, assets or network needed.
Run with Python 3.12 and numpy: python sand.py [W10 W11 W12] [--out DIR].
Coordinates in this file are inclusive (east, height above grade, south).
"""
import argparse
from collections import deque
import gc
import json
from math import ceil, cos, floor, pi, sin, sqrt
from pathlib import Path

import numpy as np

OUTPUT = Path.cwd() / "outputs/sovereign/WondersV3/Sand"
MATERIALS = """air sandstone smooth_sandstone cut_sandstone chiseled_sandstone
terracotta yellow_terracotta yellow_concrete orange_terracotta gold_block
black_terracotta black_concrete polished_deepslate deepslate_tiles deepslate_bricks
blue_terracotta blue_concrete cyan_concrete light_blue_concrete
blue_stained_glass cyan_stained_glass light_blue_stained_glass
white_terracotta white_concrete calcite glowstone light_gray_terracotta
orange_concrete red_terracotta brown_terracotta gray_concrete
polished_andesite stone_bricks lime_terracotta cyan_terracotta
light_blue_terracotta polished_granite smooth_red_sandstone""".split()
(AIR, ROCK, IVORY, CUT, GLYPH, CLAY, OCHRE, SUN, RUST, GOLD, UMBER, INK, SLATE,
 TILE, BRICK, INDIGO, SEA, TEAL, SKY, AZURE, AQUA, LAGOON, CREAM, WHITE, CHALK,
 LIGHT, SILT, AMBER, RED, BROWN, GREY, ANDESITE, STONE, OLIVE, PATINA, IRIS,
 GRANITE, REDSTONE) = range(len(MATERIALS))
# Sparse highlights, no free-floating lights or active liquids.
CITY = {"W10": (24, 319), "W11": (225, 319), "W12": (70, 24)}


class Model:
    def __init__(self, code, name, dims, bottom, entrance):
        self.code, self.name, self.lo = code, name, bottom
        self.w, self.d, h = dims
        self.hi = bottom + h - 1
        self.a = np.zeros((h, self.d, self.w), dtype=np.uint8)
        self.entrance = entrance
        self.reserves, self.notes, self.targets = [], [], []

    def region(self, x, y, z, X, Y, Z):
        assert 0 <= x <= X < self.w and self.lo <= y <= Y <= self.hi and 0 <= z <= Z < self.d, (x,y,z,X,Y,Z)
        return self.a[y-self.lo:Y-self.lo+1, z:Z+1, x:X+1]

    def box(self, m, x, y, z, X=None, Y=None, Z=None):
        self.region(x,y,z,x if X is None else X,y if Y is None else Y,z if Z is None else Z).fill(m)

    def reserve(self, name, a, b):
        self.reserves.append(dict(name=name, min=list(a), max=list(b)))

    def path(self, x, z, X, Z, y=0, tile=CUT):
        self.box(tile, x,y,z,X,y,Z)

    def staff(self, x, end, name, a, b, service):
        """Rounded delivery courts meet the flank of the monument, never a thin perimeter."""
        self.reserve(name, a, b)
        self.reserve(name+"服务接口", service, (service[0], service[1]+2, service[2]))
        u, _, v = a
        U, _, V = b
        west=x<self.w//2
        sid=1 if west else -1
        # Accessible three-wide paths on both sides of each plot. The northern edge
        # terminates at a wider service court; the back of the hut is not a picture frame.
        reach=U+8 if west else self.w-u+7
        for z in range(v-3,end+2):
            if z<V+1:
                depth=reach+round(2*sin(z*.2))
                for d,D in ((1,5),(reach-8,depth)):
                    x0,x1=sorted([x+sid*(i-2) for i in (d,D)])
                    self.path(x0,z,x1,z,0,CUT)
                continue
            t=(z-V)/(end-V)
            depth=round(np.interp(t,[0,.08,.37,.68,.86,1],[reach,51,63,59,49,8]))
            depth=max(5,depth+round(2*sin(z*.24)))
            x0,x1=sorted((x-sid,x+sid*depth))
            self.path(x0,z,x1,z,0,ROCK)
            self.path(x0+1,z,x1-1,z,-1,CUT)
            if z>V+3:
                self.path(x0+2,z,x1-2,z,-2,CLAY)
            # Inlaid route with a gently bending inner branch.
            w=round(1+10*sin(pi*t)**2)
            X=x+sid*w
            self.path(X-2,z,X+2,z,0,IVORY)
            self.box(OCHRE if z%8==0 else CUT,X,0,z)
        for i in (1,2,3):
            self.path(u-3,V+i,U+3,V+i)
        edge=service[0]
        self.path(edge if edge>U else edge-3,v-3,edge+3 if edge>U else edge,V+3)
        self.targets += [(x,1,end),service]

    def check_routes(self):
        """A conservative full-block walking graph with 3 blocks of headroom, no diagonal jumps."""
        a = self.a
        def free(x, y, z):
            j = y-self.lo
            return (0 <= x < self.w and 0 <= z < self.d and 0 < j < len(a)-2
                    and a[j-1,z,x] and not (a[j,z,x] or a[j+1,z,x] or a[j+2,z,x]))
        assert free(*self.entrance), self.entrance
        todo = deque([self.entrance])
        seen = {self.entrance}
        missing = set(self.targets)
        while todo and missing:
            x,y,z = todo.popleft()
            missing.discard((x,y,z))
            for i,k in ((x-1,z),(x+1,z),(x,z-1),(x,z+1)):
                for j in (y,y+1,y-1):
                    pos = i,j,k
                    if pos in seen:
                        break
                    if free(*pos):
                        if j > y and a[j+2-self.lo,z,x] or j < y and a[y+2-self.lo,k,i]:
                            continue
                        todo.append(pos)
                        seen.add(pos)
                        break
        assert not missing, (self.code, "unreachable", missing)

    def save(self, directory):
        for r in self.reserves:
            self.region(*r["min"], *r["max"]).fill(0)
        assert all(not self.region(*r["min"], *r["max"]).any() for r in self.reserves)
        self.check_routes()
        totals = sum(np.bincount(layer.ravel(), minlength=len(MATERIALS)) for layer in self.a)
        ids = np.flatnonzero(totals)
        pal = ["minecraft:"+MATERIALS[i] for i in ids]
        remap = np.zeros(len(MATERIALS), dtype=np.uint8)
        remap[ids] = np.arange(len(ids))
        for layer in self.a:
            layer[:] = remap[layer]
        count = int(totals[1:].sum())
        tiles = sum(int(self.a[y:y+32,z:z+32,x:x+32].any()) for y in range(0,len(self.a),32)
                    for z in range(0,self.d,32) for x in range(0,self.w,32))
        meta = dict(code=self.code,name=self.name,reserves=self.reserves,entrance=self.entrance,
                    city_xz=CITY[self.code],size_xzy=[self.w,self.d,len(self.a)], ymin=self.lo,
                    block_count=count,occupied_32=tiles,walk_targets=self.targets,notes=self.notes,
                    materials={p:int(totals[i]) for p,i in zip(pal,ids) if i})
        directory.mkdir(parents=True, exist_ok=True)
        np.savez_compressed(directory/(self.code+".npz"), blocks=self.a, palette=np.array(pal), ymin=self.lo)
        (directory/(self.code+".json")).write_text(json.dumps(meta,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
        print(self.code, self.a.shape, "blocks",count,"chunks32",tiles,"gold",totals[GOLD],
              "empty reserves",len(self.reserves),"routes",len(self.targets),flush=True)


def rim(m, mat, x, y, z, X, Z, t=1, h=1):
    for a,b,c,d in ((x,z,X,z+t-1),(x,Z-t+1,X,Z),(x,z,x+t-1,Z),(X-t+1,z,X,Z)):
        m.box(mat,a,y,b,c,y+h-1,d)


def rounded(m, mat, x, y, z, X, Z, bevel=2):
    for v in range(z,Z+1):
        a = max(0,bevel-min(v-z,Z-v))
        m.path(x+a,v,X-a,v,y,mat)


def papyrus(m, x, z, base, top, dark=False):
    """Banded lotus capital on a fluted square shaft."""
    stone,face,cap = (BRICK,TILE,INDIGO) if dark else (CUT,IVORY,TEAL)
    for k in range(base,top+1):
        a = min(k-base, top-k)
        r = 2 if a==0 else 1
        mat = (stone, OCHRE, cap, SUN)[a] if a<4 else face
        rounded(m,mat,x-r,k,z-r,x+r,z+r,1)
        if a==0:
            m.box(GLYPH,x,k,z-2)


def jewel_floor(m, cx, cz, y, rx, rz, dark=False):
    z,x = np.ogrid[-rz:rz+1,-rx:rx+1]
    r = np.hypot(x/rx,z/rz)
    a = np.arctan2(z/rz,x/rx)
    tile = m.region(cx-rx,y,cz-rz,cx+rx,y,cz+rz)[0]
    tile[r<=1] = OCHRE
    tile[r<.91] = INDIGO if dark else TEAL
    tile[r<.78] = INK if dark else IVORY
    tile[(r<.75)&(r<.3+.45*np.cos(4*a)**4)] = SUN
    tile[r<.29] = INDIGO
    tile[rz,rx] = LIGHT


def cliff(m):
    """Wind-eroded mesas with a recessed, chisel-cut wedjat and a throat for the cataract."""
    b=m.box
    z,x=np.ogrid[:111,:181]
    # Each outcrop has its own ledges and fault line. The central rock is broadly
    # shouldered enough to carry the carving, without a flat rectangular back.
    mesas=[(91,32,57,27,80),(80,35,46,26,78),(52,24,19,24,85),(70,16,15,15,88),
           (39,43,14,18,74),(132,36,21,22,73),(142,29,13,15,79),
           (109,14,17,12,83),(61,47,21,14,76),(118,44,22,15,72),
           (27,61,18,22,52),(148,51,14,18,58),(48,64,14,17,40),
           (130,63,12,16,38),(164,67,10,21,28),(17,83,11,17,26),
           (39,84,18,22,23),(148,79,11,23,35),(121,82,8,12,22),
           (58,87,6,12,29),(133,95,10,11,19),(153,95,8,10,13),
           (28,101,10,12,16),(18,106,6,9,11)]
    sx=x+1.48*np.sin(z*.23+x*.21)+.76*np.sin(x*.8+z*.53)
    sz=z+1.95*np.sin(x*.22-z*.29)+.96*np.sin(z*.53+x*.83)
    rock=np.full(sx.shape,-90.)
    for cx,cz,rx,rz,h in mesas:
        r=(abs((sx-cx)/rx)**2.4+abs((sz-cz)/rz)**2.4)**(1/2.4)
        rock=np.maximum(rock,np.interp(r,[0,.48,.64,.72,.85,.92,1,1.18,1.3],
                                            [h,h-.8,h-4,h-9,h*.66,h*.60,h*.25,0,-40]))
    rock+=1.6*np.sin(x*.32+z*.31)+.9*np.cos(z*.82-x*.37)
    rock=np.minimum(90,np.rint(rock))
    # Keep a natural buttress behind the eye. The concave surface is cut to the relief
    # depth below; it never reaches the working stairs or either detached service court.
    center=(abs((x-90)/56)**4+abs((z-39)/24)**4)**.25
    rock=np.maximum(rock,np.interp(center,[0,.88,1,1.05,1.17],[76,74,65,55,-30]))
    rock[:, :7]=-90
    rock[:, 174:]=-90
    rock[(z<40)&((x<37)|(x>145))]=-90
    # Open the low spur in front of the spiral, retaining the rock below its carving.
    rock[(z>68)&(x>99)&(x<129)]=np.minimum(rock[(z>68)&(x>99)&(x<129)],13)
    rock=np.minimum(rock,89-1.35*np.maximum(0,x-132)-1.06*np.maximum(0,52-x)
                    +2*np.sin(z*.38)+1.6*np.cos(x*.57))
    rock[16,70]=90
    rock[(z>=69)&(x>=65)&(x<=115)]=-90
    rock[105:,:]=-90
    # Sedimentary colour follows bent strata through all the individual spires.
    for j in range(-8,91):
        plane=m.a[j-m.lo,:111,:]
        r=(j+np.floor(1.8*np.sin(x*.085+z*.026)+.84*np.cos(z*.22+x*.14)))%23
        mat=np.select([r<1,r<3,r<5,r<10,r<12,r<19],
                      [RUST,CLAY,REDSTONE,ROCK,CUT,ROCK],default=IVORY)
        mat[(rock-j)<2]=ROCK
        active=rock>=j
        plane[active]=mat[active]
    # A carved line has a dark recess, a sandstone chamfer and a raised gold lip.
    yy,xx=np.ogrid[14:82,35:147]
    def stroke(*points):
        g=np.full((68,112),99.)
        for (a,b,r),(c,d,s) in zip(points,points[1:]):
            u=np.clip(((xx-a)*(c-a)+(yy-b)*(d-b))/((c-a)**2+(d-b)**2),0,1)
            g=np.minimum(g,np.hypot(xx-a-u*(c-a),yy-b-u*(d-b))-(r+u*(s-r)))
        return g
    brow=stroke((45,62,1),(59,69,3.3),(72,72,3.4),(88,72,3.2),(109,68,3.1),
                (128,66,2.8),(140,68,.6))
    lid=stroke((46,50,1.6),(60,57,2.7),(73,61,3.1),(86,62,3.1),(97,60,3.1),
               (112,55,3),(129,54,2.5),(140,56,.5))
    bottom=stroke((46,50,.8),(58,51,1.7),(71,46,2.3),(82,44,2.4),
                  (94,45,2),(107,51,1.7),(113,55,1.6))
    tail=stroke((100,47,2),(106,40,2.8),(119,35,3.4),(123,29,3.2),(121,23,3),
                (115,20,2.7),(109,21,2.3),(105,25,2.1),(106,29,1.7),(111,30,1.3),(113,27,.8))
    falcon=stroke((74,45,3.7),(75,38,4.5),(73,31,3.7),(67,21,.3))
    outlines=np.minimum.reduce((brow,lid,bottom,tail,falcon))
    top=np.interp(xx,[46,60,73,86,97,112],[50,57,61,62,60,55])
    base=np.interp(xx,[46,58,71,82,94,107,112],[50,51,46,44,45,51,55])
    lens=(xx>=46)&(xx<=112)&(yy<=top)&(yy>=base)
    for j,i in np.ndindex(outlines.shape):
        y=j+14;u=i+35
        dist=outlines[j,i]
        if dist>4 and not lens[j,i]:continue
        f=58-round(((u-89)/24)**2)+round(1.4*sin(y*.12))+round(1.4*cos(u*.18))
        # Incise into the rock mass rather than pasting a freestanding planar icon.
        b(AIR,u,y,f-6,u,y,68)
        mat=IVORY
        dep=f
        if dist>2.6:
            mat=ROCK if dist>3.3 else CUT
        elif dist>1.3:
            mat=CLAY;dep=f-2
        elif dist>.2:
            mat=UMBER;dep=f-3
        elif dist>-1:
            mat=SUN;dep=f+1
        else:
            mat=INK if min(brow[j,i],lid[j,i],bottom[j,i])<=0 else INDIGO
            dep=f+2
            if dist < -2.65 and falcon[j,i]<0: mat=TEAL
        if lens[j,i] and dist>0:
            dep=f-3
            mat=PATINA if dist<2 else TEAL
        rr=sqrt((u-85)**2+(y-53)**2)
        if rr<9.2:
            mat=OCHRE if rr>=8.25 else SUN if rr>=7.4 else INDIGO if rr>=5.8 else INK
            dep=f+round((9-rr)*.4)
            if rr<2:mat=UMBER
            if rr<8.5 and rr>7.5 and u%6==0: mat=GOLD
        b(ROCK,u,y,41,u,y,dep-1)
        b(mat,u,y,dep)
        if dist<-.3 or rr<9.2:
            b(mat if mat!=GOLD else SUN,u,y,dep-1)
    for i in range(-4,5):
        for j in range(-4,5):
            if i*i+j*j<20:
                b(TEAL if i*i+j*j<=10 else OCHRE,90+i,44+j,56,90+i,44+j,64)
    # Cut-in sanctuary below the eye, with a real entrance recess and a dark grotto.
    for dx in range(-24,25):
        h=round(12+10*sqrt(max(0,1-(dx/24)**2)))
        b(AIR,90+dx,1,46,90+dx,h,68)
        b(TILE,90+dx,1,45,90+dx,h,45)
        b(TEAL,90+dx,0,45,90+dx,0,68)
        b(CUT,90+dx,h+1,51,90+dx,h+2,65)
        b(OCHRE,90+dx,h+1,65)
    for x in (69,77,103,111):
        h=round(12+10*sqrt(1-((x-90)/24)**2))
        papyrus(m,x,60,1,h)
    shell(m.a[:,:105,:],3)


def forecourt(m):
    """Rock shelves meet the two service terraces without forcing a rectangular plot."""
    for cx in (31,149):
        for y,r,mat in [(0,28,ROCK),(-1,27,CUT),(-2,26,CLAY),(-3,24,ROCK)]:
            for z in range(94,145):
                t=int(r*sqrt(max(0,1-((z-118)/27)**2)))
                m.path(cx-t,z,cx+t,z,y,mat)
        for s in (-1,1):
            x=cx+s*6
            for y in range(13):
                r=max(0,4-y//3)
                rounded(m,ROCK if y%5 else CLAY,x-r,y,111-r,x+r,111+r,min(r,1))
        jewel_floor(m,cx,130,0,10,7)
    for cx in (55,125):
        # Actual 7x7x7 equipment bays, lit service door, service route around the machinery.
        use="西翼畦灌设备" if cx<90 else "东翼炼药设备"
        m.reserve(use,(cx-3,1,111),(cx+3,7,117))
        m.path(cx-4,110,cx+4,118,0,INDIGO)
        rim(m,OCHRE,cx-4,0,110,cx+4,118)
        for x in (cx-4,cx+4):
            for z in (110,118):
                m.box(LIGHT,x,0,z)
        for y in range(1,11):
            c=OCHRE if y in (2,9) else INDIGO if y in (3,8) else IVORY
            m.box(c,cx-10,y,107,cx+10,y,108)
            for s in (-1,1):
                m.box(c,cx+s*10,y,108,cx+s*10,y,125)
        for x in (cx-6,cx,cx+6):
            m.box(AQUA,x-1,4,107,x+1,7,108)
        for y,d,mat in [(11,11,INDIGO),(12,12,OCHRE),(13,10,CUT),(14,9,IVORY),
                        (15,7,OCHRE),(16,6,TEAL),(17,4,CUT),(18,3,IVORY)]:
            rounded(m,mat,cx-d,y,115-d,cx+d,115+d,2)
        for z in range(111,120,3):
            for s in (-1,1):
                m.box(LAGOON,cx+s*10,4,z,cx+s*10,7,z+1)
        m.targets.extend([(cx,1,119),(cx-4,1,116),(cx+4,1,116)])


def basin(m, x, z, X, Z, water_y):
    b=m.box
    y=water_y
    # The reservoir is one glass face over a blue basin lining.
    for k,mat in ((y-3,CUT),(y-2,IVORY),(y-1,TEAL),(y,IVORY),(y+1,OCHRE)):
        if k<y-1:
            rounded(m,mat,x,k,z,X,Z)
        else:
            rim(m,mat,x,k,z,X,Z,2 if k<=y else 1)
    for i in range(x+2,X-1):
        for v in range(z+2,Z-1):
            mat = TEAL if (i+2*v)%11==0 else SKY if (i+v)%6==0 else SEA
            b(mat,i,y-1,v)
            b(AQUA if mat!=SKY else LAGOON,i,y,v)
    for u in [x+1,X-1]:
        for v in [z+1,Z-1]:
            b(INDIGO,u,y+1,v)
            b(LIGHT,u,y+2,v)
    if y>0:
        rim(m,CUT,x,0,z,X,Z,2,y-3)
        for xx in range(x+3,X-2,5):
            b(OCHRE,xx,0,Z,xx,y-3,Z)
            b(GLYPH,xx,y-2,Z)


def teardrop(m):
    # Sweep circular sections along the specified XYZ polyline; the glass replaces moving fluid.
    path = [(45,63,7),(35,66,5),(20,76,4),(7,96,6),(0,119,10)]
    for (y,z,d),(h,v,e) in zip(path,path[1:]):
        for u in np.linspace(0,1,max(y-h,v-z)*3+1):
            a,c,r = y+(h-y)*u,z+(v-z)*u,(d+(e-d)*u)*.5
            for j in range(max(-1,ceil(a-r)),floor(a+r)+1):
                for k in range(max(61,ceil(c-r)),floor(c+r)+1):
                    q=r*r-(a-j)**2-(c-k)**2
                    if q>=0:
                        w=int(sqrt(q))
                        m.box(AQUA,90-w,j,k,90+w,j,k)
    # Inlaid cascading water over the spillways, with a thin reflected stripe.
    m.box(TEAL,89,45,62,91,45,63)
    for t in range(64,120):
        y=round(float(np.interp(t,[63,66,76,96,119],[45,35,20,7,0])))
        mat=SKY if t%7 else LIGHT
        m.box(mat,90,y,t)
        if t>69:
            m.box(LAGOON,89,y+1,t)
    for z,y0,y1,r in [(85,6,16,4),(102,-1,6,5)]:
        for d in range(-r,r+1):
            m.box(LAGOON if (d+1)%4==0 else AQUA,90+d,y0,z-1,90+d,y1,z+1)


def w10():
    m=Model("W10","尼罗之眼",(181,151,99),-8,(90,1,150))
    b=m.box
    cliff(m)
    m.staff(2,146,"Desert Oasis 种植园",(5,-2,12),(29,20,34),(30,1,18))
    m.staff(178,146,"Desert Oasis 炼金师",(154,-2,12),(175,26,32),(153,1,22))
    m.reserve("泵站",(112,-4,106),(126,-1,120))
    m.reserve("旱季旁通",(115,1,140),(117,3,142))
    m.reserve("分配台",(89,1,136),(91,3,138))
    for x,z,X,Z,y in [(77,74,103,84,16),(73,86,107,101,6),(71,103,109,129,-1)]:
        basin(m,x,z,X,Z,y)
    teardrop(m)
    # Stairs outside both cascades. Solid steps, edge rail and landing at the high pool.
    for sign in (-1,1):
        x=90+sign*22
        for z in range(71,106):
            y=min(17,(105-z)*17//28)
            b(CUT,x-2,max(-1,y-2),z,x+2,y,z)
            b(IVORY,x-2,y,z,x+2,y,z)
            for u in (x-2,x+2):
                b(OCHRE if z%6 else GLYPH,u,y+1,z)
                if z%5==0:
                    b(ROCK,u,0,z,u,y,z)
        for z in range(71,78):
            a,c=sorted([x,90+sign*13])
            b(CUT,a,15,z,c,17,z)
            if z in (71,77):
                b(INDIGO,a,18,z,c,18,z)
        b(AIR,x-1,18,72,x+1,19,81)
        m.path(x-2,105,x+2,145)
        m.targets += [(x,18,76),(x,1,108)]
    # A pair of pillared, open-sided work terraces. Door and material approaches remain free.
    for cx in (55,125):
        m.path(cx-12,106,cx+12,139,0,IVORY)
        rim(m,TEAL,cx-12,0,106,cx+12,139)
        jewel_floor(m,cx,121,0,9,10)
        for x in (cx-9,cx+9):
            for z in (109,117,125,136):
                papyrus(m,x,z,1,10)
            for y,w,mat in [(10,1,CUT),(11,2,INDIGO),(12,2,OCHRE)]:
                b(mat,x-w,y,107,x+w,y,138)
        for z in (109,136):
            b(CUT,cx-10,10,z-1,cx+10,10,z+1)
            b(INDIGO,cx-10,11,z-1,cx+10,11,z+1)
            b(SUN,cx-11,12,z-2,cx+11,12,z+2)
            for dx in range(-8,9,4):
                b(GLYPH,cx+dx,11,z+1)
        for x in (cx-6,cx+6):
            b(INDIGO,x-1,1,117,x+1,1,123)
            b(AQUA,x,2,118,x,2,122)
            for z in (117,123):
                b(GLYPH,x,2,z)
        m.targets.append((cx,1,121))
    # South crossing and secondary connection to the service apron.
    m.path(43,130,137,134)
    m.path(43,139,137,145)
    m.path(72,130,108,145,0,IVORY)
    m.path(84,136,96,150,0,IVORY)
    jewel_floor(m,90,137,0,10,7)
    m.path(88,144,92,150,0,INDIGO)
    m.path(90,144,90,150,0,SUN)
    for x,X in ((2,47),(133,178)):
        m.path(x,130,X,134)
    for z in range(124,129):
        b(CUT,65,0,z,115,0,z)
        if z in (124,128):
            b(TEAL,69,1,z,111,1,z)
            b(AIR,88,1,z,92,1,z)
            for x in (72,82,98,108):
                b(GLYPH,x,1,z)
                b(LIGHT,x,2,z)
    for z in (123,129):
        b(AIR,88,1,z,92,4,z)
        b(CUT,88,0,z,92,0,z)
    m.path(88,120,92,123,0,IVORY)
    m.targets.extend([(90,1,137),(90,1,126),(44,1,132),(136,1,132)])
    forecourt(m)
    m.notes += ["炭滤配水与机械另装。三阶池以玻璃替水，蓝泪为静态剖面。",
                "南侧双翼各留7×7×7设备位，入口朝南。泵站在东翼地坪下。",
                "砂崖为风蚀壳体，荷鲁斯之眼凿入崖面。施工临塔不计入成品。"]
    return m


def relief(m, material, vertices, z, depth=1):
    """Scan-convert a hand drawn XY outline on a south-facing relief."""
    for y in range(min(j for _,j in vertices),max(j for _,j in vertices)+1):
        cuts=[]
        for (x1,y1),(x2,y2) in zip(vertices,vertices[1:]+vertices[:1]):
            if min(y1,y2)<=y+.01<max(y1,y2):
                cuts.append(x1+(x2-x1)*(y+.01-y1)/(y2-y1))
        cuts.sort()
        for x,X in zip(cuts[::2],cuts[1::2]):
            if ceil(x)<=floor(X):
                m.box(material,ceil(x),y,z,floor(X),y,z+depth-1)


def guardian(m):
    """Anubis in a forward stride. Model the left guard in the round; mirror once."""
    b=m.box
    x=48
    for y in range(7):
        rounded(m,(BRICK,SLATE,OCHRE,INDIGO,TILE,CUT,SLATE)[y],
                27+y//3,y,63,72-y//4,114-y//3,6)
    for i in range(34,69,5):
        b(GLYPH,i,2,113,i+1,3,113)
    # One foot forward, weight on the far leg. Feet have heels, sandals and toe bands.
    for s,z in [(-1,79),(1,96)]:
        q=x+6*s
        cord(m,INK,(x+s*4,36,84,5),(q,24,z,4),(q,18,z-1,3.8),(q,10,z,2.7))
        oval(m,TILE,(q,9,z+3),(4,3,8))
        oval(m,OCHRE,(q,7,z+4),(4.6,1.8,9))
        oval(m,SUN,(q,12,z),(3.6,1.4,3.6))
        oval(m,OCHRE,(q,10,z+7),(4.3,1.5,2))
    oval(m,INK,(x,43,84),(8.5,15,6.8),1.4)
    for i in (-5,5):
        oval(m,INK,(x+i,51,86),(7,6.5,6))
    oval(m,TILE,(x,54,84),(12,4.8,6.5))
    oval(m,INK,(x,59,84),(5,7,5))
    # Pleated linen kilt with a pointed lapet, belt and stone scarab.
    for y in range(26,41):
        r=round(12-.3*(y-26))
        for dx in range(-r,r+1):
            h=round((r+1)*.79*sqrt(1-(dx/(r+1))**2))
            c=IVORY if dx%3 else CUT
            if y<=27: c=OCHRE
            if y>=38: c=[OCHRE,TEAL,SUN][y-38]
            b(c,x+dx,y,84-h,x+dx,y,84+h)
            if abs(dx)<=(40-y)*.37 and y<39:
                b(INDIGO if dx else SUN,x+dx,y,84+h,x+dx,y,85+h)
    oval(m,TEAL,(x,39,92),(2,2,2))
    # Hand around the sun staff. The other hand lowers an ankh rather than lying flat.
    cord(m,INK,(58,52,84,4.8),(63,43,91,3.6),(65,46,98,3.4),(68,48,103,2.5))
    cord(m,TILE,(38,52,84,4.6),(33,42,88,3.5),(32,34,96,3.1),(34,30,98,2.9))
    for pos in ((65,45,97),(33,35,95)):
        oval(m,OCHRE,pos,(3.9,2.4,3.5))
        oval(m,TEAL,(pos[0],pos[1]+1,pos[2]),(4,1.2,3.6))
    b(OCHRE,67,7,103,69,59,105)
    b(SUN,68,8,106,68,58,106)
    for y in (12,36,54,58):
        b(INDIGO,66,y,102,70,y+1,106)
    oval(m,INK,(68,48,104),(3.5,3.6,3.2))
    for y in (47,49):
        b(TILE,66,y,107,69,y,107)
    for i in range(-4,5):
        for j in range(-5,6):
            r=sqrt(i*i+j*j)
            if r<4.5: b(SUN if r>=3 else AMBER,68+i,63+j,103,68+i,63+j,105)
    b(GOLD,68,63,106)
    for i in range(-3,4):
        for j in range(-4,5):
            if .24<=(i/3.45)**2+(j/4.45)**2<=1:
                b(SUN,34+i,25+j,97,34+i,25+j,99)
    b(OCHRE,33,14,97,35,21,99)
    b(SUN,29,20,97,39,21,99)
    for y in range(45,60):
        for i in range(-11,12):
            d=round(y-46-i*i*.062)
            if 0<=d<9:
                applique(m,x+i,y,[OCHRE,SUN,INDIGO,SEA,TEAL,OCHRE,SUN,INDIGO,OCHRE][d],2,81)
    oval(m,OCHRE,(48,46,91),(3.1,3.2,4))
    oval(m,SUN,(48,46,94),(2.8,3.3,1.5))
    b(GOLD,48,46,96)
    # Flared headdress, long jackal snout, tall swept ears and gilded eye line.
    for y in range(53,71):
        for s in (-1,1):
            w=round(10-.22*(y-53))
            for i in range(4,w+1):
                b(INDIGO if y%4<3 else OCHRE,48+i*s,y,77,48+i*s,y,88+(w-i)//2)
    oval(m,INK,(48,65,86),(8.4,9.4,9.1),-2)
    oval(m,INK,(48,62,93),(5,4,10.3),-4)
    oval(m,TILE,(48,59,94),(4,2,8))
    oval(m,UMBER,(48,62,102),(3.4,2.7,2.5))
    for s in (-1,1):
        for y in range(67,85):
            t=(y-67)/17
            u=round(48+s*(5+4*t)); r=round((1-t)*3)
            b(INK,u-r,y,82-r,u+r,y,85+r)
            if r and y>71:
                b(OCHRE if r==2 else BROWN,u,y,85+r)
        for i in range(2,9):
            y=round(64+.49*i)
            applique(m,48+s*i,y,SUN if i!=5 else INK,2,85)
            applique(m,48+s*i,y+2,OCHRE,2,85)
    oval(m,SUN,(48,70,92),(2.7,2.8,1.3))
    b(GOLD,48,70,94)
    shell(m.a[8-m.lo:,:,22:73],2)


def sun_gate(m):
    """Battered twin pylons with a deep, open hypostyle corridor behind the portal."""
    b=m.box
    rounded(m,CUT,28,0,18,164,111,18)
    rounded(m,IVORY,57,0,22,135,109,15)
    m.path(90,21,102,112,0,INDIGO)
    for d in (-8,-6,6,8):
        m.path(96+d,19,96+d,111,0,OCHRE)
    jewel_floor(m,96,58,0,17,18)
    jewel_floor(m,96,92,0,13,13,True)
    # Statues are independent of the architectural silhouette.
    guardian(m)
    m.a[:,61:115,120:171]=m.a[:,61:115,22:73][:,:,::-1]
    for s in (-1,1):
        for y in range(1,65):
            a=round(68-y*.242)
            front=69-y//9
            start,finish=sorted((96+s*a,96+s*24))
            mat=(CUT,ROCK,IVORY,IVORY)[(y//4)%4]
            if y<6:mat=(SLATE,TILE,SUN,INDIGO,IVORY)[y-1]
            if y>=58:mat=(SUN,INDIGO,TEAL,OCHRE,CUT,IVORY,TILE)[y-58]
            rim(m,mat,start,y,36,finish,front,2)
            if y in (1,32,63,64):
                b(mat,start,y,36,finish,y,front)
            for d in (26,29,34,42,49):
                if d<a-1:
                    xx=96+s*d
                    b(INDIGO if d in (29,42) else OCHRE,xx,y,front,xx,y,front+1)
                    if y%8 in (2,3): b(GLYPH,xx,y,front+1)
            if y in (8,22,37,52):
                b(OCHRE,start,y,front,finish,y,front+1)
        # Outer colonnades descend in height towards the back.
        for i,z in enumerate((26,40,55,68)):
            x=96+s*(63+i*2)
            rounded(m,CUT,x-4,0,z-4,x+4,z+4,2)
            b(ROCK,min(x,96+s*53),0,z-3,max(x,96+s*53),0,z+3)
            papyrus(m,x,z,1,34+i*3)
            b(INDIGO,x-3,34+i*3,z-4,x+3,36+i*3,z+4)
            b(SUN,x-4,37+i*3,z-4,x+4,37+i*3,z+4)
        for z in (24,38,52,65):
            xx=96+s*28
            for y in range(1,62):
                radius=5 if y<4 or y>=56 else 4
                mat=OCHRE if y in (3,9,48,55,59) else INDIGO if y in (7,8,50,51,57) else CUT
                # Flare along the nave only, preserving the full 47-wide opening.
                rounded(m,mat,xx-4,y,z-radius,xx+4,z+radius,2)
                if y%7==0:b(GLYPH,96+s*24,y,z)
        for h in range(6):
            x=96+s*38
            b([IVORY,SLATE,TEAL,OCHRE,SUN,CUT][h],x-14,61+h,19,x+14,61+h,62)
    # Stone soffit, repeating coffered skylight, and a second portal at the far end.
    for z in (21,42,62):
        for j,mat in enumerate((TILE,SUN,INDIGO,CUT,IVORY,OCHRE)):
            b(mat,62,61+j,z-3,130,61+j,z+3)
        for x in range(68,128,8):
            b(LIGHT,x,61,z)
    for i in range(-23,24):
        if abs(i)%8==0 or abs(i)==23:
            b(IVORY,96+i,62,18,96+i,63,65)
            b(OCHRE,96+i,64,18,96+i,64,65)
    for y in range(61,75):
        r=round(np.interp(y,[61,64,68,72,74],[49,51,52,55,55]))
        mat=[SLATE,SUN,IVORY,CUT,GLYPH,CUT,IVORY,OCHRE,INDIGO,TEAL,OCHRE,SUN,IVORY,CUT][y-61]
        z=65+(y-61)//2
        b(mat,96-r,y,53,96+r,y,z)
    # Winged sun: five tiers of individually set pinions layered over the cavetto.
    for i in range(-53,54):
        d=abs(i);x=96+i
        top=round(71+7*sin(d*pi/110))
        low=round(61+13*(d/53)**1.5)
        for y in range(low,top+1):
            j=top-y
            c=SUN if j==0 else OCHRE if j==1 or y==low else (INDIGO,TEAL,SEA,INDIGO,AMBER)[j%5]
            if ((d+j//2)%5==0 and j>1):c=OCHRE
            b(c,x,y,63,x,y,72+j%2)
    for i in range(-12,13):
        for j in range(-12,13):
            r=sqrt(i*i+j*j)
            if r<=12.4:
                c=TILE if r>11.5 else SUN if r>9.4 else AMBER if r>7 else RED
                b(c,96+i,73+j,57,96+i,73+j,76+round((12-r)*.3))
    oval(m,INDIGO,(96,70,80),(6,7,3))
    oval(m,TEAL,(96,69,82),(4,5,2))
    b(SUN,96,64,85,96,76,85)
    b(GOLD,96,75,86)
    # Clipped sandstone mantle around the buried hall instead of a free-floating road.
    for y in range(-21,0):
        d=round(46+(20+y)*1.1)
        rounded(m,CUT if y%4 else CLAY,96-d,y,23,96+d,111,min(13,4+(y+20)//2))
        if y<-2:
            b(AIR,100-d,y,29,92+d,y,104)
    for s in (-1,1):
        for i in range(5):
            x=96+s*(35+i*3)
            b(INDIGO,x,0,109,x,1,113)
            b(GLYPH,x,1,113)


def balance(m):
    b=m.box
    # Four-post fork around the needle. No stationary block enters the swept volume.
    m.reserve("天平动针扫区",(91,-29,59),(101,-18,63))
    for y in range(-36,-29):
        r=4 if y<-34 else 2
        rounded(m,SLATE if y%2 else OCHRE,96-r,y,61-r,96+r,61+r,1)
    for z in (57,64):
        b(UMBER,94,-33,z,98,-16,z+1)
        b(OCHRE,96,-33,z,96,-16,z+1)
        b(OCHRE,89,-24,z,103,-24,z+1)
    b(SUN,94,-17,57,98,-16,65)
    b(LIGHT,96,-17,65)
    for x in (68,102):
        b(BROWN,x,-25,60,x+22,-23,62)
        b(OCHRE,x,-24,62,x+22,-24,62)
        b(SUN,x,-24,60,x+22,-24,60)
        b(UMBER,x,-25,57,x+1,-23,65)
        b(UMBER,x+21,-25,57,x+22,-23,65)
    for cx,accent in [(72,TEAL),(120,AMBER)]:
        for x in range(cx-6,cx+7):
            for z in range(55,68):
                r=sqrt((x-cx)**2+(z-61)**2)
                if r<=6.35:
                    y=-31 if r>5 else -32 if r>3 else -33
                    b(SUN if r>5 else OCHRE,x,y-1,z,x,y,z)
                    if r<=3:
                        b(accent,x,y,z)
        for sx,sz in ((-1,0),(1,0),(0,-1),(0,1)):
            for j in range(8):
                d=6-j//2
                x=cx+sx*d
                z=61+sz*d
                b(OCHRE if j%2 else BROWN,x,-31+j,z,x,-30+j,z)
            b(OCHRE,min(cx,cx+sx*3),-24,min(61,61+sz*3),max(cx,cx+sx*3),-24,max(61,61+sz*3))
        b(LIGHT,cx,-33,61)
    # Inscribed names and a low perimeter, with a three-wide viewing aisle through the front.
    b(TILE,84,-36,44,108,-31,44)
    for dx in range(-12,13,3):
        b(GLYPH,96+dx,-35,45,96+dx,-32,45)
        b(LIGHT,96+dx,-31,45)
    for X,U in [(64,93),(99,128)]:
        b(SLATE,X,-36,72,U,-36,72)
        b(OCHRE,X,-35,72,U,-35,72)
    for x in (64,128):
        b(SLATE,x,-36,51,x,-35,72)
    for x in (90,102):
        b(TILE,x,-36,55,x,-35,67)
        b(SUN,x,-35,55,x,-35,67)
    for z in (55,67):
        b(TILE,91,-36,z,101,-35,z)
        b(SUN,91,-35,z,101,-35,z)


def chamber(m):
    b=m.box
    # Three-block envelope. A raised central lantern gives the beam clearance above the ceiling.
    rim(m,BRICK,50,-42,26,142,111,3,21)
    b(BRICK,50,-42,26,142,-40,111)
    b(TILE,52,-38,28,140,-37,109)
    b(SLATE,53,-24,29,139,-22,108)
    b(AIR,62,-24,42,130,-22,80)
    rim(m,BRICK,61,-24,41,131,81,2,8)
    rim(m,INDIGO,62,-18,42,130,80,2)
    b(TILE,61,-16,41,131,-14,81)
    rim(m,OCHRE,66,-17,46,126,76)
    for x in range(67,127,6):
        for z in (47,75):
            b(LIGHT,x,-17,z)
    b(AIR,89,-36,106,103,-27,111)
    b(CUT,89,-37,107,103,-37,111)
    for k,mat in [(1,INDIGO),(3,OCHRE),(6,BRICK)]:
        rim(m,mat,53+k,-37,29+k,139-k,108-k)
    for x in (57,135):
        for z in (34,48,62,76,90,103):
            papyrus(m,x,z,-36,-25,True)
            b(LIGHT,x,-30,z+1)
    for x in (71,83,109,121):
        for z in (35,101):
            papyrus(m,x,z,-36,-25,True)
    for x in range(65,129,8):
        b(INDIGO,x,-36,29,x+2,-25,29)
        b(SUN,x+1,-34,30,x+1,-27,30)
    for z in (33,47,61,75,89,103):
        b(OCHRE,52,-31,z,52,-25,z+1)
        b(OCHRE,140,-31,z,140,-25,z+1)
    for cx in (75,116):
        for z in (90,96):
            for i in (-1,1):
                u=cx+i*6
                b(INDIGO,u-2,-36,z,u+2,-36,z+1)
                b(OCHRE,u-2,-35,z+1,u+2,-35,z+1)
    for x in (89,103):
        m.path(x,72,x,110,-37,OCHRE)
        for z in range(75,109,7):
            b(LIGHT,x,-37,z)
    jewel_floor(m,96,87,-37,8,10,True)
    jewel_floor(m,96,61,-37,25,15,True)
    balance(m)
    m.targets += [(75,-36,94),(116,-36,94),(96,-36,88),(96,-36,68),(96,-36,48)]


def stairs(m):
    b=m.box
    # Three five-block-wide flights with level turns; north-west, south-middle, north-east.
    for x,z0,s,base,n in [(78,160,-1,0,13),(96,120,1,-13,13),(114,160,-1,-26,11)]:
        for k in range(41):
            z=z0+s*k
            y=base-min(n,max(0,(k-1)*n//37))
            b(BRICK,x-2,y-2,z,x+2,y-1,z)
            b(IVORY if k%3 else CUT,x-2,y,z,x+2,y,z)
            b(INDIGO,x,y,z)
            for dx in (-3,3):
                u=x+dx
                b(TILE,u,y-2,z,u,y+1,z)
                b(LIGHT if k%12==0 else OCHRE,u,y+2,z)
            if k%12==0:
                for dx in (-4,4):
                    b(BRICK,x+dx,y,z,x+dx,y+4,z)
                b(TILE,x-4,y+5,z,x+4,y+5,z)
                b(GLYPH,x,y+5,z)
        m.targets.extend([(x,base+1,z0),(x,base+1-n,z0+s*40)])
    for x,X,z,Z,y in [(76,98,115,120,-13),(94,116,160,165,-26),(89,116,114,120,-37)]:
        b(BRICK,x-1,y-2,z-1,X+1,y-1,Z+1)
        rim(m,TILE,x-1,y,z-1,X+1,Z+1,1,2)
        b(IVORY,x,y,z,X,y,Z)
        b(AIR,x,y+1,z,X,y+4,Z)
    for x,z,y in [(78,121,-13),(96,121,-13),(96,159,-26),(114,159,-26),(114,121,-37)]:
        b(AIR,x-2,y+1,z,x+2,y+4,z)
        b(CUT,x-2,y,z,x+2,y,z)
    b(CUT,89,-37,111,103,-37,114)
    b(AIR,89,-36,111,103,-29,114)
    # South stoop, open balustrades and an upper axial walk across the return flight.
    m.path(74,161,119,170)
    m.path(86,170,106,176,0,IVORY)
    b(AIR,76,1,160,80,4,163)
    m.path(76,160,80,164)
    m.path(91,86,101,170,0,IVORY)
    m.path(94,87,98,176,0,INDIGO)
    for z in range(90,175,6):
        b(GLYPH,96,0,z)
    for x in (91,101):
        b(OCHRE,x,1,96,x,1,159)
        for z in range(103,159,9):
            b(SLATE,x,1,z,x,2,z)
            b(LIGHT,x,3,z)
    for x in (90,102):
        for z in (127,151):
            b(BRICK,x,-26,z,x,0,z)
            b(OCHRE,min(x,96),-2,z,max(x,96),-1,z)
    # Two independent direct flights flank the upper bridge. Level rest bays every twelve
    # blocks. The longer zigzag remains a gentler alternative to the processional steps.
    for x in (86,106):
        steps=0
        changes={i for i in range(2,51) if i==2 or i%12 not in (0,1,2)}
        assert len(changes)==37
        for i in range(51):
            if i in changes:
                steps+=1
            y=-steps
            z=166-i
            b(AIR,x-2,y+1,z,x+2,y+4,z)
            b(BRICK,x-2,y-2,z,x+2,y-1,z)
            b(CUT,x-2,y,z,x+2,y,z)
            b(OCHRE if x<96 else TEAL,x,y,z)
            for side in (-3,3):
                b(SLATE,x+side,y-2,z,x+side,y+1,z)
                b(LIGHT if i%12==0 else OCHRE,x+side,y+2,z)
            if i in (13,25,37):
                m.targets.append((x,y+1,z))
        b(CUT,x-2,-37,114,x+2,-37,116)
    b(CUT,84,-37,114,116,-37,116)
    b(AIR,84,-36,114,116,-32,116)
    for x,X in [(74,75),(81,82),(90,91),(101,102),(110,119)]:
        b(BRICK,x,1,161,X,1,161)
        b(OCHRE,x,2,161,X,2,161)
    # The switchbacks offer an alternate path, so graph connectivity alone cannot
    # detect a missing riser on either of the two direct flights.
    for x in (86,106):
        y=0
        for z in range(166,115,-1):
            if not m.region(x-2,y,z,x+2,y,z).all():
                y-=1
            assert m.region(x-2,y,z,x+2,y,z).all()
            assert not m.region(x-2,y+1,z,x+2,y+3,z).any()
        assert y==-37
    m.targets += [(96,1,87),(96,1,55),(96,1,35)]


def processional(m):
    """Splayed terraces, carved cheeks to the stairwell, and an obelisk at each turn."""
    b=m.box
    # Give the underground works retaining walls and a continuous rim rather than
    # a single line of unsupported floor across the stair excavation.
    for side in (-1,1):
        def span(c,a,A,y,z,h):
            x,X=sorted((96+side*a,96+side*A))
            b(c,x,y,z,X,h,z)
        for z in range(104,174):
            t=(z-104)/69
            edge=round(64+12*sin(t*pi*1.35)+18*t)
            edge=min(94,edge)
            if z>=166:
                span(IVORY,1,edge,0,z,0)
                span(CUT,1,edge,-2,z,-1)
                span(CUT,0,1,-2,z,0)
            span(CUT,24,edge,-1,z,0)
            span(ROCK,25,edge-2,-3,z,-2)
            span(IVORY,27,48,0,z,0)
            span(INDIGO,29,30,0,z,0)
            for offset in (32,46):
                span(OCHRE,offset,offset,0,z,0)
            if z<113:continue
            span(BRICK,24,25,-36,z,-2)
            if z%8==0:
                span(CUT,24,28,-36,z,-2)
            if z<166:
                span(TILE,24,25,1,z,1)
                if z%8==0:
                    span(OCHRE,24,25,2,z,2)
                    span(LIGHT,24,25,3,z,3)
            for y in (-6,-10,-14,-18,-22,-26,-30,-34):
                reach=round(28+28*(1+y/36)*(.65+.32*cos(t*pi)))
                span(BRICK if y%8==6 else SLATE,26,reach,y,z,y+3)
                span(CUT,reach,reach+1,y+1,z,y+1)
        for dx,z,ht in [(37,146,20),(53,123,28),(76,76,17)]:
            x=96+dx*side
            for y in range(1,ht+1):
                r=max(0,round(np.interp(y,[1,4,5,ht-4,ht],[4,4,2,1,0])))
                c=SUN if y in (3,ht-1,ht) else INDIGO if y in (1,2,5) else CUT
                rounded(m,c,x-r,y,z-r,x+r,z+r,min(1,r))
                if 5<y<ht-3:
                    b(GLYPH if y%3 else OCHRE,x,y,z+r)
        for dx,z in [(56,145),(67,127),(65,98)]:
            x=96+side*dx
            for y in range(5):
                rounded(m,(CUT,OCHRE,TILE,INDIGO,TEAL)[y],x-4,y,z-4,x+4,z+4,3)
            oval(m,LIGHT,(x,5,z),(2.5,1.5,2.5))
        # Rosettes and fluted parapet blocks mark the turn, off the service lane.
        jewel_floor(m,96+side*59,111,0,9,8)
        for z in range(48,154,15):
            x=96+side*77
            if 70<=z<=82: continue
            for y,r,col in [(1,2,CUT),(2,2,INDIGO),(3,1,OCHRE),(4,1,IVORY)]:
                rounded(m,col,x-r,y,z-r,x+r,z+r,1)
            b(LIGHT,x,5,z)


def w11():
    m=Model("W11","冥界之门",(193,177,141),-55,(96,1,176))
    m.staff(2,172,"Desert Oasis 墓园",(5,-19,12),(31,15,38),(32,1,18))
    m.staff(190,172,"Desert Oasis 筛沙工",(170,-2,12),(187,15,31),(169,1,17))
    sun_gate(m)
    chamber(m)
    processional(m)
    stairs(m)
    m.notes += ["须独立开挖陵寝 x50..142 y−42..−22 z26..111；天平挑高至 y−14，墓园单独开挖。",
                "阶井 x74..119 z112..170 开挖至 y−39。南入口先向西，北下13格，折返南下13格，再向北下11格。",
                "家属、送葬分走 x86、106 两条直阶，各净宽5格，每12格有停靠台。",
                "天平中央分叉避让动针。地表为双胡狼守卫与日翼门廊，不设传送门。"]
    return m


def corona(m):
    """Two concentric rims. Radius is measured at block centres, including the boundary pixel."""
    b=m.box
    for i in range(-90,91):
        x=150+i
        for j in range(-90,91):
            y=117+j
            r=sqrt(i*i+j*j)
            if r<59.5 or r>=90.5:
                continue
            angle=float(np.degrees(np.arctan2(j,i)))%360
            a=abs((angle+15)%30-15)
            if r<66.5:
                if 70<=angle<=97 or 250<=angle<=263:
                    continue
                band=floor(r-59.5)
                mat=[SUN,AMBER,OCHRE,INDIGO,OCHRE,AMBER,SUN][band]
                if band==3 and a<1.2:
                    mat=LIGHT
                b(mat,x,y,91,x,y,97)
                if band in (2,3,4):
                    b(UMBER,x,y,93,x,y,95)
                continue
            if r<71.5:
                continue
            t=r-71.5
            # Bevels, stepped inner lip, inlaid solar clock and raised tips around the rim.
            mat=[SUN,AMBER,RUST,UMBER,SUN,OCHRE,AMBER,OCHRE,SUN,AMBER,
                 OCHRE,OCHRE,AMBER,RUST,OCHRE,SUN,SUN,AMBER,OCHRE][int(t)]
            depth=[5,6,6,5,8,8,7,7,7,7,7,7,7,7,7,8,9,8,6][int(t)]
            if 5<=t<14:
                if abs((angle+2.5)%5-2.5)<.47:
                    mat=SUN
                if abs(a-15)<1 and 7<t<12:
                    mat=INDIGO
                if abs(t-9.6)+a*1.26<5.5:
                    mat=SUN if a*1.26+abs(t-9.6)>3 else RED
                    depth=8
            if 81<=r<=90.5 and a<=3.5:
                # Twelve tongues of flame within the outline; only the centre chip is true gold.
                wedge=a/(3.55-.25*(r-81))
                if wedge<=1:
                    depth=9
                    mat=AMBER if wedge>.7 else SUN
                    if 84<=r<85 and a<.36:
                        mat=GOLD
                    elif 82<=r<83 and a<.5:
                        mat=LIGHT
            b(mat,x,y,95-depth,x,y,95-depth+1)
            b(mat,x,y,95+depth-1,x,y,95+depth)
            if t<2 or t>=17 or a<.55 or 3<t<4 or 14<t<15:
                b(OCHRE if t<=4 or t>=14 else AMBER,x,y,97-depth,x,y,93+depth)
            if mat==GOLD:
                b(SUN,x,y,96-depth)
                b(SUN,x,y,94+depth)
    # Two narrow radial clasps anchor the separated arcs. They do not enter the
    # aperture or close either of the two prescribed angular gaps.
    for side in (-1,1):
        for r in range(64,75):
            half=3 if r in (65,66,71,72) else 1
            b(SUN if half>1 else OCHRE,150+side*r,117-half,92,150+side*r,117+half,96)
        oval(m,INDIGO,(150+side*69,117,97),(2.2,2.5,2))
        b(GOLD,150+side*69,117,99)


def oval(m,mat,center,radii,tilt=0,power=2):
    """Carve a single rounded mass. Tilt inclines the longitudinal axis in side view."""
    x,y,z=center
    rx,ry,rz=radii
    i=max(0,ceil(x-rx)); I=min(m.w-1,floor(x+rx))
    j=max(m.lo,ceil(y-ry)); J=min(m.hi,floor(y+ry))
    k=max(0,ceil(z-rz-abs(tilt))); K=min(m.d-1,floor(z+rz+abs(tilt)))
    if i>I or j>J or k>K:return
    yy,zz,xx=np.ogrid[j:J+1,k:K+1,i:I+1]
    dy=(yy-y)/ry
    keep=abs((xx-x)/rx)**power+abs(dy)**power+abs((zz-z-dy*tilt)/rz)**power<=1.00001
    m.region(i,j,k,I,J,K)[keep]=mat


def cord(m,mat,*pts):
    """Sweep a tapered round tool along a sequence of (x, y, z, radius) knots."""
    for a,b in zip(pts,pts[1:]):
        count=max(1,ceil(max(abs(i-j) for i,j in zip(a[:3],b[:3]))*1.3))
        for step in range(count+1):
            x,y,z,r=(i+(j-i)*step/count for i,j in zip(a,b))
            oval(m,mat,(x,y,z),(r,r,r))


def shell(a,thickness):
    """Preserve every exterior cell and sculpted recess. Hollow enclosed stone only."""
    inside=a!=0
    for _ in range(thickness):
        tmp=np.zeros_like(inside)
        tmp[1:-1,1:-1,1:-1]=(inside[1:-1,1:-1,1:-1]&inside[:-2,1:-1,1:-1]&inside[2:,1:-1,1:-1]
                              &inside[1:-1,:-2,1:-1]&inside[1:-1,2:,1:-1]
                              &inside[1:-1,1:-1,:-2]&inside[1:-1,1:-1,2:])
        inside=tmp
    a[inside]=0


def applique(m,x,y,mat,depth=1,low=0,high=None):
    """Lay real trim along the varying depth of a stone carving."""
    row=m.a[y-m.lo,low:high,x]
    places=np.flatnonzero(row)
    if not len(places): return
    end=int(places[-1])
    row[end:min(len(row),end+depth)]=mat


def cat_base(m):
    # Long boat-shaped throne with a protruding step under the front feet.
    b=m.box
    for y in range(17):
        q=(0,0,1,1,2,3,4,4,4,4,4,3,2,1,0,0,1)[y]
        mat=(SLATE,TILE,CUT,OCHRE,SLATE,INDIGO,TILE,BRICK,BRICK,TILE,INDIGO,
             OCHRE,IVORY,SUN,SLATE,TILE,BRICK)[y]
        rounded(m,mat,1+q,y,21+q,81-q,165-q,14)
        rounded(m,mat,12+q,y,134,67-q,176-q,10)
        if 1<y<14:
            b(AIR,10,y,33,72,y,148)
            b(AIR,21,y,147,58,y,166)
    for x in range(23,58,5):
        b(OCHRE,x,6,171,x+1,10,172)
        b(GLYPH,x,8,173)
    for z in range(42,147,10):
        for x in (5,77):
            b(OCHRE,x,5,z,x,11,z+3)
            b(CUT,x,7,z+1,x,9,z+2)


def cat_body(m):
    # Hip far behind the breastbone. The haunches bear the weight at either side of a
    # narrow waist. A gap between the forelegs reads all the way down to the plinth.
    oval(m,TILE,(39,50,65),(26,39,34),7)
    oval(m,INK,(37,86,78),(22,41,28),16)
    oval(m,INK,(35,109,95),(23,32,24),7)
    oval(m,INK,(34,130,101),(20,28,21),5)
    for s in (-1,1):
        hip=39+s*20
        oval(m,TILE,(hip,51,65),(16,35,31),3)
        oval(m,INK,(hip,49,74),(15,31,26),6)
        # Bent knee, hock and top of the hind paw, separated by an undercut.
        oval(m,TILE,(hip+2*s,58,84),(13,21,18),-5)
        cord(m,INK,(hip+2*s,55,88,11),(hip+3*s,36,72,9),(hip+4*s,24,62,8))
        oval(m,INK,(hip+3*s,23,87),(12,9,26),-5)
        for q in (-1,0,1):
            oval(m,TILE,(hip+3*s+q*6,22,107-abs(q)*2),(4,6,10))
        # Raised shoulders and forearm tapering to the carpus.
        x=36+s*13
        oval(m,TILE,(x,94,98),(14,27,20),6)
        cord(m,INK,(x,95,107,13),(x+2*s,74,104,10),(x,54,114,8),
             (x,36,124,8),(x,28,133,10))
        oval(m,INK,(x,74,110),(10,27,12),-6)
        oval(m,TILE,(x,29,136),(12,12,18),-6)
        oval(m,INK,(x,24,142),(12,9,15))
        for q in (-1,0,1):
            toe=x+q*7
            oval(m,TILE,(toe,23,153-abs(q)*3),(4.8,7,10))
            oval(m,INK,(toe,22,157-abs(q)*3),(4.1,5,7))
            oval(m,OCHRE,(toe,21,162-abs(q)*3),(1.7,3.3,3.1),2)
        for y,mat in [(38,OCHRE),(40,TEAL),(42,INDIGO),(44,SUN)]:
            oval(m,mat,(x,y,123-(y-38)*.52),(9.5,1.8,10))
    # Curled tail trails around the rear, emerges beside the inner knee, then hooks up
    # towards the paw. This visible hook stays below the aureole.
    cord(m,TILE,(43,38,46,6),(57,30,34,6),(69,23,36,6),(74,22,60,5.7),
         (74,22,99,5.5),(78,22,120,5.4),(85,26,126,5),(86,34,123,4.8),
         (82,42,118,4.5),(77,44,119,4),(74,40,122,3))
    for x,y,z in [(86,29,125),(86,33,124),(85,37,121)]:
        oval(m,OCHRE,(x,y,z),(5,1.3,5))
    # Five splayed rows of faience and gold form a wesekh collar, wrapped round the neck.
    for y in range(85,129):
        for x in range(9,62):
            i=x-35
            t=y-87-.033*i*i
            if 0<=t<31:
                band=int(t)
                col=(OCHRE,SUN,AMBER,INDIGO,TEAL,TEAL,INDIGO,SUN,OCHRE,SEA,
                     INDIGO,INDIGO,TEAL,SKY,SUN,OCHRE,AMBER,INDIGO,TEAL,TEAL,
                     INDIGO,OCHRE,SUN,AMBER,INDIGO,TEAL,IRIS,INDIGO,OCHRE,SUN,OCHRE)[band]
                if band in (4,5,10,11,12,13,18,19,25,26) and i%5==0:
                    col=SUN
                applique(m,x,y,col,3,83,133)
            if -6<t<=0 and i%4==0:
                applique(m,x,y,AMBER if t<-4 else SUN,2,83,130)
    # Pectoral scarab and its suspended solar drop.
    oval(m,OCHRE,(35,94,119),(9,10,5))
    oval(m,SUN,(35,94,122),(8,9,3))
    oval(m,INDIGO,(35,94,124),(6,7,2))
    oval(m,TEAL,(35,94,126),(4,5,1))
    cord(m,OCHRE,(35,90,127,1),(35,98,127,1))
    oval(m,GOLD,(35,100,126),(1,1,1))
    oval(m,OCHRE,(35,82,121),(2,4,2))
    # A stepped triangular brace, hidden behind the gold ring in the principal view.
    cord(m,BRICK,(51,102,89,6),(62,97,87,5),(69,96,92,4))


def cat_head(m):
    # Cheekbones flow into muzzle and chin. A broad brow slopes towards the bridge of
    # the nose. The ears sweep back, leaving space for the horns and solar crown.
    for s in (-1,1):
        for y in range(110,174):
            t=(y-110)/63
            w=round(np.interp(t,[0,.3,.65,1],[21,27,29,20]))
            for u in range(max(9,w-10),w+1):
                k=round(104+8*t+7*sin(pi*t)+.52*(w-u))
                z=round(83-9*sin(pi*t))
                c=OCHRE if u==w or u==w-10 else INDIGO if (y-u//3)%7<5 else SUN
                m.box(UMBER,34+s*u,y,z,34+s*u,y,k)
                m.box(c,34+s*u,y,k-2,34+s*u,y,k)
                m.box(c,34+s*u,y,z,34+s*u,y,z+1)
                if u>=w-1:
                    # Bands chase the curve around the temples. Keep a solid gold
                    # binding at the hems, and a lapis field behind the ear ornaments.
                    for zz in range(z,k+1):
                        n=(y+round(.006*(zz-95)**2))%8
                        trim=(SUN,OCHRE,INDIGO,INDIGO,SEA,INDIGO,INDIGO,INK)[n]
                        if min(zz-z,k-zz)<2 or y<=112: trim=OCHRE
                        m.box(trim,34+s*u,y,zz)
        # Ear cups, not flat triangles.
        for y in range(153,194):
            t=(y-153)/40
            inner=round(7+17*t);outer=round(28-4*t)
            for u in range(inner,outer+1):
                dz=round(3+13*(1-t))
                z=round(103-9*t)
                off=min(u-inner,outer-u)
                tip=z+dz+max(0,3-off)
                m.box(INK,34+s*u,y,z-dz,34+s*u,y,tip)
                col=INK if off<1 else OCHRE if off==1 else BROWN if off==2 else UMBER
                m.box(col,34+s*u,y,tip-1,34+s*u,y,tip)
        for y in (158,163):
            oval(m,OCHRE,(34+s*27,y,108),(3.6,1.8,6))
        # Inset circlet on the headdress read from both side views.
        for j in range(-9,10):
            y=138+j
            w=round(np.interp((y-110)/63,[0,.3,.65,1],[21,27,29,20]))
            for dz in range(-9,10):
                r=sqrt(j*j+dz*dz)
                if r>9: continue
                c=OCHRE if r>8 else SUN if r>6.5 else INDIGO if r>5 else TEAL
                for u in (w,w+1):
                    m.box(c,34+s*u,y,98+dz)
        oval(m,OCHRE,(34+s*29,138,98),(2,2.3,2.3))
    oval(m,INK,(34,149,106),(26,26,31),-4)
    oval(m,INK,(34,138,118),(19,17,21),2)
    for s in (-1,1):
        oval(m,INK,(34+13*s,144,118),(12,12,15),3)
        oval(m,TILE,(34+s*5,136,134),(8,6.7,10))
    oval(m,INK,(34,131,134),(9,5,8))
    oval(m,TILE,(34,146,134),(5,9,6),-4)
    for dx in range(-25,26):
        d=abs(dx)
        for y in range(127,169):
            col=None
            if 4<=d<=21:
                v=y-148-(d-4)*.43
                lid=4.15*(1-abs((d-12.5)/8.5)**1.65)
                if -lid-2.1<v<lid+2.15: col=INK
                if -lid-1<v<lid+1: col=OCHRE
                if -lid<=v<=lid:
                    col=SUN if v<1 else AMBER
                    if abs(d-12)<1.05 or (abs(d-12)<2 and abs(v)<1.55):col=INK
                    if d==14 and 0<v<1.1: col=LIGHT
                if abs(v-lid-4.1)<.75:col=OCHRE
                if abs(v+lid+3)<.8 and d>=7:col=TEAL
                if 15<=d<=17 and 142<y<147:col=INDIGO
            if d>20 and abs(y-(155+.65*(d-20)))<1.25:col=SUN
            if 136<=y<=141 and d<=y-136: col=UMBER if y<141 else OCHRE
            if (d==0 and 134<=y<=137) or (d<=8 and y==133+(d-4)**2//7):col=INK
            if 10<=d<=21 and any(abs(y-(q+.24*(d-10)))<.55 for q in (134,138)):col=OCHRE
            if col is not None: applique(m,34+dx,y,col,2,111)
    # Crown with a raised centre disc, twin swept horns and a uraeus on the brow.
    for y in range(159,171):
        for x in range(11,58):
            u=y-163-.011*(x-34)**2
            if -2<=u<=3:
                applique(m,x,y,SUN if u<-1 or u>1.5 else INDIGO,3,92)
    for s in (-1,1):
        cord(m,OCHRE,(34+s*4,169,111,3),(34+s*13,177,107,3.2),
             (34+s*16,188,106,2.7),(34+s*14,197,105,2),(34+s*9,201,104,1))
        cord(m,SUN,(34+s*3,169,114,1.5),(34+s*12,177,110,1.5),
             (34+s*15,188,109,1.5),(34+s*13,196,107,1))
    oval(m,OCHRE,(34,170,111),(9,6,10))
    for dx in range(-13,14):
        for j in range(-13,14):
            r=sqrt(dx*dx+j*j)
            if r<=13.4:
                color=OCHRE if r>12 else SUN if r>10 else AMBER if r>8 else RED
                m.box(color,34+dx,188+j,102,34+dx,188+j,109)
    # Feathered uraeus crest. The tips reach the prescribed top at y=217.
    for u,ht in ((0,217),(-5,213),(5,213),(-10,207),(10,207)):
        s=1 if u>0 else -1 if u<0 else 0
        cord(m,INDIGO,(34+u//2,195,102,2),(34+u,ht-6,100,2.1),(34+u+s,ht-1,99,1))
        cord(m,SUN,(34+u//2,195,104,1),(34+u,ht-6,102,1),(34+u+s,ht-1,100,1))
    oval(m,OCHRE,(34,164,134),(4,6,4))
    oval(m,TEAL,(34,165,137),(2,4,2))
    m.box(GOLD,34,165,139)


def sun_deck(m):
    b=m.box
    # Two curving stone aprons tie the solar axis to the feet without drawing a
    # rectangular foundation around the suspended aureole.
    for s in (-1,1):
        for u in range(17,93):
            x=150+s*u
            z=round(156+10*sin((u-17)*pi/75))
            r=round(9+10*(abs(u-54)/38)**2)
            for y in range(3):
                b([SLATE,OCHRE,IVORY][y],x,y,z-r+y,x,y,z+r-y)
            b(INDIGO,x,2,z-1,x,2,z+1)
            for j in (-1,1):
                b(TEAL,x,2,z+j*(r-3))
                if u%9==0:
                    b(OCHRE,x,3,z+j*(r-3))
                    b(GLYPH,x,4,z+j*(r-3))
            if u%8==0: b(GLYPH,x,2,z)
    for dx in range(-17,18):
        z=147+dx*dx//35
        b(CUT,150+dx,0,z-6,150+dx,2,z)
    for y in range(4):
        rounded(m,[SLATE,CUT,OCHRE,IVORY][y],125, y,140,175,190,5)
    jewel_floor(m,150,161,3,18,17)
    for s in (-1,1):
        for x in (150+s*5,150+s*7,150+s*21):
            m.path(x,143,x,183,3,INDIGO if abs(x-150)==5 else OCHRE)
        x=150+s*24
        b(CUT,x,4,145,x,4,185)
        for z in range(146,184,5):
            b(GLYPH,x,4,z)
            b(LIGHT,x-s,3,z)
        for z in (141,189):
            l,u=sorted((150+s*6,150+s*20))
            b(CUT,l,4,z,u,4,z)
    for z in range(184,191):
        y=min(3,(190-z)//2)
        b(AIR,145,y+1,z,155,4,z)
        b(IVORY,145,y,z,155,y,z)
        for x in (145,155):
            b(INDIGO,x,y,z)
    m.targets += [(150,4,183),(150,4,156),(150,4,140),(130,4,159),(170,4,159)]


def w12():
    m=Model("W12","永恒日轮",(301,191,226),-8,(150,1,190))
    cat_base(m)
    cat_body(m)
    cat_head(m)
    shell(m.a[17-m.lo:,:,0:96],3)
    m.a[:,:,205:] = m.a[:,:,:96][:,:,::-1]
    corona(m)
    sun_deck(m)
    # Keep all sight lines through the 119-block aperture clear, even at the fingertips.
    y,x=np.ogrid[-59:60,-59:60]
    assert not np.any(m.a[58-m.lo:177-m.lo,:,91:210].transpose(0,2,1)[x*x+y*y<59.5**2])
    assert np.array_equal(m.a[:,:,:60],m.a[:,:,:240:-1])
    m.notes += ["主日轮直径181，厚19，内孔143。副轮直径133，净孔119，留两段角缺口，东西两侧以短金扣相连。",
                "坐姿黑猫前爪伸展，日冕羽尖 y217。两侧以肩后斜托衔接，日轮为中空镶边静态壳。",
                "南端入口由 y0 登至 y3 仪台。环下临时施工架及灯控系统不在成品内。"]
    return m


BUILDERS = {"W10":w10,"W11":w11,"W12":w12}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("codes", nargs="*")
    parser.add_argument("--out",type=Path,default=OUTPUT)
    args=parser.parse_args()
    if args.out.resolve() != OUTPUT.resolve():
        parser.error("The only output allowed for these models is WondersV3/Sand")
    for code in args.codes or BUILDERS:
        model=BUILDERS[code.upper()]()
        model.save(args.out)
        del model
        gc.collect()


if __name__ == "__main__":
    main()
