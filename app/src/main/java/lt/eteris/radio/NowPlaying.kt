package lt.eteris.radio

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * "What is playing" for stations whose stream carries no song info, read from the station's own website.
 * Found by checking every station (December 2026):
 *  - Power Hit Radio, Power Gold: powerhitradio.tv3.lt. Radio 3: radio3.tv3.lt/metadata.php.
 *  - LRT Opus, LRT Klasika: lrt.lt RDS list (newest song first).
 *  - Europa Plus: the EMG metadata socket that europaplus.ru uses.
 *  - Jazz FM: no songs, but the show on air.
 *
 * A source returns the song ("Artist - Title"), "" when nothing is playing that has a title
 * (news, a talk show), or null when it could not be read (keep what is shown).
 */
object NowPlaying {

    fun sourceFor(st: Station): (suspend () -> String?)? {
        when (st.id) {
            "powerhit" -> return { tv3("https://powerhitradio.tv3.lt/Pwr/lastSong/") }
            "powergold" -> return { tv3("https://powerhitradio.tv3.lt/Pwr/lastSong/?gold=1") }
            "3" -> return { radio3("extra_fm") }
            "lrtopus" -> return { lrt("opus") }
            "lrtklasika" -> return { lrt("klasika") }
            "jazz" -> return { jazzShow() }
        }
        val streams = st.variants.joinToString(" ") { it.url.lowercase() }
        if (StationRepository.norm(st.name) == "europaplus" || "europaplus" in streams) return { emg("europaplus") }
        return null
    }

    private fun get(url: String, xhr: Boolean = false): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", StationRepository.USER_AGENT)
        if (xhr) c.setRequestProperty("X-Requested-With", "XMLHttpRequest")
        try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    } catch (_: Exception) {
        null
    }

    private fun join(artist: String, title: String): String = when {
        artist.isNotBlank() && title.isNotBlank() -> "${artist.trim()} - ${title.trim()}"
        else -> title.trim().ifEmpty { artist.trim() }
    }

    /** Power Hit's own site. */
    private fun tv3(url: String): String? {
        val o = get(url, xhr = true)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        val s = join(o.optString("artistName", ""), o.optString("songTitle", "")).ifEmpty { o.optString("song", "").trim() }
        return s.ifEmpty { null }
    }

    /** radio3.tv3.lt. "Tiesioginė transliacija" = a live show without a song. */
    private fun radio3(station: String): String? {
        val o = get("https://radio3.tv3.lt/metadata.php?station=$station")?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return null
        if (o.optString("status") != "success") return null
        val title = o.optString("title", "").trim()
        val artist = o.optString("artist", "").trim()
        if (title.isEmpty() || title.startsWith("Tiesioginė", ignoreCase = true)) return ""
        return join(artist, title)
    }

    private val lrtTime = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Europe/Vilnius") }

    /** lrt.lt RDS: "ARTIST-TITLE(2021)". An entry older than 15 minutes means talk is on air now. */
    private fun lrt(station: String): String? {
        val arr = get("https://www.lrt.lt/api/json/rds?station=$station")
            ?.let { runCatching { JSONObject(it).getJSONArray("rds") }.getOrNull() } ?: return null
        var best: String? = null
        var bestTime = 0L
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val t = runCatching { lrtTime.parse(e.optString("dt"))?.time }.getOrNull() ?: continue
            if (t > bestTime) { bestTime = t; best = e.optString("song") }
        }
        val song = best ?: return ""
        if (System.currentTimeMillis() - bestTime > 15 * 60_000L) return ""
        var s = song.replace(Regex("""\s*\(\d{4}\)\s*$"""), "").trim()
        s = s.removePrefix("-").trim()
        val i = s.indexOf('-')
        if (i > 0 && song.trimStart().first() != '-') s = s.substring(0, i).trim() + " - " + s.substring(i + 1).trim()
        return s
    }

    /** Jazz FM publishes only its schedule: the show on air. */
    private fun jazzShow(): String? {
        val o = get("https://jazzfm.lt/wp-admin/admin-ajax.php?action=get_laidos")
            ?.let { runCatching { JSONObject(it).optJSONObject("current") }.getOrNull() } ?: return null
        return PodcastRepository.unescape(o.optString("title", "")).trim()
    }

    private val http by lazy { OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build() }

    /** EMG stations (Europa Plus): ask the metadata socket once for the current song. */
    private suspend fun emg(code: String): String? {
        val answer = CompletableDeferred<String?>()
        val req = Request.Builder().url("wss://meta.hostingradio.ru/emg/ws?format=native")
            .header("Origin", "https://europaplus.ru").header("User-Agent", StationRepository.USER_AGENT).build()
        val ws = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"fetch":{"current":["$code"]}}""")
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val o = runCatching { JSONObject(text) }.getOrNull()
                val cur = o?.optJSONObject(code)?.optJSONObject("current")
                answer.complete(if (cur == null) null else join(cur.optString("artist", ""), cur.optString("title", "")))
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { answer.complete(null) }
        })
        val r = withTimeoutOrNull(10_000) { answer.await() }
        ws.close(1000, null)
        return r
    }
}
