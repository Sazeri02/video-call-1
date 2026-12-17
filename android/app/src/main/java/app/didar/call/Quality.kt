package app.didar.call

/** Video sending levels, from best to "audio only". */
enum class VideoLevel(val maxBitrateBps: Int, val scaleDown: Double, val maxFps: Int) {
    HIGH(550_000, 1.0, 24),
    MEDIUM(280_000, 1.5, 20),
    LOW(140_000, 2.0, 15),
    VERY_LOW(65_000, 4.0, 10),
    OFF(0, 4.0, 5),
}

data class LinkSample(
    /** Estimated outgoing bandwidth in bits/s (null when unknown). */
    val availableOutBps: Double?,
    /** Fraction of our packets the remote reports lost, 0..1. */
    val lossFraction: Double?,
    /** Round trip time in seconds. */
    val rttSec: Double?,
)

/**
 * Decides how much video we send, based on what the link can carry.
 * Goes down quickly, climbs back slowly (hysteresis), and switches video off
 * entirely when even the smallest picture would hurt the audio — the audio
 * is always protected first, like on the big messenger apps.
 */
class QualityController(private val maxLevel: VideoLevel) {
    var level: VideoLevel = maxLevel
        private set
    private var goodStreak = 0
    private var badStreak = 0
    private var offSinceMs = 0L

    /** True when the link is weak enough to show a "poor connection" hint. */
    var poorConnection = false
        private set

    /** Returns the new level if it changed. */
    fun update(sample: LinkSample, nowMs: Long, sendersSharingUplink: Int = 1): VideoLevel? {
        val share = sendersSharingUplink.coerceAtLeast(1)
        val bw = sample.availableOutBps?.div(share)
        val loss = sample.lossFraction ?: 0.0
        val rtt = sample.rttSec ?: 0.0
        poorConnection = (bw != null && bw < 90_000) || loss > 0.08 || rtt > 0.8

        // Highest level the link supports, keeping ~32 kbps for audio.
        val budget = bw?.let { it * 0.85 - 32_000 }
        var target = when {
            budget == null -> level
            budget >= 400_000 -> VideoLevel.HIGH
            budget >= 180_000 -> VideoLevel.MEDIUM
            budget >= 60_000 -> VideoLevel.LOW
            budget >= 25_000 -> VideoLevel.VERY_LOW
            else -> VideoLevel.OFF
        }
        if (loss > 0.15 || rtt > 1.5) target = lower(target)
        if (target.ordinal < maxLevel.ordinal) target = maxLevel

        val prev = level
        when {
            target.ordinal > level.ordinal -> { // worse
                goodStreak = 0
                badStreak++
                // Drop immediately on severe trouble, otherwise after 2 samples.
                if (badStreak >= 2 || target == VideoLevel.OFF || loss > 0.2) {
                    level = if (target == VideoLevel.OFF && level.ordinal < VideoLevel.VERY_LOW.ordinal && badStreak < 3) {
                        VideoLevel.VERY_LOW
                    } else target
                    badStreak = 0
                }
            }
            target.ordinal < level.ordinal -> { // better
                badStreak = 0
                goodStreak++
                val needed = if (level == VideoLevel.OFF) 2 else 3
                if (goodStreak >= needed) {
                    level = VideoLevel.entries[level.ordinal - 1] // one step at a time
                    goodStreak = 0
                }
            }
            else -> { goodStreak = 0; badStreak = 0 }
        }
        // While video is off the bandwidth estimate can't grow, so probe now and then.
        if (level == VideoLevel.OFF) {
            if (prev != VideoLevel.OFF) offSinceMs = nowMs
            else if (nowMs - offSinceMs > 15_000) {
                level = VideoLevel.VERY_LOW
                goodStreak = 0
            }
        }
        return if (level != prev) level else null
    }

    private fun lower(l: VideoLevel) = VideoLevel.entries[(l.ordinal + 1).coerceAtMost(VideoLevel.OFF.ordinal)]
}
