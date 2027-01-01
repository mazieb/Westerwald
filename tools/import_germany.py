"""Erzeugt ui/GermanyShape.kt aus Natural-Earth-Daten (gemeinfrei, naturalearthdata.com).

Aufruf: python tools/import_germany.py <Ordner mit den ZIP-Dateien>
Gebraucht werden ne_10m_admin_1_states_provinces, ne_10m_land, ne_50m_admin_0_countries,
ne_10m_rivers_lake_centerlines und ne_10m_rivers_europe. Pakete: pyshp, shapely.
"""
import math
import pathlib
import sys

import shapefile
from shapely.geometry import LineString, MultiLineString, box, shape
from shapely.ops import linemerge, unary_union

WEST, EAST, SOUTH, NORTH = 5.2, 15.5, 47.0, 55.4
KX = math.cos(math.radians(51.2)) * 100
KY = 100
CLIP = box(WEST, SOUTH, EAST, NORTH)
src = pathlib.Path(sys.argv[1])
OUT = pathlib.Path(__file__).parent.parent / "app/src/main/java/io/github/mazieb/westerwald/ui/GermanyShape.kt"


def read(name):
    r = shapefile.Reader(str(src / f"{name}.zip"), encoding="utf-8", encodingErrors="replace")
    for sr in r.iterShapeRecords():
        if sr.shape.shapeType == 0:
            continue
        yield {k.lower(): v for k, v in sr.record.as_dict().items()}, shape(sr.shape.__geo_interface__)


def parts(g):
    return list(g.geoms) if hasattr(g, "geoms") else [g]


def path(points, close):
    """SVG-Pfad mit relativen ganzzahligen Schritten."""
    px = [(round((x - WEST) * KX), round((NORTH - y) * KY)) for x, y in points]
    out, last = f"M{px[0][0]} {px[0][1]}l", px[0]
    steps = []
    for p in px[1:]:
        if p != last:
            steps.append(f"{p[0] - last[0]} {p[1] - last[1]}")
            last = p
    return out + " ".join(steps) + ("z" if close else "") if steps else ""


def area(g, tol, smallest):
    rings = []
    for p in parts(g.intersection(CLIP).simplify(tol)):
        if p.geom_type == "Polygon" and p.area >= smallest:
            rings.append(path(p.exterior.coords, True))
            rings += [path(i.coords, True) for i in p.interiors if box(*i.bounds).area >= smallest * 4]
    return "".join(rings)


def lines(g, tol, shortest):
    g = linemerge(g) if g.geom_type == "MultiLineString" else g
    return "".join(path(p.coords, False) for p in parts(g.simplify(tol)) if p.geom_type == "LineString" and p.length >= shortest)


states = [g.buffer(0) for r, g in read("ne_10m_admin_1_states_provinces") if r["iso_a2"] == "DE"]
assert len(states) == 16, len(states)
land = unary_union([g.buffer(0).intersection(CLIP) for _, g in read("ne_10m_land")])
germany = unary_union([s.buffer(0.002) for s in states]).intersection(land)
inner = unary_union([s.boundary for s in states]).difference(germany.boundary.buffer(0.03))
abroad = unary_union([g.buffer(0).boundary.intersection(CLIP) for r, g in read("ne_50m_admin_0_countries")
                      if r["iso_a2"] not in ("DE", "-99") and g.intersects(CLIP)])
abroad = abroad.difference(germany.buffer(0.08)).intersection(land.buffer(-0.04))

NAMES = {"rhine", "rhein", "elbe", "danube", "donau", "weser", "main", "mosel", "moselle", "neckar", "ems", "oder", "odra", "inn", "fulda", "werra", "saale", "isar", "lech"}
rivers = []
for name in ("ne_10m_rivers_lake_centerlines", "ne_10m_rivers_europe"):
    for r, g in read(name):
        n = {str(r.get(k) or "").lower() for k in ("name", "name_en", "name_de")}
        if n & NAMES and g.intersects(CLIP):
            rivers.append(g.intersection(germany.buffer(0.05)))
flat = [p for g in rivers for p in parts(g) if isinstance(p, LineString)]
river = unary_union(MultiLineString(flat))

data = {
    "LAND": area(land, 0.02, 0.01), "GERMANY": area(germany, 0.012, 0.003),
    "STATES": lines(inner, 0.02, 0.1), "ABROAD": lines(abroad, 0.03, 0.2), "RIVERS": lines(river, 0.02, 0.15),
}


def chunk(s, n=180):
    return " +\n        ".join(f'"{s[i:i + n]}"' for i in range(0, len(s), n))


OUT.write_text(
    "package io.github.mazieb.westerwald.ui\n\n"
    "/**\n * Umriss, Ländergrenzen und Flüsse für die Deutschlandkarte. Erzeugt von tools/import_germany.py\n"
    " * aus Natural Earth (gemeinfrei). Nicht von Hand ändern.\n */\n"
    "internal object GermanyShape {\n"
    f"    const val WEST = {WEST}\n    const val NORTH = {NORTH}\n    const val X_PER_DEGREE = {KX:.3f}\n    const val Y_PER_DEGREE = {KY:.1f}\n"
    f"    const val WIDTH = {(EAST - WEST) * KX:.1f}f\n    const val HEIGHT = {(NORTH - SOUTH) * KY:.1f}f\n\n"
    + "".join(f"    const val {k} =\n        {chunk(v)}\n" for k, v in data.items())
    + "}\n", encoding="utf-8")
print({k: len(v) for k, v in data.items()}, len(flat))
