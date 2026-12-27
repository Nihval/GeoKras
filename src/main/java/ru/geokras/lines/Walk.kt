package ru.geokras.lines

import kotlin.math.*

/** Project fixes onto the polyline in local metres at the latitude of Krasnoyarsk. */
internal class Walk(val path:List<Pt>,private val times:DoubleArray) {
    private val x=DoubleArray(path.size){(path[it].lon-path.first().lon)*62200}
    private val y=DoubleArray(path.size){(path[it].lat-path.first().lat)*111195}
    private val length=DoubleArray(path.size)
    private var along=0.0
    private var lastFix=0L
    var arrived=false
        private set
    init {
        require(path.size>=2 && times.size==path.size)
        for(i in 1..path.lastIndex)length[i]=length[i-1]+hypot(x[i]-x[i-1],y[i]-y[i-1])
    }
    data class Step(val remaining:Double,val time:Double,val deviation:Double,val turn:Int,val until:Double,val index:Int)

    fun update(fix:Position):Step {
        val px=(fix.lon-path.first().lon)*62200
        val py=(fix.lat-path.first().lat)*111195
        var distance=Double.MAX_VALUE
        var score=Double.MAX_VALUE
        var at=0.0
        var time=0.0
        var segment=0
        // At crossings prefer the current leg. Allow rejoining farther along after a detour.
        val reach=if(lastFix==0L) 35.0 else max(30.0,(fix.measuredAt-lastFix)*.003)
        for(i in 0 until path.lastIndex){
            val dx=x[i+1]-x[i]
            val dy=y[i+1]-y[i]
            val sq=dx*dx+dy*dy
            if(sq==0.0)continue
            val t=(((px-x[i])*dx+(py-y[i])*dy)/sq).coerceIn(0.0,1.0)
            val d=hypot(px-x[i]-dx*t,py-y[i]-dy*t)
            val pos=length[i]+sqrt(sq)*t
            val cost=d+((abs(pos-along)-reach)*.3).coerceIn(0.0,25.0)
            if(cost<score){
                score=cost;distance=d;segment=i;at=pos
                time=times[i]+(times[i+1]-times[i])*t
            }
        }
        val off=distance>max(25.0,fix.accuracy*1.5)
        if(!off){
            along=at
            lastFix=fix.measuredAt
            val radius=min(15.0,length.last()*.25)
            if(length.last()-at<=radius && hypot(px-x.last(),py-y.last())<=radius && fix.accuracy<=20f)arrived=true
        }
        var turn=0
        var until=length.last()-at
        for(i in segment+1 until path.lastIndex){
            if(length[i]-at<3)continue
            var a=i-1
            var b=i+1
            while(a>0 && length[i]-length[a]<10)a--
            while(b<path.lastIndex && length[b]-length[i]<10)b++
            val ax=x[i]-x[a];val ay=y[i]-y[a]
            val bx=x[b]-x[i];val by=y[b]-y[i]
            val angle=Math.toDegrees(atan2(ax*by-ay*bx,ax*bx+ay*by))
            if(abs(angle)>=42){
                turn=if(abs(angle)>150)2 else if(angle>0)-1 else 1
                until=length[i]-at
                break
            }
        }
        return Step(length.last()-at,times.last()-time,if(off)distance else 0.0,turn,until,segment)
    }
}
