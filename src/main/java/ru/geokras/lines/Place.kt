package ru.geokras.lines

data class Place(
    val id:String,val name:String,val category:String,val summary:String,
    val address:String,val history:String,val source:String,val photo:String,
    val credit:String,val license:String,val photoSource:String
)

private fun String.normalized()=trim().lowercase().replace('ё','е').replace(Regex("\\s+")," ")
fun List<Place>.matching(query:String,category:String?):List<Place> {
    val part=query.normalized()
    return filter { (category==null || it.category==category) && it.name.normalized().contains(part) }
}
