"""Cumulative End wonder stages. Read V4, preserve its X/Y/Z origin, never rebuild the old model.

python -B -X utf8 mcc/wonders/stages/end.py [--src .../WondersV4/End] [--out .../WondersV5/End]
"""
import argparse
from collections import deque
import json
from pathlib import Path

import numpy as np


BASE = Path.cwd()
NAMES = {
    "W19": ["染织工坊", "八针梭台", "悬框星纱"],
    "W20": ["测绘院", "双镜阶梯教室", "闭合莫比乌斯环"],
    "W21": ["星轨庭", "观塔悬廊", "托星下壳与星核", "四面微缩世界", "封匣巡天"],
}


def check(ok, message):
    if not ok:
        raise ValueError(message)


class Drawing:
    def __init__(self, src, code):
        self.code = code
        self.meta = json.loads((src / (code + ".json")).read_text(encoding="utf-8-sig"))
        with np.load(src / (code + ".npz"), allow_pickle=False) as data:
            self.a = data["blocks"]
            self.palette = data["palette"]
            self.low = int(data["ymin"])
        self.before = int(np.count_nonzero(self.a))
        h, d, w = self.a.shape
        check(self.meta["code"] == code and self.meta["size_xzy"] == [w, d, h]
              and self.meta["ymin"] == self.low and self.meta["entrance"] == [w//2, 1, d-1],
              f"{code} unexpected V4 geometry")
        self.s = np.zeros_like(self.a, dtype=np.uint8)
        self.material = {n.split(":")[1]: i for i, n in enumerate(self.palette)}
        self.ops = self.meta["operational"]

    def box(self, x, y, z, X, Y, Z):
        h, d, w = self.a.shape
        check(0 <= x <= X < w and 0 <= z <= Z < d and self.low <= y <= Y < h+self.low,
              (self.code, x, y, z, X, Y, Z))
        return np.s_[y-self.low:Y-self.low+1, z:Z+1, x:X+1]

    def mark(self, level, *bounds):
        self.s[self.box(*bounds)] = level

    def add(self, material, *bounds):
        # Air-only edits. Keep the material and position of every V4 solid.
        a = self.a[self.box(*bounds)]
        a[a == 0] = self.material[material]

    def point(self, xyz):
        x, y, z = xyz
        return y-self.low, z, x


def strand(b, points, color):
    """Follow the original samples and add return faces at each diagonal step."""
    for start, end in zip(points, points[1:]):
        span = max(abs(r-l) for l, r in zip(start, end))
        last = list(start)
        for i in range(1, span+1):
            here = [round(l+(r-l)*i/span) for l, r in zip(start, end)]
            for axis in (1, 2, 0):
                if here[axis] == last[axis]:
                    continue
                last[axis] = here[axis]
                if last == [105,3,150]:  # Barrel socket at the receiving end of the guide.
                    continue
                k = b.point(last)
                # The threads cross the clerestory. Never cut the glass roof or its ribs.
                if not b.a[k]:
                    b.a[k] = b.material[color]
                    b.s[k] = 3
                elif b.a[k] in (b.material["white_stained_glass"], b.material["light_gray_stained_glass"],
                                 b.material["amethyst_block"], b.material["purple_concrete"],
                                 b.material["sea_lantern"]) and last[1] >= 9:
                    b.s[k] = 3


def loom(b):
    # All ground routes, the native shops and the shuttle's stepped deck are usable first.
    b.s.fill(1)
    b.mark(2, 41, 1, 16, 151, 126, 113)
    b.mark(2, 69, 3, 138, 123, 10, 158)
    b.mark(3, 56, 41, 66, 136, 112, 86)
    # Extend the rear avenue to both isolated north needle bases at grade.
    for z in (27,28,29):
        b.add("deepslate_bricks", 79,-1,z, 114,-1,z)
        b.add("polished_deepslate" if z == 28 else "deepslate_tiles", 79,0,z, 114,0,z)
    for x in (85, 106):
        b.add("polished_deepslate", x, 3, 142, x+1, 3, 142)

    # Through-ties inside each tapered needle catch the thin faceted skin as it steps inward.
    needles = [(49,42,3,2,102), (49,72,4,0,76), (49,102,3,-2,51), (72,28,2,3,102),
               (121,28,-2,3,102), (143,42,-3,2,102), (143,72,-4,0,76), (143,102,-3,-2,51)]
    for x, z, dx, dz, eye in needles:
        for y in (10, 17, 20, 26, 32, 39, 46, 51, 58, 64, 70, 77, 84, 90, 98, 106, 114):
            cx = x + round(dx*y/126)
            cz = z + round(dz*y/126)
            r = round(float(np.interp(y, [0,35,80,126], [5,4,2,0])))
            for dz0 in range(-r, r+1):
                half = min(r, 2*r-r//2-abs(dz0))
                b.add("deepslate_tiles", cx-half, y, cz+dz0, cx+half, y, cz+dz0)
        tip = x+dx, 126, z+dz
        ax = x if z == 28 else (65 if x < 96 else 127)
        strand(b, [tip, (ax, eye, 80)], "white_stained_glass")
        strand(b, [tip, (ax, eye, 77 if z < 80 else 83)], "light_gray_stained_glass")
        b.mark(2, tip[0],120,tip[2], tip[0],126,tip[2])

    for x in (87,105):
        strand(b, [(x,8,142), (x,14,133), (x,21,126), (x,50,82)], "light_gray_stained_glass")
    for i in range(-2,3):
        strand(b, [(68,61+i*3,81), (96,76+i*3,81), (124,91+i*3,81)], "purple_stained_glass")
    for guide in ([(70,4,144), (69,36,119), (68,69,96), (79,76,83)],
                  [(119,76,83), (121,41,118), (122,7,138), (105,3,150)]):
        strand(b, guide, "white_stained_glass")
        strand(b, [(x+1,y,z) for x,y,z in guide], "purple_concrete")

    # Cut the two sloped feed threads at their spool ends rather than halfway along a diagonal.
    b.mark(3, 112,5,143, 116,5,145)
    b.mark(3, 70,6,141, 71,8,142)


def palace(b):
    # The two recessed monitors used to touch only along edges. Close each seat on all four sides.
    for x, y in ((71,35), (120,59)):
        for z in (91,125):
            b.add("polished_deepslate", x,y,z, x+29,y,z)
        for u in (x,x+29):
            b.add("polished_deepslate", u,y,92, u,y,124)
    for x,y in ((100,43), (96,46)):
        b.add("polished_deepslate", x,y,59, x,y,60)

    # The independent meeting rooms, landings and three staircase flights precede the twisted tube.
    b.s.fill(3)
    b.mark(2, 70,10,90, 101,35,126)
    b.mark(2, 119,47,90, 150,59,126)
    b.mark(2, 70,21,127, 144,32,134)
    b.mark(2, 90,21,126, 130,81,186)
    b.mark(2, 80,20,135, 140,32,178)
    # The complete research wing, two low side courts, service road and main dome.
    b.mark(1, 0,-6,0, 220,9,200)
    b.mark(1, 0,10,4, 66,53,66)
    b.mark(1, 30,10,127, 190,19,193)
    b.mark(1, 73,10,137, 147,20,191)
    b.mark(1, 94,20,156, 126,30,190)
    for x in (81,139):
        b.mark(1, x-4,10,179, x+4,37,187)
    # Leave the rising first stair for phase two except where it already supports the ground floor.
    b.mark(2, 91,2,135, 95,31,178)


def casket(b):
    # Detached celestial bodies and displaced shell plates are intentional.
    b.s.fill(4)
    # Lower inner rails and the ochre star with its inclined orbit.
    b.mark(3, 70,54,59, 209,68,199)
    b.mark(3, 79,83,76, 131,125,124)
    # Close the high rails and illuminate the small constellations after the side leaves.
    b.mark(5, 70,191,59, 209,199,199)
    for i,(x,y,z) in enumerate([(91,178,174),(176,85,182),(191,126,75),(112,154,76),
                                (120,90,177),(190,177,155),(89,133,145),(158,181,99),
                                (104,80,164),(169,105,150),(138,167,188),(81,158,95)]):
        r = 2 + i%3
        b.mark(5, x-r,y,z, x+r,y,z)
        b.mark(5, x,y-r-1,z, x,y+r+1,z)
        b.mark(5, x,y,z-1, x,y,z+1)
    for shell in b.meta["shells"]:
        b.mark({"底":3, "顶":5}.get(shell["face"],4), *shell["min"], *shell["max"])

    # Build the low gallery through to the foot of the east tower so the first landing has no ledge.
    b.mark(1, 96,0,225, 234,22,260)
    b.mark(1, 235,0,225, 243,9,233)
    b.mark(2, 235,10,225, 243,62,233)
    b.mark(2, 134,58,200, 144,62,225)
    b.mark(2, 144,58,220, 243,62,224)


def supported(b, occupied):
    """Six-face flood from the actual south sill, including foundations and lateral spans."""
    seen = np.pad(occupied, 1)
    dy, dz, dx = seen.strides
    flat = memoryview(seen.ravel()).cast("B")
    x, _, z = b.meta["entrance"]
    first = (1-b.low)*dy + (z+1)*dz + (x+1)*dx
    check(flat[first], f"{b.code} missing entrance floor")
    flat[first] = 0
    todo = deque([first])
    steps = (-dy, dy, -dz, dz, -dx, dx)
    while todo:
        a = todo.popleft()
        for step in steps:
            k = a + step
            if flat[k]:
                flat[k] = 0
                todo.append(k)
    return seen[1:-1,1:-1,1:-1]


def reachable(b, solid, goals):
    """Conservative full-block test. One rise or drop per move with two free head cells."""
    walk = solid[:-2] & ~solid[1:-1] & ~solid[2:]
    h,d,w = solid.shape
    start = tuple(b.meta["entrance"])
    p = -b.low
    x,y,z = start
    check(walk[p+y-1,z,x], "blocked entrance")
    todo = deque([start])
    walk[p+y-1,z,x] = False
    wanted = set(map(tuple, goals.values()))
    while todo and wanted:
        x,y,z = todo.popleft()
        wanted.discard((x,y,z))
        for u,v in ((x-1,z), (x+1,z), (x,z-1), (x,z+1)):
            if not (0 <= u < w and 0 <= v < d):
                continue
            for t in (y,y-1,y+1):
                if not 1 <= p+t < h-1 or not walk[p+t-1,v,u]:
                    continue
                if (t > y and solid[p+t+1,z,x]) or (t < y and solid[p+y+1,v,u]):
                    continue
                walk[p+t-1,v,u] = False
                todo.append((u,t,v))
    check(not wanted, (b.code, "unreachable", [k for k,v in goals.items() if tuple(v) in wanted]))


def due(code, name):
    if code == "W20":
        if name.startswith(("带廊口","甲带廊","乙带廊","合环")):
            return 3
        if name.startswith(("镜像","折返","南落台")):
            return 2
    if code == "W21" and name.startswith(("东观塔顶","星海悬廊")):
        return 2
    return 1


def check_routes(b, level, solid):
    # V4 stores corners and every change in slope. Expand straight runs including both endpoints.
    for key, path in b.ops["access"].items():
        if due(b.code, key) > level:
            continue
        for start, end in zip(path, path[1:]):
            delta = [r-l for l,r in zip(start,end)]
            length = abs(delta[0]) + abs(delta[2])
            check(length and not delta[0]*delta[2] and abs(delta[1]) in (0,length), key)
            for i in range(length+1):
                x,y,z = [p + i*v//length for p,v in zip(start,delta)]
                t = y-b.low
                check(solid[t-1,z,x] and not solid[t:t+3,z,x].any(), (key, level, x,y,z))


def validate(b):
    check(np.array_equal(b.s != 0, b.a != 0) and int(b.s.max()) == len(NAMES[b.code]), b.code)
    for r in b.meta["reserves"]:
        check(not b.a[b.box(*r["min"], *r["max"])].any(), r["name"])
    devices = {tuple(e["pos"]) for e in b.ops["equipment"]}
    for x,y,z in devices:
        check(b.a[b.point((x,y,z))] == 0, ("blocked device",x,y,z))
        check(b.s[b.point((x,y-1,z))] == 1 or (x,y-1,z) in devices, ("no support",x,y,z))
    rows = []
    previous = 0
    for level, title in enumerate(NAMES[b.code], 1):
        solid = (b.s > 0) & (b.s <= level)
        count = int(solid.sum())
        check(count > previous, f"empty stage {level}")
        floating = supported(b, solid)
        free = int(floating.sum())
        if b.code == "W21" and level >= 3:
            check(count-free == 20971 and not floating[:19-b.low].any(),
                  f"unexpected floating structure in {title}")
        else:
            check(not free, (b.code, level, free, np.argwhere(floating)[:4].tolist()))
        del floating
        targets = {k:v for k,v in b.meta["checkpoints"].items() if due(b.code,k) <= level}
        targets.update({k:route[-1] for k,route in b.ops["access"].items() if due(b.code,k) <= level})
        reachable(b, solid, targets)
        # Keep the routes to control and maintenance positions open even with the machines installed.
        for xyz in devices:
            solid[b.point(xyz)] = True
        for r in b.meta["reserves"]:
            if r["name"].startswith("Urban Birch") and "服务箱" not in r["name"]:
                solid[b.box(*r["min"], *r["max"])] = True
        stations = dict(b.ops["stations"])
        stations.update({k+"检修":v["pos"] for k,v in b.ops["maintenance"].items()})
        if b.code == "W20" and level >= 2:
            for r in b.meta["reserves"]:
                if r["name"].startswith("固定门"):
                    solid[b.box(*r["min"], *r["max"])] = True
            for k in ("镜像教室甲","镜像教室乙"):
                stations[k] = targets[k]
        reachable(b, solid, stations)
        check_routes(b, level, solid)
        rows.append((b.code, level, title, count-previous, count, count-free, free, len(targets), len(stations)))
        previous = count
    return rows


def convert(src, out, code, build):
    b = Drawing(src, code)
    build(b)
    b.s[b.a == 0] = 0
    rows = validate(b)
    h, d, w = b.a.shape
    tiles = sum(bool(b.a[y:y+32,z:z+32,x:x+32].any())
                for y in range(0,h,32) for z in range(0,d,32) for x in range(0,w,32))
    counts = np.zeros(len(b.palette), dtype=np.int64)
    for layer in b.a:
        counts += np.bincount(layer.ravel(), minlength=len(counts))
    total = int(counts[1:].sum())
    b.meta.update(blockCount=total, block_count=total, stages=NAMES[code],
                  materials={str(k):int(v) for k,v in zip(b.palette[1:],counts[1:]) if v},
                  nonempty_tiles_32=tiles)
    with np.load(src / (code+".npz"), allow_pickle=False) as original:
        old = original["blocks"]
        check(not np.any((old != 0) & (old != b.a)), f"{code} V4 material changed")
        del old
    np.savez_compressed(out / (code+".npz"), blocks=b.a, palette=b.palette, ymin=b.low, stage=b.s)
    (out / (code+".json")).write_text(json.dumps(b.meta, ensure_ascii=False, indent=2)+"\n", encoding="utf8")
    with np.load(out / (code+".npz"), allow_pickle=False) as saved:
        for key, value in (("blocks", b.a), ("palette", b.palette), ("stage", b.s), ("ymin", b.low)):
            check(np.array_equal(value, saved[key]), (code,key))
    low = int(np.flatnonzero(b.a.any(axis=(1,2)))[0]) + b.low
    summary = (f"- {code} {b.meta['name']}，南入口脚位 {b.meta['entrance']}，最低实块 Y{low}，"
               f"新增 {total-b.before} 块，保留 {len(b.meta['reserves'])} 个净空盒、"
               f"{len(b.ops['equipment'])} 个设备位。")
    print(summary, [r[3] for r in rows], flush=True)
    return summary, rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--src", type=Path, default=BASE/"WondersV4/End")
    parser.add_argument("--out", type=Path, default=BASE/"WondersV5/End")
    args = parser.parse_args()
    check(args.src.resolve() != args.out.resolve(), "refuse to overwrite source")
    args.out.mkdir(parents=True, exist_ok=True)
    report = ["# 终境奇观 V5 分期核验", "",
              "按西北角局部 XYZ 标注，地面实块 Y0。逐期累加，V4 原有实块及其材料全部保留。", ""]
    table = ["", "| 编号 | 阶 | 名称 | 新增 | 累计 | 六面连南入口 | 悬浮 | 空场目标 | 设备占位后目标 |",
             "|---|---:|---|---:|---:|---:|---:|---:|---:|"]
    for code, build in (("W19",loom), ("W20",palace), ("W21",casket)):
        summary, rows = convert(args.src, args.out, code, build)
        report.append(summary)
        table.extend("| " + " | ".join(map(str,row)) + " |" for row in rows)
    report += table + ["",
        "- 织机补北庭地坪、针塔内肋、梭脚和斜索。悬框经玻璃缆与针塔连通。",
        "- 双镜教室两扇天窗加整圈压框，修补带廊两处饰边。封住两处固定门后仍可步行进教室。",
        "- 星轨庭先通东塔底座，二阶开放塔顶悬廊。第三阶起离地的星体、轨道与壳片属于设计悬浮，最低 Y19。",
        "- 逐期从南入口按六面相邻检查实体，从脚位按四向、一步升降一格及两格净高检查通路。"
        "空场目标含设计检查点及操作、检修路线终点。占满原生小屋、机械和门洞后，复查操作与检修位，逐格验证 V4 标注路线的地板与三格净高。",
        "- 仅验证蓝图几何与 NPZ 回读。地形、职业屋实装、居民寻路、分片施工及机械运行待游戏验收。"]
    (args.out/"End-check.md").write_text("\n".join(report)+"\n", encoding="utf8")


if __name__ == "__main__":
    main()
