"""Build East V3. W01 and W02 retain the V2 C/D geometry, W03 uses the new carving.
Python 3.12 + NumPy.  Run east.py [W01 W02 W03] [--out DIR].  No game dependencies.
"""
import argparse
import gc
import json
from math import atan2, ceil, cos, hypot, pi, sin, sqrt
from pathlib import Path

import numpy as np

OUT = Path.cwd() / "outputs/sovereign/WondersV3/East"
# Full blocks only. Copper colours are primarily clay and wool, not copper blocks.
materials = """air stone_bricks andesite polished_andesite chiseled_stone_bricks
deepslate_tiles polished_deepslate deepslate_bricks cobbled_deepslate
red_terracotta red_concrete brown_concrete dark_oak_planks spruce_planks oak_planks
white_concrete calcite smooth_sandstone smooth_quartz cyan_concrete cyan_wool cyan_terracotta
light_blue_terracotta light_blue_wool blue_terracotta green_terracotta lime_terracotta
yellow_terracotta yellow_concrete gold_block ochre_froglight sea_lantern
black_stained_glass light_blue_stained_glass blue_stained_glass
orange_terracotta terracotta brown_terracotta orange_concrete black_concrete
white_terracotta gray_concrete stripped_dark_oak_log stripped_spruce_log
moss_block mossy_stone_bricks cherry_planks pink_terracotta""".split()
(AIR, BRICK, ROCK, STONE, CARVE, TILE, SLATE, DB, BASE,
 RED, RUBY, BLOOD, DARK, WOOD, OAK, WHITE, ICE, CREAM, Q, JADE, AZ, PATINA,
 BLUE, SKY, SEA, OLIVE, LEAF, OCHRE, SUN, GOLD, LAMP, GLOW, INK, GLASS, DEEP,
 BRONZE, CLAY, RUST, TANGERINE, BLACK, BONE, GRAY, LOG, PINE, MOSS, MOSSY, CHERRY, PINK
 ) = range(len(materials))


class Model:
    def __init__(self, code, name, width, depth, ymin, ymax, entrance):
        self.code, self.ymin, self.ymax = code, ymin, ymax
        self.w, self.d = width, depth
        self.a = np.zeros((ymax-ymin+1, depth, width), np.uint8)
        self.meta = dict(code=code, name=name, entrance=entrance, reserves=[], notes=[],
                         size=[width,depth,ymax-ymin+1], ymin=ymin, ymax=ymax)

    def view(self,x,y,z,X,Y,Z):
        assert 0 <= x <= X < self.w and 0 <= z <= Z < self.d and self.ymin <= y <= Y <= self.ymax, (self.code,x,y,z,X,Y,Z)
        return self.a[y-self.ymin:Y-self.ymin+1,z:Z+1,x:X+1]

    def box(self,x,y,z,X,Y,Z,c):
        self.view(x,y,z,X,Y,Z)[:] = c

    def pt(self,x,y,z,c):
        self.a[y-self.ymin,z,x] = c

    def ring(self,x,y,z,X,Y,Z,c,n=1):
        b=self.box
        b(x,y,z,X,Y,z+n-1,c); b(x,y,Z-n+1,X,Y,Z,c)
        b(x,y,z,x+n-1,Y,Z,c); b(X-n+1,y,z,X,Y,Z,c)

    def reserve(self,name,p,q):
        self.meta["reserves"].append(dict(name=name,min=p,max=q))

    def line(self,pts,c,r=0):
        for p,q in zip(pts,pts[1:]):
            dx,dy,dz=(b-a for a,b in zip(p,q))
            n=max(abs(dx),abs(dy),abs(dz),1)
            for i in range(n+1):
                x,y,z=(round(a+v*i/n) for a,v in zip(p,(dx,dy,dz)))
                if r: self.box(x-r,y-r,z-r,x+r,y+r,z+r,c)
                else: self.pt(x,y,z,c)

    def flags(self,x,z,X,Z,y=0,c=STONE):
        self.box(x,y-1,z,X,y-1,Z,BRICK)
        self.box(x,y,z,X,y,Z,c)
        if X-x>=4 and Z-z>=4:
            self.ring(x,y,z,X,y,Z,SLATE)
            self.ring(x+1,y,z+1,X-1,y,Z-1,CREAM)
            for xx in range(x+3,X-1,6):
                for zz in range(z+3,Z-1,6):
                    self.pt(xx,y,zz,CARVE)

    def pillar(self,x,z,lo,hi,r=1):
        b=self.box
        for i,j,w,c in [(lo,lo,r+1,SLATE),(lo+1,lo+1,r+1,STONE),(lo+2,lo+2,r,CREAM),
                         (lo+3,hi-3,r,RED),(hi-2,hi-2,r,OCHRE),(hi-1,hi-1,r+1,LOG),(hi,hi,r+1,JADE)]:
            if i<=j:b(x-w,i,z-w,x+w,j,z+w,c)
        if r and hi-lo>7:
            for s in (-1,1):
                b(x+s*r,lo+3,z,x+s*r,hi-3,z,RUBY)
                b(x,lo+3,z+s*r,x,hi-3,z+s*r,RUBY)

    def rail(self,x,z,X,Z,y):
        assert x==X or z==Z
        self.box(x,y+1,z,X,y+1,Z,DB)
        for i in range(0,1+max(X-x,Z-z),5):
            u=x+i*(x!=X); v=z+i*(z!=Z)
            self.pt(u,y+1,v,CREAM); self.pt(u,y+2,v,SLATE if i%15 else LAMP)

    def service(self,plots):
        # Platform rings are outside the protected house, including after an upgrade.
        for title,lo,hi,station in plots:
            x,y,z=lo; X,Y,Z=hi
            self.flags(x-4,z-4,X+4,Z+4)
            self.reserve("Pagoda "+title,lo,hi)
            sx,sy,sz=station
            self.reserve(title+"交接箱",station,(sx,sy+2,sz))
            self.pt(sx,0,sz,OCHRE)
        for x in (2,self.w-3):
            self.flags(x-2,6,x+2,self.d-3)
            self.box(x-1,0,6,x+1,0,self.d-3,STONE)
        for z in (self.d-6,):
            self.flags(0,z-2,self.w-1,z+2)
            self.box(1,0,z-1,self.w-2,0,z+1,STONE)

    def finish(self,out):
        for p in self.meta["reserves"]:self.box(*p['min'],*p['max'],AIR)
        for p in self.meta["reserves"]:assert not self.view(*p['min'],*p['max']).any()
        x,y,z=self.meta['entrance']
        assert self.a[y-1-self.ymin,z,x] and not self.view(x-1,y,z,x+1,y+2,z).any()
        counts=np.bincount(self.a.ravel(),minlength=len(materials))
        ids=np.flatnonzero(counts)
        assert ids[0]==0
        palette=np.array(["minecraft:"+materials[i] for i in ids])
        remap=np.zeros(len(materials),np.uint8)
        remap[ids]=np.arange(len(ids),dtype=np.uint8)
        for layer in self.a: layer[:]=remap[layer]
        count=int(self.a.size-counts[0])
        self.meta.update(blockCount=count, materials={str(k):int(counts[i]) for k,i in zip(palette[1:],ids[1:])})
        out.mkdir(parents=True,exist_ok=True)
        (out/(self.code+".json")).write_text(json.dumps(self.meta,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
        np.savez_compressed(out/(self.code+".npz"),blocks=self.a,palette=palette,ymin=self.ymin)
        print(self.code, self.a.shape, count, "blocks,",len(ids)-1,"materials,",len(self.meta['reserves']),"clear boxes",flush=True)


def east_roof(m,cx,cz,y,rx,rz,rise,tip):
    """A hip roof with a raised ridge and swept corners. All four edges have fascia."""
    b=m.box
    for i in range(-rx,rx+1):
        for j in range(-rz,rz+1):
            a=abs(i); d=abs(j)
            e=min(rx-a,rz-d)
            corner=max(0,1-(rx-a)/max(2,rx*.38))*max(0,1-(rz-d)/max(2,rz*.45))
            h=y+round(rise*(e/min(rx,rz))**1.6+tip*corner**1.3)
            x,z=cx+i,cz+j
            b(x,h-2,z,x,h,z,TILE if (i+j)%3 else DB)
            if e==0:
                m.pt(x,h-2,z,RED); m.pt(x,h-1,z,OCHRE)
            if rx-a==rz-d or e==min(rx,rz):
                b(x,h,z,x,h+1,z,PATINA)
                if e==0:m.pt(x,h+1,z,GOLD)


def seal(m):
    b=m.box
    # Six three-block walls with corner cuts, inlaid brass rails and a reversed printing face.
    for y in range(26,58):
        t=min(y-26,57-y)
        for x in range(-16,17):
            for z in range(-16,17):
                a,d=sorted((abs(x),abs(z)))
                if a>=14 or (d<14 and t>=3): continue
                c=JADE if (a//4+y//5)%2 else AZ
                if t<3 or d==13 or a>=12: c=PATINA
                if t in (1,4) or a==11: c=OCHRE
                if t==0: c=BLOOD
                if t==0 and d in (11,12): c=CREAM
                if t==1 and a==12 and d==16: c=GOLD
                m.pt(x+80,y,z+65,c)
    # An angular seal-script 印. The same intaglio is visible from each of four approaches.
    for u,v,U,V in [(-8,6,-7,8),(-6,7,-4,8),(-3,8,-1,9),(-8,-7,-7,6),
                    (-8,0,-2,1),(-8,-7,-2,-6),(1,-9,2,8),(1,7,8,8),
                    (7,-5,8,8),(5,-5,6,-4)]:
        for s in (-1,1):
            b(80+u,42+v,65+s*16,80+U,42+V,65+s*16,CREAM)
            b(80+s*16,42+v,65+u,80+s*16,42+V,65+U,CREAM)
        b(80-U,26,65+v,80-u,26,65+V,WHITE)
    for y,w,c in [(58,8,SLATE),(59,7,OCHRE),(60,6,PATINA)]: b(80-w,y,65-w,80+w,y,65+w,c)
    for k in (-3,3):
        for i in range(-7,8):
            for j in range(8):
                if .40 <= (i/7.3)**2+((j-3)/4.5)**2 <= 1:
                    b(80+i,60+j,65+k-1,80+i,60+j,65+k+1,OCHRE if j==7 else JADE)
                    b(80+k-1,60+j,65+i,80+k+1,60+j,65+i,JADE)


def academy():
    m=Model("W01","悬印书院",161,141,-5,83,(80,1,140))
    b=m.box
    m.service([("染坊",(5,-2,12),(29,23,30),(30,1,16)),("机械师",(137,-2,12),(155,18,36),(136,1,21))])
    m.flags(31,21,135,30)
    for x in (32,120):
        m.flags(x,27,x+8,135)
        for z in (38,56,74,92):
            m.pillar(x+4,z,1,9,0)
            east_roof(m,x+4,z,11,4,6,2,2)
    # Black glass is the still surface, not a liquid source.
    b(42,-5,30,118,-1,105,BRICK)
    b(49,-3,37,111,-2,99,AIR); b(49,-1,37,111,-1,99,INK)
    b(49,-4,37,111,-4,99,TILE)
    for k in (0,1,5,6): m.ring(42+k,-1,30+k,118-k,-1,105-k,SLATE if k%2==0 else CREAM)
    for x in (42,112): m.flags(x,30,x+6,105)
    for z in (30,100): m.flags(42,z,118,z+5)
    m.flags(75,30,85,105,0,WHITE)
    for x in (75,85):
        m.rail(x,36,x,99,0)
        for z in (38,49,65,81,92): b(x,-3,z,x,-1,z,DB)
    for x in (42,116):
        for z in (49,65,81):
            m.pillar(x+1,z,0,16,2)
            for i in range(4):
                b(x-1-i,12+i,z-1,x+3+i,12+i,z+1,(LOG,RED,JADE,SLATE)[i])
    # Mirrored arms: sweeping red underside, carved brackets, jade purlins, dark tile tops.
    for sign in (-1,1):
        for y in range(15,73):
            t=max(y,17)
            xc,width,thick=[float(np.interp(t,[17,40,55,72],v)) for v in
                            ([43,48,61,77],[25,35,43,27],[7,9,7,3])]
            span=(width-1)/2
            for z in range(35,97):
                dz=abs(z-65)
                if dz>span:continue
                top=round(y+2*(dz/span)**3)
                x=round(80+sign*(80-xc))
                r=int(thick//2)
                for h in range(-r,r+1):
                    xx=x+sign*h
                    c=RED if abs(h)<r else (TILE if h>0 else LOG)
                    if h==r-1:c=DB if z%4 else PATINA
                    if h==-r+1:c=RUBY
                    if dz>=span-1.5:c=OCHRE if h==r-1 else SLATE if h==r else RED
                    if z%7==2 and h==-r:c=OCHRE
                    if 26<=top<=54 and abs(xx-80)<=16:continue
                    m.pt(xx,top,z,c)
        # The end caps sweep up toward both front and back, leaving the middle open.
        for z0,s in ((35,1),(96,-1)):
            for k in range(23):
                z=z0+s*k
                q=(1-k/22)**2
                xl=round(44+5*(1-q)); xh=round(38+20*(1-q))
                yl=round(45-9*(1-q)); yh=round(82-30*(1-q))
                for y in range(yl,yh+1):
                    f=(y-yl)/(yh-yl)
                    x=80+sign*(80-round(xl+(xh-xl)*f))
                    r=round(1+3*(1-f))
                    for dx in range(-r,r+1):
                        c=RED if dx<r-1 else PATINA if dx==r-1 else TILE
                        if k==0 and dx<r:c=OCHRE if abs(dx)==r-1 else RUBY
                        if y>=yh-2:c=(JADE,SLATE,OCHRE)[y-yh+2]
                        m.pt(x+sign*dx,y,z,c)
                if k in (0,7,16):
                    m.line([(80+sign*(80-xl),yl,z),(80+sign*35,17,z0+s*16)],LOG,1)
            xx=80+sign*41
            m.line([(xx,82,z0),(xx-sign*4,79,z0),(xx-sign*7,79,z0)],OCHRE)
            b(xx-sign*7,75,z0,xx-sign*7,78,z0,RUBY)
            m.pt(xx-sign*7,74,z0,LAMP)
        for z in (48,56,65,74,82):
            m.line([(80+sign*37,15,z),(80+sign*31,36,z),(80+sign*25,45,z),(80+sign*18,52,z)],RED,1)
            m.line([(80+sign*37,16,z),(80+sign*35,33,z),(80+sign*31,39,z)],OCHRE)
    b(76,69,55,84,71,75,SLATE)
    b(78,66,63,82,70,67,RED)
    seal(m)
    for x in (74,86):
        for z in (59,71):
            b(x,-3,z,x,7,z,SLATE);m.pillar(x,z,8,23,0)
    for z in (59,71):b(74,23,z,86,24,z,DB)
    for x in (74,86):b(x,23,59,x,24,71,OCHRE)
    m.flags(42,106,118,134,0,BONE)
    m.flags(72,116,88,130,4,WHITE)
    m.ring(72,0,116,88,3,130,BRICK)
    m.flags(74,131,86,140)
    for i in range(4):
        b(75,0,137-i*2,85,i+1,138-i*2,CREAM)
    for x in (44,94):
        for xx in range(x,x+24,6):
            for z in (107,117):m.pillar(xx,z,1,5,0)
        east_roof(m,x+10,112,8,13,6,2,2)
    for x in (53,64,96,107):
        for z in (124,130):
            b(x,1,z,x,5,z,LOG)
            b(x-2,5,z,x+2,5,z,JADE)
            for dx in (-2,2):b(x+dx,2,z,x+dx,4,z,CREAM)
    # Keep a dry three-wide path beneath the paper guides on both sides.
    for z in (39,53,77,91,103):
        for x in (78,82):b(x,1,z,x,4,z,RED)
        b(78,4,z,82,4,z,OCHRE)
    for x in (78,82):b(x,4,31,x,4,105,DARK)
    m.reserve("压头全扫区",(76,9,60),(84,24,68))
    m.reserve("印下天光",(74,25,58),(86,25,72))
    m.reserve("纸渡带",(79,5,30),(81,7,105))
    m.reserve("连续纸廊",(46,1,108),(114,4,115))
    m.reserve("西缓存",(42,1,113),(45,3,115))
    m.reserve("换版台",(79,1,118),(81,3,120))
    m.reserve("传动地坑",(102,-4,115),(116,-1,135))
    m.reserve("离合主轴",(78,-3,118),(111,-1,122))
    m.reserve("井下支轴",(78,-3,106),(82,-1,120))
    m.reserve("五格轴井",(78,-4,104),(82,4,108))
    m.reserve("检修东口",(117,-4,119),(121,-1,123))
    m.meta["notes"]=["池面以黑玻璃代水。纸道与压头待装，y25不封口。","换版台在试符台下，轴井上方空3格。地面职业屋独立接入。"]
    return m


def bell(m,x,y,z,r,h,n):
    b=m.box
    # Bells are shells of revolution, open at the lip. Small bells taper earlier
    # so their neighbours' flared lips have a clear space even in profile.
    main = n==5
    skirt=r+2
    for dy in range(-h,h+1):
        t=(dy+h)/(2*h)
        rad = r*(1-.24*t) + 2*max(0,1-4*t)
        if t>.72: rad *= sqrt(max(0,1-((t-.72)/.31)**2))
        wall=3 if main else 1.6
        for i in range(-skirt,skirt+1):
            for j in range(-skirt,skirt+1):
                d=hypot(i,j)
                if d>rad+.24 or d<rad-wall and dy<h-(2 if main else 1):continue
                angle=(atan2(j,i)+pi)*6/pi
                rib=abs(angle-round(angle))
                k=dy+h
                c=BRONZE if t<.8 else CLAY
                if rib<.095:c=CLAY
                if t<.23:
                    c=(RUST, OCHRE, PATINA, BRONZE, RUST, OCHRE)[min(5,int(t*23))]
                    if main and 3<=k<=9 and abs(k-4-10*rib)<1.2:c=OCHRE
                elif t<.27 or .70<t<.76:c=RUST
                elif .77<t<.8 or .31<t<.35:c=OCHRE
                elif .80<=t<.90:c=PATINA
                elif .4<=t<=.64:
                    if abs((abs(t-.52)*7.6+rib*2.3)-.8)<.23:c=OCHRE
                    if rib<.09 and abs(t-.52)<.04:c=SUN if main else CREAM
                if k==0:c=PATINA
                if k==1:c=OCHRE
                if (k==2 or dy==h) and rib<.08:c=GOLD
                m.pt(x+i,y+dy,z+j,c)
    # Hanging yoke and ring. The space below the lip is exclusively for the clapper.
    cap=y+h
    w=4 if main else 2
    b(x-w,cap,z-w,x+w,cap+1,z+w,PATINA)
    for s in (-1,1):
        b(x+s*w,cap+1,z-1,x+s*w,cap+1+w,z+1,OCHRE)
    b(x-w,cap+w+1,z-1,x+w,cap+w+1,z+1,SLATE)
    m.reserve("第%d钟槌扫区"%n,(x-4,y-h-12,z-4),(x+4,y-h-1,z+4))


def court():
    m=Model("W02","九霄钟庭",205,161,-5,119,(102,1,160))
    b=m.box
    m.service([("附魔师",(5,-2,15),(35,69,45),(36,1,29)),("配送站",(181,-2,15),(199,23,33),(180,1,20))])
    m.flags(37,9,179,17)
    for x in (38,165):
        m.flags(x,9,x+7,156)
        for z in (53,79,105,131):
            m.pillar(x+3,z,1,8,0)
            east_roof(m,x+3,z,10,4,5,2,2)
    m.flags(43,94,161,149,0,BONE)
    m.flags(87,148,117,160,0,WHITE)
    m.flags(40,18,164,93,0,STONE)
    # Long isolated range, dark backstop, narrow glass inspection windows.
    b(97,1,17,107,10,19,DB)
    for u in range(-4,5):
        for v in range(-4,5):
            rad=hypot(u,v)
            if rad<4.45:m.pt(102+u,5+v,19,(GOLD,RED,WHITE,RUBY,CREAM)[int(rad)])
    for x in (98,106):
        b(x,1,19,x,4,110,GLASS)
        for z in range(20,111,9):
            b(x,1,z,x,5,z,LOG);m.pt(x,6,z,OCHRE)
        b(x,1,19,x,1,110,DB)
        b(x,5,19,x,5,110,JADE)
    b(98,1,111,106,4,111,GLASS)
    b(100,0,20,104,0,110,TILE)
    for z in range(20,111,6):m.pt(102,0,z,CREAM)
    m.reserve("封闭试射靶轴",(100,1,20),(104,6,110))
    m.reserve("谱台操控位",(100,5,118),(104,8,125))
    m.reserve("谱纸缓存",(43,1,138),(59,3,142))
    m.reserve("主轴机位",(144,1,137),(148,4,143))
    m.reserve("主轴暗沟",(145,-4,92),(147,-1,141))
    m.reserve("离合竖井",(145,-4,92),(147,8,94))
    m.reserve("翼梁分轴",(145,9,91),(147,99,93))
    # Twin galleries behind the safety screens, reached by stairs from the south.
    for s in (-1,1):
        side=102+s*24
        m.flags(side-6,95,side+6,149)
        for i in range(8):
            lo=129-i*2
            b(side-2,1,lo,side+2,i+1,lo+1,CREAM if i%2 else STONE)
        b(side-3,7,89,side+3,8,114,BRICK)
        for j in (-3,3):m.rail(side+j,93,side+j,114,8)
        for z in (92,101,110):
            for j in (-2,2):m.pillar(side+j,z,1,7,0)
        for u in (side-6,side+6):
            for z in (135,146):m.pillar(u,z,1,8,0)
        east_roof(m,side,140,10,7,8,3,2)
        for z in (51,70):
            b(min(102+5*s,102+53*s),0,z,max(102+5*s,102+53*s),0,z+1,SLATE)
        for z in (29,47,65,83):
            for u in (102+s*14,102+s*49):
                m.ring(u-4,0,z-4,u+4,0,z+4,PATINA)
                m.pt(u,0,z,CARVE)
    m.flags(82,113,122,127,4,CREAM)
    m.ring(82,1,113,122,3,127,BRICK)
    for i in range(4):
        b(94,1,134-i*2,110,i+1,135-i*2,WHITE)
    for x in (82,122):m.rail(x,113,x,127,4)
    for x in (69,135):
        for z in (111,128):
            m.pillar(x,z,1,10,1)
            east_roof(m,x,z,12,4,5,3,2)
    # The signal bus and the gallery cross above the safety walls.
    b(49,7,87,155,7,93,SLATE); b(49,8,87,155,8,93,WOOD)
    m.rail(49,87,155,87,8)
    for j in (49,62,73,90,114,132,153):
        if j not in (90,114):
            m.pillar(j,90,1,7,0)
    for n,x in enumerate((52,64,77,88,102,116,129,142,152),1):
        b(x-1,7,89,x+1,7,91,OCHRE)
        m.reserve("第%d钟信号座"%n,(x-1,8,89),(x+1,10,90))
    # Asymmetrical roof. The lower western arm lifts all the way to the eastern finial.
    def profile(x):
        xp=[40,60,88,116,142,164]
        return (float(np.interp(x,xp,[23,47,70,83,101,116])),
                float(np.interp(x,xp,[30,50,40,35,24,8])))
    for x in (44,82,118,160):
        y=round(profile(x)[0]+max(0,1-abs(x-55)/24)*8)
        for z in (32,82):
            m.flags(x-4,z-4,x+4,z+4)
            b(x-2,-5,z-2,x+2,0,z+2,BASE)
            m.pillar(x,z,1,y-5,1)
            for yy in range(14,y-10,19):
                b(x-2,yy,z-2,x+2,yy,z+2,DB)
                b(x-1,yy+1,z-1,x+1,yy+1,z+1,OCHRE)
            for j in range(4):
                w=min(4,1+j)
                b(x-w,y-6+j,z-1,x+w,y-6+j,z+1,(RED,JADE,OCHRE,TILE)[j])
        b(x-1,y-4,32,x+1,y-2,82,LOG)
        b(x,y-1,32,x,y-1,82,RED)
        for z in (32,82):
            m.line([(x,y-16,z),(x,y-5,42 if z==32 else 72)],RED,1)
    bells=[(52,32,57,4,5),(64,41,57,5,6),(77,49,57,6,7),(88,58,76,5,6),
           (102,55,59,15,27),(116,66,76,5,6),(129,72,56,6,7),(142,79,56,5,6),(152,81,70,4,4)]
    for x in range(40,165):
        cy,width=profile(x)
        for dz in range(-35,36):
            edge=abs(dz)/(width/2)
            if edge>1:continue
            z=57+dz
            # Turn the lowest wing edge up over the suspension rings.
            lift=max(0,1-abs(x-55)/24)*8
            y=round(cy+3*edge**2-1.7*sin((x-40)*pi/124)+lift)
            # Lift the rafters locally clear of the main bell's crown.
            if abs(x-102)<19:
                y=max(y,round(91-.046*(x-102)**2))
            y=min(116,y)
            b(x,y-2,z,x,y+2,z,TILE)
            m.pt(x,y-2,z,RUBY if dz%6 else OCHRE)
            m.pt(x,y-1,z,RED)
            if dz%4==0:m.pt(x,y+2,z,PATINA)
            if edge>=.85:
                m.pt(x,y,z,JADE);m.pt(x,y-1,z,OCHRE)
            if edge>.93 and x%5==0:m.pt(x,y+1,z,SUN)
            if dz==0:m.pt(x,y+2,z,OCHRE)
    # Slender feather trusses along the roof edges. Each has its own cut-back.
    for a in range(43,154,12):
        h,w=profile(a)
        h+=max(0,1-abs(a-55)/24)*8
        for s in (-1,1):
            z=57+s*(round(w/2)-1)
            top=min(116,round(h)+19)
            tip=57+s*min(34,round(w/2)+10)
            for offset,c in [(-2,RED),(-1,OCHRE),(0,TILE),(1,JADE)]:
                m.line([(a,round(h)+offset,z),(a+6,round(h)+offset+5,tip-5*s),
                        (a+10,top+offset,tip)],c,1 if offset==0 else 0)
    for n,(x,y,z,r,h) in enumerate(bells,1):
        # Clearance cut is local to the upper suspension, not a rectangular cut across the wing.
        yc=round(profile(x)[0]+max(0,1-abs(x-55)/24)*8); target=max(y+h+3, yc)
        if n==5:target=91
        for j in range(max(1,y-h),y+h+1):
            rad=round((r+1)*max(.6,1-max(0,(j-y)/h)*.38))
            for i in range(-rad,rad+1):
                dz=int(sqrt(rad*rad-i*i))
                b(x+i,j,z-dz,x+i,j,z+dz,AIR)
        b(x,target-1,min(z,57),x,target,max(z,57),DB)
        b(x,y+h+1,z,x,target+1,z,OCHRE)
        bell(m,x,y,z,r,h,n)
    m.meta["notes"]=["钟号自西向东。第一至四、第六至八口副钟半径缩1格，保留给定钟高和下摆外扩。主钟冠上翼梁局部抬高。","每钟下方留9×9×12槌区，插座在检修廊北缘。谱台与职业屋服务箱分离，信号和机械另接。"]
    return m


def pagoda(m):
    """Five eaves on four terraced foundations. Preserve a clear south stair."""
    b=m.box
    m.flags(78,68,182,143,0,BONE)
    m.ring(79,-8,69,181,-1,142,BASE,2)
    for k,(y0,y1) in enumerate(((1,4),(5,14),(15,25),(26,38))):
        r=48-4*k; d=33-3*k
        z=105
        # Corner courts on independent foundations. The centre stays open under the bridge.
        for s in (-1,1):
            for t in (-1,1):
                x0,x1=sorted((130+s*9,130+s*r))
                z0,z1=sorted((z+t*6,z+t*d))
                m.ring(x0,y0,z0,x1,y1-1,z1,BRICK,2)
                b(x0,y1-1,z0,x1,y1,z1,CREAM)
                m.ring(x0-1,y1-1,z0-1,x1+1,y1,z1+1,SLATE)
                for xx in range(x0+2,x1,6):
                    b(xx,y0,z+t*d,xx+1,y1-1,z+t*d,STONE)
                    if k and xx+3<x1:
                        b(xx+2,y0+1,z+t*d,xx+3,y1-3,z+t*d,TILE)
                        b(xx+2,y0+2,z+t*d,xx+2,y1-4,z+t*d,RED)
                for zz in range(z0+2,z1,6):
                    b(130+s*r,y0,zz,130+s*r,y1-1,zz+1,CARVE)
                m.rail(x0,z+t*d,x1,z+t*d,y1)
        b(130-r,y1-1,100,130+r,y1,110,BRICK)
        b(122,y1-1,105-d,138,y1,105,STONE)
        for xx in (118,142):
            for zz in (95,115):
                b(xx-1,y0,zz-1,xx+1,y1,zz+1,BASE)
    # Sun-facing processional stair. At its summit the two sides meet under the gate.
    for i in range(38):
        z=143-i
        b(122,1,z,138,40,z,AIR)
        b(123,max(0,i-1),z,137,i+1,z,CREAM if i%5 else WHITE)
        for x in (122,138):
            b(x,1,z,x,i+2,z,SLATE)
            if i%4==0:m.pt(x,i+3,z,CARVE)
    b(119,37,90,141,38,105,STONE)
    b(112,37,99,148,38,105,BONE)
    for sx in (-1,1):
        for sz in (-1,1):
            x,z=130+sx*31,104+sz*20
            b(x-4,38,z-4,x+4,39,z+4,DB)
            for p in (-3,3):
                for q in (-3,3): m.pillar(x+p,z+q,40,46,0)
            east_roof(m,x,z,48,8,7,3,3)
    # Open lantern galleries, bracket clusters, lintels, lattice work and a core pagoda.
    for k,(y,rx,rz) in enumerate([(52,42,34),(79,35,30),(107,29,25),(135,23,19),(165,15,14)]):
        z=101
        floor=[38,57,84,112,140][k]
        rw=[27,23,20,16,11][k]; rd=[20,17,15,13,10][k]
        if k:
            b(130-rw-3,floor-1,z-rd-3,130+rw+3,floor,z+rd+3,BRICK)
            m.ring(127-rw,floor+1,z-rd-3,133+rw,floor+1,z+rd+3,CREAM)
            m.ring(127-rw,floor-1,z-rd-3,133+rw,floor-1,z+rd+3,RED)
        m.ring(119,floor+1,90,141,y+2,112,RED,2)
        for s in (-1,1):
            for dx in (-10,-5,0,5,10):
                b(130+dx-1,floor+3,z+s*11,130+dx+1,y-4,z+s*11,LOG)
                b(130+dx,floor+4,z+s*11,130+dx,y-5,z+s*11,CREAM)
                b(130+s*11,floor+3,z+dx-1,130+s*11,y-4,z+dx+1,BLOOD)
                b(130+s*11,floor+4,z+dx,130+s*11,y-5,z+dx,CREAM)
            for x in np.linspace(130-rw,130+rw,7).round().astype(int):
                x=int(x)
                if k==0 and x==130: continue
                m.pillar(x,z+s*rd,floor+1,y-4,1)
                b(x-2,y-4,z+s*rd-2,x+2,y-3,z+s*rd+2,RUBY)
                b(x-3,y-3,z+s*rd-1,x+3,y-3,z+s*rd+1,JADE)
            for dz in (-rd//2,0,rd//2):m.pillar(130+s*rw,z+dz,floor+1,y-4,1)
            for dx in (-rw,rw):
                # Bracket cantilevers turn upward toward each roof corner.
                m.line([(130+dx,y-10,z+s*rd),(130+(1 if dx>0 else -1)*(rx-4),y-2,z+s*(rz-4))],RED,1)
                x=130+(rx-2)*(1 if dx>0 else -1)
                b(x,y-6,z+s*(rz-2),x,y+1,z+s*(rz-2),LOG)
                b(x-1,y-7,z+s*(rz-2)-1,x+1,y-5,z+s*(rz-2)+1,RUBY)
                m.pt(x,y-8,z+s*(rz-2),OCHRE)
        m.ring(130-rw-1,y-4,z-rd-1,130+rw+1,y-3,z+rd+1,LOG,2)
        east_roof(m,130,z,y,rx,rz,3,5)
        for s in (-1,1):
            for dx in (-rx+3,-rx//2,0,rx//2,rx-3):
                m.line([(130+dx,y-3,z+s*(rz-3)),(130+dx,y-4,z+s*rd)],RED,1)
        # Preserve the central shaft through the roof.
        b(124,y-3,95,136,y+4,107,AIR)
        for x in (119,141):
            for zz in (90,112):b(x-1,y-1,zz-1,x+1,y+6,zz+1,RED)
    b(126,39,89,134,48,114,AIR)
    b(114,39,99,146,46,103,AIR)
    for x in (119,141):
        for z in (90,112):m.pillar(x,z,169,174,0)
    east_roof(m,130,101,175,13,13,3,4)
    b(129,177,100,131,179,102,JADE)
    b(130,180,101,130,181,101,GOLD)
    # Suspended gallery tied into the central side beams.
    for s in (-1,1):
        xc=130+32*s
        b(min(xc,130+s*11),94,96,max(xc,130+s*11),95,106,RED)
        b(xc-9,94,92,xc+9,95,110,SLATE)
        for a in (-1,1):
            for d in (-1,1):m.pillar(xc+a*6,101+d*6,96,102,1)
            m.line([(130+s*11,81,101+5*a),(xc,94,101+5*a)],RED,1)
        east_roof(m,xc,101,104,10,11,3,3)


def ellipsoid(m,p,r,c):
    x,y,z=p; a,b,d=r
    yy,zz,xx=np.ogrid[-b:b+1,-d:d+1,-a:a+1]
    mask=(xx/a)**2+(yy/b)**2+(zz/d)**2<=1.001
    m.view(x-a,y-b,z-d,x+a,y+b,z+d)[mask]=c


def tendril(m,pts,radii,c):
    last=pts[0]
    for n,(u,v) in enumerate(zip(pts,pts[1:])):
        delta=[b-a for a,b in zip(u,v)]
        steps=max(map(abs,delta))
        for i in range(steps+1):
            t=i/steps
            j=(1-t)*radii[n]+t*radii[n+1]
            p=tuple(round(a+t*b) for a,b in zip(u,delta))
            if j<.85:
                # Fill the two elbows of each digital diagonal so a whisker never
                # depends on edge-only contact with its neighbour.
                m.pt(p[0],last[1],last[2],c)
                m.pt(p[0],p[1],last[2],c)
                m.pt(*p,c)
            else:
                k=round(j)
                ellipsoid(m,p,(k,k,k),c)
            last=p


def dragon(m):
    # Smooth the turns through the given stations. Each sample stamps a tangent disc in
    # an orthonormal side/up frame. Remove the common interior after joining the sections.
    # Each station is x,y,z, breadth, depth, roll in degrees. The last bend turns
    # back towards the viewer. The flank rolls to the outside of the bend.
    stations=np.array([(246,32,189,1,1,8),(231,22,185,5,4,3),(213,24,159,8,7,-7),
        (205,34,130,9,8,-24),(224,58,86,14,12,-12),(186,58,52,16,15,6),
        (121,46,38,18,16,18),(64,39,58,21,18,18),(26,71,99,25,21,5),
        (35,104,151,33,26,-15),(61,116,182,34,27,-18),(103,100,185,26,21,-15),
        (148,86,165,22,18,2),(189,113,132,29,22,16),(192,144,101,46,35,34),
        (177,167,109,39,32,15),(156,178,126,34,29,2),(140,181,139,40,33,0)],dtype=float)
    pts=[]
    # Tangents are clamped on each axis at local extrema to avoid overshooting the envelope.
    delta=np.diff(stations,axis=0)
    tang=np.vstack((delta[0],np.where(delta[:-1]*delta[1:]<=0,0,(delta[:-1]+delta[1:])*.5),delta[-1]))
    for k,(a,b) in enumerate(zip(stations,stations[1:])):
        for t in np.linspace(0,1,ceil(np.linalg.norm(b[:3]-a[:3])*1.4),endpoint=False):
            pts.append((1-3*t*t+2*t**3)*a+(3*t*t-2*t**3)*b+t*(1-t)**2*tang[k]+t*t*(t-1)*tang[k+1])
    pts.append(stations[-1])
    p=np.array(pts)
    dirs=np.gradient(p[:,:3],axis=0)
    dirs/=np.linalg.norm(dirs,axis=1)[:,None]
    skin=m.a
    dorsal=[]
    length=0
    next_ridge=16.
    for i,(x,y,z,w,h,roll) in enumerate(p):
        tx,ty,tz=dirs[i]
        if i:length+=np.linalg.norm(p[i,:3]-p[i-1,:3])
        norm=hypot(tx,tz)
        sx,sz=tz/norm,-tx/norm
        ux,uy,uz=-ty*tx/norm,norm,-ty*tz/norm
        co,si=cos(roll*pi/180),sin(roll*pi/180)
        (sx,sy,sz),(ux,uy,uz)=(sx*co-ux*si,-uy*si,sz*co-uz*si),(ux*co+sx*si,uy*co,uz*co+sz*si)
        w,h=max(1.,w/2),max(1.,h/2)
        r=ceil(max(w,h))+2
        x0,x1=max(2,int(x)-r),min(258,int(x)+r)
        y0,y1=max(8,int(y)-r),min(222,int(y)+r)
        z0,z1=max(18,int(z)-r),min(220,int(z)+r)
        Y,Z,X=np.ogrid[y0:y1+1,z0:z1+1,x0:x1+1]
        X=X-x; Y=Y-y; Z=Z-z
        along=X*tx+Y*ty+Z*tz
        u=(X*sx+Y*sy+Z*sz)/w
        v=(X*ux+Y*uy+Z*uz)/h
        mask=(np.abs(along)<1.1)&(u*u*(1-.22*v)+v*v<1.045)
        # Staggered scales, gold lateral thread, porcelain belly and darker spine.
        va=v[mask]
        ang=np.arctan2(u[mask],va)*2.0
        # Overlapping jade scales curve forward; belly plates span the entire underside.
        a=length+along[mask]
        phase=(a+2.3*np.cos(ang*pi)+2.7*va)%8
        color=np.where(phase<1.35,SEA,np.where(phase>5.15,AZ,JADE))
        color=np.where((phase>6.6)&(np.abs(ang%1-.5)<.28),SKY,color)
        rib=(a+4.1*va)%7.5
        belly=np.where(rib<.8,RUST,np.where(rib<1.8,OCHRE,np.where(rib>5.3,WHITE,CREAM)))
        color=np.where(va<-.34,belly,color)
        color=np.where((va>=-.34)&(va<-.20),np.where(phase<1.5,BRONZE,SUN),color)
        color=np.where((va>=-.20)&(va<-.10),PATINA,color)
        color=np.where(va>.91,SEA,color)
        skin[y0-m.ymin:y1-m.ymin+1,z0:z1+1,x0:x1+1][mask]=color
        if length>=next_ridge:
            next_ridge+=max(4.5,min(8.,h*.65))
            base=(round(x+ux*(h-1)),round(y+uy*(h-1)),round(z+uz*(h-1)))
            peak=min(14,round(h*(.56 if len(dorsal)%3 else .95)))
            def spine(up,back):
                return (round(x+ux*(h+up)-tx*back),round(y+uy*(h+up)-ty*back),
                        round(z+uz*(h+up)-tz*back))
            dorsal.append((base,spine(1,-3),spine(peak,peak),spine(peak+2,peak+6)))
    del skin
    for j,(base,forward,apex,tip) in enumerate(dorsal):
        tendril(m,[base,forward,apex,tip],[2,2.1,1.3,.5],BRONZE)
        tendril(m,[base,apex,tip],[2.4,1.3,.4],RUBY)
        m.line([forward,apex],OCHRE,1)
        m.line([apex,tip],SUN)
        if j%3==0:m.pt(tip[0],tip[1]+1,tip[2],CREAM)
    for j in (-1,0,1):
        arc(m,[(217,24,165),(224+j*3,20,178),(236+j*5,22+j*3,191),
               (248+j*6,31+j*5,190+j*7),(248+6*j,37+j*4,186+8*j)], [3,3,2,1,.4], BRONZE)
        arc(m,[(217,25,165),(224+j*3,22,178),(236+j*5,24+j*3,191),
               (248+j*6,33+j*5,190+j*7),(248+6*j,37+j*4,186+8*j)], [1.8,2,1.2,.8,.35], SUN)
    forelegs(m)
    dragon_head(m)


def arc(m,pts,radii,c):
    """Cubic strokes in 3-space with varying thickness and connected one-voxel tips."""
    p=np.column_stack((pts,radii))
    tangent=np.gradient(p,axis=0)
    path=[]; widths=[]
    for i,(a,b) in enumerate(zip(p,p[1:])):
        n=max(3,ceil(np.linalg.norm(b[:3]-a[:3])*.8))
        for j in range(n):
            t=j/n
            q=a+(b-a)*(3-2*t)*t*t+t*(1-t)**2*tangent[i]+t*t*(t-1)*tangent[i+1]
            xyz=tuple(int(round(v)) for v in q[:3])
            if not path or xyz!=path[-1]:
                path.append(xyz);widths.append(max(.1,q[3]))
    if path[-1]!=pts[-1]:path.append(pts[-1]);widths.append(radii[-1])
    tendril(m,path,widths,c)


def forelegs(m):
    # A powerful extended arm leaves a wedge of sky between wrist and cheek.
    # Its palm lies behind the jewel and three segmented fingers curl over the rim.
    ellipsoid(m,(202,151,96),(16,18,17),JADE)
    arc(m,[(197,151,104),(218,142,92),(241,148,77),(247,135,56),(239,124,40)],
        [12,10,8,6,6],JADE)
    arc(m,[(201,147,113),(220,137,98),(243,142,82),(251,131,56),(243,123,42)],
        [7,6.5,4,3,4],CREAM)
    for j in range(3):
        arc(m,[(198,150+j*3,112),(211,144+j*3,103),(222,139+j*4,97),(241,144+j*2,80)],
            [4.4,4,3,1.2],(AZ,JADE,AZ)[j])
        arc(m,[(237,148,77),(246+j*3,154,80),(247+j*4,158+j*5,76)],
            [4,2.3,.6],(BRONZE,OCHRE,CREAM)[j])
    ellipsoid(m,(235,124,35),(13,7,9),AZ)
    # A second, foreshortened limb reaches over the eaves, showing the other set of claws.
    arc(m,[(183,142,111),(181,140,128),(182,123,152),(164,129,155),(145,141,123)],
        [12,10,8,6,6],JADE)
    arc(m,[(191,139,120),(189,137,133),(186,120,154),(165,126,160),(147,139,128)],
        [5.5,4,4,3.5,3],CREAM)
    for j in range(3):
        arc(m,[(182,125,155),(191,121+j*3,163),(201+j*3,126+j*5,167)],
            [3.4,2.6,.55],(RED,BRONZE,SUN)[j])
    ellipsoid(m,(146,140,124),(10,6,8),JADE)
    for i in (-1,0,1):
        x=146+8*i
        arc(m,[(146+5*i,141,126),(x,140,129),(x-3,134,131)],
            [3.7,3.2,2.1],OCHRE)
        arc(m,[(x-3,134,131),(x-5,129,128),(x-5,128,124)],
            [2.6,1.8,.45],WHITE)
    # Rear foot on the western parapet, with a protruding wrist rather than a second coil.
    arc(m,[(44,103,163),(35,91,177),(49,71,167),(47,55,147),(76,50,135),(91,53,128)],
        [11,10,8,7,5,5],JADE)
    arc(m,[(42,102,171),(34,90,184),(48,68,173),(47,54,152),(75,48,140),(91,51,133)],
        [4,4.5,4,3,2.3,1.5],AZ)
    arc(m,[(45,95,176),(45,85,178),(54,71,169),(51,57,150),(77,50,139)],
        [4,4,3.5,2,1],CREAM)
    for i in range(3):
        arc(m,[(48,58,148),(39,62-i*4,154),(32-3*i,65-i*5,162),(28-3*i,72-i*6,167)],
            [4.2,3.4,2.4,.5],(RUBY,BRONZE,SUN)[i])
    ellipsoid(m,(88,52,132),(10,6,7),JADE)
    for x in (85,91,97):
        arc(m,[(88,52,132),(x,52,136),(x+1,47,138)],[3,2.2,1.7],OCHRE)
        arc(m,[(x+1,47,138),(x+2,43,136),(x+4,44,133)],[2,1.4,.5],CREAM)


def dragon_head(m):
    # The jaw points southwest, back across the breast. The near cheek faces
    # southeast, so the silhouette is distinct both from the gate and from above.
    ax,ay,az=141,181,137
    u,v=.72,sqrt(1-.72**2)

    def at(a,y,f):
        return round(ax+v*a-u*f),round(ay+y),round(az+u*a+v*f)

    def stroke(coords,widths,color):
        arc(m,[at(*p) for p in coords],widths,color)

    def oval(a,y,f,w,h,l,c):
        x0,y0,z0=at(a,y,f)
        size=ceil(hypot(w,l))+1
        Y,Z,X=np.ogrid[-h:h+1,-size:size+1,-size:size+1]
        mask=((v*X+u*Z)/w)**2+(Y/h)**2+((-u*X+v*Z)/l)**2<1.005
        m.view(x0-size,y0-h,z0-size,x0+size,y0+h,z0+size)[mask]=c

    # Sculpted brow, zygomatic arches, sharp nose bridge and flared nostrils.
    oval(0,0,0,23,19,24,JADE)
    oval(0,5,12,19,14,19,AZ)
    oval(0,1,24,14,10,19,JADE)
    oval(0,-1,39,13,8,14,AZ)
    oval(0,2,47,15,8,9,JADE)
    stroke([(0,16,8),(0,13,17),(0,9,28),(0,8,38),(0,10,47)],
           [4,3,2,2,2],PATINA)
    for s in (-1,1):
        oval(9*s,5,49,6,5,7,PATINA)
        oval(10*s,7,51,4,3,4,BLACK)
        stroke([(13*s,5,46),(13*s,9,49),(10*s,10,52),(7*s,9,53)],
               [2.2,1.9,1.5,.8],SUN)
        stroke([(12*s,10,17),(8*s,9,25),(5*s,7,35),(7*s,10,44)],
               [3.4,2.8,1.9,1.1],SKY)
    # A deep open wedge between jaw bones. Only the back of the mouth is solid.
    oval(0,-9,14,17,11,13,BLOOD)
    oval(0,-5,29,12,4,23,BLOOD)
    oval(0,-15,18,14,6,13,RED)
    stroke([(0,-15,11),(0,-20,24),(0,-24,37),(0,-21,46)],[11,8,7,5],CREAM)
    stroke([(0,-13,14),(0,-20,28),(0,-21,38),(0,-19,43)],[8,5,4,1],RUBY)
    for s in (-1,1):
        oval(14*s,-3,7,11,13,14,JADE)
        stroke([(19*s,-10,10),(14*s,-18,21),(10*s,-23,37),(6*s,-20,46)],
               [6,4.5,3.6,2.2],OCHRE)
        stroke([(20*s,-8,8),(15*s,-17,23),(11*s,-21,35),(10*s,-17,45)],
               [4,3,2.5,1.5],CREAM)
        stroke([(18*s,-6,9),(15*s,-4,24),(12*s,-5,39),(14*s,-2,50)],
               [4,3,2,1.8],OCHRE)
        for f,k in [(23,5),(30,4),(36,4),(45,10)]:
            stroke([(12*s,-5,f),(12*s,-5-k*.65,f),(11*s,-5-k,f-2)],
                   [2.4 if f==45 else 1.6,1.4,.35],WHITE)
        for f in (29,40):
            stroke([(10*s,-19,f),(10*s,-16,f),(9*s,-14,f+1)],[2,1.2,.4],WHITE)
        # Bright gold iris, black slit, sharply angled white eyebrow.
        oval(18*s,6,15,7,7,10,SEA)
        oval(21*s,6,17,6,6,10,BLACK)
        oval(24*s,6,17,5,5,8,SUN)
        oval(26*s,6,17,4,4,6,LAMP)
        oval(29*s,6,18,2,4,2,BLACK)
        oval(31*s,8,17,1,1,1,WHITE)
        stroke([(18*s,5,26),(23*s,10,21),(24*s,12,14),(22*s,16,7),(25*s,20,-2)],
               [1,2.6,3,3,1],CREAM)
        stroke([(17*s,6,26),(21*s,12,21),(22*s,15,12),(19*s,22,3),(22*s,24,-4)],
               [1.5,3,3.1,1.8,.5],OCHRE)
        stroke([(22*s,3,23),(25*s,1,16),(24*s,0,10),(27*s,5,2)],[1.6,2.1,2,.55],AZ)

        # A swept fan of individual locks under the cheek and behind the horns.
        for j in range(6):
            y=-16+5*j
            curve=[(17*s,y+4,8),(24*s,y,-2),(29*s,y-2+j,-12-j),
                   ((32+j)*s,y-6+j*2,-22-2*j),((31+j)*s,y-5+3*j,-29-3*j-9*(j%2))]
            stroke(curve,[5.4,5.4,4.3,2.7,.65],RED if j%2 else BLOOD)
            stroke([(x+2*s,yy+1,f) for x,yy,f in curve],[4,4,3.4,2.2,.45],BRONZE)
            stroke([(x+4*s,yy+2,f) for x,yy,f in curve],[2.9,2.9,1.9,1,.4],OCHRE if j%2 else SUN)

        # Distinct antler forks. Spread the tines in a third dimension as well as vertically.
        root=(12*s,14,-3)
        stroke([root,(16*s,24,-11),(14*s,27,-24),(17*s,32,-40),(14*s,41,-51)],
               [5,4,3.1,1.8,.55],CREAM)
        stroke([(16*s,23,-10),(20*s,29,-9),(21*s,37,-15),(20*s,40,-21)],
               [3.7,2.4,1.4,.4],WHITE)
        stroke([(15*s,27,-24),(22*s,30,-26),(29*s,32,-33),(31*s,36,-39)],
               [3.1,2.1,1.6,.4],OCHRE)
        stroke([(16*s,32,-39),(10*s,35,-40),(7*s,40,-44)],[2.4,1.4,.4],WHITE)
        stroke([(15*s,17,-4),(18*s,21,-7),(18*s,25,-11)],[1.6,1.4,1],SUN)
        # Flaring ears.
        stroke([(15*s,11,-5),(24*s,15,-14),(33*s,19,-21),(34*s,21,-27)],
               [5,4.2,2.6,.5],JADE)
        stroke([(19*s,14,-9),(25*s,18,-14),(32*s,21,-20)],[2.5,2,.5],AZ)
    # Whiskers are spatial loops at opposite heights, with no contact across the mouth.
    stroke([(13,1,47),(22,-2,55),(24,0,67),(20,10,80),(12,19,87),
            (5,24,85),(3,25,79),(3,21,74),(6,18,76)],
           [2.3,2.1,1.8,1.7,1.5,1.3,1,.8,.4],SUN)
    stroke([(-14,1,46),(-22,0,55),(-29,-4,69),(-23,-12,82),(-12,-16,85),(-9,-11,80)],
           [2.4,2,1.7,1.4,1,.5],CREAM)
    stroke([(13,-2,45),(27,-9,42),(32,-14,31),(37,-10,22),(36,-6,26)],
           [2,1.6,1.4,1.1,.4],OCHRE)
    for k in (-1,0,1):
        stroke([(k*6,-25,40),(k*7,-31,36),(k*8,-36,27),(k*9,-35+k*3,20)],
               [3.2,2.7,1.7,.4],CREAM if k else SUN)
    # Flame-shaped crown behind the brow.
    for k in (-1,0,1):
        stroke([(6*k,16,10),(7*k,20,-2),(7*k,22,-13),(5*k,26,-19)],
               [4.1,3.8,2,.5],BRONZE if k else SUN)


def porcelain(m):
    # The jagged tear behind the stone follows its own depth plane. The interruption
    # at z=17 is a real gap, including directly behind the point of the sphere.
    ys=[58,78,99,111,130,145,159,174]
    for y in range(58,175):
        mid=np.interp(y,ys,[189,208,226,233,225,233,218,227])
        opening=np.interp(y,ys,[4,9,17,19,11,8,6,4])
        left=np.interp(y,ys,[189,166,176,152,162,181,197,220])
        right=np.interp(y,ys,[200,231,259,259,260,253,239,228])
        for x in range(150,261):
            v=(y-58+3*sin(.13*x))/14
            u=(x-150+3*cos(.13*y))/15
            i,j=int(u//1),int(v//1)
            a,b=u%1,v%1
            diag=a+b if (i+j)%2==0 else a+1-b
            shard=17*i+43*j+29*(diag>1)
            edge=min(a,1-a,b,1-b,abs(diag-1))
            lip=abs(mid-x)-opening
            if lip<0 or x<left+(shard%11)-5 or x>right-(shard%9)+3:continue
            if edge<.045 or shard%17==0:continue
            z=7+2*(shard%4)
            c=(ICE,GLASS,WHITE,GLASS,BONE,GLASS,SKY)[shard%7]
            if edge<.12:c=BLUE if shard%3 else DEEP
            if lip<1.7:c=GLOW if y%7==0 else GLASS
            m.box(x,y,z-1,x,y,z+2,c)
    m.reserve("神石与天瓷之间天光",(0,-8,17),(260,223,17))
    # The five coloured lobes meet in a luminous centre, with oblique seams and a glint.
    for y in range(-16,17):
        for z in range(-16,17):
            for x in range(-16,17):
                rr=x*x+y*y+z*z
                if rr>256 or rr<168:continue
                a,b=.86*x-.51*z,y-.2*(x+z)
                phase=(atan2(b,a)+pi+sqrt(a*a+b*b)*.057)*5/(2*pi)
                c=(RUBY,SUN,JADE,SKY,WHITE)[int(phase)%5]
                if a*a+b*b<14 or phase%1<.085:c=GLOW
                if (a+5)**2+(b-8)**2<7:c=Q
                m.pt(233+x,107+y,34+z,c)
    # Four curved phalanges, three facing the viewer and an opposing hooked thumb.
    for knuckle,bend,pad,nail,hook in (
            ((225,124,39),(217,119,42),(216,111,42),(219,105,44),(222,104,43)),
            ((235,125,40),(232,122,46),(231,117,49),(229,110,50),(229,108,48)),
            ((244,123,38),(250,117,39),(251,110,40),(248,104,41),(245,103,41)),
            ((229,121,31),(225,117,24),(223,108,21),(225,102,19),(228,100,20))):
        arc(m,[(235,124,36),knuckle,bend,pad],[5,4.4,3.8,2.6],OCHRE)
        arc(m,[pad,nail,hook],[3.2,1.8,.55],WHITE)
        arc(m,[knuckle,(bend[0]+1,bend[1]+1,bend[2]+3)],[2.2,1.4],SUN)


def eastern_terrace(m):
    # Low scalloped terraces, following the tail from the entrance to the stone.
    # The inlaid walk widens into four landings.
    z,x=np.ogrid[:m.d,:m.w]
    dist=np.full((m.d,m.w),np.inf)
    route=[(171,201,6),(191,189,12),(194,164,7),(185,143,11),
           (194,121,9),(218,108,13),(236,90,7),(246,63,12)]
    for a,b in zip(route,route[1:]):
        u,v,r=a
        dx,dz=b[0]-u,b[1]-v
        t=np.clip(((x-u)*dx+(z-v)*dz)/(dx*dx+dz*dz),0,1)
        w=r+(b[2]-r)*t
        dist=np.minimum(dist,np.hypot(x-u-dx*t,z-v-dz*t)-w)
    # Small outcrops beneath the lookout balconies.
    for u,v,r in [(180,185,13),(186,177,11),(204,182,9),(201,134,11),(217,99,14),
                  (209,111,15),(229,105,10),(242,77,13),(234,64,10)]:
        dist=np.minimum(dist,np.hypot(x-u,z-v)-r)
    rim=dist+.65*np.cos(z*.33+x*.28)+.43*np.cos(x*.64)
    for y,span,c in ((-8,-3,BASE),(-7,-3,DB),(-6,-3,DB),(-5,-2,ROCK),(-4,-1,STONE),
                     (-3,0,SLATE),(-2,1,STONE),(-1,1,DB),(0,0,STONE)):
        surface=m.a[y-m.ymin]
        mask=(rim<=span)&(x>=171)
        if y<-1:mask&=rim>=-6
        surface[mask]=c
        if not y:
            surface[mask&(rim>-.95)]=SLATE
            surface[mask&(rim>-2)&(rim<=-.95)]=CREAM
    for u,v,r in [(188,187,9),(190,139,7),(216,106,11),(244,65,9)]:
        rho=np.hypot(x-u,z-v)
        floor=m.a[-m.ymin]
        floor[rho<r]=BONE
        floor[(abs(rho-r)<.55)|(abs(rho-r*.69)<.55)]=PATINA
        floor[(abs(x-u)+abs(z-v)<3)]=OCHRE
    for x,z in [(178,172),(198,157),(206,184),(198,198),(208,140),(234,108),
                (250,77),(252,59),(230,66)]:
        if not m.a[-m.ymin,z,x]:continue
        m.box(x-1,0,z-1,x+1,1,z+1,SLATE)
        m.box(x,2,z,x,3,z,RED)
        m.pt(x,4,z,OCHRE)
        m.pt(x,5,z,TILE)


def cloud_banks(m):
    # Clouds curl in the vertical plane, then flow back towards the terraces.
    # Several offsets of the same stroke shade their underside in cool porcelain.
    def cloud(origin,s,scale,turn=False):
        def trace(points,widths,dy,dz,extra,c):
            p=[(origin[0]+round((z+dz if turn else s*x)*scale),origin[1]+round((y+dy)*scale),
                origin[2]+round((s*x if turn else z+dz)*scale)) for x,y,z in points]
            arc(m,p,[max(.45,(r+extra)*scale) for r in widths],c)
        body=[(-20,-1,-6),(1,0,0),(17,0,-1),(31,3,-3),(38,12,-4),
              (34,19,-2),(26,18,3),(26,12,5),(30,12,6)]
        crest=[(-9,3,0),(0,10,0),(8,8,1),(12,4,4),(21,3,6),(23,6,6)]
        streamer=[(19,-2,0),(36,-3,-3),(49,-1,-8),(55,4,-14),(61,6,-21)]
        for pts,w in ((body,[1,5,6,5,4,3.6,2.5,2,.7]),
                      (crest,[1,6,5,3,2,.6]),(streamer,[4,4,3,1.5,.4])):
            trace(pts,w,-2,-1,.5,BLUE)
            trace(pts,w,0,0,0,ICE)
            trace(pts,w,1,2,-1,WHITE)
    cloud((75,14,134),-1,1.1)
    cloud((86,25,89),-1,.74)
    cloud((167,9,137),1,.65)
    cloud((181,17,75),1,.9)
    cloud((188,13,83),1,.76,True)
    cloud((92,10,161),-1,.82)
    arc(m,[(84,9,161),(95,8,159),(96,11,151),(85,13,143),(75,14,134)],
        [4,3.4,2,3.2,4.5],ICE)
    arc(m,[(84,11,162),(95,9,160),(97,11,152),(86,15,142),(76,16,135)],
        [2.4,2,1.5,2,3],WHITE)
    # Distant vapour along the far turn of the body.
    cloud((101,47,60),-1,.64)


def sky():
    m=Model("W03","补天阙",261,225,-8,223,(130,1,224))
    b=m.box
    # A stone-paved southern route and a curving east overlook, with open views of the coil.
    m.flags(115,137,145,186)
    m.flags(98,184,162,224)
    m.ring(98,-8,184,162,3,217,DB,2)
    m.flags(98,184,162,217,4,CREAM)
    for i in range(4):
        b(123,0,222-2*i,137,i+1,223-2*i,WHITE)
        for x in (121,139):b(x,0,222-2*i,x,i+2,223-2*i,SLATE)
    for x in (98,162):b(x,5,184,x,5,217,SLATE)
    b(162,5,195,162,5,207,AIR)
    for x,X in ((98,122),(138,162)):
        for z in (184,217):b(x,5,z,X,5,z,SLATE)
    for i in range(4):b(123,0,182-2*i,137,4-i,183-2*i,CREAM)
    for r in (8,13,16):
        for x in range(-r,r+1):
            for z in range(-r,r+1):
                if abs(hypot(x,z)-r)<.56:m.pt(130+x,4,201+z,RED if r==13 else PATINA)
    for i in range(4):b(163+2*i,0,195,164+2*i,4-i,207,STONE)
    eastern_terrace(m)
    pagoda(m)
    # Sculpt separately so eroding the dragon cannot hollow the pagoda or altar.
    masonry=m.a
    m.a=np.zeros_like(masonry)
    cloud_banks(m)
    dragon(m)
    porcelain(m)
    inside=m.a!=0
    for _ in range(2):
        core=np.zeros_like(inside)
        core[1:-1,1:-1,1:-1]=(inside[1:-1,1:-1,1:-1]&inside[2:,1:-1,1:-1]&inside[:-2,1:-1,1:-1]
            &inside[1:-1,2:,1:-1]&inside[1:-1,:-2,1:-1]&inside[1:-1,1:-1,2:]&inside[1:-1,1:-1,:-2])
        inside=core
    m.a[inside]=AIR
    np.copyto(m.a,masonry,where=m.a==AIR)
    m.meta["notes"]=["由南坛向北上阙，东阶可至云台仰观尾部与神石。","应龙回首西南，身躯变径抽芯。前爪扣住五色神石，球心(233,107,34)，半径16。北面瓷片带留折线负形，z17整层留空。","荣誉建筑无生产内室或职业小屋，眼、石、裂口均为静态发光块。"]
    return m


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('codes',nargs='*')
    parser.add_argument('--out',type=Path,default=OUT)
    args=parser.parse_args()
    if args.out.resolve() != OUT.resolve():
        parser.error("Only the WondersV3/East directory may be written")
    builders={'W01':academy,'W02':court,'W03':sky}
    for code in args.codes or builders:
        model=builders[code.upper()]()
        model.finish(args.out)
        del model
        gc.collect()


if __name__=="__main__":
    main()
