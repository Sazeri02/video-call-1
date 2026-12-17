package app.didar.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import app.didar.call.CallManager
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/** Renders a WebRTC video track. `overlay` must be true for a view drawn on top of another video. */
@Composable
fun VideoView(
    track: VideoTrack?,
    modifier: Modifier = Modifier,
    mirror: Boolean = false,
    overlay: Boolean = false,
    fill: Boolean = true,
) {
    val holder = remember { arrayOfNulls<SurfaceViewRenderer>(1) }
    val current = remember { arrayOfNulls<VideoTrack>(1) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(CallManager.engine.eglBase.eglBaseContext, null)
                setEnableHardwareScaler(true)
                setZOrderMediaOverlay(overlay)
                holder[0] = this
            }
        },
        update = { view ->
            view.setMirror(mirror)
            view.setScalingType(
                if (fill) RendererCommon.ScalingType.SCALE_ASPECT_FILL else RendererCommon.ScalingType.SCALE_ASPECT_FIT
            )
            if (current[0] !== track) {
                try { current[0]?.removeSink(view) } catch (_: Exception) {}
                view.clearImage()
                try { track?.addSink(view) } catch (_: Exception) {}
                current[0] = track
            }
        },
    )
    DisposableEffect(Unit) {
        onDispose {
            val v = holder[0]
            if (v != null) {
                try { current[0]?.removeSink(v) } catch (_: Exception) {}
                v.release()
            }
        }
    }
}
