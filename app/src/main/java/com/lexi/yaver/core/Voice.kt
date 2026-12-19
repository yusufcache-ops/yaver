package com.lexi.yaver.core

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Dinleme neden bitti. */
enum class ListenFail { NOTHING_HEARD, INTERNET, PERMISSION, UNAVAILABLE, OTHER }

/**
 * Kulak ve ses: telefonun kendi konuşma tanıması (Türkçe) ve sesli okuması.
 * Bütün çağrılar ve geri bildirimler ana iş parçacığındadır.
 */
class Voice(
    private val ctx: Context,
    private val onLevel: (Float) -> Unit,
    private val onPartial: (String) -> Unit,
    private val onHeard: (String) -> Unit,
    private val onListenFail: (ListenFail) -> Unit,
    private val onSpeakLevel: (Float) -> Unit,
    private val onSpeakDone: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private val prefs = Prefs(ctx)

    companion object {
        /** Mikrofon ses seviyesi (dB, kabaca -2..10) → 0..1. */
        fun level(rmsDb: Float) = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)

        /** Telefonun sesli okumasındaki kullanılabilir Türkçe sesler, ada göre sıralı ("Ses 1", "Ses 2" … bu sıradır). */
        fun turkishVoices(tts: TextToSpeech): List<android.speech.tts.Voice> = runCatching {
            tts.voices.orEmpty()
                .filter { it.locale.language == "tr" && it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true }
                .sortedBy { it.name }
        }.getOrDefault(emptyList())

        /** Seçili sesin sırası: kayıtlı ad listede varsa o; yoksa Bara'daki gibi 11. ses, o da yoksa ilki. */
        fun chosenIndex(names: List<String>, saved: String): Int {
            if (names.isEmpty()) return -1
            val i = names.indexOf(saved)
            return if (i >= 0) i else if (names.size >= 11) 10 else 0
        }

        /** Seçili Türkçe sesi motora uygular. */
        fun applyVoice(tts: TextToSpeech, saved: String) {
            tts.language = Locale("tr", "TR")
            val all = turkishVoices(tts)
            all.getOrNull(chosenIndex(all.map { it.name }, saved))?.let { tts.voice = it }
        }

        fun failOf(error: Int) = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ListenFail.NOTHING_HEARD
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> ListenFail.INTERNET
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> ListenFail.PERMISSION
            else -> ListenFail.OTHER
        }
    }

    fun listen() {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onListenFail(ListenFail.UNAVAILABLE); return }
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(ctx).also { recognizer = it; it.setRecognitionListener(listener) }
        r.cancel()
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        })
    }

    fun stopListening() {
        recognizer?.cancel()
    }

    /** Telefonun sesli okumasıyla, Ayarlar'da seçilen Türkçe sesle konuşur. */
    fun speak(text: String) {
        onSpeakLevel(-1f) // telefonun sesi genlik vermez: küre kendi atımıyla oynar
        speakWithPhone(text)
    }

    private fun speakWithPhone(text: String) {
        val t = tts
        if (t == null) {
            pendingSpeech = text
            tts = TextToSpeech(ctx.applicationContext) { status ->
                main.post {
                    ttsReady = status == TextToSpeech.SUCCESS
                    if (ttsReady) {
                        tts?.let { applyVoice(it, prefs.ttsVoice) }
                        tts?.setOnUtteranceProgressListener(progress)
                    }
                    pendingSpeech?.let { pendingSpeech = null; speakWithPhone(it) }
                }
            }
            return
        }
        if (!ttsReady || t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yaver") != TextToSpeech.SUCCESS) onSpeakDone()
    }

    fun stopSpeaking() {
        pendingSpeech = null
        tts?.stop()
    }

    fun release() {
        recognizer?.destroy(); recognizer = null
        tts?.shutdown(); tts = null; ttsReady = false
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}
        override fun onDone(utteranceId: String?) { main.post(onSpeakDone) }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) { main.post(onSpeakDone) }
        override fun onStop(utteranceId: String?, interrupted: Boolean) { main.post(onSpeakDone) }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) = onLevel(level(rmsdB))
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() = onLevel(0f)
        override fun onError(error: Int) = onListenFail(failOf(error))
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            if (text.isEmpty()) onListenFail(ListenFail.NOTHING_HEARD) else onHeard(text)
        }
        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
