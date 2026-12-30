"""Cumulative Whitekeep construction plans. Python 3.12 + NumPy, no world IO.

Run python -B -X utf8 mcc/wonders/stages/west.py
The compact palette and all existing V4 blocks are retained. The V4 generator
is used for isolated component masks only; its save/main functions never run.
"""
from pathlib import Path
import argparse
import importlib.util
import json
from collections import deque

import numpy as np

FILE = Path(__file__).resolve()
ROOT = Path.cwd()
old = importlib.util.spec_from_file_location('west_geometry', FILE.parents[1] / 'west.py')
geo = importlib.util.module_from_spec(old)
old.loader.exec_module(geo)
NAMES = {
    'W04': ['施粥救济院', '双掌托起的疗愈庭', '掌上修道院'],
    'W05': ['小礼拜堂', '双塔唱诗院', '玫瑰窗与封圣大殿'],
    'W06': ['朝圣阶坛', '披袍神像', '圣狼守灵', '六翼捧心', '破冠光轮'],
}
G = 6  # y=0 is the entrance floor block. Foot position is y=1, NOT the survey anchor.
DOORS = {'W04': (78,94,101), 'W05': (86,114,152), 'W06': (116,164,206)}


def check(condition, reason):
    if not condition:
        raise ValueError(reason)


class Site:
    def __init__(self, src, code):
        self.code = code
        self.meta = json.loads((src / (code+'.json')).read_text(encoding='utf8'))
        with np.load(src / (code+'.npz'), allow_pickle=False) as data:
            self.palette, self.ymin = data['palette'], data['ymin']
            self.b = data['blocks']
        self.names = NAMES[code]
        self.H, self.D, self.X = self.b.shape
        check(self.meta['code']==code and self.meta['size']==[self.X,self.D,self.H]
              and self.meta['entrance']==[self.X//2,1,self.D-1] and self.ymin==-G
              and self.b.dtype==np.uint8 and self.palette[0]=='minecraft:air'
              and np.count_nonzero(self.b)==self.meta['blockCount'], 'unexpected V4 input')
        self.ids = {k.removeprefix('minecraft:'):i for i,k in enumerate(self.palette)}
        self.stage = np.zeros_like(self.b)
        self.extra = []
        self.fix = []
        self.footing()

    def box(self,x,X,y,Y,z,Z,material,phase=1):
        """Add only in empty cells. Never erase a previous phase or source detail."""
        check(0<=x<=X<self.X and -G<=y<=Y<self.H-G and 0<=z<=Z<self.D,'outside source')
        key = np.s_[y+G:Y+G+1,z:Z+1,x:X+1]
        free = self.b[key]==0
        self.b[key][free] = self.ids[material]
        self.stage[key][free] = phase

    def footing(self):
        """Close exposed edges with a continuous exact-footprint skirt, not a solid fill.
        The underside stays hollow between cross walls, pillars and the existing masonry.
        Never extend projected upper silhouettes (e.g. fingers) to the terrain.
        """
        floor = self.b[G]!=0
        pad = np.pad(floor,1)
        edge = floor & ~(pad[1:-1,:-2] & pad[1:-1,2:] & pad[:-2,1:-1] & pad[2:,1:-1])
        self.edge = edge
        z,x = np.ogrid[:self.D,:self.X]
        start,end,north = DOORS[self.code]
        mid = self.X//2
        spine = (z>north)&(x>=start)&(x<=end)
        ribs = spine & ((z>=self.D-3)|((self.D-1-z)%8==0)|(np.abs(x-mid)<=1)
                       |(x<=start+1)|(x>=end-1))
        # Piers below joints of the broad terraces; the y=-1 course underpins mosaics.
        piers = ((x-mid)%10<2)&((self.D-1-z)%10<2)
        load = edge | ((ribs | piers) & floor)
        for j in range(G):
            missing = (self.b[j]==0) & (floor if j==G-1 else load)
            self.b[j][missing] = self.ids['stone_bricks' if j in (0,1,2,5) else 'polished_andesite']
        if self.code=='W04':
            for sign in (-1,1):
                for u,v,r in ((37,52,2),(37,66,2),(37,86,2),(44,90,3),(51,97,3),
                              (54,104,3),(71,93,3),(40,76,2)):
                    px=86+sign*(86-u)
                    self.box(px-r,px+r,-6,-1,v-r,v+r,'stone_bricks')
            for px in (61,86,111):
                for v in range(82,123,8):
                    self.box(px-3,px+3,-6,-1,v,v,'stone_bricks')
        if self.code=='W05':
            for px in (42,158):
                for v in range(36,127,18):
                    self.box(px-2,px+2,-6,-1,v-2,v+2,'stone_bricks')
                    # The original outrigger was held only by the upper flying
                    # arch. Bind it back to the foundation grid from day one.
                    left,right=(46,52) if px==42 else (148,154)
                    self.box(left,right,-6,-1,v-1,v+1,'stone_bricks')
                    self.box(left,right,0,0,v-1,v+1,'polished_diorite')
                    for k in (-3,3):
                        self.box(px+k,px+k,-6,0,v-2,v+2,'polished_andesite')
                        self.box(px-2,px+2,-6,0,v+k,v+k,'polished_andesite')
        self.stage[:G+1] = self.b[:G+1]!=0

    def mark(self, bounds, phase):
        x,X,y,Y,z,Z = bounds
        sl = np.s_[y+G:Y+G+1,z:Z+1,x:X+1]
        self.stage[sl][self.b[sl]!=0] = phase

    def mask(self, painter, phase, exact=False):
        # Replay just the named sculpture part into a scratch mask. V4 has removed
        # internal cells and compacted its material IDs. Intersect with actual V4.
        scratch = geo.Model(self.code)
        painter(scratch)
        remap = np.array([self.ids.get(name,255) for name in geo.MATERIALS],np.uint8)
        for j,layer in enumerate(scratch.b):
            if not layer.any():
                continue
            keep = layer!=0
            if exact:
                keep &= remap[layer]==self.b[j]
            else:
                keep &= self.b[j]!=0
            self.stage[j][keep] = phase

    def pavilion(self,x,z,floor,r,h,spire):
        """Four pointed arches, faceted blue canopy, gilded lantern and corner pinnacles.
        Small open counters in W04; W05 keeps the first chapel as an altar canopy.
        """
        B = self.box
        a,b = floor+1,floor+h
        radius = r-1
        def point(u,v,y,Y,mat):
            B(x+u,x+u,y,Y,z+v,z+v,mat)
        for dx in (-r,r):
            for dz in (-r,r):
                u,v=x+dx,z+dz
                B(u-1,u+1,a,a+1,v-1,v+1,'chiseled_stone_bricks')
                B(u,u,a+2,b-1,v,v,'quartz_pillar')
                for sign in (-1,1):
                    point(dx+sign,dz,a+2,b-1,'calcite')
                    point(dx,dz+sign,a+2,b-1,'calcite')
                B(u-1,u+1,b,b,v-1,v+1,'polished_diorite')
                point(dx,dz,b+1,b+2,'yellow_terracotta')
                point(dx,dz,b+3,b+3,'ochre_froglight')
        for side in (-r,r):
            for t in range(-r,r+1):
                bottom = b + round((1-(abs(t)/r)**1.7)*radius*.64)
                for u,v in ((t,side),(side,t)):
                    point(u,v,bottom,bottom,'yellow_terracotta')
                    point(u,v,bottom+1,b+radius,'calcite')
                    if abs(t)==r//2:
                        point(u,v,bottom-1,bottom-1,'ochre_froglight')
        y=b+radius+1
        for layer in range(r+2):
            q=r+1-layer
            for du in range(-q,q+1):
                for dv in range(-q,q+1):
                    if q>1 and max(abs(du),abs(dv))<q-1:
                        continue
                    mat='yellow_terracotta' if abs(du)==abs(dv) else (
                        'deepslate_tiles' if layer==0 or du*dv==0 else 'blue_concrete')
                    point(du,dv,y+layer,y+layer,mat)
        tip=y+r+2
        point(0,0,tip,tip+spire-1,'yellow_terracotta')
        point(0,0,tip+spire,tip+spire,'ochre_froglight')
        point(0,0,y-1,y+r,'yellow_terracotta')
        point(0,0,y-2,y-2,'ochre_froglight')

    def hands(self):
        self.stage[(self.b!=0)&(self.stage==0)] = 2
        # First the whole crypt, front windows, landings, three approaches, garden
        # and intake desks. Preserve the future palms rather than cropping them at y=20.
        # Wrist pigments overwrite parts of the crypt in V4. Keep the common
        # masonry, including its finished pigment, right from the first phase.
        self.mask(geo.abbey_base,1)
        self.mark((0,172,1,6,0,144),1)
        self.mark((40,132,1,20,97,124),1)
        self.mark((58,114,1,20,80,97),1)
        self.mark((62,110,18,20,42,81),1)
        for x in (63,109):
            for z in (43,55,67,79):
                self.box(x-1,x+1,1,18,z-1,z+1,'polished_diorite')
                self.mark((x-1,x+1,1,18,z-1,z+1),1)
            for z in range(44,79):
                spring=13+min((z-43)%12,12-(z-43)%12)
                self.box(x-1,x+1,min(spring,18),18,z,z,'calcite')
                self.mark((x-1,x+1,min(spring,18),18,z,z),1)
        # The side aisle and nave sit within the palms; leave both thumbs outside.
        self.mark((62,110,21,94,42,82),3)
        self.mark((62,110,21,34,83,83),3)
        # Counter lights already present in the future church serve the first court.
        for px in (81,91):
            self.mark((px,px,21,24,76,78),1)
        for px in (45,127):
            self.pavilion(px,128,0,5,6,3)
            for ax in (-5,5):
                self.box(px+ax,px+ax,1,1,126,130,'dark_oak_planks')
            self.box(px-3,px+3,1,1,126,126,'dark_oak_planks')
            for ax in (-3,3):
                self.box(px+ax,px+ax,2,2,126,126,'ochre_froglight')
            self.extra.append((px,1,129))
        self.extra.extend([(40,1,80),(132,1,80),(61,21,81),(111,21,81),
                           (2,1,11),(4,1,11),(168,1,11),(170,1,11),(4,1,41)])
        self.fix.append('首期完成施粥亭、救济柜台、三道梯和隐修院基座，双腕另设脚墩，指尖不落柱。')

    def cathedral(self):
        self.stage[(self.b!=0)&(self.stage==0)] = 3
        self.mask(lambda m: (geo.belfry(m,63),geo.belfry(m,136)),2)
        for x in (63,137):
            self.mark((x-2,x+2,1,27,39,138),2)
        for x in (83,117):
            self.mark((x-2,x+2,1,29,33,137),2)
        self.mark((76,124,1,42,148,155),2)
        self.mark((86,114,1,2,76,136),1)
        self.mark((83,117,1,19,43,67),1)
        for x,z in ((72,125),(128,76),(112,140)):
            self.mark((x-2,x+2,1,2,z-3,z-3),1)
        # A permanent freestanding ciborium over the stepped high altar. Occupies
        # the centre of the nave, below the crossing, away from the library walk.
        self.pavilion(100,55,4,9,11,6)
        # Six pointed lights and an open pair of doors turn the first sanctuary
        # into a chapel. Keep both axes and the altar unobstructed after enclosure.
        for side in (-9,9):
            for d in range(-7,8):
                dist=abs((d+3)%6-3)
                peak=16-dist*2
                x,z=100+side,55+d
                for y in range(5,21):
                    if y<7 or dist==3 or y>peak:
                        mat='polished_diorite' if dist==3 or y in (6,18) else 'calcite'
                    elif y==peak or y==8:
                        mat='yellow_terracotta'
                    else:
                        mat='light_blue_stained_glass' if dist<2 else 'blue_stained_glass'
                    self.box(x,x,y,y,z,z,mat)
                    if abs(d)>5 or y>=17-abs(d):
                        mat='yellow_terracotta' if y==17-abs(d) else 'calcite'
                        if abs(d)==6 and 7<=y<=13:
                            mat='blue_stained_glass'
                        self.box(100+d,100+d,y,y,55+side,55+side,mat)
            for dx in (-8,8):
                self.box(100+dx,100+dx,20,25,55+side,55+side,'polished_diorite')
                self.box(100+dx,100+dx,26,27,55+side,55+side,'yellow_terracotta')
                self.box(100+dx,100+dx,28,28,55+side,55+side,'ochre_froglight')
        self.extra.extend([(61,1,45),(100,1,127),(4,1,14),(2,1,14)])
        self.fix.append('首期祭坛小礼拜堂永久保留在大殿中央，次期双塔、唱诗廊与南门就位。十二座飞扶壁脚墩接到基底。')

    def relic(self):
        self.stage[(self.b!=0)&(self.stage==0)] = 2
        self.mask(geo.nimbus,5,True)
        # Only the diadem, not the hood itself. Include the uneven golden spines.
        z,x = np.ogrid[:self.D,:self.X]
        ring = ((x-142)**2 + (z-89)**2 >= 22**2) & ((x-142)**2+(z-89)**2<=44**2)
        gold = [self.ids[n] for n in ('yellow_terracotta','yellow_concrete','ochre_froglight')]
        for j in range(188+G,self.H):
            self.stage[j][ring & np.isin(self.b[j],gold)] = 5
        # Pin and amber reliquary, defined by the V4 profile. Leave the wound,
        # sleeves, ragged gold seams and black lining on the statue in phase II.
        for y in range(90,122):
            r = round(np.interp(y,[90,105,112,121],[1,12,9,1]))
            for dx in range(-r,r+1):
                reach = round((r-abs(dx))*.65)
                self.mark((140+dx,140+dx,y,y,119-reach,120+reach),4)
        self.mark((138,142,102,106,28,116),4)
        self.mask(geo.wings,4)
        # V4 hollowed the fused wolf and wings in a single pass. The back and
        # shoulders consequently had open sockets before the feathers arrived.
        # Reconstruct just the one-cell skin of the *unwinged* animal from the
        # exact loft profile, excluding its interior and all existing V4 cells.
        wolf=geo.Model(self.code)
        geo.wolf(wolf)
        area=np.s_[G+1:G+97,120:216,100:240]
        form=wolf.b[area]
        inner=form!=0
        for dim in range(3):
            view=np.swapaxes(inner,dim,0)
            view[1:-1] &= view[:-2] & view[2:]
            view[0]=view[-1]=False
        cover=(form!=0)&~inner&(self.b[area]==0)
        colors=np.array([self.ids.get(name,255) for name in geo.MATERIALS],np.uint8)
        check((colors[form[cover]]<len(self.palette)).all(),'unmapped fur color')
        self.b[area][cover]=colors[form[cover]]
        self.stage[area][(form!=0)&(self.b[area]!=0)]=3
        self.fix.append(f'圣狼背部按原狼形补齐 {int(cover.sum())} 格外皮，第三期可独立见完整狼形。')
        del wolf, form, inner, view
        # The forecourt and side devotional lamps open before the statue.
        self.mark((0,280,1,7,212,248),1)
        for offset,v in ((52,233),(116,211),(122,162),(114,130)):
            for px in (140-offset,140+offset):
                self.mark((px-2,px+2,1,6,v-2,v+2),1)
        self.extra.append((41,1,98))
        self.fix.append('阶坛自带连续裙墙和南入口墩。兜帽在第二期，圣狼、翼羽与胸灯分期，光轮和碎冠沿原背撑接回神躯。')

    def walk(self, active):
        # Verify a three-lane path with 3 air blocks and at most one block of rise.
        goals = list(map(tuple,self.meta['waypoints'])) + [tuple(h['service']) for h in self.meta['huts']] + self.extra
        capped = active[:G+max(y for x,y,z in goals)+6]
        foot = capped[:-3] & ~capped[1:-2] & ~capped[2:-1] & ~capped[3:]
        x,y,z = self.meta['entrance']
        check(foot[G+y-1,z,x], 'entrance headroom')
        seen = {(x,G+y-1,z)}
        queue = deque(seen)
        while queue:
            x,y,z = queue.popleft()
            for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
                i,k = x+dx,z+dz
                if not abs(dz)<=i<self.X-abs(dz) or not abs(dx)<=k<self.D-abs(dx):
                    continue
                for j in (y,y+1,y-1):
                    if not 0<=j<len(foot) or not foot[j,k,i] or (i,j,k) in seen:
                        continue
                    if not (foot[j,k+dx,i+dz] and foot[j,k-dx,i-dz]):
                        continue
                    if j!=y and capped[max(y,j)+3,z if j>y else k,x if j>y else i]:
                        continue
                    seen.add((i,j,k))
                    queue.append((i,j,k))
        missing = [(x,y,z) for x,y,z in goals if (x,G+y-1,z) not in seen]
        check(not missing, (self.code,'missing routes',missing))
        return len(goals)

    def join(self, active, phase):
        """Six-connected X-run flood. A trim touching only later stonework waits
        for its real support. Never add arbitrary posts or place unsupported islands.
        """
        y,z,u = np.nonzero(np.diff(active,axis=2,prepend=False,append=False))
        y,z = y[::2],z[::2]
        lo,hi = u[::2],u[1::2]-1
        row = (y*self.D+z)*self.X
        a,b = row+lo,row+hi
        parent = list(range(len(y)))
        def root(i):
            while parent[i]!=i:
                parent[i]=parent[parent[i]]
                i=parent[i]
            return i
        for coord,delta in ((z,self.X),(y,self.X*self.D)):
            begin = np.searchsorted(b,a-delta)
            end = np.searchsorted(a,b-delta,'right')
            for i in np.flatnonzero((coord!=0)&(begin<end)).tolist():
                for k in range(begin[i],end[i]):
                    parent[root(k)]=root(i)
        key = (G*self.D+self.D-1)*self.X+self.X//2
        main = root(int(np.searchsorted(b,key)))
        orphan = [i for i in range(len(parent)) if root(i)!=main]
        moved=0
        for i in orphan:
            sl = np.s_[y[i],z[i],lo[i]:hi[i]+1]
            check(phase<len(self.names) and (self.stage[sl]==phase).all(),
                  ('permanent island',self.code,int(lo[i]),int(y[i])-G,int(z[i])))
            self.stage[sl]=phase+1
            active[sl]=False
            moved += int(hi[i]-lo[i]+1)
        return moved

    def validate(self):
        b,s = self.b,self.stage
        check(np.array_equal(b!=0,s!=0) and s.max()==len(self.names),'bad stage map')
        for reserve in self.meta['reserves']:
            x,y,z=reserve['min']
            X,Y,Z=reserve['max']
            check(not b[G+y:G+Y+1,z:Z+1,x:X+1].any(),reserve['name'])
        rows=[]
        start,end,_ = DOORS[self.code]
        for n,title in enumerate(self.names,1):
            active = (s>0)&(s<=n)
            moved = self.join(active,n)
            check(active[0].any() and active[:G+1,self.edge].all(), 'perimeter or grade')
            check(active[:G+1,-1,start:end+1].all() and not active[G+1:G+4,-1,start:end+1].any(),'door')
            targets = self.walk(active)
            check(np.count_nonzero(s==n)>0,title)
            r = dict(phase=n,title=title,added=int(np.count_nonzero(s==n)),total=int(active.sum()),
                     deferred=moved,components=1,walkable=targets,groundBlocks=int(active[0].sum()))
            print(self.code,r,flush=True)
            rows.append(r)
        check(rows[-1]['total']==np.count_nonzero(b),'bad final count')
        # Also run the original V4 endpoint + reserved spaces and sight-line checks.
        self.h,self.d,self.w = b.shape
        self.routes = list(map(tuple,self.meta['waypoints']))
        self.reserves,self.huts = self.meta['reserves'],self.meta['huts']
        geo.verify(self)
        return rows

    def save(self,src,out):
        {'W04':self.hands,'W05':self.cathedral,'W06':self.relic}[self.code]()
        self.stage[:G+1]=self.b[:G+1]!=0
        rows = self.validate()
        with np.load(src/(self.code+'.npz'),allow_pickle=False) as dat:
            for layer,old_layer in zip(self.b,dat['blocks']):
                check(not ((old_layer!=0)&(old_layer!=layer)).any(),'V4 cell overwritten')
        before = self.meta['blockCount']
        self.meta.update(blockCount=rows[-1]['total'],stages=self.names)
        self.meta['notes'].extend(self.fix)
        out.mkdir(parents=True,exist_ok=True)
        dest=out/(self.code+'.npz')
        np.savez_compressed(dest,blocks=self.b,palette=self.palette,ymin=self.ymin,stage=self.stage)
        with np.load(dest,allow_pickle=False) as dat:
            for name,expected in (('blocks',self.b),('stage',self.stage),('palette',self.palette),('ymin',self.ymin)):
                check(np.array_equal(dat[name],expected),'saved array mismatch '+name)
        dest.with_suffix('.json').write_text(json.dumps(self.meta,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
        a,c,_ = DOORS[self.code]
        return dict(original=before,added=rows[-1]['total']-before,stages=rows,
                    southThreshold=[a,c],thresholdGap=0,edgeColumns=int(self.edge.sum()),
                    reserves=len(self.meta['reserves']),notes=self.fix)


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--src',type=Path,default=ROOT/'WondersV4/West')
    args.add_argument('--out',type=Path,default=ROOT/'WondersV5/West')
    opts = args.parse_args()
    src,out = opts.src.resolve(),opts.out.resolve()
    check(src!=out and not out.is_relative_to(src) and not src.is_relative_to(out), 'use separate output')
    report={}
    for code in NAMES:
        report[code] = Site(src,code).save(src,out)
    (out/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n', encoding='utf8')


if __name__=='__main__':
    main()
