#!/usr/bin/env python3
"""Erzeugt ein Spiel-Level aus Overture-Maps-Daten (öffentlich auf Amazon S3).

Overture-Daten stammen überwiegend aus OpenStreetMap (ODbL, © OpenStreetMap-Mitwirkende).
Gelesen werden Gebäude, Straßen, Landnutzung und Strominfrastruktur um ein Umspannwerk.
Aus Gebäudegruppen werden Ortsnetzstationen abgeleitet und über ein Mittelspannungsnetz
verbunden. Diese Teile sind GESCHÄTZT und im Level als solche markiert.

Aufruf (siehe README): python tools/import_overture.py --out app/src/main/assets/levels/goldhausen.json
"""
import argparse
import json
import math
import os
import pickle
import sys

import numpy as np
import pyarrow.compute as pc
import pyarrow.dataset as ds
import pyarrow.fs as pafs
from shapely import wkb
from shapely.geometry import LineString, MultiLineString, Point, Polygon, box
import shapely

RELEASE = "2026-12-16.0"
# Ungefähre Lage des Umspannwerks (UW Goldhausen, 110/20 kV). Es wird per Name gesucht.
UW_NAME = "UW Goldhausen"
UW_GUESS = (50.4622, 7.8658)  # lat, lon

OVERVIEW_HALF = (5000.0, 4500.0)  # m
CORE_CENTER = (250.0, 30.0)       # m, relativ zum Umspannwerk
CORE_HALF = (900.0, 780.0)        # m

BUILDING_TYPES = ["house", "apartments", "commercial", "industrial", "farm", "other"]
STD_ONS_KVA = [100, 160, 250, 400, 630, 800, 1000]
STD_UW_KVA = [10000, 16000, 25000, 40000, 63000]
STD_MV_KW = [3000, 5000, 8000, 12000]
# Effektive Spitzenlast je Gebäude (kW), Stand heute. Wächst im Spiel (Wärmepumpen, E-Autos).
HOUSE_KW = 2.5


def s3fs():
    kw = dict(anonymous=True, region="us-west-2")
    proxy = os.environ.get("HTTPS_PROXY") or os.environ.get("https_proxy")
    if proxy:
        kw["proxy_options"] = proxy
    ca = "/root/.ccr/ca-bundle.crt"
    if os.path.exists(ca):
        kw["tls_ca_file_path"] = ca
    return pafs.S3FileSystem(**kw)


def read(theme, typ, bbox, columns, extra=None, cache=None):
    if cache and os.path.exists(cache):
        return pickle.load(open(cache, "rb"))
    w, s, e, n = bbox
    path = f"overturemaps-us-west-2/release/{RELEASE}/theme={theme}/type={typ}/"
    d = ds.dataset(path, filesystem=s3fs(), partitioning="hive")
    f = (pc.field("bbox", "xmin") < e) & (pc.field("bbox", "xmax") > w) & \
        (pc.field("bbox", "ymin") < n) & (pc.field("bbox", "ymax") > s)
    if extra is not None:
        f = f & extra
    rows = d.to_table(filter=f, columns=columns).to_pylist()
    if cache:
        pickle.dump(rows, open(cache, "wb"))
    return rows


def tags(r):
    return dict(r.get("source_tags") or [])


def name_of(r):
    n = (r.get("names") or {}).get("primary")
    return n or tags(r).get("name")


class Proj:
    def __init__(self, lat0, lon0):
        self.lat0, self.lon0 = lat0, lon0
        self.kx = 111320.0 * math.cos(math.radians(lat0))
        self.ky = 110574.0

    def fwd(self, lon, lat):
        return (np.asarray(lon) - self.lon0) * self.kx, (np.asarray(lat) - self.lat0) * self.ky

    def geom(self, g):
        return shapely.transform(g, lambda arr: np.column_stack(self.fwd(arr[:, 0], arr[:, 1])))


def flat(coords, nd=1):
    out = []
    for x, y in coords:
        out += [round(x, nd), round(y, nd)]
    return out


def lines_of(g):
    if isinstance(g, LineString):
        return [g]
    if isinstance(g, MultiLineString):
        return list(g.geoms)
    return [x for x in getattr(g, "geoms", []) if isinstance(x, LineString)]


def polys_of(g):
    if isinstance(g, Polygon):
        return [g]
    return [x for x in getattr(g, "geoms", []) if isinstance(x, Polygon)]


def classify_landuse(r):
    c = (r.get("class") or "") + "/" + (r.get("subtype") or "")
    c = c.lower()
    if "industrial" in c or "quarry" in c:
        return "ind"
    if "commercial" in c or "retail" in c:
        return "com"
    if "residential" in c:
        return "res"
    if any(k in c for k in ("farmland", "meadow", "grass", "orchard", "agri", "vineyard", "pasture", "greenfield")):
        return "farm"
    if any(k in c for k in ("forest", "wood", "park", "garden", "recreation", "cemetery", "protected", "village_green")):
        return "green"
    if "railway" in c or "construction" in c:
        return "other"
    return "other"


def classify_building(r, area, in_landuse, floors):
    c = (r.get("class") or "").lower()
    if c in ("house", "residential", "detached", "semidetached_house", "terrace", "bungalow"):
        return "house"
    if c in ("apartments", "dormitory"):
        return "apartments"
    if c in ("commercial", "retail", "office", "supermarket", "hotel", "hospital", "school", "kindergarten",
             "university", "civic", "public", "college", "fire_station", "government", "service"):
        return "commercial"
    if c in ("industrial", "warehouse", "factory", "manufacture"):
        return "industrial"
    if c in ("farm", "barn", "stable", "cowshed", "greenhouse", "agricultural", "farm_auxiliary", "silo"):
        return "farm"
    if c in ("garage", "garages", "shed", "roof", "carport", "hut", "cabin", "church", "chapel", "religious",
             "boathouse", "toilets", "transformer_tower", "bunker", "ruins", "kiosk", "parking"):
        return "other"
    # keine Klasse: aus Fläche und Umgebung schätzen
    if in_landuse == "ind":
        return "industrial" if area >= 100 else "other"
    if in_landuse == "com":
        return "commercial" if area >= 80 else "other"
    if area < 35:
        return "other"
    if in_landuse == "farm" and area >= 80:
        return "farm"
    if in_landuse != "res" and area < 90:
        return "other"
    if area > 350:
        return "apartments" if in_landuse == "res" or floors >= 3 else "commercial"
    return "house"


def peak_kw(t, area, floors):
    if t == "house":
        return HOUSE_KW
    if t == "apartments":
        units = max(4.0, area * max(floors, 2) / 85.0)
        return 1.6 * units
    if t == "commercial":
        return max(5.0, 0.035 * area)
    if t == "industrial":
        return max(20.0, 0.06 * area)
    if t == "farm":
        return 6.0 + 0.01 * area
    return 0.0


def residents(t, area, floors):
    if t == "house":
        return 2.4
    if t == "apartments":
        return 2.0 * max(4.0, area * max(floors, 2) / 85.0)
    return 0.0


def kmeans(pts, k, init, iters=30):
    centers = np.array(init, dtype=float)
    while len(centers) < k:  # Farthest-Point-Initialisierung
        d = np.min(np.linalg.norm(pts[:, None, :] - centers[None, :, :], axis=2), axis=1)
        centers = np.vstack([centers, pts[int(np.argmax(d))]])
    for _ in range(iters):
        dist = np.linalg.norm(pts[:, None, :] - centers[None, :, :], axis=2)
        lab = np.argmin(dist, axis=1)
        for j in range(len(centers)):
            m = pts[lab == j]
            if len(m):
                centers[j] = m.mean(axis=0)
    dist = np.linalg.norm(pts[:, None, :] - centers[None, :, :], axis=2)
    return centers, np.argmin(dist, axis=1)


def std_at_least(options, need):
    for o in options:
        if o >= need:
            return o
    return options[-1]


def mst(nodes_xy):
    n = len(nodes_xy)
    inside = [0]
    edges = []
    best = {i: (math.dist(nodes_xy[0], nodes_xy[i]), 0) for i in range(1, n)}
    while best:
        i = min(best, key=lambda k: best[k][0])
        d, j = best.pop(i)
        edges.append((j, i))
        for k in best:
            dk = math.dist(nodes_xy[i], nodes_xy[k])
            if dk < best[k][0]:
                best[k] = (dk, i)
    return edges


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--cache", default=None, help="Verzeichnis für zwischengespeicherte Rohdaten")
    ap.add_argument("--debug-png", default=None)
    a = ap.parse_args()
    cache = lambda n: (os.path.join(a.cache, n + ".pkl") if a.cache else None)
    if a.cache:
        os.makedirs(a.cache, exist_ok=True)

    lat0, lon0 = UW_GUESS
    big = (lon0 - 0.09, lat0 - 0.05, lon0 + 0.09, lat0 + 0.05)
    # 1. Umspannwerk finden und Ursprung festlegen
    infra = read("base", "infrastructure", big,
                 ["id", "subtype", "class", "names", "source_tags", "geometry", "bbox"],
                 pc.field("subtype") == "power", cache("power"))
    uw = None
    for r in infra:
        if r["class"] == "substation" and name_of(r) == UW_NAME:
            uw = r
    if uw is None:
        sys.exit("Umspannwerk nicht gefunden: " + UW_NAME)
    c = wkb.loads(uw["geometry"]).centroid
    P = Proj(c.y, c.x)
    ov = box(-OVERVIEW_HALF[0], -OVERVIEW_HALF[1], OVERVIEW_HALF[0], OVERVIEW_HALF[1])
    core = box(CORE_CENTER[0] - CORE_HALF[0], CORE_CENTER[1] - CORE_HALF[1], CORE_CENTER[0] + CORE_HALF[0], CORE_CENTER[1] + CORE_HALF[1])

    def to_bbox(poly):
        # Rückrechnung der Box in lon/lat (für den S3-Filter)
        x0, y0, x1, y1 = poly.bounds
        return (P.lon0 + x0 / P.kx, P.lat0 + y0 / P.ky, P.lon0 + x1 / P.kx, P.lat0 + y1 / P.ky)

    # 2. Rohdaten
    bld = read("buildings", "building", to_bbox(core.buffer(60)),
               ["id", "geometry", "class", "subtype", "height", "num_floors", "names", "bbox"], None, cache("buildings"))
    seg = read("transportation", "segment", to_bbox(ov),
               ["id", "geometry", "subtype", "class", "names", "bbox"], None, cache("segments"))
    lu = read("base", "land_use", to_bbox(ov), ["id", "geometry", "subtype", "class", "bbox"], None, cache("landuse"))

    # 3. Landnutzung
    landuse = []
    lu_polys = []  # (art, polygon) im Kernbereich für die Gebäudeklassifizierung
    for r in lu:
        k = classify_landuse(r)
        g = P.geom(wkb.loads(r["geometry"]))
        if not g.intersects(ov):
            continue
        in_core = g.intersects(core)
        if k in ("other", "green", "farm") and not in_core:
            continue
        for poly in polys_of(g.intersection(ov)):
            tol = 3.0 if in_core else 12.0
            sp = poly.simplify(tol)
            if sp.is_empty or sp.area < (200 if in_core else 4000):
                continue
            landuse.append({"k": k, "p": flat(sp.exterior.coords)})
            if in_core:
                lu_polys.append((k, sp))
    prio = {"ind": 0, "com": 1, "res": 2, "farm": 3, "green": 4, "other": 5}

    def landuse_at(pt):
        best = None
        for k, poly in lu_polys:
            if poly.contains(pt) and (best is None or prio[k] < prio[best]):
                best = k
        return best

    # 4. Straßen
    streets = []
    main_cls = {"motorway", "trunk", "primary", "secondary", "tertiary", "motorway_link", "trunk_link", "primary_link"}
    street_cls = {"residential", "unclassified", "living_street", "service", "pedestrian"}
    named_segments = []  # (LineString, Name) für ONS-Namen
    for r in seg:
        g = P.geom(wkb.loads(r["geometry"]))
        if not g.intersects(ov):
            continue
        if r["subtype"] == "rail":
            cat = 3
        elif r["subtype"] != "road":
            continue
        elif r["class"] in main_cls:
            cat = 0
        elif r["class"] in street_cls:
            cat = 1
        else:
            cat = 2
        in_core = g.intersects(core)
        if not in_core and cat > 0 and cat != 3:
            continue  # außerhalb des Kerns nur Hauptstraßen und Bahn
        nm = name_of(r)
        for ln in lines_of(g.intersection(ov)):
            sp = ln.simplify(1.5 if in_core else 8.0)
            if sp.length < 3:
                continue
            item = {"c": cat, "p": flat(sp.coords)}
            if nm and cat <= 1:
                item["n"] = nm
                named_segments.append((sp, nm))
            streets.append(item)

    # 5. Gebäude im Kern
    buildings = []
    floors_of = {}
    for r in bld:
        g = P.geom(wkb.loads(r["geometry"]))
        if not g.intersects(core):
            continue
        poly = polys_of(g)[0] if polys_of(g) else None
        if poly is None or poly.area < 12:
            continue
        cen = poly.centroid
        if not core.contains(cen):
            continue
        floors = int(r.get("num_floors") or 0) or (int(round((r.get("height") or 0) / 3.0)) if r.get("height") else 0)
        t = classify_building(r, poly.area, landuse_at(cen), floors)
        rect = poly.minimum_rotated_rectangle
        pts = list(rect.exterior.coords)[:4]
        e1 = (pts[1][0] - pts[0][0], pts[1][1] - pts[0][1])
        e2 = (pts[2][0] - pts[1][0], pts[2][1] - pts[1][1])
        w, h = math.hypot(*e1), math.hypot(*e2)
        ang = math.degrees(math.atan2(e1[1], e1[0]))
        buildings.append({"t": t, "x": cen.x, "y": cen.y, "w": w, "h": h, "a": ang, "area": poly.area,
                          "floors": floors, "kw": peak_kw(t, poly.area, floors),
                          "res": residents(t, poly.area, floors)})

    # 6. Strom: Umspannwerk, 110-kV-Leitung, Kraftwerke
    hv_lines = []
    for r in infra:
        if r["class"] != "power_line":
            continue
        volts = [int(v) for v in tags(r).get("voltage", "").replace(",", ";").split(";") if v.strip().isdigit()]
        if not volts or max(volts) < 110000:
            continue
        g = P.geom(wkb.loads(r["geometry"]))
        for ln in lines_of(g):
            if ln.intersects(ov):
                for part in lines_of(ln.intersection(ov)):
                    hv_lines.append(part)
    backdrop = [flat(l.simplify(6.0).coords) for l in hv_lines if l.length > 30]

    # Weg vom UW nach außen: Segmente an den Endpunkten verketten
    uw_pt = Point(0, 0)
    uw_geom = P.geom(wkb.loads(uw["geometry"]))
    pieces = [l for l in hv_lines if l.length > 0.5]
    tol = 12.0

    def end_pts(l):
        return [Point(l.coords[0]), Point(l.coords[-1])]

    start = [i for i, l in enumerate(pieces) if l.distance(uw_geom) < 150]
    best_chain, best_far = [], 0
    for s0 in start:
        for direction in (0, 1):
            chain, used = [pieces[s0]], {s0}
            cur = Point(pieces[s0].coords[-1 if direction == 0 else 0])
            while True:
                nxt = None
                for i, l in enumerate(pieces):
                    if i in used:
                        continue
                    for which, ep in enumerate(end_pts(l)):
                        if ep.distance(cur) < tol:
                            nxt = (i, which)
                            break
                    if nxt:
                        break
                if not nxt:
                    break
                i, which = nxt
                used.add(i)
                l = pieces[i]
                coords = list(l.coords)
                if which == 1:
                    coords.reverse()
                chain.append(LineString(coords))
                cur = Point(coords[-1])
            far = Point(chain[-1].coords[-1]).distance(uw_pt)
            if far > best_far:
                best_far, best_chain = far, chain
    if not best_chain:
        sys.exit("Keine 110-kV-Leitung am UW gefunden")
    coords = []
    first = best_chain[0]
    # Richtung: vom UW weg
    c0 = Point(first.coords[0]).distance(uw_pt)
    c1 = Point(first.coords[-1]).distance(uw_pt)
    seq = [list(l.coords) for l in best_chain]
    if c1 < c0:
        seq[0].reverse()
    path = [(0.0, 0.0)] + [tuple(p) for p in seq[0]]
    for part in seq[1:]:
        path += [tuple(p) for p in part[1:]]
    hv_path = LineString(path).simplify(4.0)
    hv_xy = list(hv_path.coords)
    infeed_xy = hv_xy[-1]

    plants = []
    seen_clusters = []
    for r in infra:
        if r["class"] not in ("plant", "generator"):
            continue
        t = tags(r)
        src = t.get("generator:source") or t.get("plant:source") or ""
        if "solar" not in src and r["class"] == "generator":
            continue
        g = P.geom(wkb.loads(r["geometry"]))
        if not g.intersects(ov):
            continue
        cen = g.centroid
        if r["class"] == "plant" and "solar" not in src and "solar" not in (name_of(r) or "").lower():
            continue
        if r["class"] == "plant":
            plants.append({"x": cen.x, "y": cen.y, "kw": int(min(8000, max(500, g.area * 0.1))), "name": name_of(r) or "Solarpark"})
        else:
            if all(math.dist((cen.x, cen.y), s) > 300 for s in seen_clusters):
                seen_clusters.append((cen.x, cen.y))
    for cx, cy in seen_clusters:
        if all(math.dist((cx, cy), (p["x"], p["y"])) > 300 for p in plants):
            plants.append({"x": cx, "y": cy, "kw": 1000, "name": "Solarpark"})
    plants = [p for p in plants if math.hypot(p["x"], p["y"]) < 4000]

    # 7. Ortsnetzstationen ableiten
    load_b = [b for b in buildings if b["kw"] > 0]
    pts = np.array([[b["x"], b["y"]] for b in load_b])
    total_kw = sum(b["kw"] for b in load_b)
    real_ons = []
    for r in infra:
        if r["class"] == "substation" and tags(r).get("substation") == "minor_distribution":
            cen = P.geom(wkb.loads(r["geometry"])).centroid
            if core.buffer(200).contains(cen):
                real_ons.append((cen.x, cen.y))
    # doppelte Einträge zusammenfassen
    uniq = []
    for p in real_ons:
        if all(math.dist(p, q) > 15 for q in uniq):
            uniq.append(p)
    k = int(min(16, max(6, math.ceil(total_kw / 150.0))))
    centers, lab = kmeans(pts, k, uniq[:k])

    def street_name_near(x, y):
        best, bd = None, 1e9
        for ln, nm in named_segments:
            d = ln.distance(Point(x, y))
            if d < bd:
                best, bd = nm, d
        return best if bd < 120 else None

    stations = [
        {"id": "infeed", "k": "infeed", "n": "Einspeisung Überlandnetz 110 kV", "x": infeed_xy[0], "y": infeed_xy[1],
         "kw": 30000, "ext": 0, "est": 1},
        {"id": "uw", "k": "substation", "n": UW_NAME, "x": 0.0, "y": 0.0, "kw": 0, "ext": 0, "est": 0},
    ]
    ons_ids = []
    for j in range(len(centers)):
        members = [b for b, l in zip(load_b, lab) if l == j]
        if not members:
            continue
        load = sum(b["kw"] for b in members)
        kva = std_at_least(STD_ONS_KVA, load / 0.55 / 0.95)
        cx, cy = float(centers[j][0]), float(centers[j][1])
        real = any(math.dist((cx, cy), p) < 150 for p in uniq)
        nm = street_name_near(cx, cy)
        sid = f"ons{j + 1}"
        ons_ids.append(sid)
        stations.append({"id": sid, "k": "secondary", "n": f"Trafostation {nm}" if nm else f"Trafostation {j + 1}",
                         "x": cx, "y": cy, "kw": int(kva * 0.95), "ext": 0, "est": 0 if real else 1})
        for b in members:
            b["st"] = sid
    st_by_id = {s["id"]: s for s in stations}

    # Umland-Last am UW, so dass der UW-Trafo anfangs gut ausgelastet ist
    village_kw = sum(b["kw"] for b in load_b)
    ext_kw = int(max(4000, village_kw * 1.8))
    uw_need = (village_kw + ext_kw) / 0.55
    st_by_id["uw"]["kw"] = int(std_at_least(STD_UW_KVA, uw_need / 0.95) * 0.95)
    st_by_id["uw"]["ext"] = ext_kw

    # 8. Mittelspannungsnetz (geschätzt): Minimalgerüst + Ringschlüsse
    mv_nodes = ["uw"] + ons_ids
    mv_xy = [(st_by_id[i]["x"], st_by_id[i]["y"]) for i in mv_nodes]
    tree = mst(mv_xy)
    children = {}
    for a_, b_ in tree:
        children.setdefault(a_, []).append(b_)
    node_load = {i: sum(b["kw"] for b in load_b if b.get("st") == mv_nodes[i]) for i in range(len(mv_nodes))}

    def subtree(i):
        return node_load[i] + sum(subtree(c) for c in children.get(i, []))

    lines = []
    lid = 1
    lines.append({"id": lid, "v": "hv", "a": "infeed", "b": "uw", "kw": 40000, "p": flat(hv_xy)})
    lid += 1
    adj = {i: set() for i in range(len(mv_nodes))}
    for a_, b_ in tree:
        cap = std_at_least(STD_MV_KW, subtree(b_) / 0.55)
        lines.append({"id": lid, "v": "mv", "a": mv_nodes[a_], "b": mv_nodes[b_], "kw": cap,
                      "p": flat([mv_xy[a_], mv_xy[b_]])})
        lid += 1
        adj[a_].add(b_)
        adj[b_].add(a_)
    for i in range(1, len(mv_nodes)):
        if len(adj[i]) == 1:
            cands = sorted((math.dist(mv_xy[i], mv_xy[j]), j) for j in range(1, len(mv_nodes)) if j != i and j not in adj[i])
            if cands and cands[0][0] < 420:
                j = cands[0][1]
                lines.append({"id": lid, "v": "mv", "a": mv_nodes[i], "b": mv_nodes[j], "kw": 3000,
                              "p": flat([mv_xy[i], mv_xy[j]])})
                lid += 1
                adj[i].add(j)
                adj[j].add(i)

    plant_out = []
    for p in plants:
        plant_out.append({"id": lid, "t": "solar", "s": "uw", "kw": p["kw"], "x": round(p["x"], 1), "y": round(p["y"], 1),
                          "n": p["name"], "est": 1})
        lid += 1

    # 9. Ausgabe
    sidx = {s["id"]: i for i, s in enumerate(stations)}
    out_b = []
    for b in buildings:
        out_b.append([BUILDING_TYPES.index(b["t"]), round(b["x"], 1), round(b["y"], 1), round(b["w"], 1), round(b["h"], 1),
                      round(b["a"]), round(b["kw"] * 10), sidx.get(b.get("st"), -1), round(b["res"] * 10)])
    out = {
        "version": 1, "id": "goldhausen", "name": "Goldhausen (Westerwald)",
        "attribution": "Daten: Overture Maps Foundation, überwiegend © OpenStreetMap-Mitwirkende (ODbL). "
                       "Ortsnetzstationen und Mittelspannungsnetz sind geschätzt.",
        "origin": {"lat": P.lat0, "lon": P.lon0},
        "overview": {"w": -OVERVIEW_HALF[0], "e": OVERVIEW_HALF[0], "s": -OVERVIEW_HALF[1], "n": OVERVIEW_HALF[1]},
        "core": {"w": CORE_CENTER[0] - CORE_HALF[0], "e": CORE_CENTER[0] + CORE_HALF[0], "s": CORE_CENTER[1] - CORE_HALF[1], "n": CORE_CENTER[1] + CORE_HALF[1]},
        "landuse": landuse, "streets": streets, "hvBackdrop": backdrop,
        "buildings": out_b,
        "stations": [{**s, "x": round(s["x"], 1), "y": round(s["y"], 1)} for s in stations],
        "lines": lines, "plants": plant_out,
        "rules": {"budgetMio": 12.0, "fee": 100, "termMonths": 48},
    }
    os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
    with open(a.out, "w") as f:
        json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
    kb = os.path.getsize(a.out) / 1024
    cnt = {t: sum(1 for b in buildings if b["t"] == t) for t in BUILDING_TYPES}
    print(f"geschrieben: {a.out} ({kb:.0f} KB)")
    print("Gebäude:", cnt, "| Last gesamt %.0f kW" % village_kw, "| Umland %d kW" % ext_kw)
    print("Stationen:", len(stations), "| Leitungen:", len(lines), "| Kraftwerke:", len(plant_out),
          "| Straßen:", len(streets), "| Landnutzung:", len(landuse))
    print("UW-Trafo %d kW, ONS: %s" % (st_by_id["uw"]["kw"], [s["kw"] for s in stations if s["k"] == "secondary"]))

    if a.debug_png:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
        fig, ax = plt.subplots(1, 2, figsize=(18, 9))
        for axx, lim in zip(ax, [(CORE_CENTER[0] - CORE_HALF[0] - 100, CORE_CENTER[0] + CORE_HALF[0] + 100, CORE_CENTER[1] - CORE_HALF[1] - 100, CORE_CENTER[1] + CORE_HALF[1] + 100),
                                (-OVERVIEW_HALF[0], OVERVIEW_HALF[0], -OVERVIEW_HALF[1], OVERVIEW_HALF[1])]):
            axx.set_facecolor("#0b1220")
            for lu_ in landuse:
                xy = np.array(lu_["p"]).reshape(-1, 2)
                col = {"ind": "#4a3a2a", "com": "#3a2a4a", "res": "#1d2a3a", "farm": "#142218", "green": "#102418"}.get(lu_["k"], "#161c24")
                axx.fill(xy[:, 0], xy[:, 1], color=col, lw=0)
            for s_ in streets:
                xy = np.array(s_["p"]).reshape(-1, 2)
                axx.plot(xy[:, 0], xy[:, 1], color="#5a6b80" if s_["c"] < 2 else "#33404f", lw=1.2 if s_["c"] == 0 else 0.6)
            for b in buildings:
                col = {"house": "#8aa0b8", "apartments": "#a6b8cc", "commercial": "#c28bd9", "industrial": "#e0a050",
                       "farm": "#7fb069", "other": "#3d4a5a"}[b["t"]]
                axx.plot([b["x"]], [b["y"]], ".", color=col, ms=2.5)
            for ln_ in lines:
                xy = np.array(ln_["p"]).reshape(-1, 2)
                axx.plot(xy[:, 0], xy[:, 1], color="#ff6b4a" if ln_["v"] == "hv" else "#2ec4f1", lw=2 if ln_["v"] == "hv" else 1)
            for bd in backdrop:
                xy = np.array(bd).reshape(-1, 2)
                axx.plot(xy[:, 0], xy[:, 1], color="#ff6b4a", lw=0.5, alpha=0.5)
            for s_ in stations:
                axx.plot([s_["x"]], [s_["y"]], "s" if s_["k"] != "infeed" else "^", color="white", ms=6 if s_["k"] == "secondary" else 9)
            for p in plant_out:
                axx.plot([p["x"]], [p["y"]], "o", color="#f5c518", ms=8)
            axx.set_xlim(lim[0], lim[1]); axx.set_ylim(lim[2], lim[3]); axx.set_aspect("equal")
        fig.savefig(a.debug_png, dpi=70, bbox_inches="tight")
        print("Vorschau:", a.debug_png)


if __name__ == "__main__":
    main()
