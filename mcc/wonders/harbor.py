"""Freeport. Run: python harbor.py [W16 W17 W18] [--out DIR].
Integer lattice, inclusive XYZ boxes; public array layout is Y,Z,X, y=0 is ground.
Only ordinary blocks. Machine paths and staffing spaces are deliberately air.
"""
import argparse
import gc
import json
from collections import deque
from math import cos, sin, pi
from pathlib import Path

import numpy as np

DEFAULT = Path.cwd() / "outputs" / "sovereign" / "WondersV3" / "Harbor"
PAL = ["minecraft:" + name for name in (
    "air deepslate_tiles deepslate_bricks polished_deepslate polished_blackstone "
    "gray_concrete cyan_terracotta blue_terracotta blue_concrete cyan_concrete "
    "polished_andesite stone_bricks light_gray_concrete smooth_stone polished_diorite "
    "white_concrete brown_terracotta orange_terracotta yellow_terracotta waxed_cut_copper "
    "spruce_planks dark_oak_planks white_stained_glass light_blue_stained_glass "
    "sea_lantern black_concrete red_terracotta light_blue_concrete stripped_spruce_wood "
    "yellow_concrete lime_terracotta"
).split()]
(AIR, TILE, BRICK, DARK, BLACK, GRAY, STEEL, NAVY, BLUE, TEAL, METAL, STONE, SILVER,
 SLAB, IVORY, WHITE, RUST, COPPER, BRASS, CU, WOOD, OAK, GLASS, ICE, LIGHT, INK, RED,
 SKY, POST, YELLOW, LIME) = range(len(PAL))


class Yard:
    def __init__(self, code, name, w, d, lo, hi):
        self.code, self.name = code, name
        self.w, self.d, self.lo, self.hi = w, d, lo, hi
        self.blocks = np.zeros((hi-lo+1, d, w), np.uint8)
        self.entrance = (w//2, 1, d-1)
        self.reserves, self.notes, self.checks = [], [], {}

    def region(self, x, y, z, u, v, w):
        assert 0 <= x <= u < self.w and self.lo <= y <= v <= self.hi and 0 <= z <= w < self.d, (x,y,z,u,v,w)
        return self.blocks[y-self.lo:v-self.lo+1, z:w+1, x:u+1]

    def box(self, x,y,z,u,v,w,m):
        self.region(x,y,z,u,v,w)[:] = m

    def point(self, x,y,z,m):
        self.box(x,y,z,x,y,z,m)

    def cut(self, name, x,y,z,u,v,w):
        self.reserves.append(dict(name=name, min=[x,y,z], max=[u,v,w]))

    def line(self, a, b, m, r=(0,0,0), end=None):
        """Sweep rectangular sections. Half-widths can taper independently."""
        dx,dy,dz = (q-p for p,q in zip(a,b))
        n = max(abs(dx),abs(dy),abs(dz),1)
        for i in range(n+1):
            t = i/n
            x,y,z = (round(p+h*t) for p,h in zip(a,(dx,dy,dz)))
            h,k,l = r if end is None else (round(p+(q-p)*t) for p,q in zip(r,end))
            self.box(x-h,y-k,z-l,x+h,y+k,z+l,m)

    def rim(self, x,y,z,u,w,m,th=1):
        self.box(x,y,z,u,y,z+th-1,m)
        self.box(x,y,w-th+1,u,y,w,m)
        self.box(x,y,z,x+th-1,y,w,m)
        self.box(u-th+1,y,z,u,y,w,m)

    def deck(self, x,y,z,u,w,m=METAL,head=0):
        self.box(x,y,z,u,y,w,m)
        self.rim(x,y,z,u,w,DARK)
        if head:
            self.box(x,y+1,z,u,y+head,w,AIR)

    def rail(self, x,y,z,u,w,m=BRASS):
        self.box(x,y+1,z,u,y+1,w,DARK)
        for i in range(x,u+1,6):
            for k in range(z,w+1,6):
                self.box(i,y+1,k,i,y+2,k,m)
        self.box(u,y+1,w,u,y+2,w,m)

    def pier(self, x,z,start,stop,r=2,mat=NAVY):
        b=self.box
        b(x-r,start,z-r,x+r,stop,z+r,mat)
        b(x-r+1,start,z-r,x+r-1,stop,z+r,STEEL)
        b(x-r,start,z-r+1,x+r,stop,z+r-1,mat)
        if r>=2:
            b(x-r+1,start,z-r+1,x+r-1,stop,z+r-1,AIR)
        for i in {start,stop,*range(start+10,stop,12)}:
            self.rim(x-r-1,i,z-r-1,x+r+1,z+r+1,DARK,2)
            if i<stop:
                self.rim(x-r,i+1,z-r,x+r,z+r,BRASS)

    def steps(self, x,z,y,n,sign,width=5,tread=1,rails=True):
        """y is the initial landing height. Travel along +/-Z, beginning at z."""
        b=self.box
        for i in range(n*tread):
            k=z+sign*i
            h=y+1+i//tread
            b(x,h-1,k,x+width-1,h-1,k,DARK)
            b(x,h,k,x+width-1,h,k,IVORY if i%tread==0 else METAL)
            b(x,h+1,k,x+width-1,h+4,k,AIR)
            if rails:
                for j in [x-1,x+width]:
                    b(j,h-1,k,j,h+1,k,BRASS if i%4==0 else NAVY)

    def yard(self, huts, south, front):
        """Ground-only northern crossway, independent delivery loops and south approach."""
        b=self.box
        mid=self.w//2
        for x in (2,self.w-3):
            b(x-2,-1,8,x+2,0,south,STONE)
            b(x-1,0,8,x+1,0,south,METAL)
            for z in range(9,south,8):
                self.point(x,0,z,IVORY)
        for z in (10,south-3):
            b(1,-1,z-2,self.w-2,0,z+2,DARK)
            b(1,0,z-1,self.w-2,0,z+1,SLAB)
        for label,x,y,z,u,v,w in huts:
            self.cut(label,x,y,z,u,v,w)
            self.deck(x-4,0,z-4,u+4,w+4,STONE)
            self.rim(x-3,0,z-3,u+3,w+3,WOOD,3)
            self.rim(x-1,0,z-1,u+1,w+1,BRASS)
            if x<mid:
                b(u+1,-1,w+1,u+3,0,south-2,SLAB)
            else:
                b(x-3,-1,w+1,x-1,0,south-2,SLAB)
        self.deck(mid-12,0,front,mid+12,self.d-1,STONE)
        for x in (mid-9,mid-6,mid+6,mid+9):
            b(x,0,front,x,0,self.d-1,BRASS if abs(x-mid)==6 else NAVY)
        for z in range(front+1,self.d-1,6):
            for side in (-1,1):
                self.line((mid,0,z),(mid+4*side,0,z+2),SILVER)
        for x in (mid-10,mid+10):
            for z in range(front+3,south-8,12):
                if self.code=="W17" and z>168:
                    continue  # the flanking stairs occupy the last light standard
                b(x-1,1,z-1,x+1,2,z+1,DARK)
                b(x,3,z,x,5,z,POST)
                self.point(x,6,z,LIGHT)
                self.point(x,7,z,BRASS)

    def verify_walk(self):
        # Conservative 3-block clearance, 4-neighbour movement with a one-block step.
        air = self.blocks == 0
        stand = ~air[:-3] & air[1:-2] & air[2:-1] & air[3:]
        seen = np.zeros_like(stand)
        tx,ty,tz = self.entrance
        start=(ty-1-self.lo,tz,tx)
        assert stand[start], start
        q=deque([start])
        seen[start]=True
        while q:
            i,z,x=q.popleft()
            for u,w in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
                if not (0<=u<self.w and 0<=w<self.d):
                    continue
                for j in (i,i+1,i-1):
                    if 0<=j<stand.shape[0] and stand[j,w,u]:
                        if not seen[j,w,u]:
                            seen[j,w,u]=True
                            q.append((j,w,u))
                        break
        result={}
        for label,(x,y,z) in self.checks.items():
            if not seen[y-self.lo,z,x]:
                raise AssertionError((label,x,y,z,'not reachable',bool(stand[y-self.lo,z,x])))
            result[label]=[x,y+1,z]
        return result

    def save(self, root):
        for hole in self.reserves:
            self.box(*hole["min"],*hole["max"],AIR)
        for hole in self.reserves:
            assert not self.region(*hole["min"],*hole["max"]).any()
        path=self.verify_walk()
        n=int(np.count_nonzero(self.blocks))
        assert self.blocks[-1].any()
        # Six-face flood, starting at the entrance. Edge contacts do not count as bearings.
        vox=np.pad(self.blocks!=0,1).ravel()
        dx=self.w+2
        layer=dx*(self.d+2)
        x,y,z=self.entrance
        start=(y-self.lo)*layer+(z+1)*dx+x+1
        stack=[start]
        vox[start]=False
        while stack:
            i=stack.pop()
            for j in (i-1,i+1,i-dx,i+dx,i-layer,i+layer):
                if vox[j]:
                    vox[j]=False
                    stack.append(j)
        assert not vox.any(), (self.code,"disconnected blocks",int(vox.sum()))
        del vox
        print(f"{self.code}: {n:,} blocks, {len(self.reserves)} voids, {len(path)} route checks",flush=True)
        meta=dict(code=self.code,name=self.name,entrance=self.entrance,reserves=self.reserves,
                  size=[self.w,self.d,self.hi-self.lo+1],ymin=self.lo,count=n,
                  walkTargets=path,notes=self.notes)
        root.mkdir(exist_ok=True,parents=True)
        np.savez_compressed(root/(self.code+".npz"),blocks=self.blocks,palette=np.array(PAL),ymin=self.lo)
        (root/(self.code+".json")).write_text(json.dumps(meta,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")


def hive():
    h=Yard("W16","万机母巢",205,169,-6,122)
    b,l,d=h.box,h.line,h.deck
    h.yard([("Caledonia 机械师",5,-2,12,23,24,36),
            ("Create Shop",178,-2,12,199,13,34)],164,120)
    h.cut("机械师交接",24,1,25,24,4,25)
    h.cut("商店交接",177,1,22,177,4,22)
    # Foundation beams, not a filled plinth.
    for x in (67,79,102,125,137):
        b(x-2,-6,31,x+2,-2,117,BRICK)
    for z in range(33,119,14):
        b(63,-3,z-1,141,-1,z+1,TILE)
    d(62,0,29,146,131,STONE)
    for x in (25,145):
        d(x,0,106,x+34,111,SLAB)
    for z in (41,66,90,112):
        b(62,0,z,146,0,z+1,DARK)
    # C01: hollow power spine with four isolated glazing tiers and armour splines.
    for x in (97,106):
        for z in (44,68,79,107):
            b(x,0,z,x+1,120,z+1,NAVY)
    for y in range(1,121):
        strip=y%24
        for x in (97,107):
            for z in (46,81):
                b(x,y,z,x,y,z+20,DARK if strip in (0,1,21,22,23) else ICE)
                for k in range(z+2,z+21,6):
                    b(x,y,k,x,y,k+1,STEEL)
        for z in (44,108):
            b(97,y,z,107,y,z,DARK if strip<3 else NAVY)
            b(100,y,z,104,y,z,LIGHT if strip==9 else (BRASS if strip<3 else TEAL))
            for x in (99,105):
                h.point(x,y,z,COPPER)
    for y in (1,20,44,68,92,115,119):
        for k,m in enumerate((TILE,METAL,BRASS)):
            h.rim(95,y+k,42,109,110,m,2)
    d(96,122,45,108,107,METAL)
    for side in (-1,1):
        def X(n):
            return 102+side*n
        # Twin tapered rib frames, one at the back and one returning from the south.
        for mirror in (False,True):
            pts=[(X(x),y,146-z if mirror else z) for x,y,z in
                 [(31,12,40),(23,45,54),(16,83,68),(4,120,72)]]
            h.pier(pts[0][0],pts[0][2],0,15,4)
            for i,(a,c) in enumerate(zip(pts,pts[1:])):
                l(a,c,NAVY,(4,1,5-i),(4,1,4-i))
                for offset,m in ((-3,METAL),(0,BRASS),(3,DARK)):
                    p,q=[(x+offset,y,z+(1 if mirror else -1)*(5-i-j)) for j,(x,y,z) in enumerate((a,c))]
                    l(p,q,m,(0,1,1))
        for y in (20,44,68,92):
            reach=33-(y-20)//12
            for z,s in ((32,1),(114,-1)):
                root=(X(reach),y,z)
                tip=(X(5),y+15,z+16*s)
                l(root,tip,NAVY,(3,2,3),(2,2,2))
                l((X(reach),y-2,z-3*s),(X(5),y+13,z+13*s),BRASS,(1,0,0))
                l((X(reach),y,z),(X(6),y-5,z+9*s),STEEL,(2,1,1))
                l((X(reach),y,z),(X(reach-6),y+11,z+19*s),DARK,(2,1,2))
                h.pier(X(reach),z,y-3,y+4,2)
                b(X(reach)-1,y,z-3*s,X(reach)+1,y+1,z-3*s,CU)
                if y>20:
                    l((X(reach+2),y-20,z),(X(reach),y-3,z),STEEL,(1,1,1))
            # Arched truss in side elevation. Keep the high voids open to the sky.
            for z0,z1 in ((32,73),(114,73)):
                l((X(reach),y,z0),(X(reach-7),y+12,z1),NAVY,(2,1,1))
                l((X(reach),y-2,z0),(X(reach-7),y-2,z1),METAL,(1,1,1))
                for j in range(1,5):
                    z=round(z0+(z1-z0)*j/5)
                    x=X(round(reach-7*j/5))
                    b(x,y-2,z,x,y+round(j*12/5),z,BRASS)
            l((X(reach-7),y+12,73),(X(4),y+8,73),DARK,(1,1,2))
        for z in (32,114):
            h.pier(X(33),z,0,19,3)
    h.cut("动力脊柱轴井",100,0,72,104,122,76)
    # C02: engine room entirely clear, including its floor datum.
    d(47,-1,117,65,141,BRICK)
    for x in (47,65):
        for z in (118,128,140):
            h.pier(x,z,0,12,1)
        b(x,2,119,x,10,139,GLASS)
        b(x,6,119,x,6,139,COPPER)
    d(46,12,116,66,142,STEEL)
    for x in range(48,65,3):
        b(x,13,118,x,13,140,BRASS)
    b(47,10,140,65,11,140,NAVY)
    d(46,0,140,67,161,STONE)
    h.cut("动力间",49,0,119,63,11,139)
    h.cut("动力间入口",53,0,140,59,6,141)
    h.cut("主轴北行",55,5,93,57,7,119)
    h.cut("主轴东行",56,5,93,103,7,95)
    h.cut("主轴入井",101,5,74,103,7,94)
    # C03: side members stop outside the reserved clear envelopes.
    for x in (67,97):
        for z in (43,65,89,102):
            h.pier(x,z,1,40,1)
    for y in (5,17,29,40):
        d(67,y,43,97,102,STEEL)
        h.rim(67,y-1,43,97,102,BRASS)
        if y<40:
            for z in (44,101):
                b(68,y+1,z,96,y+9,z,GLASS)
                for x in range(68,97,7):
                    b(x,y+1,z,x,y+10,z,NAVY)
    h.cut("铁板短线",69,6,45,79,14,63)
    h.cut("精密构件工位",85,18,70,95,26,88)
    h.cut("装配循环",85,30,70,95,38,88)
    h.cut("升降井",85,2,91,93,38,99)
    # The straight reference axis would cross the lift at z94. Keep that drafting
    # envelope clear, and also give the installer a real way around its north end.
    for x in (82,96):
        h.cut("主轴避井弯"+str(x),x-1,6,87,x+1,8,94)
    h.cut("主轴北绕",82,6,87,96,8,89)
    for y in (18,30):
        h.cut("回流接驳"+str(y),85,y,89,93,y+4,90)
        h.cut("竖井分轴"+str(y),96,y,72,101,y+2,74)
    h.cut("废料侧箱",94,6,69,96,9,71)
    # C04: glazed side galleries, a public gantry and two switchback flights.
    for x in (112,121,144):
        for z in range(48,130,16):
            h.pier(x,z,1,35,1)
    for y in (6,18,30):
        d(111,y,48,145,131,STEEL)
        h.rim(111,y-1,48,145,131,BRASS)
        for x in (113,144):
            b(x,y+1,49,x,min(35,y+7),127,GLASS)
            for z in range(50,128,8):
                b(x,y+1,z,x,min(35,y+8),z,NAVY)
        h.rail(111,y,131,145,131)
        h.rail(111,y,48,145,48)
        h.rail(145,y,49,145,130)
        h.cut("观察路"+str(y),115,y+1,60,119,y+3,128)
        b(115,y,60,119,y,128,WOOD)
        for z in (60,110,123):
            b(95,y,z,120,y,z+4,METAL)
            b(95,y+1,z,120,y+4,z+4,AIR)
            h.rail(96,y,z,112,z)
            h.rail(96,y,z+4,112,z+4)
        # Hand-off to the corresponding tier on the assembly side.
        b(81,y-1,61,94,y-1,63,WOOD)
        b(81,y,61,94,y+4,63,AIR)
    for x in (131,135):
        b(x,18,88,x+2,18,100,AIR)
    d(130,18,81,138,87,METAL,4)
    h.steps(131,99,6,12,-1,3)
    h.steps(135,88,18,12,1,3)
    h.steps(132,119,0,6,-1)
    b(131,1,120,137,4,131,AIR)
    b(131,0,118,137,0,144,STONE)
    b(111,0,132,137,0,145,STONE)
    h.cut("南货道",122,1,45,126,4,146)
    b(122,0,45,126,0,146,WOOD)
    h.cut("成品封装位",122,6,128,126,10,130)
    # Axial entry landing looking into the return loop.
    d(92,6,120,120,132,WOOD,4)
    h.rail(92,6,120,92,132)
    h.rail(92,6,132,97,132)
    h.rail(107,6,132,120,132)
    for x in (93,111):
        h.pier(x,130,0,5,2)
    h.steps(99,144,0,6,-1,7,2)
    # Broad south-facing glass bays show the changing assembly levels. The upper
    # spine stays open between bearing jaws; the visitor sees the machine through them.
    for x0,x1,front in ((68,96,103),(111,145,131)):
        for y in (6,18,30):
            height=5 if y==30 and x0>100 else 9
            b(x0,y+1,front,x1,y+height,front,GLASS)
            for x in range(x0,x1+1,7):
                b(x,y,front,x,y+height,front+1,NAVY)
                b(x,y+height-1,front+2,x,y+height,front+2,BRASS)
                h.point(x,y+height-2,front+2,LIGHT)
            b(x0,y+height,front,x1,y+height,front+1,DARK)
            b(x0,y,front,x1,y,front+1,BRASS)
            b(x0,y+1,front,x1,y+1,front+1,STEEL)
    # Gate to the landing and independent south entry to the stair bay.
    b(111,7,130,119,11,132,AIR)
    b(131,1,130,137,4,132,AIR)
    for y in (20,44,68,92):
        span=33-(y-20)//12
        for side in (-1,1):
            x=102+side*span
            # Three concentric end caps on the exposed ends of the four lifting ribs.
            for r,z,m in ((4,118,DARK),(3,119,METAL),(2,120,BRASS),(1,121,BLACK)):
                for j in range(-r,r+1):
                    k=int((r*r-j*j)**.5)
                    b(x-k,y+j,z,x+k,y+j,z,m)
            h.point(x,y,122,LIGHT)
            l((x,y+2,117),(102+side*5,y+17,101),METAL,(1,1,1))
    h.cut("右舷检修梯入口",132,1,120,136,4,131)
    h.cut("观察窗操作端",116,7,127,118,10,129)
    h.checks={"西院":(4,0,11),"东院":(200,0,11),"动力间":(56,-1,138),
              "机械师交接":(24,0,25),"商店交接":(177,0,22),"检修梯入口":(134,0,123),
              "铁板站外沿":(83,5,61),"切换台":(117,6,128),"入口观察":(102,6,128),
              "回折平台":(134,18,84),"上层检修":(117,30,100),"最北货道":(124,0,46),
              "精密装配":(90,17,80),"循环工位":(90,29,80)}
    h.notes=["装配层在 y5、17、29 铺底，预留所列机器首格。检修梯两侧各外扩一格，双跑各净宽三格。",
             "动力间按图全部留空，地板在 y−1。机房与岗位另行接入，装配工位与循环井留空。",
             "主轴直穿 z94 会与升降井相交。保留原通道，另留 x82→z88→x96→z94 绕行位。"]
    return h


def barrel(h,x,y,z,n):
    """Independent number cylinder. A fixed numeral sits behind the panel's sweep."""
    b=h.box
    yy,zz=np.ogrid[-14:15,-12:13]
    radial=(yy/14)**2+(zz/12)**2
    inner=(yy/12)**2+(zz/10)**2
    outer=radial<=1
    ring=outer & (inner>1)
    index=np.floor(np.arctan2(yy/14,zz/12)*20/pi+0.5).astype(int)
    b(61,y-1,z-1,159,y+1,z+1,DARK)
    for x0 in range(66,156,9):
        if abs(x0-x)>13:
            b(x0,y-2,z-2,x0+1,y+2,z+2,METAL)
    for i in range(-11,12):
        panel=h.region(x+i,y-14,z-12,x+i,y+14,z+12)[:,:,0]
        if abs(i)>=10:
            panel[outer]=RUST if abs(i)==10 else DARK
            panel[outer & (index%5==0)]=BRASS
            panel[ring]=CU if abs(i)==11 else BRASS
            panel[radial<0.12]=METAL
            panel[radial<0.04]=NAVY
        elif abs(i) in (7,9):
            panel[ring]=BRASS if abs(i)==9 else BLACK
            panel[ring & (index%2==0)]=IVORY
        else:
            panel[ring]=RUST if abs(i)>6 else INK
            panel[ring & (index%10==5)]=SILVER
    # Face masks are in z+9, leaving the moving panel volume in front clear.
    b(x-5,y-6,z+9,x+5,y+6,z+9,BLACK)
    glyphs=["111101101101111","010110010010111","111001111100111",
            "111001111001111","101101111001001","111100111001111"]
    for j,pixel in enumerate(glyphs[n]):
        if pixel=="1":
            i,k=j%3,j//3
            b(x-4+i*3,y+4-k*2,z+9,x-2+i*3,y+5-k*2,z+9,WHITE)
    for j in (-1,1):
        b(x+j*6,y-6,z+10,x+j*6,y+6,z+12,BRASS)
        b(x-6,y+j*7,z+10,x+6,y+j*7,z+11,METAL)
    h.cut("数字面板扫掠"+str(n),x-5,y-6,z+10,x+5,y+6,z+15)


def flywheel(h,x,y,z,r):
    """Spoked external countershaft, YZ plane."""
    yy,zz=np.ogrid[-r:r+1,-r:r+1]
    rr=np.hypot(yy,zz)
    a=np.arctan2(yy,zz)
    for i in (-1,0,1):
        sl=h.region(x+i,y-r,z-r,x+i,y+r,z+r)[:,:,0]
        sl[(rr<=r-2)&(np.abs(np.sin(a*4))*rr<=3.8)]=STEEL if i else METAL
        sl[(rr>=r-4)&(rr<=r-2)]=BRASS
        sl[(rr>r-2)&(rr<=r)&(np.cos(a*20)>0)]=COPPER
        sl[rr<5]=DARK
        sl[rr<3]=CU


def babel():
    h=Yard("W17","巴别演算机",221,193,-6,147)
    b,l,d=h.box,h.line,h.deck
    h.yard([("Caledonia 仓库",5,-2,12,29,19,36),
            ("Caledonia 配送站",197,-2,12,215,18,30),
            ("Caledonia 大学",5,-2,52,29,33,76)],188,126)
    for label,x,z in [("仓库服务",30,25),("配送服务",196,21),("大学服务",30,61)]:
        h.cut(label,x,1,z,x,4,z)
    for x in (30,162):
        d(x,0,105,x+28,111,WOOD)
    # C01: double-skin ledger base with a gallery under the calculator.
    d(53,0,25,167,126,STONE)
    d(53,12,25,167,126,STEEL)
    for x in range(55,167,11):
        b(x-1,-6,26,x+1,-1,125,BRICK)
    for z in (27,49,71,93,115,124):
        b(54,-4,z-1,166,-1,z+1,TILE)
        for x in (55,75,95,125,145,165):
            h.pier(x,z,0,11,2)
    for y in (1,9,11,13):
        h.rim(53,y,25,167,126,BRASS if y==9 else NAVY,2)
    for x in (54,165):
        for z in range(29,123,10):
            b(x,2,z,x+1,9,z+7,GLASS)
            b(x,2,z+3,x+1,10,z+4,POST)
    for z in (26,125):
        for x in (58,78,128,148):
            b(x,2,z,x+14,8,z,ICE)
            for j in range(0,15,3):
                b(x+j,2,z,x+j,10,z,STEEL)
    b(100,1,122,120,9,127,AIR)
    for side in (-1,1):
        x=110+side*48
        # Three progressively taller ranks with crown bearings.
        for z,top in ((33,146),(82,106),(118,68)):
            h.pier(x,z,12,top,4,NAVY)
            b(x-2,13,z+4,x+2,top-3,z+4,IVORY)
            b(x,15,z+4,x,top-4,z+4,BRASS)
            for y in range(20,top-3,12):
                h.rim(x-5,y,z-5,x+5,z+5,METAL,2)
                b(x-3,y+1,z+5,x+3,y+2,z+5,TEAL)
                h.point(x,y+1,z+5,LIGHT)
            for dy,r,m in ((-7,6,BLACK),(-6,6,BRASS),(-3,5,DARK),(-2,4,METAL),(-1,3,NAVY),(0,2,CU)):
                d(x-r,top+dy,z-r,x+r,z+r,m)
        for y in (20,44,68):
            b(x-3,y-2,27,x+3,y+1,123,NAVY)
            b(x+side*4,y,27,x+side*4,y+1,123,IVORY)
            for z in (29,122):
                b(55,y-2,z-1,165,y+1,z+1,DARK)
                b(55,y,z+2,165,y,z+2,BRASS)
            # Clear the centre of the front frame to expose the drum progression.
            b(72,y-3,120,148,y+2,125,AIR)
        for z0,z1,y0,y1 in ((33,82,138,98),(82,118,98,60)):
            l((x,y0,z0),(x,y1,z1),NAVY,(3,2,1))
            l((x,y0+3,z0),(x,y1+3,z1),IVORY,(3,0,1))
            for j in range(4):
                z=round(z0+(z1-z0)*(j+.5)/4)
                high=round(y0+(y1-y0)*(j+.5)/4)
                b(x-1,68 if z<83 else 44,z-1,x+1,high,z+1,STEEL)
            for y in (22,46,70):
                if y+21>y1:
                    continue
                for i in range(2):
                    k=round(z0+(z1-z0)*i/2)
                    m=round(z0+(z1-z0)*(i+1)/2)
                    l((x,y,k),(x,y+20,m),METAL,(1,1,0))
                    l((x,y+20,k),(x,y,m),DARK,(1,1,0))
        flywheel(h,x+side*7,68,59,21)
        flywheel(h,x+side*7,42,86,16)
        for y,z in ((68,59),(42,86)):
            b(x-8,y-1,z-1,x+8,y+1,z+1,BRASS)
        # Staggered sliding register frames, each aligned to its own cross-shaft.
        for y,z in ((30,104),(50,88),(70,72),(94,56),(110,43)):
            b(x-3,y-4,z-3,x+3,y+4,z+3,DARK)
            b(x-2,y-2,z+4,x+2,y+2,z+4,BRASS)
            b(x-1,y-1,z+4,x+1,y+1,z+4,TEAL)
            l((x,y-4,z),(x,y-13,z+10),NAVY,(2,1,0))
    # Open crown spanning the rear, with two toothed racks and a central pointer.
    for y in (128,138):
        b(60,y-1,31,160,y+1,35,STEEL)
        b(60,y,36,160,y,36,BRASS)
    for x in range(65,160,5):
        b(x,128,32,x+1,138,34,METAL)
        b(x,140,32,x+1,141,34,BRASS)
    for side in (-1,1):
        l((110,145,34),(110+side*22,130,34),NAVY,(2,2,2))
    b(109,128,35,111,147,37,COPPER)
    b(109,130,38,111,138,38,LIGHT)
    # C02: curved shells with separate rails for the movable registers.
    centres=[(82,30,104),(110,50,88),(138,70,72),(95,94,56),(125,110,43)]
    for i,(x,y,z) in enumerate(centres,1):
        for k in (x-14,x+14):
            l((k,y-3,z),(k,y-14,z-14),STEEL,(1,1,0))
            l((k,y-3,z),(k,y+13,z-11),BRASS,(1,1,0))
            b(k-1,y-3,z-3,k+1,y+3,z+3,BRASS)
        barrel(h,x,y,z,i)
    # C03/C04: two independent punched strips and service terminals.
    d(53,0,127,167,188,STONE)
    for x,side,accent in ((82,-1,TEAL),(138,1,RED)):
        cx=x+20*side
        for z in (129,145,161,177):
            for k in (x-5,x+5):
                b(k-1,1,z-1,k+1,3,z+1,NAVY)
        for dx in range(-6,7):
            m=BRASS if abs(dx)==5 else (INK if abs(dx)<5 else accent)
            b(x+dx,4,128,x+dx,4,180,m)
        for z in range(130,180,4):
            for k in (x-6,x+6):
                h.point(k,5,z,IVORY)
        for off in (-22,0,13):
            z=160+off
            b(x-4,5,z-5,x+3,5,z+4,IVORY)
            for a in range(4):
                for j in range(5):
                    if (a*3+j*j+off+side*j)%5<2:
                        h.point(x-4+a*2,5,z-5+j*2,AIR)
            b(x-4,5,z+4,x+3,5,z+4,accent)
        # Track readers and inclined calculation rails.
        for z in (129,148,168):
            for k in (x-7,x+7):
                b(k-1,0,z-1,k+1,10,z+1,STEEL)
                h.point(k,7,z+2,LIGHT)
            b(x-8,10,z-2,x+8,11,z+2,DARK)
            b(x-7,11,z+3,x+7,11,z+3,accent)
            b(x-4,9,z,x+4,9,z,BRASS)
        for k in (x-5,x+5):
            l((k,10,148),(k,24,127),NAVY,(1,0,1))
            l((k,11,148),(k,25,127),BRASS)
        # Each low card archive has an actual service aperture and an open doorway.
        d(cx-7,8,149,cx+7,177,STEEL)
        for k in (cx-6,cx+6):
            b(k,1,150,k,7,176,WOOD)
            b(k,3,157,k,6,167,AIR)
            b(k-1,2,157,k+1,2,167,SLAB)
            for z in (150,156,168,176):
                b(k,1,z,k,7,z,POST)
        for z in (150,176):
            b(cx-6,1,z,cx+6,7,z,WOOD)
            b(cx-2,1,z,cx+2,5,z,AIR)
            b(cx-5,6,z,cx+5,6,z,accent)
        b(cx-2,0,149,cx+2,0,187,SLAB)
        h.cut("签发卡仓"+str(x),cx-2,1,160,cx+2,4,166)
        for j in range(4):
            b(cx-4,8,152+j*6,cx+4,8,154+j*6,GLASS)
        b(x-4,0,181,x+4,0,188,accent)
    # Two five-wide landing stairs leave the signature counter on grade.
    d(100,10,144,120,166,WOOD,4)
    for x in (101,119):
        for z in (145,156,165):
            h.pier(x,z,1,9,1)
    for x in (100,116):
        h.steps(x,178,0,5,-1)
        d(x,5,172,x+4,173,METAL,4)
        h.steps(x,171,5,5,-1)
    for x in (99,121):
        h.rail(x,10,144,x,166)
    for x in (103,117):
        b(x,1,179,x,4,185,POST)
        b(x-1,5,179,x+1,5,185,BRASS)
    b(104,0,170,116,0,188,SLAB)
    h.cut("手摇比较端",108,11,153,112,14,156)
    h.cut("手摇输入",109,10,164,111,13,165)
    h.cut("地面签发及急停",107,1,177,113,4,182)
    # Upper survey gallery, reachable behind the comparison desk.
    d(105,10,129,115,144,METAL,4)
    for x in (105,115):
        h.rail(x,10,129,x,143)
    h.steps(108,128,10,2,-1)
    d(104,12,120,116,126,WOOD,4)
    h.steps(108,119,12,12,-1)
    d(100,24,100,120,107,WOOD,4)
    h.rail(100,24,100,120,100)
    for x in (100,120):
        h.rail(x,24,101,x,107)
        h.pier(x,102,13,23,1)
    h.rail(100,24,107,107,107)
    h.rail(113,24,107,120,107)
    for x in (106,114):
        b(x,1,130,x,9,143,STEEL)
    h.checks={"仓库":(4,0,11),"大学":(4,0,51),"配送站":(216,0,11),
              "仓库服务":(30,0,25),"大学服务":(30,0,61),"配送服务":(196,0,21),
              "甲仓":(61,0,163),"乙仓":(159,0,163),"地面签发":(110,0,180),
              "比较台":(110,10,155),"近观":(110,10,145),"观察台":(110,24,104)}
    h.notes=["数字刻在活动净空后的固定内衬，五组滚筒轴向为 X。静态穿孔卡是展示层。",
             "手摇端地板局部降一格，签发台设于地面。原生仓库、配送和大学分接，服务点保持净空。"]
    b(108,9,164,112,9,165,METAL)
    return h


def profile(x, table):
    """Piecewise cubic Hermite loft with monotone tangents (no overshooting the lot)."""
    p=np.array(table,float)
    t=p[:,0]
    f=p[:,1:]
    slopes=np.diff(f,axis=0)/np.diff(t)[:,None]
    a,b=slopes[:-1],slopes[1:]
    inner=np.divide(2*a*b,a+b,out=np.zeros_like(a),where=a*b>0)
    deriv=np.vstack((slopes[0],inner,slopes[-1]))
    i=(t.searchsorted(x,side="right")-1).clip(0,len(t)-2)
    dt=(t[i+1]-t[i])[:,None]
    u=((x-t[i])[:,None]/dt).clip(0,1)
    return (f[i]*(1-u)**2*(1+2*u)+f[i+1]*u**2*(3-2*u)
            +dt*u*(1-u)*((1-u)*deriv[i]-u*deriv[i+1]))


def spine(x):
    # Stations in local coordinates: lower/upper hull, half beam, centre line.
    # The shaft and the two public galleries have fixed stops at +81,+100,+175.
    return profile(x,[
        (3,141,146,4,104),(12,125,149,14,104),(21,103,151,21,104),
        (32,85,156,29,104),(40,76,157,35,104),(53,70,156,40,104),
        (69,70,148,42,104),(89,72,134,37,104),(104,71,134,36,104),
        (129,69,149,43,104),(149,68,154,45,104),(173,70,146,42,104),
        (199,72,132,37,104),(218,68,113,31,101),(239,53,94,25,88),
        (263,43,78,21,73),(282,45,74,16,63),(300,54,79,13,61),
        (316,73,97,12,69),(331,100,122,11,86),(346,129,148,10,107),
        (360,150,166,8,129),(379,171,172,1,150)])


def barb(h,path,alloy=DARK,edge=BRASS,vein=TEAL):
    """An armoured tine with a knife edge. Knots are (x,y,z,vertical,transverse)."""
    for a,b in zip(path,path[1:]):
        n=max(abs(b[i]-a[i]) for i in range(3))
        for x,y,z,v,t in np.rint(np.linspace(a,b,n+1)).astype(int):
            x,y,z,v,t=map(int,(x,y,z,v,t))
            v=max(v,1);t=max(t,1)
            dy,dz=np.ogrid[-v:v+1,-t:t+1]
            d=np.abs(dy)/v+np.abs(dz)/t
            s=h.region(x,y-v,z-t,x,y+v,z+t)[:,:,0]
            s[d<=1.14]=alloy
            s[(d<=1.14)&(dy>=v*.52)]=edge
            s[(d<=1.14)&(np.abs(dy)<max(1,v*.18))]=vein
            s[(d<=1.14)&(dy<=-v*.57)]=BLACK


def leviathan_skin(h):
    xs=np.arange(3,380)
    loft=spine(xs)
    yy,zz=np.ogrid[28:186,4:205]
    for x,(keel,crown,w,c) in zip(xs,loft):
        mid=(keel+crown)*.5
        ry=(crown-keel)*.5
        t=(yy-mid)/ry
        z=abs(zz-c)
        # Split the armour above and below the open jaw. This also leaves the
        # lower floor of the observatory intact where it passes under the maw.
        scale=w*(1+.048*np.clip(t,-1,1))
        dist=(np.hypot(t,z/scale)-1)*min(w,ry)
        sweep=x-12*t+6*np.abs(t)-3*np.cos(t*7)
        u=np.mod(sweep,18 if x<235 else 13)
        plate=x>70 and x<357
        rim=(np.abs(t)<.95)*(1+2*(u>10)+.18*u) if plate else 0
        outer=dist<=rim
        hull=outer&((dist>=-4)|(x<31)|(x>333))
        s=h.region(x,28,4,x,185,204)[:,:,0]
        s[hull]=DARK
        s[hull&(t>.76)]=GRAY
        s[hull&(t<-.54)]=STEEL
        s[hull&(t<-.72)]=SILVER
        s[hull&(t<-.87)]=GRAY
        if plate:
            s[hull&(u<2)]=INK
            s[hull&(u>=2)&(u<3.5)]=METAL
            s[hull&(u>=4)&(u<11)&(t>.22)]=BLACK
            s[hull&(u>14)&(t>.2)]=STEEL
            s[hull&(u>15)&(t<-.15)]=BRASS
            s[hull&(u>12)&(u<13.5)&(t<0)]=RUST
        belt=t-(.10+.11*sin((x-60)*.06))
        s[hull&(abs(belt)<.21)]=BLACK
        s[hull&(abs(belt)<.117)]=TEAL
        s[hull&(abs(belt)<.058)&(u>4)]=SKY
        s[hull&(abs(belt)<.036)&(u>6)&(u<11)]=LIGHT
        s[hull&(abs(belt-.22)<.028)]=BRASS
        s[hull&(abs(t+.56)<.05)]=BRASS
        s[hull&(t<-.76)&(z<3)]=BLACK
        if x<78:
            # The serrated upper prow and the keel form two separate jaws.
            cut= max(0.,(73-x)/56)
            gap=18*cut
            bite=109+4*cut+.08*z
            inner=outer&(abs(yy-bite)<gap)
            s[inner]=AIR
            s[outer&(abs(yy-bite)>=gap)&(abs(yy-bite)<gap+3.6)]=INK
            s[outer&(abs(yy-bite)>=gap+3.6)&(abs(yy-bite)<gap+5)]=BRASS
            s[inner&(x>54)&(z<.84*(x-54))]=TEAL
            s[inner&(x>58)&(z<.65*(x-58))]=SKY
            if x>=39:
                # A luminous intake, visible behind the opening.
                k=((yy-113)/9)**2+((zz-104)/15)**2
                s[inner&(k<.85)]=TEAL
                s[inner&(k<.60)]=SKY
                s[inner&(k<.38)]=LIGHT
            if x>=40 and x<75:
                q=(x-56)/19
                v=yy-134-6*q-1.9*q*q
                mask=(z>.67*w)&(np.abs(v)<11*(1-q*q))&(dist<5)
                s[mask]=INK
                s[mask&(v>4)]=BRASS
                s[mask&(v<-6)]=TEAL
                s[mask&(abs(v)<4*(1-q*q))]=SKY
                s[mask&(abs(v)<1.8*(1-q*q))]=LIGHT
        # Longitudinal ridges break the flat top of the snout.
        if x<91:
            ridge=(t>.55)&(np.abs(z-.31*w)<1.7)&(dist<=1.6)&(dist>=-1.5)
            s[ridge]=BRASS
        if x in range(65,132):
            for g in (84,95,106,117):
                dy=(yy-109)/18
                dx=x-g-6*dy-3*dy*dy
                gill=(abs(dy)<1)&(abs(dx)<3.8*np.sqrt(np.maximum(0,1-dy*dy)))
                s[gill&(z>25)&(dist<=5)]=INK
                s[gill&(z>=26)&(z<=27)]=TEAL
                s[gill&(z>27)]=AIR
                flange=(dy**2+((dx-4)/3.)**2<1)&(dist<=6-2*dy)&(z>=28)
                s[flange]=STEEL
                s[flange&(dx<4)]=METAL
                s[flange&(dx<2.5)]=BRASS
    for side in (-1,1):
        for x in (84,95,106,117):
            h.cut(("南" if side==1 else "北")+"活动鳃片"+str(x),
                  x-3,105,104+side*32-3,x+3,113,104+side*32+3)
        # Two ranks of ivory cutting teeth, alternating long and short.
        for i,x in enumerate(range(11,62,7)):
            w=round(loft[x-3,2])
            h0=round(109+22*(73-x)/56+.05*w)
            z=104+side*round(.65*w)
            length=round((73-x)*(.41 if i%3==0 else .23))
            for dy in range(-9,length+1):
                r=round((1-max(0,dy)/length)*(3 if i%3==0 else 2))
                cx=x+round(3*min(1.,max(dy,0)/(.74*length))**2)
                h.box(cx-r,h0-dy,z-r,cx+r,h0-dy,z+r,IVORY if dy>=0 else BRASS)
            if x>=19:
                y=round(109-14*(73-x)/56+.06*w)
                n=round((74-x)*(.28 if i%2 else .18))
                for j in range(-10,n+1):
                    r=round(2.5*(1-max(j,0)/n))
                    cx=x+2+round(1.5*min(1.,max(j,0)/(.76*n))**2)
                    h.box(cx-r,y+j,z-r,cx+r,y+j,z+r,IVORY if j>=0 else BRASS)
        def spur(knots,*mats):
            barb(h,[(x,y,104+side*z,v,t) for x,y,z,v,t in knots],*mats)
        # External harpoons and the forked hammerhead ridges frame negative space.
        spur([(55,91,26,8,6),(39,84,34,7,6),(18,83,36,6,5),(6,91,30,4,4),
              (2,103,28,2,2),(5,114,25,1,1)],STEEL,BRASS,TEAL)
        spur([(43,148,18,7,7),(64,158,29,8,7),(85,176,38,5,5),
              (103,182,46,3,3),(132,188,53,1,1)],BLACK,BRASS,TEAL)
        spur([(53,132,28,5,6),(71,143,41,8,6),(96,153,50,5,4),
              (124,156,61,1,1)],DARK,BRASS,TEAL)
        spur([(66,115,31,5,6),(78,118,48,7,5),(96,113,65,5,3),
              (111,102,77,1,1)],STEEL,DARK,TEAL)
        spur([(45,147,18,6,4),(30,154,14,5,3),(13,160,15,2,2),(5,167,18,1,1)],DARK,BRASS,TEAL)
    # Lower tapered ram and load-bearing hinge just forward of the viewing port.
    for x in range(11,36):
        width=round(6+(x-11)*.7)
        bottom=round(91-(x-11)*.4)
        for z in range(-width,width+1):
            y=bottom+round(5*(z/width)**2)
            h.box(x,y,104+z,x,98,104+z,DARK)
            h.point(x,y,104+z,TEAL if abs(z)<width*.45 else GRAY)
            h.point(x,98,104+z,BRASS if abs(z)>width-3 else INK)
            if abs(z)==width-3: h.point(x,98,104+z,SKY)
    for side in (-1,1):
        # A brass scabbard behind the canines, with a luminous intake inside.
        barb(h,[(11,98,104+side*6,3,3),(27,95,104+side*17,3,3),(49,99,104+side*28,3,4)],BLACK,BRASS,TEAL)
        h.line((11,139,104+side*7),(14,122,104+side*9),IVORY,(3,2,3),(1,1,1))
        h.line((14,122,104+side*9),(17,109,104+side*9),IVORY,(2,2,1),(1,0,1))
        h.line((14,96,104+side*7),(19,112,104+side*11),IVORY,(3,2,2),(1,1,1))
    # Inner roof of the jaw. The vault over the viewing room carries the teeth.
    h.line((4,143,104),(28,140,104),DARK,(2,2,2),(4,6,7))


def scutes(h):
    # The tail continues the undulating keel, in place of a horizontal fluke.
    for x in range(217,350,13):
        bot,top,w,z=map(round,spine(np.array([x]))[0])
        span=round(14+(348-x)*.077)
        barb(h,[(x,top-4,z,6,5),(x+5,top+7,z-1,5,4),
                (x+span,top+span-3,z,1,1)],DARK,BRASS,TEAL)
        for s in (-1,1):
            mid=(top+bot)//2
            barb(h,[(x,mid-3,z+s*(w-3),4,5),(x+8,mid-8,z+s*(w+5),3,4),
                    (x+23,mid-7,z+s*(w+11),1,1)],STEEL,BLACK,BRASS)
    # Splayed barbs on a single armoured lance.
    barb(h,[(331,111,86,9,9),(344,147,103,12,10),
            (359,167,129,10,9),(377,203,150,1,1)],TEAL,BRASS,SKY)
    for s in (-1,1):
        barb(h,[(357,158,124,8,6),(343,154,108+s*14,6,5),
                (325,130,89+s*15,1,1)],BLACK,BRASS,TEAL)
        barb(h,[(366,174,135,6,5),(349,180,127+s*17,4,3),
                (331,167,117+s*24,1,1)],DARK,IVORY,BRASS)
    for k in range(8):
        y,z=round(82+30*sin(k*pi/4)),round(104+25*cos(k*pi/4))
        h.cut("尾段检修位"+str(k+1),353,y-6,z-6,357,y+6,z+6)
    for s in (-1,1):
        for x in (78,90,102,114):
            _,y,w,z=map(round,spine(np.array([x]))[0])
            barb(h,[(x,y-9,z+s*12,7,6),(x+10,y+7,z+s*19,6,5),
                    (x+24,y+19,z+s*25,1,1)],DARK,METAL,TEAL)


def flippers(h):
    # Paired swept hydroblades with a hinge at the root. The starboard
    # blades dive under the visitor deck, the far fins open above the back.
    for side in (-1,1):
        for band in range(3):
            span=[69,56,41][band] if side>0 else [64,53,39][band]
            for dz in range(span+1):
                u=dz/span
                z=104+side*(28+dz)
                x=round(124+17*band+u*(40+band*10)+37*u**3) if side<0 else round(129+14*band-30*u+9*u**2+34*u**3-4*band*u)
                cy=round(99-u*(98-band*14)+22*u**4) if side>0 else round(113+u*(76-band*16)-12*u**3)
                width=round((1-u**2)*17)+2
                for dx in range(-2,width+1):
                    y=cy+round(dx*.18)
                    v=round(1+(1-u)*(5 if dx<6 else 3))
                    metal=BRASS if dx<0 or u>.98 else DARK if dx<2 else TEAL if dx<6 else STEEL if dx<11 else BLACK
                    if .93<u<=.98:
                        metal=METAL if dx<2 else TEAL
                    h.box(x+dx,y-v,z,x+dx,y+v,z,metal)
        for i in range(12):
            y=97 if side==1 else 121
            z=104+side*(37+i)
            x=143
            yy,xx=np.ogrid[-13:14,-13:14]
            r=np.hypot(yy,xx)
            t=h.region(x-13,y-13,z,x+13,y+13,z)[:,0,:]
            t[r<13-i/4]=DARK
            t[r<11-i/4]=BRASS
            t[r<9-i/4]=BLACK
            t[r<7-i/4]=METAL
            t[r<4-i/4]=SKY


def leviathan_back(h):
    # Short swept spines echo the larger horns of the bow.
    for i in range(3):
        x=166+i*17
        _,y,_,_=map(round,spine(np.array([x]))[0])
        barb(h,[(x,y-8,92,12,9),(x+17,y+19,90,13,7),
                (x+39,y+37,87,9,5),(x+66,y+59-i*3,84,1,1)],BLACK,BRASS,TEAL)
    h.line((230,205,84),(232,209,84),BRASS,(2,1,2),(1,1,1))
    # Smooth bridge fairing, array of tapered service pods and the protected spine walk.
    for x in range(90,224):
        cy,w=profile(np.array([x]),[(90,133,3),(121,176,22),(149,178,23),
                                    (173,156,16),(202,139,10),(223,102,3)])[0]
        w=round(w)
        high=round(cy)
        low=round(cy-21) if x>123 else round(cy-3)
        if x<125:
            h.box(x,min(low-1,round(np.interp(x,[90,105,125],[130,128,136]))),104-w,x,high,104+w,STEEL)
            h.box(x,high-6,104-w,x,high-4,104+w,DARK)
        for side in (-1,1):
            z=104+side*w
            h.box(x,low,z,x,high,z,GRAY)
            h.box(x,high-5,z,x,high-2,z,TEAL if x%7 else DARK)
            h.point(x,high-1,z,BRASS)
        h.box(x,high,104-w,x,high,104+w,METAL)
    for x in range(148,221):
        h.box(x,173,99,x,174,109,STEEL)
        for z in (99,109):
            h.point(x,174,z,BRASS)
            if x%12==0:
                low=round(np.interp(x,[148,175,201,220],[149,139,119,99]))
                h.box(x,low,z,x+1,173,z,STEEL)
                h.line((x,160,z),(x-10,173,z),DARK,(1,1,0))
    for x,(base,_,_,z) in zip(range(46,230),spine(np.arange(46,230))):
        y,z=round(base),round(z)
        h.box(x,y-2,z-3,x,y+5,z+3,BLACK)
        h.box(x,y-2,z-1,x,y-2,z+1,BRASS)
    h.box(154,148,119,157,153,127,STEEL)
    h.box(154,142,120,157,157,124,STEEL)
    flippers(h)
    scutes(h)


def runs(h,x,z,y,count,final):
    """Two five-block lanes and level, three-deep return landings. Start from south."""
    b=h.box
    for i in range(count):
        u=x if i%2==0 else x+6
        a=z+15 if i%2==0 else z
        sign=-1 if i%2==0 else 1
        n=final if i==count-1 else 16
        h.steps(u,a,y,n,sign)
        y+=n
        k=a+sign*n
        lo,hi=sorted((k,k+2*sign))
        h.deck(x,y,lo,x+10,hi,WOOD,4)
        h.rail(x-1,y,lo,x-1,hi)
        h.rail(x+11,y,lo,x+11,hi)
        if i<count-1:
            h.rail(x,y,k+2*sign,x+10,k+2*sign)


def dock(h):
    """Faceted breakwater with articulated jacks and a fan walk under the keel."""
    b,l,d=h.box,h.line,h.deck
    # A fan of boardwalks over driven piles; visitors can step forward under the hull.
    for z in range(94,209):
        x=round(np.interp(z,[94,122,148,178,190,208],[200,206,210,194,190,190]))
        w=round(np.interp(z,[94,98,112,124,149,160,177,185,199,208],
                          [5,13,20,13,7,14,31,29,22,12]))
        if z>=165:
            b(x-w,-1,z,x+w,0,z,BRICK)
            b(x-w+2,0,z,x+w-2,0,z,SLAB)
        if z>190:
            continue
        b(x-w,6,z,x+w,7,z,DARK)
        b(x-w,8,z,x+w,8,z,WOOD if z%9 else POST)
        for side in (-1,1):
            q=x+w*side
            b(q,7,z,q,9,z,BRASS)
            if z%6==0:
                b(q,5,z,q,10,z,STEEL)
                h.point(q,11,z,LIGHT)
            if z%12==0:
                k=q-3*side
                b(k-1,-10,z-1,k+1,6,z+1,BRICK)
                b(k-2,3,z-2,k+2,5,z+2,METAL)
            h.point(x+side*(w-2),8,z,IVORY)
    h.rail(195,8,94,205,94)
    h.rail(164,8,190,184,190)
    h.rail(196,8,190,216,190)
    h.steps(185,206,0,8,-1,11,2)
    # Offset external braces and lifting saddles carry the cradle back to the two footings.
    for side in (-1,1):
        x=195+side*8
        for z in (164,187):
            h.pier(x,z,-10,103,2,GRAY)
            for y in (8,40,72,100):
                h.rim(x-3,y,z-3,x+3,z+3,BRASS)
                h.point(x,y,z+3,LIGHT)
            for i in range(3):
                l((x,8+32*i,z),(x,24+32*i,175),STEEL,(1,1,1))
                l((x,24+32*i,175),(x,min(100,40+32*i),z),STEEL,(1,1,1))
        foot=195+side*23
        b(foot-3,-10,171,foot+3,6,185,TILE)
        l((foot,9,180),(x,42,180),DARK,(2,1,2))
        l((foot+side*2,9,180),(x+side*2,42,180),BRASS,(0,2,2))
        l((x,44,164),(x+side*13,68,133),DARK,(2,2,2))
        l((x,56,164),(x+side*13,73,133),BRASS,(1,1,2))
        l((x+side*13,68,133),(x+side*13,83,127),METAL,(4,2,2))
        for y in (8,40,72,100):
            b(x-1,y-1,164,x+1,y,187,DARK)
    for y in (8,24,40,56,72,88,100):
        b(187,y-2,186,203,y,188,GRAY)
        b(187,y,189,203,y,189,BRASS)
        b(187,y-2,163,203,y,165,GRAY)
    b(189,9,165,201,104,186,AIR)
    b(190,9,184,200,13,190,AIR)
    # Route from the landing to the forward observation fan, clear of the west jack.
    b(178,9,179,189,12,183,AIR)
    b(178,9,162,182,12,183,AIR)
    b(179,9,159,214,12,163,AIR)
    b(190,8,184,200,8,190,WOOD)
    d(178,8,160,182,184,WOOD,4)
    d(178,8,159,210,163,WOOD,4)
    h.rail(177,8,158,177,175)
    h.rail(178,8,158,200,158)
    h.rail(183,8,164,188,164)


def conning(h):
    """Stepped visor and a single range finder over the original accessible bridge."""
    b,l=h.box,h.line
    for y,r in ((176,19),(177,20),(178,20),(188,19),(189,21),(190,22),(191,21),(192,20),(193,18)):
        for z in range(87,122):
            end=round((r+2)*np.sqrt(max(.01,1-((z-104)/18)**2)))
            m=BRASS if y in (178,190) else (STEEL if y==191 else DARK)
            if y>=190:
                b(136-end,y,z,137+end,y,z,m)
            elif end>12 and abs(z-104)>5:
                b(136-end,y,z,124,y,z,m)
                b(150,y,z,137+end,y,z,m)
            if abs(z-104)>=14:
                b(136-end,y,z,137+end,y,z,m)
    for z in range(88,121):
        x=round(136-20*np.sqrt(1-((z-104)/17)**2))
        b(x,178,z,x+1,189,z,METAL if z%6==2 else ICE)
    for z in (88,120):
        b(129,178,z,144,189,z,ICE)
        for x in (129,134,139,144):
            b(x,178,z,x,189,z,GRAY)
    for k in range(4):
        b(124+3*k,193+k,94+k,150-2*k,193+k,114-k,GRAY if k%2 else STEEL)
    b(137,196,102,141,205,106,GRAY)
    b(138,206,103,140,208,105,BRASS)
    h.point(139,209,104,LIGHT)
    b(137,201,93,141,202,115,DARK)
    for z in (94,114):
        b(132,200,z-1,142,203,z+1,BRASS)
        b(132,201,z,132,202,z,TEAL)
    # Keep the original five-wide door and full upper gallery clear.
    b(145,176,102,220,180,105,AIR)


def tour(h):
    b,l,d=h.box,h.line,h.deck
    dock(h)
    runs(h,190,168,8,6,12)
    d(190,100,165,194,182,WOOD,4)
    h.rail(189,100,165,189,182)
    h.rail(195,100,175,195,179)
    h.rail(190,100,165,193,165)
    h.rail(190,100,182,200,182)
    # Leave four air blocks above the last flight, including at z=175 below the turn.
    d(194,100,120,198,174,SLAB,4)
    for x in (193,199):
        h.rail(x,100,120,x,164)
    h.rail(199,100,165,199,174)
    h.rail(195,100,174,199,174)
    for z in (138,146,154,162):
        for x in (193,199):
            b(x,100,z,x,105,z,BRASS)
        b(193,105,z,199,105,z,STEEL)
        h.point(196,105,z,LIGHT)
    # Interior service deck and specimen pool, using only coloured blocks behind glass.
    d(150,100,116,200,126,WOOD,4)
    h.rail(150,100,126,200,126)
    h.rail(200,100,116,200,125)
    h.rail(149,100,116,149,126)
    h.rail(155,100,116,187,116)
    h.rail(188,100,116,192,116)
    h.rail(193,100,116,200,116)
    b(193,101,120,199,104,124,AIR)
    d(175,81,93,205,114,WOOD,5)
    d(175,81,113,187,126,WOOD,5)
    h.rail(175,81,93,205,93)
    h.rail(175,81,94,175,126)
    h.rail(175,81,126,187,126)
    h.rail(205,81,94,205,114)
    h.rail(194,81,114,205,114)
    for x in (175,194,205):
        for z in (93,114):
            b(x,71,z,x,80,z,DARK)
    b(177,81,98,181,81,102,TEAL)
    for y in (82,83,84):
        h.rim(177,y,98,181,102,ICE)
    b(178,82,99,180,82,101,SKY)
    b(178,83,100,180,83,100,NAVY)
    h.point(178,84,100,LIGHT)
    b(177,85,98,181,85,102,GLASS)
    h.steps(182,123,81,10,-1)
    d(182,91,110,192,113,WOOD,4)
    h.rail(182,91,110,192,110)
    h.rail(181,91,110,181,113)
    h.rail(193,91,110,193,113)
    b(188,92,114,192,104,122,AIR)
    h.steps(188,114,91,9,1)
    h.rail(187,100,116,187,122)
    h.rail(193,100,116,193,119)
    # Central trunk lined with guides, protected against falling through the hull.
    for x in (148,162):
        for z in (97,118):
            b(x,76,z,x,177,z,STEEL)
            for y in range(100,176,8):
                h.point(x,y,z,LIGHT)
    b(149,101,97,161,179,119,AIR)
    d(130,175,100,220,108,WOOD,5)
    for z in (99,109):
        h.rail(130,175,z,220,z)
        b(161,174,z,220,174,z,BRASS)
    h.rail(220,175,100,220,108)
    b(149,165,105,155,179,116,AIR)
    runs(h,150,100,100,5,11)
    h.rail(150,175,102,160,102)
    b(145,175,103,150,175,105,WOOD)
    b(144,176,103,152,179,105,AIR)
    # Bridge with a five-wide door facing the central gallery.
    b(123,175,92,151,192,116,AIR)
    d(123,175,92,151,116,WOOD,4)
    for y in range(176,192):
        h.rim(123,y,92,151,116,ICE if 179<=y<=188 else NAVY)
        if y in (178,189):
            h.rim(122,y,91,152,117,BRASS)
    for x in range(123,152,4):
        for z in (92,116):
            b(x,176,z,x,191,z,METAL)
    for z in range(92,117,4):
        for x in (123,151):
            b(x,176,z,x,191,z,METAL)
    d(121,192,90,153,118,DARK)
    b(146,176,102,153,180,105,AIR)
    for z in (94,114):
        b(125,176,z,146,176,z,BRASS)
        b(126,177,z,145,177,z,STEEL)
        for x in range(126,146,4):
            h.point(x,177,z,LIGHT)
    h.cut("侧舱门",194,101,150,198,104,159)
    h.cut("舰中通廊",194,101,127,198,103,149)
    h.cut("舰桥门",150,176,103,153,179,105)
    h.cut("舰桥内通道",130,176,103,149,179,105)


def lookout(h):
    """A cantilever off the fourth switchback, looking past the west pier."""
    b,l=h.box,h.line
    # Recess lights into the six flights of stairs and their landings.
    for i in range(6):
        for j in range(2,12 if i==5 else 16,5):
            z=168+j if i%2 else 183-j
            for x in (196,200) if i%2 else (190,194):
                h.point(x,9+i*16+j,z,LIGHT)
    for x,u,z in ((187,172,193),(187,175,199),(203,202,196)):
        l((x,54,187),(u,70,z),STEEL,(1,1,1))
        l((x,59,188),(u,71,z),BRASS,(0,1,0))
        l((x,70,187),(u,70,z),DARK,(1,1,1))
    for z in range(190,201):
        left=170+max(0,193-z,z-196)
        right=204-max(0,z-196)
        b(left,71,z,right,71,z,DARK)
        b(left,72,z,right,72,z,WOOD)
        for x,sign in ((left,1),(right,-1)):
            h.point(x,72,z,BRASS)
            h.point(x,73,z,DARK)
            h.point(x+sign,72,z,IVORY)
            if z in (190,196,200):
                h.point(x,74,z,LIGHT)
    h.rail(174,72,200,200,200)
    h.rail(173,72,190,191,190)
    h.rail(199,72,190,204,190)
    b(192,72,184,198,72,191,WOOD)
    b(192,73,184,198,77,191,AIR)
    for x in (191,199):
        h.rail(x,72,186,x,190)
    for x in range(177,197,4):
        h.point(x,72,195,LIGHT)
        h.line((x,72,195),(x+2,72,193),BRASS)
        h.line((x,72,195),(x+2,72,197),BRASS)
    b(171,72,194,174,72,194,TEAL)


def jaw_gallery(h):
    """A loop via the specimen court and the service deck, inside the chin."""
    b,l,d=h.box,h.line,h.deck
    def stanchion(x,z,top):
        keel=min(top-2,int(np.flatnonzero(h.region(x,45,z,x,80,z))[-1])+45)
        b(x,keel,z,x,top,z,STEEL)
        b(x-1,keel+1,z-1,x+1,keel+2,z+1,DARK)
    # Two paths with different coloured guidance strips. Both have five clear lanes.
    d(79,81,104,176,108,WOOD,5)
    for z in (103,109):
        h.rail(79,81,z,175,z)
        b(79,80,z,175,80,z,STEEL)
    b(79,81,106,179,81,106,TEAL)
    b(179,81,106,179,81,124,TEAL)
    b(179,81,124,184,81,124,TEAL)
    for x in range(82,175,10):
        for z in (103,109):
            b(x,81,z,x,87,z,STEEL)
            l((x,74,106),(x,80,z),BRASS,(0,1,0))
        b(x,87,103,x,87,109,DARK)
        b(x,87,105,x,87,107,LIGHT)
        b(x,81,106,x+1,81,106,LIGHT)
        b(x,80,103,x,80,109,DARK)
        if x%20==2:
            stanchion(x,106,80)
    d(82,81,109,89,124,WOOD,5)
    d(89,81,119,93,123,WOOD,5)
    h.rail(81,81,109,81,124)
    h.rail(90,81,109,90,118)
    h.rail(82,81,124,93,124)
    h.rail(90,81,118,93,118)
    b(82,82,109,89,86,109,AIR)
    b(85,81,107,85,81,121,BRASS)
    b(85,81,121,93,81,121,BRASS)
    for x in range(94,113):
        y=82+x-94
        b(x,y-1,119,x,y-1,123,STEEL)
        b(x,y,119,x,y,123,IVORY)
        b(x,y+1,119,x,y+5,123,AIR)
        for z in (118,124):
            b(x,y-1,z,x,y+1,z,NAVY)
            h.point(x,y+1,z,LIGHT if x%5==0 else BRASS)
    d(113,100,119,150,123,WOOD,5)
    b(113,100,121,154,100,121,BRASS)
    b(154,100,121,154,100,124,BRASS)
    b(154,100,124,196,100,124,BRASS)
    for x in range(157,195,7):
        h.point(x,100,124,LIGHT)
    for x,y in ((85,80),(95,81),(108,94),(122,99),(142,99)):
        stanchion(x,121,y)
        l((x,y-5,121),(x,y,118),BRASS,(0,1,0))
        l((x,y-5,121),(x,y,124),BRASS,(0,1,0))
    for z in (118,124):
        h.rail(113,100,z,148,z)
        b(113,99,z,148,99,z,DARK)
        for x in range(117,149,10):
            b(x,100,z,x,103,z,STEEL)
            h.point(x,104,z,LIGHT)
            l((x,100,z),(x+7,105,z),BRASS,(0,1,0))
            b(x,105,z,x+7,105,z,STEEL)
    # Remove the rail across the side entrance so there is no hurdle at the junction.
    b(194,101,126,198,104,126,AIR)

    # Vault with chamfered shoulders, transverse frames and a compass inlay.
    for x in range(40,80):
        r=min(17,10+x-40,5+(79-x)*2)
        a,c=104-r,104+r
        b(x,80,a,x,80,c,DARK)
        b(x,81,a,x,81,c,WOOD)
        b(x,82,a,x,91,c,AIR)
        b(x,92,a,x,92,c,NAVY)
        frame=x in (40,48,57,66,73,79)
        if frame:
            b(x,92,a,x,92,c,BRASS)
            b(x,92,101,x,92,107,LIGHT)
        for z,s in ((a,1),(c,-1)):
            b(x,81,z,x,91,z,STEEL if frame else NAVY)
            b(x,82,z+s,x,82,z+s,BRASS)
            b(x,83,z,x,85,z,TEAL)
            l((x,88,z),(x,92,z+s*4),BRASS if frame else GRAY,(0,1,0))
            if frame:
                b(x,82,z+s,x,88,z+s,STEEL)
                b(x,84,z+s,x,86,z+s,LIGHT)
                b(x,90,min(z+s*5,z+s*6),x,91,max(z+s*5,z+s*6),LIGHT)
        if x in (48,66,73):
            for z in (94,114):
                stanchion(x,z,80)
    b(79,82,99,79,91,109,STEEL)
    b(79,82,104,79,86,108,AIR)
    b(79,87,105,79,87,107,LIGHT)
    for x in range(46,71):
        for z in range(92,117):
            u,v=abs(x-58),abs(z-104)
            radius=np.hypot(u,v)
            if radius<12:
                m=BRASS if radius>=10.5 else DARK
                if max(u,v)+3*min(u,v)<=10:
                    m=IVORY if x>=58 else TEAL
                if radius<2:
                    m=LIGHT
                h.point(x,81,z,m)
            if 7.2<radius<9.2:
                h.point(x,91,z,BRASS if radius>8 else DARK)
                if u<2 or v<2 or abs(u-v)<=1:
                    h.point(x,90,z,LIGHT)
            if radius<6.8:
                h.point(x,92,z,TEAL if min(u,v)<2 else STEEL)
    # Pair of bronze capstans with blue glass cores beside the compass rose.
    for c in (91,117):
        for x in range(54,63):
            for z in range(c-3,c+4):
                r=np.hypot(x-58,z-c)
                if r<=3:
                    h.point(x,82,z,DARK)
                    h.point(x,83,z,BRASS)
                    h.point(x,87,z,DARK)
                    h.point(x,88,z,BRASS)
                if r<=2:
                    b(x,84,z,x,86,z,LIGHT if r<1.5 else ICE)
                    h.point(x,88,z,STEEL)
        for dx,dz in ((-1,0),(1,0),(0,1),(0,-1)):
            l((58+3*dx,84,c+3*dz),(58+3*dx,86,c+3*dz),METAL)
        for x in (48,68):
            b(x-2,82,c-1,x+2,82,c+1,OAK)
            b(x-2,83,c,x+2,83,c,WOOD)
            for i in (x-2,x+2):
                h.point(i,83,c,BRASS)
    # The observation port follows the original chin slope, entirely below the lip.
    # Only swap occupied shell cells for glass, preserving its outside silhouette.
    for y in range(81,91):
        half=min(11,8+y-81,8+90-y)
        for z in range(104-half,105+half):
            pane=h.region(25,y,z,39,y,z)
            beam=abs(z-104) in (half,4) or y in (81,90)
            if y in (88,89):
                pane[:,:,11:]=AIR
            pane[pane!=AIR]=BRASS if beam else ICE
    b(40,82,94,40,91,114,STEEL)
    b(40,82,96,40,89,112,AIR)
    b(40,90,96,40,90,112,BRASS)
    b(40,81,96,40,81,112,TEAL)
    for z in (95,113):
        b(41,82,z,41,90,z,DARK)
        b(41,84,z,41,87,z,LIGHT)


def verify_jaw_loop(h):
    """Explicit paths prevent the general flood check from finding a shortcut over a rail."""
    def clear(x,y,z,w=1,d=1,head=3):
        block=h.region(x,y,z,x+w-1,y+head,z+d-1)
        assert block[0].all() and not block[1:].any(), ("obstructed passage",x,y,z)

    def walk(*waypoints):
        for (x,y,z),(u,v,w) in zip(waypoints,waypoints[1:]):
            n=abs(x-u)+abs(z-w)
            assert n and (x==u or z==w) and abs(y-v) in (0,n)
            for i in range(n+1):
                clear(x+(u-x)*i//n,y+(v-y)*i//n,z+(w-z)*i//n,head=4 if y!=v else 3)

    # Five whole lanes of each flight. Four free blocks for jumping up full blocks.
    for z in range(191,209):
        clear(190,max(0,1+(206-z)//2),z,head=4)
    walk((190,8,191),(190,8,187),(192,8,187),(192,8,184))
    for i in range(6):
        x,start,sign=(196,167,1) if i%2 else (190,184,-1)
        y=8+16*i
        length=12 if i==5 else 16
        for j in range(1,length+1):
            clear(x,y+j,start+j*sign,w=5,head=4)
        end=start+length*sign
        y+=length
        opposite=192 if i%2 else 198
        walk((x+2,y,end),(x+2,y,end+sign*2),(opposite,y,end+sign*2))
        if i<5:
            walk((opposite,y,end+sign*2),(opposite,y,end+sign))
    walk((195,72,185),(195,72,194),(171,72,194))
    walk((192,100,181),(192,100,173),(196,100,173),(196,100,124))
    # Service deck to the stairs and down to the return junction.
    walk((196,100,124),(154,100,124),(154,100,121),(112,100,121),
         (93,81,121),(85,81,121),(85,81,106))
    for x in range(94,113):
        clear(x,x-12,119,d=5,head=4)
    clear(113,100,119,w=37,d=5)
    clear(79,81,104,w=99,d=5)
    walk((85,81,106),(68,81,106),(68,81,104),(42,81,104))
    # The return via the court must work even if the service stairs are closed.
    walk((85,81,106),(179,81,106),(179,81,124),(184,81,124),(184,91,114),
         (184,91,112),(190,91,112),(190,91,113),(190,100,122),(190,100,124),(196,100,124))


def leviathan():
    h=Yard("W18","机械利维坦号",381,209,-10,210)
    leviathan_skin(h)
    leviathan_back(h)
    tour(h)
    conning(h)
    lookout(h)
    jaw_gallery(h)
    verify_jaw_loop(h)
    hull_x=np.flatnonzero(h.blocks[43-h.lo:].any(axis=(0,1)))
    assert hull_x[0]<=3 and hull_x[-1]>=378 and np.all(np.diff(hull_x)==1), "disconnected prow or tail"
    h.checks={"龙骨观景台":(201,8,107),"岸台":(183,8,181),"接驳塔瞭望台":(171,72,194),
              "接驳梯顶":(192,100,181),"侧舱门":(196,100,159),"下颌梯顶":(115,100,121),
              "下颌回廊":(125,81,106),"下颌罗盘厅":(58,81,104),"下颌斜窗":(42,81,104),
              "机舱":(196,100,131),"标本庭":(184,81,104),"通往舰桥":(152,175,104),
              "舰桥":(137,175,104),"背脊长廊":(214,175,104)}
    h.notes=["首向西，叉角外颚、分节甲脊与三棱刺尾。",
             "左右三联水翼采用不同角度，下方为观海扇台与液压托架。无液体，标本庭使用蓝色实体与玻璃。",
             "接驳梯按净宽五格双跑与十六格分段，扩大为 x189..201、z165..186，岸台视点向西让开梯口。",
             "第四跑南面接瞭望台，沿金色导向向西看舰首。机舱沿金线下十九阶至下颌罗盘厅，循青线返回标本庭。",
             "水庭折返梯最东侧至 x192。舰桥廊道与梯口交界让出梯段。静态核查含三格净高连通、接驳塔与下颌梯五宽四高。"]
    return h

if __name__ == "__main__":
    buildings = {"W16": hive, "W17": babel, "W18": leviathan}
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("codes", nargs="*")
    parser.add_argument("--out", type=Path, default=DEFAULT)
    args=parser.parse_args()
    if args.out.resolve() not in (DEFAULT.resolve(), DEFAULT.parent.parent.resolve() / "WondersV4" / "Harbor"):
        parser.error("Use the V3 or V4 Harbor output directory")
    for code in args.codes or buildings:
        if code not in buildings:
            parser.error("unknown code: " + code)
        model=buildings[code]()
        model.save(args.out)
        del model
        gc.collect()
