package ru.geokras.lines

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.location.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.widget.*

class LocationControl(private val host:Activity,private val map:MapPane,private val label:TextView):LocationListener {
    var onSignalLost:(()->Unit)?=null
    var onFix:((Position)->Unit)?=null
    private val service=host.getSystemService(LocationManager::class.java)
    private val handler=Handler(Looper.getMainLooper())
    private val state=PositionState()
    private var active=false
    private var subscribed=false
    private var wanted=false
    private var resumeCenter=false
    private var request=false
    private var started=0L
    private var listeningSince=0L
    private fun now()=SystemClock.elapsedRealtime()
    private fun has(name:String)=host.checkSelfPermission(name)==PackageManager.PERMISSION_GRANTED
    private fun granted()=has(ACCESS_COARSE_LOCATION)||has(ACCESS_FINE_LOCATION)
    private fun providers()=listOf(LocationManager.NETWORK_PROVIDER,LocationManager.GPS_PROVIDER).filter {
        runCatching { service.isProviderEnabled(it) }.getOrDefault(false)
    }
    private fun prompt(message:String,action:Intent){
        AlertDialog.Builder(host).setTitle(host.getString(R.string.locationcontrol_my_location)).setMessage(message)
            .setPositiveButton(host.getString(R.string.locationcontrol_settings)){_,_->
                resumeCenter=true
                runCatching { host.startActivity(action) }.onFailure { resumeCenter=false;toast(host.getString(R.string.locationcontrol_open_android_settings)) }
            }.setNegativeButton(host.getString(R.string.locationcontrol_choose_manually),null).show()
    }
    private fun toast(msg:String)=Toast.makeText(host,msg,Toast.LENGTH_LONG).show()
    private fun denied(){
        wanted=false
        stop()
        prompt(host.getString(R.string.locationcontrol_location_access_is_off_allow_precise_or),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+host.packageName)))
    }
    fun locate(){
        if(!active||request)return
        wanted=true
        if(!granted()){
            request=true
            host.requestPermissions(arrayOf(ACCESS_FINE_LOCATION,ACCESS_COARSE_LOCATION),150)
        }else begin(true)
    }
    fun permissionResult(){
        request=false
        if(!granted()){denied();return}
        wanted=true
        if(active)begin(true) else resumeCenter=true
    }
    fun visible(show:Boolean){
        if(!show){active=false;stop();return}
        if(active)return
        active=true
        if(request)return
        val center=resumeCenter
        resumeCenter=false
        if(center&&granted())wanted=true
        if(wanted&&granted())begin(center)
    }
    fun manual(){state.cancelCenter()}
    private fun stop(){
        handler.removeCallbacksAndMessages(null)
        if(subscribed)runCatching { service.removeUpdates(this) }
        subscribed=false
        state.clear()
        map.position(null,false)
        onSignalLost?.invoke()
        label.visibility=TextView.GONE
    }
    @SuppressLint("MissingPermission")
    private fun begin(center:Boolean){
        if(!active||!granted())return
        val enabled=providers()
        if(enabled.isEmpty()){
            stop()
            if(center)prompt(host.getString(R.string.locationcontrol_enable_android_location_or_choose_points),Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        if(center){state.requestCenter();started=now()}
        if(!subscribed){
            listeningSince=now()
            for(provider in enabled) {
                try{
                    service.requestLocationUpdates(provider,3000L,0f,this,Looper.getMainLooper())
                    subscribed=true
                    service.getLastKnownLocation(provider)?.let { sample(it) }
                }catch(_:SecurityException){}catch(_:IllegalArgumentException){}
            }
        }
        if(!subscribed){
            stop()
            if(center)prompt(host.getString(R.string.locationcontrol_location_unavailable_check_permissions_a),Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+host.packageName)))
            return
        }
        render()
    }
    private fun sample(l:Location){
        if(l.hasAccuracy())state.accept(Position(l.latitude,l.longitude,l.accuracy,l.elapsedRealtimeNanos/1_000_000L),now())
    }
    private val tick=Runnable {render()}
    private fun render(){
        handler.removeCallbacks(tick)
        if(!active||!subscribed||!granted()){stop();return}
        val time=now()
        state.expire(time)
        val p=state.current
        if(state.pending&&time-started>=25_000)state.cancelCenter()
        map.position(p,state.takeCenter())
        if(p!=null&&p.accuracy<=100f)onFix?.invoke(p) else onSignalLost?.invoke()
        label.visibility=TextView.VISIBLE
        label.text=when{
            p!=null -> (if(has(ACCESS_FINE_LOCATION))host.getString(R.string.locationcontrol_location) else host.getString(R.string.locationcontrol_approximate))+" ±"+kotlin.math.ceil(p.accuracy.toDouble()).toInt()+host.getString(R.string.locationcontrol_m)
            state.pending||time-listeningSince<25_000 -> host.getString(R.string.locationcontrol_looking_for_a_signal)
            else -> host.getString(R.string.locationcontrol_no_recent_location)
        }
        handler.postDelayed(tick,1000L)
    }
    override fun onLocationChanged(location:Location){
        if(active&&subscribed&&granted()){sample(location);render()}
    }
    override fun onProviderDisabled(provider:String){
        if(!active||!subscribed)return
        stop()
        if(providers().isEmpty())prompt(host.getString(R.string.locationcontrol_location_is_off_turn_it_on_to_find_your),Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        else begin(false)
    }
    override fun onProviderEnabled(provider:String){if(active&&wanted){stop();begin(false)}}
    @Deprecated("Legacy Android callback")
    override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?){}
}
