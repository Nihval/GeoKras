"""Build the read-only catalog from a clean SQLite database."""
import json
import re
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'docs/api/v1'

def build(path=':memory:', records=None):
    db = sqlite3.connect(path)
    db.row_factory = sqlite3.Row
    db.execute('PRAGMA foreign_keys=ON')
    for migration in sorted((ROOT/'src/main/assets/db').glob('*.sql')):
        db.executescript(migration.read_text(encoding='utf-8'))
    if records is None:
        records=json.loads((ROOT/'build/catalog/published.json').read_text(encoding='utf-8'))
    with db:
        for record in records:
            db.execute("INSERT OR IGNORE INTO categories VALUES(:category_id,:category_name)",record)
            db.execute("INSERT INTO places VALUES(:id,:category_id,:name,:summary,:description,:address,:lat,:lon,:source,:updated_at)",record)
            if record.get('name_en'):
                db.execute("INSERT INTO english VALUES(:id,:name_en,:address_en,:summary_en,:description_en,:category_en)",record)
            for photo in record.get('photos',[]):
                if photo['place_id']!=record['id']:
                    raise ValueError('Photo mismatch')
                db.execute("INSERT INTO photos VALUES(:id,:place_id,:url,:credit,:source,:license)",photo)
    assert not db.execute('PRAGMA foreign_key_check').fetchall()
    return db

def resources(db):
    def rows(sql, *args):
        return [dict(row) for row in db.execute(sql,args)]
    categories=rows('SELECT * FROM categories ORDER BY id')
    places=rows('SELECT p.*,e.name_en,e.address_en,e.summary_en,e.description_en,e.category_en FROM places p LEFT JOIN english e ON e.place_id=p.id ORDER BY p.id')
    for c in categories:
        c['name_en']=next((p['category_en'] for p in places if p['category_id']==c['id']),None)
    if not places:
        raise ValueError('Refusing to replace catalog with empty data')
    result={'categories.json':{'categories':categories}}
    for p in places:
        if not re.fullmatch('[a-z0-9-]+',p['id']):
            raise ValueError('Invalid slug')
        p['photos']=rows('SELECT * FROM photos WHERE place_id=? ORDER BY id',p['id'])
        result['places/'+p['id']+'.json']=p
    result['places.json']={'schema':1,'categories':categories,'places':places}
    return result

if __name__=='__main__':
    dest=ROOT/'build/catalog'
    dest.mkdir(parents=True,exist_ok=True)
    file=dest/'catalog.sqlite'
    if file.exists():
        file.unlink()
    db=build(file)
    payload=resources(db)
    db.close()
    (OUT/'places').mkdir(parents=True,exist_ok=True)
    for old in (OUT/'places').glob('*.json'):
        if 'places/'+old.name not in payload:
            old.unlink()
    for path,obj in payload.items():
        (OUT/path).write_text(json.dumps(obj,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    (ROOT/'docs/.nojekyll').touch()
    (ROOT/'docs/404.html').write_text('{"error":"not_found","status":404}\n',encoding='utf-8')
