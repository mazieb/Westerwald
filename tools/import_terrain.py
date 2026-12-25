#!/usr/bin/env python3
"""Erzeugt Relief und Bodenbedeckung für die Landschaftskarte eines Levels.

Höhen: Terrain Tiles auf AWS Open Data (Terrarium-PNG, Zoom 13).
Wald, Wasser, Acker: Overture Maps (base/land, land_cover, land_use, water), überwiegend OpenStreetMap (ODbL).

Aufruf: python tools/import_terrain.py app/src/main/assets/levels/goldhausen.json app/src/main/assets/levels/goldhausen-terrain.json
"""
import io
import json
import math
import sys
import urllib.request
from concurrent.futures import ThreadPoolExecutor

import numpy as np
import shapely
from PIL import Image
from shapely import wkb

from import_overture import Proj, read

COVER_M = 25     # Rasterweite der Bodenbedeckung
HEIGHT_M = 50    # Rasterweite der Höhen
ZOOM = 13
DIGITS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"


def lonlat(p, x, y):
    """Umkehrung der lokalen Projektion durch zwei bekannte Punkte (sie ist linear)."""
    x0, y0 = p.fwd(p.lon0, p.lat0)
    x1, y1 = p.fwd(p.lon0 + 0.1, p.lat0 + 0.1)
    return p.lon0 + 0.1 * (x - x0) / (x1 - x0), p.lat0 + 0.1 * (y - y0) / (y1 - y0)


def heights(p, xs, ys):
    n = 2 ** ZOOM
    lon, lat = lonlat(p, xs, ys)
    tx = (lon + 180) / 360 * n * 256 - 0.5
    ty = (1 - np.arcsinh(np.tan(np.radians(lat))) / math.pi) / 2 * n * 256 - 0.5
    x0, x1, y0, y1 = int(tx.min()) // 256, int(tx.max() + 1) // 256, int(ty.min()) // 256, int(ty.max() + 1) // 256

    def tile(k):
        url = f"https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{ZOOM}/{k[0]}/{k[1]}.png"
        a = np.asarray(Image.open(io.BytesIO(urllib.request.urlopen(url).read())).convert("RGB")).astype(float)
        return k, a[:, :, 0] * 256 + a[:, :, 1] + a[:, :, 2] / 256 - 32768

    dem = np.zeros(((y1 - y0 + 1) * 256, (x1 - x0 + 1) * 256))
    with ThreadPoolExecutor(8) as ex:
        for (x, y), a in ex.map(tile, [(x, y) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1)]):
            dem[(y - y0) * 256:(y - y0 + 1) * 256, (x - x0) * 256:(x - x0 + 1) * 256] = a
    u, v = tx - x0 * 256, ty - y0 * 256
    i, j = np.floor(u).astype(int), np.floor(v).astype(int)
    i, j = np.clip(i, 0, dem.shape[1] - 2), np.clip(j, 0, dem.shape[0] - 2)
    fu, fv = u - i, v - j
    return (dem[j, i] * (1 - fu) + dem[j, i + 1] * fu) * (1 - fv) + (dem[j + 1, i] * (1 - fu) + dem[j + 1, i + 1] * fu) * fv


def main():
    level = json.load(open(sys.argv[1]))
    b = level["overview"]
    p = Proj(level["origin"]["lat"], level["origin"]["lon"])
    w0, s0 = lonlat(p, b["w"], b["s"])
    e0, n0 = lonlat(p, b["e"], b["n"])
    bbox = (w0, s0, e0, n0)

    gx, gy = np.meshgrid(np.arange(b["w"], b["e"] + 1, HEIGHT_M), np.arange(b["s"], b["n"] + 1, HEIGHT_M))
    h = heights(p, gx.astype(float), gy.astype(float))
    base = math.floor(h.min())
    dm = np.round((h - base) * 2).astype(int)  # halbe Meter, zwei Zeichen je Punkt
    rows = ["".join(DIGITS[v // 62] + DIGITS[v % 62] for v in r) for r in dm]

    cx, cy = np.meshgrid(np.arange(b["w"] + COVER_M / 2, b["e"], COVER_M), np.arange(b["s"] + COVER_M / 2, b["n"], COVER_M))
    cover = np.full(cx.shape, "m", dtype="<U1")  # Wiese, solange nichts anderes bekannt ist

    def paint(typ, col, mapping):
        shapes = []
        for r in read("base", typ, bbox, ["geometry", col]):
            code = mapping.get(r[col])
            g = wkb.loads(r["geometry"]) if code else None
            if code and g.geom_type in ("Polygon", "MultiPolygon"):
                shapes.append((code, p.geom(g)))
        for code, g in sorted(shapes, key=lambda s: -s[1].area):
            shapely.prepare(g)
            cover[shapely.contains_xy(g, cx, cy)] = code
        print(typ, len(shapes))

    paint("land_cover", "subtype", {"forest": "f", "crop": "a", "shrub": "s", "wetland": "m", "grass": "m"})
    paint("land_use", "class", {
        "farmland": "a", "meadow": "m", "grass": "m", "quarry": "q", "clay_pit": "q", "residential": "r", "industrial": "i", "commercial": "c", "retail": "c",
        "orchard": "o", "park": "g", "pitch": "g", "cemetery": "g", "recreation_ground": "g",
    })
    paint("land", "subtype", {"forest": "f", "shrub": "s"})
    paint("water", "subtype", {k: "w" for k in ("lake", "pond", "reservoir", "river", "water", "stream", "canal", "human_made")})

    streams = []
    for r in read("base", "water", bbox, ["geometry", "subtype"]):
        g = wkb.loads(r["geometry"])
        if r["subtype"] not in ("stream", "river") or g.geom_type not in ("LineString", "MultiLineString"):
            continue
        g = shapely.intersection(shapely.simplify(p.geom(g), 4), shapely.box(b["w"], b["s"], b["e"], b["n"]))
        for part in getattr(g, "geoms", [g]):
            if part.geom_type == "LineString" and part.length > 60:
                streams.append([round(v) for c in part.coords for v in c[:2]])

    out = {"version": 1, "base": base, "heightM": HEIGHT_M, "coverM": COVER_M, "heights": rows, "cover": ["".join(r) for r in cover], "streams": streams}
    json.dump(out, open(sys.argv[2], "w"), separators=(",", ":"))
    v, c = np.unique(cover, return_counts=True)
    print("Höhe", h.min(), h.max(), "Bäche", len(streams), {k: f"{n / cover.size:.0%}" for k, n in zip(v, c)})


if __name__ == "__main__":
    main()
