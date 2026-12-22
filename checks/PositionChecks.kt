package ru.geokras.lines

fun main() {
    val now=100000L
    val fresh=Position(56.01,92.86,12f,now)
    val state=PositionState()
    state.requestCenter()
    check(!state.takeCenter())
    check(!state.accept(fresh.copy(measuredAt=now-60000),now))
    check(!state.accept(fresh.copy(measuredAt=now+1),now))
    check(!state.accept(fresh.copy(lat=Double.NaN),now))
    check(!state.accept(fresh.copy(accuracy=0f),now))
    check(state.accept(fresh,now))
    check(state.takeCenter())
    check(!state.takeCenter())
    check(!state.accept(fresh.copy(measuredAt=now-2000),now))
    check(!state.accept(fresh.copy(accuracy=1800f),now))
    check(state.current==fresh)
    state.expire(now+60000)
    check(state.current==null)
    state.requestCenter()
    state.cancelCenter()
    check(state.accept(fresh.copy(accuracy=2400f,measuredAt=now+60000),now+60000))
    check(!state.takeCenter())
    state.requestCenter()
    state.clear()
    check(state.current==null && !state.pending)
    println("15 checks passed")
}
