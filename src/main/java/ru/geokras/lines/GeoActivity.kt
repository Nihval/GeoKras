package ru.geokras.lines

import android.app.Activity
import android.view.*
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.content.Context
import android.content.res.Configuration
import android.widget.*
import java.util.Locale

abstract class GeoActivity:Activity(){
    internal fun px(i:Int)=(i*resources.displayMetrics.density+.5f).toInt()
    internal val inkColor get()=getColor(R.color.ink)
    internal val accentColor get()=getColor(R.color.accent)
    internal val sheetColor get()=getColor(R.color.surface)
    internal val pageColor get()=getColor(R.color.page)
    internal val softColor get()=getColor(R.color.muted)
    internal fun shape(fill:Int=sheetColor,r:Int=18,border:Boolean=true)=GradientDrawable().apply{
        setColor(fill);cornerRadius=px(r).toFloat()
        if(border)setStroke(maxOf(1,px(1)),getColor(R.color.border))
    }
    internal fun icon(id:Int,color:Int=accentColor)=getDrawable(id)!!.mutate().apply{setTint(color)}
    internal fun iconButton(id:Int,label:Int,fn:()->Unit)=ImageButton(this).apply{
        background=shape(sheetColor,26);setImageDrawable(icon(id));contentDescription=getString(label)
        setOnClickListener{fn()}
    }
    @Suppress("DEPRECATION")
    internal fun bars(w:Window=window){
        w.statusBarColor=pageColor
        w.navigationBarColor=sheetColor
        val light=resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK!=Configuration.UI_MODE_NIGHT_YES
        val flags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        w.decorView.systemUiVisibility=if(light)flags else 0
        if(android.os.Build.VERSION.SDK_INT>=29)w.isNavigationBarContrastEnforced=false
    }
    internal fun navigation(go:(Int)->Unit)=LinearLayout(this).apply{
        background=android.graphics.drawable.ColorDrawable(sheetColor)
        setPadding(0,px(5),0,px(5))
        elevation=px(5).toFloat()
        listOf(R.string.nav_map,R.string.nav_places,R.string.favorites,R.string.profile).forEachIndexed{i,label->
            addView(TextView(context).apply{
                text=getString(label);gravity=Gravity.CENTER;compoundDrawablePadding=px(4)
                setOnClickListener{if(!isSelected)go(i)}
            },LinearLayout.LayoutParams(0,px(52),1f))
        }
    }
    override fun attachBaseContext(base:Context){
        val prefs=base.getSharedPreferences("appearance",0)
        val conf=Configuration(base.resources.configuration)
        val locale=when(prefs.getInt("language",0)){
            1->Locale.forLanguageTag("ru")
            2->Locale.ENGLISH
            else->conf.locales[0].takeIf{it.language=="en"||it.language=="ru"}?:Locale.forLanguageTag("ru")
        }
        conf.setLocale(locale)
        val night=when(prefs.getInt("theme",0)){
            1->Configuration.UI_MODE_NIGHT_NO
            2->Configuration.UI_MODE_NIGHT_YES
            else->conf.uiMode and Configuration.UI_MODE_NIGHT_MASK
        }
        conf.uiMode=(conf.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        super.attachBaseContext(base.createConfigurationContext(conf))
    }
    internal fun historyTitle(title:String):String {
        val en=resources.configuration.locales[0].language=="en"
        val pairs=listOf(" км" to " km"," мин" to " min"," м" to " m","," to ".")
        return pairs.fold(title){s,(ru,eng)->if(en)s.replace(ru,eng) else s.replace(eng,ru)}
    }
    internal fun highlight(bar:LinearLayout,index:Int){
        val icons=listOf(R.drawable.g_pin,R.drawable.g_grid,R.drawable.g_heart,R.drawable.g_person)
        icons.forEachIndexed{i,id->
            val item=bar.getChildAt(i) as TextView
            item.isSelected=i==index
            val tint=if(item.isSelected)accentColor else softColor
            item.typeface=if(item.isSelected)Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            item.setTextColor(tint)
            item.textSize=12f
            item.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,2)
            item.setCompoundDrawablesWithIntrinsicBounds(null,icon(id,tint),null,null)
        }
    }
    internal fun appearance(language:Int,theme:Int){
        val prefs=getSharedPreferences("appearance",0)
        if(language==prefs.getInt("language",0)&&theme==prefs.getInt("theme",0))return
        prefs.edit().putInt("language",language).putInt("theme",theme).apply()
        recreate()
    }
}
