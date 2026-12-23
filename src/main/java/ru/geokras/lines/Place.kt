package ru.geokras.lines

data class Place(
    val id:String,val name:String,val category:String,val summary:String,
    val address:String,val history:String,val source:String,val photo:String,
    val credit:String,val license:String,val photoSource:String,
    val lat:Double=0.0,val lon:Double=0.0,val alternate:String="",val group:String=category
)

private val whitespace=Regex("\\s+")
private fun String.normalized()=trim().lowercase().replace('ё','е').replace(whitespace," ")
fun List<Place>.matching(query:String,category:String?):List<Place> {
    val part=query.normalized()
    return filter { (category==null || it.group==category) && (it.name.normalized().contains(part)||it.alternate.normalized().contains(part)) }
}

// Use the same projection as the pin renderer, including its vertical offset.
fun List<Place>.hits(x:Float,y:Float,density:Float,project:(Place)->Pair<Float,Float>)=
    map { p ->
        val (px,py)=project(p)
        p to kotlin.math.hypot(px-x,py-y)
    }.filter{it.second<=21*density}.sortedBy{it.second}.map{it.first}
