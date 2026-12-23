package ru.geokras.lines

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import java.util.*

internal val Context.profile get()=getSharedPreferences("profile",Context.MODE_PRIVATE)
internal val Context.favorites get()=profile.getStringSet("favorites",emptySet()).orEmpty().toSet()
internal fun Context.toggleFavorite(id:String){
    val saved=favorites
    profile.edit().putStringSet("favorites",if(id in saved)saved-id else saved+id).apply()
}

internal class Visits(private val c:Context){
    private val store=c.getSharedPreferences("visits",Context.MODE_PRIVATE)
    private val alarms=c.getSystemService(AlarmManager::class.java)
    private val manager=c.getSystemService(NotificationManager::class.java)
    private val channel="visits"
    private val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    var enabled:Boolean
        get()=c.profile.getBoolean("notify",true)
        set(value){
            c.profile.edit().putBoolean("notify",value).apply()
            if(!value){
                store.all.keys.forEach{cancel(it)}
                manager.cancelAll()
            }
        }
    fun entries()=store.all.keys.sortedBy{time(it)}
    fun time(id:String)=store.getLong(id,0)
    private fun alarm(id:String)=PendingIntent.getBroadcast(c,0,
        Intent(c,VisitReceiver::class.java).setData(Uri.fromParts("geokras",id,null)),flags)
    fun cancel(id:String){
        alarms.cancel(alarm(id))
        manager.cancel(id,1)
        store.edit().remove(id).apply()
    }
    fun schedule(id:String,at:Long){
        require(enabled && at>System.currentTimeMillis())
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,alarm(id))
        store.edit().putLong(id,at).apply()
    }
    fun available():Boolean{
        manager.createNotificationChannel(NotificationChannel(channel,c.getString(R.string.reminders),NotificationManager.IMPORTANCE_DEFAULT))
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(channel).importance!=NotificationManager.IMPORTANCE_NONE
    }
    fun receive(id:String){
        val due=time(id)
        if(!enabled || due==0L || due>System.currentTimeMillis())return
        store.edit().remove(id).apply()
        if(!available())return
        val name=Catalog(c).use{db->db.seedIfNeeded();db.places().firstOrNull{it.id==id}?.name}?:return
        val open=Intent(c,Main::class.java).setData(Uri.fromParts("geokras",id,null))
            .putExtra("visit",id).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val note=Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_visit)
            .setContentTitle(name).setContentText(c.getString(R.string.reminder_body))
            .setContentIntent(PendingIntent.getActivity(c,0,open,flags)).setAutoCancel(true).build()
        if(enabled)manager.notify(id,1,note)
    }
}

class VisitReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        val token=goAsync()
        Thread{
            try{
                val conf=Configuration(context.resources.configuration)
                when(context.getSharedPreferences("appearance",0).getInt("language",0)){
                    1->conf.setLocale(Locale.forLanguageTag("ru"))
                    2->conf.setLocale(Locale.ENGLISH)
                }
                val visits=Visits(context.createConfigurationContext(conf))
                if(!visits.enabled)return@Thread
                val id=intent.data?.schemeSpecificPart
                if(id!=null)visits.receive(id)
                else visits.entries().forEach{
                    val at=visits.time(it)
                    if(at>System.currentTimeMillis())visits.schedule(it,at) else visits.receive(it)
                }
            }catch(e:Exception){android.util.Log.w("GeoKras","Visit delivery failed",e)}
            finally{token.finish()}
        }.start()
    }
}

internal fun Activity.notificationHelp(){
    AlertDialog.Builder(this).setMessage(R.string.notify_denied)
        .setPositiveButton(R.string.locationcontrol_settings){_,_->
            runCatching{startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))}
        }.setNegativeButton(R.string.main_cancel,null).show()
}
