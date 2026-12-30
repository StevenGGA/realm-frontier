"""Stage the V4 East arrays. Run with Python 3.12 + NumPy. No game or world access."""
import argparse
import json
import runpy
from collections import deque
from pathlib import Path

import numpy as np


HERE = Path(__file__).resolve()
ROOT = Path.cwd()
SOURCE = ROOT / "WondersV4" / "East"
DEST = ROOT / "WondersV5" / "East"
# Use the original component geometry only as selectors. The V4 array determines all
# materials, holes and co-ordinates. Never invoke the old generator's build/save commands.
parts = runpy.run_path(str(HERE.parents[1] / "east.py"))

NAMES = {
    "W01": ["临水印坊", "悬印双檐馆", "墨池悬印书院"],
    "W02": ["试音靶庭", "单钟翼殿", "九钟齐鸣"],
    "W03": ["云台石坛", "五层天阙", "盘龙绕阙", "应龙捧石", "天裂缀瓷"],
}
# Coordinates of the solid walking surface. Transfer boxes and operating platforms
# stay accessible from the first phase. The stone gate is reached from its dais.
ROUTES = {
    "W01": [(80,4,119), (80,0,65), (30,0,16), (136,0,21), (60,0,114)],
    "W02": [(102,4,120), (36,0,29), (180,0,20), (78,8,112), (126,8,112), (102,8,91)],
    "W03": [(130,4,201), (130,0,160), (130,38,102), (171,0,201), (247,0,63)],
}
NOTES = {
    "W01": "四处檐灯挂臂各补两格黄陶，保留悬印和印下天光。",
    "W02": "主钟冠抬梁处补四根十格吊筋，接回四片羽梁，钟槌扫区不变。",
    "W03": "东阶下补石砖底板和四座桥墩。神石随前爪落成，北面碎天瓷在最后一期独立悬浮。",
}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def stitch(code, blocks, palette, lo):
    """Repair only specified empty positions. No displacement of the original model."""
    def add(x,y,z,material):
        require(blocks[y-lo,z,x] == 0, f"{code} patch overlaps original at {(x,y,z)}")
        blocks[y-lo,z,x] = ids[material]

    ids = {str(block).removeprefix("minecraft:"): i for i,block in enumerate(palette)}
    if code == "W01":
        for z in (35,96):
            for x,y in ((40,80),(42,79),(118,79),(120,80)):
                add(x,y,z,"yellow_terracotta")
    elif code == "W02":
        for x,base,zs in ((91,73,(39,75)), (103,79,(40,74))):
            for z in zs:
                for y in range(base,base+10):
                    add(x,y,z,"yellow_terracotta" if y in (base,base+9) else "stripped_dark_oak_log")
    else:
        # 8 x 13 landing slab with open bays underneath; no global Y adjustment.
        for z in range(195,208):
            for x in range(163,171):
                add(x,-1,z,"stone_bricks")
                if (x<=164 or x>=169) and (z<=196 or z>=206):
                    for y in range(lo, -1):
                        add(x,y,z,"deepslate_bricks" if y in (lo,-2) else "stone_bricks")


def select(code, blocks, lo, meta):
    """Assign the first requested appearance of each surviving source voxel."""
    h,d,w = blocks.shape
    index = tuple(q.astype(np.int16) for q in blocks.nonzero())
    iy,z,x = index
    y = iy + lo
    phase = np.full(len(y), len(NAMES[code]), dtype=np.uint8)
    if code == "W01":
        # Central cantilevers carry the seal by its yoke. The spread of the eaves,
        # four finials and the two lateral reading galleries close the composition.
        central = (x>=40) & (x<=120) & (z>=44) & (z<=86)
        phase[central] = 2
        press = (x>=70) & (x<=90) & (y<=24)
        workshop = (z>=105) & (x>=41) & (x<=119)
        phase[(y<=0) | press | workshop] = 1
    elif code == "W02":
        # Middle saddle and both main bents, then the two end spans. Extract the
        # exact side-bell shells so none of a flared lip appears in the single-bell phase.
        phase[(x>=78) & (x<=125)] = 2
        selector = parts["Model"](code,meta["name"],w,d,lo,lo+h-1,meta["entrance"])
        for n,a,b,c,r,k in ((1,52,32,57,4,5),(2,64,41,57,5,6),(3,77,49,57,6,7),
                            (4,88,58,76,5,6),(6,116,66,76,5,6),(7,129,72,56,6,7),
                            (8,142,79,56,5,6),(9,152,81,70,4,4)):
            parts["bell"](selector,a,b,c,r,k,n)
        phase[selector.a[index]!=0] = 3
        del selector
        target = (x>=97) & (x<=107) & (y<=10)
        galleries = (y<=16) & ((z>=87) | (((x<=45) | (x>=165)) & (np.abs(z-32)>4) & (np.abs(z-82)>4)))
        phase[(y<=0) | target | galleries] = 1
    else:
        # The third silhouette is a whole dragon grasping the parapet. In phase four
        # its other arm reaches into the tear, and banks of clouds roll up at its feet.
        phase[:] = 3
        selector = parts["Model"](code,meta["name"],w,d,lo,lo+h-1,meta["entrance"])
        parts["forelegs"](selector)
        reach = (selector.a[index]!=0) & (x>=202) & (z<=114)
        selector.a.fill(0)
        parts["porcelain"](selector)
        parts["cloud_banks"](selector)
        phase[reach | (selector.a[index]!=0)] = 4
        selector.a.fill(0)
        parts["pagoda"](selector)
        tower = selector.a[index]!=0
        selector.a.fill(0)
        parts["eastern_terrace"](selector)
        terrace = selector.a[index]!=0
        del selector
        phase[tower] = 2
        phase[(tower & (y<=38)) | (y<=0) | terrace | ((z>=175) & (x>=98) & (x<=170) & (y<=8))] = 1
        phase[z<17] = 5
    stage = np.zeros_like(blocks,dtype=np.uint8)
    stage[index] = phase
    return stage


def unconnected(stage, phase, entrance, lo):
    """Six-face flood from the entrance floor, stronger than testing only y <= 0."""
    slab = np.pad((stage!=0) & (stage<=phase), 1)
    _,d,w = slab.shape
    buf = memoryview(slab.ravel()).cast("B")
    x,y,z = entrance
    first = ((y-lo)*d+z+1)*w+x+1
    require(buf[first], "Missing entrance floor")
    buf[first] = 0
    queue = deque([first])
    shifts = (1,-1,w,-w,d*w,-d*w)
    while queue:
        i = queue.popleft()
        for off in shifts:
            j = i+off
            if buf[j]:
                buf[j] = 0
                queue.append(j)
    return slab[1:-1,1:-1,1:-1]


def walk(code, stage, phase, entrance, lo):
    # Routes are all below y=39. Require three air blocks above the floor, four at a step.
    a = stage[:45-lo]
    a = (a!=0) & (a<=phase)
    ok = a[:-3] & ~a[1:-2] & ~a[2:-1] & ~a[3:]
    h,d,w = ok.shape
    x,y,z = entrance
    require(ok[y-1-lo,z,x], f"{code} entrance blocked in {phase}")
    q = deque([(x,y-1-lo,z)])
    seen = set(q)
    while q:
        x,y,z = q.popleft()
        for i,j in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
            if not (0<=i<w and 0<=j<d):
                continue
            for r in (y,y+1,y-1):
                if not 0<=r<h or (i,r,j) in seen or not ok[r,j,i]:
                    continue
                if (r<y and a[y+3,j,i]) or (r>y and a[y+4,z,x]):
                    continue
                seen.add((i,r,j))
                q.append((i,r,j))
    for x,y,z in ROUTES[code]:
        require((x,y-lo,z) in seen, f"{code} phase {phase} cannot walk to {(x,y,z)}")
    return len(seen)


def build(src,out,code):
    meta = json.loads((src/f"{code}.json").read_text(encoding="utf-8-sig"))
    with np.load(src/f"{code}.npz",allow_pickle=False) as data:
        blocks,palette = data["blocks"],data["palette"]
        lo = int(data["ymin"])
    names = NAMES[code]
    require(meta["code"]==code and meta["ymin"]==lo and int(np.count_nonzero(blocks))==meta["blockCount"],code)
    before = meta["blockCount"]
    stitch(code,blocks,palette,lo)
    for box in meta["reserves"]:
        x,y,z = box["min"]
        a,b,c = box["max"]
        require(not blocks[y-lo:b-lo+1,z:c+1,x:a+1].any(),box["name"])
    for dev in meta.get("operational",{}).get("equipment",[]):
        x,y,z = dev["pos"]
        require(not blocks[y-lo,z,x], dev["name"])
    stage = select(code,blocks,lo,meta)
    rows = []
    cumulative = 0
    for phase,name in enumerate(names,1):
        loose = unconnected(stage,phase,meta["entrance"],lo)
        count = int(np.count_nonzero(loose))
        magic = 0
        if phase < len(names):
            # Hold a component for the phase when its actual support is available.
            stage[loose] = phase+1
        elif code=="W03":
            require(not loose[:,17:,:].any() and not blocks[:,17,:].any(),"Detached dragon or blocked sky")
            require(count==int(np.count_nonzero(blocks[:,:17,:]))==15568, "Sky shard drift")
            magic = count
        else:
            require(not count, f"{code} has {count} floating voxels")
        del loose
        added = int(np.count_nonzero(stage==phase))
        require(added>0, f"{code} empty stage {phase}")
        cumulative += added
        accessible = walk(code,stage,phase,meta["entrance"],lo)
        rows.append(f"| {code} | {phase} · {name} | {added} | {cumulative} | {accessible} | {magic} |")
        print(code,phase,name,added,cumulative,"walk",accessible,"held",count-magic,"sky",magic,flush=True)
    require(np.array_equal(stage>0,blocks>0) and cumulative==np.count_nonzero(blocks),"Voxel loss")
    meta.update(stages=names,blockCount=cumulative,
                materials={str(s):int(n) for s,n in zip(palette[1:],np.bincount(blocks.ravel())[1:])})
    meta["notes"].append(NOTES[code])
    np.savez_compressed(out/f"{code}.npz",blocks=blocks,palette=palette,ymin=lo,stage=stage)
    (out/f"{code}.json").write_text(json.dumps(meta,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    return rows, f"- {code} {meta['name']} 增补 {cumulative-before} 块。{NOTES[code]}"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--src",type=Path,default=SOURCE)
    parser.add_argument("--out",type=Path,default=DEST)
    args = parser.parse_args()
    require(args.out.resolve()!=args.src.resolve() and args.out.resolve() not in (SOURCE.resolve(),(ROOT/"WondersV3/East").resolve()), "Refusing to overwrite source")
    args.out.mkdir(parents=True,exist_ok=True)
    rows = ["# 东陆·云京 V5 分期验收", "",
            "| 编号 | 首次建成 | 新增 | 累计 | 入口可达地面格 | 有意漂浮 |",
            "|---|---|---:|---:|---:|---:|"]
    notes = []
    for code in NAMES:
        table,note = build(args.src,args.out,code)
        rows.extend(table)
        notes.append(note)
    rows += ["",*notes,"",
             "入口地坪保持 Y0，脚位 Y1。按阶段累计，每期逐格六面连至入口地面，北侧天瓷除外。",
             "按一格高差、三格净高检查入口到操作台、交接位、主阶和观景台。预留盒及已标记设备点保持空白。",
             "本表记录离线方块检查。未启动游戏，未验证原生工人寻路和单期内部的分片施工顺序。"]
    (args.out/"East-report.md").write_text("\n".join(rows)+"\n",encoding="utf-8")


if __name__=="__main__":
    main()
