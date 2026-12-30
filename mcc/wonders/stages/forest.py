"""Cui Ting V5. Preserve the V4 voxels and allocate each block once, from its supports."""
from __future__ import annotations

import argparse
from array import array
from collections import deque
import importlib.util
import json
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve()
BASE = Path.cwd()
STAGES = {
    'W13': ['萤溪苗圃', '双梯蜂场', '萤火花冠'],
    'W14': ['检疫牧场', '三湾兽苑', '九肋缔约圣庭'],
    'W15': ['圣根丘', '神鹿树庭', '通天螺旋径', '三层森林冠盖', '托月世界树'],
}

# Reuse the authored curves to paint construction masks. No V4 generator is run.
spec = importlib.util.spec_from_file_location('forest_shapes', HERE.parents[1] / 'forest.py')
shapes = importlib.util.module_from_spec(spec)
spec.loader.exec_module(shapes)


class Plan:
    def __init__(self, src, code):
        self.code = code
        self.meta = json.loads((src / (code + '.json')).read_text(encoding='utf-8'))
        m = self.meta
        with np.load(src / (code + '.npz'), allow_pickle=False) as f:
            self.g, self.pal, self.low = f['blocks'], f['palette'], int(f['ymin'])
        self.h, self.d, self.w = self.g.shape
        self.count = int(np.count_nonzero(self.g))
        assert (self.w, self.d, self.h) == tuple(m['sizeXZY']) and m['ymin'] == self.low
        assert self.count == m['count'] and m['code'] == code and self.pal[0] == 'minecraft:air'
        # Reuse the mask buffer as the output array. Avoid a world-sized 64-bit index table.
        self.pen = shapes.Build(code, m['name'], m['sizeXZY'], self.low, m['entrance'], m['cityOrigin'])
        self.s = self.pen.b
        self.ids = {v.split(':')[1]: i for i, v in enumerate(self.pal)}
        self.stages = STAGES[code]
        self.edits = {}
        self.checks = {}
        self.notes = []

    def brush(self, n):
        self.pen.id = lambda v: 0 if v == 'air' else n
        return self.pen

    def add(self, name, y, xs, zs, mask, block):
        v = self.g[y-self.low, zs, xs]
        fill = (v == 0) & mask
        v[fill] = self.ids[block]
        self.edits[name] = self.edits.get(name, 0) + int(fill.sum())

    def sill(self, half):
        # A shallow continuous toe under the southern approach. Never raise the road.
        x = self.w//2
        for y in (-1, -2, -3):
            self.add('南门石趾', y, slice(x-half, x+half+1), slice(self.d-5, self.d), True, 'mossy_stone_bricks')
        if self.code != 'W15':
            foot = self.g[-self.low] != 0
            self.add('地坪补缝', -1, slice(None), slice(None), foot, 'mossy_stone_bricks')

    def flower(self):
        self.sill(5)
        # Extend the calyx below the southwest recurved petal. Its old hanging
        # lip occupied slice 42, connected only when slice 51 arrived.
        p = self.brush(1)
        p.tube([(85,44,66),(77,46,77),(69,49,91),(61,50,103),(56,54,112)],
               [5,4,3,2.6,2.1], 'moss_block')
        for h, layer in enumerate(self.s):
            if layer.any():
                self.add('西南花瓣萼脉', h+self.low, slice(None), slice(None), layer != 0, 'moss_block')
        self.s.fill(2)
        p = self.brush(1)
        p.box((0,self.low,0),(170,0,150),'base')
        p.oval((85,0,76),(30,9,28),'root')
        for k,(x,z,h,r) in enumerate(((45,54,19,9),(43,73,13,6),(124,50,24,10),(123,93,17,8),
                                       (53,110,10,6),(118,120,12,7),(48,23,18,8),(94,25,22,9))):
            shapes.woodland(p,x,0,z,h,r,k)
        # Timber lanterns and nursery lanes stay with the first, usable orchard.
        for x in (slice(0,28), slice(142,None)):
            self.s[:7-self.low,:,x] = 1
        # The whole green sepal whorl, stalk, both ramps and working deck precede the bloom.
        petals = {self.ids[m] for m in ('magenta_stained_glass','pink_stained_glass','pink_terracotta',
                  'white_stained_glass','magenta_terracotta','orange_stained_glass','pink_concrete',
                  'yellow_terracotta','yellow_stained_glass','white_terracotta')}
        for k,row in enumerate(self.g):
            y = k+self.low
            if y >= 32:
                self.s[k,np.isin(row,list(petals))] = 3
            if y >= 63:
                self.s[k,row == self.ids['shroomlight']] = 3
        self.checks = {1:[(30,1,25),(137,1,26),(65,1,124)],
                       2:[(69,22,96),(101,22,96),(85,22,86),(96,22,76),(77,22,90)]}
        self.notes = ['西南反卷花瓣下增生一条萼脉，先做花萼、蜂场和双梯，最后展开彩瓣与花蕊。']

    def animals(self):
        self.sill(4)
        self.s.fill(1)
        # Quarantine and veterinary courts, farm service loop and perimeter are phase one.
        # Paddocks and their individual airlocks follow, including their natural knolls.
        p = self.brush(2)
        for rect in ((49,45,83,115),(89,38,130,90),(137,45,171,115)):
            x,z,X,Z=rect
            p.box((x,0,z),(X,28,Z+5),'bay')
        # Match a complete rib pair by its z centre, including the bent landing feet.
        # The final three pairs over the southern pasture frame phase two.
        # The remaining six pairs, upper spinal run and altar complete the ceremonial axis.
        # Between ribs six and seven, the centre line moves eight blocks south
        # from spine to feet. Follow that bend instead of slicing through a leg.
        def rib_boundary(y):
            return round(np.interp(y, (45,65,95,108), (117,114,111,109)))
        for k, row in enumerate(self.g):
            y = k+self.low
            if y < 1:
                continue
            skeleton = np.isin(row, [self.ids['bone_block'],self.ids['calcite'],self.ids['white_terracotta']])
            if y >= 7:
                skeleton[:, :] = True
                if y < 25:
                    skeleton[144:172,139:165] = False  # animal clinic roof
            else:
                skeleton[144:172,139:165] = False
            split = rib_boundary(y)
            self.s[k,:split][skeleton[:split]] = 3
            self.s[k,split:][skeleton[split:]] = 2
        # Perimeter groves should mature independently of the bone vault.
        for i,(x,z,h,r) in enumerate(((176,48,32,12),(176,78,53,15),(175,107,39,14),(174,137,24,10),
                (44,55,43,13),(44,95,24,11),(48,116,16,9),(128,24,37,12),(143,19,55,15),
                (91,22,32,12),(72,22,45,12))):
            shapes.woodland(p,x,0,z,h,r,i)
        # Restore the bay saplings, the reinforced rib feet, and the actual bone silhouettes.
        for i,(x,z,h) in enumerate(((60,60,10),(103,53,11),(160,60,12))):
            shapes.sapling(p,x,5,z,h,5)
        for k,row in enumerate(self.g):
            y=k+self.low
            if y>=7:
                bone = np.isin(row, [self.ids['bone_block'],self.ids['calcite'],self.ids['white_terracotta']])
                split = rib_boundary(y)
                self.s[k,:split][bone[:split]] = 3
                self.s[k,split:][bone[split:]] = 2
        # Ground-level lanes run to all the gates while the ceremonial seating waits for the last phase.
        p=self.brush(3)
        p.box((82,1,144),(138,12,166),'tiers')
        p.box((106,1,130),(114,9,180),'stairs')
        self.s[:1-self.low]=1
        self.checks = {1:[(30,1,21),(185,1,22),(65,1,156),(150,1,157),(65,1,144),(65,1,171)],
                       2:[(66,1,115),(109,1,90),(154,1,115),(66,1,120),(109,1,95),(154,1,120)],
                       3:[(110,7,154)]}
        self.notes = ['先接检疫与兽医，再开三湾并架南侧三对兽肋，余下六对连成中轴长拱，最后接通礼台。']

    def tree(self):
        self.sill(5)
        # The raised visitor terrace and the western access used to rest on bare terrain.
        for x0,x1,z0,z1 in ((189,251,339,400),(178,196,239,358)):
            xs,zs=slice(x0,x1+1),slice(z0,z1+1)
            present=self.g[1-self.low,zs,xs]!=0
            for y in (0,-1,-2):
                self.add('南台及西径承台', y, xs, zs, present, 'mossy_stone_bricks')
        zz,xx=np.ogrid[:self.d,:self.w]
        # Low irregular cut around the root crown, then a second sapwood rise behind the stag.
        lip = 46 + 5*np.sin(xx*.11) + 3*np.cos(zz*.16)
        fork = 143 + 9*np.sin(xx*.12+zz*.07) + 5*np.cos(zz*.1)
        high = 344 + 14*np.sin(xx*.028+zz*.03) + 8*np.cos(zz*.04)
        wood = [self.ids[v] for v in ('jungle_wood','dark_oak_wood','oak_wood','stripped_jungle_wood')]
        for k,row in enumerate(self.g):
            y=k+self.low
            out=self.s[k]
            if y<=37:
                out.fill(1)
                continue
            if y<155:
                out[:]=np.where(y<=lip,1,np.where(y<=fork,2,3))
            else:
                # Build structural timber before the green canopy and reserve the upper cloud
                # and high trailing shoots for the final silhouette around the moon.
                out.fill(4)
                if y<=324:
                    out[np.isin(row,wood)] = 3
                if y>320:
                    out[y>high] = 5
            if y<=330:
                cx,cz,w,d=shapes.section(y)
                dist=((xx-cx)/(w*.5+3))**2 + ((zz-cz)/(d*.5+3))**2
                if y<=155:
                    out[(dist<1.12)&(y>lip)&(y<=fork)]=2
                # The helical stair, its supports and inner trunk are one continuous work.
                out[(dist<=1.09)&(y>fork)] = 3
        # All of the deer belongs to one phase, including its raised hoof and antler glass.
        shapes.stag(self.brush(2))
        # Include the three landing connections and decks with the lower canopy.
        p=self.brush(4)
        for x,y,z,rx,rz in shapes.DECKS:
            p.oval((x,y,z),(rx+4,23,rz+4),'island')
        # No suspended moon shell before its oak cradle exists.
        p=self.brush(4)
        p.tube([(280,330,158),(294,343,152),(312,349,150)],[8,5,4],'oak_wood')
        moon_ids = [self.ids[v] for v in ('white_stained_glass','quartz_block','sea_lantern')]
        for k in range(350-self.low,399-self.low):
            self.s[k,np.isin(self.g[k],moon_ids)]=5
        self.meta['spiral'][0]=[185,4,242]
        self.checks={1:[(220,4,368),(181,4,355),(181,4,253),(185,5,242)],
                     4:[(145,271,261),(310,291,155),(250,311,242)]}
        self.notes=['入口标高不变，南台、西径补承台。螺旋首步按实铺踏面标注为 (185,4,242)，站位高一格。',
                    '树干与主枝先成，三层林台及下冠随后开放，最后托起月轮与高冠。']

    def connect(self):
        # A minimax flood from the threshold. A block is built at its planned phase
        # or the first later phase with an uninterrupted six-face path to the entrance.
        s=self.s
        for row,blocks in zip(s,self.g):
            row[blocks==0]=0
            assert np.array_equal(row!=0,blocks!=0)
        q=[array('I') for _ in range(len(self.stages)+1)]
        a=memoryview(s.reshape(-1))
        w,d,h=self.w,self.d,self.h
        area=w*d
        end=len(a)
        x,y,z=self.meta['entrance']
        root=(y-1-self.low)*area+z*w+x
        assert y==1 and a[root]==1
        a[root]=129
        q[1].append(root)
        moved=[0]*len(q)
        for stage in range(1,len(q)):
            for i in q[stage]:
                x=i%w
                z=i%area
                for j in (i-1 if x else i,i+1 if x<w-1 else i,
                          i-w if z>=w else i,i+w if z<area-w else i,
                          i-area if i>=area else i,i+area if i<end-area else i):
                    v=a[j]
                    if 0<v<128:
                        if v<stage:
                            moved[v]+=1
                            v=stage
                        a[j]=v+128
                        q[v].append(j)
            assert q[stage], (self.code,stage,'empty phase')
        counts=[len(v) for v in q[1:]]
        assert sum(counts)==sum(self.meta['materialCounts'].values()),(self.code,counts,'orphan component')
        s &= 127
        return counts,moved[1:]

    def routes(self,phase):
        # Standable feet, direct headroom for the full step and no use of ambient terrain.
        targets={pt for k,pts in self.checks.items() if k<=phase for pt in pts}
        if self.code=='W15' and phase>=3:
            # Actual tread just below the last landing, at the centre of the helical path.
            targets.add((272,311,159))
        w=self.w
        area=w*self.d
        s=memoryview(self.s.reshape(-1))
        def pos(p):
            x,y,z=p
            return (y-self.low)*area+z*w+x
        dest={pos(p):p for p in targets}
        start=pos(self.meta['entrance'])
        assert 0<s[start-area]<=phase and s[start]==s[start+area]==0
        stack=deque([start])
        seen={start}
        while stack and dest:
            i=stack.popleft()
            dest.pop(i,None)
            x=i%w
            z=i%area
            for j in (i-1 if x else i, i+1 if x<w-1 else i, i-w if z>=w else i, i+w if z<area-w else i):
                if j==i:continue
                if 0<s[j]<=phase:
                    if i+2*area>=len(s) or 0<s[i+2*area]<=phase:continue
                    j+=area
                elif not (0<s[j-area]<=phase):
                    if j<area*2 or 0<s[j+area]<=phase:continue
                    j-=area
                if j in seen or j<area or j+area>=len(s):continue
                if 0<s[j-area]<=phase and not 0<s[j]<=phase and not 0<s[j+area]<=phase:
                    stack.append(j)
                    seen.add(j)
        assert not dest,(self.code,phase,'unreachable',list(dest.values()))
        return sorted(targets)

    def finish(self,out):
        m=self.meta
        totals=sum(np.bincount(row.ravel(),minlength=len(self.pal)) for row in self.g)
        m['materialCounts']={str(key):int(n) for key,n in zip(self.pal[1:],totals[1:]) if n}
        m['count']=m['blockCount']=int(totals[1:].sum())
        assert self.count+sum(self.edits.values())==m['count']
        for spec in m['reserves']:
            x,y,z=spec['min']
            X,Y,Z=spec['max']
            assert not self.g[y-self.low:Y-self.low+1,z:Z+1,x:X+1].any(),spec
        for dev in m.get('operational',{}).get('equipment',[]):
            x,y,z=dev['pos']
            assert self.g[y-self.low,z,x]==0
        m['notes'].extend(self.notes)
        m['stages']=self.stages
        counts,moved=self.connect()
        print(self.code,counts,'deferred',moved,'joins',self.edits,flush=True)
        rows=[]
        for k,(name,n) in enumerate(zip(self.stages,counts),1):
            routes=self.routes(k)
            rows.append(dict(stage=k,name=name,added=n,cumulative=sum(counts[:k]),connectedToEntrance=True,
                             reachableFeet=routes))
        info=dict(code=self.code,name=m['name'],entry=m['entrance'],v4=self.count,final=m['count'],
                  repairs=self.edits,reserved=len(m['reserves']),deferredForSupport=moved,phases=rows)
        for ext,data in (('.npz',None),('.json',m)):
            file=out/(self.code+ext)
            tmp=file.with_suffix(ext+'.part')
            if data is None:
                with tmp.open('wb') as f:
                    np.savez_compressed(f,blocks=self.g,palette=self.pal,ymin=self.low,stage=self.s)
            else:
                tmp.write_text(json.dumps(data,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
            tmp.replace(file)
        print('verified',self.code,'routes and reserves OK',flush=True)
        return info


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--src',type=Path,default=BASE/'WondersV4'/'Forest')
    parser.add_argument('--out',type=Path,default=BASE/'WondersV5'/'Forest')
    args=parser.parse_args()
    if args.src.resolve()==args.out.resolve():
        parser.error('Choose a new output directory')
    args.out.mkdir(parents=True,exist_ok=True)
    report=[]
    for code,make in zip(STAGES,(Plan.flower,Plan.animals,Plan.tree)):
        plan=Plan(args.src,code)
        make(plan)
        report.append(plan.finish(args.out))
        del plan
    (args.out/'forest-audit.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')


if __name__=='__main__':
    main()
