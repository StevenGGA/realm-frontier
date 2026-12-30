"""Add staged Structurize orders to an existing MCC wonders pack.

python -B -X utf8 stage_pack.py --root PATH [--only W04] [--check]

Only Wxx.stages.tsv, Wxx.stages.sha256 and wxx/sNN_nNNN.blueprint are
written. The manifest, legacy orders and room guides belong to the base pack.
All coordinates below are YZX, except the TSV and Structurize offset (XYZ).
"""
import argparse
import gzip
import hashlib
import io
import json
import math
from pathlib import Path

import numpy as np

import pack
from pack import require


LIMITS = (256, 208, 208)
VOLUME = 2_650_000


def load(base):
    code = base.name
    meta = json.loads(base.with_suffix(".json").read_text("utf-8-sig"))
    require(meta.get("code", code) == code, f"{code} wrong metadata")
    titles = meta.get("stages")
    require(isinstance(titles, list) and len(titles) in (3, 5)
            and all(isinstance(t, str) and t.strip() and not set("\t\r\n\0").intersection(t)
                    for t in titles), f"{code} expected three or five single-line stage names")
    with np.load(base.with_suffix(".npz"), allow_pickle=False) as src:
        blocks, stage, names = src["blocks"], src["stage"], src["palette"]
        ymin = src["ymin"].item() if "ymin" in src else meta["ymin"]
    require(type(ymin) is int and meta.get("ymin", ymin) == ymin, f"{code} inconsistent ymin")
    require(names.ndim == 1 and names.dtype.kind in "US" and 1 < len(names) <= 32768,
            f"{code} bad palette")
    require(blocks.ndim == 3 and blocks.dtype.kind in "ui" and blocks.size
            and 0 <= blocks.min() <= blocks.max() < len(names), f"{code} bad blocks")
    require(stage.shape == blocks.shape and stage.dtype == np.uint8
            and stage.max() <= len(titles) and np.array_equal(stage != 0, blocks != 0),
            f"{code} stage must be uint8 YZX, zero exactly at empty cells")
    require(all((stage == n).any() for n in range(1, len(titles)+1)), f"{code} empty stage")
    pack.check_metadata(code, blocks, ymin, meta)
    names = names.astype(str).tolist()
    air = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}
    require(names[0] == "minecraft:air" and all(n.partition("[")[0] not in air for n in names[1:]),
            f"{code} air must only occur at index 0")
    palette = [{"Name": pack.KEEP}] + [pack.state(name) for name in names[1:]]
    require(len({json.dumps(b, sort_keys=True) for b in palette}) == len(palette),
            f"{code} duplicate block state")
    return blocks, stage, palette, ymin, titles


def fits(shape):
    return all(1 <= n <= limit for n, limit in zip(shape, LIMITS)) and math.prod(shape) <= VOLUME


def bounds(mask):
    """Smallest half-open box containing an occupied mask."""
    edges = [np.flatnonzero(mask.any(axis=axes)) for axes in ((1, 2), (0, 2), (0, 1))]
    return tuple(int(a[0]) for a in edges), tuple(int(a[-1])+1 for a in edges)


def region(lo, hi):
    return tuple(slice(start, stop) for start, stop in zip(lo, hi))


def layer_stats(mask, lo, hi):
    """For each candidate XZ grid, record per-tile bounds and counts at each Y.

    Include coarser grids so a narrowing upper storey can be built in one
    order even when the foundation requires several side-by-side orders.
    """
    y0, z0, x0 = lo
    y1, z1, x1 = hi
    rows = np.arange(y0, y1)
    starts, lower, upper, counts = [], [], [], []
    # Permit one extra row/column. It can absorb a tall overhang into
    # the main build instead of leaving a few blocks in a separate Y band.
    max_z = min(z1-z0, 1 + math.ceil((z1-z0) / LIMITS[1]))
    max_x = min(x1-x0, 1 + math.ceil((x1-x0) / LIMITS[2]))
    for nz in range(1, max_z + 1):
        for nx in range(1, max_x + 1):
            starts.append(len(counts))
            for iz, ix in np.ndindex(nz, nx):
                z = z0 + (z1-z0)*iz//nz
                x = x0 + (x1-x0)*ix//nx
                tile = mask[y0:y1, z:z0+(z1-z0)*(iz+1)//nz, x:x0+(x1-x0)*(ix+1)//nx]
                count = np.count_nonzero(tile, axis=(1, 2))
                counts.append(count)
                zs, xs = tile.any(axis=2), tile.any(axis=1)
                first = np.column_stack((rows, z+zs.argmax(1), x+xs.argmax(1)))
                end = np.column_stack((rows+1, z+zs.shape[1]-zs[:, ::-1].argmax(1),
                                       x+xs.shape[1]-xs[:, ::-1].argmax(1)))
                first[count == 0] = mask.shape
                end[count == 0] = 0
                lower.append(first)
                upper.append(end)
    return starts, np.array(lower), np.array(upper), np.array(counts)


def partition(mask):
    lo, hi = bounds(mask)
    if fits(tuple(b-a for a, b in zip(lo, hi))):
        return [(lo, hi)]

    # Dynamic programming over contiguous horizontal bands. For every possible
    # top and grid, price only the occupied, tightly cropped boxes. Within a
    # band the tiles never overlap. No upper band precedes its supporting band.
    starts, low, high, counts = layer_stats(mask, lo, hi)
    height = counts.shape[1]
    cost = np.zeros(height+1)
    plan = {}
    for start in reversed(range(height)):
        first = np.minimum.accumulate(low[:, start:], axis=1)
        end = np.maximum.accumulate(high[:, start:], axis=1)
        sizes = np.maximum(0, end-first)
        volumes = sizes.prod(axis=2)
        amount = counts[:, start:].cumsum(axis=1)
        # One unit per order. Prefer balanced loads, lower bands and less padding.
        # Total tie-break is < 1 even for the maximum 1000 numbered orders.
        overhead = sizes[:, :, 0]/LIMITS[0] + volumes/VOLUME
        price = np.where(amount > 0, 1 + 0.1/(amount+1000) + 1e-5*overhead, 0)
        price[(volumes > VOLUME) | (sizes > LIMITS).any(axis=2)] = np.inf
        scores = np.add.reduceat(price, starts, axis=0) + cost[start+1:]
        grid, step = np.unravel_index(scores.argmin(), scores.shape)
        cost[start] = scores[grid, step]
        tiles = slice(starts[grid], starts[grid+1] if grid+1 < len(starts) else None)
        plan[start] = start+step+1, [(tuple(map(int, a)), tuple(map(int, b)))
                                    for a, b in zip(first[tiles, step], end[tiles, step])
                                    if b[0] > a[0]]
    boxes, start = [], 0
    while start < height:
        start, band = plan[start]
        boxes.extend(band)
    require(0 < len(boxes) <= 1000, "stage exceeds order numbering range")
    return sorted(boxes)


def sections(code, blocks, stage, palette, ymin, titles):
    lines, files = [], {}
    for number, title in enumerate(titles, 1):
        for index, (lo, hi) in enumerate(partition(stage == number)):
            part = region(lo, hi)
            # A previous stage, future stage or void is always a KEEP cell,
            # including below the local floor. Never insert a clearing layer.
            piece = np.where(stage[part] == number, blocks[part], 0)
            present = np.zeros(len(palette), dtype=bool)
            present[piece] = present[0] = True
            used = np.flatnonzero(present)
            ids = np.zeros(len(palette), dtype=np.uint16)
            ids[used] = np.arange(len(used))
            name = f"s{number:02}_n{index:03}"
            path = f"{code.lower()}/{name}.blueprint"
            data = pack.encode(f"{code.lower()}_{name}", ids[piece], [palette[i] for i in used])
            files[path] = gzip.compress(data, compresslevel=6, mtime=0)
            y, z, x = lo
            h, d, w = piece.shape
            fields = (number, title, path, x+w//2, y+ymin, z+d//2, np.count_nonzero(piece), w, h, d)
            lines.append("\t".join(map(str, fields))+"\n")
    return "".join(lines).encode("utf-8"), files


def decode(data):
    """Independent NBT reader for v1 orders larger than pack.decode's 32³.

    Read the int array as big-endian short pairs (including odd padding).
    """
    stream = io.BytesIO(gzip.decompress(data))

    def take(n):
        require(n >= 0, "negative NBT length")
        raw = stream.read(n)
        require(len(raw) == n, "truncated blueprint")
        return raw

    def integer(n):
        return int.from_bytes(take(n), "big", signed=True)

    def read(kind):
        if kind in (1, 2, 3):
            return integer(1 << (kind-1))
        if kind == 8:
            return take(integer(2)).decode("ascii")
        if kind == 9:
            child, length = integer(1), integer(4)
            require(0 <= length <= 32768, "bad list size")
            return [read(child) for _ in range(length)]
        if kind == 10:
            fields = {}
            while (child := integer(1)):
                key = read(8)
                require(key not in fields, f"duplicate NBT tag {key}")
                fields[key] = read(child)
            return fields
        if kind == 11:
            pairs = integer(4)
            require(0 < pairs <= (VOLUME+1)//2, "invalid block array length")
            return np.frombuffer(take(4*pairs), dtype=">u2")
        raise ValueError(f"unexpected NBT tag type {kind}")

    require(integer(1) == 10 and read(8) == "", "bad NBT root")
    bp = read(10)
    require(not stream.read(1) and bp["version"] == 1 and bp["mcversion"] == 3955,
            "expected a 1.21.1 Structurize blueprint")
    shape = tuple(bp["size_"+axis] for axis in "yzx")
    require(fits(shape), f"invalid blueprint dimensions {shape}")
    count = math.prod(shape)
    ids = bp["blocks"]
    require(ids.size == count + count%2 and not ids[count:].any(), "bad packing or padding")
    return bp, ids[:count].reshape(shape)


def verify(code, blocks, stage, palette, ymin, titles, table, read):
    """Validate the indexed files without running the planner or encoder.

    Disjoint boxes per stage plus exact interior comparisons and a total
    count prove that every source block appears exactly once.
    """
    require(table.endswith(b"\n") and b"\r" not in table, f"{code} expected UTF-8 LF")
    revision = hashlib.sha256(table)
    order_counts = [0]*len(titles)
    previous, total = 0, 0
    boxes = []
    for line in table.decode("utf-8")[:-1].split("\n"):
        fields = line.split("\t")
        require(len(fields) == 10, f"{code} expected 10 fields in {line!r}")
        number, title, path = fields[:3]
        n = int(number)
        require(1 <= n <= len(titles) and n in (previous, previous+1)
                and title == titles[n-1], f"{code} wrong stage or title {line!r}")
        if n != previous:
            boxes.clear()
            previous = n
        name = f"s{n:02}_n{order_counts[n-1]:03}"
        require(order_counts[n-1] < 1000 and path == f"{code.lower()}/{name}.blueprint",
                f"{code} wrong sequence or path {path}")
        order_counts[n-1] += 1
        x, y, z, amount, w, h, d = map(int, fields[3:])
        require(number == str(n) and fields[3:] == list(map(str, (x, y, z, amount, w, h, d))),
                f"noncanonical numbers {path}")
        data = read(path)
        revision.update(data)
        bp, cells = decode(data)
        require(cells.shape == (h, d, w) and bp["name"] == f"{code.lower()}_{name}",
                f"wrong name or size {path}")
        require(bp["optional_data"]["structurize"]["primary_offset"] == dict(x=w//2, y=0, z=d//2),
                f"bad local anchor {path}")
        lo = (y-ymin, z-d//2, x-w//2)
        hi = tuple(a+b for a, b in zip(lo, cells.shape))
        require(all(0 <= a < b <= limit for a, b, limit in zip(lo, hi, blocks.shape)),
                f"anchor out of bounds {path}")
        require(not boxes or boxes[-1][0][0] <= lo[0], f"not bottom up {path}")
        for a, b in boxes:
            require(any(i >= j or k >= l for i, j, k, l in zip(lo, b, a, hi)),
                    f"overlapping orders within stage {path}")
        boxes.append((lo, hi))
        part = region(lo, hi)
        added = stage[part] == n
        require(np.count_nonzero(added) == amount > 0 and np.array_equal(added, cells != 0),
                f"wrong additions or placeholders {path}")
        require(bounds(added) == ((0, 0, 0), cells.shape), f"uncropped order {path}")
        require(not bp["entities"] and not bp["tile_entities"] and not bp["required_mods"]
                and bp["palette"][0] == {"Name": pack.KEEP}, f"unsafe placeholder or entity {path}")
        # Compare full states, including every property, independent of palette order.
        lookup = np.array([palette.index(state) for state in bp["palette"]])
        require(len(set(lookup)) == len(lookup) and cells.max() < len(lookup)
                and np.array_equal(lookup[cells[added]], blocks[part][added]),
                f"material mismatch {path}")
        total += amount
    require(all(order_counts) and total == np.count_nonzero(blocks), f"{code} incomplete coverage")
    return order_counts, total, (revision.hexdigest()+"\n").encode("ascii")


def convert(root, code, check):
    base = root / pack.CODES[code] / code
    source = load(base)
    target = root / "pack" / "blueprints" / pack.PACK
    table = target / "index" / f"{code}.stages.tsv"
    digest = table.with_suffix(".sha256")
    if not check:
        index, files = sections(code, *source)
        _, _, receipt = verify(code, *source, index, files.__getitem__)
        for path, data in files.items():
            pack.save(target / path, data)
        pack.save(table, index)
        pack.save(digest, receipt)
    counts, total, receipt = verify(code, *source, table.read_bytes(), lambda p: (target / p).read_bytes())
    require(digest.read_bytes() == receipt, f"{code} stage digest mismatch")
    print(f"{code} OK  orders={counts}  blocks={total}  ymin={source[3]}", flush=True)
    return sum(counts), total


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--root", type=Path, required=True, help="WondersV5 directory")
    parser.add_argument("--only", type=str.upper, choices=pack.CODES, metavar="Wxx")
    parser.add_argument("--check", action="store_true", help="only read and verify staged orders")
    args = parser.parse_args()
    codes = [args.only] if args.only else list(pack.CODES)
    inputs = [args.root / pack.CODES[c] / (c+suffix) for c in codes for suffix in (".json", ".npz")]
    stamps = {p: p.stat().st_mtime_ns for p in inputs}
    results = [convert(args.root, c, args.check) for c in codes]
    changed = [p.name for p in stamps if p.stat().st_mtime_ns != stamps[p]]
    require(not changed, f"source changed during conversion, rerun for {changed}")
    print(f"{len(results)} wonders, {sum(a for a, _ in results)} orders, {sum(b for _, b in results)} blocks")


if __name__ == "__main__":
    main()
