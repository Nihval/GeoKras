import json
import sqlite3
import unittest
import sys
import urllib.request
import urllib.error
from publish import build, resources, OUT, ROOT

LIVE='--live' in sys.argv
if LIVE:
    sys.argv.remove('--live')

class CatalogTests(unittest.TestCase):
    def setUp(self):
        self.data=json.loads((OUT/'places.json').read_text(encoding='utf-8'))
        names={c['id']:c['name'] for c in self.data['categories']}
        self.rows=[dict(p,category_name=names[p['category_id']]) for p in self.data['places']]
        self.db=build(records=self.rows)
        self.addCleanup(self.db.close)

    def test_roundtrip(self):
        self.assertEqual(resources(self.db)['places.json'],self.data)

    def test_constraints(self):
        for sql in ['UPDATE places SET lat=91','UPDATE places SET lon=-181',
                    "UPDATE places SET category_id='missing'",
                    "INSERT INTO photos VALUES('1','missing','https://a','A','https://b','CC0')",
                    "INSERT INTO places SELECT * FROM places"]:
            with self.assertRaises(sqlite3.IntegrityError):
                self.db.execute(sql)

    def test_cache_transaction(self):
        for _ in range(2):
            with self.db:
                self.db.execute('DELETE FROM places')
                self.db.execute('DELETE FROM categories')
                for c in self.data['categories']:
                    self.db.execute('INSERT INTO categories VALUES(:id,:name)',c)
                for p in self.rows:
                    self.db.execute('INSERT INTO places VALUES(:id,:category_id,:name,:summary,:description,:address,:lat,:lon,:source,:updated_at)',p)
                    self.db.execute('INSERT INTO english VALUES(:id,:name_en,:address_en,:summary_en,:description_en,:category_en)',p)
                    for f in p['photos']:
                        self.db.execute('INSERT INTO photos VALUES(:id,:place_id,:url,:credit,:source,:license)',f)
        with self.assertRaises(sqlite3.IntegrityError):
            with self.db:
                self.db.execute('DELETE FROM places')
                self.db.execute('INSERT INTO places DEFAULT VALUES')
        self.assertEqual(resources(self.db)['places.json'],self.data)

    def test_empty(self):
        self.db.execute('DELETE FROM places')
        with self.assertRaises(ValueError):
            resources(self.db)

    def test_sqlserver_export(self):
        if not (ROOT/'build/catalog/published.json').exists():
            self.skipTest('Run export.ps1 first')
        db=build()
        self.addCleanup(db.close)
        self.assertEqual(resources(db)['places.json'],self.data)

    @unittest.skipUnless(LIVE,'Pass --live to test HTTPS')
    def test_https(self):
        url='https://nihval.github.io/GeoKras/api/v1/'
        for path,expected in resources(self.db).items():
            req=urllib.request.Request(url+path+'?catalog=18a&client=1.8.0',headers={'User-Agent':'GeoKras/1.8.0','Accept':'application/json'})
            with urllib.request.urlopen(req,timeout=20) as res:
                self.assertEqual(res.status,200)
                self.assertEqual(res.headers.get_content_type(),'application/json')
                self.assertEqual(json.load(res),expected)
        with self.assertRaises(urllib.error.HTTPError) as err:
            urllib.request.urlopen(url+'places/not-a-real-id.json',timeout=20)
        self.addCleanup(err.exception.close)
        self.assertEqual(err.exception.code,404)
        self.assertEqual(json.load(err.exception),{'error':'not_found','status':404})

if __name__=='__main__':
    unittest.main(verbosity=2)
