package lt.eteris.radio

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Checks rewinding live radio on a real (emulated) phone with the real streams. Logs everything under "BangaTest". */
@RunWith(AndroidJUnit4::class)
class TimeshiftDeviceTest {

    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext
    private val device = UiDevice.getInstance(ins)
    private val shots = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
    private var failures = 0

    private fun log(s: String) = Log.i("BangaTest", s)
    private fun check(ok: Boolean, what: String) { log((if (ok) "PASS " else "FAIL ") + what); if (!ok) failures++ }
    private fun <T> main(block: () -> T): T { var r: T? = null; ins.runOnMainSync { r = block() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun shot(name: String) {
        runCatching {
            val bmp = ins.uiAutomation.takeScreenshot() ?: return
            File(shots, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun waitFor(what: String, timeoutMs: Long, cond: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (main(cond)) return true
            Thread.sleep(500)
        }
        log("timeout waiting: $what")
        return false
    }

    private fun state(c: MediaController) = main {
        "playing=${c.isPlaying} state=${c.playbackState} err=${c.playerError?.errorCodeName} " +
            "ts.station=${Timeshift.stationId} window=${Timeshift.windowMs / 60000}min behind=${Timeshift.behindMs / 1000}s title=${c.mediaMetadata.title}"
    }

    @Test
    fun rewindLive() {
        runBlocking { StationRepository.ensureLoaded(ctx) }
        // The first answer may be the short built-in list; the full catalogue follows from the internet.
        val end = SystemClock.elapsedRealtime() + 60_000
        while (StationRepository.stations.size < 50 && SystemClock.elapsedRealtime() < end) Thread.sleep(1000)
        val stations = StationRepository.stations
        log("stations loaded: ${stations.size}")
        val token = SessionToken(ctx, ComponentName(ctx, RadioService::class.java))
        val c = MediaController.Builder(ctx, token).setApplicationLooper(Looper.getMainLooper()).buildAsync().get()

        // The app on screen, so the player screen can be photographed.
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(4000)

        val lrt = stations.firstOrNull { st -> st.variants.any { "stream-live.lrt.lt/opus" in it.url } }
        log("LRT Opus station: ${lrt?.id}")
        for (id in listOfNotNull("m1", lrt?.id)) testStation(c, id)

        // A station that cannot be rewound shows no time bar.
        val zip = stations.firstOrNull { it.id == "zip" } ?: stations.first { Timeshift.sourceFor(it, it.variants.first().url) == null }
        main { c.setMediaItem(MediaItem.Builder().setMediaId(zip.id).build()); c.prepare(); c.play() }
        waitFor("${zip.id} playing", 30_000) { c.isPlaying }
        Thread.sleep(2000)
        log("${zip.id}: ${state(c)}")
        check(main { Timeshift.stationId == null && Timeshift.windowMs == 0L }, "${zip.id}: no rewinding offered")

        main { c.pause() }
        main { c.release() }
        log("RESULT failures=$failures")
    }

    private fun testStation(c: MediaController, id: String) {
        log("=== $id")
        main { c.setMediaItem(MediaItem.Builder().setMediaId(id).build()); c.prepare(); c.play() }
        check(waitFor("$id playing", 30_000) { c.isPlaying }, "$id plays live")
        Thread.sleep(2000)
        log("$id live: ${state(c)}")
        check(main { Timeshift.stationId == id && Timeshift.windowMs > 0 }, "$id: rewinding offered")
        check(main { Timeshift.behindMs == 0L }, "$id: starts at live")

        // Open the player screen (tap the mini player at the bottom) and photograph it live.
        device.click(device.displayWidth / 2, (device.displayHeight * 0.83).toInt())
        Thread.sleep(2500)
        shot("${id}_live")

        // 10 minutes back.
        val t0 = SystemClock.elapsedRealtime()
        main { Timeshift.listenBehind(10 * 60_000L) }
        val ok = waitFor("$id plays 10 min back", 40_000) { c.isPlaying && Timeshift.behindMs in 9 * 60_000L..11 * 60_000L }
        log("$id after -10 min (${(SystemClock.elapsedRealtime() - t0) / 1000}s): ${state(c)}")
        check(ok, "$id: plays 10 min behind live")
        Thread.sleep(5000)
        log("$id 5 s later: ${state(c)}")
        check(main { c.isPlaying && Timeshift.behindMs in 9 * 60_000L..11 * 60_000L }, "$id: keeps playing 10 min behind")
        shot("${id}_behind10")

        // −15 s
        val before = main { Timeshift.behindMs }
        main { Timeshift.listenBehind(before + 15_000L) }
        waitFor("$id after -15 s", 20_000) { c.isPlaying && Timeshift.behindMs > before + 8_000L }
        Thread.sleep(2000)
        val after = main { Timeshift.behindMs }
        log("$id -15 s: before=${before / 1000}s after=${after / 1000}s ${state(c)}")
        check(after - before in 8_000L..25_000L, "$id: −15 s moves back about 15 s")

        // Pause 20 s and continue: stays behind (grows by the pause), does not jump to live.
        main { c.pause() }
        Thread.sleep(20_000)
        main { c.play() }
        waitFor("$id resumes", 20_000) { c.isPlaying }
        Thread.sleep(2000)
        val afterPause = main { Timeshift.behindMs }
        log("$id after 20 s pause: ${state(c)}")
        check(afterPause > after + 10_000L, "$id: pause keeps the place (behind grew to ${afterPause / 1000}s)")

        // Back to live.
        main { Timeshift.listenBehind(0L) }
        val live = waitFor("$id back live", 30_000) { c.isPlaying && Timeshift.behindMs == 0L }
        Thread.sleep(3000)
        log("$id back to live: ${state(c)}")
        check(live && main { Timeshift.behindMs == 0L }, "$id: back to live")
        shot("${id}_backlive")
        device.pressBack()
        Thread.sleep(1000)
    }
}
