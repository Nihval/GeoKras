package ru.geokras.lines

import java.io.File

fun main(args:Array<String>){
    val cached=File(args.single()).readLines().map{
        val (id,name,category,alternate,groupEn)=it.split('\t')
        Place(id,name,category,"","","","","","","","",alternate=alternate).also{check(groupEn.isNotBlank())}
    }
    check(cached.size==20)
    check(cached.map{it.id}.distinct().size==20)
    check(cached.map{it.category}.distinct().size==5)
    check(cached.matching("  суРИков  ",null).size==2)
    check(cached.matching("ТЕАТР","Театры и цирк").size==2)
    check(cached.matching("теАтр","Музеи").isEmpty())
    check(cached.matching("не найдено",null).isEmpty())
    check(cached.matching("",null)==cached)
    check(cached.matching("","Музеи").size==6)
    check(cached.matching("пятниц","Архитектура").single().id=="paraskeva")
    val translated=cached.map{it.copy(name=it.alternate,alternate=it.name)}
    for(list in listOf(cached,translated)){
        check(list.matching("SURIkov","Музеи").size==2)
        check(list.matching("часовня","Архитектура").single().id=="paraskeva")
        check(list.matching("Chapel",null).single().id=="paraskeva")
        check(list.matching("Chapel","Музеи").isEmpty())
        for(p in list){
            check(p in list.matching(p.name,p.group))
            check(p in list.matching(p.alternate,p.group))
        }
        val pair=list.take(2)
        check(pair.hits(0f,0f,1f){100f to 100f}.isEmpty())
        check(pair.hits(10f,0f,1f){if(it==pair[0])0f to 0f else 10f to 0f}==pair.reversed())
        check(pair.hits(100f,0f,2f){if(it==pair[0])60f to 0f else 0f to 0f}==pair.take(1))
    }
    println("Bilingual search, category and marker checks passed")
}
