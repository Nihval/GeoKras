package ru.geokras.lines

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.PriorityQueue
import kotlin.math.hypot
import org.json.JSONArray
import org.json.JSONObject

class Router(private val ctx:android.content.Context,bytes: ByteArray) {
    private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    private val n = data[0]
    private val offset = 1 + 2*n
    private val head = IntArray(n) { -1 }
    private val next = IntArray((data.limit()-offset)/3)
    private fun lat(i:Int) = data[1+2*i]
    private fun lon(i:Int) = data[2+2*i]
    private fun from(k:Int) = data[offset+3*k]
    private fun to(k:Int) = data[offset+3*k+1]
    private fun flags(k:Int) = data[offset+3*k+2]
    private fun distance(a:Int,b:Int) =
        hypot((lat(a)-lat(b))*.0111195,(lon(a)-lon(b))*.00622)
    private val lengths = DoubleArray(next.size) { k ->
        val u = from(k)
        next[k] = head[u]
        head[u] = k
        distance(u,to(k))
    }

    private fun nearest(point:JSONArray):Int {
        val x = point.getDouble(1)*1e7
        val y = point.getDouble(0)*1e7
        var best = 150.0
        var v = -1
        for(i in head.indices) {
            val dy = (y-lat(i))*.0111195
            if(head[i]<0 || kotlin.math.abs(dy)>best) continue
            val d = hypot(dy,(x-lon(i))*.00622)
            if(d<best) { best=d; v=i }
        }
        require(v>=0) { ctx.getString(R.string.router_choose_a_point_closer_to_the_streets_of) }
        return v
    }

    private data class Entry(val id:Int,val cost:Double,val estimate:Double)
    companion object {
        // Graph codes: unknown, asphalt, paving stones, gravel.
        fun defaults(mode:Int)=if(mode==2) doubleArrayOf(1.3,1.0,1.1,1.2) else DoubleArray(4){1.0}
    }
    private fun weight(f:Int,mode:Int,preferred:Int,weights:DoubleArray):Double {
        val stairs = f and 4 != 0
        val surface = f and 3
        return weights[surface] * when(mode) {
            0 -> 1.0
            1 -> if(stairs) 1.0/.6 else 1.0
            else -> (if(stairs) 1.5 else 1.0) *
                (if(f and 8 != 0) 1.4 else 1.0) *
                (if(preferred!=0 && preferred!=surface) 1.1 else 1.0)
        }
    }

    private fun leg(start:Int,end:Int,mode:Int,stairs:Boolean,preferred:Int,allowApproach:Boolean,weights:DoubleArray):List<Int> {
        val cost = DoubleArray(n) { Double.POSITIVE_INFINITY }
        val prev = IntArray(n)
        val q = PriorityQueue<Entry>(compareBy { it.estimate })
        cost[start]=0.0
        q.add(Entry(start,0.0,0.0))
        while(q.isNotEmpty()) {
            if(Thread.currentThread().isInterrupted)throw InterruptedException()
            val (u,w) = q.remove()
            if(w!=cost[u]) continue
            if(u==end) break
            var k=head[u]
            while(k>=0) {
                val v=to(k)
                val f=flags(k)
                val z=w+lengths[k]*weight(f,mode,preferred,weights)
                if((stairs || f and 4 == 0) && z<cost[v]) {
                    cost[v]=z
                    prev[v]=k
                    q.add(Entry(v,z,z+distance(v,end)))
                }
                k=next[k]
            }
        }
        // The queue is exhausted for an unreachable pin. Reuse the same
        // constrained search tree, never relax the ban on stairs.
        var finish=end
        if(allowApproach&&!cost[end].isFinite()){
            var best=40.0
            for(node in cost.indices){
                if(!cost[node].isFinite())continue
                val gap=distance(node,end)
                if(gap<best){best=gap;finish=node}
            }
        }
        require(cost[finish].isFinite()) { ctx.getString(R.string.router_no_path_available_move_a_point_or_change) }
        val edges=mutableListOf<Int>()
        var v=finish
        while(v!=start) { edges.add(prev[v]); v=from(prev[v]) }
        return edges.asReversed()
    }

    fun route(points:JSONArray,mode:Int,stairs:Boolean,surface:Int,place:Boolean=false,weights:DoubleArray=defaults(mode)):JSONObject {
        require(weights.size==4 && weights.all{it in 1.0..5.0})
        val stops=List(points.length()) { nearest(points.getJSONArray(it)) }
        val path=JSONArray()
        val times=JSONArray().put(0.0)
        fun add(v:Int) { path.put(JSONArray().put(lat(v)/1e7).put(lon(v)/1e7)) }
        add(stops.first())
        var d=0.0
        var time=0.0
        var steps=0.0
        var hard=0.0
        var unknown=0.0
        var last=stops.first()
        for((i,pair) in stops.zipWithNext().withIndex()) for(k in leg(pair.first,pair.second,mode,stairs,surface,place&&i==stops.size-2,weights)){
            last=to(k)
            add(to(k))
            val l=lengths[k]
            val f=flags(k)
            d+=l
            time+=l*(if(f and 4 != 0) 1.0/.6 else 1.0)
            times.put(time)
            if(f and 4 != 0) steps+=l
            if(f and 8 != 0) hard+=l
            if(f and 3 == 0) unknown+=l
        }
        require(d>0) { ctx.getString(R.string.router_choose_two_different_network_points) }
        return JSONObject().put("gap",distance(last,stops.last())).put("path",path).put("times",times).put("d",d).put("time",time)
            .put("steps",steps).put("hard",hard).put("unknown",unknown)
    }
}
