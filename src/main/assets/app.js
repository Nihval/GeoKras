const N={A:[0,0],B:[100,0],C:[100,120],D:[-100,0],E:[-100,120],F:[20,120]},E={AB:100,BC:120,CF:80,AD:100,DE:120,EF:120}
let m,g,p=[],free,db=JSON.parse(localStorage.routes||'[]'),title
function leg(a,b){
let q=[[0,a,0,0]],seen=new Set
while(q.length){
q.sort((x,y)=>x[0]-y[0])
let [w,s,d,t]=q.shift(),u=s.slice(-1)
if(u===b)return {s,d,t}
if(seen.has(u))continue
seen.add(u)
for(let k in E){
let st=k==='BC'
if(!k.includes(u)||st&&!stairs.checked)continue
let v=k.replace(u,''),l=E[k],r=l/(st?.6:1)
q.push([w+[l,r,l*(st?1.5:1)*(surface.selectedIndex===2?1.1:1)][mode.selectedIndex],s+v,d+l,t+r])
}
}}
let street=false,ticket=0,last=0,timer,cached
function init(f,x=[],road=false){
street=road
city.className=road?"on":""
credit.hidden=!road
free=f;p=x
if(m)m.remove()
auto.className=f?'':'on';manual.className=f&&!road?'on':''
mode.style.display=prefs.style.display=f&&!road?'none':''
rules.textContent=road?'Кратчайший путь учитывает длину. Быстрейший учитывает замедление на лестницах на 40%. Комфортный учитывает покрытие, лестницы и сложные участки. Данные OSM могут быть неполными.':'Учебная сеть • асфальт. B–E закрыт, B–C — лестница.'
m=L.map('map',{crs:f?L.CRS.EPSG3857:L.CRS.Simple,zoomSnap:.1,attributionControl:f})
if(f){
m.setView([56.01,92.86],15)
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'© OpenStreetMap contributors'}).addTo(m).on('tileerror',()=>hint.textContent='Карта недоступна • проверьте интернет')
m.on('click',e=>add([e.latlng.lat,e.latlng.lng]))
if(p.length)m.fitBounds(p,{padding:[35,35],maxZoom:17})
}else{
m.fitBounds(Object.values(N),{padding:[48,36]})
for(let k of [...Object.keys(E),'BE'])L.polyline([...k].map(i=>N[i]),{color:k==='BE'?'#d47770':k==='BC'?'#dfa344':'#b0c6c7',weight:k==='BE'?3:10,dashArray:k==='BE'?'6 8':null}).addTo(m)
}
g=L.layerGroup().addTo(m);draw()
}
function add(i){if(p[p.length-1]!==i){p.push(i);draw()}}
function draw(){
g.clearLayers();clearTimeout(timer);ticket++
let d=0,t=0,path=free?p.slice():[],s=p[0]||''
for(let i=1;i<p.length;i++){
if(free){d+=m.distance(p[i-1],p[i]);t=d}
else{let z=leg(p[i-1],p[i]);s+=z.s.slice(1);d+=z.d;t+=z.t}
}
if(!free)path=[...s].map(i=>N[i])
if(!street)L.polyline(path,{weight:6,color:'#007e72',interactive:false}).addTo(g)
function pin(a,i,on){
let h=L.marker(a,{icon:L.divIcon({className:'pin '+(on?'chosen':''),html:i,iconSize:[36,36]}),draggable:free}).addTo(g)
if(free)h.on('dragend',()=>{let v=h.getLatLng();p[i-1]=[v.lat,v.lng];draw()})
else h.on('click',()=>add(i))
}
if(free)p.forEach((v,i)=>pin(v,i+1,true));else for(let i in N)pin(N[i],i,p.includes(i))
hint.textContent=free?'Касание добавляет точку • перетащите для правки':'Учебная сеть • '+(p.length?[...s].join(' → '):'выберите старт и финиш')+' • жёлтым лестница'
title=(d>=1000?(d/1000).toFixed(2)+' км':Math.round(d)+' м')+' · '+Math.ceil(t*.06/+speed.value)+' мин'
result.textContent=d?title:p.length?'Выберите финиш':'Выберите старт'
save.disabled=!d;save.textContent='Сохранить'
if(street){
hint.textContent='Коснитесь карты для выбора точек • метки можно двигать'
if(p.length<2)return
save.disabled=true
result.textContent='Ищем путь…'
let key=[mode.selectedIndex,stairs.checked,surface.selectedIndex].join('/')+'|'+p.map(([a,b])=>b.toFixed(6)+','+a.toFixed(6)).join(';')
if(cached&&cached.key===key)return render(cached)
timer=setTimeout(()=>route(ticket,key),Math.max(420,last+200-Date.now()))
}
}
function render(r){
let d=r.d
L.polyline(r.path,{weight:6,color:'#007e72',interactive:false}).addTo(g)
title=(d>=1000?(d/1000).toFixed(2)+' км':Math.round(d)+' м')+' · '+Math.ceil(r.time*.06/+speed.value)+' мин'
result.textContent=title
hint.textContent='Лестницы '+Math.round(r.steps)+' м · Сложные участки '+Math.round(r.hard)+' м · Покрытие неизвестно '+Math.round(r.unknown)+' м'
save.disabled=false
}
let pendingKey
function route(id,key){
  pendingKey=key
  Geo.route(id,JSON.stringify(p),mode.selectedIndex,stairs.checked,surface.selectedIndex)
}
function routeDone(r){
  if(r.id!==ticket)return
  if(r.error){
    result.textContent='Нет пути'
    hint.textContent=r.error
    save.textContent='Повторить'
    save.disabled=false
    return
  }
  cached={...r,key:pendingKey}
  render(cached)
}
check.onclick=()=>{
  check.disabled=true
  statusMsg.textContent='Проверяем GitHub…'
  Geo.check()
}
function updateDone(r){
  check.disabled=false
  statusMsg.textContent=r.message
  if(r.url){
    const link=document.createElement('a')
    link.href=r.url
    link.textContent=r.message
    statusMsg.textContent=''
    statusMsg.append(link)
  }
}
settings.onclose=()=>{speed.value=Math.max(1,Math.min(12,+speed.value||5));draw()}
function keep(){
if(save.textContent==="Повторить"){draw();return}
db.unshift({street,route:null,p:p.slice(),free,title,mode:mode.selectedIndex,s:speed.value,a:stairs.checked,c:surface.selectedIndex})
localStorage.routes=JSON.stringify(db);save.textContent='Сохранено ✓';save.disabled=true
}
function show(){
list.textContent=db.length?'':'Пока нет сохранённых маршрутов'
db.forEach((x,i)=>{
let row=document.createElement('div'),b=document.createElement('button'),del=document.createElement('button')
b.textContent=(x.street?mode.options[x.mode].text:x.free?'Карта':x.p.join('–'))+' · '+x.title
b.onclick=()=>{hist.close();mode.selectedIndex=x.mode;speed.value=x.s;stairs.checked=x.a;surface.selectedIndex=x.c;cached=x.route;init(x.free,x.p.slice(),x.street)}
del.textContent='×';del.onclick=()=>{db.splice(i,1);localStorage.routes=JSON.stringify(db);show()}
row.append(b,del);list.append(row)
})
if(!hist.open)hist.showModal()
}
init(true,[],true)



