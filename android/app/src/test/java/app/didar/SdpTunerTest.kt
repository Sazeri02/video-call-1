package app.didar

import app.didar.call.SdpTuner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SdpTunerTest {
    private val sdp = listOf(
        "v=0",
        "o=- 1 2 IN IP4 127.0.0.1",
        "s=-",
        "t=0 0",
        "m=audio 9 UDP/TLS/RTP/SAVPF 111 63 9",
        "c=IN IP4 0.0.0.0",
        "a=rtpmap:111 opus/48000/2",
        "a=fmtp:111 minptime=10;useinbandfec=1",
        "a=rtpmap:63 red/48000/2",
        "m=video 9 UDP/TLS/RTP/SAVPF 96 97 98 99 100",
        "a=rtpmap:96 H264/90000",
        "a=rtpmap:97 rtx/90000",
        "a=rtpmap:98 VP9/90000",
        "a=rtpmap:100 VP8/90000",
    ).joinToString("\r\n", postfix = "\r\n")

    @Test
    fun opusIsTunedForLowBandwidth() {
        val out = SdpTuner.tune(sdp, dataSaver = false)
        val fmtp = out.lines().first { it.startsWith("a=fmtp:111") }
        assertTrue(fmtp.contains("useinbandfec=1"))
        assertTrue(fmtp.contains("usedtx=1"))
        assertTrue(fmtp.contains("maxaveragebitrate=28000"))
        assertTrue(fmtp.contains("stereo=0"))
        assertTrue(out.contains("a=ptime:40"))
        // ptime belongs to the audio section, before the video m-line
        assertTrue(out.indexOf("a=ptime:40") < out.indexOf("m=video"))
    }

    @Test
    fun dataSaverLowersAudioBitrate() {
        val out = SdpTuner.tune(sdp, dataSaver = true)
        assertTrue(out.contains("maxaveragebitrate=12000"))
        assertTrue(out.contains("a=ptime:60"))
    }

    @Test
    fun vp8IsPreferred() {
        val out = SdpTuner.tune(sdp, dataSaver = false)
        assertEquals("m=video 9 UDP/TLS/RTP/SAVPF 100 96 97 98 99", out.lines().first { it.startsWith("m=video") })
        assertTrue(out.endsWith("\r\n"))
    }
}

/** Same checks on a real offer produced by Chromium's libwebrtc (the engine the app uses). */
class SdpTunerRealOfferTest {
    private val real = javaClass.classLoader!!.getResource("chromium-offer.sdp")!!.readText()

    @Test
    fun realOfferTunedLikeVerifiedInChromium() {
        val out = SdpTuner.tune(real, dataSaver = false).split("\r\n")
        assertEquals(
            "a=fmtp:111 minptime=10;useinbandfec=1;usedtx=1;stereo=0;sprop-stereo=0;maxaveragebitrate=28000;maxplaybackrate=24000",
            out.first { it.startsWith("a=fmtp:111") },
        )
        val audio = out.subList(out.indexOfFirst { it.startsWith("m=audio") }, out.indexOfFirst { it.startsWith("m=video") })
        assertTrue(audio.contains("a=ptime:40"))
        assertTrue(audio.contains("a=maxptime:120"))
        val vp8 = out.first { Regex("^a=rtpmap:\\d+ VP8/90000").matches(it) }.substringAfter(':').substringBefore(' ')
        assertEquals(vp8, out.first { it.startsWith("m=video") }.split(" ")[3])
        // Nothing else lost.
        assertEquals(real.split("\r\n").count { it.startsWith("a=candidate") || it.startsWith("a=ssrc") },
            out.count { it.startsWith("a=candidate") || it.startsWith("a=ssrc") })
    }
}
