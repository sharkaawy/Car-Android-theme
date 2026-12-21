#!/usr/bin/env python3
"""Fuel stations of the six Gulf countries from OpenStreetMap (amenity=fuel), packed for the unit's fuel plan.

Usage: fetch.py OUT [STATIONS.geojsonseq]. With the second argument the stations are read from an osmium export of the Geofabrik
"GCC States" extract (what CI does); without it they are asked from the Overpass API.

Output (big-endian): int32 count, then per station int32 lat*1e5, int32 lon*1e5. Stations closer than ~150 m to one already kept
are dropped (a node and the outline of the same station are often both mapped). Run by CI when the file is missing; run by hand to refresh.
"""
import json, struct, sys, time, urllib.request, urllib.parse

OUT = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/fuel_gcc.bin"
QUERY = """[out:json][timeout:300];
(area["ISO3166-1"="OM"];area["ISO3166-1"="AE"];area["ISO3166-1"="SA"];area["ISO3166-1"="QA"];area["ISO3166-1"="BH"];area["ISO3166-1"="KW"];)->.g;
(node["amenity"="fuel"](area.g);way["amenity"="fuel"](area.g););
out center;"""
MIRRORS = ["https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter"]

def fetch():
    data = urllib.parse.urlencode({"data": QUERY}).encode()
    for attempt in range(3):
        for url in MIRRORS:
            try:
                req = urllib.request.Request(url, data=data, headers={"User-Agent": "car-launcher-stations/1.0"})
                with urllib.request.urlopen(req, timeout=400) as r:
                    return json.load(r)["elements"]
            except Exception as e:
                print(f"{url}: {e}", file=sys.stderr)
        time.sleep(30)
    sys.exit("no mirror answered")

def from_geojsonseq(path):
    """Each feature's point, or the middle of its outline (a station mapped as an area)."""
    out = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip().lstrip("\x1e")
            if not line:
                continue
            g = json.loads(line).get("geometry") or {}
            t, c = g.get("type"), g.get("coordinates")
            if t == "Point":
                ring = [c]
            elif t == "Polygon":
                ring = c[0]
            elif t == "MultiPolygon":
                ring = c[0][0]
            elif t == "LineString":
                ring = c
            else:
                continue
            lon = sum(p[0] for p in ring) / len(ring); lat = sum(p[1] for p in ring) / len(ring)
            out.append((lat, lon))
    return out

if len(sys.argv) > 2:
    raw = from_geojsonseq(sys.argv[2])
else:
    raw = []
    for e in fetch():
        lat = e.get("lat", e.get("center", {}).get("lat"))
        lon = e.get("lon", e.get("center", {}).get("lon"))
        if lat is not None and lon is not None:
            raw.append((lat, lon))
pts = [(round(lat * 1e5), round(lon * 1e5)) for lat, lon in raw]
pts.sort()
kept, cells = [], set()
for la, lo in pts:
    c = (la // 150, lo // 150)  # ~150 m cells
    if any((c[0] + a, c[1] + b) in cells for a in (-1, 0, 1) for b in (-1, 0, 1)):
        continue
    cells.add(c); kept.append((la, lo))
if len(kept) < 2000:
    sys.exit(f"only {len(kept)} stations: refusing to write a partial file")
with open(OUT, "wb") as f:
    f.write(struct.pack(">i", len(kept)))
    for la, lo in kept:
        f.write(struct.pack(">ii", la, lo))
print(f"{len(kept)} stations ({len(pts)} mapped) -> {OUT}")
