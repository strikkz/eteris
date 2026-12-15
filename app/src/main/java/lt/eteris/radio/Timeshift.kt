package lt.eteris.radio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Rewinding live radio, where the station's server keeps the last part of the broadcast:
 *  - M-1: 3 hours (a separate recording stream on video.m-1.fm, used only while listening back);
 *  - LRT Radijas, LRT Klasika, LRT Opus: 60 minutes (their usual stream already holds it).
 * Other stations send only "now", so there is nothing to rewind.
 *
 * The phone screen and the radio service live in the same app process: the service fills these values
 * once a second, the player screen reads them and asks the service to jump.
 */
object Timeshift {

    class Source(val uri: String, val windowMs: Long, val separate: Boolean)

    private const val M1_DVR = "https://video.m-1.fm/m-1_audio/m-1_audio.stream/playlist.m3u8?DVR"

    /** Where [st] can be rewound, given the stream address that plays now; null if it cannot. */
    fun sourceFor(st: Station?, playingUri: String?): Source? {
        if (st == null) return null
        if (st.id == "m1") return Source(M1_DVR, 3 * 3600_000L, separate = true)
        val uri = playingUri ?: return null
        if ("stream-live.lrt.lt" in uri) return Source(uri, 60 * 60_000L, separate = false)
        return null
    }

    /** Station that can be rewound now (null = none); the screen shows the time bar only for it. */
    var stationId by mutableStateOf<String?>(null)
        internal set
    /** How far back the station's server keeps the broadcast. */
    var windowMs by mutableLongStateOf(0L)
        internal set
    /** How far behind the live broadcast the listener is now (0 = live). */
    var behindMs by mutableLongStateOf(0L)
        internal set

    internal var jump: ((Long) -> Unit)? = null

    /** Listen [ms] behind the live broadcast; 0 = back to live. */
    fun listenBehind(ms: Long) {
        val w = windowMs
        if (w <= 0) return
        val target = ms.coerceIn(0L, w - 60_000L)
        behindMs = target
        jump?.invoke(target)
    }
}
