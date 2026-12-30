"""Stage the existing Forge Halls voxel originals, retaining their coordinate space.
Run python -B -X utf8 north.py [--src WondersV4/North] [--out WondersV5/North].
Requires NumPy and SciPy. --views also uses the adjacent renderer and Pillow.
"""
from __future__ import annotations

import argparse
from collections import deque
import gc
import importlib.util
import json
from pathlib import Path

import numpy as np
from scipy import ndimage as nd

HERE = Path(__file__).resolve().parents[1]
HUB = Path.cwd()
NAMES = {
    'W07': ['矿口石台','颌骨料床','裂颅巨獠'],
    'W08': ['深渊炉台','八锚检修桥','链吊熔心'],
    'W09': ['山脊祭坛','三蹄兽座','负山兽躯','冲锋巨神','背负祭殿'],
}


def read_module(name):
    spec=importlib.util.spec_from_file_location('forge_'+name, HERE/(name+'.py'))
    obj=importlib.util.module_from_spec(spec)
    spec.loader.exec_module(obj)
    return obj


# Only geometric primitive/feature masks are reused. Source arrays supply the
# actual voxel IDs, including cuts, changes of material and workshop clearances.
art=read_module('north')


class Plan:
    def __init__(self, src, code):
        self.code=code
        with np.load(src/(code+'.npz'),allow_pickle=False) as f:
            self.a=f['blocks']
            self.pal=f['palette']
            self.lo=int(f['ymin'])
        self.meta=json.loads((src/(code+'.json')).read_text('utf-8-sig'))
        self.meta['stages']=NAMES[code]
        self.ids={k.removeprefix('minecraft:'):i for i,k in enumerate(self.pal.tolist())}
        h,d,w=self.a.shape
        self.g=-self.lo
        self.hi=h+self.lo-1
        self.mask=art.Model(code,'',w,d,self.lo,self.hi,[],[])
        self.s=np.zeros_like(self.a,dtype=np.uint8)
        self.Y,self.Z,self.X=np.ogrid[self.lo:self.hi+1,0:d,0:w]
        self.added={}
        self.probes={1:[tuple(self.meta['entrance'])]}
        self.log=[]

    def feature(self, fn):
        self.mask.a.fill(0)
        fn(self.mask)
        return self.mask.a!=0

    def add(self, region, material, when, key):
        # Existing blocks are never repainted, even at an intersecting joint.
        keep=region & (self.a==0)
        n=int(np.count_nonzero(keep))
        self.a[keep]=self.ids[material]
        self.s[keep]=when
        self.added[key]=self.added.get(key,0)+n

    def shape(self, fn, material, when, key):
        self.add(self.feature(fn),material,when,key)

    def choose(self, *items):
        return np.isin(self.a,[self.ids[name] for name in items])

    def access(self, when, *points):
        self.probes.setdefault(when,[]).extend(points)


def throat(p):
    y,z,x=p.Y,p.Z,p.X
    u=abs(x-90)
    ore=((x>=74)&(x<=86))|((x>=103)&(x<=115))
    # Preserve the initial surface haul road, the apron, mine shaft rim, entrance
    # lamps and the buttress feet. The elevated graded beds belong to the jaw.
    foothills=5+np.maximum(0,11-abs(z-65)//5)
    foothills=foothills+np.rint(2.4*np.cos(.29*z+.24*u)+2.1*np.cos(.42*z-.2*u))
    toe=(y<=foothills)&(u>=30)&(z<=114)
    entry=((z>=149)&(u<=23))|((u<=4)&(y<=5))|((u>70)&(y<=3))
    p.s[:]=2
    p.s[(y<=0)|entry|toe|((y<=7)&(z<55)&~ore)]=1
    # Limit phase two to the mandible, root sockets and the basalt teeth.
    # Behind the eye recesses the black volcanic rock already belongs to the ridge.
    pale=p.choose(art.IV,art.BONE,art.OB,art.COAL)
    lower=(z>=101)&(y<=21)&(u<=51)&((z<122)|(u<=45))
    crown=(pale&~lower)|((y>23)&(u<38)&(z>66)&~ore)
    crown|=(z>=116)&(u>43)&(pale|p.choose(art.CLAY,art.CU))
    crown|=(y>=26)&(u<18)&(z>=49)&(p.choose(art.R,art.OR,art.LIT))
    p.s[(p.s==1)&(y>0)&(pale|p.choose(art.CLAY,art.CU))&(z<146)]=2
    p.s[crown]=3
    p.s[:p.g+1]=1
    # Tapered two-sided stone saddles underneath the horizontal tusk roots.
    # Stop short of the east-side drive, the receiving hoppers and both paths.
    for cx in (46,134):
        p.shape(lambda m:art.profile(m,art.BR,[(0,cx,121,9,10),(3,cx,122,7,9),
                    (7,cx,122,5,6)],power=1.55),art.BR,2,'双颌承台')
    p.access(1,(90,1,35),(90,1,139),(23,1,25),(157,1,25),(46,1,40),(120,1,135))
    p.access(2,(80,24,40),(112,24,40),(80,8,94),(112,8,94),(123,1,120))
    p.meta['notes'].append('先通地面矿路，再接颌下双料床及牙根承台。岩壳最低 −8，−51 为矿井预留。')


PINS=[(65,91,67),(79,90,60),(109,89,62),(126,86,71),
      (131,76,90),(117,66,101),(70,64,99),(54,78,90)]
TOWERS=[(34,49,113),(49,27,127),(135,29,123),(151,51,108),
        (157,99,94),(143,131,72),(42,132,82),(27,98,100)]


def furnace(p):
    y,z,x=p.Y,p.Z,p.X
    # All forge-shell colours go last. The machine-room masonry, bridges, links
    # and their bosses are distinct materials even where they cut the shell.
    heart=p.feature(art.heart_shell)
    flesh=p.choose('red_nether_bricks','nether_bricks',art.R,art.HOT,art.OR,art.LIT)
    p.s[:]=2
    p.s[heart&flesh]=3
    # The observation bridge reaches Y12 in phase one. Leave the stair flights
    # and lift gantries for the maintenance stage together with the full towers.
    apron=(x>=86)&(x<=98)&(z>=112)&(y<=22)
    rim=((x<65)|(x>120)|(z<54))&(y<=9)
    p.s[(y<=0)|apron|rim|((x>=121)&(z>=136)&(y<=6))]=1
    # Flared pier seats led to thin overhangs at the rim. Bed those exact
    # footprints, keeping the interior pit and both native workshop plots open.
    foot=(p.a[p.g+1]!=0)&(p.a[p.g]==0)
    p.add(foot[None,:,:]&((y==0)|(y==-1)),art.SL,1,'锚座垫石')
    # Tie all eight chain ends to the crown of the machinery frame. These are
    # permanent load paths inside the future heart, clear of the 26-high room.
    def collar(m):
        corners=[(76,67,64,2),(96,67,64,2),(96,67,86,2),(76,67,86,2)]
        m.sweep(art.TL,corners+[corners[0]],scale=(1,.7,1))
        for (a,b,c),(i,k) in zip(PINS,[(76,67),(80,64),(94,64),(96,70),
                                        (96,83),(94,86),(77,86),(76,81)]):
            m.sweep(art.TL,[(a,b,c,2.3),((a+i)/2,max(69,(b+67)/2), (c+k)/2,1.5),
                            (i,67,k,2)],scale=(1,.82,1))
    p.shape(collar,art.TL,2,'炉顶八链承圈')
    p.access(1,(23,1,25),(161,1,25),(92,13,127),(125,1,137))
    p.access(2,(79,41,110),(92,41,92),(80,40,85),(104,1,140),(104,43,124))
    p.meta['notes'].append('第二期链端已接入机房顶承圈，第三期沿承圈包覆炉心。炉底保留悬空。')


def god(p):
    y,z,x=p.Y,p.Z,p.X
    p.s[:]=3
    # The lifted west leg is built out from the chest, never from the ground.
    # Isolate it spatially from the three other legs before applying limb masks.
    west=(x<150)&(z>=120)
    limbs=p.feature(art.limbs)
    p.s[limbs&west&(y<=62)]=4
    # Three independently capped knee sockets follow the three different bends.
    for region,top in [((x>=164)&(z>=113),49),((x>=169)&(z<113),46),
                       ((x<169)&(z<120),52)]:
        p.s[limbs&region&(y<=top)]=2
        section=(limbs[p.g+top]&region[0])
        # Restrict to already closed rings, avoiding any ledge beyond the hide.
        filled=nd.binary_fill_holes(section)
        p.add((y==top)&filled[None,:,:],art.BB,2,'三蹄封座')
    del limbs
    head=p.feature(art.charge)
    p.s[head&(z>=194)]=4
    p.s[p.g+10:,194:,:]=4
    # The intermediate shoulder is a closed shield rather than an open shell.
    # Inscribe its heated boss on a single internal bulkhead. It stays within
    # the hide once the snout is fitted. No aperture to the reserved sky slots.
    edge=p.a[:,193,:]!=0
    holes=nd.binary_fill_holes(edge)&~edge
    shield,n=nd.label(holes)
    main=np.bincount(shield.ravel())[1:].argmax()+1
    section=(shield==main)
    assert section.sum()>5000
    v,u=y[:,0,:]-88,abs(x[:,0,:]-145)
    r=np.maximum(u,1.18*abs(v))+.39*np.minimum(u,1.18*abs(v))
    def inlay(where,material):
        ids=section&where
        p.a[:,193,:][ids]=p.ids[material]
        p.s[:,193,:][ids]=3
    inlay(section,art.BB)
    inlay(((r//6)%2==0)&(r>40),art.BS)
    inlay((abs(r-43)<2)|(abs(r-30)<1.3)|(abs(r-13)<2),art.CLAY)
    inlay((abs(r-34)<1.1)|(r<8),art.OR)
    inlay((r<5)|((abs(v-9)<2)&(u>32)&(u<39)),art.LIT)
    inlay((v>-24)&(v<17)&(abs(u-(22-0.014*(v-3)**2))<(18-v)*.13+1),art.IV)
    p.added['肩内封板']=int(section.sum())
    # Pin massive side bosses directly into both flanks before the saddle
    # deck exists. Their previous link was via a single overhead saddle rib.
    def pins(m):
        for z0 in (77,107,137):
            for east in (False,True):
                if east:
                    a,b=231,214
                else:
                    a,b=(108,127) if z0==77 else (90,125 if z0==107 else 110)
                m.sweep(art.BB,[(a,99,z0,4),(b,99,z0,4)])
    p.shape(pins,art.BB,3,'侧肋穿销')
    p.s[p.feature(art.sanctuary)]=5
    # Preserve the ritual dais, all ground paths and the naturally uneven crags.
    p.s[p.feature(art.ridge)|(y<=0)]=1
    # The outer staircase in V4 used the terrain as its last course. Only add
    # inset masonry below the existing apron, including the south entrance.
    footing=(p.a[p.g]!=0)&(z[0]>=244)&(abs(x[0]-160)<=29)
    p.add(footing[None,:,:]&(y<0)&(y>=-3),art.BR,1,'礼台阶脚')
    # Small ritual hearth between the three footprints. Its two low steps and
    # paired tusks remain visible beneath the belly when the beast is finished.
    def altar(m):
        art.profile(m,art.BB,[(1,161,121,25,21),(2,161,121,22,18),(3,161,121,18,15)],power=1.45)
        for s in (-1,1):
            m.sweep(art.BB,[(161+s*15,3,121,3.5),(161+s*18,8,120,2.6),
                        (161+s*17,14,118,2),(161+s*14,17,115,1)])
    p.shape(altar,art.BB,1,'山脊祭火台')
    p.shape(lambda m:m.oval(art.CLAY,(161,4,121),(9,1,7)),art.CLAY,1,'山脊祭火台')
    p.shape(lambda m:m.sweep(art.LIT,[(161,5,121,3),(163,9,121,2),(161,12,119,1)]),
            art.LIT,1,'山脊祭火台')
    p.access(1,(160,6,251),(160,6,258),(37,1,60),(125,1,258))
    p.meta['notes'].append('南门沿原地坪入阶。三处着地蹄座先封口，先有躯干再接扬蹄、兽首、长獠，最后覆殿。')


def flood_walk(p,level,occupied):
    """Traverse 3-high air cells above solid floors, allowing one-block steps."""
    walk=occupied[:-3]&~occupied[1:-2]&~occupied[2:-1]&~occupied[3:]
    start=p.meta['entrance']
    seen=np.zeros_like(walk)
    q=deque([(start[0],p.g+start[1]-1,start[2])])
    H,D,W=walk.shape
    assert walk[q[0][1],q[0][2],q[0][0]]
    while q:
        x,y,z=q.popleft()
        if seen[y,z,x]:
            continue
        seen[y,z,x]=True
        for i,k in ((x-1,z),(x+1,z),(x,z-1),(x,z+1)):
            if not (0<=i<W and 0<=k<D):
                continue
            for j in (y-1,y,y+1):
                if 0<=j<H and walk[j,k,i] and not seen[j,k,i]:
                    q.append((i,j,k))
    pts=[pt for when,ps in p.probes.items() if when<=level for pt in ps]
    for x,y,z in pts:
        assert seen[y+p.g-1,z,x],(p.code,level,'unreachable',x,y,z)
    if p.code=='W08' and level>=2:
        assert seen[p.g+39,64:87,77:96].all()
        assert seen[p.g+42,95:136,104].all()
    if p.code=='W07' and level>=2:
        for x in (80,112):
            for z in range(36,149):
                y=round(np.interp(z,[36,73,89,98,105,148],[23,23,7,7,0,0]))+p.g
                assert occupied[y,z,x-1:x+2].all() and not occupied[y+1:y+6,z,x-1:x+2].any()
    return len(pts),int(seen.sum())


def validate(p):
    p.s[p.a==0]=0
    assert np.array_equal(p.s!=0,p.a!=0)
    assert p.s.max()==len(NAMES[p.code])
    for box in p.meta['reserves']:
        x,y,z=box['min']
        X,Y,Z=box['max']
        assert not p.a[y+p.g:Y+p.g+1,z:Z+1,x:X+1].any(),box
    ax,ay,az=p.meta['entrance']
    assert ay==1 and p.s[p.g,az,ax]==1
    for i,name in enumerate(NAMES[p.code],1):
        # Postpone only disconnected ornament beyond the current load path.
        # No detached component is ever silently discarded.
        live=(p.s>0)&(p.s<=i)
        labels=np.empty(p.s.shape,np.uint16)
        nc=nd.label(live,output=labels)
        delayed=0
        if nc!=1:
            assert i<len(NAMES[p.code]),(p.code,i,'disconnected final',nc)
            detached=live&(labels!=labels[p.g,az,ax])
            delayed=int(detached.sum())
            assert np.all(p.s[detached]==i)
            p.s[detached]=i+1
            live[detached]=False
            del detached
            assert nd.label(live,output=labels)==1
        del labels
        assert not (live[p.g+1]&~live[p.g]).any()
        steps,area=flood_walk(p,i,live)
        n=int(np.count_nonzero(p.s==i))
        total=int(live.sum())
        assert n>0
        line=f'{p.code}-{i} {name} | +{n:,} | 累计 {total:,} | 六邻接 1 组 | 步行检查 {steps} 点通过，可达 {area:,} 格 | 随承托顺延 {delayed:,} 块'
        p.log.append(line)
        print(line,flush=True)
        del live
    # Test semantic joins in the saved coordinate system, independently of the
    # region assignment. A connected object with a misplaced pin is still wrong.
    g=p.g
    if p.code=='W07':
        for x in (48,132):
            assert np.all((p.s[g:g+5,120,x]>0)&(p.s[g:g+5,120,x]<=2))
        p.log.append('双颌根部与台基接合。二期起两床各 113 段承面连续，预留宽 3 净高 5。')
    if p.code=='W08':
        for x,y,z in PINS:
            assert p.s[g+y,z,x]==2
        for j,(x,z,h) in enumerate(TOWERS):
            # The forged anchor cap is hollow. Follow a face-connected chain
            # through its shell to the furnace pin, not the empty cap centre.
            assert np.any(p.s[g+1,z-10:z+11,x-10:x+11]==1)
            u,v,w=PINS[j]
            link=p.feature(lambda m:art.chain(m,(x,h-3,z),PINS[j],j))
            chain,_=nd.label(link&(p.s==2))
            code=chain[g+v,w,u]
            assert code and np.any(chain[g+h-8:g+h+3,z-5:z+6,x-5:x+6]==code),j
            del chain,link
        assert p.s[g+22,74,107]==3
        p.log.append('一期八塔基落地，二期八链端销接承圈，机房 437 格地面和 41 格货道可达。三期合炉。')
    if p.code=='W09':
        for x,z in [(221,165),(234,29),(131,91)]:
            assert p.s[g+1,z,x]==2
        assert p.s[g+10,246,79]==4 and not p.s[g+1:g+10,246,79].any()
        assert p.s[g+204,118,160]==5
        p.log.append('三蹄二期落地，三期封肩并销接侧肋。西前蹄四期自肩臂伸出，其下净空 9 格。五期完成背殿。')
    assert not np.any((p.a[p.g+1]!=0)&(p.a[p.g]==0))
    assert np.array_equal(p.s!=0,p.a!=0)


def save(p,out):
    counts=np.bincount(p.a.ravel(),minlength=len(p.pal))
    n=int(p.a.size-counts[0])
    assert n==p.meta['blockCount']+sum(p.added.values())
    p.meta['blockCount']=n
    p.meta['materials']={str(k):int(v) for k,v in zip(p.pal[1:],counts[1:]) if v}
    p.meta['sections32']=sum(int(p.a[i:i+32,j:j+32,k:k+32].any())
        for i in range(0,p.a.shape[0],32) for j in range(0,p.a.shape[1],32)
        for k in range(0,p.a.shape[2],32))
    target=out/p.code
    np.savez_compressed(target.with_suffix('.npz'),blocks=p.a,palette=p.pal,ymin=p.lo,stage=p.s)
    target.with_suffix('.json').write_text(json.dumps(p.meta,ensure_ascii=False,indent=2)+'\n','utf-8')
    p.log.append('补接量　'+'，'.join(f'{key} {val:,} 块' for key,val in p.added.items()))
    p.log.append(f"入口 {p.meta['entrance']}，地坪 0，实块最低 {np.flatnonzero(p.a.any(axis=(1,2)))[0]+p.lo}，{len(p.meta['reserves'])} 个保护盒全空。")


def preview(p,out):
    from PIL import Image
    from zipfile import ZipFile
    render=read_module('render')
    with ZipFile(render.CLIENT) as jar:
        materials=render.materials(jar,p.pal.tolist())
    size=420
    sheet=Image.new('RGB',(size*len(p.meta['stages']),size*2),(27,44,60))
    for i in range(1,len(p.meta['stages'])+1):
        arr=np.where(p.s<=i,p.a,0)
        tab=render.face_table(np.pad(arr,1),materials)
        for row,angle in enumerate(('main','side')):
            im=render.draw(tab,angle,size,1.35)
            sheet.paste(im,((i-1)*size+(size-im.width)//2,row*size+(size-im.height)//2))
        del tab,arr
    sheet.save(out/(p.code+'-stages.png'))


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--src',type=Path,default=HUB/'WondersV4/North')
    parser.add_argument('--out',type=Path,default=HUB/'WondersV5/North')
    parser.add_argument('--views',action='store_true')
    args=parser.parse_args()
    if args.src.resolve()==args.out.resolve():
        parser.error('Source and output must differ')
    args.out.mkdir(exist_ok=True,parents=True)
    log=['北境·炉山诸厅　累加施工检查','阶段按首次出现编码，保留原稿所有方块。检查三格净高与单格台阶，不含游戏内寻路或工单实测。']
    for code,build in zip(NAMES,(throat,furnace,god)):
        p=Plan(args.src,code)
        build(p)
        validate(p)
        del p.mask
        with np.load(args.src/(code+'.npz'),allow_pickle=False) as f:
            old=f['blocks']
            assert np.array_equal(f['palette'],p.pal)
            assert np.array_equal(old,np.where(old!=0,p.a,0))
            del old
        save(p,args.out)
        if args.views:
            preview(p,args.out)
        log.extend(['',*p.log])
        del p
        gc.collect()
    log.extend(['','每期 Y=1 块正下方的 Y=0 缺口均为 0。预留空间、入口与 V4 实块逐格保留，未垫高。','分期仅保证每期完工时六面接地。阶段内分片仍应按实体接面排序，不能保证任意施工顺序。'])
    (args.out/'verification.txt').write_text('\n'.join(log)+'\n','utf-8')


if __name__=='__main__':
    main()
