"""Assign cumulative construction phases to the approved Freeport V4 voxel arrays.

Run python -B -X utf8 mcc/wonders/stages/harbor.py from the repository.
Coordinates in all region rules are local XYZ relative to the NW floor corner.
The existing drawing is authoritative for every block above the entrance pads.
"""
from __future__ import annotations

import argparse
from collections import deque
import gc
import json
from pathlib import Path

import numpy as np


ROOT = Path.cwd()
NAMES = {
    "W16": ["动力基座", "双翼装配廊", "通天动力脊柱"],
    "W17": ["签发库", "双轨比较机", "五鼓演算塔"],
    "W18": ["接驳港塔", "托架与龙骨", "开舱机械巨舰", "颚首水翼与刺尾", "利维坦点灯"],
}
# A phase may expose extra destinations early, but these are required by the listed phase.
ACCESS = {
    "W16": [
        "西院 东院 动力间 机械师交接 商店交接 检修梯入口 铁板站外沿 切换台 入口观察 最北货道",
        "回折平台 上层检修 精密装配 循环工位", "",
    ],
    "W17": [
        "仓库 大学 配送站 仓库服务 配送服务 大学服务 甲仓 乙仓 地面签发",
        "比较台 近观 观察台", "",
    ],
    "W18": [
        "龙骨观景台 岸台 接驳塔瞭望台 接驳梯顶", "", "侧舱门 机舱 标本庭 下颌梯顶 下颌回廊",
        "下颌罗盘厅 下颌斜窗", "通往舰桥 舰桥 背脊长廊",
    ],
}


def need(ok, message):
    if not ok:
        raise ValueError(message)


def hive(x, y, z, lights):
    # Full engine house, incoming yard, delivery spine, first assembly deck and
    # its public access are usable together. Build the first bearing pairs too.
    base = ((y <= 0) | ((x < 67) & (z >= 116) & (y <= 14))
            | ((x >= 65) & (x <= 99) & (z >= 41) & (z <= 106) & (y <= 16))
            | ((z >= 47) & (x >= 110) & (y <= 15))
            | ((z >= 108) & (y <= 12)) | ((x >= 93) & (x <= 111) & (y <= 22)))
    for cx in (69, 135):
        for cz in (32, 114):
            base |= (abs(x - cx) <= 6) & (abs(z - cz) <= 6) & (y <= 24)
    # The wings include their upper windows, freestanding trusses and inspection
    # stair. Stop the central lift at the second bearing, leaving the crown for III.
    wings = ((y <= 41) | ((abs(x - 102) >= 9) & (y <= 56))
             | ((z >= 112) & (y <= 49)) | ((z <= 35) & (y <= 49)))
    return np.select([base, wings], [1, 2], default=3).astype(np.uint8)


def babel(x, y, z, lights):
    # Archives, intake and the stone podium behind the tracks precede both readers.
    archives = ((y <= 0) | ((z <= 126) & (y <= 12))
                | ((z >= 149) & (abs(x - 110) >= 40))
                | ((z >= 179) & (x >= 101) & (x <= 119)))
    # Erect the twin tracks, flywheels and triangular bearing frames before
    # fitting the cylinders. Include the shafts through their centres in phase II.
    phase = np.full(x.shape, 2, np.uint8)
    phase[(y >= 126) & (z <= 49)] = 3
    for cx, cy, cz in ((82, 30, 104), (110, 50, 88), (138, 70, 72),
                       (95, 94, 56), (125, 110, 43)):
        dy, dz = y - cy, z - cz
        cylinder = ((abs(x - cx) <= 11) & (144 * dy**2 + 196 * dz**2 <= 196 * 144))
        panel = (abs(x - cx) <= 6) & (abs(dy) <= 7) & (dz >= 9) & (dz <= 12)
        phase[(cylinder | panel) & ((abs(dy) > 1) | (abs(dz) > 1))] = 3
    phase[archives] = 1
    return phase


def leviathan(x, y, z, lights):
    # Pier piles, six switchback flights, viewing fan, cantilever and the two
    # dry-land braces. The diving hydroblades extend as low as +22 beside them.
    tower = ((y < 22) | ((x >= 184) & (z >= 161) & (y <= 105))
             | ((x >= 169) & (z >= 186) & (y >= 52) & (y <= 78))
             | ((x >= 167) & (x <= 223) & (abs(z - 180) <= 2) & (y <= 44)))
    # Follow each hydraulic ram back to the split keel cradle. The yellow brace
    # lies above the dark spar, both land on the same shoes just under the hull.
    saddle = np.zeros(x.shape, bool)
    for side in (-1, 1):
        foot = 195 + side * 8
        path = np.clip((164 - z) / 31., 0., 1.)
        saddle |= ((abs(x - (foot + side * 13 * path)) <= 3) & (z >= 131) & (z <= 165)
                   & (y >= 41 + 24 * path) & (y <= 59 + 17 * path))
        saddle |= ((abs(x - (foot + side * 13)) <= 4) & (z >= 125) & (z <= 135)
                   & (y >= 66) & (y <= 85))
    # Rising bottom strakes follow the belly, separate from the operational
    # decks at +81 and +100. No detached blade goes in with the keel.
    keel = ((x >= 46) & (x <= 231) & (abs(z - 104) <= 28)
            & (y <= np.interp(x, [46, 74, 129, 180, 214, 231], [76, 78, 80, 80, 79, 71])))
    # Cut the two ship ends along raked bulkhead lines. Keep the return stair
    # and the full side entrance with the service hull, defer the jaw interior.
    bow = (x < 80) | ((x < 130) & (y > 142) & (abs(z - 104) > 29))
    tail = x > np.interp(y, [40, 80, 125, 175], [221, 232, 240, 244])
    # Positive Z wing dives, negative Z wing pitches upwards. The two hinged
    # bosses are assembled with the foils, not as structures under the vessel.
    south = ((x >= 111) & (x <= 183) & (z >= 140)
             & ((y < 95) | ((x >= 129) & (x <= 157) & (y < 111))))
    north = (x >= 119) & (x <= 239) & (z <= 67) & (y >= 109)
    horns = (x <= 125) & (abs(z - 104) > 46) & (y >= 96)
    # Observatory, crown, raised spines and the signal lamps finish the ship.
    crown = ((x >= 89) & (x <= 222) & (y >= 149) & (abs(z - 104) <= 27))
    dorsal = (x >= 163) & (x <= 269) & (y >= 147) & (abs(z - 88) <= 21)
    beacon = lights & (((x < 76) & (y >= 101)) | ((y >= 92) & (abs(z - 104) > 24)
                                                  & (z < 145) & (x < 195)))
    return np.select([tower, saddle | keel, crown | dorsal | beacon,
                      bow | tail | south | north | horns], [1, 2, 5, 4], default=3).astype(np.uint8)


BUILD = {"W16": hive, "W17": babel, "W18": leviathan}


def schedule(blocks, palette, meta):
    """Assign nominated parts only when a face path to the entrance exists.

    Each phase opens new blocks to a flood that also picks up any trim waiting
    for its final bracket. No material is manufactured or removed by this pass.
    """
    code = meta["code"]
    lo = meta["ymin"]
    h, d, w = blocks.shape
    indices = np.flatnonzero(blocks)
    yy, xx = np.divmod(indices, w)
    yy, zz = np.divmod(yy, d)
    lights = (palette == "minecraft:sea_lantern")[blocks.ravel()[indices]]
    wanted = BUILD[code](xx.astype(np.int32), yy.astype(np.int32) + lo, zz.astype(np.int32), lights)
    s = w + 2
    t = (d + 2) * s
    stride = (1, -1, s, -s, t, -t)
    grid = np.zeros((h+2, d+2, w+2), np.uint8)
    flat = grid.ravel()
    points = (yy + 1) * t + (zz + 1) * s + xx + 1
    ex, ey, ez = meta["entrance"]
    start = (ey-lo)*t + (ez+1)*s + ex+1
    waiting = []
    for phase in range(1, len(NAMES[code]) + 1):
        fresh = points[wanted == phase]
        flat[fresh] = 255
        if phase == 1:
            need(flat[start] == 255, f"{code} missing entrance")
            stack = [start]
        else:
            touches = np.zeros(fresh.shape, bool)
            for step in stride:
                neighbours = flat[fresh + step]
                touches |= (neighbours > 0) & (neighbours < phase)
            stack = fresh[touches].tolist()
        while stack:
            cell = stack.pop()
            if flat[cell] != 255:
                continue
            flat[cell] = phase
            for step in stride:
                nxt = cell + step
                if flat[nxt] == 255:
                    stack.append(nxt)
        waiting.append(int(np.count_nonzero(flat[points] == 255)))
    need(waiting[-1] == 0, f"{code} floating final cells {waiting[-1]}")
    return grid[1:-1, 1:-1, 1:-1].copy(), waiting


def check_walk(solid, meta, phase):
    """Four horizontal directions, one-block steps, three blocks clear above."""
    stand = solid[:-3] & ~solid[1:-2] & ~solid[2:-1] & ~solid[3:]
    lo = meta["ymin"]
    x, y, z = meta["entrance"]
    start = (y-lo-1, z, x)
    need(stand[start], f"entrance {start}")
    required = " ".join(ACCESS[meta["code"]][:phase]).split()
    targets = meta["walkTargets"]
    if phase == len(meta["stages"]):
        need(set(required) == set(targets), f"unlisted access targets {meta['code']}")
    todo = {(targets[k][1]-1-lo, targets[k][2], targets[k][0]): k for k in required}
    queue = deque([start])
    stand[start] = False
    h, d, w = stand.shape
    while queue and todo:
        i, z, x = queue.popleft()
        todo.pop((i,z,x), None)
        for u, v in ((x-1,z), (x+1,z), (x,z-1), (x,z+1)):
            if 0 <= u < w and 0 <= v < d:
                for j in (i,i-1,i+1):
                    if 0 <= j < h and stand[j,v,u]:
                        stand[j,v,u] = False
                        queue.append((j,v,u))
                        break
    need(not todo, f"{meta['code']} phase {phase} inaccessible {list(todo.values())}")
    return len(required)


def check_ground(solid, meta, omit_jack=None):
    # Independent six-face verification on the cumulative drawing at each handoff.
    y, z, x = -meta["ymin"], meta["entrance"][2], meta["entrance"][0]
    need(solid[y-1:y+1, z-4:z+1, x-12:x+13].all(), "porch gap")
    grid = np.pad(solid, 1)
    if omit_jack is not None:
        # Virtual section cuts only. Exclude the boarding bridge and one ram
        # half-way along its span so the other must carry the entire keel.
        cells = grid[1:-1,1:-1,1:-1]
        cells[y+97:y+108,154:156,193:200] = False
        cells[y+40:y+80,147:149,omit_jack-4:omit_jack+5] = False
    s = grid.shape[2]
    t = grid.shape[1] * s
    flat = grid.ravel()
    stack = [(y+1)*t+(z+1)*s+x+1]
    while stack:
        pos = stack.pop()
        if not flat[pos]:
            continue
        flat[pos] = False
        for step in (1,-1,s,-s,t,-t):
            nxt = pos + step
            if flat[nxt]:
                stack.append(nxt)
    need(not flat.any(), f"{meta['code']} disconnected {np.count_nonzero(flat)}")
    return int(np.count_nonzero(solid[:y+1].all(axis=0)))


def generate(src, out, code):
    meta = json.loads((src / (code + ".json")).read_text("utf-8-sig"))
    with np.load(src / (code + ".npz"), allow_pickle=False) as raw:
        blocks = raw["blocks"]
        palette = raw["palette"]
        lo = int(raw["ymin"])
    h, d, w = blocks.shape
    need(meta["code"] == code and lo == meta["ymin"] and meta["size"] == [w,d,h], code)
    ex, ey, ez = meta["entrance"]
    need((ex,ey,ez) == (w//2,1,d-1), "expected south entrance")
    before = int(np.count_nonzero(blocks))
    need(meta["count"] == before, f"{code} source count")
    if code in ("W16","W17"):
        apron = blocks[-lo-1, ez-4:ez+1, ex-12:ex+13]
        need(not apron.any(), f"{code} apron occupied")
        apron[:] = palette.tolist().index("minecraft:stone_bricks")
    for reserve in meta["reserves"]:
        x,y,z = reserve["min"]
        u,v,a = reserve["max"]
        need(not blocks[y-lo:v-lo+1,z:a+1,x:u+1].any(), reserve["name"])
    for dev in meta.get("operational", {}).get("equipment", []):
        x,y,z = dev["pos"]
        need(not blocks[y-lo,z,x], dev["name"])
    total = int(np.count_nonzero(blocks))
    meta.update(count=total, blockCount=total, stages=NAMES[code])
    stage, waiting = schedule(blocks, palette, meta)
    need(np.array_equal(stage > 0, blocks != 0), "incomplete phase map")
    report = [f"## {code} {meta['name']}", "",
              f"原稿 {before:,} 块，终稿 {total:,} 块。地基 {lo}，南入口脚位 {ex},1,{ez}。",
              f"保留 {len(meta['reserves'])} 处净空。"
              + (f"在 X{ex-12}–{ex+12}、Y−1、Z{ez-4}–{ez} 补 {total-before} 块石砖。"
                 if total > before else "沿用原岸台和桩基，未改动终稿实块。"), "",
              "| 阶段 | 新增 | 累计 | 全深承托列 | 已通行目标 | 待支撑延后 |",
              "| --- | ---: | ---: | ---: | ---: | ---: |"]
    for i, label in enumerate(meta["stages"], 1):
        solid = (stage > 0) & (stage <= i)
        added = int(np.count_nonzero(stage == i))
        need(added > 0, f"empty {code} phase {i}")
        contact = check_ground(solid, meta)
        need(contact > 0, f"{code} lacks full-depth bearing")
        if code == "W18" and i >= 2:
            for x in (180, 210):
                check_ground(solid, meta, omit_jack=x)
        reach = check_walk(solid, meta, i)
        row = f"| {i} {label} | {added:,} | {np.count_nonzero(solid):,} | {contact} | {reach} | {waiting[i-1]} |"
        print(code, row, flush=True)
        report.append(row)
    if code == "W18":
        report += ["", "第二至五期另做虚拟切断检查。排除登舰桥后，分别切断 X180、X210 附近一根斜撑，另一根均能保持全舰六面连通。",
                   "分片施工建议从既有支座向外扩展。第四期先接颚铰、翼根和尾柄，避免按 Y 升序先造下垂翼尖。"]
    np.savez_compressed(out / (code + ".npz"), blocks=blocks, palette=palette, ymin=lo, stage=stage)
    (out / (code + ".json")).write_text(json.dumps(meta, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
    return report + [""]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--src", type=Path, default=ROOT/"WondersV4"/"Harbor")
    parser.add_argument("--out", type=Path, default=ROOT/"WondersV5"/"Harbor")
    args = parser.parse_args()
    need(args.src.resolve() != args.out.resolve(), "Refusing to overwrite the source")
    args.out.mkdir(parents=True, exist_ok=True)
    rows = ["# 自由港分期静态核验", "",
            "每一期只增不拆。逐期检查南入口脚下与全部实块六面连通，南口 25×5 格铺面及垫层连续。",
            "全深承托列指从最低地基连续到地坪的列。待支撑延后指本期暂不安装、随相邻支架建成再接入的实块。",
            "步行按四向、每步高差最多一格、净高三格检查。未模拟工单内逐块施工、居民寻路或场地清障。", ""]
    for key in NAMES:
        rows += generate(args.src, args.out, key)
        gc.collect()
    (args.out/"checks.md").write_text("\n".join(rows), encoding="utf-8")
