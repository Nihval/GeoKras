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
    private lateinit var home:LinearLayout
    private lateinit var panel:LinearLayout
    private lateinit var launchWalk:Button
    private lateinit var walkingBox:LinearLayout
    private lateinit var remaining:TextView
    private lateinit var direction:TextView
    private lateinit var walkProgress:ProgressBar
    private var walking:Walk?=null
    private var times=doubleArrayOf()
    private var lastGap=0
    private lateinit var preview:LinearLayout
    private var adjustSide:()->Unit={}
    private var profileOpen=false
    private var routeJob:java.util.concurrent.Future<*>?=null
    private lateinit var geoControl:LocationControl
    private lateinit var locationChip:View
    private var foreground=false
    override fun onResume(){
        super.onResume()
        foreground=true
        places?.resume()
        geoControl.visible(tab!=2&&!profileOpen&&places==null)
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==190)places?.permission(results)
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
    private val speed=5.0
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
        addView(v,LinearLayout.LayoutParams(0,-2,w).apply{setMargins(dp(5),dp(5),dp(5),dp(5))})
    }
    private fun text(s:String,size:Int=14)=TextView(this).apply{
        text=s;textSize=size.toFloat();setTextColor(dark);setPadding(dp(6),dp(3),dp(6),dp(3))
    }
    private fun style(b:Button,on:Boolean){
        b.stateListAnimator=null
        b.setTextColor(if(on)getColor(R.color.on_accent) else dark)
        b.background=GradientDrawable().apply{cornerRadius=dp(12).toFloat();setColor(if(on)accent else light)}
    }
    private fun button(s:String,action:()->Unit)=Button(this).apply{
        text=s;isAllCaps=false;textSize=14f;maxLines=2;setAutoSizeTextTypeUniformWithConfiguration(10,14,1,2);minWidth=0;minimumWidth=0
        setPadding(dp(4),dp(6),dp(4),dp(6));style(this,false);setOnClickListener{action()}
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        bars()
        runCatching { if(HttpResponseCache.getInstalled()==null) HttpResponseCache.install(cacheDir.resolve("tiles"),48L*1024*1024) }
        val root=col().apply{setBackgroundColor(getColor(R.color.surface))}
        home=root
        map=MapPane(this){
            if(tab!=0)select(0) else{
                val end=map.attractions.firstOrNull{it.id==destinationId}
                if(end!=null&&map.points.lastOrNull()!=Pt(end.lat,end.lon)){destination="";destinationId=""}
                refresh()
            }
        }
        map.onPlace={preview(it)}
        loadPins()
        val frame=FrameLayout(this)
        frame.addView(map)
        val tools=row()
        tools.addView(text(getString(R.string.find_places),15).apply{
            setCompoundDrawablesWithIntrinsicBounds(icon(R.drawable.g_search,softColor),null,null,null)
            compoundDrawablePadding=dp(12);setTextColor(softColor)
            background=shape(sheetColor,26);gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(18),0,dp(8),0);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
            setOnClickListener{browse(null,false,true)}
        },LinearLayout.LayoutParams(0,dp(48),1f))
        frame.addView(tools,FrameLayout.LayoutParams(-1,-2,Gravity.TOP).apply{setMargins(dp(15),dp(12),dp(15),0)})
        val locate=iconButton(R.drawable.g_gps,R.string.main_my_location){map.follow=map.guiding;awaitingGps=target!=null;geoControl.locate()}
        val badge=text("",12).apply{setBackgroundColor(getColor(R.color.surface));visibility=View.GONE}
        val chip=col().apply{
            gravity=Gravity.END
            addView(badge,LinearLayout.LayoutParams(-2,-2))
            addView(locate,LinearLayout.LayoutParams(dp(48),dp(48)))
        }
        frame.addView(chip,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.END).apply{
            setMargins(dp(10),0,dp(10),dp(24))
        })
        geoControl=LocationControl(this,map,badge)
        geoControl.onSignalLost={waitingForFix()}
        geoControl.onFix={p->
            guide(p)
            if(awaitingGps && target!=null){geoControl.manual();startWalk(Pt(p.lat,p.lon))}
        }
        locationChip=chip
        map.manualMove={map.follow=false;geoControl.manual()}
        val stage=LinearLayout(this)
        root.addView(stage,LinearLayout.LayoutParams(-1,0,1f))
        val side=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        val sideScroll=ScrollView(this).apply{addView(side,-1,-2)}
        fun layoutStage(wide:Boolean){
            stage.orientation=if(wide)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            frame.layoutParams=if(wide)LinearLayout.LayoutParams(0,-1,1f) else LinearLayout.LayoutParams(-1,0,1f)
            sideScroll.layoutParams=if(wide)LinearLayout.LayoutParams(minOf(dp(276),stage.width/2),-1)
                else LinearLayout.LayoutParams(-1,-2)
        }
        stage.addView(frame,LinearLayout.LayoutParams(-1,0,1f))
        stage.addView(sideScroll,-1,-2)
        stage.addOnLayoutChangeListener{_,_,_,_,_,_,_,_,_->
            val wide=stage.width>stage.height && stage.width>=dp(440)
            if(wide!=(stage.orientation==LinearLayout.HORIZONTAL))layoutStage(wide)
        }
        frame.addOnLayoutChangeListener{_,l,t,r,b,ol,ot,oright,ob->
            if(!map.guiding&&map.points.size>=2&&(r-l!=oright-ol||b-t!=ob-ot))map.fit()
        }
        fun updateSide(){
            sideScroll.visibility=if(map.guiding||panel.visibility==View.VISIBLE||preview.visibility==View.VISIBLE)View.VISIBLE else View.GONE
        }
        preview=col().apply{visibility=View.GONE;setPadding(dp(14),dp(8),dp(14),dp(10))}
        side.addView(preview,-1,-2)
        panel=col().apply{setPadding(dp(10),dp(6),dp(10),dp(8))}
        info=text("",13).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setTextColor(softColor)}
        result=text("",19).apply{setTypeface(android.graphics.Typeface.DEFAULT_BOLD);maxLines=2}
        panel.addView(row().apply{
            cell(result,2.4f)
            cell(button(getString(R.string.main_undo)){if(tab!=0||target!=null)select(0) else{
                if(map.points.isNotEmpty())map.points.removeAt(map.points.lastIndex)
                destination="";destinationId="";refresh()
            }})
        })
        panel.addView(info,-1,-2)
        criterion=button(""){routeOptions()}
        criterion.maxLines=1;criterion.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,1)
        save=button(getString(R.string.main_save)){store()}
        style(save,false)
        panel.addView(row().apply{
            cell(criterion,1.75f)
            cell(button(getString(R.string.main_reset)){select(0)})
            cell(save,1.2f)
        })
        launchWalk=button(getString(R.string.go_walk)){beginGuidance()}.apply{visibility=View.GONE}
        style(launchWalk,true)
        panel.addView(launchWalk,LinearLayout.LayoutParams(-1,dp(48)).apply{setMargins(dp(5),dp(6),dp(5),0)})
        side.addView(panel)
        walkingBox=col().apply{
            setPadding(dp(16),dp(10),dp(16),dp(12))
            visibility=View.GONE
        }
        direction=text("",18).apply{setTypeface(android.graphics.Typeface.DEFAULT_BOLD)}
        remaining=text("",14).apply{setTextColor(softColor)}
        walkProgress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=1000}
        walkingBox.addView(direction,-1,-2)
        walkingBox.addView(remaining,-1,-2)
        walkingBox.addView(walkProgress,-1,dp(18))
        walkingBox.addView(button(getString(R.string.end_walk)){endGuidance();map.fit()},-1,dp(48))
        side.addView(walkingBox,-1,-2)
        sideScroll.visibility=View.GONE
        adjustSide={updateSide()}
        nav=navigation{navigate(it)}
        highlight(nav,0)
        setContentView(col().apply{
            addView(FrameLayout(this@Main).apply{addView(root,-1,-1)},LinearLayout.LayoutParams(-1,0,1f))
            addView(nav,-1,-2)
        })
        syncCatalog(false)
        val draft=prefs.getString("draft",null)
        if(draft!=null&&JSONObject(draft).optInt("tab")==0)restore(JSONObject(draft)) else select(0)
        val pending=prefs.getString("pending",null)
        if(pending!=null)pool.execute{
            val p=runCatching{catalog.seedIfNeeded();catalog.places().firstOrNull{it.id==pending}}.getOrNull()
            if(p!=null)runOnUiThread{if(!isDestroyed&&map.points.isEmpty())prepareWalk(p,false)}
        }
        if(state?.getBoolean("profile")==true||prefs.getBoolean("returnProfile",false)){
            prefs.edit().remove("returnProfile").apply()
            account()
        }
        state?.getBundle("places")?.let{browse(it.getString("direct"),it.getBoolean("saved"),state=it)}
        handleVisit(intent)
    }
    private fun preview(p:Place){
        preview.removeAllViews()
        preview.visibility=View.VISIBLE
        panel.visibility=View.GONE;adjustSide()
        val thumb=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP;background=shape();clipToOutline=true}
        pool.execute{
            val bmp=runCatching{assets.open("images/"+p.id+".jpg").use{android.graphics.BitmapFactory.decodeStream(it)}}.getOrNull()
            runOnUiThread{if(!isDestroyed)thumb.setImageBitmap(bmp)}
        }
        preview.addView(row().apply{
            addView(thumb,dp(58),dp(58))
            cell(col().apply{
                addView(text(p.name,16).apply{setTypeface(android.graphics.Typeface.DEFAULT_BOLD)})
                addView(text(p.category,13).apply{setTextColor(softColor)})
            })
            addView(button("×"){map.selected=null;refresh()}.apply{contentDescription=getString(R.string.placesactivity_close)},dp(46),dp(46))
        },-1,-2)
        preview.addView(button(getString(R.string.open_place)){browse(p.id)}.also{style(it,true)},LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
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
    private lateinit var nav:LinearLayout
    private var places:PlacesPane?=null
    internal fun fromProfile()=profileOpen
    private fun browse(id:String?,savedOnly:Boolean=false,search:Boolean=false,state:Bundle?=null){
        if(savedOnly&&accountId==null){requireAccount();return}
        places?.close()
        geoControl.visible(false)
        highlight(nav,if(savedOnly)2 else 1)
        home.visibility=View.INVISIBLE
        val pane=PlacesPane(this,savedOnly,id,::navigate,::choosePlace)
        places=pane
        val content=pane.create(state,search)
        (home.parent as ViewGroup).addView(content,-1,-1)
        content.isClickable=true
        fade(content)
    }
    private fun fade(content:View){
        content.alpha=.5f
        content.animate().alpha(1f).setDuration(140).start()
    }
    private fun choosePlace(id:String,route:Boolean){
        navigate(0)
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
                    map.focusPlace(p);preview(p)
                }
            }
            val local=map.attractions.firstOrNull{it.id==id}
            if(local!=null)accept(local) else pool.execute{
                val p=runCatching{catalog.seedIfNeeded();catalog.places().firstOrNull{it.id==id}}.getOrNull()
                runOnUiThread{accept(p)}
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
        refresh()
        map.post{map.fit()}
    }
    private var profileScreen:View?=null
    private fun requireAccount(){
        AlertDialog.Builder(this).setTitle(R.string.favorites).setMessage(R.string.locked_saved)
            .setPositiveButton(R.string.auth_open){_,_->navigate(3);authForm()}
            .setNegativeButton(R.string.main_cancel,null).show()
    }
    private fun navigate(index:Int){
        if(index==2 && accountId==null){requireAccount();return}
        places?.close()
        places=null
        currentFocus?.let{getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken,0)}
        highlight(nav,index)
        profileScreen?.let{(home.parent as ViewGroup).removeView(it)}
        profileScreen=null
        profileOpen=false
        home.visibility=View.VISIBLE
        when(index){
            0->{fade(home);geoControl.visible(foreground && tab!=2)}
            1,2->browse(null,index==2)
            3->account()
        }
    }
    @Deprecated("Back on legacy Android")
    override fun onBackPressed(){
        when{
            places!=null||profileOpen->navigate(0)
            preview.visibility==View.VISIBLE->{map.selected=null;refresh()}
            map.guiding->{endGuidance();map.fit()}
            target!=null->select(0)
            else->super.onBackPressed()
        }
    }
    override fun onSaveInstanceState(outState:Bundle){
        places?.let{outState.putBundle("places",it.save())}
        outState.putBoolean("profile",profileOpen)
        super.onSaveInstanceState(outState)
    }
    private fun authForm(create:Boolean=false){
        val form=col().apply{setPadding(dp(20),dp(12),dp(20),dp(8))}
        fun field(label:Int,secret:Boolean):EditText{
            val input=EditText(this).apply{
                hint=getString(label);setSingleLine()
                setTextColor(inkColor);setHintTextColor(softColor)
                inputType=android.text.InputType.TYPE_CLASS_TEXT or
                    if(secret)android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD else android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                filters=arrayOf(android.text.InputFilter.LengthFilter(if(secret)128 else 48))
            }
            form.addView(input,-1,-2)
            return input
        }
        form.addView(text(getString(R.string.profile_intro),14))
        val login=field(R.string.login_name,false)
        if(create)login.setText(profile.getString("name",""))
        val secret=field(R.string.auth_password,true)
        val repeat=if(create)field(R.string.confirm_password,true) else null
        val migrate=CheckBox(this).apply{setTextColor(inkColor);setText(R.string.take_saved)}
        if(create&&!profile.getStringSet("favorites",emptySet()).isNullOrEmpty())form.addView(migrate)
        val change=if(create)R.string.local_entry else R.string.register_here
        val action=if(create)R.string.register_here else R.string.local_entry
        val dialog=AlertDialog.Builder(this).setTitle(action)
            .setView(ScrollView(this).apply{addView(form)})
            .setNeutralButton(change){_,_->authForm(!create)}
            .setPositiveButton(action,null).setNegativeButton(R.string.main_cancel,null).show()
        dialog.window?.setBackgroundDrawable(shape(pageColor,22,false))
        val submit=dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        submit.setOnClickListener{
            val name=login.text.toString().trim()
            if(name.isBlank()){login.error=getString(R.string.login_name);return@setOnClickListener}
            if(secret.length()<8){secret.error=getString(R.string.min_password);return@setOnClickListener}
            if(repeat!=null && !android.text.TextUtils.equals(secret.text,repeat.text)){
                repeat.error=getString(R.string.mismatch);return@setOnClickListener
            }
            val transfer=migrate.isChecked
            val password=CharArray(secret.length()){secret.text[it]}
            submit.isEnabled=false
            dialog.setCancelable(false)
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled=false
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled=false
            pool.execute{
                val auth=runCatching{Accounts.verify(this,name,password,create,transfer)}
                password.fill('\u0000')
                runOnUiThread{
                    if(isDestroyed||isFinishing||!dialog.isShowing)return@runOnUiThread
                    val key=auth.getOrNull()
                    if(key!=null){
                        profile.edit().putString("active.account",key).putBoolean("entered",true).remove("name").apply()
                        dialog.dismiss()
                        navigate(3)
                    }else{
                        dialog.setCancelable(true)
                        submit.isEnabled=true
                        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled=true
                        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled=true
                        secret.error=getString(if(auth.isFailure)R.string.auth_failure else if(create)R.string.name_taken else R.string.bad_login)
                    }
                }
            }
        }
    }
    private fun account(){
        val container=home.parent as ViewGroup
        profileScreen?.let{container.removeView(it)}
        home.visibility=View.GONE
        profileOpen=true
        geoControl.visible(false)
        val root=col().apply{setBackgroundColor(pageColor)}
        profileScreen=root
        container.addView(root,-1,-1)
        val body=col().apply{gravity=Gravity.TOP;setPadding(dp(20),dp(26),dp(20),dp(24))}
        val scroll=ScrollView(this).apply{isFillViewport=true;addView(body,-1,-2)}
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        highlight(nav,3)
        fade(scroll)
        fun block(v:View,margin:Int=14){
            body.addView(v,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(margin)})
        }
        fun heading(s:String)=text(s,28).apply{setTypeface(android.graphics.Typeface.DEFAULT_BOLD)}
        fun entry(value:String)=EditText(this).apply{
            setSingleLine();setText(value);hint=getString(R.string.display_name)
            setTextColor(inkColor);setHintTextColor(softColor);background=shape()
            setPadding(dp(16),dp(14),dp(16),dp(14));filters=arrayOf(android.text.InputFilter.LengthFilter(48))
        }
        val key=accountId
        val name=key?.let{profile.getString("display.$it",it)}.orEmpty()
        if(key==null && !profile.getBoolean("entered",false)){
            body.gravity=Gravity.CENTER
            block(heading("GeoKras").apply{gravity=Gravity.CENTER})
            block(text(getString(R.string.profile_intro),15).apply{gravity=Gravity.CENTER;setTextColor(softColor)})
            block(button(getString(R.string.local_entry)){authForm()}.also{style(it,true)},24)
            block(button(getString(R.string.register_here)){authForm(true)}.apply{background=shape()})
            block(button(getString(R.string.guest_entry)){
                profile.edit().putBoolean("entered",true).apply()
                account()
            }.apply{background=shape();setTextColor(accent)})
            block(text(getString(R.string.profile_help),13).apply{gravity=Gravity.CENTER;setTextColor(softColor)},24)
            return
        }
        block(heading(getString(R.string.profile)),0)
        val display=name.ifBlank{getString(R.string.guest)}
        val avatar=text(display.split(" ").filter{it.isNotBlank()}.take(2).joinToString(""){it.take(1)}.uppercase(),19).apply{
            background=shape(accent,32,false);gravity=Gravity.CENTER;setTextColor(getColor(R.color.on_accent))
        }
        block(row().apply{
            background=shape();setPadding(dp(16),dp(17),dp(12),dp(17))
            addView(avatar,dp(54),dp(54))
            cell(col().apply{
                addView(text(display,18).apply{setTypeface(android.graphics.Typeface.DEFAULT_BOLD)})
                addView(text(getString(R.string.profile_local),13).apply{setTextColor(softColor)})
            })
            addView(text("›",24))
            contentDescription=getString(if(key==null)R.string.auth_open else R.string.rename)
            setOnClickListener{
                if(key==null){authForm();return@setOnClickListener}
                val field=entry(name)
                AlertDialog.Builder(this@Main).setTitle(R.string.rename).setView(field)
                    .setPositiveButton(R.string.main_save){_,_->profile.edit().putString("display.$key",field.text.toString().trim().ifEmpty{key}).apply();account()}
                    .setNegativeButton(R.string.main_cancel,null).show()
            }
        },20)
        if(key==null)block(button(getString(R.string.auth_open)){authForm()}.also{style(it,true)})
        val menu=col().apply{background=shape();setPadding(dp(14),0,dp(14),0)}
        block(menu,20)
        fun option(image:Int,label:Int,value:String="",toggle:Boolean?=null,run:()->Unit){
            if(menu.childCount>0)menu.addView(View(this).apply{setBackgroundColor(getColor(R.color.border))},-1,dp(1))
            menu.addView(row().apply{
                minimumHeight=dp(60)
                addView(ImageView(this@Main).apply{setImageDrawable(icon(image))},dp(25),dp(25))
                cell(text(getString(label),15))
                if(toggle!=null)addView(Switch(this@Main).apply{isChecked=toggle;isClickable=false;isFocusable=false})
                else addView(text(value+"  ›",14).apply{setTextColor(softColor)})
                setOnClickListener{run()}
            },-1,-2)
        }
        val config=getSharedPreferences("appearance",0)
        val lang=config.getInt("language",0)
        val theme=config.getInt("theme",0)
        val night=resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK==android.content.res.Configuration.UI_MODE_NIGHT_YES
        option(R.drawable.g_globe,R.string.main_language,if(resources.configuration.locales[0].language=="en")"English" else getString(R.string.main_russian)){
            AlertDialog.Builder(this).setTitle(R.string.main_language)
                .setItems(arrayOf(getString(R.string.main_system_default),getString(R.string.main_russian),"English")){_,i->appearance(i,theme)}.show()
        }
        option(R.drawable.g_moon,R.string.main_dark_theme,toggle=night){appearance(lang,if(night)1 else 2)}
        option(R.drawable.g_bell,R.string.visit_short,toggle=visits.enabled){
            if(visits.enabled)AlertDialog.Builder(this).setMessage(R.string.notify_note)
                .setPositiveButton(android.R.string.ok){_,_->visits.enabled=false;account()}
                .setNegativeButton(R.string.main_cancel,null).show()
            else{visits.enabled=true;account();if(!visits.available())notificationHelp()}
        }
        option(R.drawable.g_clock,R.string.main_history,saved.length().toString()){navigate(0);history()}
        option(R.drawable.g_tune,R.string.route_options){routeOptions()}
        option(R.drawable.g_grid,R.string.app_data){appData()}
        option(R.drawable.g_pin,R.string.main_check_for_updates){checkUpdates()}
        val date=java.text.DateFormat.getDateTimeInstance(3,3,resources.configuration.locales[0])
        for(id in visits.entries()){
            val title=map.attractions.firstOrNull{it.id==id}?.name?:id
            block(button(title+" · "+date.format(java.util.Date(visits.time(id)))){browse(id)})
        }
        block(button(getString(R.string.sign_out)){
            profile.edit().remove("active.account").putBoolean("entered",false).apply()
            navigate(0)
        }.apply{background=shape();setTextColor(accent)},22)
        block(text("GeoKras · "+BuildConfig.VERSION_NAME,13).apply{gravity=Gravity.CENTER;setTextColor(softColor)})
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
    private fun snapshot()=JSONObject().put("tab",tab).put("destination",destination).put("placeId",destinationId).put("mode",mode)
        .put("stairs",stairs).put("surface",surface).put("points",points()).put("title",result.text.toString())
    private fun restore(o:JSONObject){
        mode=o.getInt("mode");stairs=o.getBoolean("stairs");surface=o.getInt("surface")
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
    private fun beginGuidance(){
        if(map.line.size<2||map.line.size!=times.size)return
        walking=Walk(map.line,times)
        map.guiding=true
        map.follow=true
        map.keepScreenOn=true
        panel.visibility=View.GONE
        walkingBox.visibility=View.VISIBLE
        walkProgress.progress=0
        adjustSide()
        waitingForFix()
        geoControl.locate()
    }
    private fun endGuidance(){
        if(!map.guiding)return
        walking=null
        map.guiding=false
        map.follow=false
        map.passed=0
        map.keepScreenOn=false
        walkingBox.visibility=View.GONE
        panel.visibility=View.VISIBLE
        adjustSide()
    }
    private fun waitingForFix(){
        if(!map.guiding||walking?.arrived==true)return
        direction.text=getString(R.string.wait_gps)
        remaining.text=getString(R.string.walk_gps_hint)
    }
    private fun guide(p:Position){
        val walk=walking?:return
        if(walk.arrived)return
        if(p.accuracy>35f||android.os.SystemClock.elapsedRealtime()-p.measuredAt>15000){
            waitingForFix()
            return
        }
        val step=walk.update(p)
        if(step.deviation>0){
            direction.text=getString(R.string.off_walk,step.deviation.roundToInt())
            remaining.text=getString(R.string.return_walk)
            return
        }
        map.passed=step.index
        walkProgress.progress=if(walk.arrived)1000 else (1000*(1-step.time/times.last())).roundToInt()
        if(walk.arrived){
            map.keepScreenOn=false
            map.follow=false
            direction.text=getString(R.string.walk_done)
            remaining.text=if(lastGap>0)getString(R.string.approach_gap,lastGap) else destination
            return
        }
        val cue=when(step.turn){
            -1->R.string.turn_left
            1->R.string.turn_right
            2->R.string.turn_back
            else->R.string.walk_straight
        }
        direction.text=getString(cue,step.until.roundToInt())
        remaining.text=getString(R.string.walk_left,step.remaining.roundToInt(),ceil(step.time*.06/speed).toInt())+
            if(lastGap>0)" · "+getString(R.string.approach_gap,lastGap) else ""
    }
    private fun refresh(){
        endGuidance()
        launchWalk.visibility=View.GONE
        routeJob?.cancel(true)
        preview.visibility=View.GONE
        panel.visibility=if(map.points.isEmpty()&&target==null)View.GONE else View.VISIBLE
        adjustSide()
        info.setOnClickListener{AlertDialog.Builder(this).setMessage(info.text).setPositiveButton(android.R.string.ok,null).show()}
        val id=++ticket
        criterion.text=modes[mode]+" ▾";criterion.contentDescription=getString(R.string.main_route_preference)+", "+modes[mode]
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
        val a=points();val m=mode;val s=stairs;val f=surface;val weights=loadWeights(m)
        result.text=getString(R.string.main_finding_a_route)
        val isPlace=destinationId.isNotBlank()
        routeJob=pool.submit{
            val answer=runCatching{router.route(a,m,s,f,isPlace,weights).let{r->
                val path=r.getJSONArray("path")
                val pts=List(path.length()){i->val t=path.getJSONArray(i);Pt(t.getDouble(0),t.getDouble(1))}
                r to pts
            }}
            runOnUiThread{
                if(id!=ticket||isDestroyed)return@runOnUiThread
                answer.onSuccess{(r,pts)->
                    val elapsed=r.getJSONArray("times")
                    times=DoubleArray(elapsed.length()){elapsed.getDouble(it)}
                    lastGap=r.getDouble("gap").roundToInt()
                    launchWalk.visibility=View.VISIBLE
                    finishRoute(pts,r.getDouble("d"),r.getDouble("time"))
                    val title=map.attractions.firstOrNull{it.id==destinationId}?.name?:destination
                    if(isPlace||resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE)map.fit()
                    val gap=r.getDouble("gap").roundToInt()
                    info.text=if(gap>0)getString(R.string.approach_gap,gap) else (if(title.isBlank())"" else title+" · ")+getString(R.string.main_stairs)+r.getDouble("steps").roundToInt()+getString(R.string.main_m_difficult_sections)+r.getDouble("hard").roundToInt()+getString(R.string.main_m_unknown_surface)+r.getDouble("unknown").roundToInt()+getString(R.string.main_m)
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
    private fun loadWeights(i:Int):DoubleArray {
        val values=Router.defaults(i)
        for(j in values.indices){
            values[j]=prefs.getInt("weight.$i.$j",(10*values[j]).roundToInt()).coerceIn(10,50)/10.0
        }
        return values
    }
    private fun editWeights(i:Int,values:DoubleArray){
        val box=col().apply{setPadding(dp(16),dp(10),dp(16),dp(8))}
        box.addView(text(getString(R.string.weights_hint),13).apply{setTextColor(softColor)})
        val bars=Array(4){j->
            val name=if(j==0)getString(R.string.other_road) else surfaces[j]
            val caption=text("",15)
            fun show(n:Int){caption.text=name+"   × "+String.format(resources.configuration.locales[0],"%.1f",1+n/10.0)}
            val bar=SeekBar(this).apply{
                max=40
                contentDescription=name
                progress=(values[j]*10).roundToInt()-10
                show(progress)
                setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                    override fun onProgressChanged(view:SeekBar,n:Int,user:Boolean){show(n)}
                    override fun onStartTrackingTouch(view:SeekBar){}
                    override fun onStopTrackingTouch(view:SeekBar){}
                })
            }
            caption to bar
        }
        for(j in listOf(1,2,3,0)){
            box.addView(bars[j].first)
            box.addView(bars[j].second,-1,dp(48))
        }
        box.addView(button(getString(R.string.weight_reset)){
            val defaults=Router.defaults(i)
            bars.forEachIndexed{j,p->p.second.progress=(10*defaults[j]).roundToInt()-10}
        },-1,-2)
        AlertDialog.Builder(this).setTitle(modes[i]).setView(ScrollView(this).apply{addView(box)})
            .setPositiveButton(android.R.string.ok){_,_->bars.forEachIndexed{j,p->values[j]=1+p.second.progress/10.0}}
            .setNegativeButton(R.string.main_cancel,null).show().window?.setBackgroundDrawable(shape(pageColor,22,false))
    }
    private fun routeOptions(){
        val edited=Array(3){loadWeights(it)}
        var selected=mode
        var covering=surface
        val box=col().apply{setPadding(dp(18),dp(10),dp(18),dp(12))}
        fun label(id:Int)=text(getString(id),14).apply{setTextColor(softColor)}
        box.addView(label(R.string.main_route_preference))
        val group=RadioGroup(this)
        val surfaceLabel=label(R.string.main_preferred_surface_for_comfortable_routes)
        lateinit var pick:Button
        pick=button(surfaces[covering]+"  ▾"){
            AlertDialog.Builder(this).setTitle(R.string.main_preferred_surface_for_comfortable_routes)
                .setSingleChoiceItems(surfaces.toTypedArray(),covering){d,i->
                    covering=i
                    pick.text=surfaces[i]+"  ▾"
                    d.dismiss()
                }.show()
        }
        fun update(){
            val visibility=if(selected==2)View.VISIBLE else View.GONE
            surfaceLabel.visibility=visibility
            pick.visibility=visibility
        }
        modes.forEachIndexed{i,name->
            group.addView(RadioButton(this).apply{
                id=View.generateViewId();text=name;minimumHeight=dp(48);setTextColor(inkColor)
                isChecked=i==selected
                setOnClickListener{selected=i;update()}
            },-1,-2)
        }
        box.addView(group,-1,-2)
        val allow=Switch(this).apply{
            text=getString(R.string.main_allow_stairs);isChecked=stairs
            minimumHeight=dp(60);setTextColor(inkColor)
        }
        box.addView(allow,-1,-2)
        box.addView(surfaceLabel)
        box.addView(pick,-1,-2)
        box.addView(button(getString(R.string.weights)){editWeights(selected,edited[selected])}.also{style(it,true)},
            LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
        update()
        AlertDialog.Builder(this).setTitle(R.string.route_options).setView(ScrollView(this).apply{addView(box)})
            .setPositiveButton(R.string.main_apply){_,_->
                val editor=prefs.edit()
                edited.forEachIndexed{i,row->row.forEachIndexed{j,w->editor.putInt("weight.$i.$j",(w*10).roundToInt())}}
                editor.apply()
                mode=selected;stairs=allow.isChecked;surface=covering;refresh()
            }
            .setNegativeButton(R.string.main_cancel,null).show().window?.setBackgroundDrawable(shape(pageColor,22,false))
    }
    private fun appData(){
        val box=col().apply{setPadding(dp(20),dp(12),dp(20),dp(8))}
        fun item(view:View){
            box.addView(view,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(10)})
        }
        catalogStatus=text(if(syncing)getString(R.string.main_updating_catalogue) else catalog.status,13).apply{setTextColor(softColor)}
        item(requireNotNull(catalogStatus))
        reloadButton=button(getString(R.string.main_refresh_catalogue)){syncCatalog(true)}.apply{isEnabled=!syncing}
        item(requireNotNull(reloadButton))
        fun link(label:String,url:String)=item(text(label).apply{
            gravity=Gravity.CENTER;minimumHeight=dp(48);setTextColor(accent);setOnClickListener{open(url)}
        })
        link("© OpenStreetMap · ODbL","https://www.openstreetmap.org/copyright")
        link("GitHub · Nihval/GeoKras","https://github.com/"+repo)
        AlertDialog.Builder(this).setTitle("GeoKras "+BuildConfig.VERSION_NAME)
            .setView(ScrollView(this).apply{addView(box)}).setPositiveButton(android.R.string.ok,null)
            .show().window?.setBackgroundDrawable(shape(pageColor,22,false))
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
    override fun onPause(){places?.pause();foreground=false;geoControl.visible(false);prefs.edit().putString("pending",target?.id).putString("draft",snapshot().toString()).apply();super.onPause()}
    override fun onDestroy(){places?.close();catalog.shutdown();map.stop();pool.shutdownNow();super.onDestroy()}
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
