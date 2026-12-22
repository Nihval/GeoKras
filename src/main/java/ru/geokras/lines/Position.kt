package ru.geokras.lines

data class Position(val lat:Double,val lon:Double,val accuracy:Float,val measuredAt:Long) {
    fun fresh(now:Long) = lat in -90.0..90.0 && lon in -180.0..180.0 &&
        accuracy.isFinite() && accuracy>0 && measuredAt>0 && now-measuredAt in 0L until 60_000L
}

class PositionState {
    var current:Position?=null
        private set
    var pending=false
        private set
    fun requestCenter(){ pending=true }
    fun cancelCenter(){ pending=false }
    fun clear(){ current=null; pending=false }
    fun expire(now:Long) {
        if(current?.fresh(now)!=true) current=null
    }
    fun accept(p:Position,now:Long):Boolean {
        expire(now)
        if(!p.fresh(now)) return false
        val old=current
        if(old!=null && (p.measuredAt<old.measuredAt ||
            (p.measuredAt-old.measuredAt<10_000 && p.accuracy>old.accuracy*2)))return false
        current=p
        return true
    }
    fun takeCenter():Boolean {
        if(!pending || current==null) return false
        pending=false
        return true
    }
}
