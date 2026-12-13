package app.sada

import org.junit.Assert.*
import org.junit.Test

class QueueTest {
    private fun track(i: Int) = Entry("content://media/external/audio/$i", "Track $i")
    private val pair = listOf(track(1), track(2))

    @Test fun restoreByIdentity() {
        assertEquals(Queue(pair,1,7200), QueuePolicy.restore(pair,Cursor(track(2).uri,7200)))
    }
    @Test fun missingFileResetsTime() {
        assertEquals(Queue(pair,0,0), QueuePolicy.restore(pair,Cursor(track(3).uri,7200)))
    }
    @Test fun badPosition() {
        assertEquals(0L, QueuePolicy.restore(pair,Cursor(track(1).uri,-1))!!.position)
    }
    @Test fun empty() { assertNull(QueuePolicy.restore(emptyList(), null)) }
    @Test fun duplicateUris() { assertEquals(pair, QueuePolicy.restore(pair+pair,null)!!.items) }
    @Test fun malformed() {
        listOf("file:///sdcard/a","content:///a","https://abc/d","content://a@b/c",
            "content://a/%xx","content://media/\n","content://a/"+"x".repeat(4096)).forEach {
            assertFalse(it, QueuePolicy.allowed(it))
        }
    }
    @Test fun arabicDocument() { assertTrue(QueuePolicy.allowed("content://provider/document/صدى%20أول")) }
    @Test fun bounded() { assertEquals(200, QueuePolicy.restore((0..10000).map(::track),null)!!.items.size) }
    @Test fun limits() {
        assertEquals(.25f,QueuePolicy.parameter(0f),0f)
        assertEquals(4f,QueuePolicy.parameter(5f),0f)
        assertEquals(2f,QueuePolicy.parameter(3f,true),0f)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectInvalid() { QueuePolicy.parameter(Float.NaN) }
}
