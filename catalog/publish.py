"""Build the read-only catalog from a clean SQLite database."""
import json
import re
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'docs/api/v1'

def build(path=':memory:'):
    db = sqlite3.connect(path)
    db.row_factory = sqlite3.Row
    db.execute('PRAGMA foreign_keys=ON')
    for migration in sorted((ROOT/'src/main/assets/db').glob('*.sql')):
        db.executescript(migration.read_text(encoding='utf-8'))
    db.executescript((ROOT/'catalog/data.sql').read_text(encoding='utf-8'))
    assert not db.execute('PRAGMA foreign_key_check').fetchall()
    return db

def resources(db):
    def rows(sql, *args):
        return [dict(row) for row in db.execute(sql,args)]
    categories=rows('SELECT * FROM categories ORDER BY id')
    places=rows('SELECT * FROM places ORDER BY id')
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
