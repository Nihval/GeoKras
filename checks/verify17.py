from pathlib import Path
import sqlite3, json, array, collections, math
root=Path(__file__).resolve().parents[1]
db=sqlite3.connect(root/'build/catalog/catalog.sqlite')
rows=db.execute("SELECT p.id,p.name,c.name,p.lat,p.lon FROM places p JOIN categories c ON p.category_id=c.id").fetchall()
(root/'build/search.tsv').write_text(''.join(f'{i}\t{name}\t{cat}\n' for i,name,cat,_,_ in rows),encoding='utf8')
g=array.array('i',(root/'src/main/assets/graph.bin').read_bytes())
edges=collections.defaultdict(list)
for j in range(2*g[0]+1,len(g),3):
    edges[g[j]].append(g[j+1])
seen=set()
q=[max(edges,key=lambda k:len(edges[k]))]
while q:
    k=q.pop()
    if k not in seen:
        seen.add(k)
        q.extend(edges[k])
for i,name,cat,lat,lon in rows:
    d,k=min((math.hypot((lat-g[2*n+1]/1e7)*111200,(lon-g[2*n+2]/1e7)*62200),n) for n in edges)
    if d>1 or k not in seen: print(i,d,k in seen)
    assert d<1 and k in seen
    card=json.loads((root/f'docs/api/v1/places/{i}.json').read_text(encoding='utf8'))
    assert card['photos'][0]['credit'] and card['photos'][0]['license']
    assert (root/f'docs/images/{i}.jpg').read_bytes().startswith(b'\xff\xd8')
en=db.execute("SELECT p.id,p.name,c.name,e.name_en,e.category_en FROM places p JOIN categories c ON p.category_id=c.id JOIN english e ON e.place_id=p.id").fetchall()
assert len(en)==len(rows)==20
(root/'build/search.tsv').write_text(''.join('\t'.join(row)+'\n' for row in en),encoding='utf8')
print(len(rows),'connected walking destinations with photos')
