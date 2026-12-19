#!/usr/bin/env python3
"""Spielbalance: verknappt die (großzügig geschätzten) Anfangskapazitäten des importierten Levels,
damit es von Beginn an Engpässe gibt. Aufruf: tighten_level.py app/src/main/assets/levels/goldhausen.json"""
import json, sys

path = sys.argv[1]
d = json.load(open(path))
load = {}
for b in d["buildings"]:
    if b[7] >= 0:
        sid = d["stations"][b[7]]["id"]
        load[sid] = load.get(sid, 0) + b[6] / 10.0
for s in d["stations"]:
    if s["k"] == "substation":
        s["kw"] = 9000                        # Umspannwerk-Trafo: bald am Limit
    elif s["k"] == "secondary":
        need = load.get(s["id"], 0)           # Spitzenlast zum Spielstart
        s["kw"] = max(50, int(round(need * 1.3 / 10) * 10))   # ~30 % Reserve: wächst bald zu
for l in d["lines"]:
    if l["id"] in (2, 15):
        l["kw"] = 3000                        # Zubringer vom Umspannwerk
json.dump(d, open(path, "w"), separators=(",", ":"), ensure_ascii=False)
print("ok")
