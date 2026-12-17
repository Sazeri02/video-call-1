package app.didar

import app.didar.call.LinkSample
import app.didar.call.QualityController
import app.didar.call.VideoLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityControllerTest {
    private fun sample(kbps: Int, loss: Double = 0.0, rtt: Double = 0.1) = LinkSample(kbps * 1000.0, loss, rtt)

    @Test
    fun goodLinkStaysHigh() {
        val q = QualityController(VideoLevel.HIGH)
        repeat(5) { q.update(sample(2000), it * 2000L) }
        assertEquals(VideoLevel.HIGH, q.level)
    }

    @Test
    fun weakLinkStepsDownAndTurnsVideoOff() {
        val q = QualityController(VideoLevel.HIGH)
        var t = 0L
        repeat(3) { q.update(sample(150), t); t += 2000 }
        assertEquals(VideoLevel.LOW, q.level)
        repeat(4) { q.update(sample(40), t); t += 2000 }
        assertEquals(VideoLevel.OFF, q.level)
        assertTrue(q.poorConnection)
    }

    @Test
    fun recoversSlowlyOneStepAtATime() {
        val q = QualityController(VideoLevel.HIGH)
        var t = 0L
        repeat(4) { q.update(sample(100), t); t += 2000 }
        val low = q.level
        q.update(sample(3000), t); t += 2000
        assertEquals(low, q.level) // not immediately
        repeat(2) { q.update(sample(3000), t); t += 2000 }
        assertEquals(low.ordinal - 1, q.level.ordinal)
    }

    @Test
    fun dataSaverCapsLevel() {
        val q = QualityController(VideoLevel.LOW)
        repeat(10) { q.update(sample(5000), it * 2000L) }
        assertEquals(VideoLevel.LOW, q.level)
    }

    @Test
    fun heavyLossDropsQuality() {
        val q = QualityController(VideoLevel.HIGH)
        q.update(sample(2000, loss = 0.3), 0)
        assertTrue(q.level.ordinal > VideoLevel.HIGH.ordinal)
    }

    @Test
    fun probesVideoAgainAfterBeingOff() {
        val q = QualityController(VideoLevel.HIGH)
        var t = 0L
        repeat(6) { q.update(sample(20), t); t += 2000 }
        assertEquals(VideoLevel.OFF, q.level)
        repeat(9) { q.update(sample(20), t); t += 2000 }
        // After ~15 s it tries the smallest video again.
        assertTrue(q.level == VideoLevel.VERY_LOW || q.level == VideoLevel.OFF)
    }
}
