package ru.geokras.lines

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.*
import android.util.LruCache
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import java.util.concurrent.Executors

class PlacesActivity:GeoActivity() {
    private val visits by lazy{ Visits(this) }
    private val onlySaved by lazy{intent.getBooleanExtra("saved",false)}
    private var waiting:String?=null
    private var reminderLabel:TextView?=null
    private val catalog by lazy { Catalog(this) }
    private val io=Executors.newSingleThreadExecutor()
    private val images=LruCache<String,Bitmap>(15)
    private val dark get()=getColor(R.color.ink)
    private val teal get()=getColor(R.color.accent)
    private val grey get()=getColor(R.color.muted)
    private val pale get()=getColor(R.color.page)
    private val prefs by lazy { getSharedPreferences(if(onlySaved)"saved_view" else "catalog_view",MODE_PRIVATE) }
    private var all=listOf<Place>()
    private var category:String?=null
    private var ready=false
    private lateinit var query:EditText
    private lateinit var categories:LinearLayout
    private lateinit var counter:TextView
    private lateinit var empty:TextView
    private lateinit var results:ListView
    private val adapter by lazy { Cards() }
    private fun dp(i:Int)=(i*resources.displayMetrics.density+.5f).toInt()
    private fun bg(color:Int,r:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat()}
    private fun title(s:String,size:Int,color:Int,bold:Boolean=false)=TextView(this).apply{
        text=s;textSize=size.toFloat();setTextColor(color)
        if(bold)setTypeface(Typeface.DEFAULT_BOLD)
    }
    private fun action(s:String,fn:()->Unit)=title(s,14,teal,true).apply{
        gravity=Gravity.CENTER;minHeight=dp(44);setPadding(dp(13),0,dp(13),0)
        background=bg(getColor(R.color.surface),18);isFocusable=true;setOnClickListener{fn()}
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        waiting=state?.getString("waiting")
        bars()
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(pale)}
        val compact=resources.configuration.screenHeightDp<450
        val top=title(getString(if(onlySaved)R.string.favorites else R.string.nav_places),28,dark,true)
        top.setPadding(dp(18),dp(20),dp(14),0)
        if(!compact||onlySaved)root.addView(top,-1,-2)
        counter=title(getString(R.string.city),13,grey)
        counter.setPadding(dp(18),dp(4),dp(18),dp(9))
        if(!compact)root.addView(counter,-1,-2)
        fun go(to:Int){
            setResult(RESULT_OK,Intent().putExtra("nav",to));finish()
        }
        query=EditText(this).apply{
            hint=getString(R.string.placesactivity_search_by_name);textSize=16f;setTextColor(dark);setHintTextColor(grey)
            background=shape(sheetColor,16)
            setCompoundDrawablesWithIntrinsicBounds(icon(R.drawable.g_search,grey),null,null,null)
            compoundDrawablePadding=dp(10)
            setPadding(dp(14),0,dp(10),0)
            setSingleLine();imeOptions=EditorInfo.IME_ACTION_SEARCH
            if(!onlySaved)setText(prefs.getString("query",""))
            setOnEditorActionListener { _,_,_ -> hideKeyboard();true }
        }
        val searchBox=LinearLayout(this).apply{
            setPadding(dp(14),dp(4),dp(14),dp(10))
            addView(query,LinearLayout.LayoutParams(0,dp(48),1f))
            addView(action("×"){
                category=null;query.setText("");hideKeyboard();paintChips();filter()
            }.apply{contentDescription=getString(R.string.placesactivity_reset);textSize=22f;background=null},dp(44),dp(48))
        }
        if(!onlySaved)root.addView(searchBox,-1,-2)
        categories=LinearLayout(this)
        if(!onlySaved)root.addView(HorizontalScrollView(this).apply{
            isHorizontalScrollBarEnabled=false;setPadding(dp(12),0,dp(12),0);addView(categories)
        },-1,-2)
        empty=title("",16,grey).apply{gravity=Gravity.CENTER;setPadding(dp(20),dp(24),dp(20),dp(12))}
        root.addView(empty,-1,-2)
        val addPlaces=action("＋  "+getString(R.string.add_places)){go(1)}.apply{
            background=shape(pageColor,16).apply{setStroke(dp(1),teal,dp(5).toFloat(),dp(4).toFloat())}
        }
        results=ListView(this).apply{
            divider=android.graphics.drawable.ColorDrawable(pale);dividerHeight=dp(10);setPadding(dp(14),dp(10),dp(14),dp(16))
            if(onlySaved)addFooterView(addPlaces,null,false)
            clipToPadding=false;adapter=this@PlacesActivity.adapter
            setOnItemClickListener { _,_,i,_->this@PlacesActivity.adapter.items.getOrNull(i)?.let{showPlace(it)} }
        }
        root.addView(results,LinearLayout.LayoutParams(-1,0,1f))
        val nav=navigation(if(onlySaved)2 else 1){go(it)}
        root.addView(nav,-1,-2)
        root.addOnLayoutChangeListener{_,_,t,_,b,_,_,_,_->
            val small=b-t<dp(330)
            nav.visibility=if(small&&query.hasFocus())View.GONE else View.VISIBLE
            if(!onlySaved)top.visibility=if(small)View.GONE else View.VISIBLE
        }
        setContentView(root)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if(!onlySaved)category=prefs.getString("category",null)
        if(intent.getBooleanExtra("search",false)){
            query.requestFocus()
            query.postDelayed({getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(query,0)},280)
        }
        query.addTextChangedListener(object:TextWatcher{
            override fun afterTextChanged(s:Editable?) { if(ready)filter() }
            override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
        })
        io.execute {
            val rows=runCatching { catalog.seedIfNeeded();catalog.places() }.getOrDefault(emptyList())
            runOnUiThread{
                if(isDestroyed||isFinishing)return@runOnUiThread
                all=rows
                if(rows.isNotEmpty()){
                    val removed=favorites-rows.map{it.id}.toSet()
                    if(removed.isNotEmpty()){
                        profile.edit().putStringSet("favorites",favorites-removed).apply()
                        if(onlySaved)Toast.makeText(this,R.string.missing_place,Toast.LENGTH_LONG).show()
                    }
                }
                if(all.none{it.group==category})category=null
                for(cat in listOf<String?>(null)+all.map{it.group}.distinct().sorted()){
                    val chip=action(all.firstOrNull{it.group==cat}?.category?:getString(R.string.placesactivity_all)){category=cat;paintChips();filter();hideKeyboard()}
                    chip.tag=cat
                    categories.addView(chip,LinearLayout.LayoutParams(-2,-2).apply{marginEnd=dp(7)})
                }
                val initial=state?.getString("detail")?:if(state==null)intent.getStringExtra("place") else null
                if(initial!=null){
                    val match=all.firstOrNull{it.id==initial}
                    if(match!=null)showPlace(match)
                    else Toast.makeText(this,R.string.missing_place,Toast.LENGTH_LONG).show()
                }
                ready=true;paintChips();filter()
                results.setSelectionFromTop(prefs.getInt("position",0).coerceIn(0,maxOf(0,adapter.count-1)),prefs.getInt("offset",0))
            }
        }
    }
    private fun hideKeyboard(){
        getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(query.windowToken,0)
    }
    private fun paintChips(){
        for(i in 0 until categories.childCount){
            val chip=categories.getChildAt(i) as TextView
            val selected=chip.tag==category
            chip.isSelected=selected
            chip.background=bg(if(selected)teal else getColor(R.color.surface),20)
            chip.setTextColor(if(selected)getColor(R.color.on_accent) else dark)
        }
    }
    private fun filter(){
        val saved=favorites
        adapter.items=if(onlySaved)all.filter{it.id in saved} else all.matching(query.text.toString(),category)
        adapter.notifyDataSetChanged()
        results.setSelection(0)
        counter.text=if(onlySaved)getString(R.string.saved_count,adapter.count) else getString(R.string.city)+" · "+getString(R.string.placesactivity_found_d_of_d,adapter.count,all.size)
        empty.visibility=if(adapter.count==0)View.VISIBLE else View.GONE
        empty.text=if(onlySaved&&favorites.isEmpty())getString(R.string.empty_saved) else if(all.isEmpty())getString(R.string.placesactivity_catalogue_unavailable_refresh_it_in_map)
            else getString(R.string.placesactivity_no_places_found_change_your_search_or_re)
    }
    private fun open(url:String){
        if(url.startsWith("https://"))runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}
    }
    private var detail:String?=null
    override fun onSaveInstanceState(outState:Bundle){
        outState.putString("detail",detail);outState.putString("waiting",waiting)
        super.onSaveInstanceState(outState)
    }
    @android.annotation.SuppressLint("MissingPermission")
    private fun distance(p:Place):String {
        val missing=getString(R.string.placesactivity_distance_unavailable)
        val lm=getSystemService(android.location.LocationManager::class.java)?:return missing
        val now=android.os.SystemClock.elapsedRealtimeNanos()
        val fix=runCatching{lm.getProviders(true).mapNotNull{provider->
            runCatching{lm.getLastKnownLocation(provider)}.getOrNull()
        }.filter{now-it.elapsedRealtimeNanos in 0L..60_000_000_000L}.maxByOrNull{it.elapsedRealtimeNanos}}.getOrNull()?:return missing
        val d=FloatArray(1)
        android.location.Location.distanceBetween(fix.latitude,fix.longitude,p.lat,p.lon,d)
        return getString(R.string.placesactivity_straight_line)+if(d[0]<1000)getString(R.string.placesactivity_f_m).format(resources.configuration.locales[0],d[0]) else getString(R.string.placesactivity_f_km).format(resources.configuration.locales[0],d[0]/1000)
    }
    private fun showPlace(p:Place){
        hideKeyboard()
        detail=p.id
        val photo=ImageView(this).apply{
            scaleType=ImageView.ScaleType.CENTER_CROP
            contentDescription=p.name
            setImageResource(R.drawable.brand)
        }
        io.execute{
            val bmp=runCatching{assets.open("images/"+p.id+".jpg").use{BitmapFactory.decodeStream(it)}}.getOrNull()
            if(bmp!=null)runOnUiThread{if(!isDestroyed)photo.setImageBitmap(bmp)}
        }
        val dialog=android.app.Dialog(this,R.style.GeoTheme)
        val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(pale)}
        val scroll=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        val banner=FrameLayout(this).apply{
            addView(photo,-1,-1)
            addView(iconButton(R.drawable.g_back,R.string.main_back){dialog.dismiss()},FrameLayout.LayoutParams(dp(46),dp(46)).apply{setMargins(dp(16),dp(14),0,0)})
            val heart=action(""){}
            bindFavorite(heart,p)
            addView(heart,FrameLayout.LayoutParams(dp(46),dp(46),Gravity.END).apply{setMargins(0,dp(14),dp(16),0)})
        }
        scroll.addView(banner,-1,dp(236))
        val body=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(10),dp(20),dp(12))
            background=shape(pale,26,false)
            addView(title(p.category,13,teal,true).apply{
                background=bg(getColor(R.color.tint),18);setPadding(dp(12),dp(6),dp(12),dp(6))
            },-2,-2)
            addView(title(p.name,24,dark,true).apply{setPadding(0,dp(12),0,0)})
            addView(title(distance(p),15,dark,true).apply{setPadding(0,dp(12),0,dp(6))})
            addView(title(p.address,15,teal,true))
            addView(title(p.history,16,dark).apply{setLineSpacing(dp(3).toFloat(),1f);setPadding(0,dp(16),0,dp(16))})
            reminderLabel=action(reminderText(p.id)){remind(p.id)}.apply{
                background=shape();setCompoundDrawablesWithIntrinsicBounds(icon(R.drawable.g_bell),null,null,null)
            }
            addView(reminderLabel,-1,-2)
            addView(action(getString(R.string.placesactivity_show_on_map)){
                setResult(RESULT_OK,Intent().putExtra("place",p.id));finish()
            }.apply{background=null},-1,-2)
            addView(action(getString(R.string.placesactivity_information_source)){open(p.source)})
            if(p.credit.isNotEmpty()){
                addView(title(getString(R.string.placesactivity_photo)+p.credit+" · "+p.license,13,grey))
                addView(action(getString(R.string.placesactivity_photo_on_wikimedia_commons)){open(p.photoSource)})
                val license=when(p.license){
                    "CC0"->"publicdomain/zero/1.0"
                    "Public domain"->"publicdomain/mark/1.0"
                    else->"licenses/"+p.license.removePrefix("CC ").lowercase().replace(" ","/")
                }
                addView(action(getString(R.string.placesactivity_terms_of_use)){open("https://creativecommons.org/$license/")})
            }
        }
        scroll.addView(body,LinearLayout.LayoutParams(-1,-2).apply{topMargin=-dp(20)})
        content.addView(ScrollView(this).apply{addView(scroll)},LinearLayout.LayoutParams(-1,0,1f))
        content.addView(action(getString(R.string.route_to)){
            setResult(RESULT_OK,Intent().putExtra("place",p.id).putExtra("route",true));finish()
        }.apply{background=bg(teal,16);setTextColor(getColor(R.color.on_accent));textSize=16f},
            LinearLayout.LayoutParams(-1,dp(52)).apply{setMargins(dp(18),dp(10),dp(18),dp(14))})
        dialog.setContentView(content)
        dialog.setOnDismissListener{
            detail=null
            if(!isDestroyed&&intent.getStringExtra("place")!=null&&!isChangingConfigurations)finish()
        }
        dialog.show()
        dialog.window?.let{it.setLayout(-1,-1);bars(it)}
        detailDialog=dialog
    }
    private var detailDialog:android.app.Dialog?=null
    private fun bindFavorite(view:TextView,p:Place){
        val liked=p.id in favorites
        view.contentDescription=getString(if(liked)R.string.favorite_remove else R.string.favorite_add)
        view.setPadding(0,0,0,0)
        view.gravity=Gravity.CENTER
        val heart=icon(if(liked)R.drawable.g_liked else R.drawable.g_heart)
        view.setCompoundDrawablesWithIntrinsicBounds(null,heart,null,null)
        view.setPadding(0,dp(11),0,0)
        view.background=shape(sheetColor,24,false)
        view.setOnClickListener{
            toggleFavorite(p.id)
            bindFavorite(view,p)
            if(onlySaved)filter() else adapter.notifyDataSetChanged()
        }
    }
    private fun reminderText(id:String):String{
        val time=visits.time(id)
        if(time==0L)return getString(R.string.remind)
        val df=java.text.DateFormat.getDateTimeInstance(3,3,resources.configuration.locales[0])
        return getString(R.string.reminder_for,df.format(java.util.Date(time)))
    }
    override fun onResume(){
        super.onResume()
        detail?.let{reminderLabel?.text=reminderText(it)}
    }
    private fun remind(id:String){
        if(visits.time(id)>0L){
            AlertDialog.Builder(this).setTitle(reminderText(id))
                .setPositiveButton(R.string.change){_,_->prepareVisit(id)}
                .setNegativeButton(R.string.cancel_visit){_,_->visits.cancel(id);reminderLabel?.text=reminderText(id)}
                .show()
        }else prepareVisit(id)
    }
    private fun prepareVisit(id:String){
        if(!visits.enabled){
            AlertDialog.Builder(this).setMessage(R.string.reminder_off)
                .setPositiveButton(R.string.enable){_,_->visits.enabled=true;prepareVisit(id)}
                .setNegativeButton(R.string.main_cancel,null).show()
            return
        }
        if(android.os.Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0){
            waiting=id
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),190)
            return
        }
        if(!visits.available()){notificationHelp();return}
        val cal=java.util.Calendar.getInstance()
        cal.timeInMillis=visits.time(id).takeIf{it>System.currentTimeMillis()}?:System.currentTimeMillis()+3600000
        android.app.DatePickerDialog(this,{_,year,month,day->
            android.app.TimePickerDialog(this,{_,hour,minute->
                cal.set(year,month,day,hour,minute,0)
                cal.set(java.util.Calendar.MILLISECOND,0)
                if(cal.timeInMillis<=System.currentTimeMillis())Toast.makeText(this,R.string.future,Toast.LENGTH_LONG).show()
                else runCatching{
                    visits.schedule(id,cal.timeInMillis)
                    reminderLabel?.text=reminderText(id)
                    Toast.makeText(this,reminderText(id),Toast.LENGTH_LONG).show()
                }.onFailure{Toast.makeText(this,R.string.notify_error,Toast.LENGTH_LONG).show()}
            },cal.get(11),cal.get(12),android.text.format.DateFormat.is24HourFormat(this)).show()
        },cal.get(1),cal.get(2),cal.get(5)).apply{datePicker.minDate=System.currentTimeMillis()}.show()
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==190){
            val id=waiting
            waiting=null
            if(results.firstOrNull()==0&&id!=null)prepareVisit(id) else notificationHelp()
        }
    }
    private inner class Holder {
        val image=ImageView(this@PlacesActivity).apply{scaleType=ImageView.ScaleType.CENTER_CROP}
        val type=title("",12,teal,true)
        val favorite=action(""){}.apply{isFocusable=false}
        val name=title("",17,dark,true)
        val summary=title("",14,grey)
        val root=LinearLayout(this@PlacesActivity).apply{
            background=shape();gravity=Gravity.CENTER_VERTICAL;setPadding(dp(10),dp(10),dp(6),dp(10))
            image.background=bg(pale,13);image.clipToOutline=true
            addView(image,dp(76),dp(80))
            addView(LinearLayout(this@PlacesActivity).apply{
                orientation=LinearLayout.VERTICAL;setPadding(dp(12),0,0,0)
                name.textSize=16f;name.setSingleLine(false)
                type.setPadding(0,dp(5),0,dp(4))
                summary.maxLines=1;summary.ellipsize=TextUtils.TruncateAt.END;summary.textSize=12f
                addView(name);addView(type);addView(summary)
            },LinearLayout.LayoutParams(0,-2,1f))
            addView(favorite,LinearLayout.LayoutParams(dp(44),dp(44)).apply{gravity=Gravity.TOP})
        }
    }
    private inner class Cards:BaseAdapter(){
        var items=listOf<Place>()
        override fun getCount()=items.size
        override fun getItem(i:Int)=items[i]
        override fun getItemId(i:Int)=i.toLong()
        override fun getView(i:Int,old:View?,parent:ViewGroup):View{
            val h=old?.tag as? Holder ?: Holder().also{it.root.tag=it}
            val p=items[i]
            bindFavorite(h.favorite,p)
            h.type.text=p.category;h.name.text=p.name;h.summary.text=p.address.removePrefix("Красноярск, ").removeSuffix(", Krasnoyarsk")
            h.image.contentDescription=p.name;h.image.tag=p.id
            val cached=images.get(p.id)
            if(cached!=null)h.image.setImageBitmap(cached)
            else{
                h.image.setImageResource(R.drawable.brand)
                if(p.photo.isNotBlank()&&p.id.matches(Regex("[a-z0-9-]+")))io.execute{
                    val bmp=images.get(p.id)?:runCatching {
                        assets.open("images/"+p.id+".jpg").use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=2})}
                    }.getOrNull()
                    if(bmp!=null){
                        images.put(p.id,bmp)
                        runOnUiThread{if(!isDestroyed&&h.image.tag==p.id)h.image.setImageBitmap(bmp)}
                    }
                }
            }
            return h.root
        }
    }
    override fun onPause(){
        if(ready)prefs.edit().putString("query",query.text.toString()).putString("category",category)
            .putInt("position",results.firstVisiblePosition).putInt("offset",results.getChildAt(0)?.top?:0).apply()
        super.onPause()
    }
    override fun onDestroy(){
        detailDialog?.setOnDismissListener(null);detailDialog?.dismiss()
        io.execute{catalog.close()};io.shutdown()
        super.onDestroy()
    }
}
