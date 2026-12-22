import groovy.json.JsonSlurper
import java.io.DataOutputStream
import kotlin.math.*

tasks.register("packGraph") {
    val input = file(providers.gradleProperty("osm").orElse("osm.json").get())
    val output = file("src/main/assets/graph.bin")
    doLast {
        val root = JsonSlurper().parse(input) as Map<*,*>
        require(root["remark"] == null)
        val rows = (root["elements"] as List<*>).filterIsInstance<Map<*,*>>()
        val ids = HashMap<Long,Int>()
        val coords = ArrayList<Int>()
        val edges = ArrayList<Int>()
        fun id(v:Any?) = (v as Number).toLong()
        fun banned(t:Map<*,*>) = (t["foot"] ?: t["access"]) in
            listOf("no","private","customers","permit","agricultural","forestry","delivery","use_sidepath") ||
            listOf("locked","construction","closed").any { t[it]=="yes" }
        for(n in rows) {
            if(n["type"]!="node") continue
            val t=n["tags"] as? Map<*,*> ?: emptyMap<String,String>()
            if(banned(t) || (t["barrier"] in listOf("wall","fence","block","retaining_wall","hedge") && t["foot"]==null)) continue
            ids[id(n["id"])]=coords.size/2
            for(k in listOf("lat","lon")) coords.add(((n[k] as Number).toDouble()*1e7).roundToInt())
        }
        for(w in rows) {
            if(w["type"]!="way") continue
            val t=w["tags"] as? Map<*,*> ?: continue
            val road=t["highway"] ?: continue
            if(banned(t)||t["area"]=="yes"||road in listOf("construction","proposed","abandoned","platform","raceway","bus_guideway","motorway","motorway_link")) continue
            if(t["foot"] !in listOf("yes","designated","permissive") &&
                (road in listOf("trunk","trunk_link","cycleway","bridleway","busway")||t["motorroad"]=="yes"||t["sidewalk"]=="separate")) continue
            var f=when(t["surface"]){
                "asphalt" -> 1
                "paving_stones","sett" -> 2
                "gravel","fine_gravel" -> 3
                else -> 0
            }
            if(road=="steps") f+=4
            val slope=Regex("^[+-]?[0-9.]+").find(t["incline"].toString())?.value?.toDoubleOrNull() ?: 0.0
            if(t["sac_scale"]!=null||t["smoothness"] in listOf("bad","very_bad","horrible","very_horrible","impassable")||abs(slope)>=8) f+=8
            for((u,v) in (w["nodes"] as List<*>).zipWithNext()){
                val a=ids[id(u)] ?: continue
                val b=ids[id(v)] ?: continue
                if(a==b)continue
                if(t["oneway:foot"]!="-1"&&t["foot:forward"]!="no")edges.addAll(listOf(a,b,f))
                if(t["oneway:foot"]!="yes"&&t["foot:backward"]!="no")edges.addAll(listOf(b,a,f))
            }
        }
        require(edges.isNotEmpty())
        DataOutputStream(output.outputStream().buffered()).use { stream ->
            fun put(value:Int)=stream.writeInt(Integer.reverseBytes(value))
            put(coords.size/2)
            coords.forEach(::put)
            edges.forEach(::put)
        }
    }
}
