package lt.eteris.radio

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.media3.common.Player
import java.util.Locale

/**
 * Says the station name aloud when the station is switched from the steering wheel or the car screen,
 * so the driver knows where they are without looking. The radio is turned down while the name is spoken.
 * A new switch cuts the previous announcement at once, so stepping through stations is not slowed down.
 */
class Announcer(ctx: Context, private val player: Player) {

    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var last = ""
    private var ducked = false

    init {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            main.post {
                val t = tts ?: return@post
                if (status != TextToSpeech.SUCCESS) return@post
                val lt = Locale("lt", "LT")
                if (t.isLanguageAvailable(lt) >= TextToSpeech.LANG_AVAILABLE) t.language = lt
                t.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                t.setSpeechRate(1.1f)
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String) {}
                    override fun onDone(id: String) = main.post { if (id == last) restore() }.let { }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String) = main.post { if (id == last) restore() }.let { }
                    override fun onStop(id: String, interrupted: Boolean) = main.post { if (id == last) restore() }.let { }
                })
                ready = true
                pending?.let { pending = null; say(it) }
            }
        }
    }

    fun say(name: String) {
        val t = tts ?: return
        if (!ready) { pending = name; return }
        last = "st" + System.nanoTime()
        if (!ducked) { ducked = true; player.volume = 0.25f }
        t.speak(name, TextToSpeech.QUEUE_FLUSH, null, last)
        // Safety: never leave the radio quiet if the speech engine stays silent.
        main.postDelayed({ if (ducked) restore() }, 4000)
    }

    private fun restore() {
        main.removeCallbacksAndMessages(null)
        if (ducked) { ducked = false; player.volume = 1f }
    }

    fun release() {
        restore()
        tts?.shutdown()
        tts = null
    }
}
