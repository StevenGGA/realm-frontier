"""V3 终境·织星议会. python -B end.py [W19 W20 W21]
Coordinates are inclusive XYZ, stored YZX. All geometry is deterministic and local.
"""
from pathlib import Path
import argparse
from collections import deque
from math import sin, cos, pi, hypot, atan2, sqrt
import json
import numpy as np

OUTPUT = Path.cwd() / "outputs/sovereign/WondersV3/End"
MATERIALS = """air black_concrete deepslate_tiles polished_deepslate deepslate_bricks
purple_terracotta purple_concrete magenta_terracotta light_blue_terracotta
light_gray_concrete smooth_quartz white_concrete calcite sea_lantern amethyst_block
white_stained_glass purple_stained_glass tinted_glass black_stained_glass
light_blue_stained_glass cyan_terracotta blue_terracotta blue_concrete cyan_concrete
orange_terracotta yellow_terracotta red_terracotta brown_terracotta white_terracotta
lime_terracotta green_terracotta pink_terracotta gold_block chiseled_deepslate
gray_concrete light_gray_stained_glass""".split()
(AIR,INK,TILE,SLATE,BRICK,PLUM,VIOLET,MAG,LILAC,SILVER,Q,WHITE,ICE,LAMP,AMETH,
 GLASS,VGLASS,TINT,SMOKE,SKY,TEAL,NAVY,BLUE,CYAN,ORANGE,OCHRE,RED,EARTH,CREAM,
 LIME,GREEN,PINK,GOLD,GLYPH,GRAY,MIST) = range(len(MATERIALS))


def trace(*points):
    """Sample the control polygon at one voxel intervals along its major axis."""
    for p, q in zip(points, points[1:]):
        steps = max(abs(a-b) for a,b in zip(p,q))
        for i in range(steps):
            yield tuple(round(a+(b-a)*i/steps) for a,b in zip(p,q))
    yield points[-1]


class Build:
    def __init__(self, code, name, width, depth, low, high, cx, origin):
        self.a = np.zeros((high-low+1,depth,width),dtype=np.uint8)
        self.low = low
        self.code = code
        self.entrance = (cx,1,depth-1)
        self.info = dict(code=code,name=name,entrance=self.entrance,reserves=[],
                         size_xzy=[width,depth,high-low+1],ymin=low,ymax=high,
                         city_origin_xz=origin,notes=[],checkpoints={})
        self.checkpoints = self.info["checkpoints"]
        self.ops = self.info["operational"] = dict(entrance=self.entrance, equipment=[], stations={},
            access={}, maintenance={}, cutaways=[], section_y=4, coordinate_order="x,y,z",
            notes=["进料位为蓝色，成品出口为银白，传动位为金色，工作台为紫色。设备为安装预留，未放置活动方块。"])

    def section(self,x,y,z,X,Y,Z):
        h,d,w = self.a.shape
        assert 0<=x<=X<w and 0<=z<=Z<d and self.low<=y<=Y<h+self.low,(x,y,z,X,Y,Z)
        return self.a[y-self.low:Y-self.low+1,z:Z+1,x:X+1]

    def box(self,b,*bounds):
        self.section(*bounds)[:] = b

    def put(self,b,x,y,z):
        assert 0<=y-self.low<self.a.shape[0] and 0<=z<self.a.shape[1] and 0<=x<self.a.shape[2]
        self.a[y-self.low,z,x] = b

    def line(self,b,*points):
        for p in trace(*points):
            self.put(b,*p)

    def reserve(self,name,p,q):
        self.info["reserves"].append(dict(name=name,min=p,max=q))

    def pad(self,b,x,y,z,rx,rz,cut=0):
        for dz in range(-rz,rz+1):
            r = rx-max(0,abs(dz)+cut-rz)
            self.box(b,x-r,y,z+dz,x+r,y,z+dz)

    def road(self,x,z,X,Z,y=0,r=2):
        assert x==X or z==Z
        for j in range(-r,r+1):
            color = SLATE if abs(j)<r else SILVER
            if x==X:
                self.box(color,x+j,y,z,x+j,y,Z)
                for v in range(z+3,Z,8):
                    self.put(GLYPH if j==0 else LAMP if abs(j)==r else TILE,x+j,y,v)
            else:
                self.box(color,x,y,z+j,X,y,z+j)
                for u in range(x+3,X,8):
                    self.put(GLYPH if j==0 else LAMP if abs(j)==r else TILE,u,y,z+j)

    def hut(self,name,p,q,service):
        self.reserve(name,p,q)
        x,_,z = p
        X,_,Z = q
        for i in (x-2,X+2):
            self.road(i,z-4,i,Z+4,r=1)
        for j in (z-2,Z+2):
            self.road(x-4,j,X+4,j,r=1)
        sx,sy,sz = service
        self.reserve(name+"服务箱",service,(sx,sy+1,sz))
        self.checkpoints[name+"服务箱"] = service

    def verify_routes(self,start=None,goals=None,allowed=None,capture=False):
        """Require a continuous walk of full blocks with 3 clear cells and steps of at most one."""
        a = self.a
        h,d,w = a.shape
        start = self.entrance if start is None else start
        remaining = {tuple(p):name for name,p in (goals if goals is not None else self.checkpoints).items()}
        equipment_cells={tuple(d["pos"]) for d in self.ops["equipment"]}
        def open_floor(x,y,z):
            if allowed is not None and (x,y,z) not in allowed:
                return False
            if capture and self.code=="W19" and y!=1:
                if y==2 and z in (141,159) and 91<=x<=101: pass
                elif y==3 and 87<=x<=105 and 142<=z<=158: pass
                else: return False
            if capture and self.code=="W20" and y!=1 and not (89<=x<=130 and 90<=z<=186):
                return False
            if capture and (x,y-1,z) in equipment_cells: return False
            k = y-self.low
            return (0<=x<w and 0<=z<d and 1<=k<h-2 and a[k-1,z,x] and
                    not (a[k,z,x] or a[k+1,z,x] or a[k+2,z,x]))
        assert open_floor(*start), start
        queue = deque([start])
        visited = {start}
        parents = {start:None}
        while queue and remaining:
            x,y,z = queue.popleft()
            label=remaining.pop((x,y,z),None)
            if capture and label:
                route=[]
                p=(x,y,z)
                while p:
                    route.append(p)
                    p=parents[p]
                route.reverse()
                self.ops["access"][label]=[q for i,q in enumerate(route)
                    if i==0 or i==len(route)-1 or any(2*q[k]!=route[i-1][k]+route[i+1][k] for k in range(3))]
            for u,v in ((x-1,z),(x+1,z),(x,z-1),(x,z+1)):
                for j in (y,y-1,y+1):
                    if not open_floor(u,j,v):
                        continue
                    if (u,j,v) not in visited:
                        if j>y and a[y-self.low+3,z,x] or j<y and a[j-self.low+3,v,u]:
                            break
                        visited.add((u,j,v))
                        if capture: parents[u,j,v]=(x,y,z)
                        queue.append((u,j,v))
                    break
        assert not remaining, ("No walkable route",remaining)

    def save(self,out):
        if out.resolve()!=OUTPUT.resolve():
            raise ValueError("Only the V3 End output directory is permitted")
        for r in self.info["reserves"]:
            self.box(AIR,*r["min"],*r["max"])
        self.verify_routes()
        self.check_operations()
        for idx,c in enumerate(self.ops["cutaways"],1):
            c["image"]=self.code+"-interior-"+str(idx)+".png"
        used = np.zeros(len(MATERIALS),dtype=np.int64)
        for layer in self.a:
            used += np.bincount(layer.ravel(),minlength=len(used))
        palette = ["minecraft:"+s for s in MATERIALS]
        self.info["materials"] = {s:int(n) for s,n in zip(palette[1:],used[1:]) if n}
        count = int(used[1:].sum())
        self.info["block_count"] = count
        h,d,w = self.a.shape
        pieces = sum(bool(self.a[k:k+32,j:j+32,i:i+32].any())
                     for k in range(0,h,32) for j in range(0,d,32) for i in range(0,w,32))
        self.info["nonempty_tiles_32"] = pieces
        out.mkdir(parents=True,exist_ok=True)
        np.savez_compressed(out/(self.code+".npz"),blocks=self.a,palette=np.array(palette),ymin=self.low)
        (out/(self.code+".json")).write_text(json.dumps(self.info,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
        print(self.code,self.a.shape,count,"blocks,",pieces,"tiles,",len(self.checkpoints),"routes OK",flush=True)

    def device(self,name,key,pos,role,colour=None):
        x,y,z=pos
        self.ops["equipment"].append(dict(name=name,id=key,pos=pos,role=role))
        if colour is not None:
            self.put(colour,x,y-1,z)

    def station(self,name,pos,service,text):
        self.ops["stations"][name]=pos
        self.ops["maintenance"][name]=dict(pos=service,entry=text)

    def check_operations(self):
        # Run a second walk with the actual attachment points occupied. Hollow hut pits may not be shortcuts.
        blocked=[]
        for r in self.info["reserves"]:
            x,y,z=r["min"]
            X,Y,Z=r["max"]
            if "Urban Birch" in r["name"] and y<0:
                assert self.section(x,y-1,z,X,y-1,Z).all(),r
                assert self.section(x,Y+1,z,X,Y+14,Z).any(axis=0).all(),r
                blocked.append(self.section(x,y,z,X,Y,Z))
            if "固定门" in r["name"] or "小梭扫区" in r["name"]:
                blocked.append(self.section(x,y,z,X,Y,Z))
        used=set()
        for d in self.ops["equipment"]:
            x,y,z=d["pos"]
            assert (x,y,z) not in used,d
            used.add((x,y,z))
            assert not self.a[y-self.low,z,x],d
            assert self.a[y+1-self.low:,z,x].any(),("unsheltered",d)
            blocked.append(self.section(x,y,z,x,y,z))
        for hut in self.ops.get("huts",[]):
            x,y,z=hut["room_min"]
            X,Y,Z=hut["room_max"]
            assert X-x+1>=6 and Z-z+1>=5 and Y>=4 and y==1
            assert self.section(x,0,z,X,0,Z).all()
            assert self.section(x,6,z,X,13,Z).any(axis=0).all()
            assert not self.section(x,1,z,X,5,Z).any()
            assert hut["anchor_distance"]<32
        goals=dict(self.ops["stations"])
        goals.update({n+"检修":r["pos"] for n,r in self.ops["maintenance"].items()})
        goals.update({n:p for n,p in self.checkpoints.items() if self.code=="W21" or "镜像教室" in n})
        for view in blocked: view[:]=INK
        try: self.verify_routes(goals=goals,capture=True)
        finally:
            for view in blocked: view[:]=AIR
        self.ops["checked_destinations"]=len(goals)


def pavilion(b,x,z,X,Z,h,cut=5,rise=6,y=0,clear=False):
    """Chamfered stone basement, recessed lancets, stepped eaves, double pitched glazed roof."""
    w,d=X-x+1,Z-z+1
    v,u=np.indices((d,w))
    dx,dz=np.minimum(u,w-1-u),np.minimum(v,d-1-v)
    depth=np.minimum(np.minimum(dx,dz),(dx+dz-cut)//2)
    on=depth>=0
    cx=(w-1)*.5
    cz=(d-1)*.5
    front=dz<=dx
    across=np.where(front,u-cx,v-cz)
    bay=abs((across+4)%8-4)
    corners=dx+dz<cut+3
    rib=(bay>=3) | corners
    for k in range(-4 if y==0 else -1,1):
        surf=b.section(x,y+k,z,X,y+k,Z)[0]
        mat=np.where(depth==0,INK,TILE) if k else np.where((dx%7==0)|(dz%7==0),SLATE,BRICK)
        if not k:
            mat[(depth==2)|(depth==5)]=PLUM
            mat[(depth==3)]=SILVER
            mat[(depth==3)&(bay==0)]=LAMP
        mask=on if k>=-1 or k==-3 else (on&((depth<3)|(u%8==0)|(v%8==0)))
        surf[mask]=mat[mask]
    for j in range(1,h+1):
        surf=b.section(x,y+j,z,X,y+j,Z)[0]
        thickness=2 if j<=2 or j>=h-2 else 1
        edge=on&(depth<=thickness)
        if clear: surf[on]=0
        face=np.full((d,w),TILE,dtype=np.uint8)
        face[depth==0]=INK
        if j in (2,h-2): face[:]=PLUM
        if j==h-1: face[:]=SILVER
        if 2<j<h-2:
            pane=(~rib)&(j<=h-4-np.floor(bay))
            face[pane]=np.where(bay[pane]<1,SKY,MIST)
            face[rib]=SLATE
            face[(bay==3)&~corners]=SILVER
            face[(bay==4)&(j%8<2)]=VIOLET
            face[corners]=INK if j%6 else PLUM
            edge &= (depth!=0)|rib
        if j in (3,h-3): face[(bay<1)&~corners]=LAMP
        surf[edge]=face[edge]
    # A pair of dark eaves frames a recessed skylight with bright ridge ribs.
    slope=np.minimum(np.minimum(dx,dz)*.85,(dx+dz-cut)*.50)
    height=np.minimum(rise,np.maximum(0,slope.astype(int)))
    for k in range(rise+1):
        mask=on&(height==k)
        surf=b.section(x,y+h+1+k,z,X,y+h+1+k,Z)[0]
        m=np.full((d,w),PLUM if k%3 else TILE,dtype=np.uint8)
        m[(bay==0)&(k>0)]=SILVER
        m[(bay>=3)&(k>1)]=INK
        m[dx==dz]=Q
        if k==rise:
            m[:]=TILE
            m[(abs(u-cx)<(w-2*rise)*.32)&(abs(v-cz)<(d-2*rise)*.32)]=VGLASS
            m[(v%6==0)|(u%10==0)]=GLYPH
            m[(v%6==0)&(u%10==0)]=LAMP
        if k==0: m[:]=INK
        surf[mask]=m[mask]
        if k>0:
            b.section(x,y+h+k,z,X,y+h+k,Z)[0][mask]=BRICK
    for xx in (x+cut,X-cut):
        for zz in (z+1,Z-1):
            for k in range(1,5):
                b.box((TILE,PLUM,GLYPH,LAMP)[k-1],xx-1+k//3,y+h+k,zz-1+k//3,
                      xx+1-k//3,y+h+k,zz+1-k//3)


def south_gate(b,x,z,base,span=5,high=9):
    # A deep porch with pointed jambs and an amethyst eye above the lintel.
    for u in range(-span-4,span+5):
        gap=max(0,span-abs(u))
        top=base+high+gap
        for j in range(4):
            b.box((INK,SILVER,PLUM,GLYPH)[j],x+u,top+j,z-1,x+u,top+j,z+3-j%2)
        if abs(u)<=span:
            b.box(AIR,x+u,base+1,z-3,x+u,top-1,z+3)
        else:
            b.box((Q,INK,PLUM,TILE)[abs(u)-span-1],x+u,base+1,z-1,x+u,top-1,z+2)
            if abs(u)==span+3:
                for j in (2,high-2): b.put(LAMP,x+u,base+j,z+2)
    for u in range(-3,4):
        for j in range(-3,4):
            k=abs(u)+abs(j)
            if k<=3:
                b.box((LAMP,AMETH,VIOLET,INK)[k],x+u,base+high+span+1+j,z+3,
                      x+u,base+high+span+1+j,z+4)


def arcade(b,x,z,X,Z,y=0,r=4):
    """Roofed freight passage with a clear central aisle, side parapets and open arches."""
    assert x==X or z==Z
    vertical=x==X
    for i in range((Z-z if vertical else X-x)+1):
        for j in range(-r,r+1):
            u,v=(x+j,z+i) if vertical else (x+i,z+j)
            k=abs(j)
            b.box(BRICK,u,y-1,v,u,y-1,v)
            b.put(SILVER if k==r-1 else SLATE if k else PLUM,u,y,v)
            if k<r-1: b.box(AIR,u,y+1,v,u,y+5,v)
            if k==r:
                b.put(SMOKE,u,y+1,v)
                if i%8 in (0,1):
                    b.box(TILE,u,y+1,v,u,y+6,v)
                    b.put(LAMP,u,y+4,v)
            roof=6+(r-k)//2
            b.put(INK if k==r else GLYPH if i%8==0 else MIST if k<=1 else PLUM,u,y+roof,v)
            if i%8<2: b.put(SILVER if k>1 else LAMP,u,y+roof-1,v)


def counter(b,x,y,z,n):
    for i in range(n):
        u=x+i
        b.put(GLYPH if i%3==0 else PLUM,u,y,z)
        if i in (0,n-1):
            b.put(SILVER,u,y+1,z)
            b.put(LAMP,u,y+2,z)
        else: b.put(SLATE,u,y+1,z)


def bay(b,label,hut,origin,core,barrel,sign,span=9):
    """The first block beyond the native keep-out is the bottom barrel. Never build into the hut."""
    x,_,z=barrel
    left,right=sorted((x,x+sign*(span-1)))
    front=4 if span==11 else 3
    b.reserve(label+"动力设备间",(left,1,z-front),(right,5,z+front))
    b.box(TILE,left,0,z-front,right,0,z+front)
    # A lower service canopy makes a protected inspection aisle even before the hut is installed.
    b.box(MIST,left,7,z-front,right,7,z+front)
    for zz in (z-front,z+front):
        b.box(SILVER,left,0,zz,right,0,zz)
        b.box(PLUM,left,6,zz,right,7,zz)
        for xx in (left,right):
            b.put(LAMP,xx,0,zz)
            b.put(LAMP,xx,6,zz)
        for xx in (x+sign,x+sign*(span-1)):
            b.box(GLYPH,xx,1,zz+(-1 if zz<z else 1),xx,6,zz+(-1 if zz<z else 1))
            b.put(LAMP,xx,4,zz+(-1 if zz<z else 1))
    for xx in (x+3*sign,x+6*sign):
        b.box(SILVER,xx,7,z-front,xx,7,z+front)
        b.put(LAMP,xx,6,z)
    for dist in range(3,span-1):
        b.put(CYAN,x+sign*dist,0,z+2)
        b.put(WHITE,x+sign*dist,0,z-2)
    b.device(label+"下桶","minecraft:barrel",(x,1,z),"投料",CYAN)
    b.device(label+"上桶","minecraft:barrel",(x,2,z),"收货")
    b.device(label+"转轴","create:shaft",(x+sign,1,z),"轴向 X",GOLD)
    b.device(label+"手摇曲柄","create:hand_crank",(x+2*sign,1,z),"接转轴"+("东" if sign>0 else "西")+"端",OCHRE)
    b.put(WHITE,x,0,z-1)
    b.put(CYAN,x,0,z+1)
    b.put(AMETH,x+4*sign,0,z)
    # Keep the entire protected box air in the export. After the native build, level the
    # surrounding safety margin only; never back-fill the native blueprint itself.
    sx,sz,sy=dict(shepherd=(15,17,13),dyer=(16,22,8),glassblower=(17,10,16),university=(38,38,32))[hut]
    px,py,pz=origin
    qx,qy,qz=px+sx-1,py+sy-1,pz+sz-1
    res=next(r for r in b.info["reserves"] if r["name"]=="Urban Birch "+("玻璃工坊" if hut=="glassblower" else label))
    u,k,v=res["min"]
    U,K,V=res["max"]
    assert u<=px<=qx<=U and k<=py<=qy<=K and v<=pz<=qz<=V
    apron=[[u,v,U,pz-1],[u,qz+1,U,V],[u,pz,px-1,qz],[qx+1,pz,U,qz]]
    b.ops.setdefault("huts",[]).append(dict(name=label,id="minecolonies:blockhut"+hut,
        blueprint_origin=origin,core=core,rotation=0,barrel=barrel,
        blueprint_max=[qx,qy,qz],post_fit_apron_y0_xz=apron,
        post_fit="施工盒底为Y−3。装原生小屋后仅将外围四条接驳带的空处铺至Y0，保留原生地坪、楼梯和门。",
        anchor_distance=round(sum((i-j)**2 for i,j in zip(core,barrel))**.5,3),
        room_min=[left,1,z-front],room_max=[right,5,z+front]))
    b.station(label,(x+sign,1,z+1),(x+4*sign,1,z),"从南侧蓝线投料，北侧白线卸货，走外端通道检修曲柄。")
    b.station(label+"出货",(x+sign,1,z-1),(x+3*sign,1,z-2),"从设备间外侧绕至北面开上桶。")
    b.checkpoints[label+"机侧"]=(x+4*sign,1,z)


def weaving_floor(b):
    # Keep the eight-needle sight line. The clerestory stops well short of the floating frame.
    pavilion(b,0,4,39,41,18,4,6)
    pavilion(b,0,43,40,73,20,4,7)
    pavilion(b,152,5,192,48,16,4,7)
    pavilion(b,28,116,66,155,14,7,6)
    pavilion(b,126,116,164,155,14,7,6)
    # The central plinth and in-place shuttle remain at their original deck levels.
    deck=b.section(69,0,136,123,0,160).copy()
    pavilion(b,62,123,130,166,20,8,9)
    b.section(69,0,136,123,0,160)[:]=np.where(deck,deck,b.section(69,0,136,123,0,160))
    # Paired dogleg galleries follow the worker route, leaving the great court open.
    for x,z,u in ((20,40,39),(172,45,153)):
        if x==20: arcade(b,20,39,20,46)
        arcade(b,x,70 if x==20 else z,x,136)
        arcade(b,min(x,u),136,max(x,u),136)
        b.box(AIR,x-2,1,132,x+2,5,139)
        b.box(AIR,min(x,u),1,134,max(x,u),5,138)
    for x,X in ((39,77),(115,153)):
        arcade(b,x,136,X,136)
        b.box(AIR,x,1,134,X,5,138)
    for x,z,X in ((21,37,34),(22,68,36),(156,43,175)):
        b.box(AIR,x,1,z-1,X,5,z+1)
    b.box(AIR,18,1,35,22,5,48)
    b.box(AIR,18,1,65,22,5,75)
    b.box(AIR,170,1,40,174,5,49)
    # Three sheltered native loading docks, and a visible front for the two finishing shops.
    for x,z in ((20,73),(172,48),(47,155),(145,155)):
        south_gate(b,x,z,0,3,7)
    for x in (47,145):
        b.road(x,151,x,162,r=5)
        b.box(AIR,x-2,1,133,x+2,5,150)
        for zz in (125,144):
            counter(b,x-11,1,zz,8)
            counter(b,x+4,1,zz,8)
    for x in (43,149):
        b.device("侧厅织布机","minecraft:loom",(x,1,148),"织物整理",VIOLET)
        b.station("西裁台" if x==43 else "东裁台",(x,1,149),(x+2,1,148),"由侧厅南门进入，台后通往补料廊。")
    # Shaped entrance apron and separated service lanes to the rear.
    for i in range(10):
        z=167+i
        b.box(BRICK,73+i,-2,z,119-i,0,z)
        for x in (75+i,117-i): b.put(SILVER,x,0,z)
    b.road(96,161,96,176,r=5)
    south_gate(b,96,166,0,6,11)
    b.box(AIR,92,1,122,100,8,126)
    b.box(AIR,93,1,127,99,5,139)
    b.road(96,118,96,140,r=3)
    for x in (76,116):
        b.box(AIR,x-2,1,133,x+2,4,162)
        counter(b,x-2,1,129,5)
        counter(b,x-2,1,163,5)
    for x in (20,172):
        b.box(AIR,x-2,1,129,x+2,5,138)
    for x in (67,125):
        for z in (130,158):
            b.pad(INK,x,1,z,3,3,2)
            for y in range(2,25):
                b.pad(PLUM if y in (5,18) else TILE,x,y,z,2,2,1)
                b.put(SILVER if y%7 else LAMP,x,y,z+2)
            for y in range(25,34):
                r=(34-y)//4
                b.pad(AMETH if r==0 else INK,x,y,z,r,r,min(1,r))
            b.put(LAMP,x,34,z)
    # Roof profile echoes the hanging shuttle. Two clerestories carry the yarn upward.
    for x in (81,111):
        for t in range(-8,9):
            top=37-abs(t)
            for z in range(135,156):
                m=PLUM if z in (135,155) or z%5==0 else VGLASS
                b.put(INK if abs(t)==8 else m,x+t,top,z)
                if abs(t)==8 or z in (135,155):
                    for y in range(30,top):
                        b.put(SILVER if abs(t) in (1,6) else MIST,x+t,y,z)
                if z in (135,155):
                    b.put(SILVER,x+t,top+1,z)
            b.put(AMETH if t else LAMP,x+t,top,155)
        b.box(TILE,x,38,135,x,38,155)
    for x in (44,150):
        for k in range(5):
            b.pad((TILE,PLUM,INK,AMETH,LAMP)[k],x,21+k,136,4-k,4-k,4-k)
    # Mark the south inspection lane and the two rear service platforms.
    for x in (72,120):
        for z in range(146,160):
            b.put(PLUM if z%4 else LAMP,x,0,z)
    for x in (88,104):
        b.box(MIST,x,3,145,x,3,154)
    bay(b,"牧羊人","shepherd",(8,0,15),(14,1,23),(26,1,23),1)
    bay(b,"玻璃坊","glassblower",(8,0,52),(23,1,54),(28,1,54),1)
    bay(b,"染坊","dyer",(169,0,15),(173,1,22),(165,1,22),-1)
    b.device("梭台手摇","create:hand_crank",(91,3,155),"接梭台轴南端，扫区内另装小梭",GOLD)
    b.device("梭台轴","create:shaft",(91,3,154),"轴向 Z，南接手摇",OCHRE)
    b.device("离合","create:clutch",(91,3,153),"轴向 Z，急停信号另接",GOLD)
    b.device("急停","minecraft:lever",(96,3,156),"离合急停",RED)
    b.device("持梭台","minecraft:loom",(96,3,150),"手工选纹",VIOLET)
    b.device("收布","minecraft:barrel",(105,3,150),"成品收集",WHITE)
    b.station("地面梭台",(96,3,155),(96,3,143),"南阶操作急停，检修从西侧沿北阶进入，停机后进入扫区。")
    b.station("小梭动力",(92,3,155),(91,3,144),"南阶上台向西接曲柄，北阶检修离合。")
    b.ops["notes"]+=["三处双桶为同一奇观的备选绑定点，只能启用一个。小梭及南台不冒充居民工作点。",
                     "小梭扫区与持梭台竖向相邻，运行中在平台南沿操作，北侧留检修道。"]
    b.ops["cutaways"]=[dict(name="梭台与东西裁造厅",y=5,bounds_xz=[24,113,168,176]),
                         dict(name="牧羊人和玻璃坊",y=3,bounds_xz=[0,3,42,77]),
                         dict(name="染坊",y=3,bounds_xz=[149,2,192,54])]


def lens(b,x,y,z,r,lift):
    """Circular vaulted lightwell assembled from swept ribs and violet double glazing."""
    for u in range(-r,r+1):
        for v in range(-r,r+1):
            d=hypot(u,v)
            if d>r: continue
            h=round(lift*sqrt(1-(d/r)**2))
            rib=abs(sin(8*atan2(v,u)))*d<3.4
            m=PLUM if rib else VGLASS
            if abs(d-r)<1.4 or r-4<d<=r-3: m=INK
            if r-3<d<=r-2: m=SILVER
            if d<3: m=AMETH if d>1 else LAMP
            start=round(lift*sqrt(max(0,1-((d+1.5)/r)**2)))
            b.box(m,x+u,y+start,z+v,x+u,y+h,z+v)
            if rib and d>=3: b.put(ICE if d>r-4 else SILVER,x+u,y+h+1,z+v)
    for j in range(4):
        b.pad((TILE,PLUM,AMETH,LAMP)[j],x,y+lift+j+1,z,3-j,3-j,3-j)


def research_floor(b):
    # Offset the native plan two east. The core sits three above the work barrel, 22 blocks west.
    pavilion(b,0,4,66,66,36,5,8)
    lens(b,29,45,35,17,7)
    south_gate(b,28,66,0,6,13)
    b.reserve("大学南门接驳",(19,1,56),(36,5,61))
    b.reserve("大学北门接驳",(19,1,7),(36,5,11))
    b.reserve("大学东侧上料",(49,1,38),(59,5,55))
    b.box(AIR,24,1,56,32,7,68)
    b.box(AIR,24,1,4,32,6,11)
    # Ground-level access stays outside the empty native reserve. The hut provides its own internal stairs.
    b.box(AIR,49,1,8,53,5,61)
    b.box(AIR,7,1,8,53,5,11)
    b.box(AIR,7,1,56,59,5,61)
    for z in (19,46):
        counter(b,54,1,z,7)
    # Twin wings below the existing starts of the Mobius walk.
    pavilion(b,33,127,77,173,13,7,4)
    pavilion(b,143,127,187,173,13,7,4)
    pavilion(b,73,137,147,191,14,6,5)
    for x in (55,165):
        south_gate(b,x,173,0,4,7)
        b.road(x,169,x,187,r=5)
        for z in (138,162):
            for t in (x-15,x+7):
                counter(b,t,1,z,9)
        for side in (-1,1):
            b.device("测绘台","minecraft:cartography_table",(x+side*11,1,156),"镜廊测绘与路线校对",VIOLET)
        b.station("西测绘院" if x==55 else "东测绘院",(x-10,1,156),(x+10,1,156),"侧院正门进，中央通廊横贯两排图桌，东侧可检修。")
    # A broad, low approach avoids the conspicuous V2 perimeter rectangle.
    for i in range(9):
        b.box(BRICK,76+2*i,-2,192+i,144-2*i,0,192+i)
        for x in (80+2*i,140-2*i): b.put(SILVER,x,0,192+i)
    b.road(110,183,110,200,r=5)
    south_gate(b,110,191,0,6,9)
    # The dome and raised, cantilevered eye are below the upper return and clear of the first stair.
    lens(b,110,20,173,16,10)
    for x in (81,139):
        for z in (183,):
            for i in range(27):
                r=4 if i<=4 or 16<=i<=20 else 3 if i<23 else 2
                b.pad(INK if i%5 else PLUM,x,i,z,r,r,min(2,r))
                b.put(SILVER if i%6 else LAMP,x,i,z+r)
            for i in range(27,37):
                r=(36-i)//3
                b.pad(VIOLET if r==0 else GLYPH,x,i,z,r,r,min(1,r))
            b.put(LAMP,x,37,z)
    # Sealed under-roof freight routes, with separate lanes for research and the calibration hall.
    arcade(b,28,65,28,91)
    arcade(b,28,91,55,91)
    arcade(b,55,91,55,131)
    for x in (28,55):
        b.box(AIR,x-2,1,88,x+2,5,94)
    b.box(AIR,26,1,89,57,5,93)
    b.box(AIR,53,1,91,57,5,135)
    b.box(AIR,26,1,63,30,5,91)
    for x,X in ((55,86),(134,165)):
        arcade(b,x,153,X,153)
        b.box(AIR,x,1,151,X,5,155)
    for x in (55,165):
        b.box(AIR,x-2,1,130,x+2,5,174)
    for x in (86,134):
        b.box(AIR,x-2,1,151,x+2,5,155)
    # Staff loop along the south side, separated from the raised calibration instrument.
    b.box(AIR,53,1,185,167,5,189)
    b.road(55,187,165,187)
    b.box(AIR,89,1,181,132,5,185)
    # Bore the first staircase back through the new roof and give the opening a stepped glass cover.
    for i in range(46):
        y=round(i*24/45)
        z=180-i
        b.box(AIR,92,y+1,z,94,y+5,z)
        b.box(SLATE,92,y,z,94,y,z)
        for x in (91,95):
            b.box(MIST,x,y+1,z,x,y+2,z)
            if 6<=y<=21:
                b.box(SMOKE if i%6 else SILVER,x,y+3,z,x,y+6,z)
        if 6<=y<=21:
            b.box(MIST if i%6 else PLUM,92,y+6,z,94,y+6,z)
    b.road(110,174,110,188,r=3)
    counter(b,102,1,169,6)
    counter(b,113,1,169,6)
    for x in (101,119):
        for z in (177,181):
            b.box(GLYPH,x,1,z,x,3,z)
            b.put(LAMP,x,4,z)
    # A physical plotting room beneath the lens, with two crouch-height model tables and map racks.
    for x in range(99,122):
        for z in range(142,166):
            d=round(hypot(x-110,z-154))
            if d>11: continue
            m=VIOLET if d in (5,9) else PLUM if d<5 else TILE
            if d==10 or abs(x-110)==abs(z-154): m=SILVER
            if d in (5,9) and x%4==0: m=LAMP
            b.put(m,x,0,z)
    for x in (103,117):
        for z in (147,160):
            b.pad(PLUM,x,1,z,3,2,1)
            b.pad(GLASS,x,2,z,2,1,1)
            b.put(LAMP,x,2,z)
        for z in (151,156):
            b.box(SILVER,x,1,z,x,4,z)
            b.put(AMETH,x,5,z)
    for x in (82,128):
        for z in (145,165,171):
            counter(b,x,1,z,7)
    b.device("校准制图台","minecraft:cartography_table",(110,1,175),"图纸整理 · 实际校准在大学下桶旁",VIOLET)
    b.station("双镜校准台",(110,1,176),(110,1,173),"从正门进入，在两个图桌之间绕到北侧。西南出口接实体折返阶。")
    bay(b,"大学","university",(10,-2,15),(27,4,33),(49,1,33),1,11)
    for z in (30,36):
        b.device("双镜北基座" if z==30 else "双镜南基座","minecraft:amethyst_block",(49,1,z),"沿 Z 与下桶相隔三格",AMETH)
    b.station("大学内门",(28,1,59),(28,1,9),"从大学南门向东进入设备间，东廊直通北检修门，原生大学台阶放在保护盒内。")
    b.ops["notes"]+=["大学不旋转，整图 X10–47、Y−2–29、Z15–52。预留盒内原生楼梯接至Y4，盒外为Y0。",
                     "双镜仅围绕实际绑定的下桶。大学南门经东侧室内通道进入，北门作检修出口，不另设第二个消耗点。"]
    b.ops["cutaways"]=[dict(name="测绘双翼与校准厅",y=5,bounds_xz=[29,123,191,200]),
                        dict(name="大学与双镜机室",y=3,bounds_xz=[0,0,70,70])]


def reception(b):
    # Keep the six panels, three worlds, upper walk and its sight line intact.
    pavilion(b,111,226,169,251,10,5,3,y=5)
    south_gate(b,140,251,5,5,6)
    b.box(AIR,137,6,225,143,11,229)
    b.box(GLASS,137,6,225,143,8,225)
    b.box(AIR,166,6,230,170,10,234)
    b.box(AIR,112,6,230,167,10,234)
    for x in (117,153):
        counter(b,x,6,240,10)
    # Glazed walkway with balustrades on both sides, extending to the switchback tower.
    arcade(b,169,231,234,231,5,2)
    b.box(AIR,167,6,230,235,10,232)
    for z in (229,233): b.box(MIST,169,6,z,234,7,z)
    for z in (220,224): b.box(GLASS,145,62,z,234,62,z)
    for x in (134,144): b.box(GLASS,x,62,200,x,62,219)
    b.box(GLASS,134,62,200,144,62,200)
    b.station("星轨庭接待处",(126,6,241),(158,6,241),"从南阶进入，东侧走封边观景桥至折返塔。")
    b.ops.update(section_y=9,notes=["荣誉观景厅，无生产设备、供能或工位要求。"],
                 cutaways=[dict(name="星轨庭接待厅",y=9,bounds_xz=[94,216,245,260])])


def interiors(code):
    """Project true Y sections from the saved arrays, leaving attachment volumes empty."""
    from runpy import run_path
    from zipfile import ZipFile
    r=run_path(str(Path(__file__).with_name("render.py")))
    info=json.loads((OUTPUT/(code+".json")).read_text(encoding="utf8"))
    with np.load(OUTPUT/(code+".npz"),allow_pickle=False) as data, ZipFile(r["CLIENT"]) as client:
        blocks=data["blocks"]
        materials=r["materials"](client,data["palette"].tolist())
        for cut in info["operational"]["cutaways"]:
            x,z,X,Z=cut["bounds_xz"]
            view=np.pad(blocks[:1+cut["y"]-info["ymin"],z:Z+1,x:X+1],1)
            table=r["face_table"](view,materials)
            image=r["draw"](table,"top",1320,1.5)
            image.save(OUTPUT/cut["image"],format="PNG",compress_level=4)


def needle(b,x,z,tilt):
    """Eight faceted shuttles. Keep the interior skeletal and taper the same centreline to a pin."""
    for y in range(-2,1):
        b.pad(BRICK,x,y,z,8+y,8+y,3)
    b.pad(TILE,x,0,z,7,7,3)
    for r,m in ((6,PLUM),(5,SLATE)):
        b.pad(m,x,0,z,r,r,2)
    # Clamps lock the eight spindles to the circular court without a common wall.
    for dx,dz in ((1,0),(0,1),(-1,0),(0,-1)):
        for d in (6,7,8):
            for j in (-1,0,1):
                u,v=x+dx*d+j*dz,z+dz*d+j*dx
                h=(9-d)*3-abs(j)
                b.box(TILE,u,0,v,u,h,v)
                b.put(SILVER if j else VIOLET,u,h,v)
                if j==0 and d==7: b.put(LAMP,u,h+1,v)
    for y in range(127):
        cx=x+round(tilt[0]*y/126)
        cz=z+round(tilt[1]*y/126)
        r=round(float(np.interp(y,[0,35,80,126],[5,4,2,0])))
        n=max(1,r//2) if r>=2 else 0
        for u in range(-r,r+1):
            for v in range(-r,r+1):
                t=max(abs(u),abs(v))
                if abs(u)+abs(v)>2*r-n:
                    continue
                edge=t==r or abs(u)+abs(v)==2*r-n
                if not edge and not (-1<=u<=0 and -1<=v<=0):
                    continue
                color=INK
                if edge and r:
                    if abs(u)+abs(v)==2*r-n: color=SLATE
                    elif min(abs(u),abs(v))==0 and 4<y<104:
                        color=VIOLET if y%24 not in (1,2) else AMETH
                    if y in (2,21,35,65,81,103): color=PLUM
                    if y in (3,36,82,104): color=SILVER
                    if y in (4,37,83) and min(abs(u),abs(v))==0: color=LAMP
                b.put(color,cx+u,y,cz+v)
        if y in (7,34,64,80):
            b.pad(GLYPH,cx,y,cz,r+1,r+1,max(1,n+1))
        if y>=122: b.put(LAMP if y==123 else Q if y==126 else AMETH,cx,y,cz)
    return (cx,126,cz)


def loom():
    b=Build("W19","虚空织机",193,177,-5,127,96,[24,389])
    b.hut("Urban Birch 牧羊人",(5,-2,12),(25,14,34),(26,1,23))
    b.hut("Urban Birch 染坊",(166,-2,12),(187,9,39),(165,1,22))
    b.hut("Urban Birch 玻璃工坊",(5,-2,49),(27,17,64),(28,1,54))
    b.reserve("小梭扫区",(87,4,146),(105,8,154))
    for name,x,z in (("手摇离合",91,155),("急停",96,156),("持梭台",96,150),("收布",105,150)):
        b.reserve(name,(x,3,z),(x,4,z))
        b.checkpoints[name]=(x,3,z)
    b.road(96,28,96,141,r=4)
    b.road(96,159,96,176,r=5)
    for x in (77,115):
        b.road(x,133,x,172)
    # Open courtyard dial, inset only at ground level.
    for u in range(-53,54):
        for v in range(-53,54):
            r=hypot(u,v)
            if 40<=r<=44 or 16<=r<=21 or r<11:
                m=SLATE if r>41 else PLUM
                if 43<r or 19<r<20 or 9<r<10: m=SILVER
                if abs(u)==abs(v) or (min(abs(u),abs(v))==0 and r>9): m=LAMP
                b.put(m,96+u,0,80+v)
    for x,z,dx,dz,ay in [(49,42,3,2,102),(49,72,4,0,76),(49,102,3,-2,51),(72,28,2,3,102),
                          (121,28,-2,3,102),(143,42,-3,2,102),(143,72,-4,0,76),(143,102,-3,-2,51)]:
        tip=needle(b,x,z,(dx,dz))
        ax=(65 if x<96 else 127) if z!=28 else x
        b.line(GLASS,tip,(ax,ay,80))
        b.line(MIST,tip,(ax,ay,77 if z<80 else 83))
    # The five-wide perimeter has a recessed core, chamfered caps and repeated spindle teeth.
    for x in range(63,130):
        for y in range(50,104):
            edge=min(x-63,129-x,y-50,103-y)
            if edge>=5: continue
            b.box((INK,TILE,PLUM,TILE,INK)[edge],x,y,78,x,y,82)
            for z in (77,83):
                t=x-96 if edge in (y-50,103-y) else y-76
                c=(SILVER,INK,VIOLET,INK,Q)[edge]
                if edge==2 and t%6==0: c=LAMP if t%12==0 else AMETH
                if edge in (1,3) and t%6==0: c=GLYPH
                b.put(c,x,y,z)
    for x in (65,127):
        for y in (52,101):
            for i in range(-4,5):
                for j in range(-4,5):
                    k=abs(i)+abs(j)
                    if k<=4 and not (68<=x+i<=124 and 55<=y+j<=98):
                        b.box((GOLD,LAMP,AMETH,PLUM,TILE)[k],x+i,y+j,77,x+i,y+j,83)
    for x in range(72,125,6):
        b.line(MIST,(x,54,79),(x,99,79))
        for s,y in ((1,103),(-1,50)):
            for i in range(1,4):
                b.box((TILE,SILVER,AMETH)[i-1],x-1+i//2,y+i*s,79,x+1-i//2,y+i*s,81)
    for x in (63,129):
        side=1 if x>96 else -1
        for y in (58,76,95):
            for i in range(8):
                h=3-i//2
                u=x+side*i
                b.box(TILE,u,y-h,78,u,y+h,82)
                b.box(LAMP if i==6 else PLUM,u,y,78,u,y,82)
                b.put(SILVER,u,y+h,83)
                b.put(SILVER,u,y-h,83)
    for i in range(-2,3):
        b.line((VGLASS,PLUM,VIOLET,PLUM,VGLASS)[i+2],(68,61+i*3,81),(96,76+i*3,81),(124,91+i*3,81))
    for p in [[(70,4,144),(69,36,119),(68,69,96),(79,76,83)],
              [(119,76,83),(121,41,118),(122,7,138),(105,3,150)]]:
        for i,(x,y,z) in enumerate(trace(*p)):
            b.put(LAMP if i%18==0 else GLASS,x,y,z)
            b.put(VIOLET if i%5 else AMETH,x+1,y,z)
    # Platform: double stepped perimeter, walkable central machine bed, two ends left open for access.
    for y in range(3):
        b.pad((BRICK,PLUM,TILE)[y],96,y,150,14,8,3)
    for x in (82,110):
        b.box(Q,x,2,145,x,2,155)
        b.box(SMOKE,x,3,145,x,4,155)
        for z in (145,150,155):
            b.box(GLYPH,x,3,z,x,5,z)
            b.put(LAMP,x,6,z)
    for x in range(85,108):
        for z in (143,145,155,157):
            b.put(SILVER if z in (143,157) else VIOLET,x,2,z)
        if abs(x-96)>4:
            b.put(MIST,x,3,158)
    for z in (141,159):
        b.box(BRICK,91,0,z,101,1,z)
        b.box(ICE,92,1,z,100,1,z)
    for z in (140,160):
        b.box(SILVER,91,0,z,101,0,z)
    for x in (86,106):
        for z in (145,155):
            b.box(TILE,x,3,z,x,6,z)
            b.put(AMETH,x,7,z)
    for x in (70,122):
        b.pad(TILE,x,0,144 if x==70 else 138,4,4,2)
        for y in range(1,4 if x==70 else 7):
            b.pad(SILVER if y==2 else GLYPH,x,y,144 if x==70 else 138,1,1)
    # Low spool housings face the empty moving shuttle. The west feed crosses above the service path.
    b.line(GLASS,(70,4,144),(73,7,144),(81,7,144),(86,5,145))
    b.line(VIOLET,(70,5,144),(73,8,144),(81,8,144),(86,6,145))
    for x in (83,109):
        for z in (147,153):
            b.box(SILVER,x-1,3,z,x+1,6,z)
            b.box(INK,x-1,7,z,x+1,7,z)
            b.put(LAMP,x,8,z)
        for z in range(148,153):
            b.box(VIOLET if z%2 else PLUM,x-1,4,z,x+1,6,z)
            b.put(MAG,x,7,z)
    for x in (85,106):
        for y in range(4,8):
            b.box(PLUM,x,y,141,x+1,y,142)
        b.box(SILVER,x,8,141,x+1,8,142)
    for x in (87,105):
        b.line(MIST,(x,8,142),(x,14,133),(x,21,126),(x,50,82))
    weaving_floor(b)
    b.checkpoints["北织框庭"]=(96,1,80)
    b.info["notes"]=["八塔截面依中心坐标放样，外侧塔脚跨出 C01 示意框，仍在总外框内。",
                     "织框中洞只保留细经、五道纬纱。活动梭、手摇机构及职业屋均后挂。"]
    return b


def ribbon(b,points,style):
    """Closest-point sweep in XZ. The exterior cladding twists, the stair treads do not."""
    best={}
    length=0
    for (x,y,z),(X,Y,Z) in zip(points,points[1:]):
        dx,dz=X-x,Z-z
        span=hypot(dx,dz)
        for u in range(min(x,X)-6,max(x,X)+7):
            for v in range(min(z,Z)-6,max(z,Z)+7):
                t=min(1,max(0,((u-x)*dx+(v-z)*dz)/(span*span)))
                ux,uz=u-x-t*dx,v-z-t*dz
                dist=hypot(ux,uz)
                if dist>6.01 or ((u,v) in best and best[u,v][0]<=dist):
                    continue
                lateral=(ux*dz-uz*dx)/span
                best[u,v]=(dist,lateral,length+t*span,min(133,round(y+(Y-y)*t)))
        length+=span
    # The added high return uses the two original end segments as tangents. Only re-cut
    # a short overlap at the former end caps, preserving both shells at the low crossing.
    crown=style==2
    def run(a,c): return hypot(a[0]-c[0],a[2]-c[2])
    start=run(points[0],points[1])-8 if crown else 0
    stop=length-run(points[-1],points[-2])+8 if crown else length
    interior=set()
    for (x,z),(dist,s,s0,cy) in best.items():
        if not start<=s0<=stop: continue
        if dist<=4.05:
            interior.add((x,cy-1,z))
            if crown: b.box(AIR,x,cy-1,z,x,cy+2,z)
        # Each rim is a pair of contrasting continuous bands; narrow windows occupy alternate bays.
        station=round(s0)
        fin=station%12 in (0,1)
        spin=(1 if style==0 else -1)*pi*((station//4)*4-start)/(stop-start)
        for h in range(-3,4):
            if dist<=4.05 and -2<h<=2: continue
            angle=atan2(h/3,s/6)+spin
            m=INK if sin(angle)<0 else (PLUM if style else GRAY)
            if abs(sin(angle))<.24: m=SILVER if cos(angle)>0 else VIOLET
            if h==-2 and dist<4.1:
                m=TILE if abs(s)<2.8 else SILVER
                if abs(s)<.55: m=LAMP if station%12==6 else PLUM
            if h==3 and dist<1.65 and not fin: m=MIST if style else VGLASS
            if dist>4.05 and -1<=h<=1 and 3<=station%12<=9:
                m=VGLASS if style else MIST
            if fin:
                if dist>5 or abs(h)==3: m=GLYPH if station%12==0 else SILVER
                if h==0 and dist>5: m=LAMP
            if station>length-0.1 and dist>4: m=VGLASS if abs(h)<2 else Q
            b.put(m,x,cy+h,z)
    # Opposite exterior ribs rotate around the upright walking tube.
    for sign in (-1,1):
        lip=[]
        travelled=0
        for (x,y,z),(X,Y,Z) in zip(points,points[1:]):
            dx,dz=X-x,Z-z
            span=hypot(dx,dz)
            for i in range(round(span)+1):
                t=i/round(span)
                s=travelled+t*span
                if not start<=s<=stop: continue
                a=pi*(s-start)/(stop-start)*(1 if style==0 else -1)
                f=sign/max(abs(cos(a)),abs(sin(a)))
                d=6.6*cos(a)*f
                lip.append((round(x+dx*t+d*dz/span),min(136,round(y+(Y-y)*t+4*sin(a)*f)),
                            round(z+dz*t-d*dx/span)))
            travelled+=span
        for n,(x,y,z) in enumerate(trace(*lip)):
            if not 1<=x<=219 or not 1<=z<=199: continue
            for u,v in ((x,z),(x-1,z),(x+1,z),(x,z-1),(x,z+1)):
                nearby=best.get((u,v))
                if nearby is not None and nearby[0]<4.1 and -2<y-nearby[3]<=2: continue
                if (u,v)==(x,z): m=LAMP if n%16==0 else Q
                else: m=PLUM if (sign==1)==style else VIOLET
                b.put(m,u,y,v)
    if not crown:
        for n,(x,y,z) in enumerate(points[1:],1):
            b.checkpoints[("乙" if style else "甲")+"带廊"+str(n)]=(x,min(133,y)-1,z)
    else:
        b.checkpoints["合环高廊"]=(106,127,144)
    return interior


def gallery(b,x,z,X,Z,y):
    """Deck with a shadow fascia and silver nosing."""
    b.box(TILE,x,y-1,z,X,y,Z)
    for u in (x,X):
        b.box(SILVER,u,y,z,u,y,Z)
    for v in (z,Z):
        b.box(SILVER,x,y,v,X,y,v)
    for u in range(x+2,X,6):
        b.put(LAMP,u,y,z)


def hall(b,mirror):
    x=119 if mirror else 70
    y=48 if mirror else 24
    X=x+31
    gallery(b,x,90,X,126,y)
    # The upper classroom sits directly on the B sweep. Leave its underside clear.
    if not mirror:
        for k in range(2,10):
            r=15-k
            b.pad((INK,PLUM,SLATE,TILE)[k%4],x+15,y-k,108,r,r+2,3)
        for k in range(5):
            b.pad((INK,VIOLET,SILVER,AMETH,LAMP)[k],x+15,y-10-k,108,4-k,4-k,min(4-k,2))
    # Inverted tiles, raised piers, a black cornice and a light monitor roof.
    for u in range(x+1,X):
        for z in range(91,126):
            m=(ICE,INK)[((u-x)//3+(z-90)//3+mirror)%2]
            if min(u-x,X-u,z-90,126-z) in (1,5): m=PLUM
            b.put(m,u,y,z)
    for j in range(1,12):
        m=PLUM if j in (1,8) else INK if j in (9,11) else SILVER if j==10 else MIST
        for u in (x,X): b.box(m,u,y+j,90,u,y+j,126)
        for v in (90,126): b.box(m,x,y+j,v,X,y+j,v)
    for u in (x,x+5,x+11,x+20,x+26,X):
        for v in (90,126):
            b.box(TILE,u,y+1,v,u,y+9,v)
            b.put(LAMP,u,y+8,v)
    for u in (x,X):
        for v in range(90,127,6):
            b.box(TILE,u,y+1,v,u,y+10,v)
            b.put(LAMP,u,y+2,v)
            if v<126:
                for j in range(1,5):
                    b.put(SILVER,u,y+2+j,v+min(j,6-j))
    for k,m in enumerate((TILE,PLUM,SILVER,SMOKE,VGLASS)):
        j=y+9+min(2,k)
        # The last aperture is filled by a skylight, all previous courses are rings.
        for u in (x+k,X-k):
            b.box(m,u,j,90+k,u,j,126-k)
        for v in (90+k,126-k):
            b.box(m,x+k,j,v,X-k,j,v)
    b.box(MIST,x+5,y+11,95,X-5,y+11,121)
    for v in range(95,122,6): b.box(TILE,x+5,y+11,v,X-5,y+11,v)
    for u in (x+5,x+15,X-5): b.box(SILVER,u,y+11,95,u,y+11,121)
    for dx in range(-10,11):
        for dz in range(-9,10):
            r=abs(dx)+abs(dz)
            if r<=9:
                b.put((LAMP,AMETH,INK,VIOLET,MIST,SILVER,PLUM,TILE,GLYPH,Q)[r],x+15+dx,y+11,108+dz)
    # Paired lecture benches and a hanging shulker-eye motif over the lectern.
    for dz in (99,105,111,117):
        for u in (x+6,x+17):
            b.box(PLUM,u,y+1,dz,u+7,y+1,dz+1)
            b.box(GLYPH,u,y+2,dz+1,u+7,y+2,dz+1)
            b.put(Q,u+3,y+2,dz)
    for k in range(5):
        for side in (-1,1):
            b.box(AMETH if k==3 else TILE,x+15-k,y+5+side*(4-k),91,x+16+k,y+5+side*(4-k),91)
    b.box(LAMP,x+15,y+5,91,x+16,y+5,91)
    door=121 if mirror else 99
    for side in (-1,1):
        b.box(Q,door+2*side,y+1,114,door+2*side,y+6,114)
    b.box(GLYPH,door-2,y+6,114,door+2,y+6,114)
    b.box(AIR,door-1,y+1,114,door+1,y+5,126)
    b.checkpoints["镜像教室"+("乙" if mirror else "甲")]=(door,y+1,111)
    # Offset real pedestrian entry and future portal site share a safe floor.
    gx=120 if mirror else 100
    gallery(b,gx-5,127,gx+5,134,y)
    for side in (-1,1):
        b.box(INK,gx+side*4,y+1,128,gx+side*4,y+7,128)
        b.box(Q,gx+side*3,y+1,128,gx+side*3,y+6,128)
        b.put(LAMP,gx+side*3,y+5,128)
    b.box(PLUM,gx-4,y+7,128,gx+4,y+7,128)
    b.box(AMETH,gx-3,y+6,128,gx+3,y+6,128)
    b.reserve("固定门"+("B" if mirror else "A"),(gx-2,y+1,128),(gx+2,y+5,128))
    b.reserve("安全落台"+("B" if mirror else "A"),(gx-2,y+1,130),(gx+2,y+4,134))
    b.checkpoints["南落台"+("乙" if mirror else "甲")]=(gx,y+1,132)


def palace():
    b=Build("W20","莫比乌斯宫",221,201,-6,136,110,[237,389])
    b.hut("Urban Birch 大学",(5,-2,12),(48,33,55),(49,1,33))
    b.road(55,187,165,187)
    for x in (55,165):
        b.road(x,133,x,189)
    b.road(55,153,165,153)
    b.road(110,168,110,200,r=4)
    b.road(93,169,93,189)
    b.road(93,184,110,184)
    b.reserve("玩家校准台",(110,1,175),(110,3,175))
    b.checkpoints["研究台"]=(110,1,175)
    b.checkpoints["居民背环"]=(55,1,152)
    for x in (84,136):
        for z in (141,175):
            b.pad(TILE,x,0,z,6,6,3)
            for y in range(1,24):
                r=3 if y<=3 or y>20 else 2
                b.pad(TILE if y%7 else PLUM,x,y,z,r,r,2)
                for s in (-1,1):
                    b.put(SILVER,x+r*s,y,z)
                    b.put(LAMP if y%7==0 else VIOLET,x,y,z+s*r)
    a=[(58,25,140),(65,48,92),(105,72,54),(150,95,65),(164,116,110),(137,135,142)]
    c=[(158,24,145),(145,45,100),(106,34,61),(72,65,45),(53,91,82),(78,116,128)]
    west=ribbon(b,a,0)
    east=ribbon(b,c,1)
    link=c[-2:]+[(84,119,135),(94,123,140),(106,128,144),(121,132,146),(130,133,145)]+a[-1:-3:-1]
    crown=ribbon(b,link,2)
    # Three independent 45-block runs with 24 risers. The middle landing also bypasses the third run.
    for i,x in enumerate((93,109,127)):
        for k in range(46):
            z=135+k if i==1 else 180-k
            y=24*i+round(24*k/45)
            b.box(BRICK,x-2,y-2,z,x+2,y,z)
            b.box(SLATE,x-1,y,z,x+1,y,z)
            if k%4==0: b.put(SILVER,x,y,z)
            for s in (-1,1):
                b.put(PLUM,x+s*2,y-1,z)
                b.put(SMOKE,x+s*2,y+1,z)
                if k%6==0:
                    b.put(LAMP,x+s*2,y,z)
                    b.put(GLYPH,x+s*2,y+1,z)
        b.checkpoints["折返阶"+str(i+1)]=(x,24*(i+1)+1,180 if i==1 else 135)
    gallery(b,90,129,112,134,24)
    gallery(b,106,181,130,186,48)
    gallery(b,116,130,122,181,48)
    gallery(b,106,126,130,134,72)
    for x in (116,122): b.box(SMOKE,x,49,135,x,49,180)
    for x in (106,130):
        b.box(MIST,x,49,181,x,49,186)
        b.box(MIST,x,73,126,x,73,134)
    b.box(MIST,106,73,126,130,73,126)
    b.box(SMOKE,106,49,186,130,49,186)
    b.box(SMOKE,106,73,134,124,73,134)
    for start,end in ((90,90),(96,106),(112,112)): b.box(SMOKE,start,25,134,end,25,134)
    b.box(SMOKE,112,49,181,115,49,181)
    b.box(SMOKE,123,49,181,124,49,181)
    b.put(SMOKE,130,49,181)
    # Tie both lower gallery mouths to the first landing without piercing the mirror rooms.
    gallery(b,67,130,94,134,24)
    gallery(b,111,130,150,134,24)
    for a,c in ((67,89),(113,150)):
        for z in (130,134):
            b.box(MIST,a,25,z,c,25,z)
    for x,z,left in ((59,138,True),(157,141,False)):
        u,v=(65,69) if left else (148,152)
        gallery(b,u,130,v,z+2,24)
        x0,x1=(x-1,v) if left else (u,x+1)
        gallery(b,x0,z-2,x1,z+2,24)
        b.box(AIR,x0,25,z-2,x1,28,z+2)
        b.box(AIR,u,25,131,v,28,z+2)
        b.checkpoints["带廊口"+("西" if left else "东")]=(x,25,z)
    for x in (84,136):
        b.box(TILE,x-2,22,133,x+2,23,175)
        b.box(PLUM,x-1,21,141,x+1,21,175)
        b.box(TILE,x-2,24,171,x+2,26,175)
        b.pad(SILVER,x,27,173,2,2,1)
        b.put(LAMP,x,28,173)
    for flip in (False,True): hall(b,flip)
    # Physical folding gallery below the suspended landings, open to the service road.
    for x in (84,136):
        for z in (141,175):
            for side in (-1,1):
                for k in range(3,14):
                    v=z+(k if z==141 else -k)
                    h=11+round(10*sqrt(1-((13-k)/11)**2))
                    b.box(TILE,x+side*2,h,v,x+side*2,21,v)
                    b.put(SILVER,x+side*2,h,v)
            for y in range(24,31):
                r=(32-y)//3
                b.pad(PLUM if y%2 else GLYPH,x,y,z,r,r,min(1,r))
            b.put(LAMP,x,31,z)
    for u in range(90,131):
        for v in range(158,185):
            d=round(hypot((u-110)*.65,v-172))
            m=PLUM if d in (4,9,11) else SILVER if d in (5,12) else TILE
            if d<13 and not b.a[-b.low+1,v,u]:
                b.put(LAMP if d==9 and u%7==0 else m,u,0,v)
    for x in (99,121):
        for y in range(1,8):
            b.pad(TILE if y in (1,6) else PLUM,x,y,176,1,1,1)
        b.put(LAMP,x,8,176)
    for z in (142,154,166,178):
        for x in (116,122):
            b.box(TILE,x,47,z,x,53,z)
            b.put(Q,x,52,z)
        b.box(PLUM,116,53,z,122,53,z)
        b.put(LAMP,119,53,z)
    b.box(MIST,115,49,127,115,49,134)
    # Separate walk-in entrances remain usable even if both future portal apertures are solid.
    for x,y in ((93,24),(127,48)):
        gallery(b,x-2,127,x+2,134,y)
        b.box(AIR,x-1,y+1,125,x+1,y+4,134)
        b.box(Q,x-1,y+5,126,x+1,y+5,126)
        for sign in (-1,1):
            b.box(GLYPH,x+sign*2,y+1,126,x+sign*2,y+5,126)
            b.put(LAMP,x+sign*2,y+4,126)
            b.box(MIST,x+sign*2,y+1,127,x+sign*2,y+1,129)
    b.box(AIR,124,49,130,126,52,133)
    b.box(MIST,123,49,134,129,49,134)
    b.box(MIST,129,49,129,129,49,134)
    b.box(MIST,91,25,130,91,25,130)
    # Entry to the high lookout has its own silhouette, an open double arch in a solid sill.
    for x in (108,122):
        b.box(TILE,x,73,127,x,78,128)
        b.box(PLUM,x,73,132,x,78,133)
        for k in range(6):
            dx=k if x==108 else -k
            b.box(SILVER,x+dx,78+k//2,127,x+dx,79+k//2,128)
            b.box(INK,x+dx,78+k//2,132,x+dx,79+k//2,133)
    b.box(GLYPH,114,81,127,116,81,133)
    b.put(LAMP,115,80,130)
    research_floor(b)
    # Prove all three parts independently, disallowing a detour onto the roof or via the lower deck.
    west_start=b.checkpoints["带廊口西"]
    east_start=b.checkpoints["带廊口东"]
    west_end=b.checkpoints["甲带廊5"]
    east_end=b.checkpoints["乙带廊5"]
    b.verify_routes(west_start,{"甲带廊高点":west_end},west)
    b.verify_routes(east_start,{"乙带廊高点":east_end},east)
    b.verify_routes(east_end,{"合环高廊":b.checkpoints["合环高廊"],"甲带廊高点":west_end},crown)
    b.verify_routes(west_start,{"双廊底部连接":east_start},
                    {(x,25,z) for z in range(129,144) for x in range(57,160)})
    for x,y in ((100,24),(120,48)):
        b.box(INK,x-2,y+1,128,x+2,y+5,128)
    b.verify_routes(goals={k:p for k,p in b.checkpoints.items() if k.startswith("镜像教室")})
    for x,y in ((100,24),(120,48)):
        b.box(AIR,x-2,y+1,128,x+2,y+5,128)
    b.info["notes"]=["带廊内部台阶保持水平。甲廊最高段中心收至133，顶皮止于136。",
                     "原稿两条中心线的高端另用弧形实廊接通，24层底廊闭环。四段限定范围内独立检查通路。",
                     "三折阶连接24、48、72层。甲乙室各有独立实体旁门，封住两道传送门后仍可步行抵达。",
                     "大学核心建议放在本地 (27,4,33)，下桶 (49,1,33)，需核对研究员实际到岗位置。"]
    return b


def plates(b):
    # Local array axes are inward depth, V, U. All six faces use the same 160 x 160 cutter.
    specs=[
        ("西",(25,63,47,29,222,206),(2,0,1),1),
        ("东",(251,39,52,255,198,211),(2,0,1),-1),
        ("北",(60,56,15,219,215,19),(1,0,2),1),
        ("南",(61,30,241,220,189,245),(1,0,2),-1),
        ("顶",(60,240,50,219,244,209),(0,1,2),-1),
        ("底",(65,19,46,224,23,205),(0,1,2),1)]
    v,u=np.indices((160,160))
    x,y=abs(u-79.5),abs(v-79.5)
    p,q=np.maximum(x,y),np.minimum(x,y)
    edge=79.5-p
    diag=p-q
    cut=((x>=62)&(y>=62))|((u>=58)&(u<=102)&(v>=58)&(v<=102))|(diag<=3)
    cut |= ((abs(p-56)<5)&(q>11)&(q<41))|((abs(p-36)+q*.6<6)&(q<9))|((abs(p-39)+abs(q-21))<5)
    for a,c in ((12,80),(147,80),(80,12),(80,147)):
        cut |= (abs(u-a)+abs(v-c)<=1)
    assert cut.sum()==7680,cut.sum()
    # The lips are three stepped, displaced plates, each with a recessed black groove.
    trim=cut.copy()
    rim=[]
    for _ in range(3):
        wider=trim.copy()
        wider[1:] |= trim[:-1]
        wider[:-1] |= trim[1:]
        wider[:,1:] |= trim[:,:-1]
        wider[:,:-1] |= trim[:,1:]
        rim.append(wider & ~trim)
        trim=wider
    for n,(name,box,axes,step) in enumerate(specs):
        a=b.section(*box).transpose(axes)[::step]
        assert a.shape==(5,160,160)
        local=(u if n%2 else v)
        seam=local+np.where((u if n%2==0 else v)>79,4,-4)
        split=np.minimum(abs(seam-51),abs(seam-108))
        deck=np.select([seam<51,seam<108],[1 if n%2 else 0,0 if n%2 else 1],default=1)
        lip=np.where((edge<8)|(diag<9)|(p<28),0,deck)
        lip=np.where((split<2)&(edge>=8),2,lip)
        motif=np.abs(p-66)+abs(q-31)
        for k in range(5):
            panel=np.full((160,160),TILE,dtype=np.uint8)
            front=lip==k
            panel[(edge<8)|(diag<9)]=INK
            panel[edge==2]=SLATE
            panel[(edge==5)&(q<56)]=PLUM
            panel[(edge==7)&(q<58)]=SILVER
            panel[(diag==8)&(p>=28)]=VIOLET
            panel[(p<29)&(p>24)]=PLUM
            panel[(p==27.5)&(q<22)]=VIOLET
            panel[(split<2)&(edge>=8)]=INK
            if k<3 or k==4:
                panel[front&(edge>8)&(diag>9)&(p>=30)&(split>=2)]=GRAY if n%2 else SLATE
                panel[(q<3)&(p>=43)&(p<62)]=PLUM
                panel[(q<1)&(p>=45)&(p<61)]=AMETH
                panel[rim[2]]=PLUM
                panel[rim[1]]=INK
                panel[rim[0]]=VIOLET if k==4 else SILVER
                panel[(diag==4)&(p>=28)]=LILAC
                panel[(edge==1)&(q<61)&(q%12<2)]=GLYPH
                panel[(motif<=6)]=INK
                panel[motif==4]=MAG
                panel[motif==2]=AMETH
                panel[motif<=1]=LAMP
                for t in (13,25,39,53):
                    panel[(abs(q-t)<1)&(p==74.5)]=LAMP
                panel[(diag==6)&(p%11<1)&(p>=30)]=LAMP
                panel[(p==25.5)&(q<1)]=GOLD
            a[k]=np.where((lip>k)|cut,AIR,panel)
        assert int((a==0).all(axis=0).sum())==7680
        b.info.setdefault("shells",[]).append(dict(face=name,min=box[:3],max=box[3:],open_cells=7680,
                                                  open_ratio=0.3,blocks=int(np.count_nonzero(a))))


def inner_edges(b):
    # Chamfer the twelve ribs six blocks before each corner. No inner faces are filled.
    bounds=((72,208),(61,198),(61,198))
    for axis in range(3):
        j,k=[i for i in range(3) if i!=axis]
        start,stop=bounds[axis]
        for side1 in (0,1):
            for side2 in (0,1):
                xyz=[0,0,0]
                xyz[j]=bounds[j][side1]+1-2*side1
                xyz[k]=bounds[k][side2]+1-2*side2
                for t in range(start+6,stop-5):
                    if (axis,side1,side2)==(0,0,1) and 134<=t<=145:
                        continue
                    xyz[axis]=t
                    for r in (-1,0,1):
                        for s in (-1,0,1):
                            p=xyz.copy()
                            p[j]+=r
                            p[k]+=s
                            m=(MIST if abs(r)+abs(s)==1 else PLUM) if r or s else TILE
                            if (t-start)%24 in (0,1): m=AMETH if r*s else LAMP
                            b.put(m,*p)
                for end in (0,1):
                    p=xyz.copy()
                    p[axis]=bounds[axis][end]+(6 if end==0 else -6)
                    q=p.copy()
                    q[j]+=5 if side1==0 else -5
                    q[k]+=5 if side2==0 else -5
                    for a,c,d in trace(tuple(p),tuple(q)):
                        b.box(VIOLET,a-1,c-1,d-1,a+1,c+1,d+1)
                    b.put(LAMP,*q)
    for i,(x,y,z) in enumerate([(91,178,174),(176,85,182),(191,126,75),(112,154,76),
                               (120,90,177),(190,177,155),(89,133,145),(158,181,99),
                               (104,80,164),(169,105,150),(138,167,188),(81,158,95)]):
        r=2+i%3
        b.box(GLASS,x-r,y,z,x+r,y,z)
        b.box(GLASS,x,y-r-1,z,x,y+r+1,z)
        b.box(MIST,x,y,z-1,x,y,z+1)
        b.put(LAMP,x,y,z)


def worlds(b):
    # A tilted cut through the back of each moon exposes bands of crust around a hollow core.
    moons=[(105,105,100,20,20,20),(167,154,115,29,27,29),(132,127,166,24,17,20)]
    for i,(x,y,z,rx,ry,rz) in enumerate(moons):
        v,w,u=np.ogrid[-ry:ry+1,-rz:rz+1,-rx:rx+1]
        outer=(u/rx)**2+(v/ry)**2+(w/rz)**2
        inside=(u/(rx-2))**2+(v/(ry-2))**2+(w/(rz-2))**2
        tilt=[w-.52*u+.22*v,w+.38*u-.32*v,w+.75*v+.2*u][i]
        shell=(outer<=1)&(inside>1)&(tilt>=0)
        surface=b.section(x-rx,y-ry,z-rz,x+rx,y+ry,z+rz)
        lat=v+2*np.sin(u*.4+w*.27)
        coast=np.cos(u*.34+w*.11)+np.sin(v*.36+w*.2)+.6*np.sin((u+v)*.23)
        if i==0:
            vein=abs(np.sin(.21*u+.06*v)+.6*np.sin(.44*v+.13*w)+.35*np.cos(.36*w))
            colors=np.select([vein<.06,vein<.17,coast>.7,coast<-.6],[LAMP,OCHRE,RED,EARTH],default=ORANGE)
        elif i==1:
            colors=np.select([abs(lat)>22,coast>1.35,coast>.8,coast>.64,coast>.37,coast<-.6],
                             [ICE,GREEN,LIME,CREAM,CYAN,NAVY],default=BLUE)
        else:
            colors=np.select([lat>9,coast>1.25,coast>.45,lat< -7,coast<-.7],
                             [LILAC,AMETH,MAG,TILE,VIOLET],default=PLUM)
        surface[shell]=np.where(tilt<1.3,GLASS,colors)[shell]
        # Stepped terrain on the cut plane and tiny, raised geological features on the facing side.
        for u0 in range(-rx+1,rx):
            for w0 in range(-rz+1,rz):
                d=1-(u0/rx)**2-(w0/rz)**2
                if d<=0: continue
                cap=int(ry*sqrt(d))
                ht=int(1.35*sin(u0*.45)+1.6*cos(w0*.34))
                if abs(ht)<cap and w0<=0 and d>.10:
                    m=[RED,TEAL,PLUM][i]
                    b.put(m,x+u0,y+ht,z+w0)
                    b.put([ORANGE,CYAN,MAG][i],x+u0,y+ht+1,z+w0)
                if i==2 and 3<cap<14 and 1<w0<17 and d>.16 and ht>0:
                    for h in range(1,ht+2): b.put(LILAC if h>ht else MAG,x+u0,y+cap+h,z+w0)
        if i==1:
            for j in (0,1,2):
                for a in np.linspace(.22+j*2,1.36+j*2,35):
                    b.put(GLASS,round(x+31*cos(a)),round(y+6*j-6+2*sin(5*a)),round(z+31*sin(a)))
    # Three fine orbit lines. Skip points that intersect any world or an earlier orbit.
    for i,(x,y,z,rx,ry,rz) in enumerate(moons):
        a=(.48,-.66,1.0)[i]
        for n,t in enumerate(np.linspace(0,2*pi,500,endpoint=False)):
            u=round(x+(rx+6)*cos(t))
            v=round(y+(rx+5)*sin(t)*sin(a))
            w=round(z+(rx+5)*sin(t)*cos(a))
            if any(((u-p)/(r+1))**2+((v-q)/(s+1))**2+((w-h)/(k+1))**2<1 for p,q,h,r,s,k in moons):
                continue
            if b.a[v-b.low,w,u]==0:
                b.put(LAMP if n%62<=2 else (ICE,SKY,VGLASS)[i],u,v,w)


def observatory(b):
    # South terrace: hollow undercroft, radial stone inlays and a thirteen-wide approach.
    for j in range(5):
        for z in (225,254):
            b.box(PLUM if j==3 else BRICK,96,j,z,184,j,z)
        for x in (96,184):
            b.box(SILVER if j==3 else BRICK,x,j,225,x,j,254)
    for x in range(100,185,10):
        b.box(TILE,x,0,226,x+1,4,253)
    gallery(b,96,225,184,254,5)
    for x in range(97,184):
        for z in range(226,254):
            d=hypot(x-140,(z-250)*1.6)
            r=round(d)
            m=SLATE if (r//8)%2 else TILE
            if r in (7,18,30,40): m=SILVER
            if r in (9,31): m=PLUM
            if abs(x-140)<=1 or abs(abs(x-140)-abs(z-250))==0: m=VIOLET
            if r in (7,18,30,40) and abs(x-140)%7==0: m=LAMP
            b.put(m,x,5,z)
    for x in (96,184): b.box(MIST,x,6,225,x,6,254)
    for x in range(96,185):
        b.put(MIST,x,6,225)
        if abs(x-140)>6: b.put(MIST,x,6,254)
        if (x-96)%8==0:
            for z in (225,254):
                if z==254 and abs(x-140)<7: continue
                b.put(GLYPH,x,6,z)
                b.put(LAMP,x,7,z)
    for z in range(255,261):
        y=max(0,259-z)
        b.box(BRICK,134,0,z,146,y,z)
        b.box(SILVER if z%2 else SLATE,134,y,z,146,y,z)
        for x in (134,146): b.put(PLUM,x,y,z)
    b.checkpoints["南星轨庭"]=(140,6,242)
    gallery(b,184,229,235,233,5)
    b.box(AIR,184,6,230,184,8,232)
    for z in (229,233): b.box(MIST,184,6,z,234,6,z)
    # 9x9 side tower, 11 switchbacks of 5 rises each. Walkable width is three.
    b.box(BRICK,235,0,225,243,4,233)
    for x in (235,243):
        for z in (225,233):
            b.box(INK,x,5,z,x,60,z)
            for y in range(6,60,5): b.put(LAMP,x,y,z)
        for z in range(226,233):
            for y in range(5,60):
                b.put(GLYPH if y%5==0 else MIST,x,y,z)
    for z in (225,233):
        b.box(MIST,236,5,z,242,59,z)
    b.box(AIR,235,6,230,235,9,232)
    b.box(TILE,235,5,230,238,5,232)
    for i in range(12):
        y=5+i*5
        z=232 if i%2==0 else 225
        b.box(TILE,236,y,z,242,y,z+1)
        if i==11: break
        x=236 if i%2==0 else 240
        for j in range(5):
            u=231-j if i%2==0 else 227+j
            b.box(SLATE,x,y+j+1,u,x+2,y+j+1,u)
            b.put(LAMP if j==2 else SILVER,x+1,y+j+1,u)
            b.put(PLUM,239,y+j+1,u)
            b.put(SMOKE,239,y+j+2,u)
    b.checkpoints["东观塔起步"]=(237,6,232)
    b.checkpoints["东观塔顶"]=(239,61,225)
    gallery(b,134,200,144,225,60)
    gallery(b,144,220,243,224,60)
    for z in (220,224): b.box(MIST,145,61,z,243 if z==220 else 234,61,z)
    b.box(MIST,134,61,200,134,61,225)
    b.box(MIST,144,61,200,144,61,219)
    b.box(GLASS,134,61,200,144,61,200)
    b.box(GLASS,134,61,225,144,61,225)
    b.box(GLASS,243,61,220,243,61,226)
    b.box(GLASS,235,61,224,235,61,226)
    b.box(MIST,236,61,226,242,61,226)
    b.box(AIR,236,61,226,238,61,226)
    for y in range(5,60,5):
        for x in (235,243):
            for z in (225,233):
                b.put(AMETH,x,y,z)
                b.put(SILVER,x,y+2,z)
        for x in (236,242):
            for z in (225,233):
                b.put(PLUM,x,y,z)
    for z in (225,233):
        for y in range(7,59):
            b.put(VIOLET if y%5 else LAMP,239,y,z)
    for x in (235,243):
        for y in range(10,60):
            b.put(PLUM if y%5 else LAMP,x,y,229)
    for x in range(148,235,10):
        b.box(GLYPH,x,58,220,x,58,224)
        b.put(LAMP,x,60,222)
    b.checkpoints["星海悬廊"]=(139,61,202)


def casket():
    b=Build("W21","万界之匣",281,261,-8,245,140,[100,24])
    plates(b)
    inner_edges(b)
    worlds(b)
    observatory(b)
    reception(b)
    b.info["notes"]=["180格为基准包络。六片各160×160、厚度3至5格，中央45格方孔，每面贯穿开孔率30%。",
                     "星核、蓝海与紫陆为独立半壳及地貌切片，三条轨道错开。壳板与星光静置。",
                     "星轨庭由东桥经折返塔通往60层悬廊。纯荣誉地标，无原生生产工位。"]
    return b


BUILDERS = {"W19":loom,"W20":palace,"W21":casket}


if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("codes",nargs="*")
    parser.add_argument("--interiors",action="store_true",help="Render room sections via render.py")
    opts=parser.parse_args()
    for code in opts.codes or BUILDERS:
        if code not in BUILDERS:
            parser.error("Unknown wonder: "+code)
        BUILDERS[code]().save(OUTPUT)
        if opts.interiors: interiors(code)
