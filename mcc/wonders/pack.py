"""Convert YZX voxel arrays to Structurize 1.0.839 decoration blueprints.

python -B pack.py --self-test
python -B pack.py East W19               # selected nations and/or wonders
python -B pack.py --ready                # complete NPZ/JSON pairs so far
python -B pack.py                        # all 21, fail on missing inputs
python -B pack.py --check                # re-read all 21 without writing

Requires NumPy. Each headerless Wxx.tsv lives in blueprints/mcc_wonders/index
and is mirrored at the pack root for offline tools.
Each line is relative path, anchor X/Y/Z, non-placeholder count. Add XYZ to
the world's NW corner at floor level (local Y=0) exactly once. Rotation NONE.
index/Wxx.sha256 covers the exact TSV bytes followed by the compressed
blueprints in line order, so material-only changes also invalidate a revision.
"""
import argparse
import gzip
import hashlib
import io
import json
import os
from pathlib import Path
import re
import struct
import tempfile
import zipfile

import numpy as np


ROOT = Path.cwd() / "outputs/sovereign/WondersV3"
NATIONS = ("East", "West", "North", "Sand", "Forest", "Harbor", "End")
CODES = {f"W{i+1:02}": NATIONS[i // 3] for i in range(3 * len(NATIONS))}
PACK = "mcc_wonders"
MANIFEST = dict(name=PACK, icon="", authors=["MCC"], desc="MCC Wonders V2",
                version=1, mods=["structurize", "minecolonies"], **{"pack-format": 1})
EDGE = 32
KEEP = "structurize:blocksubstitution"
FILE = re.compile(r"y(\d{3})_z(\d{3})_x(\d{3})\.blueprint")


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def state(text, allowed=None):
    match = re.fullmatch(r"minecraft:([a-z0-9_]+)(?:\[([^\]]+)\])?", text)
    require(match and (allowed is None or match[1] in allowed), f"unknown vanilla block {text}")
    block = {"Name": "minecraft:" + match[1]}
    if match[2]:
        props = {}
        for pair in match[2].split(","):
            key, _, value = pair.strip().partition("=")
            require(re.fullmatch(r"[a-z0-9_]+=-?[a-z0-9_]+", pair.strip()) and key not in props,
                    f"invalid property {text}")
            props[key] = value
        block["Properties"] = props
    return block


# Structurize v1 uses an unsigned short per cell, in Java big-endian int pairs.
# All generated NBT strings are ASCII (the localized titles stay in JSON).
def text(s):
    value = s.encode("ascii")
    return struct.pack(">H", len(value)) + value


def tag(kind, key, payload):
    return bytes([kind]) + text(key) + payload


def nbt_list(key, kind, values):
    return tag(9, key, struct.pack(">Bi", kind if values else 0, len(values)) + b"".join(values))


def block_nbt(block):
    payload = tag(8, "Name", text(block["Name"]))
    if "Properties" in block:
        props = b"".join(tag(8, k, text(v)) for k, v in sorted(block["Properties"].items()))
        payload += tag(10, "Properties", props + b"\0")
    return payload + b"\0"


def encode(name, ids, palette, author="MCC"):
    sy, sz, sx = ids.shape
    offset = b"".join(tag(3, axis, struct.pack(">i", n))
                      for axis, n in zip("xyz", (sx // 2, 0, sz // 2)))
    raw = ids.astype(">u2", copy=False).tobytes() + b"\0\0" * (ids.size % 2)
    # Keep the Java writer's field order to make the SkyLab fixture byte-comparable.
    return tag(10, "", b"".join((
        tag(2, "size_z", struct.pack(">h", sz)), nbt_list("required_mods", 0, []),
        tag(2, "size_y", struct.pack(">h", sy)),
        tag(11, "blocks", struct.pack(">i", len(raw) // 4) + raw),
        tag(2, "size_x", struct.pack(">h", sx)), tag(1, "version", b"\1"),
        tag(3, "mcversion", struct.pack(">i", 3955)),
        tag(10, "optional_data", tag(10, "structurize",
            tag(10, "primary_offset", offset + b"\0") + b"\0") + b"\0"),
        nbt_list("entities", 0, []), nbt_list("architects", 8, [text(author)]),
        nbt_list("tile_entities", 0, []), tag(8, "name", text(name)),
        nbt_list("palette", 10, [block_nbt(b) for b in palette]), b"\0")))


def decode(data):
    """Read just the NBT types used here, from the actual compressed bytes."""
    f = io.BytesIO(gzip.decompress(data))

    def integer(n):
        raw = f.read(n)
        require(len(raw) == n, "truncated NBT")
        return int.from_bytes(raw, "big", signed=True)

    def payload(kind):
        if kind in (1, 2, 3):
            return integer(1 << (kind - 1))
        if kind == 8:
            return f.read(integer(2)).decode("ascii")
        if kind == 9:
            item, count = integer(1), integer(4)
            require(0 <= count <= 32768, "invalid list length")
            return [payload(item) for _ in range(count)]
        if kind == 10:
            fields = {}
            while (child := integer(1)):
                key = payload(8)
                require(key not in fields, f"duplicate tag {key}")
                fields[key] = payload(child)
            return fields
        if kind == 11:
            count = integer(4)
            require(0 < count <= EDGE**3 // 2, "invalid cell count")
            return np.frombuffer(f.read(count * 4), dtype=">u4", count=count)
        raise ValueError(f"unexpected NBT tag {kind}")

    require(integer(1) == 10 and payload(8) == "", "invalid NBT root")
    b = payload(10)
    require(not f.read(1) and b["version"] == 1 and b["mcversion"] == 3955, "wrong blueprint format")
    shape = tuple(b["size_" + axis] for axis in "yzx")
    require(all(1 <= n <= EDGE for n in shape), f"invalid size {shape}")
    pairs = b["blocks"]
    cells = np.empty(len(pairs) * 2, dtype=np.uint16)
    cells[::2], cells[1::2] = pairs >> 16, pairs & 65535
    n = int(np.prod(shape))
    require(cells.size == n + n % 2 and not cells[n:].any(), "wrong packing or padding")
    return b, cells[:n].reshape(shape)


def check_metadata(code, blocks, ymin, meta):
    """Fail before publication if the paired JSON is stale or a reserved volume is filled."""
    h, d, w = blocks.shape
    for key in ("size", "size_xzy", "sizeXZY", "sizeXYZ"):
        if key in meta:
            require(meta[key] == ([w,h,d] if key == "sizeXYZ" else [w,d,h]),
                    f"{code} inconsistent {key}")
    require(meta.get("ymax", ymin+h-1) == ymin+h-1, f"{code} inconsistent ymax")
    for key in ("count", "blockCount", "block_count"):
        if key in meta:
            require(meta[key] == np.count_nonzero(blocks), f"{code} inconsistent {key}")
    x, y, z = meta["entrance"]
    y -= ymin
    require(0 <= x < w and 0 <= z < d and 0 < y < h-1 and blocks[y-1,z,x]
            and not blocks[y:y+2,z,x].any(), f"{code} invalid or obstructed entrance")
    for area in meta["reserves"]:
        x0, y0, z0 = area["min"]
        x1, y1, z1 = area["max"]
        require(0 <= x0 <= x1 < w and 0 <= z0 <= z1 < d and ymin <= y0 <= y1 < ymin+h,
                f"{code} out-of-bounds reserve {area}")
        require(not blocks[y0-ymin:y1-ymin+1, z0:z1+1, x0:x1+1].any(),
                f"{code} obstructed reserve {area}")


def placement_guide(code, meta, blocks, ymin):
    """Local block coordinates; UI guides must not alter the geometry receipt."""
    h, d, w = blocks.shape
    lines = []
    def append(kind, name, tip, p, q):
        require(all(isinstance(v, int) for v in (*p,*q)), f"{code} expected integers: {p}, {q}")
        require(0 <= p[0] <= q[0] < w and ymin <= p[1] <= q[1] < ymin+h and 0 <= p[2] <= q[2] < d,
                f"{code} bad guide position {p} {q}")
        fields = [kind, name, tip, *map(str, p), *map(str,q)]
        require(all(isinstance(x,str) and not any(c in x for c in "\t\r\n") for x in fields), f"{code} bad field: {name}")
        lines.append("\t".join(fields)+"\n")
    ops=meta.get("operational", {})
    for dev in ops.get("equipment", []):
        pos=dev["pos"]
        append("设备",dev["name"],dev["role"],pos,pos)
        x,y,z=pos
        require(not blocks[y-ymin,z,x], f"{code} equipment obstructed: {dev}")
    for name,pos in ops.get("stations", {}).items():
        append("操作",name,"操作站位 · 保持脚下有地面，头顶通畅",pos,pos)
    for name,access in ops.get("maintenance", {}).items():
        append("检修",name,access["entry"],access["pos"],access["pos"])
    for box in meta["reserves"]:
        append("预留",box["name"],"按两角圈定空间 · 施工时请保留净空",box["min"],box["max"])
    return "".join(lines).encode("utf-8")


def sections(code, blocks, palette, ymin):
    entries, files = [], {}
    for origin in np.ndindex(*(1 + (n - 1) // EDGE for n in blocks.shape)):
        grid = np.array(origin) * EDGE
        piece = blocks[tuple(slice(i, i+EDGE) for i in grid)]
        if not piece.any():
            continue
        occupied = np.nonzero(piece)
        lo = np.array([a.min() for a in occupied])
        piece = piece[tuple(slice(i, a.max()+1) for i, a in zip(lo, occupied))]
        used = np.unique(piece)
        if used[0] != 0:
            used = np.insert(used, 0, 0)
        ids = np.searchsorted(used, piece)
        name = "y%03d_z%03d_x%03d" % origin
        path = f"{code.lower()}/{name}.blueprint"
        data = encode(code.lower() + "_" + name, ids, [palette[i] for i in used])
        files[path] = gzip.compress(data, compresslevel=6, mtime=0)
        y, z, x = grid + lo
        entries.append((y+ymin, z+piece.shape[1]//2, x+piece.shape[2]//2, path, len(occupied[0])))
    require(entries, f"{code} has no construction blocks")
    index = "".join(f"{p}\t{x}\t{y}\t{z}\t{n}\n" for y, z, x, p, n in sorted(entries))
    return index, files


def verify(code, blocks, palette, ymin, index, read):
    # Each path identifies one disjoint source cell. Matching every cropped
    # cuboid plus the total nonzero count also checks omitted margins/empty cells.
    seen, count, last = set(), 0, None
    revision = hashlib.sha256(index.encode("ascii"))
    expected = {json.dumps(b, sort_keys=True): i for i, b in enumerate(palette)}
    require(len(expected) == len(palette), f"{code} duplicate palette entries")
    for line in index.splitlines():
        path, *coords = line.split("\t")
        x, y, z, amount = map(int, coords)
        folder, file = path.split("/")
        match = FILE.fullmatch(file)
        require(folder == code.lower() and match and path not in seen, f"invalid path {path}")
        require(last is None or y >= last, f"out of order {path}")
        last = y
        seen.add(path)
        data = read(path)
        revision.update(data)
        b, cells = decode(data)
        offset = b["optional_data"]["structurize"]["primary_offset"]
        sy, sz, sx = cells.shape
        require(offset == dict(x=sx//2, y=0, z=sz//2), f"bad offset {path}")
        lo = np.array([y-ymin-offset["y"], z-offset["z"], x-offset["x"]])
        hi = lo + cells.shape
        grid = np.array(match.groups(), int) * EDGE
        require((lo >= grid).all() and (hi <= grid+EDGE).all() and (hi <= blocks.shape).all(),
                f"out of bounds {path}")
        require(b["palette"][0] == {"Name": KEEP} and not b["entities"] and not b["tile_entities"],
                f"unsafe placeholder or entities {path}")
        lut = np.array([expected[json.dumps(v, sort_keys=True)] for v in b["palette"]])
        source = blocks[tuple(slice(start, stop) for start, stop in zip(lo, hi))]
        require(np.array_equal(source, lut[cells]), f"round-trip mismatch {path}")
        require(amount == np.count_nonzero(cells) > 0, f"count mismatch {path}")
        count += amount
    require(count == np.count_nonzero(blocks) > 0, f"{code} missing blocks")
    return seen, count, revision.hexdigest()


def save(path, data):
    if path.exists() and path.read_bytes() == data:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = tempfile.NamedTemporaryFile(dir=path.parent, delete=False)
    try:
        with temp:
            temp.write(data)
        os.replace(temp.name, path)
    finally:
        Path(temp.name).unlink(missing_ok=True)


def convert(root, code, check, allowed):
    base = root / CODES[code] / code
    meta = json.loads(base.with_suffix(".json").read_text("utf-8-sig"))
    require(meta.get("code", code) == code and all(k in meta for k in ("name", "entrance", "reserves")),
            f"{code} incomplete metadata")
    with np.load(base.with_suffix(".npz"), allow_pickle=False) as source:
        blocks, names = source["blocks"], source["palette"]
        ymin = source["ymin"].item() if "ymin" in source else meta["ymin"]
    require(isinstance(ymin, int) and meta.get("ymin", ymin) == ymin, f"{code} inconsistent ymin")
    require(blocks.ndim == 3 and blocks.dtype.kind in "ui" and blocks.size and
            0 <= blocks.min() <= blocks.max() < len(names) <= 32768, f"{code} invalid block indices")
    require(names.ndim == 1 and names.dtype.kind in "US", f"{code} palette must be a string array")
    check_metadata(code, blocks, ymin, meta)
    names = names.astype(str).tolist()
    air = {"minecraft:air", "minecraft:void_air", "minecraft:cave_air"}
    require(names[0] == "minecraft:air" and not any(n.partition("[")[0] in air for n in names[1:]),
            f"{code} air must only be at index zero")
    palette = [{"Name": KEEP}] + [state(s, allowed) for s in names[1:]]
    out = root / "pack"
    bp = out / "blueprints" / PACK
    table = out / f"{code}.tsv"
    guide = bp / "index" / f"{code}.rooms.tsv"
    guide_bytes = placement_guide(code,meta,blocks,ymin)
    digest = bp / "index" / f"{code}.sha256"
    if not check:
        index, files = sections(code, blocks, palette, ymin)
        _, _, revision = verify(code, blocks, palette, ymin, index, files.__getitem__)
        save(bp / "pack.json", (json.dumps(MANIFEST, indent=2)+"\n").encode("ascii"))
        for path, data in files.items():
            save(bp / path, data)
        save(table, index.encode("ascii"))
        save(bp / "index" / table.name, index.encode("ascii"))
        save(guide,guide_bytes)
        save(digest, (revision + "\n").encode("ascii"))
        for p in (bp / code.lower()).glob("*.blueprint"):
            if FILE.fullmatch(p.name) and p.relative_to(bp).as_posix() not in files:
                p.unlink()
    require(json.loads((bp / "pack.json").read_text("utf-8")) == MANIFEST, "unexpected manifest")
    index_bytes = (bp / "index" / table.name).read_bytes()
    require(index_bytes == table.read_bytes(), f"{code} index mismatch")
    seen, count, revision = verify(code, blocks, palette, ymin, index_bytes.decode("ascii"),
                                   lambda p: (bp / p).read_bytes())
    require(guide.read_bytes()==guide_bytes,f"{code} guide mismatch")
    require(digest.read_bytes() == (revision + "\n").encode("ascii"), f"{code} revision mismatch")
    actual = {p.relative_to(bp).as_posix() for p in (bp / code.lower()).glob("*.blueprint")}
    require(seen == actual, f"{code} extra or missing files")
    print(f"{code} OK   {len(seen)} sections   {count} blocks   ymin={ymin}   YZX={blocks.shape}",
          flush=True)
    return len(seen), count


def self_test(root):
    sample = np.zeros((2, 3, 3), dtype=np.uint8)
    sample[0] = 1
    sample[1, 1, 1] = 1
    palette = [{"Name": KEEP}, state("minecraft:cherry_planks")]
    encoded = encode("bare12", sample, palette, "SkyLab")
    # Fixed reference dimensions allow checks without a local QA instance.
    reference = "3810ca8baa2811a1016350dbb1c1981f866443e04712b33aebe2555ea3b444e1"
    require(hashlib.sha256(encoded).hexdigest() == reference, "Java SkyLab reference mismatch")
    print("SkyLab bare12 Java NBT reference OK")
    samples = list((root.parent / "SkyLab/client/blueprints/sky_mcc/lab").glob("*-bare12-*.blueprint"))
    if samples:
        data = samples[0].read_bytes()
        require(gzip.decompress(data) == encoded, "Java SkyLab byte comparison failed")
        require(np.array_equal(decode(data)[1], sample), "SkyLab decode failed")
        print("SkyLab bare12 Java NBT byte comparison OK")
    blocks = np.zeros((67, 39, 38), dtype=np.uint16)
    blocks[0, 0, 0] = blocks[2, 2, 2] = blocks[66, 38, 37] = 1
    blocks[31:33, 31:33, 31:33] = 2
    palette = [{"Name": KEEP}, state("minecraft:oak_log[axis=x]"),
               state("minecraft:oak_stairs[facing=north,half=top,shape=straight,waterlogged=false]")]
    index, files = sections("W01", blocks, palette, -51)
    revision = verify("W01", blocks, palette, -51, index, files.__getitem__)[2]
    require(index.endswith("w01/y002_z001_x001.blueprint\t37\t15\t38\t1\n"), "wrong anchor")
    palette[1] = state("minecraft:oak_log[axis=y]")
    changed, new_files = sections("W01", blocks, palette, -51)
    new_revision = verify("W01", blocks, palette, -51, changed, new_files.__getitem__)[2]
    require(index == changed and revision != new_revision, "missed a property-only revision")
    print("Cross-grid anchors, odd padding, properties, placeholders, negative Y and revisions OK")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("targets", nargs="*", help="East, West, North, Sand, Forest, Harbor, End, W01..W21")
    parser.add_argument("--root", type=Path, default=ROOT, help="WondersV3 input and pack output directory")
    parser.add_argument("--check", action="store_true", help="read-only check of existing pack")
    parser.add_argument("--self-test", action="store_true", help="isolated codec checks only, writes nothing")
    parser.add_argument("--ready", action="store_true", help="skip missing input pairs")
    parser.add_argument("--client-jar", type=Path, help="check vanilla block IDs against Minecraft 1.21.1")
    args = parser.parse_args()
    if args.self_test:
        return self_test(args.root)
    allowed = None
    if args.client_jar:
        with zipfile.ZipFile(args.client_jar) as jar:
            require(json.loads(jar.read("version.json"))["world_version"] == 3955, "need 1.21.1 client")
            allowed = {Path(f).stem for f in jar.namelist() if f.startswith("assets/minecraft/blockstates/")}
    targets = {t.upper() for t in args.targets}
    unknown = targets.difference(CODES, (n.upper() for n in NATIONS))
    if unknown:
        parser.error(f"unknown selection {unknown}")
    total, inputs = [], {}
    for code, nation in CODES.items():
        if targets and code not in targets and nation.upper() not in targets:
            continue
        base = args.root / nation / code
        if args.ready and (not base.with_suffix(".json").is_file() or
                           not zipfile.is_zipfile(base.with_suffix(".npz"))):
            continue
        for suffix in (".npz", ".json"):
            path = base.with_suffix(suffix)
            inputs[path] = path.stat().st_mtime_ns
        total.append(convert(args.root, code, args.check, allowed))
    changed = {p.stem for p, stamp in inputs.items() if p.stat().st_mtime_ns != stamp}
    require(not changed, f"inputs changed during conversion, rerun for {sorted(changed)}")
    print(f"{len(total)} wonders, {sum(t[0] for t in total)} sections, {sum(t[1] for t in total)} blocks")


if __name__ == "__main__":
    main()
