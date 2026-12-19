package com.lexi.yaver.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Kürenin dört hali. */
enum class OrbState { IDLE, LISTENING, THINKING, SPEAKING }

/** Panelde kart ya da uyarı olarak gösterilen durumlar. */
enum class Notice { NOT_UNDERSTOOD, NO_INTERNET, MIC_PERMISSION, NO_RECOGNIZER, SETUP, BAD_KEY, SERVER }

/** Bir panel oturumu: dinle → Haiku'ya sor → sesli cevapla. Durumu Compose izler. */
class Assistant(ctx: Context) {
    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private var lastQuestion: String? = null

    var state by mutableStateOf(OrbState.IDLE); private set
    var level by mutableFloatStateOf(0f); private set
    /** Yaver konuşurken sesin yüksekliği (0..1); bilinmiyorsa -1 (telefonun sesi). */
    var voiceLevel by mutableFloatStateOf(-1f); private set
    var partial by mutableStateOf(""); private set
    var notice by mutableStateOf<Notice?>(null); private set
    var detail by mutableStateOf(""); private set
    val turns = mutableStateListOf<Turn>()

    private val voice = Voice(
        app,
        onLevel = { level = it },
        onPartial = { partial = it },
        onHeard = { partial = ""; level = 0f; send(it) },
        onListenFail = { fail ->
            partial = ""; level = 0f; state = OrbState.IDLE
            notice = when (fail) {
                ListenFail.NOTHING_HEARD -> Notice.NOT_UNDERSTOOD
                ListenFail.INTERNET -> Notice.NO_INTERNET
                ListenFail.PERMISSION -> Notice.MIC_PERMISSION
                ListenFail.UNAVAILABLE -> Notice.NO_RECOGNIZER
                ListenFail.OTHER -> Notice.NOT_UNDERSTOOD
            }
        },
        onSpeakLevel = { voiceLevel = it },
        onSpeakDone = { voiceLevel = -1f; if (state == OrbState.SPEAKING) state = OrbState.IDLE },
    )

    init { Thread { voice.warmUp() }.start() }

    val micGranted get() = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Mikrofonu açar. İzin yoksa ya da bağlantı kurulmamışsa ilgili kartı gösterir. */
    fun listen() {
        if (closed) return
        notice = null
        if (!prefs.ready) { notice = Notice.SETUP; return }
        if (!micGranted) { notice = Notice.MIC_PERMISSION; return }
        partial = ""
        state = OrbState.LISTENING
        voice.listen()
    }

    /** Dinlemeyi ve konuşmayı keser, bekleme haline döner. */
    fun stop() {
        voice.stopListening(); voice.stopSpeaking()
        partial = ""; level = 0f
        if (state != OrbState.THINKING) state = OrbState.IDLE
    }

    /** Söylenen ya da yazılan soruyu Haiku'ya gönderir. */
    fun send(text: String) {
        val q = text.trim()
        if (closed || q.isEmpty() || state == OrbState.THINKING) return
        voice.stopListening(); voice.stopSpeaking()
        notice = null
        if (!prefs.ready) { notice = Notice.SETUP; return }
        if (turns.lastOrNull()?.let { it.role == "user" && it.text == q } != true) turns.add(Turn("user", q))
        lastQuestion = q
        state = OrbState.THINKING
        val snapshot = turns.toList()
        val endpoint = prefs.endpoint
        val key = prefs.key
        Thread {
            val result = runCatching { Brain.ask(endpoint, key, snapshot) }
            main.post {
                if (closed) return@post
                result.onSuccess { answer ->
                    turns.add(Turn("assistant", answer))
                    History.add(app, Entry(System.currentTimeMillis(), q, answer))
                    state = OrbState.SPEAKING
                    voice.speak(answer)
                }.onFailure { e ->
                    state = OrbState.IDLE
                    val fail = (e as? BrainException)?.fail ?: BrainException.Fail.SERVER
                    detail = e.message.orEmpty()
                    notice = when (fail) {
                        BrainException.Fail.INTERNET -> Notice.NO_INTERNET
                        BrainException.Fail.SETUP -> Notice.SETUP
                        BrainException.Fail.KEY -> Notice.BAD_KEY
                        BrainException.Fail.SERVER -> Notice.SERVER
                    }
                }
            }
        }.start()
    }

    /** Son soruyu yeniden dener (internet kartındaki "Tekrar dene"). */
    fun retry() {
        val q = lastQuestion
        if (q == null) listen() else send(q)
    }

    fun dismissNotice() { notice = null }

    fun close() {
        closed = true
        voice.release()
    }
}
