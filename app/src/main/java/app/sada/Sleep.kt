package app.sada

data class Sleep(val deadline: Long, val fade: Long) {
    fun left(now: Long) = (deadline-now).coerceAtLeast(0)
    fun gain(now: Long) = if (fade <= 0) 1f else (left(now).toFloat()/fade).coerceIn(0f,1f)
}

data class Segment(val id: String,val a: Long,val b: Long? = null) {
    fun loopAt(current: String?, position: Long) = current == id && b != null && position >= b
}
