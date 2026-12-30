"""Render the actual MCC wonder arrays using CPU orthographic voxel projection.

python -B render.py W13 W16
python -B render.py --all --views main top
python -B render.py W11 --views front side --size 2048 --force

North is up on overhead plans. The main camera looks from southeast toward
the entrance (southwest for the ship); front is due south, side due east.
The inputs are never changed.
Materials use RGB averages read from a local Minecraft installation, not images
of the textures. All geometry is full voxels; glass has one translucent layer.
"""
from __future__ import annotations

import argparse
import hashlib
from io import BytesIO
from pathlib import Path
import re
import sys
import time
from zipfile import ZipFile

import numpy as np

MCC = Path.cwd()
OUTPUTS = MCC / "outputs/sovereign/WondersV3"
CLIENT = MCC.parent / "realm-1.0/.gradle-user/caches/neoformruntime/artifacts/minecraft_1.21.1_client.jar"
sys.path.insert(0, str(OUTPUTS / "pydeps"))
sys.path.insert(1, str(OUTPUTS.parent / "WondersV2/pydeps"))
from PIL import Image, ImageChops, ImageFilter
from PIL.PngImagePlugin import PngInfo

VIEWS = ("main", "top", "front", "side")
AXES = (0, 1, 2)  # Y Z X, throughout
LAMP = {"sea_lantern": (240, 255, 248), "shroomlight": (255, 190, 87),
        "glowstone": (255, 208, 111), "ochre_froglight": (255, 229, 159),
        "pearlescent_froglight": (255, 212, 249), "verdant_froglight": (194, 255, 225),
        "lantern": (255, 193, 86), "magma_block": (200, 79, 32),
        "end_rod": (253, 254, 255), "soul_lantern": (94, 246, 255)}
TINT = {"oak_leaves": (78, 128, 52), "jungle_leaves": (66, 132, 49),
        "spruce_leaves": (49, 99, 75), "dark_oak_leaves": (52, 98, 43),
        "birch_leaves": (112, 151, 69), "grass_block": (113, 162, 69),
        "water": (52, 125, 188), "lava": (255, 118, 31)}
ALIASES = {"smooth_quartz": "quartz_block",
           "smooth_sandstone": "sandstone_top", "smooth_red_sandstone": "red_sandstone_top",
           "snow_block": "snow", "magma_block": "magma"}


def colour(jar, name, top):
    if name in LAMP or name in TINT:
        return LAMP.get(name, TINT.get(name))
    key = ALIASES.get(name, name).removeprefix("waxed_")
    if key.endswith("_wood"):
        key = key[:-5] + "_log"
    suffixes = ("_top", "", "_side", "_front") if top and not name.endswith("_wood") else ("_side", "", "_top", "_front")
    for suffix in suffixes:
        try:
            texture = jar.read("assets/minecraft/textures/block/" + key + suffix + ".png")
        except KeyError:
            continue
        with Image.open(BytesIO(texture)) as source:
            values = np.asarray(source.convert("RGBA"), np.float32).reshape(-1, 4)
        rgb = values[values[:, 3] > 0, :3]
        if rgb.size:
            return np.sqrt(np.mean(rgb * rgb, axis=0))
    return None


def materials(jar, palette):
    cols = np.zeros((3, len(palette), 3), np.float32)
    alpha = np.ones(len(palette), np.float32)
    glow = np.zeros(len(palette), np.uint8)
    alpha[0] = 0
    for i, state in enumerate(palette[1:], 1):
        name = state.split("[", 1)[0].removeprefix("minecraft:")
        for d in AXES:
            is_cap = d == 0
            if "_log" in name and "axis=" in state:
                is_cap = "axis=" + "yzx"[d] in state
            c = colour(jar, name, is_cap)
            if c is None:
                if d == 0:
                    print(f"  Missing average colour: {name}, using warm gray", flush=True)
                c = (145, 136, 127)
            cols[d, i] = c
        if "glass" in name or name == "water":
            alpha[i] = .36 if name == "glass" else .55 if name in {"tinted_glass", "white_stained_glass"} else .72
        if name in LAMP or name == "lava":
            glow[i] = 1
    # Lift blackstone's deep shadows and leave headroom for sunlit highlights.
    gray = np.mean(cols, axis=-1, keepdims=True)
    cols = np.clip(8 + (cols + (cols - gray) * .09) * 1.015, 8, 255)
    return cols, alpha, glow


def load(path):
    with np.load(path, allow_pickle=False) as source:
        blocks = source["blocks"]
        palette = source["palette"].astype(str).tolist()
    if (blocks.ndim != 3 or not np.issubdtype(blocks.dtype, np.integer)
            or blocks.min() < 0 or blocks.max() >= len(palette)
            or palette[0].split("[", 1)[0] not in {"air", "minecraft:air"}):
        raise ValueError(f"Invalid voxel array {path}")
    dtype = np.uint8 if len(palette) <= 256 else np.uint16
    return np.pad(blocks.astype(dtype, copy=False), 1), palette


def face_table(blocks, material):
    """One entry per potentially visible face. Higher ids are closer along every positive-axis ray."""
    cols, alpha, lamps = material
    opaque = alpha == 1
    h, depth, width = blocks.shape
    grid = blocks.ravel()
    stride = np.array([depth * width, width, 1], np.int32)
    solid = np.flatnonzero(grid).astype(np.int32)
    if not len(solid):
        raise ValueError("Empty model")
    y, z, x = solid // stride[0], (solid // width) % depth, solid % width
    points = np.stack((y, z, x), axis=1)
    mat = grid[solid]
    # Orthographic sunlight from the southwest. A compact depth map in light
    # space captures the silhouettes of bridges, ribs and other overhangs.
    mask = opaque[mat]
    us = 2 * x + y
    vs = 2 * z - y + h
    light = np.zeros((depth * 2 + h + 4, width * 2 + h + 4), np.int16)
    np.maximum.at(light, (vs[mask], us[mask]), y[mask].astype(np.int16))
    for axis in (0, 1):
        light = np.maximum(np.maximum(np.roll(light, 1, axis), np.roll(light, -1, axis)), light)
    sky = np.zeros((depth, width), np.int16)
    np.maximum.at(sky, (z[mask], x[mask]), y[mask].astype(np.int16))
    # Painter key independent of view. No backface is visible from our four cameras.
    positions, directions, types, light_levels = [], [], [], []
    for d in AXES:
        neighbours = grid[solid + stride[d]]
        selected = np.flatnonzero((neighbours == 0) | (mask & ~opaque[neighbours]))
        if not selected.size:
            continue
        pts = points[selected]
        ys, zs, xs = pts.T
        normal = solid[selected] + stride[d]
        tangent = [stride[a] for a in AXES if a != d]
        ao = np.zeros(len(selected), np.float32)
        for step in tangent:
            for sign in (-1, 1):
                ao += opaque[grid[normal + sign * step]]
        roof = sky[zs + int(d == 1), xs + int(d == 2)] > ys + 1
        u, v = us[selected] + int(d == 2), vs[selected] + int(d == 1)
        shadow = np.zeros(len(selected), np.float32)
        if d != 2:
            for du, dv in ((0, 0), (1, 0), (0, -1), (1, -1)):
                shadow += light[v + dv, u + du] > ys + 1
        # World-space variation stays locked to the block across all views.
        speckle = (((xs * 1597) ^ (ys * 3109) ^ (zs * 5003)) % 47 - 23).astype(np.float32) * .00135
        illumination = (1 + speckle - .062 * ao - .095 * roof - .068 * shadow)
        positions.append(pts.astype(np.int16))
        directions.append(np.full(len(selected), d, np.uint8))
        types.append(mat[selected])
        light_levels.append(illumination)
    points = np.concatenate(positions)
    rank = np.argsort(points.sum(axis=1, dtype=np.int32), kind="stable")
    pos = np.zeros((len(rank) + 1, 3), np.int16)
    pos[1:] = points[rank]
    face = np.r_[np.uint8(3), np.concatenate(directions)[rank]]
    item = np.r_[np.uint16(0), np.concatenate(types)[rank]]
    shade = np.r_[np.float32(0), np.concatenate(light_levels)[rank]]
    rgb = np.zeros(pos.shape, np.float32)
    rgb[1:] = cols[face[1:], item[1:]]
    strength = lamps[item]
    # Sunlit tops, neutral south facades, cool eastern fill.
    lighting = np.asarray([[1.13, 1.10, 1.06], [1.01, .992, .976], [.735, .774, .83], [0, 0, 0]], np.float32)
    rgb *= np.where(strength[:, None] != 0, 1, lighting[face] * shade[:, None])
    rgb += np.maximum(0, 1 - shade[:, None]) * np.asarray([8, 13, 21], np.float32)
    rgb[0] = 0
    if len(pos) >= 1 << 24:
        raise ValueError("More than 16 million visible faces")
    return pos, face, rgb, alpha[item], strength


def camera(view, k, dragon=False):
    if view == "main":
        if dragon:
            # A lower, wider turn separates the dragon from the gap in the sky.
            a = max(1, round(k * .27))
            b = round((2 * (k * k - a * a)) ** .5)
            return np.array([[0, -b], [-k, a], [k, a]], dtype=np.int32)
        # Integral projected basis means one exact, crack-free footprint per
        # face direction, shared by every voxel. Azimuth 26.565 deg from +Z.
        a = max(1, round(k * .39))
        b = round((5 * (k * k - a * a)) ** .5)
        return np.array([[0, -b], [-k, 2 * a], [2 * k, a]], dtype=np.int32)
    return np.array({"top": [[0, 0], [0, k], [k, 0]],
                     "front": [[0, -k], [0, 0], [k, 0]],
                     "side": [[0, -k], [-k, 0], [0, 0]]}[view], dtype=np.int32)


def stencil(basis, axis):
    # Pixel centres mapped back to the two in-plane coordinates. Offset by
    # a fraction of a sample to keep the half-open edge rule unambiguous.
    a, b = [basis[d] for d in AXES if d != axis]
    det = a[0] * b[1] - b[0] * a[1]
    if det == 0:
        return None
    corners = np.array([(0, 0), a, b, a + b])
    x0, y0 = corners.min(axis=0)
    x1, y1 = corners.max(axis=0)
    j, i = np.mgrid[y0:y1, x0:x1]
    u = ((i + .4531) * b[1] - (j + .5273) * b[0]) / det
    v = ((j + .5273) * a[0] - (i + .4531) * a[1]) / det
    hit = (u >= 0) & (u < 1) & (v >= 0) & (v < 1)
    u, v = u[hit], v[hit]
    # A slight hand-built edge and procedural pixel grain, no copied texture tiles.
    hashes = (np.floor(9 * u) * 17 + np.floor(9 * v) * 7 + np.floor(8 * u) * np.floor(11 * v)) % 13
    relief = 128 + (hashes - 6) * .7 - 15 * ((u < .063) | (v < .063)) + 9 * ((u > .94) | (v > .94))
    return (i[hit] + basis[axis, 0]).astype(np.int32), (j[hit] + basis[axis, 1]).astype(np.int32), relief.astype(np.uint32)


def project(pos, face, view, size, samples, dragon):
    # Fit the true occupied silhouette rather than the footprint's empty corners.
    take = np.flatnonzero(face != 3) if view == "main" else np.flatnonzero(face == ("top", "front", "side").index(view))
    occupied = pos[take].astype(np.int32)
    unit = camera(view, 100, dragon)
    rough = np.ptp(occupied @ unit, axis=0) + np.abs(unit).sum(axis=0)
    k = max(2, min(64, round(size * samples * 96 / rough.max())))
    basis = camera(view, k, dragon)
    projected = pos.astype(np.int32) @ basis
    p = projected[take]
    low = p.min(axis=0) + np.minimum(0, basis).sum(axis=0)
    high = p.max(axis=0) + np.maximum(0, basis).sum(axis=0)
    extent = high - low
    shape = np.maximum(extent + np.ceil(extent.max() * .062), extent.max() * .64).astype(np.int32) + 4
    projected += ((shape - extent) // 2 - low).astype(np.int32)
    target = tuple(map(int, np.maximum(1, np.rint(shape * (size / shape.max())))))
    return projected, basis, int(shape[0]), int(shape[1]), target


def rasterize(projected, basis, width, height, face, alpha):
    # Packed unsigned key = sorted depth id + procedural brightness. The two
    # buffers retain the nearest solid and nearest translucent surface.
    base = np.zeros(width * height, np.uint32)
    glass = np.zeros_like(base)
    offsets = projected[:, 1] * width + projected[:, 0]
    for d in AXES:
        stamp = stencil(basis, d)
        if stamp is None:
            continue
        i, j, detail = stamp
        delta = i + j * width
        count = max(1, 650_000 // len(delta))
        for transparent, buffer in ((False, base), (True, glass)):
            ids = np.flatnonzero((face == d) & ((alpha < 1) == transparent)).astype(np.uint32)
            for first in range(0, len(ids), count):
                indices = ids[first:first + count]
                dest = offsets[indices, None] + delta
                values = (indices[:, None] << 8) + detail
                np.maximum.at(buffer, dest.ravel(), values.ravel())
    return base.reshape(height, width), glass.reshape(height, width)


def paint(base, glass, rgb, alpha, lamps, target, view):
    height, width = base.shape
    out = np.empty((height, width, 3), np.uint8)
    emission = np.zeros_like(out)
    x = (np.arange(width, dtype=np.float32) / width - .5)[None, :]
    top = np.array([34, 53, 75], np.float32)
    blue = np.array([66, 82, 85], np.float32)
    for start in range(0, height, 96):
        section = slice(start, min(start + 96, height))
        y = np.arange(section.start, section.stop, dtype=np.float32)[:, None] / height
        daylight = np.exp(-((y - .63) ** 2 * 4.9 + x * x * 1.8))
        if view != "top":
            daylight -= .55 * np.exp(-((y - .895) ** 2 * 120 + x * x * 8))
        bg = top + daylight[:, :, None] * blue
        key = base[section]
        idx = key >> 8
        level = ((key & 255).astype(np.float32) / 128)[:, :, None]
        pixels = np.where(idx[:, :, None] == 0, bg, rgb[idx] * level)
        light = pixels * lamps[idx][:, :, None]
        g = glass[section]
        seen = g > key
        if np.any(seen):
            gk = g[seen]
            gi = gk >> 8
            detail = (gk & 255).astype(np.float32)
            k = alpha[gi, None]
            edge = ((detail > 132) | (detail < 122)).astype(np.float32)[:, None]
            color = rgb[gi] * (detail / 128)[:, None] + edge * 27
            pixels[seen] = pixels[seen] * (1 - k) + color * k
            light[seen] *= 1 - k
        out[section] = np.clip(pixels, 0, 255)
        emission[section] = np.clip(light, 0, 255)
    picture = Image.fromarray(out).resize(target, Image.Resampling.LANCZOS)
    if emission.any():
        glow = Image.fromarray(emission).resize((target[0] // 3, target[1] // 3), Image.Resampling.BOX)
        glow = glow.filter(ImageFilter.GaussianBlur(max(target) / 410)).resize(target, Image.Resampling.BILINEAR)
        picture = ImageChops.screen(picture, glow.point(lambda t: .66 * t))
    return picture


def draw(table, view, size, samples, dragon=False):
    pos, face, rgb, alpha, lamps = table
    projected, basis, width, height, target = project(pos, face, view, size, samples, dragon)
    base, glass = rasterize(projected, basis, width, height, face, alpha)
    return paint(base, glass, rgb, alpha, lamps, target, view)


def current(path, token):
    try:
        with Image.open(path) as image:
            if image.info.get("MCC.preview") != token:
                return False
            image.verify()
            return True
    except (OSError, SyntaxError, ValueError):
        return False


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("codes", nargs="*", metavar="Wxx")
    parser.add_argument("--all", action="store_true", help="All existing Wxx.npz files")
    parser.add_argument("--root", type=Path, default=OUTPUTS)
    parser.add_argument("--client", type=Path, default=CLIENT, help="Minecraft 1.21.1 client jar for local RGB averages")
    parser.add_argument("--views", nargs="+", choices=VIEWS, default=["main", "top"])
    parser.add_argument("--size", type=int, default=1800, help="Final long edge, in pixels")
    parser.add_argument("--samples", type=float, default=1.8, help="Linear supersampling")
    parser.add_argument("--force", action="store_true", help="Rebuild requested views even if current")
    args = parser.parse_args()
    if not args.all and not args.codes:
        parser.error("Supply e.g. W01 W02, or --all")
    if not 640 <= args.size <= 4096 or not 1 <= args.samples <= 3 or args.size * args.samples > 4900:
        parser.error("Use size 640..4096, samples 1..3, total <= 4900")
    files = {}
    for path in sorted(args.root.glob("*/W[0-9][0-9].npz")):
        if path.stem in files:
            parser.error("Ambiguous code: " + path.stem)
        files[path.stem] = path
    wanted = sorted(files) if args.all else [code.upper() for code in args.codes]
    for code in wanted:
        if not re.fullmatch("W(0[1-9]|1[0-9]|2[01])", code) or code not in files:
            parser.error("Missing wonder: " + code)
    if not args.client.is_file():
        parser.error("Missing local assets, use --client PATH")
    dest = args.root / "renders"
    dest.mkdir(exist_ok=True)
    recipe = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()[:16]
    with ZipFile(args.client) as jar:
        for code in wanted:
            path = files[code]
            model = hashlib.sha256(path.read_bytes()).hexdigest()
            version = f"{model}:{recipe}:{args.client.stat().st_mtime_ns}:{args.size}:{args.samples}"
            jobs = {}
            for view in args.views:
                name = dest / (code + ("" if view == "main" else "-" + view) + ".png")
                if args.force or not current(name, version + ":" + view):
                    jobs[view] = name
            if not jobs:
                continue
            start = time.perf_counter()
            blocks, palette = load(path)
            material = materials(jar, palette)
            table = face_table(blocks, material)
            west = None
            if code == "W18" and "main" in jobs:
                west = face_table(blocks[:, :, ::-1].copy(), material)
            del blocks
            print(f"{code}  {len(table[0]) - 1:,} faces  {time.perf_counter()-start:.2f}s", flush=True)
            for view, name in jobs.items():
                t = time.perf_counter()
                if west is not None and view == "main":
                    # Camera southwest toward the bow. Reverse the projected
                    # screen axis too, preserving the handedness of the vessel.
                    image = draw(west, view, args.size, args.samples).transpose(Image.Transpose.FLIP_LEFT_RIGHT)
                else:
                    image = draw(table, view, args.size, args.samples, dragon=code == "W03")
                info = PngInfo()
                info.add_text("MCC.preview", version + ":" + view)
                info.add_text("Description", f"{code} {view} voxel preview, not an in-game screenshot")
                image.save(name, format="PNG", compress_level=4, pnginfo=info)
                print(f"  {name.name} {image.width}x{image.height} {time.perf_counter()-t:.2f}s", flush=True)
                del image
            del table, west


if __name__ == "__main__":
    main()
