package ru.geokras.lines

import android.app.Instrumentation
import android.os.Bundle
import android.content.res.Configuration
import org.json.*
import java.net.*
import java.util.Locale
import java.util.concurrent.*

/** Process-local network failures, never installed in the production package. */
class Regression: Instrumentation(){
    override fun onCreate(arguments:Bundle?){super.onCreate(arguments);start()}
    override fun onStart(){
        val result=runCatching{verify()}
        finish(if(result.isSuccess)0 else 1,Bundle().apply{
            putString("stream",result.exceptionOrNull()?.stackTraceToString()?:"PASS: route weights x3, guidance, guest isolation, timeout, offline cache, invalid data, missing EN, disconnected path, stairs, 500 places")
        })
    }
    private fun verify(){
        val c=targetContext.createConfigurationContext(Configuration(targetContext.resources.configuration).apply{setLocale(Locale.ENGLISH)})
        val seed=c.assets.open("api/v1/places.json").bufferedReader().use{it.readText()}
        val db=Catalog(c)
        db.replace(JSONObject(seed))
        val before=db.places()
        check(before.size==20)
        val invalid=JSONObject(seed)
        invalid.getJSONArray("places").getJSONObject(1).put("lat",999)
        check(runCatching{db.replace(invalid)}.isFailure)
        check(before==db.places())
        val partial=JSONObject(seed)
        val first=partial.getJSONArray("places").getJSONObject(0)
        first.remove("name_en")
        db.replace(partial)
        check(db.places().first{it.id==first.getString("id")}.name==first.getString("name"))
        val reduced=JSONObject(seed)
        reduced.getJSONArray("places").remove(0)
        db.replace(reduced)
        check(db.places().none{it.id==first.getString("id")})
        db.replace(JSONObject(seed))
        val router=Router(c,c.assets.open("graph.bin").use{it.readBytes()})
        fun points(a:String,b:String)=JSONArray().apply{
            for(id in listOf(a,b)){
                val p=before.single{it.id==id}
                put(JSONArray().put(p.lat).put(p.lon))
            }
        }
        check(runCatching{router.route(points("arch","paraskeva"),2,false,0)}.isFailure)
        for(mode in 0..2){
            val route=router.route(points("arch","paraskeva"),mode,false,0,true)
            check(route.getDouble("steps")==0.0 && route.getDouble("gap") in 17.0..19.0)
        }
        check(runCatching{router.route(points("arch","arch"),1,true,1)}.isFailure)
        // Direct asphalt edge versus a slightly longer two-edge gravel path.
        val graph=intArrayOf(3,560000000,929000000,560000000,929020000,560003000,929010000,
            0,1,1, 0,2,3, 2,1,3, 1,0,1, 2,0,3, 1,2,3)
        val raw=java.nio.ByteBuffer.allocate(graph.size*4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        graph.forEach{raw.putInt(it)}
        val testRouter=Router(c,raw.array())
        val endpoints=JSONArray("[[56,92.9],[56,92.902]]")
        for(i in 0..2){
            val standard=testRouter.route(endpoints,i,true,0)
            check(standard.getJSONArray("path").length()==2)
            val custom=Router.defaults(i).apply{this[1]=5.0}
            val changed=testRouter.route(endpoints,i,true,0,weights=custom)
            check(changed.getJSONArray("path").length()==3)
            check(changed.getDouble("d")==changed.getDouble("time"))
            check(testRouter.route(endpoints,i,true,0).getDouble("d")==standard.getDouble("d"))
        }
        val walk=Walk(listOf(Pt(56.0,92.9),Pt(56.0,92.902),Pt(56.001,92.902)),doubleArrayOf(0.0,124.4,235.6))
        fun move(y:Double,x:Double,t:Long)=walk.update(Position(y,x,5f,t))
        val start=move(56.0,92.9,1000)
        check(start.turn == -1 && start.until in 123.0..125.0)
        check(move(56.001,92.9,2000).deviation>80)
        check(move(56.0,92.901,55000).remaining<start.remaining)
        check(!walk.arrived)
        move(56.001,92.902,185000)
        check(walk.arrived)
        val previous=c.profile.getString("active.account",null)
        c.profile.edit().remove("active.account").apply()
        try{
            c.toggleFavorite("arch")
            check(c.favorites.isEmpty())
        }finally{c.profile.edit().putString("active.account",previous).apply()}
        val many=List(500){before[it%20].copy(id="id-"+it)}
        check(many.matching("Paraskeva",null).size==25)
        val calls=CountDownLatch(1)
        URL.setURLStreamHandlerFactory{protocol->
            if(protocol!="https")null else object:URLStreamHandler(){
                override fun openConnection(url:URL):URLConnection=object:HttpURLConnection(url){
                    override fun disconnect(){}
                    override fun usingProxy()=false
                    override fun connect(){throw SocketTimeoutException()}
                    override fun getResponseCode():Int{throw SocketTimeoutException()}
                    override fun getInputStream():java.io.InputStream{
                        if(url.host=="tile.openstreetmap.org")calls.countDown()
                        throw SocketTimeoutException()
                    }
                }
            }
        }
        val done=CountDownLatch(1)
        db.sync(true){done.countDown()}
        check(done.await(10,TimeUnit.SECONDS))
        check(db.status.contains(c.getString(R.string.catalog_the_server_timed_out)))
        check(before==db.places())
        db.shutdown()
        lateinit var map:MapPane
        runOnMainSync{
            map=MapPane(c){}
            map.attractions=many
            map.layout(0,0,500,700)
            val img=android.graphics.Bitmap.createBitmap(500,700,android.graphics.Bitmap.Config.ARGB_8888)
            map.draw(android.graphics.Canvas(img))
        }
        check(calls.await(5,TimeUnit.SECONDS))
        runOnMainSync{map.stop()}
    }
}
