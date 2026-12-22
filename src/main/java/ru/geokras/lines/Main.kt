package ru.geokras.lines

import android.app.*
import android.os.Bundle
import android.net.Uri
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import android.net.http.HttpResponseCache
import java.net.URL
import java.util.concurrent.Executors
import org.json.*
import kotlin.math.*

class Main:GeoActivity(){
    private lateinit var geoControl:LocationControl
    private lateinit var locationChip:View
    private var foreground=false
    override fun onResume(){
        super.onResume()
        foreground=true
        geoControl.visible(tab!=2)
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==150)geoControl.permissionResult()
    }
    private val catalog by lazy { Catalog(this) }
    private var catalogStatus:TextView?=null
    private var reloadButton:Button?=null
    private var syncing=false
    private fun syncCatalog(force:Boolean){
        if(syncing)return
        syncing=true
        reloadButton?.isEnabled=false
        catalogStatus?.text=getString(R.string.main_updating_catalogue)
        catalog.sync(force){
            runOnUiThread{
                if(!isDestroyed){
                    syncing=false
                    reloadButton?.isEnabled=true
                    catalogStatus?.text=catalog.status;loadPins()
                }
            }
        }
    }
    private val pool=Executors.newFixedThreadPool(2)
    private val router by lazy { Router(this,assets.open("graph.bin").use{it.readBytes()}) }
    private val repo="Nihval/GeoKras"
    private val prefs by lazy {getSharedPreferences("trails",MODE_PRIVATE)}
    private val saved by lazy {JSONArray(prefs.getString("history","[]"))}
    private lateinit var map:MapPane
    private lateinit var result:TextView
    private lateinit var info:TextView
    private lateinit var criterion:Button
    private lateinit var save:Button
    private var target:Place?=null
    private var destination=""
    private var destinationId=""
    private var awaitingGps=false
    private val visits by lazy{ Visits(this) }
    private val modes get()=listOf(getString(R.string.main_shortest),getString(R.string.main_fastest),getString(R.string.main_comfortable))
    private val surfaces get()=listOf(getString(R.string.main_any),getString(R.string.main_asphalt),getString(R.string.main_paving),getString(R.string.main_gravel))
    private var tab=0
    private var mode=0
    private var speed=5.0
    private var stairs=true
    private var surface=0
    private var ticket=0
    private val dark get()=getColor(R.color.ink)
    private val accent get()=getColor(R.color.accent)
    private val light get()=getColor(R.color.page)
    private fun dp(v:Int)=(v*resources.displayMetrics.density).roundToInt()
    private fun row()=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
    private fun col()=row().apply{orientation=LinearLayout.VERTICAL}
    private fun LinearLayout.cell(v:View,w:Float=1f){
        addView(v,LinearLayout.LayoutParams(0,-2,w).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})
    }
    private fun text(s:String,size:Int=14)=TextView(this).apply{
        text=s;textSize=size.toFloat();setTextColor(dark);setPadding(dp(6),dp(3),dp(6),dp(3))
    }
    private fun style(b:Button,on:Boolean){
        b.setTextColor(if(on)getColor(R.color.on_accent) else dark)
        b.background=GradientDrawable().apply{cornerRadius=dp(12).toFloat();setColor(if(on)accent else light)}
    }
    private fun button(s:String,action:()->Unit)=Button(this).apply{
        text=s;isAllCaps=false;textSize=14f;minWidth=0;minimumWidth=0
        setPadding(dp(4),dp(6),dp(4),dp(6));style(this,false);setOnClickListener{action()}
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        window.statusBarColor=getColor(R.color.header)
        runCatching { if(HttpResponseCache.getInstalled()==null) HttpResponseCache.install(cacheDir.resolve("tiles"),48L*1024*1024) }
        val root=col().apply{setBackgroundColor(getColor(R.color.surface))}
        val top=col().apply{setBackgroundColor(getColor(R.color.header));setPadding(dp(8),dp(4),dp(8),dp(8))}
        top.addView(row().apply{
            addView(ImageView(this@Main).apply{setImageResource(R.drawable.brand)},LinearLayout.LayoutParams(dp(32),dp(32)))
            cell(text("GeoKras",18).apply{setTextColor(Color.WHITE);setSingleLine();setAutoSizeTextTypeUniformWithConfiguration(11,18,1,2)},1.2f)
            cell(button(getString(R.string.main_catalogue)){browse(null)})
            cell(button(getString(R.string.profile)){account()})
        })
        root.addView(top)
        map=MapPane(this){
            if(tab!=0)select(0) else{
                val end=map.attractions.firstOrNull{it.id==destinationId}
                if(end!=null&&map.points.lastOrNull()!=Pt(end.lat,end.lon)){destination="";destinationId=""}
                refresh()
            }
        }
        map.onPlace={browse(it.id)}
        loadPins()
        val frame=FrameLayout(this)
        frame.addView(map)
        val locate=button(getString(R.string.main_my_location)){awaitingGps=target!=null;geoControl.locate()}
        style(locate,true)
        val badge=text("",12).apply{setBackgroundColor(getColor(R.color.surface));visibility=View.GONE}
        val chip=col().apply{
            gravity=Gravity.END
            addView(badge,LinearLayout.LayoutParams(-2,-2))
            addView(locate,LinearLayout.LayoutParams(-2,-2))
        }
        frame.addView(chip,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.END).apply{
            setMargins(dp(10),0,dp(10),dp(24))
        })
        geoControl=LocationControl(this,map,badge)
        geoControl.onFix={p->
            if(awaitingGps && target!=null){geoControl.manual();startWalk(Pt(p.lat,p.lon))}
        }
        locationChip=chip
        map.manualMove={geoControl.manual()}
        root.addView(frame,LinearLayout.LayoutParams(-1,0,1f))
        val panel=col().apply{setPadding(dp(8),dp(4),dp(8),dp(7))}
        info=text("",13)
        result=text("",19)
        panel.addView(info)
        panel.addView(row().apply{
            cell(result,2.4f)
            cell(button(getString(R.string.main_undo)){if(tab!=0||target!=null)select(0) else{
                if(map.points.isNotEmpty())map.points.removeAt(map.points.lastIndex)
                destination="";destinationId="";refresh()
            }})
        })
        criterion=button(""){AlertDialog.Builder(this).setTitle(getString(R.string.main_route_preference))
            .setItems(modes.toTypedArray()){_,i->mode=i;refresh()}.show()}
        panel.addView(row().apply{
            cell(criterion,1.3f);cell(button(getString(R.string.main_settings)){settings()})
        })
        save=button(getString(R.string.main_save)){store()}
        style(save,true)
        panel.addView(row().apply{
            cell(button(getString(R.string.main_reset)){select(0)})
            cell(save,1.6f)
        })
        root.addView(panel)
        setContentView(root)
        syncCatalog(false)
        val draft=prefs.getString("draft",null)
        if(draft!=null&&JSONObject(draft).optInt("tab")==0)restore(JSONObject(draft)) else select(0)
        handleVisit(intent)
    }
    private fun loadPins(){
        pool.execute{
            val rows=runCatching{catalog.seedIfNeeded();catalog.places()}.getOrNull()?:return@execute
            runOnUiThread{if(!isDestroyed)map.attractions=rows}
        }
    }
    private fun handleVisit(source:Intent){
        val id=source.getStringExtra("visit")?:return
        source.removeExtra("visit")
        if(id.matches(Regex("[a-z0-9-]+")))browse(id)
    }
    override fun onNewIntent(intent:Intent){
        super.onNewIntent(intent)
        setIntent(intent)
        handleVisit(intent)
    }
    private fun browse(id:String?,savedOnly:Boolean=false){
        startActivityForResult(Intent(this,PlacesActivity::class.java).putExtra("place",id).putExtra("saved",savedOnly),180)
    }
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==180&&resultCode==RESULT_OK&&data!=null){
            val id=data.getStringExtra("place")
            val route=data.getBooleanExtra("route",false)
            fun accept(p:Place?){
                if(isDestroyed||isFinishing)return
                if(p==null){toast(getString(R.string.missing_place));return}
                if(route){
                    AlertDialog.Builder(this).setTitle(p.name)
                        .setItems(arrayOf(getString(R.string.start_auto),getString(R.string.start_map))){_,index->
                            prepareWalk(p,index==0)
                        }.setNegativeButton(R.string.main_cancel,null).show()
                }else{
                    if(tab!=0||target!=null)select(0)
                    map.focusPlace(p)
                }
            }
            val local=map.attractions.firstOrNull{it.id==id}
            if(local!=null)accept(local) else pool.execute{
                val p=runCatching{catalog.seedIfNeeded();catalog.places().firstOrNull{it.id==id}}.getOrNull()
                runOnUiThread{accept(p)}
            }
        }
    }
    private fun cancelTarget(){
        target=null
        awaitingGps=false
        map.onStartTap=null
    }
    private fun prepareWalk(p:Place,gps:Boolean){
        if(p.lat !in -85.0..85.0||p.lon !in -180.0..180.0){toast(getString(R.string.missing_place));return}
        select(0)
        target=p
        map.focusPlace(p)
        map.onStartTap={startWalk(it)}
        refresh()
        awaitingGps=gps
        if(gps)geoControl.locate()
    }
    private fun startWalk(start:Pt){
        val p=target?:return
        cancelTarget()
        destination=p.name
        destinationId=p.id
        map.points.clear()
        map.points.add(start)
        map.points.add(Pt(p.lat,p.lon))
        map.fit()
        refresh()
    }
    private fun account(){
        val box=col().apply{setPadding(dp(18),dp(8),dp(18),dp(12))}
        val name=EditText(this).apply{
            hint=getString(R.string.guest)
            setSingleLine()
            filters=arrayOf(android.text.InputFilter.LengthFilter(48))
            setText(profile.getString("name",""))
            setTextColor(dark)
        }
        box.addView(text(getString(R.string.display_name)))
        box.addView(name,-1,-2)
        box.addView(text(getString(R.string.local_profile),12))
        val dialog=AlertDialog.Builder(this).setTitle(R.string.profile)
            .setView(ScrollView(this).apply{addView(box)})
            .setPositiveButton(R.string.main_save,null).create()
        fun saveName(){profile.edit().putString("name",name.text.toString().trim()).apply()}
        dialog.setOnDismissListener{saveName()}
        fun item(label:String,action:()->Unit){
            box.addView(button(label){saveName();dialog.dismiss();action()},-1,-2)
        }
        item(getString(R.string.favorites)+" · "+favorites.size){browse(null,true)}
        item(getString(R.string.main_history)+" · "+saved.length()){history()}
        item(getString(R.string.main_language)+" · "+getString(R.string.main_appearance)){settings()}
        val toggle=Switch(this).apply{
            text=getString(R.string.reminders)
            setTextColor(dark);isChecked=visits.enabled;minHeight=dp(52)
            setOnCheckedChangeListener{_,on->
                visits.enabled=on
                if(on&&!visits.available())notificationHelp()
                if(!on){dialog.dismiss();account()}
            }
        }
        box.addView(toggle,-1,-2)
        box.addView(text(getString(R.string.notify_note),12))
        val entries=visits.entries()
        if(entries.isEmpty())box.addView(text(getString(R.string.no_visits),13))
        val date=java.text.DateFormat.getDateTimeInstance(3,3,resources.configuration.locales[0])
        for(id in entries){
            val title=map.attractions.firstOrNull{it.id==id}?.name?:id
            item(title+" · "+date.format(java.util.Date(visits.time(id)))){browse(id)}
        }
        dialog.show()
    }
    private fun select(i:Int){
        tab=i;map.scheme=i==2;map.points.clear()
        locationChip.visibility=if(tab==2)View.GONE else View.VISIBLE
        geoControl.visible(foreground && tab!=2)
        cancelTarget()
        destination="";destinationId=""
        map.selected=null
        criterion.visibility=if(i==1)View.GONE else View.VISIBLE
        refresh()
    }
    private fun points()=JSONArray().apply{map.points.forEach{put(JSONArray().put(it.lat).put(it.lon))}}
    private fun snapshot()=JSONObject().put("tab",tab).put("destination",destination).put("placeId",destinationId).put("mode",mode).put("speed",speed)
        .put("stairs",stairs).put("surface",surface).put("points",points()).put("title",result.text.toString())
    private fun restore(o:JSONObject){
        mode=o.getInt("mode");speed=o.getDouble("speed");stairs=o.getBoolean("stairs");surface=o.getInt("surface")
        select(o.getInt("tab"))
        destination=o.optString("destination")
        destinationId=o.optString("placeId")
        val a=o.getJSONArray("points")
        for(i in 0 until a.length()){
            val p=a.getJSONArray(i);map.points.add(Pt(p.getDouble(0),p.getDouble(1)))
        }
        geoControl.manual();map.post{map.fit()};refresh()
    }
    private fun store(){
        saved.put(snapshot());prefs.edit().putString("history",saved.toString()).apply()
        save.isEnabled=false;save.text=getString(R.string.main_saved)
    }
    private fun history(){
        val items=Array(saved.length()){i->
            val o=saved.getJSONObject(saved.length()-1-i)
            val place=map.attractions.firstOrNull{it.id==o.optString("placeId")}?.name?:o.optString("destination")
            val title=place.ifBlank{if(o.optInt("tab")==0)getString(R.string.walking) else getString(R.string.archive)}
            title+" · "+historyTitle(o.getString("title"))
        }
        if(items.isEmpty()){toast(getString(R.string.main_no_routes_saved_yet));return}
        AlertDialog.Builder(this).setTitle(getString(R.string.main_my_routes)).setItems(items){_,i->
            val n=saved.length()-1-i
            val o=saved.getJSONObject(n)
            AlertDialog.Builder(this).setTitle(items[i]).setMessage(getString(R.string.main_points)+o.getJSONArray("points").length())
                .setPositiveButton(getString(R.string.main_open)){_,_->restore(o)}
                .setNegativeButton(getString(R.string.main_delete)){_,_->saved.remove(n);prefs.edit().putString("history",saved.toString()).apply()}
                .setNeutralButton(getString(R.string.main_back)){_,_->history()}.show()
        }.show()
    }
    private fun refresh(){
        val id=++ticket
        criterion.text=modes[mode]+" ▾"
        save.isEnabled=false;save.text=getString(R.string.main_save);save.alpha=.55f
        map.line=emptyList();map.invalidate()
        target?.let{
            info.text=it.name+" · "+getString(R.string.start_hint)
            result.text=getString(R.string.start_tap)
            return
        }
        val p=map.points.toList()
        info.text=when(tab){
            0->getString(R.string.main_tap_to_add_a_point_drag_to_move_it)
            1->getString(R.string.main_tap_to_add_a_point_drag_to_edit)
            else->getString(R.string.main_practice_network_b_e_closed_b_c_stairs)
        }
        if(p.size<2){result.text=if(p.isEmpty())getString(R.string.main_choose_a_start) else getString(R.string.main_choose_a_destination);return}
        if(tab==1){
            val d=p.zipWithNext().sumOf{(a,b)->
                val r=FloatArray(1)
                android.location.Location.distanceBetween(a.lat,a.lon,b.lat,b.lon,r);r[0].toDouble()
            }
            finishRoute(p,d,d);return
        }
        if(tab==2){demo(p);return}
        val a=points();val m=mode;val s=stairs;val f=surface
        result.text=getString(R.string.main_finding_a_route)
        pool.execute{
            val answer=runCatching{router.route(a,m,s,f)}
            runOnUiThread{
                if(id!=ticket||isDestroyed)return@runOnUiThread
                answer.onSuccess{r->
                    val path=r.getJSONArray("path")
                    val pts=List(path.length()){i->val t=path.getJSONArray(i);Pt(t.getDouble(0),t.getDouble(1))}
                    finishRoute(pts,r.getDouble("d"),r.getDouble("time"))
                    val title=map.attractions.firstOrNull{it.id==destinationId}?.name?:destination
                    info.text=(if(title.isBlank())"" else title+" · ")+getString(R.string.main_stairs)+r.getDouble("steps").roundToInt()+getString(R.string.main_m_difficult_sections)+r.getDouble("hard").roundToInt()+getString(R.string.main_m_unknown_surface)+r.getDouble("unknown").roundToInt()+getString(R.string.main_m)
                }.onFailure{
                    result.text=getString(R.string.main_no_route);info.text=it.message
                    val place=map.attractions.firstOrNull{it.id==destinationId}
                    if(place!=null&&foreground){
                        AlertDialog.Builder(this).setMessage(it.message)
                            .setPositiveButton(R.string.start_map){_,_->prepareWalk(place,false)}
                            .setNegativeButton(R.string.main_cancel,null).show()
                    }
                }
            }
        }
    }
    private fun finishRoute(path:List<Pt>,d:Double,t:Double){
        map.line=path;map.invalidate()
        result.text=(if(d<1000)getString(R.string.main_d_m,d.roundToInt()) else getString(R.string.main_f_km).format(resources.configuration.locales[0],d/1000))+" · "+ceil(t*.06/speed).toInt()+getString(R.string.main_min)
        save.isEnabled=d>0;save.alpha=1f
    }
    private fun demo(p:List<Pt>){
        val line=mutableListOf(p.first())
        var d=0.0;var t=0.0
        for((a,b) in p.zipWithNext()){
            val start=nodes.indexOf(a);val end=nodes.indexOf(b)
            val prev=IntArray(6){-1};val w=DoubleArray(6){Double.POSITIVE_INFINITY};w[start]=0.0
            repeat(6){
                for((i,j) in links)for((u,v) in listOf(i to j,j to i)){
                    val step=i==1
                    if(step&&!stairs)continue
                    val len=hypot(nodes[u].lat-nodes[v].lat,nodes[u].lon-nodes[v].lon)
                    val cost=w[u]+len*(if(!step||mode==0)1.0 else if(mode==1)1.0/.6 else 1.5)
                    if(cost<w[v]){w[v]=cost;prev[v]=u}
                }
            }
            var v=end
            val part=mutableListOf<Pt>()
            while(v!=start){
                val u=prev[v];val len=hypot(nodes[u].lat-nodes[v].lat,nodes[u].lon-nodes[v].lon)
                d+=len;t+=if(u+v==3&&u*v==2)len/.6 else len
                part.add(nodes[v]);v=u
            }
            line.addAll(part.asReversed())
        }
        info.text=line.joinToString(" → "){('A'+nodes.indexOf(it)).toString()}
        finishRoute(line,d,t)
    }
    private fun toast(msg:String)=Toast.makeText(this,msg,Toast.LENGTH_LONG).show()
    private fun open(url:String){runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}.onFailure{toast(getString(R.string.main_no_browser_found))}}
    private fun settings(){
        val box=col().apply{setPadding(dp(14),dp(6),dp(14),dp(6))}
        val language=choice(box,getString(R.string.main_language),listOf(getString(R.string.main_system_default),getString(R.string.main_russian),getString(R.string.main_english)),"language")
        val themeChoice=choice(box,getString(R.string.main_appearance),listOf(getString(R.string.main_system_default),getString(R.string.main_light_theme),getString(R.string.main_dark_theme)),"theme")
        val value=text(getString(R.string.main_speed_f_km_h,speed),16)
        box.addView(value)
        val slider=SeekBar(this).apply{max=22;progress=(speed*2-2).roundToInt()
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onProgressChanged(v:SeekBar,n:Int,user:Boolean){value.text=getString(R.string.main_speed_f_km_h,1+n/2.0)}
                override fun onStartTrackingTouch(v:SeekBar){}
                override fun onStopTrackingTouch(v:SeekBar){}
            })}
        box.addView(slider)
        val allow=CheckBox(this).apply{text=getString(R.string.main_allow_stairs);isChecked=stairs}
        box.addView(allow)
        box.addView(text(getString(R.string.main_preferred_surface_for_comfortable_routes)))
        val spinner=Spinner(this).apply{adapter=ArrayAdapter(this@Main,android.R.layout.simple_spinner_dropdown_item,surfaces);setSelection(surface)}
        box.addView(spinner)
        box.addView(text(getString(R.string.main_speed_drops_by_on_stairs_krasnoyarsk_net),13))
        box.addView(button("© OpenStreetMap · ODbL"){open("https://www.openstreetmap.org/copyright")})
        box.addView(text(getString(R.string.main_catalogue_data),17))
        catalogStatus=text(if(syncing)getString(R.string.main_updating_catalogue) else catalog.status,13)
        box.addView(catalogStatus)
        reloadButton=button(getString(R.string.main_refresh_catalogue)){syncCatalog(true)}.apply{isEnabled=!syncing}
        box.addView(reloadButton)
        box.addView(text("GeoKras "+BuildConfig.VERSION_NAME,17))
        box.addView(button(getString(R.string.main_check_for_updates)){checkUpdates()})
        box.addView(button("GitHub · Nihval/GeoKras"){open("https://github.com/"+repo)})
        AlertDialog.Builder(this).setTitle(getString(R.string.main_settings)).setView(ScrollView(this).apply{addView(box)})
            .setPositiveButton(getString(R.string.main_apply)){_,_->speed=1+slider.progress/2.0;stairs=allow.isChecked;surface=spinner.selectedItemPosition;refresh();appearance(language.selectedItemPosition,themeChoice.selectedItemPosition)}
            .setNegativeButton(getString(R.string.main_cancel),null).show()
    }
    private fun checkUpdates(){
        toast(getString(R.string.main_checking_github))
        pool.execute{
            val r=runCatching{latest()}.getOrElse{JSONObject().put("message",getString(R.string.main_could_not_connect_to_github))}
            runOnUiThread{
                if(isDestroyed||isFinishing)return@runOnUiThread
                if(r.has("url"))AlertDialog.Builder(this).setTitle(getString(R.string.main_update_available)).setMessage(r.getString("message"))
                    .setPositiveButton(getString(R.string.main_download)){_,_->open(r.getString("url"))}.setNegativeButton(getString(R.string.main_later),null).show()
                else toast(r.getString("message"))
            }
        }
    }
    override fun onPause(){foreground=false;geoControl.visible(false);prefs.edit().putString("draft",snapshot().toString()).apply();super.onPause()}
    override fun onDestroy(){catalog.shutdown();map.stop();pool.shutdownNow();super.onDestroy()}
    private fun latest():JSONObject {
        val conn=URL("https://api.github.com/repos/"+repo+"/releases/latest").openConnection()
        conn.connectTimeout=10000
        conn.readTimeout=12000
        conn.setRequestProperty("User-Agent","GeoKras/"+BuildConfig.VERSION_NAME)
        val release=JSONObject(conn.getInputStream().bufferedReader().use { it.readText() })
        val tag=release.getString("tag_name")
        require(Regex("v?[0-9]+[.][0-9]+([.][0-9]+)?").matches(tag))
        fun parts(s:String)=s.removePrefix("v").split('.').map { it.toInt() } + 0
        val remote=parts(tag)
        val local=parts(BuildConfig.VERSION_NAME)
        val diff=(0..2).firstOrNull { remote[it]!=local[it] }
        if(diff==null || remote[diff]<local[diff])
            return JSONObject().put("message",getString(R.string.main_you_have_the_latest_version)+BuildConfig.VERSION_NAME)
        val files=release.getJSONArray("assets")
        val prefix="https://github.com/"+repo+"/releases/download/"+tag+"/"
        for(i in 0 until files.length()) {
            val url=files.getJSONObject(i).getString("browser_download_url")
            if(url.startsWith(prefix) && url.endsWith(".apk"))
                return JSONObject().put("url",url).put("message",getString(R.string.main_download_geokras)+tag)
        }
        return JSONObject().put("message",getString(R.string.main_version)+tag+getString(R.string.main_has_no_apk_yet))
    }


}
