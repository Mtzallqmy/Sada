package app.sada

import org.junit.Assert.*
import org.junit.Test

class SleepTest {
    @Test fun noNegativeTime() = assertEquals(0L,Sleep(500,200).left(900))
    @Test fun fadeAtHalf() = assertEquals(.5f,Sleep(500,200).gain(400),0f)
    @Test fun beforeFade() = assertEquals(1f,Sleep(500,200).gain(0),0f)
    @Test fun atEnd() = assertEquals(0f,Sleep(500,200).gain(500),0f)
    @Test fun disabled() = assertEquals(1f,Sleep(500,0).gain(499),0f)
    @Test fun loopBoundary() {
        val loop=Segment("a",20,500)
        assertFalse(loop.loopAt("b",501))
        assertFalse(loop.loopAt("a",499))
        assertTrue(loop.loopAt("a",500))
        assertFalse(Segment("a",20).loopAt("a",501))
    }
}
