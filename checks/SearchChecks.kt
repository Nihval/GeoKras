package ru.geokras.lines

import java.io.File

fun main(args:Array<String>){
    val cached=File(args.single()).readLines().map{
        val (id,name,category)=it.split('\t')
        Place(id,name,category,"","","","","","","","")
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
    println("10 search & cache checks passed")
}
