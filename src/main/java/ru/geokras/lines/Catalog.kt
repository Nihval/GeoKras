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

internal class Catalog(private val ctx:Context):SQLiteOpenHelper(ctx,"catalog.db",null,2) {
    override fun onConfigure(db:SQLiteDatabase) { db.setForeignKeyConstraintsEnabled(true) }
    override fun onCreate(db:SQLiteDatabase)=onUpgrade(db,0,2)
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
        for(i in oldVersion+1..newVersion) {
            val file="db/"+i.toString().padStart(3,'0')+".sql"
            val sql=ctx.assets.open(file).bufferedReader().use { it.readText() }
            sql.split(';').filter { it.isNotBlank() }.forEach { db.execSQL(it.trim()) }
        }
    }

    private fun download():JSONObject {
        val c=URL("https://nihval.github.io/GeoKras/api/v1/places.json?catalog=17b&client="+BuildConfig.VERSION_NAME).openConnection() as HttpURLConnection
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
                row.put("lat",p.getDouble("lat"))
                row.put("lon",p.getDouble("lon"))
                db.insertOrThrow("places",null,row)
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
        if(current().first<=1){
            val seed=ctx.assets.open("api/v1/places.json").bufferedReader().use { JSONObject(it.readText()) }
            replace(seed,0L)
        }
    }

    fun places():List<Place> {
        val sql="""SELECT p.id,p.name,c.name,p.summary,p.address,p.description,p.source,
            f.url,f.credit,f.license,f.source FROM places p JOIN categories c ON c.id=p.category_id
            LEFT JOIN photos f ON f.id=(SELECT id FROM photos WHERE place_id=p.id ORDER BY id LIMIT 1)
            ORDER BY p.name"""
        return readableDatabase.rawQuery(sql,null).use { rows ->
            val list=mutableListOf<Place>()
            while(rows.moveToNext()){
                fun field(i:Int)=rows.getString(i).orEmpty()
                list.add(Place(field(0),field(1),field(2),field(3),field(4),field(5),
                    field(6),field(7),field(8),field(9),field(10)))
            }
            list
        }
    }
    private val worker=Executors.newSingleThreadExecutor()
    @Volatile var status="Проверяем локальную копию…"
        private set
    fun sync(force:Boolean,done:()->Unit){
        worker.execute{
            status=runCatching {
                seedIfNeeded()
                val last=current().second
                var message=""
                if(force||last==0L||System.currentTimeMillis()-last !in 0L until 21600000L){
                    try{ replace(download()) }
                    catch(_:EmptyCatalog){message="Сервер вернул пустой каталог."}
                    catch(_:SocketTimeoutException){message="Сервер не ответил вовремя."}
                    catch(_:java.io.IOException){message="Нет связи с каталогом."}
                    catch(_:Exception){message="Не удалось проверить данные каталога."}
                }
                val (count,updated)=current()
                val summary=if(count==0)"Нет сохранённых мест. Проверьте сеть и повторите загрузку."
                    else if(updated==0L)"Встроенный каталог · мест: $count"
                    else "Мест на устройстве: $count\nПоследнее обновление: "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(updated))
                val preview=readableDatabase.rawQuery("SELECT name FROM places ORDER BY name LIMIT 3",null).use { rows ->
                    val names=mutableListOf<String>()
                    while(rows.moveToNext())names.add(rows.getString(0))
                    names.joinToString(" · ")
                }
                listOf(message,summary,preview).filter{it.isNotBlank()}.joinToString("\n")
            }.getOrDefault("Локальная база недоступна. Повторите загрузку.")
            done()
        }
    }
    fun shutdown(){worker.execute{close()};worker.shutdown()}
}
