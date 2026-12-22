function pack(data){
const ids=new Map,coords=[],edges=[],blocked=new Set
function banned(t){return /^(no|private|customers|permit|agricultural|forestry|delivery|use_sidepath)$/.test(t.foot||t.access)||t.locked==='yes'||t.construction==='yes'||t.closed==='yes'}
for(let n of data.elements)if(n.type==='node'){
let t=n.tags||{}
if(banned(t)||(/^(wall|fence|block|retaining_wall|hedge)$/.test(t.barrier)&&!t.foot)){blocked.add(n.id);continue}
ids.set(n.id,coords.length/2);coords.push(Math.round(n.lat*1e7),Math.round(n.lon*1e7))
}
for(let w of data.elements)if(w.type==='way'){
let t=w.tags||{}
if(banned(t)||t.area==='yes'||!t.highway||/^(construction|proposed|abandoned|platform|raceway|bus_guideway|motorway|motorway_link)$/.test(t.highway))continue
if(!/^(yes|designated|permissive)$/.test(t.foot)&&(/^(trunk|trunk_link|cycleway|bridleway|busway)$/.test(t.highway)||t.motorroad==='yes'||t.sidewalk==='separate'))continue
let f=({asphalt:1,paving_stones:2,sett:2,gravel:3,fine_gravel:3}[t.surface]||0)+(t.highway==='steps'?4:0)+((t.sac_scale||/^(bad|very_bad|horrible|very_horrible|impassable)$/.test(t.smoothness)||Math.abs(parseFloat(t.incline))>=8)?8:0)
let dir=t['oneway:foot']
for(let j=1;j<w.nodes.length;j++){
let a=ids.get(w.nodes[j-1]),b=ids.get(w.nodes[j])
if(a==null||b==null||a===b)continue
if(dir!=='-1'&&t['foot:forward']!=='no')edges.push(a,b,f)
if(dir!=='yes'&&t['foot:backward']!=='no')edges.push(b,a,f)
}}
let out=new Int32Array(1+coords.length+edges.length);out[0]=coords.length/2;out.set(coords,1);out.set(edges,1+coords.length);return out
}
if (require.main === module) {
  const fs = require('node:fs')
  const source = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'))
  if (source.remark || !source.elements?.length) throw Error(source.remark || 'Empty OSM extract')
  fs.writeFileSync('src/main/assets/graph.bin', pack(source))
}
