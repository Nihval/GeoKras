package ru.geokras.lines

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.widget.*
import java.util.Locale

abstract class GeoActivity:Activity(){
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
    protected fun historyTitle(title:String):String {
        val en=resources.configuration.locales[0].language=="en"
        val pairs=listOf(" км" to " km"," мин" to " min"," м" to " m","," to ".")
        return pairs.fold(title){s,(ru,eng)->if(en)s.replace(ru,eng) else s.replace(eng,ru)}
    }
    protected fun choice(box:LinearLayout,label:String,items:List<String>,key:String):Spinner{
        box.addView(TextView(this).apply{text=label;textSize=15f;setTextColor(getColor(R.color.accent))})
        return Spinner(this).also{
            it.contentDescription=label
            it.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,items)
            it.setSelection(getSharedPreferences("appearance",0).getInt(key,0))
            box.addView(it,-1,-2)
        }
    }
    protected fun appearance(language:Int,theme:Int){
        val prefs=getSharedPreferences("appearance",0)
        if(language==prefs.getInt("language",0)&&theme==prefs.getInt("theme",0))return
        prefs.edit().putInt("language",language).putInt("theme",theme).apply()
        recreate()
    }
}
