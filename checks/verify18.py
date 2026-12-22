from pathlib import Path
import xml.etree.ElementTree as ET
import json, sqlite3, re, subprocess, zipfile, sys

base=Path(__file__).resolve().parents[1]
def values(folder,name):
    return {n.attrib["name"]:n.text for n in ET.parse(base/f"src/main/res/{folder}/{name}.xml").getroot()}
ru=values("values","strings")
en=values("values-en","strings")
assert ru.keys()==en.keys()
for key in ru:
    assert re.findall(r"%[0-9$.]*[df]",ru[key])==re.findall(r"%[0-9$.]*[df]",en[key]),key
    assert key=="main_russian" or not re.search("[А-Яа-яЁё]",en[key]),key
for folder,palette in [("values","F2F7F8 FFFFFF 1C617C 122630"),("values-night","122630 1D3440 85C9E0 EEF7FA")]:
    colors=values(folder,"colors")
    assert [colors[k] for k in ("page","surface","accent","ink")]==["#"+c for c in palette.split()]
old=json.loads(subprocess.check_output(["git","show","v1.7.0:docs/api/v1/places.json"],cwd=base))
new=json.loads((base/"docs/api/v1/places.json").read_bytes())
assert old["schema"]==new["schema"]==1
db=sqlite3.connect(":memory:")
db.execute("PRAGMA foreign_keys=ON")
for i in (1,2):
    db.executescript((base/f"src/main/assets/db/{i:03}.sql").read_text())
for c in old["categories"]:
    db.execute("INSERT INTO categories VALUES(:id,:name)",c)
for p,q in zip(old["places"],new["places"],strict=True):
    assert all(q[k]==v for k,v in p.items()),p["id"]
    db.execute("INSERT INTO places VALUES(:id,:category_id,:name,:summary,:description,:address,:lat,:lon,:source,:updated_at)",p)
db.executescript((base/"src/main/assets/db/003.sql").read_text())
for p in new["places"]:
    assert all(p[k] for k in ("name_en","address_en","summary_en","description_en","category_en"))
    db.execute("INSERT INTO english VALUES(:id,:name_en,:address_en,:summary_en,:description_en,:category_en)",p)
assert db.execute("SELECT COUNT(*),COUNT(DISTINCT category_en) FROM english JOIN places ON place_id=id").fetchone()==(20,5)
if len(sys.argv)>1:
    with zipfile.ZipFile(sys.argv[1]) as apk:
        assert json.loads(apk.read("assets/api/v1/places.json"))==new
        for p in new["places"]:
            assert apk.read("assets/images/"+p["id"]+".jpg").startswith(bytes([255,216]))
        assert not apk.testzip()
print(len(ru),"RU/EN resources, two palettes, 1.7 compatibility and SQLite migration passed")
