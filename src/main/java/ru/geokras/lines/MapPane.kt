package ru.geokras.lines

import android.content.Context
import android.graphics.*
import android.view.*
import android.util.LruCache
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.*

data class Pt(val lat:Double,val lon:Double)
val nodes=listOf(Pt(0.0,0.0),Pt(100.0,0.0),Pt(100.0,120.0),Pt(-100.0,0.0),Pt(-100.0,120.0),Pt(20.0,120.0))
val links=listOf(0 to 1,1 to 2,2 to 5,0 to 3,3 to 4,4 to 5)
class MapPane(ctx:Context,val changed:()->Unit):View(ctx) {
    val points=mutableListOf<Pt>()
    private val trace=Path()
    private var traceCenter:Pt?=null
    private var traceScale=0.0
    private var traceW=0
    private var traceH=0
    var line=listOf<Pt>()
        set(value){field=value;traceCenter=null}
    var guiding=false
    var follow=false
    var passed=0
        set(value){field=value;invalidate()}
    var manualMove:()->Unit={}
    var attractions=listOf<Place>()
        set(value){field=value;invalidate()}
    var onStartTap:((Pt)->Unit)?=null
    var onPlace:(Place)->Unit={}
    var selected:String?=null
    fun focusPlace(p:Place){
        manualMove()
        selected=p.id;focused=p
        center=Pt(p.lat,p.lon)
        zoom=17.0
        invalidate()
    }
    private val night=resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK==android.content.res.Configuration.UI_MODE_NIGHT_YES
    private val tileInk=Paint(Paint.FILTER_BITMAP_FLAG).apply{
        if(night)colorFilter=ColorMatrixColorFilter(floatArrayOf(
            -.50f,-.10f,0f,0f,175f,
            -.08f,-.51f,-.06f,0f,203f,
            -.04f,-.14f,-.51f,0f,225f,
            0f,0f,0f,1f,0f))
    }
    private var focused:Place?=null
    private fun marker()=focused?.takeIf{it.id==selected && points.isEmpty()}
    private fun nearby(a:Float,b:Float):List<Place>{
        val p=marker()?:return emptyList()
        val q=screen(Pt(p.lat,p.lon))
        return if(hypot(q.x-a,q.y-b)<18*dp)listOf(p) else emptyList()
    }
    private fun landmarks(c:Canvas){
        val p=marker()?:return
        val q=screen(Pt(p.lat,p.lon))
        ink.style=Paint.Style.FILL
        ink.color=context.getColor(R.color.surface)
        c.drawCircle(q.x,q.y,10*dp,ink)
        ink.color=context.getColor(R.color.accent)
        c.drawCircle(q.x,q.y,8*dp,ink)
        ink.color=context.getColor(R.color.on_accent)
        c.drawCircle(q.x,q.y,3*dp,ink)
    }
    private var fix:Position?=null
    fun position(p:Position?,recenter:Boolean){
        if(fix==p&&!recenter)return
        fix=p
        if((recenter||guiding&&follow)&&p!=null){
            center=Pt(p.lat,p.lon)
            val metres=40075016.7*cos(Math.toRadians(p.lat)).coerceAtLeast(.01)
            val span=max(350.0,p.accuracy*3.0)
            zoom=log2(metres*(min(width,height)/dp).coerceAtLeast(160f)/(256*span)).coerceIn(3.0,17.0)
        }
        invalidate()
    }
    private fun drawFix(c:Canvas,p:Position){
        val q=screen(Pt(p.lat,p.lon))
        val r=(p.accuracy*world/(40075016.7*cos(Math.toRadians(p.lat)).coerceAtLeast(.01))).toFloat()
        ink.style=Paint.Style.FILL
        ink.color=0x262476ed
        c.drawCircle(q.x,q.y,r,ink)
        ink.style=Paint.Style.STROKE
        ink.strokeWidth=1.5f*dp
        ink.color=0x802476ed.toInt()
        c.drawCircle(q.x,q.y,r,ink)
        ink.style=Paint.Style.FILL
        ink.color=Color.WHITE
        c.drawCircle(q.x,q.y,10*dp,ink)
        ink.color=0xff1565dc.toInt()
        c.drawCircle(q.x,q.y,7*dp,ink)
    }
    var scheme=false
    val dp=resources.displayMetrics.density
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tiles=object:LruCache<String,Bitmap>(64){}
    private val pending=mutableSetOf<String>()
    private val failed=mutableMapOf<String,Long>()
    private val io=Executors.newFixedThreadPool(2)
    private var center=Pt(56.01,92.86)
    private var zoom=15.0
    private val world get()=256.0*dp*2.0.pow(zoom)
    private fun x(p:Pt)=(p.lon+180)/360
    private fun y(p:Pt)=(1-asinh(tan(Math.toRadians(p.lat.coerceIn(-85.0,85.0))))/PI)/2
    private fun geo(a:Double,b:Double)=Pt(Math.toDegrees(atan(sinh(PI*(1-2*b.coerceIn(.002,.998))))),a.coerceIn(0.0,1.0)*360-180)
    private fun at(a:Float,b:Float)=geo(x(center)+(a-width/2f)/world,y(center)+(b-height/2f)/world)
    private fun screen(p:Pt):PointF {
        val scale=min((width-78*dp)/120,(height-60*dp)/200).coerceAtLeast(.1f)
        return if(scheme) PointF(width/2f+((p.lon-60)*scale).toFloat(),height/2f-(p.lat*scale).toFloat())
        else PointF(width/2f+((x(p)-x(center))*world).toFloat(),height/2f+((y(p)-y(center))*world).toFloat())
    }
    fun fit(){
        if(points.isEmpty()||scheme)return
        val bounds=if(line.isEmpty())points else line+points
        val a=bounds.minOf{ x(it) };val b=bounds.maxOf{ x(it) }
        val c=bounds.minOf{ y(it) };val d=bounds.maxOf{ y(it) }
        center=geo((a+b)/2,(c+d)/2)
        zoom=log2(min((width/dp-90)/(b-a+1e-10),(height/dp-min(165f,height/dp*.54f))/(d-c+1e-10)).coerceAtLeast(1.0)/256).coerceIn(3.0,17.0)
        center=geo(x(center),y(center)-min(20*dp,height*.09f)/world)
        invalidate()
    }
    private fun load(key:String){
        if(io.isShutdown||pending.size>=8||key in pending||(failed[key]?:0L)>System.currentTimeMillis())return
        pending.add(key)
        io.execute {
            val img=runCatching {
                val c=URL("https://tile.openstreetmap.org/$key.png").openConnection()
                c.setRequestProperty("User-Agent","GeoKras/1.9.1 (+https://github.com/Nihval/GeoKras)")
                c.connectTimeout=6000;c.readTimeout=9000
                c.getInputStream().use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            post {
                pending.remove(key)
                if(img!=null){tiles.put(key,img);failed.remove(key)}
                else {if(failed.size>120)failed.clear();failed[key]=System.currentTimeMillis()+15000;postInvalidateDelayed(15100)}
                invalidate()
            }
        }
    }
    private fun backgroundMap(c:Canvas){
        val z=zoom.roundToInt()
        val n=1 shl z
        val size=world/n
        val left=x(center)*world-width/2
        val top=y(center)*world-height/2
        var offline=false
        for(i in max(0,floor(left/size).toInt())..min(n-1,((left+width)/size).toInt()))
            for(j in max(0,floor(top/size).toInt())..min(n-1,((top+height)/size).toInt())){
                val key="$z/$i/$j"
                val img=tiles.get(key)
                if(img==null){if(key in failed)offline=true;load(key);continue}
                val a=(i*size-left).toFloat();val b=(j*size-top).toFloat()
                c.drawBitmap(img,null,RectF(a,b,a+size.toFloat()+.6f,b+size.toFloat()+.6f),tileInk)
            }
        if(offline)label(c,context.getString(R.string.mappane_map_unavailable_retrying),width/2f,94*dp)
    }
    private fun label(c:Canvas,s:String,x:Float,y:Float){
        ink.textAlign=Paint.Align.CENTER;ink.textSize=12*dp;ink.style=Paint.Style.FILL
        ink.color=context.getColor(R.color.surface)
        val w=ink.measureText(s)/2+5*dp
        c.drawRect(x-w,y-14*dp,x+w,y+4*dp,ink)
        ink.color=context.getColor(R.color.ink);c.drawText(s,x,y,ink)
    }
    override fun onDraw(c:Canvas){
        c.drawColor(context.getColor(R.color.page))
        if(!scheme)backgroundMap(c)
        ink.strokeCap=Paint.Cap.ROUND;ink.strokeJoin=Paint.Join.ROUND
        if(scheme)for((a,b) in links+(1 to 4)){
            val p=screen(nodes[a]);val q=screen(nodes[b])
            ink.color=when { a==1&&b==4->0xffce6355.toInt();a==1->0xffe9ad41.toInt();else->0xffa3bbb7.toInt() }
            ink.strokeWidth=8*dp
            if(b==4&&a==1)ink.pathEffect=DashPathEffect(floatArrayOf(8*dp,8*dp),0f)
            c.drawLine(p.x,p.y,q.x,q.y,ink);ink.pathEffect=null
        }
        val path=trace
        if(traceCenter!=center||traceScale!=zoom||traceW!=width||traceH!=height){
            traceCenter=center;traceScale=zoom;traceW=width;traceH=height
            path.rewind()
            line.forEachIndexed { i,p->val pos=screen(p);if(i==0)path.moveTo(pos.x,pos.y) else path.lineTo(pos.x,pos.y) }
        }
        ink.style=Paint.Style.STROKE
        ink.strokeWidth=8*dp;ink.color=context.getColor(R.color.surface);c.drawPath(path,ink)
        ink.strokeWidth=5*dp;ink.color=context.getColor(R.color.accent);c.drawPath(path,ink)
        ink.style=Paint.Style.FILL
        if(guiding && passed in 1 until line.size){
            val done=Path()
            for(i in 0..passed){
                val q=screen(line[i])
                if(i==0)done.moveTo(q.x,q.y) else done.lineTo(q.x,q.y)
            }
            ink.style=Paint.Style.STROKE
            ink.strokeWidth=5*dp;ink.color=context.getColor(R.color.muted)
            c.drawPath(done,ink)
            ink.style=Paint.Style.FILL
        }
        if(!scheme)landmarks(c)
        if(!scheme)fix?.let {drawFix(c,it)}
        (if(scheme)nodes else points).forEachIndexed { i,p->
            val pos=screen(p)
            ink.color=Color.WHITE;c.drawCircle(pos.x,pos.y,12*dp,ink)
            ink.color=if(scheme&&p !in points)0xff647d80.toInt() else 0xff122630.toInt()
            c.drawCircle(pos.x,pos.y,10*dp,ink)
            ink.color=Color.WHITE;ink.textSize=11*dp;ink.textAlign=Paint.Align.CENTER
            c.drawText(if(scheme)('A'+i).toString() else (i+1).toString(),pos.x,pos.y+4*dp,ink)
        }
        if(!scheme)fix?.let { p ->
            val q=screen(Pt(p.lat,p.lon))
            if(points.any { val v=screen(it);hypot(q.x-v.x,q.y-v.y)<20*dp }){
                ink.style=Paint.Style.STROKE
                ink.strokeWidth=3*dp
                ink.color=0xff1565dc.toInt()
                c.drawCircle(q.x,q.y,21*dp,ink)
                ink.style=Paint.Style.FILL
            }
        }
        if(!scheme)label(c,"© OpenStreetMap contributors",width/2f,height-6*dp)
    }
    private var drag=-1
    private var px=0f
    private var py=0f
    private var moved=false
    private var multi=false
    private val pinch=ScaleGestureDetector(ctx,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScale(d:ScaleGestureDetector):Boolean{
            val p=at(d.focusX,d.focusY)
            zoom=(zoom+log2(d.scaleFactor.toDouble())).coerceIn(3.0,19.0)
            center=geo(x(p)-(d.focusX-width/2f)/world,y(p)-(d.focusY-height/2f)/world)
            invalidate();return true
        }
    })
    override fun onTouchEvent(e:MotionEvent):Boolean{
        if(!scheme)pinch.onTouchEvent(e)
        val a=e.x;val b=e.y
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{
                manualMove();px=a;py=b;moved=false;multi=false
                drag=if(guiding)-1 else (if(scheme)nodes else points).indexOfLast { val q=screen(it);hypot(q.x-a,q.y-b)<23*dp }
            }
            MotionEvent.ACTION_POINTER_DOWN->multi=true
            MotionEvent.ACTION_MOVE->if(!multi&&!scheme&&(moved||hypot(px-a,py-b)>6*dp)){
                moved=true
                if(drag in points.indices){points[drag]=at(a,b);line=emptyList()}
                else center=geo(x(center)+(px-a)/world,y(center)+(py-b)/world)
                px=a;py=b;invalidate()
            }
            MotionEvent.ACTION_UP->{
                if(!guiding&&!multi&&!moved){
                    if(scheme&&drag>=0&&points.lastOrNull()!=nodes[drag])points.add(nodes[drag])
                    if(!scheme){
                        onStartTap?.let{it(at(a,b));return true}
                        val hits=nearby(a,b)
                        if(hits.isNotEmpty()){
                            if(hits.size==1)onPlace(hits.first())
                            else android.app.AlertDialog.Builder(context).setItems(hits.map{it.name}.toTypedArray()){_,i->onPlace(hits[i])}.show()
                            return true
                        }
                        if(drag<0)points.add(at(a,b))
                    }
                    changed()
                }else if(moved&&drag>=0)changed()
            }
            MotionEvent.ACTION_CANCEL->if(moved&&drag>=0)changed()
        }
        return true
    }
    fun stop(){io.shutdownNow()}
}
