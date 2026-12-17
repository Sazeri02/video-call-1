package app.didar.call

/**
 * SDP adjustments for very poor networks:
 *  - Opus: in-band FEC (recovers lost packets), DTX (no data while silent),
 *    mono, capped average bitrate and longer packets (less header overhead).
 *  - Video: VP8 first (fast software encoder that behaves well at tiny bitrates
 *    on every phone), then the remaining codecs in their original order.
 */
object SdpTuner {
    fun tune(sdp: String, dataSaver: Boolean): String {
        val lines = sdp.split("\r\n").filter { it.isNotEmpty() }.toMutableList()
        val opusPt = lines.firstNotNullOfOrNull { Regex("^a=rtpmap:(\\d+) opus/48000").find(it)?.groupValues?.get(1) }
        if (opusPt != null) tuneOpus(lines, opusPt, dataSaver)
        preferVideoCodec(lines, "VP8")
        return lines.joinToString("\r\n", postfix = "\r\n")
    }

    private fun tuneOpus(lines: MutableList<String>, pt: String, dataSaver: Boolean) {
        val maxBitrate = if (dataSaver) 12000 else 28000
        val wanted = linkedMapOf(
            "minptime" to "10",
            "useinbandfec" to "1",
            "usedtx" to "1",
            "stereo" to "0",
            "sprop-stereo" to "0",
            "maxaveragebitrate" to maxBitrate.toString(),
            "maxplaybackrate" to if (dataSaver) "16000" else "24000",
        )
        val idx = lines.indexOfFirst { it.startsWith("a=fmtp:$pt ") }
        if (idx >= 0) {
            val existing = linkedMapOf<String, String>()
            lines[idx].substringAfter(' ').split(';').map { it.trim() }.filter { it.contains('=') }.forEach {
                existing[it.substringBefore('=')] = it.substringAfter('=')
            }
            existing.putAll(wanted)
            lines[idx] = "a=fmtp:$pt " + existing.entries.joinToString(";") { "${it.key}=${it.value}" }
        } else {
            val rtpmap = lines.indexOfFirst { it.startsWith("a=rtpmap:$pt ") }
            if (rtpmap >= 0) lines.add(rtpmap + 1, "a=fmtp:$pt " + wanted.entries.joinToString(";") { "${it.key}=${it.value}" })
        }
        // Longer audio packets: 40 ms normally, 60 ms in data-saver mode.
        val audioStart = lines.indexOfFirst { it.startsWith("m=audio") }
        if (audioStart >= 0) {
            val audioEnd = lines.subList(audioStart + 1, lines.size).indexOfFirst { it.startsWith("m=") }
                .let { if (it < 0) lines.size else audioStart + 1 + it }
            val ptime = if (dataSaver) 60 else 40
            val section = lines.subList(audioStart, audioEnd)
            section.removeAll { it.startsWith("a=ptime:") || it.startsWith("a=maxptime:") }
            section.add("a=ptime:$ptime")
            section.add("a=maxptime:120")
        }
    }

    private fun preferVideoCodec(lines: MutableList<String>, codec: String) {
        val mIdx = lines.indexOfFirst { it.startsWith("m=video") }
        if (mIdx < 0) return
        val pts = lines.mapNotNull { Regex("^a=rtpmap:(\\d+) $codec/90000").find(it)?.groupValues?.get(1) }.toSet()
        if (pts.isEmpty()) return
        val parts = lines[mIdx].split(" ")
        if (parts.size <= 3) return
        val header = parts.take(3)
        val payloads = parts.drop(3)
        val reordered = payloads.filter { it in pts } + payloads.filter { it !in pts }
        lines[mIdx] = (header + reordered).joinToString(" ")
    }
}
