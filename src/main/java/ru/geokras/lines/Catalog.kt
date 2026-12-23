package ru.geokras.lines

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import org.json.JSONObject

internal class Catalog(private val ctx:Context):SQLiteOpenHelper(ctx,"catalog.db",null,3) {
    override fun onConfigure(db:SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
    override fun onCreate(db:SQLiteDatabase)=onUpgrade(db,0,3)
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
        for(i in oldVersion+1..newVersion) {
            val file="db/"+i.toString().padStart(3,'0')+".sql"
            val sql=ctx.assets.open(file).bufferedReader().use { it.readText() }
            sql.split(';').filter { it.isNotBlank() }.forEach { db.execSQL(it.trim()) }
        }
    }

    private fun download():JSONObject {
        val c=URL("https://nihval.github.io/GeoKras/api/v1/places.json?catalog=18a&client="+BuildConfig.VERSION_NAME).openConnection() as HttpURLConnection
        try {
            c.connectTimeout=8000
            c.readTimeout=12000
            c.useCaches=false
            c.setRequestProperty("Accept","application/json")
            c.setRequestProperty("User-Agent","GeoKras/"+BuildConfig.VERSION_NAME)
            if(c.responseCode!=200)throw java.io.IOException()
            val body=c.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                val buf=CharArray(8192)
                val out=StringBuilder()
                while(true){
                    val n=r.read(buf)
                    if(n<0)break
                    require(out.length+n<=2_000_000)
                    out.append(buf,0,n)
                }
                out.toString()
            }
            if(body.isBlank())throw EmptyCatalog()
            return JSONObject(body)
        }finally{ c.disconnect() }
    }

    private class EmptyCatalog:Exception()
    private fun JSONObject.fields(vararg keys:String)=ContentValues().also { values ->
        for(k in keys){
            val v=get(k)
            require(v is String && v.isNotBlank())
            values.put(k,v)
        }
    }

    internal fun replace(data:JSONObject,stamp:Long=System.currentTimeMillis()) {
        require(data.getInt("schema")==1)
        val cats=data.getJSONArray("categories")
        val places=data.getJSONArray("places")
        if(cats.length()==0||places.length()==0)throw EmptyCatalog()
        val db=writableDatabase
        db.beginTransaction()
        try {
            db.delete("places",null,null)
            db.delete("categories",null,null)
            for(i in 0 until cats.length()){
                db.insertOrThrow("categories",null,cats.getJSONObject(i).fields("id","name"))
            }
            for(i in 0 until places.length()){
                val p=places.getJSONObject(i)
                val row=p.fields("id","category_id","name","summary","description","address","source","updated_at")
                require(p.getDouble("lat") in -85.0..85.0 && p.getDouble("lon") in -180.0..180.0)
                require(p.getString("id").matches(Regex("[a-z0-9-]+")))
                row.put("lat",p.getDouble("lat"))
                row.put("lon",p.getDouble("lon"))
                db.insertOrThrow("places",null,row)
                val en=ContentValues()
                en.put("place_id",p.getString("id"))
                for(key in listOf("name_en","address_en","summary_en","description_en","category_en"))
                    if(!p.isNull(key))en.put(key,p.getString(key))
                db.insertOrThrow("english",null,en)
                val photos=p.getJSONArray("photos")
                for(j in 0 until photos.length()){
                    val photo=photos.getJSONObject(j)
                    require(photo.getString("place_id")==p.getString("id"))
                    db.insertOrThrow("photos",null,photo.fields("id","place_id","url","credit","source","license"))
                }
            }
            db.execSQL("INSERT OR REPLACE INTO sync_state VALUES(1,?)",arrayOf(stamp))
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }

    private fun current():Pair<Int,Long> = readableDatabase.rawQuery(
        "SELECT count(*), coalesce((SELECT synced_at FROM sync_state WHERE id=1),0) FROM places",null
    ).use { it.moveToFirst();it.getInt(0) to it.getLong(1) }

    @Synchronized fun seedIfNeeded(){
        if(current().first<=1 || readableDatabase.rawQuery("SELECT count(*) FROM english",null).use{it.moveToFirst();it.getInt(0)==0}){
            val seed=ctx.assets.open("api/v1/places.json").bufferedReader().use { JSONObject(it.readText()) }
            replace(seed,0L)
        }
    }

    fun places():List<Place> {
        val sql="""SELECT p.id,p.name,c.name,p.summary,p.address,p.description,p.source,
            f.url,f.credit,f.license,f.source,p.lat,p.lon,e.name_en,e.category_en,e.summary_en,e.address_en,e.description_en
            FROM places p LEFT JOIN english e ON e.place_id=p.id JOIN categories c ON c.id=p.category_id
            LEFT JOIN photos f ON f.id=(SELECT id FROM photos WHERE place_id=p.id ORDER BY id LIMIT 1)
            ORDER BY p.name"""
        return readableDatabase.rawQuery(sql,null).use { rows ->
            val list=mutableListOf<Place>()
            val english=ctx.resources.configuration.locales[0].language=="en"
            while(rows.moveToNext()){
                fun field(i:Int)=rows.getString(i).orEmpty()
                fun local(i:Int)=if(english)field(i+12).ifBlank{field(i)} else field(i)
                list.add(Place(field(0),local(1),local(2),local(3),local(4),local(5),
                    field(6),field(7),field(8),field(9),field(10),rows.getDouble(11),rows.getDouble(12),if(english)field(1) else field(13),field(2)))
            }
            list.sortedBy{it.name}
        }
    }
    private val worker=Executors.newSingleThreadExecutor()
    @Volatile var status=ctx.getString(R.string.catalog_checking_local_data)
        private set
    fun sync(force:Boolean,done:()->Unit){
        worker.execute{
            status=runCatching {
                seedIfNeeded()
                val last=current().second
                var message=""
                if(force||last==0L||System.currentTimeMillis()-last !in 0L until 21600000L){
                    try{ replace(download()) }
                    catch(_:EmptyCatalog){message=ctx.getString(R.string.catalog_the_server_returned_an_empty_catalogue)}
                    catch(_:SocketTimeoutException){message=ctx.getString(R.string.catalog_the_server_timed_out)}
                    catch(_:java.io.IOException){message=ctx.getString(R.string.catalog_cannot_connect_to_the_catalogue)}
                    catch(_:Exception){message=ctx.getString(R.string.catalog_could_not_validate_catalogue_data)}
                }
                val (count,updated)=current()
                val summary=if(count==0)ctx.getString(R.string.catalog_no_places_saved_check_your_connection_an)
                    else if(updated==0L)ctx.getString(R.string.catalog_built_in_catalogue_places_d,count)
                    else ctx.getString(R.string.catalog_places_on_device_d_nlast_updated,count)+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,ctx.resources.configuration.locales[0]).format(Date(updated))
                val preview=places().take(3).joinToString(" · "){it.name}
                listOf(message,summary,preview).filter{it.isNotBlank()}.joinToString("\n")
            }.getOrDefault(ctx.getString(R.string.catalog_local_storage_unavailable_try_again))
            done()
        }
    }
    fun shutdown(){worker.execute{close()};worker.shutdown()}
}
