"""Forge Halls, MCC V3 W07–09. Python 3.12 + numpy. No world or schematic input.

    python -B north.py --out <folder> [W07 W08 W09]

All design coordinates are (east, up, south) and inclusive. Air is a keep mask.
"""
import argparse
import gc
import json
import math
from pathlib import Path

import numpy as np


# Stone, hearth, ivory and metal. No gravity, ticking fluids, block entities or fire.
AIR = 'air'
SL, BR, TL, PB = 'cobbled_deepslate', 'deepslate_bricks', 'deepslate_tiles', 'polished_deepslate'
CUT, GY, GN = 'polished_andesite', 'tuff_bricks', 'polished_tuff'
OB, BL, BS, BB = 'black_concrete', 'blackstone', 'polished_basalt', 'polished_blackstone_bricks'
R, OR, YL, DK = 'red_terracotta', 'orange_terracotta', 'yellow_terracotta', 'brown_terracotta'
CU, CLAY, IV, BONE = 'waxed_exposed_cut_copper', 'terracotta', 'smooth_sandstone', 'calcite'
COAL, HOT, LIT = 'gray_terracotta', 'red_concrete', 'shroomlight'


class Model:
    def __init__(self, code, name, sx, sz, lo, hi, entrance, origin):
        self.lo, self.hi, self.sx, self.sz = lo, hi, sx, sz
        self.a = np.zeros((hi - lo + 1, sz, sx), np.uint8)
        self.ids = {AIR: 0}
        self.meta = dict(code=code, name=name, entrance=entrance, reserves=[], notes=[],
                         cityXZ=origin, sizeXYZ=[sx, hi-lo+1, sz], ymin=lo, ymax=hi)

    def id(self, mat):
        return self.ids.setdefault(mat, len(self.ids))

    def view(self, x, y, z, X, Y, Z):
        return self.a[max(0, y-self.lo):max(0, Y+1-self.lo), max(0, z):max(0, Z+1), max(0, x):max(0, X+1)]

    def box(self, mat, x, y, z, X, Y, Z):
        self.view(x, y, z, X, Y, Z)[:] = self.id(mat)

    def reserve(self, name, a, b):
        self.meta['reserves'].append(dict(name=name, min=a, max=b))

    def oval(self, mat, center, radii, wall=0, clip=None):
        x,y,z = center
        u,v,w = radii
        l,h,k,r,H,K = clip or (0,self.lo,0,self.sx-1,self.hi,self.sz-1)
        l,h,k = max(l,math.ceil(x-u)), max(h,math.ceil(y-v)), max(k,math.ceil(z-w))
        r,H,K = min(r,math.floor(x+u)), min(H,math.floor(y+v)), min(K,math.floor(z+w))
        if l>r or h>H or k>K:
            return
        X = np.arange(l,r+1,dtype=np.float32)[None,None,:]-x
        Z = np.arange(k,K+1,dtype=np.float32)[None,:,None]-z
        for y0 in range(h,H+1,16):
            y1 = min(y0+15,H)
            Y = np.arange(y0,y1+1,dtype=np.float32)[:,None,None]-y
            mask = (X/u)**2 + (Y/v)**2 + (Z/w)**2 <= 1
            if 0 < wall < min(radii):
                mask &= (X/(u-wall))**2 + (Y/(v-wall))**2 + (Z/(w-wall))**2 >= 1
            self.view(l,y0,k,r,y1,K)[mask] = self.id(mat)

    def sweep(self, mat, nodes, scale=(1,1,1), clip=None):
        """Connected tapered sweep through (x,y,z,radius) stations."""
        for a,b in zip(nodes,nodes[1:]):
            steps = max(1, math.ceil(math.dist(a[:3], b[:3])*1.35))
            for i in range(steps+1):
                x,y,z,r = (p+(q-p)*i/steps for p,q in zip(a,b))
                self.oval(mat, (x,y,z), tuple(max(.93,r*s) for s in scale), clip=clip)

    def clear_reserves(self):
        for r in self.meta['reserves']:
            box = self.view(*r['min'], *r['max'])
            assert box.size == math.prod(b-a+1 for a,b in zip(r['min'], r['max']))
            box.fill(0)

    def save(self, folder):
        self.clear_reserves()
        e = self.meta['entrance']
        x,y,z = e
        assert self.a[y-self.lo-1,z,x] and not self.view(x,y,z,x,y+2,z).any()
        # Use clay for wide courses and concealed surfaces. Reserve copper for rhythmic pins.
        for y,layer in enumerate(self.a):
            zs,xs=np.nonzero(layer==self.ids[CU])
            replace=((xs+zs)//3+(y+self.lo)//2)%6 != 0
            layer[zs[replace],xs[replace]]=self.id(CLAY)
        counts = np.bincount(self.a.ravel(), minlength=len(self.ids))
        palette = ['minecraft:'+k for k in self.ids]
        self.meta['blockCount'] = int(self.a.size-counts[0])
        self.meta['sections32'] = sum(1 for y in range(0,len(self.a),32)
            for z in range(0,self.sz,32) for x in range(0,self.sx,32)
            if self.a[y:y+32,z:z+32,x:x+32].any())
        self.meta['materials'] = {k:int(n) for k,n in zip(palette[1:],counts[1:]) if n}
        path = folder/self.meta['code']
        np.savez_compressed(path.with_suffix('.npz'), blocks=self.a, palette=np.array(palette), ymin=self.lo)
        path.with_suffix('.json').write_text(json.dumps(self.meta, ensure_ascii=False, indent=2)+'\n', encoding='utf-8')
        print(path.name, self.a.shape, self.meta['blockCount'], 'blocks,', self.meta['sections32'],
              'sections,',len(self.meta['reserves']), 'reserves', flush=True)


def profile(m, mat, nodes, axis='y', power=2, clip=None):
    """Loft through sections normal to Y (X,Z) or Z (X,Y). Local grids only."""
    table=np.array(nodes,float).T
    for k in range(int(table[0,0]),int(table[0,-1])+1):
        x,v,a,b=(np.interp(k,table[0],row) for row in table[1:])
        l,r=max(0,math.ceil(x-a)),min(m.sx-1,math.floor(x+a))
        n=max(0 if axis=='y' else m.lo,math.ceil(v-b))
        s=min(m.sz-1 if axis=='y' else m.hi,math.floor(v+b))
        if n>s or l>r:
            continue
        if axis=='y':
            if not m.lo<=k<=m.hi:
                continue
            layer=m.a[k-m.lo,n:s+1,l:r+1]
        else:
            if not 0<=k<m.sz:
                continue
            layer=m.a[n-m.lo:s+1-m.lo,k,l:r+1]
        u,w=np.ogrid[n:s+1,l:r+1]
        mask=(np.abs((w-x)/a)**power+np.abs((u-v)/b)**power <= 1)
        if clip:
            mask &= clip(k,u,w)
        layer[mask]=m.id(mat)


def hollow(m, bottom, layers=3):
    """Keep a continuous skin even where muscle, ribs and rock interpenetrate."""
    a=m.a[bottom-m.lo:]
    keep=a!=0
    for _ in range(layers):
        core=np.zeros_like(keep)
        core[1:-1,1:-1,1:-1]=(keep[1:-1,1:-1,1:-1] & keep[:-2,1:-1,1:-1] &
            keep[2:,1:-1,1:-1] & keep[1:-1,:-2,1:-1] & keep[1:-1,2:,1:-1] &
            keep[1:-1,1:-1,:-2] & keep[1:-1,1:-1,2:])
        keep=core
    a[keep]=0


def vein(m, nodes, lo, hi, mat=LIT, width=0.7, depth=1):
    """Cut a glowing line directly into the south face without suspended pixels."""
    for (x,y),(X,Y) in zip(nodes,nodes[1:]):
        for t in np.linspace(0,1,1+math.ceil(math.hypot(X-x,Y-y)*2)):
            u,v=x+t*(X-x),y+t*(Y-y)
            for i in range(max(0,math.ceil(u-width)),min(m.sx,math.floor(u+width)+1)):
                for j in range(max(m.lo,math.ceil(v-width)),min(m.hi,math.floor(v+width))+1):
                    if (i-u)**2+(j-v)**2>width**2:
                        continue
                    row=m.a[j-m.lo,lo:hi+1,i]
                    hits=np.flatnonzero(row)
                    if len(hits):
                        p=hits[-1]
                        row[max(0,p-depth+1):p+1]=m.id(mat)


def crag(m,x,z,h,lean,dz,w,d,mat=BL):
    """Split and leaning rock tooth, with a bevel on its southern arris."""
    if h<15:
        profile(m,mat,[(-3,x,z,w,d),(0,x,z,w,d),
                       (h//2,x+lean*.25,z+dz*.25,w*.64,d*.68),
                       (h,x+lean*.65,z+dz*.65,2,2)],power=1.4)
        return
    profile(m,mat,[(-3,x,z,w,d),(h//4,x+lean*.15,z,w*.93,d*.82),
        (int(h*.69),x+lean*.57,z+dz*.6,w*.56,d*.56),
        (h-3,x+lean,z+dz,2.7,3),(h,x+lean,z+dz,1,1)],power=1.35)
    profile(m,SL if mat==BL else BB,[(0,x+w*.1,z+d*.8,w*.28,d*.3),
        (h//2,x+lean*.37,z+dz*.39+d*.61,w*.16,d*.17),
        (int(h*.89),x+lean*.87,z+dz*.9+d*.19,1.6,1.7)],power=1.4)


def precinct(m, left, right, end):
    """Winding low causeways skirt the rock; preserve the hut and receiving ports."""
    b=m.box
    mid=m.sx//2
    for side,(title,a,d) in enumerate((left,right)):
        l,_,n=a
        r,_,s=d
        for z in range(8,end+1):
            t=(z-8)/(end-8)
            margin=round(2+8*math.sin(math.pi*t)**2+2*math.sin(5*math.pi*t)**2)
            x=m.sx-1-margin if side else margin
            w=round(5+2*math.cos(z*.22)+3*math.sin(math.pi*t)**2)
            b(SL,x-w,-2,z,x+w,0,z)
            b(GY,x-2,0,z,x+2,0,z)
            if z%19==0:
                q=x+(-3 if side else 3)
                b(PB,q,1,z,q,2,z)
                b(YL,q,3,z,q,3,z)
        for k in range(mid+1):
            z=end-2-round(13*math.sin(k*math.pi/mid)**2)
            x=m.sx-1-k if side else k
            w=round(5+2*math.sin(k*.31)+k*.035)
            b(BR,x,-2,z-w,x,0,z+w)
            b(GN,x,0,z-2,x,0,z+2)
        # Tapered ledges hide the sharp seam at the outside of the causeway.
        for k in range(29,end,16):
            xx=17 if not side else m.sx-18
            radius=13+int(3*math.sin(k*.2))
            m.oval(SL,(xx,-2,k),(radius,3.8,15),clip=(0,-6,0,m.sx-1,0,m.sz-1))
        b(GY,l-4,-1,n-4,r+4,0,s+4)
        b(CUT,l-4,0,s+3,r+4,0,s+3)
        m.reserve('Cavern '+title, a,d)
        port = l-1 if side else r+1
        m.reserve(title+'地面收发', (port,1,25),(port,4,25))


def gantry(m,x,z,h,w):
    b=m.box
    for i in (-1,1):
        p=x+i*w
        b(PB,p-1,0,z-1,p+1,h,z+1)
        for y in range(2,h,8):
            b(CUT,p-2,y,z-2,p+2,y,z+2)
        m.sweep(GN, [(p,h-5,z,1.25),(x+i*2,h,z,1.4)])
    b(TL,x-w-1,h,z-1,x+w+1,h+1,z+1)


def mirrored(m,mid,mat,nodes,scale=(1,1,1),clip=None):
    for s in (1,-1):
        m.sweep(mat,[(mid+s*(x-mid),y,z,r) for x,y,z,r in nodes],scale,clip)


def throat():
    m=Model('W07','地狱之喉',181,165,-51,92,[90,1,164],[24,403])
    b,o=m.box,m.oval
    def pair(mat,nodes,scale=(1,1,1)):
        mirrored(m,90,mat,nodes,scale)
    precinct(m,('矿场',(5,-2,12),(22,18,29)),('冶炼厂',(158,-2,12),(175,8,29)),162)
    m.reserve('Cavern 矿井独占柱',(8,-51,15),(19,-1,26))
    m.reserve('独立提升井',(42,1,37),(50,29,45))
    # Twin broken ridges, with no straight line around the southern forecourt.
    for y in range(-5,1):
        o(SL,(90,y,83),(72+y,1,79+y))
    b(GY,23,-1,23,157,0,27)
    b(BR,38,-1,34,142,0,46)
    for side in (-1,1):
        for j,(offset,z,h,dx,dz,w,d) in enumerate([
                (31,54,90,11,-9,22,17),(48,68,78,16,-12,19,23),
                (62,83,60,7,-6,15,24),(37,101,68,22,-10,21,24),
                (54,113,47,13,-5,18,23),(58,129,28,9,-4,15,19),
                (24,78,74,8,-2,17,21),(14,49,80,6,-8,14,12)]):
            height=h+(2 if j==0 and side==1 else (-1)**j*side*4 if j else -6)
            crag(m,90+side*offset,z,height,side*dx,dz,w,d,BL if j%3 else 'obsidian')
        for x,y,z in [(48,82,74),(71,55,96),(62,43,118),(36,79,63)]:
            crag(m,90+side*x,z,y-3*side,side*5,-4,8,12,TL)
        for pts in [[(56,4),(61,17),(56,21),(61,30),(59,43),(66,58)],
                    [(39,9),(46,21),(42,27),(52,43),(49,48),(55,66)],
                    [(45,28),(38,37),(39,42)],[(61,17),(69,25),(67,33)]]:
            curve=[(90+side*x,y) for x,y in pts]
            vein(m,curve,35,140,R,1.7)
            vein(m,curve,35,140,OR,1)
            vein(m,curve,35,140,LIT,.56)
    for side in (-1,1):
        for z,h in [(52,38),(81,51),(109,36),(131,25)]:
            crag(m,90+side*62,z,h,side*7,-7,12,17,BS)
    for x in (58,72,90,108,122):
        m.sweep(SL,[(x,1,40,9),(x,33,47,7),(x,54,52,6)],(1,1,1.8))
        for h in (6,18,30):
            b(BR,x-7,h,36,x+7,h+1,49)
    # Crushed occiput, narrow rear vault, long downward-sloping nasal roof.
    profile(m,IV,[(49,90,52,21,19),(68,90,58,39,26),(78,90,58,42,26),
        (92,90,53,32,24),(104,90,48,23,21),(115,90,43,17,16),
        (132,90,36,15,13),(140,90,35,13,9)],'z',1.55)
    pair(BONE,[(50,66,72,5),(63,78,77,7),(79,81,81,5),(88,79,90,4)],
         (1,.87,1.45))
    pair(IV,[(49,55,77,8),(43,45,89,7),(43,39,103,5),
             (51,34,115,5),(64,31,121,8),(75,31,129,6)],(1,1.1,1))
    pair(BONE,[(43,47,91,4),(40,41,103,3),(49,34,116,3),
               (63,31,124,5),(77,32,137,3)])
    # Recessed eye sockets, angular brows and long cheek arches surround real voids.
    for side in (-1,1):
        x=90+side*24
        o(OB,(x,56,89),(16,15,17))
        o(AIR,(x,55,98),(14.6,13.7,17.7))
        o(AIR,(90+side*37,53,101),(7,8,12))
    pair(IV,[(45,71,78,3),(53,71,87,6),(63,68,94,6),
             (74,62,100,5.5),(81,52,111,4)])
    pair(BONE,[(45,74,79,1),(54,74,90,4.5),(63,71,97,4),
               (75,64,104,3.8),(82,54,118,3)])
    pair(IV,[(48,50,91,4),(58,42,100,4),(70,43,109,4),(78,48,114,4)])
    pair(BONE,[(49,51,95,2),(57,43,104,3),(69,45,113,2.8),(78,50,119,3.4)])
    pair(CUT,[(54,12,99,10),(48,12,114,9),(58,8,130,7),(71,4,142,4)])
    pair(IV,[(46,17,106,6),(49,14,120,6),(62,8,135,4),(76,6,143,2.7)])
    # Fracture through the rostrum, opening into a recessed, empty nasal fissure.
    profile(m,OB,[(115,90,37,5,7),(130,90,35,10,12),(140,90,32,10,12)],'z',1.25)
    profile(m,AIR,[(121,90,35,3,6),(135,90,33,8,12),(145,90,31,10,14)],'z',1.3)
    pair(BONE,[(79,71,94,3),(83,61,109,4),(84,52,123,4),(80,41,139,3)])
    m.sweep(AIR,[(93,50,137,4),(97,47,140,3),(101,41,141,2)])
    for curve in [[(83,81),(87,75),(84,71),(89,63),(86,58),(92,50),(91,43)],
                  [(87,74),(79,71),(76,66)],[(111,74),(109,69),(117,66)],
                  [(46,40),(51,38),(52,35)]]:
        vein(m,curve,70,143,COAL,1.35)
        vein(m,curve,70,143,OR,.6)
    # Mouth and tooth roots. Keep the entire loading throat open.
    b(AIR,69,1,94,111,23,146)
    for x,z,h,y in [(52,114,9,32),(57,119,12,31),(62,123,8,30),(68,129,11,31),
                    (73,133,6,30),(77,138,6,31)]:
        pair(IV,[(x,y,z,3.5),(x+1,y-h,z+2,1)])
        if x<68:
            pair(BONE,[(x-1,10,z+4,2.9),(x,10+h*.8,z+7,1.1)])
    # Thick weathered roots and recurved scimitars; tips clear the rim rock.
    pair(IV,[(60,14,113,10),(48,12,125,9),(35,14,136,8),(22,23,142,7.4),
             (15,36,145,6.4),(13,49,144,5.6),(16,61,141,4.4),
             (23,72,135,3.2),(33,81,127,1.8),(39,85,119,.94)])
    pair(BONE,[(40,12,136,4.4),(27,18,143,4),(18,31,149,3.4),
               (14,45,148,3),(16,59,144,2.3),(23,72,137,2),
               (33,81,128,1.6),(39,85,119,.94)])
    for x,y,z,r in [(53,13,120,10.6),(47,12,126,9.7)]:
        pair(CU,[(x,y,z,r),(x-1,y,z+1,r)],(.81,1,.81))
    hollow(m,2,3)
    # Remove the four isolated nasal chips at the two saw cuts.
    for x in (87,93):
        b(AIR,x,24,134,x,24,134)
    for x in (83,97):
        b(AIR,x,27,140,x,27,140)
    b(AIR,41,1,36,51,31,46)
    b(BR,40,0,35,52,0,47)
    b(GY,44,0,26,48,0,36)
    b(AIR,118,1,94,125,5,139)
    b(GN,118,0,94,125,0,139)
    b(AIR,23,1,23,157,5,27)
    b(AIR,75,1,147,115,8,150)
    # Two graded beds. The moving components are explicitly absent.
    for x,left,right in [(80,75,85),(112,104,114)]:
        for z in range(36,149):
            y=round(np.interp(z,[36,73,89,98,105,148],[23,23,7,7,0,0]))
            b(BR,left,y-1,z,right,y,z)
            b(CUT,left,y+1,z,left,y+1,z)
            b(CUT,right,y+1,z,right,y+1,z)
            if z%8==0:
                b(CU,left,y+2,z,left,y+2,z)
                b(CU,right,y+2,z,right,y+2,z)
                if y>4:
                    gantry(m,(left+right)//2,z,y-2,4)
        for j,(z,Z,lo,hi) in enumerate([(36,73,24,29),(74,81,16,28),(82,89,8,20),
                                        (90,98,8,13),(99,105,1,12),(106,148,1,5)]):
            # Leave graded supports underneath slope envelopes.
            for k in range(z,Z+1):
                y=round(np.interp(k,[36,73,89,98,105,148],[23,23,7,7,0,0]))
                b(AIR,x-1,y+1,k,x+1,y+5,k)
            if j in (0,3,5):
                m.reserve(('原矿' if x==80 else '废料')+('上料','筛分','出料')[(0,3,5).index(j)],
                          (x-1,lo,z),(x+1,hi,Z))
    m.reserve('侧轴与离合',(122,1,96),(124,4,128))
    m.reserve('急停',(120,1,135),(120,3,135))
    m.reserve('牙根控制台',(90,1,139),(90,3,139))
    # Overseer's lane passes under the teeth, isolated from both ore streams.
    b(PB,86,-1,27,94,0,164)
    b(AIR,87,1,27,93,5,164)
    for x in (86,94):
        b(GN,x,1,40,x,1,147)
        for z in range(43,147,8):
            b(BR,x,1,z,x,3,z)
            b(YL,x,4,z,x,4,z)
    for x in (88,92):
        b(CUT,x,0,28,x,0,164)
    for x in (59,121):
        # Low gabled abutments flank the last two hoppers.
        for i in range(6):
            b(TL,x-5+i,1+i,138,x+5-i,1+i,144)
        b(GN,x-2,2,144,x+2,4,145)
        b(OR,x-1,3,146,x+1,3,146)
    for x in (74,106):
        for z in (151,158):
            b(PB,x-2,0,z-2,x+2,1,z+2)
            b(BR,x-1,2,z-1,x+1,5,z+1)
            b(CU,x-1,5,z-1,x+1,5,z+1)
            b(OR,x,6,z,x,7,z)
    for z in range(34,164,8):
        b(OR,90,0,z,90,0,z)
    m.meta['notes']=['原生矿场、矿井、冶炼厂另挂，保护盒与井重叠两层。', '坡道为静态承床，变坡处逐格留净高5，轴、提升机、筛线、控制台另装。', '居民走山麓弯道，南门穿过破裂鼻骨。熔痕为固定菌光体和陶瓦。']
    return m

def chain(m, start, end, index):
    """Alternate normal/binormal planes on an sagging suspension line."""
    a,b = np.array(start,float),np.array(end,float)
    span=b-a
    u=np.cross(span,[0,1,0])
    u/=np.linalg.norm(u)
    count=max(3, round(np.linalg.norm(span)/6.6))
    def at(t):
        return a+t*span+np.array([0,-12*t*(1-t),0])
    for i in range(count):
        p,q=at(i/count),at((i+1)/count)
        v=q-p
        v/=np.linalg.norm(v)
        side=u if (i+index)%2 else np.cross(u,v)
        # Rounded octagonal links; joint pins share one face with each neighbour.
        rim=[(0,0),(.12,1.45),(.27,2.1),(.73,2.1),(.88,1.45),(1,0),
             (.88,-1.45),(.73,-2.1),(.27,-2.1),(.12,-1.45),(0,0)]
        path=[(*((1-t)*p+t*q+offset*side),.97) for t,offset in rim]
        m.sweep(PB if i%2 else GN,path)
        m.oval(CU if i%3==0 else BB,p,(1.22,1.22,1.22))
    m.oval(BB,b,(4.5,4,4.5))
    m.oval(CU,b,(3.5,3,3.5))


def anchor(m,x,z,h):
    """A forged claw with split prongs and two copper cinches."""
    side=-1 if x<92 else 1
    foot=x+side*4
    for y in range(-5,h+2):
        t=max(0,y/h)
        u=round(foot+side*(6*math.sin(t*math.pi)-4*t))
        w=round(np.interp(t,[0,.11,.38,.78,.91,1],[11,9,5,4,6,3]))
        ring=any(abs(y-k)<1.1 for k in (8,h*.27,h*.81,h-7))
        if ring:
            w+=1
        for dz in range(-w,w+1):
            r=min(w,w*3//2-abs(dz))
            m.box(CU if ring else BB,u-r,y,z+dz,u+r,y,z+dz)
            if r>=4 and abs(dz)<=w-3 and y not in (0,h-2):
                m.box(AIR,u-r+2,y,z+dz,u+r-2,y,z+dz)
        if not ring:
            m.box(BS,u-2,y,z+w,u+2,y,z+w+1)
            m.box(OR if y%9 else LIT,u,y,z+w+1,u,y,z+w+1)
    for d in (-1,1):
        m.sweep(BL,[(x,h-9,z,4),(x+d*6,h-3,z,2),(x+d*7,h+4,z,1)])
    m.oval(CU,(x,h-3,z),(4,4,5))
    m.oval(LIT,(x,h-3,z+4),(2,2,1.8))


def heart_shell(m):
    # Separate tilted ventricular masses meeting at a single offset apex.
    blood='red_nether_bricks'
    ash='nether_bricks'
    profile(m,blood,[(22,107,74,2,2),(31,103,74,12,10),(46,98,76,26,20),
        (65,91,78,35,30),(82,87,76,34,28),(95,81,73,20,18),(102,79,73,8,9)])
    profile(m,R,[(28,108,79,5,7),(43,108,81,16,16),(67,110,83,24,24),
        (80,112,82,24,26),(94,116,80,18,19),(101,118,76,10,12),(104,118,75,3,4)])
    profile(m,HOT,[(39,87,82,8,8),(55,77,83,18,18),(76,71,83,22,25),
        (92,70,78,20,21),(99,68,75,15,16),(104,68,75,6,7)])
    m.oval(blood,(65,93,84),(16,14,16))
    m.oval(R,(124,91,86),(14,12,14))
    # Ascending aorta, hooked arch and a slanting pulmonary trunk.
    m.sweep(blood,[(80,87,84,11),(85,109,82,10),(93,117,76,10),
                   (105,118,68,9),(114,110,61,8),(111,88,59,7)])
    m.sweep(R,[(98,78,92,10),(98,96,93,9),(107,107,91,8),(131,114,86,6)])
    for x,y,z,r,dx,dz in [(88,115,79,5,-5,3),(99,119,71,5,0,-2),
                           (110,113,65,4,7,-5),(68,100,71,6,-6,-3)]:
        tip=min(132,y+13)
        profile(m,blood,[(y,x,z,r+1,r+1),(tip-2,x+dx,z+dz,r,r),
                         (tip,x+dx,z+dz,r+.8,r+.8)])
        for j,mat in enumerate([OR,ash,AIR]):
            m.oval(mat,(x+dx,tip,z+dz),(r-j,1+j*1.33,r-j))
    m.sweep(ash,[(119,110,89,3.5),(136,116,85,4.5)])
    m.sweep(OR,[(127,113,87,3),(135,116,85,3)])
    # Major coronary cords break the contour and wrap the sides.
    for pts in [[(101,35,88,2),(90,47,97,3),(86,66,105,4),(94,83,104,5),(101,94,95,6)],
                [(93,82,104,4),(75,83,106,3),(60,79,101,2),(53,68,92,1)],
                [(90,70,103,3),(113,82,106,4),(129,90,99,3),(136,91,84,2)],
                [(112,39,86,1),(119,55,98,2),(131,68,95,2),(135,75,84,3)],
                [(66,57,90,2),(56,70,94,2),(53,84,91,3),(64,102,84,3)]]:
        m.sweep(blood,pts)
    for j,line in enumerate([
            [(104,29),(101,42),(92,51),(94,56),(85,65),(91,73),(89,77),
             (97,88),(97,97),(106,107),(127,113)],
            [(93,53),(103,63),(111,66),(116,73),(127,78),(131,86)],
            [(90,73),(76,78),(65,77),(55,84)],[(77,78),(70,67),(67,57)],
            [(104,63),(104,69),(111,75)],[(97,88),(83,96),(80,103)],
            [(107,43),(118,50),(120,57)],[(66,92),(71,85),(78,82)]]):
        scale=1 if j==0 else .56
        vein(m,line,72,115,ash,3.8*scale)
        vein(m,line,72,115,OR,2.75*scale)
        vein(m,line,72,115,LIT,1.58*scale)
    # Lesser vessels sweep around the right ventricle toward the dorsal face.
    for path in [[(113,39,80,1),(123,48,84,2),(133,62,86,2),
                  (137,75,82,3),(136,83,75,3),(130,94,68,1.7)],
                 [(134,62,86,1.5),(130,62,70,1.5),(124,71,61,1.5)],
                 [(136,80,80,2),(135,82,94,1.6),(129,87,98,1.2)]]:
        m.sweep(blood,[(x-1,y,z,r+1.7) for x,y,z,r in path])
        m.sweep(OR,path)
        m.sweep(LIT,[(x+r*.82,y,z,max(1,r*.5)) for x,y,z,r in path])
    hollow(m,19,3)


def furnace():
    m=Model('W08','狱心熔炉',185,169,-25,132,[92,1,168],[225,403])
    b=m.box
    precinct(m,('铁匠铺',(5,-2,12),(22,8,29)),('冶炼厂',(162,-2,12),(179,8,29)),166)
    # The natural pit is widest at the broken lip, narrow at the magma scar.
    z,x=np.ogrid[0:169,0:185]
    theta=np.arctan2(z-80,x-92)
    noise=3*np.sin(7*theta)+1.5*np.cos(13*theta)
    dist=np.hypot(x-92,z-80)-noise
    for y in range(-25,1):
        r=70+y*.42
        deck=m.a[y+25]
        deck[(dist<=r+5)&(dist>r-2)]=m.id(SL if y%5 else BR)
        if y==0:
            deck[(dist<r+6)&(dist>r-3)]=m.id(PB)
            deck[(dist<r+2)&(dist>r)]=m.id(CU)
        if y==-25:
            deck[dist<r+1]=m.id(TL)
            deck[np.abs(dist-44)<2]=m.id(R)
            deck[np.abs(dist-30)<1]=m.id(OR)
            deck[(dist<44)&(np.abs(np.sin(5*theta+dist*.17))<.11)]=m.id(LIT)
    for x in (27,157):
        b(GY,x-3,-1,23,x+3,0,60)
    b(GY,21,-1,23,42,0,27)
    b(GY,142,-1,23,163,0,27)
    # Back supports are tall. Shorter forward hooks frame the two ventricles.
    towers=[(34,49,113),(49,27,127),(135,29,123),(151,51,108),
            (157,99,94),(143,131,72),(42,132,82),(27,98,100)]
    targets=[(65,91,67),(79,90,60),(109,89,62),(126,86,71),
             (131,76,90),(117,66,101),(70,64,99),(54,78,90)]
    heart_shell(m)
    for i,(x,z,h) in enumerate(towers):
        side=-1 if x<92 else 1
        crag(m,x+side*2,z,32+i%3*5,side*10,-7,13,15,BL)
        crag(m,x-side*6,z+7,24+i%3*4,-side*6,-6,8,12,TL)
        anchor(m,x,z,h)
        chain(m,(x,h-3,z),targets[i],i)
    hollow(m,-6,2)
    for x in (76,96):
        b(BS,x,38,64,x,66,86)
        b(CU,x,39,64,x,39,86)
        for z in (64,85):
            b(TL,x-1,37,z-1,x+1,67,z+1)
        for y in (40,47,56,64):
            b(BB,x-1,y,63,x+1,y+1,87)
            b(CU,x-1,y,64,x+1,y,86)
        for z in (68,73,78,83):
            b(PB,x-1,40,z,x+1,65,z)
    b(BB,76,37,63,96,39,87)
    b(BB,95,40,87,96,65,87)
    m.reserve('匠魂机房 19×23×26',(77,40,64),(95,65,86))
    # Low landing and two short horns below the inspection bridge.
    for x in (86,98):
        b(BB,x-1,-20,140,x+1,9,148)
        b(CU,x-1,7,140,x+1,8,148)
    b(BR,73,-1,149,119,0,164)
    b(BR,100,-1,130,134,0,154)
    b(BR,53,-1,149,136,0,154)
    for x in (79,104):
        for z in (131,141):
            b(TL,x-2,-24,z-2,x+2,0,z+2)
    for z in range(112,169):
        y=min(12,max(0,157-z))
        b(PB,87,y-2,z,97,y,z)
        b(GN,89,y,z,95,y,z)
        for x in (87,97):
            b(BB,x,y+1,z,x,y+1,z)
            if z%6==0:
                b(CU,x,y+2,z,x,y+2,z)
    b(TL,87,13,112,97,14,112)
    for x in (87,97):
        m.sweep(TL,[(x,10,112,1.7),(x,-16,145,1.8)])
    # Three flights, with the first and third directly over one another.
    b(BR,78,-1,149,84,0,158)
    for flight,(x,sign,z0,base,run) in enumerate(((78,-1,150,0,14),(82,1,136,14,13),(78,-1,149,27,13))):
        for i in range(run+1):
            z=z0+sign*i
            y=base+i
            b(GN,x,y-1,z,x+2,y,z)
            for edge in (x-1,x+3):
                b(BB,edge,y-1,z,edge,y+1,z)
        for col in (x-1,x+3):
            b(TL,col,-4,z,col,y,z)
        if flight<2:
            start,end=sorted((z,z+sign*3))
            b(BR,77,y-1,start,85,y,end)
            b(AIR,78,y+1,start,84,y+4,end)
            b(CU,77,y+1,z+3*sign,85,y+1,z+3*sign)
    b(BB,77,38,87,85,40,136)
    b(AIR,78,41,87,84,45,136)
    b(PB,78,40,87,84,40,136)
    for x in (77,85):
        b(TL,x,41,93,x,42,136)
    # Below the catwalk, arch ribs transfer its weight to the stair and lift frames.
    for x in (77,85,100,108):
        for z in range(96,137,8):
            y=37 if x<90 else 40
            b(CU,x,y-1,z,x,y,z)
            if z<136:
                m.sweep(BB,[(x,y-1,z,1),(x,y-5,z+4,1),(x,y-1,z+8,1)])
        m.sweep(BB,[(x,35,97,1.4),(x,32,109,1.6),(x,32,124,1.5),(x,36,136,1.6)])
    b(BR,76,38,87,108,40,94)
    b(AIR,78,41,87,105,45,94)
    b(AIR,78,40,85,84,45,87)
    b(BR,78,39,85,84,39,87)
    # Independent cargo lift with its own cantilever walkways at ground and furnace level.
    for x in (100,108):
        for z in (136,144):
            b(BS,x,-6,z,x,48,z)
        b(BB,x,47,136,x,48,144)
    b(TL,100,47,136,108,48,144)
    b(BR,100,41,85,108,42,136)
    b(CUT,99,40,88,99,41,94)
    b(AIR,99,42,88,99,45,94)
    b(AIR,100,43,87,106,46,94)
    b(AIR,101,43,95,107,46,136)
    b(BB,100,43,96,100,44,135)
    b(BB,108,43,96,108,44,135)
    for z in range(98,137,9):
        b(CU,100,40,z,108,40,z)
        b(CU,77,37,z,85,37,z)
    m.reserve('货梯扫区',(101,1,137),(107,46,143))
    m.reserve('冷却与浇铸台',(96,45,81),(99,49,86))
    m.reserve('南侧操作台',(92,41,92),(92,43,92))
    m.reserve('燃料接口',(74,41,71),(76,44,73))
    m.reserve('分拣与入料',(121,1,136),(126,5,139))
    m.reserve('东侧货井上料通道',(103,46,74),(105,48,137))
    m.reserve('出液至模具管槽',(96,46,75),(97,47,83))
    m.reserve('货井上料立管',(103,46,74),(105,62,76))
    m.reserve('炉顶上料横管',(86,61,74),(105,62,76))
    m.reserve('内炉上料口',(84,60,74),(88,63,76))
    m.meta['notes']=['11×11×18 内炉与全部岗位另挂，机房严格留空。', '八链分接锚爪，南侧双锚外移、降高，正面保留检修栈桥及货梯。', '陶瓦与菌光体表现熔流，无真实熔岩。坑中空气为保留位，选址需提前清出深渊。']
    return m




def ridge(m):
    # A wind-scoured knoll with a sloping perimeter under the animal, not a plinth.
    b=m.box
    z,x=np.ogrid[0:275,0:321]
    angle=np.arctan2(z-134,x-161)
    edge=np.hypot((x-161)*.92,z-134)+4*np.sin(angle*9)+5*np.cos(angle*15)
    for y in range(-12,1):
        level=m.a[y+12]
        radius=121+1.2*y
        mask=(edge<=radius)&((y in (-12,0))|(edge>radius-5)|((x+z)%38==0))
        level[mask]=m.id(TL if y%4==0 else SL)
    for side in (-1,1):
        for k in (0,1,2,4,6,9,10,11):
            z=44+k*15
            x=160+side*round(107-abs(z-128)*.26+math.sin(k*2)*7)
            h=round(6-3*math.sin(k*1.83))+(5 if k in (1,6) else 2)
            crag(m,x,z,h,side*7,-8,13+k%4,17,[SL,BL,BS][k%3])
    # A sinuous approach to the overlook and a continuous level western walk.
    for z in range(49,247):
        x=round(36-13*math.sin(math.pi*(z-60)/189)**2+3*math.sin((z-60)*.084))
        w=11+round(3*math.sin(z*.17))
        b(SL,x-w,-4,z,x+w,0,z)
        b(BR,x-3,0,z,x+3,0,z)
        b(GN,x-1,0,z,x+1,0,z)
        if z%17==0:
            b(BB,x-4,1,z,x-4,3,z)
            b(OR,x-4,4,z,x-4,4,z)
    for x in range(32,240):
        z=round(np.interp(x,[32,60,119,159,209,239],[239,248,259,254,242,216]))
        w=11+round(3*math.sin(x*.18))
        b(SL,x,-5,z-w,x,0,z+w)
        b(BR,x,0,z-3,x,0,z+3)
        b(GN,x,0,z-1,x,0,z+1)
    for x,z in [(139,43),(239,29),(210,219),(90,180)]:
        m.oval(BL,(x,-3,z),(30,9,26),clip=(0,-12,0,320,0,274))
    for y in range(6):
        m.oval(TL if y%2 else PB,(160,y,258),(30-y,1,16-y*.5),
               clip=(0,y,0,320,y,274))
    b(AIR,154,1,269,166,6,274)
    for y in range(6):
        b(GN,154,0,274-y,166,y,274-y)
    for side in (-1,1):
        m.sweep(CU,[(160+side*10,5,268,1),(160+side*18,5,259,1),
                    (160+side*11,5,248,1)],clip=(0,5,0,320,5,274))
        for k in (0,6):
            x=160+side*(20-k)
            b(BB,x-1,6,256-k,x+1,8,258-k)
            b(LIT,x,9,257-k,x,9,257-k)


def hoof(m,x,y,z,dx):
    """Splayed paired hoof walls, with a recess between the toes."""
    for s in (-1,1):
        u=x+s*6
        profile(m,OB,[(y,u+dx,z+4,5.2,10),(y+3,u+dx,z+5,6,11),
                      (y+9,u+dx//2,z+1,6,9),(y+13,x+s*4,z-2,5,7)],power=3.2)
        m.sweep(BS,[(u+dx+s*3,y+2,z+12,1.5),(u+s*2,y+9,z+5,1.5)])
        m.sweep(BB,[(u+dx+s*5,y+2,z+6,2),(u+s*4,y+8,z-2,2)])
    m.oval(BB,(x,y+11,z-3),(12,6,11))
    m.oval(CU,(x,y+13,z-4),(12,1.7,11))


def limbs(m):
    # Forelegs. West elbow flexed and lifted, east leg planted in full extension.
    profile(m,BL,[(20,79,244,9,10),(23,84,228,10,13),(35,86,205,12,14),(48,89,186,13,14),
        (58,95,170,16,19),(71,104,171,22,23),(87,108,179,26,28),
        (106,116,170,24,24),(125,133,158,15,21)],power=2.4)
    m.sweep(COAL,[(110,103,187,18),(98,78,183,16),(94,60,183,10),
                  (84,36,204,8),(86,25,226,8)])
    hoof(m,79,10,246,-4)
    profile(m,BL,[(8,221,161,10,11),(21,219,154,9,12),(40,216,148,12,15),
        (53,212,152,15,16),(67,204,165,21,23),(86,198,175,26,30),
        (110,189,167,28,25),(128,182,160,15,18)],power=2.2)
    m.sweep(COAL,[(203,103,181,18),(211,77,166,15),(217,56,152,9),
                  (224,34,147,7),(221,17,157,6)])
    hoof(m,221,0,165,3)
    # Hip, stifle, hock and pastern have different bends on each side.
    profile(m,COAL,[(10,234,26,9,11),(29,231,22,11,12),(40,224,37,13,16),
        (56,218,66,17,21),(75,211,67,24,26),(92,202,65,27,29),
        (111,194,68,20,24),(119,190,72,11,15)])
    m.sweep(BL,[(209,80,47,19),(224,55,49,13),(233,34,29,9),(236,21,23,6)])
    hoof(m,234,0,29,4)
    profile(m,BL,[(10,131,87,10,12),(24,131,71,9,11),(36,135,61,14,15),
        (51,136,86,16,23),(74,137,71,24,28),(97,144,69,24,26),(112,151,75,12,20)])
    m.sweep(COAL,[(133,88,86,15),(128,57,89,11),(125,35,69,8),(124,19,80,6)])
    hoof(m,131,0,91,-3)
    # Flank locks and fetlock barbs trail towards the rear.
    for x,y,z,side in [(85,44,190,-1),(214,43,150,1),(228,43,42,1),(131,47,77,-1)]:
        for i in range(3):
            m.sweep(BB,[(x+side*(9-i*2),y+i*7,z+i*3,6),
                        (x+side*(16-i*2),y-9+i*6,z-13+i*4,1)])
    # The forearm armour runs with the bone rather than around a vertical tube.
    for x,y,z,dx in [(86,31,214,-1),(218,28,152,1),(231,26,26,1),(131,26,71,-1)]:
        m.sweep(BB,[(x,y-6,z+6,13),(x,y+6,z-6,15)],(1,.72,.87))
        for d in (-5,5):
            m.oval(CU,(x,y+d,z-d),(14,1.7,12))
        m.sweep(OR,[(x+dx*12,y-4,z+4,1.3),(x+dx*14,y+5,z-5,1.4)])


def charge(m):
    """Low forward thrust of the head, turning west across the line of charge."""
    def pair(mat,nodes,scale=(1,1,1)):
        mirrored(m,143,mat,nodes,scale)
    profile(m,COAL,[(153,155,97,44,34),(175,151,91,51,41),(194,145,79,56,43),
        (207,142,73,51,39),(219,139,66,43,33),(232,134,57,33,26),
        (245,129,47,24,21),(257,124,40,20,14)],'z',2.2)
    pair(BL,[(95,92,184,14),(96,75,203,14),(109,56,214,15),
             (121,42,228,11)],(1,1.3,1))
    # Blade ears, ear notches, trailing cheek hackles, jutting mandible.
    for s in (-1,1):
        shift=7+s*4
        ear=lambda dx:143+s*dx
        profile(m,BL,[(87,ear(39),195,14,13),(100,ear(49),199,21,12),
                       (114,ear(64),197,17,9),(126+shift,ear(74),190,9,7),
                       (133+shift,ear(78),184,1,1)],power=1.45)
        m.sweep('red_nether_bricks',[(ear(47),99,208,8),(ear(63),113,205,7),
                                     (ear(75),126+shift,196,1)],(1,.9,.56))
        for i in range(4):
            m.sweep(BB if i%2 else BL,[(ear(37),90-i*9,207-i,9),
                (ear(56),84-i*10,201-i,7),(ear(69-i),80-i*12,185-i*2,1)])
    profile(m,BL,[(199,146,50,34,17),(217,139,42,33,18),(235,133,32,25,13),
                  (250,125,27,22,9),(258,123,28,15,6)],'z',2.3)
    # Swept eyebrow ridge, deep orbital shadow, a narrow incandescent slit.
    for s in (-1,1):
        def face(d,y,z,r):
            return (139+s*d,y,z,r)
        m.sweep(OB,[face(45,86,211,7),face(33,79,225,8),face(17,72,235,6)])
        m.sweep(R,[face(44,87,217,4),face(32,79,232,4.8),face(17,74,241,2)])
        m.sweep(LIT,[face(43,87,221,1.2),face(32,80,236,2.8),face(19,75,242,1.1)])
        m.sweep(BB,[face(56,103,199,3),face(42,97,219,7),
                    face(30,87,231,7),face(15,80,238,5)])
        m.sweep(BS,[face(54,105,202,2),face(41,100,222,3),
                    face(30,91,235,3),face(16,82,242,2)])
        m.sweep(BL,[face(43,71,219,4),face(32,69,229,5),face(21,62,238,3)])
    # Nasal keel, mouth line, hide folds, and two inset oblique nostrils.
    profile(m,BL,[(209,143,91,13,17),(227,137,76,16,16),
                  (243,130,58,18,15),(257,123,44,19,10)],'z',1.56)
    profile(m,OB,[(225,134,39,29,6),(241,128,34,27,4),(257,123,30,19,3)],'z',2)
    profile(m,DK,[(242,128,45,22,14),(254,123,42,27,15),
                  (262,121,40,26,14),(266,120,40,21,12)],'z',2.8)
    for s in (-1,1):
        m.sweep(COAL,[(120+s*13,45,265,5.4),(120+s*9,38,266,5.4)])
        m.sweep(OB,[(120+s*13,45,268,4.8),(120+s*9,38,269,4.3)])
        m.sweep(AIR,[(120+s*13,45,271,4.05),(120+s*9,38,272,3.6)])
        m.sweep(BS,[(141+s*7,102,211,3),(134+s*12,78,235,3),(123+s*13,56,253,2)])
    # Broad projecting tusk roots and continuously curving upper hooks.
    for side in (-1,1):
        def arc(spine):
            return [(137+side*d+(0 if side<0 else max(0,d-35)*.29),
                     y+side*max(0,y-41)*.077,z-side*5,r) for d,y,z,r in spine]
        m.sweep(IV,arc([(26,46,228,13),(39,37,237,12),(58,32,246,10.8),
                       (78,36,251,10),(95,47,254,9),(106,63,254,8.1),
                       (110,81,250,7),(108,96,244,6),(102,109,235,4.6),
                       (93,120,220,3.3),(85,131,204,1.8),(76,138,187,.96)]))
        m.sweep(BONE,arc([(39,35,245,5),(58,31,253,5),(78,35,258,4),
                          (95,46,260,4),(106,63,260,3.5),(110,81,255,3),
                          (108,96,248,2.8),(102,109,238,2.5),(93,120,222,2),
                          (85,131,205,1.6),(76,138,187,.96)]))
        for d,y,z,r in [(36,39,235,13.8),(45,35,240,12.9)]:
            m.sweep(CU,arc([(d,y,z,r),(d+2,y-1,z+1,r)]),(.6,1,1))
        m.sweep(IV,arc([(34,52,224,7),(47,57,234,5),
                        (56,67,238,3),(59,81,234,1)]))
    # A flame-split forehead breaks the dark wedge along the bridge of the nose.
    for p in [[(131,62),(136,74),(135,85),(144,95),(141,109),(152,120)],
              [(136,82),(123,91),(119,102)],[(143,96),(153,98),(161,108)]]:
        vein(m,p,181,249,R,3)
        vein(m,p,181,249,OR,1.7)
        vein(m,p,181,249,LIT,.85)


def beast(m):
    profile(m,BL,[(29,185,83,12,18),(43,185,84,38,32),(67,178,86,52,42),
        (92,173,86,52,41),(117,167,88,48,41),(138,161,89,56,46),
        (158,156,91,64,51),(178,151,91,62,51),(193,148,89,51,42),
        (207,144,84,36,31)],'z',2.1)
    limbs(m)
    # A coarse, flared shoulder mantle and slope from high withers to low poll.
    for s in (-1,1):
        for i in range(4):
            x=158+s*(24+i*10)
            m.sweep(COAL if i%2 else BB,[(x,122-i*6,179,19-i),
                (x+s*7,115-i*7,158,16),(x+s*8,100-i*8,139,9),
                (x+s*9,84-i*8,128,1.5)],(1,.9,1.2))
            m.sweep(BS,[(x+s*8,126-i*6,176,3),(x+s*15,114-i*6,157,2),
                        (x+s*9,93-i*8,137,1)])
        for i in range(6):
            x=161+s*(47+int(4*math.sin(i)))
            z=92+i*9
            m.sweep(COAL if i%2 else BL,[(x,103,z,9),(x+s*5,84,z-10,7),
                                      (x+s*2,67,z-15,4),(x-s*5,54,z-14,1)])
    m.sweep(BL,[(185,102,50,8),(194,95,30,6),(203,80,20,4),(199,64,16,3)])
    m.sweep(BB,[(199,69,17,3),(196,56,14,7),(202,41,15,1)])
    charge(m)
    # Swept stacks of broken rock form one bristling crest from brow to haunch.
    for i,z in enumerate(range(61,216,8)):
        cx=round(184-(z-55)*.23)
        h=round(np.interp(z,[61,108,140,173,191,215],[120,122,134,142,134,109]))
        for d in range(-3,4):
            if z<=170 and abs(d)<3:
                continue
            x=cx+d*14
            y=h-abs(d)*5
            height=17+round(7*math.sin(d*4.2+i*3.57))+(7 if z>165 else 0)
            m.sweep(BB if (d+i)%2 else BL,[(x,y-12,z,10),
                (x+d*2,y+5,z-6,7),(x+3*d,y+height,z-20,1)],(.7,1,1))
            m.sweep(BS if (i+d)%4 else R,[(x+d*2,y,z,2.6),
                (x+3*d,y+height,z-20,1)],(.8,1,.8))
    for s in (-1,1):
        for i in range(3):
            # Outward facing slashes continue from the ears across the shoulders.
            m.sweep(BS if i!=1 else R,[(157+s*(59-i*2),109-i*8,184,3.3),
                (157+s*(69-i*2),102-i*8,164,4.2),(157+s*(67-i*2),90-i*8,145,1.2)])
    # Dorsal spines rise toward the loaded shoulder. Fire runs back along their edges.
    for s in (-1,1):
        for j in range(5):
            x=160+s*(58+j*2)
            h=127-j*7
            pts=[(x-s*8,h,186-j*3,6),(x+s*3,h-3,170-j*2,5),
                 (x+s*7,h-8,156-j*2,4),(x+s*6,h-18,147-j*2,1)]
            m.sweep(BB,pts)
            m.sweep(BS if j%2 else R,[(xx+s*(r-.5),yy+1,zz,max(1,r*.43)) for xx,yy,zz,r in pts])
    # Sloped segmented saddle ribs are tied into exterior shoulder plates.
    for s in (-1,1):
        for k,z in enumerate((87,117,147)):
            xx=160+s*(61 if k!=0 else 52)+(9 if k==0 else 0)
            line=[(160+s*7,143,z,5),(160+s*38,145,z,6),
                  (160+s*56,137,z-3,6),(xx+s*10,116,z-7,6),
                  (xx+s*13,98,z-10,5),(xx+s*11,82,z-6,4),(xx,67,z+2,2)]
            m.sweep(BB,line,(1,1,1.62))
            for dz in (-6,6):
                m.sweep(CU,[(x+s*3,y+2,t+dz,1.9) for x,y,t,_ in line])
            for a,r,mat in [(0,13,TL),(2,11,CU),(4,8,BL),(5,6,R),(6,3,LIT)]:
                m.oval(mat,(xx+s*(13+a),99,z-10),(3,r,r))
            m.sweep(IV,[(xx+s*14,92,z-9,4),(xx+s*17,81,z-6,3),(xx+s*14,68,z-2,1)])
    # Central vertebrae carry the shrine while both elongated slots stay open.
    profile(m,BB,[(113,160,123,18,58),(133,160,123,12,56),
                  (139,160,123,10,51),(146,160,123,14,54)],power=3)
    for z in range(81,178,16):
        m.box(CU,150,130,z-2,170,143,z+2)
    # Cap the fractured mane directly below the reserved cutouts.
    m.oval(BL,(182,127,165),(11,8,14))
    m.reserve('背殿左侧天隙',(108,134,70),(149,141,178))
    m.reserve('背殿右侧天隙',(171,134,70),(212,141,178))


def sanctuary(m):
    """A stepped molten altar with freestanding horn buttresses and a vaulted gate."""
    b=m.box
    for y in range(142,150):
        w=54-abs(145-y)*2
        for z in range(68,181):
            half=w-max(0,abs(z-124)-34)
            b(CU if y in (144,148) else TL,160-half,y,z,160+half,y,z)
    # Open south face with staggered blind arcades on the flanks.
    for s in (-1,1):
        for i,z in enumerate((81,102,124,146,167)):
            x=160+s*(42-abs(i-2)*3)
            h=166+(2-abs(i-2))*7
            for y in range(149,h+1):
                w=6 if y<153 or y>h-4 else 4
                b(BS if y%7 else CU,x-w,y,z-5,x+w,y,z+5)
                b(R,x+s*4,y,z-2,x+s*4,y,z+2)
                if 153<y<h-3:
                    b(LIT,x+s*4,y,z,x+s*4,y,z)
            m.sweep(BB,[(x,149,z,6),(x+s*10,h-10,z,5),
                         (x+s*13,h+2,z-3,3),(x+s*10,h+10,z-8,1)],(1,1,1.34))
            m.sweep(CU,[(x+s*4,150,z+5,2),(x+s*13,h-8,z+4,2),
                         (x+s*13,h+2,z,1)])
            if i<4:
                b(R,min(x,160),151,z,max(x,160),154,z+20)
                b(BB,min(x,160),158,z,max(x,160),160,z+20)
        for x in (160+s*16,160+s*28):
            b(BB,x-4,147,162,x+4,174,173)
            b(R,x-3,150,173,x+3,174,174)
            b(OR,x-1,151,175,x+1,172,175)
            for y in (150,166,173):
                b(CU,x-5,y,161,x+5,y+1,176)
        m.sweep(BB,[(160+s*16,169,168,7),(160+s*10,180,168,6),(160,188,168,4)])
        m.sweep(LIT,[(160+s*12,170,175,2),(160+s*9,178,174,1.5),(160,185,172,1.5)])
    # A tapering triangular ridge rises from the spine, echoing the bristles.
    for y in range(162,196):
        h=y-162
        w=round(42*(1-h/36)**1.26)+3
        run=46-h//2
        for z in range(124-run,125+run):
            half=max(2,w-max(0,abs(z-124)-run+9))
            mat=CU if h%8==0 else ('red_nether_bricks' if h%8>=2 else TL)
            b(mat,160-half,y,z,160+half,y,z)
            if h%8==0:
                b(BB,158-half,y,z,160-half,y,z)
                b(BB,160+half,y,z,162+half,y,z)
            elif z%20 in (3,4,5):
                for side in (-1,1):
                    b(OR,160+side*half,y,z,160+side*half,y,z)
    for s in (-1,1):
        for z,h in [(81,166),(102,173),(124,180),(146,173),(167,166)]:
            x=160+s*(42-abs(z-124)//7)
            profile(m,BL,[(h-1,x,z,8,7),(h+4,x,z,6,6),(h+11,x,z-5,1,1)])
            m.sweep(OR,[(x,h+1,z+6,1.5),(x,h+9,z-2,1.5)])
    b(AIR,152,146,125,168,171,179)
    b(TL,152,144,124,168,145,179)
    b(LIT,157,146,124,163,173,125)
    for z,h in [(92,198),(108,201),(124,204),(140,201),(156,198)]:
        profile(m,BL,[(184,160,z,10,9),(193,160,z,7,6),(h,160,z-6,1,1)])
        m.sweep(OR,[(160,190,z+6,2),(160,h-1,z-5,1)])
    m.reserve('南门净空',(154,146,166),(166,171,178))


def god():
    m=Model('W09','焚世巨神',321,275,-12,204,[160,1,274],[56,24])
    ridge(m)
    beast(m)
    sanctuary(m)
    m.clear_reserves()  # close the hide at the cut faces under the temple
    hollow(m,1,4)
    m.meta['notes']=['西前蹄跨步腾空，东前蹄支撑，两后蹄前收后蹬。西侧弯道与南礼台相接。', '中脊与外侧肋架承托熔火祭殿，保留左右八格天隙及南门。', '南礼台及西侧为步行观礼路线。背殿无常驻岗位，不要求登殿。']
    return m



def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--out', type=Path,
                        default=Path.cwd()/'outputs/sovereign/WondersV3/North')
    parser.add_argument('codes', nargs='*')
    args=parser.parse_args()
    if any(p.casefold() in ('wondersv2','preview-3') for p in args.out.resolve().parts):
        parser.error('protected V2 path')
    args.out.mkdir(parents=True,exist_ok=True)
    builders={'W07':throat,'W08':furnace,'W09':god}
    for code in (args.codes or builders):
        model=builders[code]()
        model.save(args.out)
        del model
        gc.collect()


if __name__=='__main__':
    main()
