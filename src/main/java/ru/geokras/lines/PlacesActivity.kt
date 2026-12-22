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
    private val catalog by lazy { Catalog(this) }
    private val io=Executors.newSingleThreadExecutor()
    private val images=LruCache<String,Bitmap>(15)
    private val dark get()=getColor(R.color.ink)
    private val teal get()=getColor(R.color.accent)
    private val grey get()=getColor(R.color.muted)
    private val pale get()=getColor(R.color.page)
    private val prefs by lazy { getSharedPreferences("catalog_view",MODE_PRIVATE) }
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
        window.statusBarColor=getColor(R.color.header)
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(pale)}
        val top=LinearLayout(this).apply{
            setBackgroundColor(getColor(R.color.header));gravity=Gravity.CENTER_VERTICAL;setPadding(dp(10),dp(10),dp(12),dp(10))
            addView(action(getString(R.string.placesactivity_map)){finish()})
            addView(title(getString(R.string.placesactivity_catalogue),22,Color.WHITE,true).apply{gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,-2,1f))
            addView(ImageView(this@PlacesActivity).apply{setImageResource(R.drawable.brand)},dp(40),dp(40))
        }
        root.addView(top,-1,-2)
        query=EditText(this).apply{
            hint=getString(R.string.placesactivity_search_by_name);textSize=16f;setTextColor(dark);setHintTextColor(grey)
            background=bg(getColor(R.color.surface),14);setPadding(dp(14),0,dp(10),0)
            setSingleLine();imeOptions=EditorInfo.IME_ACTION_SEARCH
            setText(prefs.getString("query",""))
            setOnEditorActionListener { _,_,_ -> hideKeyboard();true }
        }
        root.addView(query,LinearLayout.LayoutParams(-1,dp(48)).apply{setMargins(dp(12),dp(12),dp(12),dp(8))})
        categories=LinearLayout(this)
        root.addView(HorizontalScrollView(this).apply{
            isHorizontalScrollBarEnabled=false;setPadding(dp(12),0,dp(12),0);addView(categories)
        },-1,-2)
        counter=title(getString(R.string.placesactivity_loading_catalogue),14,grey,true)
        root.addView(LinearLayout(this).apply{
            gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),dp(4),dp(12),dp(4))
            addView(counter,LinearLayout.LayoutParams(0,-2,1f))
            addView(action(getString(R.string.placesactivity_reset)){
                category=null;query.setText("");hideKeyboard();paintChips();filter()
            }.apply{background=null})
        },-1,-2)
        empty=title("",16,grey).apply{gravity=Gravity.CENTER;setPadding(dp(20),dp(24),dp(20),dp(12))}
        root.addView(empty,-1,-2)
        results=ListView(this).apply{
            divider=null;dividerHeight=dp(10);setPadding(dp(12),0,dp(12),dp(16))
            clipToPadding=false;adapter=this@PlacesActivity.adapter
            setOnItemClickListener { _,_,i,_->showPlace(this@PlacesActivity.adapter.items[i]) }
        }
        root.addView(results,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        category=prefs.getString("category",null)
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
                if(all.none{it.group==category})category=null
                for(cat in listOf<String?>(null)+all.map{it.group}.distinct().sorted()){
                    val chip=action(all.firstOrNull{it.group==cat}?.category?:getString(R.string.placesactivity_all)){category=cat;paintChips();filter();hideKeyboard()}
                    chip.tag=cat
                    categories.addView(chip,LinearLayout.LayoutParams(-2,-2).apply{marginEnd=dp(7)})
                }
                val initial=state?.getString("detail")?:if(state==null)intent.getStringExtra("place") else null
                all.firstOrNull{initial!=null&&it.id==initial}?.let{showPlace(it)}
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
        adapter.items=all.matching(query.text.toString(),category)
        adapter.notifyDataSetChanged()
        results.setSelection(0)
        counter.text=getString(R.string.placesactivity_found_d_of_d,adapter.count,all.size)
        empty.visibility=if(adapter.count==0)View.VISIBLE else View.GONE
        empty.text=if(all.isEmpty())getString(R.string.placesactivity_catalogue_unavailable_refresh_it_in_map)
            else getString(R.string.placesactivity_no_places_found_change_your_search_or_re)
    }
    private fun open(url:String){
        if(url.startsWith("https://"))runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}
    }
    private var detail:String?=null
    override fun onSaveInstanceState(outState:Bundle){
        outState.putString("detail",detail)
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
            val bmp=images.get(p.id)?:runCatching{assets.open("images/"+p.id+".jpg").use{BitmapFactory.decodeStream(it)}}.getOrNull()
            if(bmp!=null)runOnUiThread{if(!isDestroyed)photo.setImageBitmap(bmp)}
        }
        val body=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(10),dp(20),dp(12))
            addView(photo,-1,dp(155))
            addView(title(distance(p),15,dark,true).apply{setPadding(0,dp(12),0,dp(6))})
            addView(title(p.address,15,teal,true))
            addView(title(p.history,16,dark).apply{setPadding(0,dp(12),0,dp(12))})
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
        AlertDialog.Builder(this).setTitle(p.name).setView(ScrollView(this).apply{addView(body)})
            .setPositiveButton(getString(R.string.placesactivity_show_on_map)){_,_->
                setResult(RESULT_OK,Intent().putExtra("place",p.id));finish()
            }.setNegativeButton(getString(R.string.placesactivity_close),null).setOnDismissListener{
                detail=null
                if(!isDestroyed&&intent.hasExtra("place")&&intent.getStringExtra("place")!=null&&!isChangingConfigurations)finish()
            }.show()
    }
    private inner class Holder {
        val image=ImageView(this@PlacesActivity).apply{scaleType=ImageView.ScaleType.CENTER_CROP}
        val type=title("",12,teal,true)
        val name=title("",17,dark,true)
        val summary=title("",14,grey)
        val root=LinearLayout(this@PlacesActivity).apply{
            orientation=LinearLayout.VERTICAL;background=bg(getColor(R.color.surface),16)
            clipToOutline=true
            addView(image,-1,dp(145))
            for(v in listOf(type,name,summary)){
                v.setPadding(dp(14),dp(if(v==type)11 else 5),dp(14),dp(if(v==summary)15 else 0))
                addView(v,-1,-2)
            }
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
            h.type.text=p.category;h.name.text=p.name;h.summary.text=p.summary
            h.image.contentDescription=p.name;h.image.tag=p.id
            val cached=images.get(p.id)
            if(cached!=null)h.image.setImageBitmap(cached)
            else{
                h.image.setImageResource(R.drawable.brand)
                if(p.photo.isNotBlank()&&p.id.matches(Regex("[a-z0-9-]+")))io.execute{
                    val bmp=images.get(p.id)?:runCatching {
                        assets.open("images/"+p.id+".jpg").use{BitmapFactory.decodeStream(it)}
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
        io.execute{catalog.close()};io.shutdown()
        super.onDestroy()
    }
}
