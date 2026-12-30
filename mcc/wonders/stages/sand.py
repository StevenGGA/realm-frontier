"""Additive construction of the three Sand wonders from the finished V4 arrays.

python -B -X utf8 mcc/wonders/stages/sand.py [--src .../Sand] [--out .../Sand]
Only the new foundation and seam blocks occupy former air. Local Y=0 is the
south entrance floor; coordinates in this file are inclusive X, Y, Z.
"""
import argparse
from collections import deque
import json
from pathlib import Path

import numpy as np


BASE = Path.cwd()
PHASES = {
    "W10": ["绿洲分水庭", "阶池水殿", "神眼泪瀑"],
    "W11": ["地下陵寝", "巨柱门殿", "双神守门"],
    "W12": ["引日仪台", "双爪猫座", "守日神猫", "加冕肩托", "永恒双日轮"],
}


class Works:
    def __init__(self, directory, code):
        self.code = code
        self.meta = json.loads((directory / (code + ".json")).read_text("utf-8"))
        with np.load(directory / (code + ".npz"), allow_pickle=False) as data:
            self.blocks = data["blocks"]
            self.palette = data["palette"]
            self.ymin = data["ymin"]
        self.lo = int(self.ymin)
        self.ids = {key.split(":")[1]: i for i, key in enumerate(self.palette)}
        self.stage = np.zeros_like(self.blocks, dtype=np.uint8)
        self.old_count = int(np.count_nonzero(self.blocks))
        self.repairs = []
        assert self.meta["code"] == code and self.old_count == self.meta["block_count"]
        assert self.meta["size_xzy"] == [self.blocks.shape[k] for k in (2, 1, 0)]

    def box(self, x, y, z, X, Y, Z):
        h, d, w = self.blocks.shape
        assert 0 <= x <= X < w and 0 <= z <= Z < d and self.lo <= y <= Y < h + self.lo
        return np.s_[y-self.lo:Y-self.lo+1, z:Z+1, x:X+1]

    def add(self, name, x, y, z, X, Y, Z, phase):
        key = self.box(x, y, z, X, Y, Z)
        part = self.blocks[key]
        empty = part == 0
        self.stage[key][empty] = phase
        part[empty] = self.ids[name]

    def landing(self, x, z, half, depth):
        # Back only the threshold and the join to the city. Keep natural grade.
        self.add("cut_sandstone", x-half, -1, z-depth+1, x+half, -1, z, 1)

    def finish(self, out):
        count = int(np.count_nonzero(self.blocks))
        totals = np.bincount(self.blocks.ravel(), minlength=len(self.palette))
        self.meta.update(stages=PHASES[self.code], blockCount=count, block_count=count,
                         materials={str(s): int(totals[i]) for i, s in enumerate(self.palette) if i},
                         occupied_32=sum(bool(self.blocks[y:y+32, z:z+32, x:x+32].any())
                                         for y, z, x in tile_origins(self.blocks.shape)))
        self.meta["notes"].extend(self.repairs)
        dest = out / self.code
        np.savez_compressed(dest.with_suffix(".npz"), blocks=self.blocks,
                            palette=self.palette, ymin=self.ymin, stage=self.stage)
        dest.with_suffix(".json").write_text(json.dumps(self.meta, ensure_ascii=False,
                                                         indent=2) + "\n", encoding="utf-8")


def tile_origins(shape):
    for cell in np.ndindex(*((i+31)//32 for i in shape)):
        yield tuple(i*32 for i in cell)


def nile(w):
    # The low basin, both covered workrooms and the two delivery lanes come first.
    z, x = np.ogrid[:151, :181]
    lower = ((z >= 105) | ((z >= 103) & (abs(x-90) <= 19)))
    # At stage two the natural side spurs frame the open sanctuary. The rear
    # escarpment, complete carved eye, and the cataract above the top pool wait.
    ledge = (25 + np.maximum(0, abs(x-90)-39)//3 + np.maximum(0, 37-z)//3 +
             np.rint(1.4*np.sin(x*.21)+np.cos(z*.26)).astype(int))
    pigments = [w.ids[n] for n in ("blue_terracotta", "black_concrete",
                "black_terracotta", "yellow_concrete", "cyan_concrete",
                "gold_block", "cyan_terracotta")]
    for h, layer in enumerate(w.blocks):
        y = h+w.lo
        order = w.stage[h]
        order[layer != 0] = 3
        if y <= 0:
            order[layer != 0] = 1
            order[(layer != 0) & (abs(x-90) <= 24) & (z >= 70) & (z <= 101)] = 2
            continue
        order[(layer != 0) & ((z >= 69) | (y <= ledge))] = 2
        if y >= 14:
            # Keep the curled tear, cheek stripe, throat and brow with the eye.
            face = (z >= 41) & (z <= 68) & (x >= 35) & (x <= 146)
            order[face & np.isin(layer, pigments)] = 3
        if y >= 19:
            order[(layer != 0) & (abs(x-90) <= 5) & (z >= 61) & (z <= 83)] = 3
        order[(layer != 0) & lower] = 1
        # The middle spillway grows with the second pool, never left in mid-air.
        order[(layer != 0) & (z >= 103) & (z <= 119) & (abs(x-90) <= 6)] = 2
    # A thin internal shelf closes the exposed section of the hollow cliff in
    # phases one and two. Flood from outside first, to leave the grotto open.
    inside = unvisited(w.blocks == 0, (0, 0, 0))
    low = np.minimum.reduce([ledge, *(np.roll(ledge, shift, axis)
                                   for shift in (-1, 1) for axis in (0, 1))])
    for y in (0, *range(int(low.min()), int(ledge.max())+1)):
        cut = inside[y-w.lo] & (z <= 68)
        if y:
            cut &= (low <= y) & (y <= ledge)
        w.blocks[y-w.lo][cut] = w.ids["sandstone"]
        w.stage[y-w.lo][cut] = 2 if y else 1
    w.landing(90, 150, 6, 6)

    # Twin stepped buttresses meet the perimeter wall below each pool lip.
    # The outer shafts flank the ascending stairs; the inner ones carry the
    # basin soffit. The lower working pump reservation begins farther south.
    for side in (-1, 1):
        for dx, zs, ceiling in ((14, (76, 82), 13), (18, (89, 98), 3)):
            u = 90 + side*dx
            for v in zs:
                for y in range(-1, ceiling+1):
                    r = 2 if y in (-1, 0, ceiling-1, ceiling) else 1
                    mat = ("yellow_terracotta" if y == ceiling-1 else
                           "chiseled_sandstone" if y == 1 else "cut_sandstone")
                    w.add(mat, u-r, y, v-1, u+r, y, v+1, 2)
        for dx, zs, ceiling in ((5, (77, 81), 13), (7, (90, 97), 3)):
            u = 90 + side*dx
            for v in zs:
                w.add("cut_sandstone", u-1, -1, v-1, u+1, ceiling-1, v+1, 2)
                # Corbelled bracket under the central clear span.
                for j in range(1, min(5, ceiling+1)):
                    r = dx-j
                    a, b = sorted((u, 90+side*r))
                    w.add("smooth_sandstone", a, ceiling-min(5, ceiling+1)+j, v-1,
                          b, ceiling-1, v+1, 2)
        for v in (74, 79, 84, 89, 94):
            top = min(17, (105-v)*17//28)-3
            u = 90+side*22
            w.add("cut_sandstone", u-1, -1, v, u+1, top, v, 2)
    w.repairs.append("两段高池补侧墩和池腹承托，外梯下补肋。石崖分段截面在壳内封口。南入口原标高不变。")


def gate(w):
    z, x = np.ogrid[:177, :193]
    # Stair railings and the axial bridge belong to the crypt, the winged
    # lintel and flanking obelisks to the gate. Reserve the two statues as a
    # pair, including their pendants, hands, sceptres and ears, not their plinths.
    stairs = ((abs(x-96) <= 24) & (z >= 112)) | ((abs(x-96) <= 6) & (z >= 96))
    guards = (abs(abs(x-96)-48) <= 24) & (z >= 71) & (z <= 110)
    for h, layer in enumerate(w.blocks):
        y = h+w.lo
        order = w.stage[h]
        order[layer != 0] = 1 if y <= 0 else 2
        if y > 0:
            order[(layer != 0) & stairs] = 1
        if y >= 7:
            order[(layer != 0) & guards] = 3
    w.landing(96, 176, 10, 3)
    w.repairs.append("双守卫独立于门柱，先接躯干与肩，再沿臂向下收手与生命符。")


def solar(w):
    z, x = np.ogrid[:191, :301]
    u = np.minimum(x, 300-x)
    # Lotus-shaped platform and the two curving aprons. Retain both arms of the
    # promenade from day one, with no line around the site and no props in the sky.
    d = 150-u
    arc = np.rint(156+10*np.sin((d-17)*np.pi/75))
    reach = np.rint(9+10*(abs(d-54)/38)**2)
    for h, layer in enumerate(w.blocks):
        y = h+w.lo
        order = w.stage[h]
        order[layer != 0] = 3
        if y <= 16:
            order[layer != 0] = 2
            promenade = ((u >= 125) & (z >= 138)) | (
                (u >= 58) & (u <= 133) & (abs(z-arc) <= reach-min(2, y)))
            if y <= 4:
                order[(layer != 0) & promenade] = 1
        # The front paws end at the gilded bracelets. Hocks and curled tails
        # remain with the bodies, so the second phase reads as a paired throne.
        if 17 <= y <= 45:
            order[(layer != 0) & (z >= (118 if y <= 27 else 112)) &
                  (u >= 10) & (u <= 61)] = 2
        if y >= 164:
            crown = ((abs(u-34) <= 19) & (z >= 102) & (z <= 122) &
                     ((y >= 175) | ((y >= 169) & (abs(u-34) <= 15)))) | (y > 193)
            order[(layer != 0) & crown] = 4
        if 91 <= y <= 108:
            order[(layer != 0) & (u >= 52) & (u <= 73) &
                  (z >= 81) & (z <= 96) & (layer == w.ids["deepslate_bricks"])] = 4
        if 27 <= y <= 207:
            # The two rings, radial clasps, and their cutouts form one module.
            r = np.hypot(x-150, y-117)
            wheel = ((r >= 71.5) & (r < 90.5) & (abs(z-95) <= 9)) | (
                (r >= 59.5) & (r < 66.5) & (z >= 91) & (z <= 97)) | (
                (abs(y-117) <= 3) & (u >= 76) & (u <= 86) & (z >= 92) & (z <= 99))
            # The carved heads of the original braces inside the hollow rim
            # must wait for its skin. The independent trusses go up first.
            order[(layer != 0) & wheel] = 5
    w.landing(150, 190, 5, 4)
    # Twin corbelled saddles, behind the ring. Fan out from the shoulder shell
    # to the back of the rim without touching the central aperture.
    for y in range(89, 106):
        end = 73 - abs(y-98)
        for left in range(52, end+1):
            for col in (left, 300-left):
                row = w.stage[y-w.lo, 86:96, col]
                contact = np.flatnonzero(row == 5)
                front = 85 + (int(contact[0]) if contact.size else 0)
                mat = "yellow_terracotta" if left == end else "deepslate_bricks"
                w.add(mat, col, y, 82, col, y, front, 4)
    for u in (23, 49, 251, 277):
        # Close the hollow wrist below its gold band, behind the outer skin.
        for v in range(112, 130):
            wall = np.flatnonzero(w.stage[44-w.lo, v, u-9:u+10] == 2)
            if wall.size > 1:
                w.add("polished_deepslate", u-9+int(wall[0]), 44, v,
                      u-9+int(wall[-1]), 44, v, 2)
    w.repairs.append("仪台两臂接猫座，爪腕内封口，先王冠及肩托，最后由肩托合拢双轮。")


def unvisited(mask, floor):
    """Return all cells outside the seed's six-face component."""
    x, y, z = floor
    assert mask[y, z, x]
    # A zero border keeps all six neighbour lookups valid at the model edge.
    volume = np.pad(mask, 1)
    flat = memoryview(volume).cast("B")
    dx = volume.shape[2]
    dy = dx*volume.shape[1]
    src = (y+1)*dy+(z+1)*dx+x+1
    todo = deque([src])
    flat[src] = 0
    steps = (-dy, dy, -dx, dx, -1, 1)
    while todo:
        p = todo.popleft()
        for delta in steps:
            q = p+delta
            if flat[q]:
                flat[q] = 0
                todo.append(q)
    return volume[1:-1, 1:-1, 1:-1]


def assert_connected(mask, floor):
    volume = unvisited(mask, floor)
    if volume.any():
        uy, uz, ux = np.unravel_index(volume.argmax(), volume.shape)
        raise ValueError(f"{np.count_nonzero(volume)} disconnected, first YZX index "
                         f"{uy},{uz},{ux}")


def check_walk(w, mask, phase):
    # Two raised landings in W10 are commissioned with their stairs. All
    # other service points, including the underground ones, work from day one.
    goals = {tuple(t) for t in w.meta["walk_targets"]
             if not (w.code == "W10" and phase == 1 and t[1] == 18)}
    count = len(goals)
    entrance = tuple(w.meta["entrance"])
    todo = deque([entrance])
    seen = {entrance}
    h, d, width = mask.shape
    while goals and todo:
        x, y, z = todo.popleft()
        goals.discard((x, y, z))
        for u, v in ((x-1, z), (x+1, z), (x, z-1), (x, z+1)):
            if not (0 <= u < width and 0 <= v < d):
                continue
            for b in (y, y+1, y-1):
                q = u, b, v
                if q in seen:
                    break
                i = b-w.lo
                if not (0 < i < h-3 and mask[i-1, v, u]):
                    continue
                if mask[i, v, u] or mask[i+1, v, u] or mask[i+2, v, u]:
                    continue
                if b > y and mask[i+2, z, x] or b < y and mask[i+3, v, u]:
                    continue
                todo.append(q)
                seen.add(q)
                break
    assert not goals, (w.code, phase, "blocked walking targets", goals)
    return count


def validate(w):
    stages = PHASES[w.code]
    assert np.array_equal(w.stage != 0, w.blocks != 0)
    assert w.stage.max() == len(stages)
    for r in w.meta["reserves"]:
        assert not w.blocks[w.box(*r["min"], *r["max"])].any(), r
    for device in w.meta.get("operational", {}).get("equipment", []):
        x, y, z = device["pos"]
        assert not w.blocks[y-w.lo, z, x], device
    x, y, z = w.meta["entrance"]
    assert (x, y, z) == (w.blocks.shape[2]//2, 1, w.blocks.shape[1]-1)
    assert np.all(w.stage[-w.lo, z-2:z+1, x-2:x+3] == 1)
    assert not w.blocks[1-w.lo:4-w.lo, z-1:z+1, x-2:x+3].any()
    if w.code == "W11":
        assert not w.blocks[w.box(73, 1, 18, 119, 60, 66)].any()
        for center in (86, 106):
            h = -w.lo
            for v in range(166, 115, -1):
                if not (w.stage[h, v, center-2:center+3] == 1).all():
                    h -= 1
                assert (w.stage[h, v, center-2:center+3] == 1).all()
                assert not w.blocks[h+1:h+4, v, center-2:center+3].any()
            assert h+w.lo == -37
    if w.code == "W12":
        j, i = np.ogrid[-90:91, -90:91]
        r = np.hypot(j, i)
        ring = w.stage[w.box(60, 27, 86, 240, 207, 104)]
        assert not (ring != 0).any(1)[r < 59.5].any()
        assert (ring == 5).any(1)[(r >= 71.5) & (r < 90.5)].all()
        angle = np.degrees(np.arctan2(j, i)) % 360
        gaps = ((angle >= 70) & (angle <= 97)) | ((angle >= 250) & (angle <= 263))
        inner = (r >= 59.5) & (r < 66.5)
        assert np.array_equal((ring == 5).any(1)[inner], (~gaps)[inner])
        # The two deliberate gaps in the inner arc are not mirror images.
        assert np.array_equal(w.stage[:, :, :100], w.stage[:, :, 300:200:-1])
    report = []
    prev = 0
    for k, title in enumerate(stages, 1):
        mask = (w.stage > 0) & (w.stage <= k)
        total = int(np.count_nonzero(mask))
        assert total > prev
        assert_connected(mask, (x, -w.lo, z))
        targets = check_walk(w, mask, k)
        report.append(f"| {w.code} | {k} {title} | {total-prev:,} | {total:,} | 1 | {targets} |")
        print(report[-1], flush=True)
        prev = total
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--src", type=Path, default=BASE / "WondersV4/Sand")
    parser.add_argument("--out", type=Path, default=BASE / "WondersV5/Sand")
    args = parser.parse_args()
    if args.src.resolve() == args.out.resolve():
        parser.error("use a separate output directory")
    args.out.mkdir(parents=True, exist_ok=True)
    lines = ["# 砂海三座奇观分期核验", "",
             "南入口脚下为 Y=0。六面连通从入口地坪起算，每期步行检查要求净高三格、单次升降至多一格。", "",
             "| 编号 | 阶段 | 新增方块 | 累计方块 | 连通体 | 可达目标 |",
             "|---|---|---:|---:|---:|---:|"]
    details = []
    for code, build in (("W10", nile), ("W11", gate), ("W12", solar)):
        w = Works(args.src, code)
        build(w)
        lines.extend(validate(w))
        w.finish(args.out)
        with np.load(args.src / (code+".npz"), allow_pickle=False) as before:
            old = before["blocks"]
            assert np.all((old == 0) | (old == w.blocks))
        with np.load(args.out / (code+".npz"), allow_pickle=False) as after:
            for key in ("blocks", "palette", "ymin", "stage"):
                assert np.array_equal(after[key], getattr(w, key))
        details.append(f"- {code} 保留原稿全部 {w.old_count:,} 块，补入 "
                       f"{w.meta['blockCount']-w.old_count:,} 块，{len(w.meta['reserves'])} 个预留盒净空。"
                       + "".join(w.repairs))
        del w, old
    lines += ["", "## 施工交接", "", *details, "",
              "W10 两处上池平台从第二期起可达。W11 直阶两组各宽五格。W12 内孔保持 119 格。", "",
              "记录的是每期交付时的静态连通和步行路径。分块派单仍须优先接入已完工结构，"
              "在游戏中另验地形开挖、居民寻路、脚手架和设备安装。"]
    (args.out / "Sand-report.md").write_text("\n".join(lines)+"\n", encoding="utf-8")


if __name__ == "__main__":
    main()
