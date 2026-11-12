"""Build the launcher weather picker data from a pinned ChinaGeoJson snapshot.

The output contains mainland province, prefecture and county names plus region
centres. Municipality and province-direct counties get a synthetic middle level
so the TV picker always has three steps. See licenses/ChinaGeoJson-MIT.txt.
"""

import json
from pathlib import Path
from urllib.request import urlopen


REVISION = "4ff8c091ff9347345d523c88729844d89c9286e5"
SOURCE = f"https://raw.githubusercontent.com/zhChuXiao/ChinaGeoJson/{REVISION}/info.json"
OUTPUT = Path(__file__).resolve().parents[1] / "launcher/app/src/main/assets/china_regions.json"
MUNICIPALITIES = {110000, 120000, 310000, 500000}


def compact(node, children=None):
    longitude, latitude = node["center"]
    result = [node["name"], round(longitude, 6), round(latitude, 6)]
    if children is not None:
        result.append(children)
    return result


def build(data):
    provinces = []
    for province in data["100000"]["children"]:
        code = province["adcode"]
        if code in {710000, 810000, 820000}:
            continue
        cities = []
        direct_counties = []
        for child in data[str(code)]["children"]:
            if child["level"] == "city":
                counties = [compact(county) for county in data.get(str(child["adcode"]), {}).get("children", [])]
                cities.append(compact(child, counties or [compact(child)]))
            elif child["level"] == "district":
                direct_counties.append(compact(child))
        if direct_counties:
            name = province["name"] if code in MUNICIPALITIES else "省直辖县级行政区划"
            cities.insert(0, [name, *province["center"], direct_counties])
        provinces.append(compact(province, cities))
    return provinces


if __name__ == "__main__":
    with urlopen(SOURCE, timeout=30) as response:
        regions = build(json.load(response))
    assert len(regions) == 31
    assert sum(len(province[3]) for province in regions) >= 300
    assert sum(len(city[3]) for province in regions for city in province[3]) >= 2800
    OUTPUT.write_text(json.dumps(regions, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"{OUTPUT}: {len(regions)} provinces, {sum(len(p[3]) for p in regions)} city groups")
