package ru.geokras.lines

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.*
import java.net.URL
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

class Main : Activity() {
    private val pool = Executors.newFixedThreadPool(2)
    private val router by lazy { Router(assets.open("graph.bin").use { it.readBytes() }) }
    private lateinit var web: WebView
    private val repo = "Nihval/GeoKras-Lines"

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        window.statusBarColor=0xff102f37.toInt()
        web=WebView(this)
        setContentView(web)
        web.settings.apply {
            javaScriptEnabled=true
            domStorageEnabled=true
            allowFileAccess=false
            userAgentString+=" GeoKras/"+BuildConfig.VERSION_NAME
        }
        web.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,req:WebResourceRequest):Boolean {
                val u=req.url
                if(u.scheme=="https" && u.host in setOf("github.com","www.openstreetmap.org"))
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW,u)) }
                return true
            }
            override fun shouldInterceptRequest(view:WebView,req:WebResourceRequest):WebResourceResponse? {
                if(req.url.host!="appassets.androidplatform.net") return null
                val name=req.url.lastPathSegment ?: return null
                val mime=when(name) {
                    "index.html" -> "text/html"
                    "app.js","l.js" -> "application/javascript"
                    "l.css" -> "text/css"
                    else -> return WebResourceResponse("text/plain","UTF-8",null)
                }
                return WebResourceResponse(mime,"UTF-8",assets.open(name))
            }
        }
        web.addJavascriptInterface(Bridge(),"Geo")
        web.loadUrl("https://appassets.androidplatform.net/index.html")
    }

    private fun send(fn:String,obj:JSONObject) {
        runOnUiThread { if(!isDestroyed) web.evaluateJavascript(fn+"("+obj+")",null) }
    }

    inner class Bridge {
        @JavascriptInterface fun route(id:Int,points:String,mode:Int,stairs:Boolean,surface:Int) {
            pool.execute {
                val result=runCatching { router.route(JSONArray(points),mode,stairs,surface) }
                    .getOrElse { JSONObject().put("error",it.message ?: "Ошибка маршрута") }
                send("routeDone",result.put("id",id))
            }
        }

        @JavascriptInterface fun check() {
            pool.execute {
                val result=runCatching { latest() }.getOrElse {
                    JSONObject().put("message","Не удалось проверить GitHub. Повторите позже.")
                }
                send("updateDone",result)
            }
        }
    }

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
            return JSONObject().put("message","Установлена актуальная версия "+BuildConfig.VERSION_NAME)
        val files=release.getJSONArray("assets")
        val prefix="https://github.com/"+repo+"/releases/download/"+tag+"/"
        for(i in 0 until files.length()) {
            val url=files.getJSONObject(i).getString("browser_download_url")
            if(url.startsWith(prefix) && url.endsWith(".apk"))
                return JSONObject().put("url",url).put("message","Скачать GeoKras "+tag)
        }
        return JSONObject().put("message","Версия "+tag+" пока без APK")
    }

    override fun onDestroy() {
        pool.shutdownNow()
        web.destroy()
        super.onDestroy()
    }
}
