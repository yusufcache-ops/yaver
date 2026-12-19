package com.lexi.yaver.core

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.lexi.yaver.PanelActivity

/** İki basışın "çift basış" sayılması için aradaki en uzun süre. */
class DoublePress(private val windowMs: Long = 450) {
    private var last = Long.MIN_VALUE
    /** Bu basış bir öncekiyle çift basış oluşturuyorsa true döner (üçüncü basış yeni bir sayım başlatır). */
    fun press(now: Long): Boolean {
        val hit = last != Long.MIN_VALUE && now - last in 0..windowMs
        last = if (hit) Long.MIN_VALUE else now
        return hit
    }
    fun reset() { last = Long.MIN_VALUE }
}

/**
 * Ses kısma tuşuna iki kere hızlıca basınca paneli açar (erişilebilirlik servisi olarak tuş olaylarını görür).
 * Ayrıca Yaver bir WhatsApp mesajı hazırladığında WhatsApp'taki Gönder düğmesine basar, ardından önceki ekrana döner.
 * İlk basış sesi her zamanki gibi kısar; çift basış anlaşılınca ses eski düzeyine geri alınır.
 */
class KeyService : AccessibilityService() {
    private val detector = DoublePress()
    private val main = Handler(Looper.getMainLooper())
    private var swallowUp = false
    private var tts: TextToSpeech? = null
    private var before = emptyMap<Int, Int>()
    private val streams = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_VOICE_CALL)

    companion object {
        @Volatile private var sendUntil = 0L
        @Volatile private var instance: KeyService? = null

        /** Yaver az önce WhatsApp'ı mesaj yazılı açtı: 12 saniye içinde Gönder düğmesi görünürse basılır. */
        fun armSend() {
            sendUntil = SystemClock.uptimeMillis() + 12_000
            instance?.let { s -> s.main.postDelayed({ s.sendTimedOut() }, 12_500) }
        }

        /** Servis sistem ayarlarında açık mı. */
        fun enabled(ctx: Context): Boolean =
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.split(':')?.any { it.startsWith(ctx.packageName + "/") } == true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.action == KeyEvent.ACTION_UP) {
            if (swallowUp) { swallowUp = false; return true }
            return false
        }
        if (event.repeatCount > 0) { detector.reset(); return false } // basılı tutma: normal ses kısma
        val audio = getSystemService(AudioManager::class.java)
        if (!detector.press(event.eventTime)) {
            before = streams.associateWith { audio.getStreamVolume(it) } // ilk basıştan önceki ses düzeyleri
            return false
        }
        swallowUp = true
        startActivity(Intent(this, PanelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        // İlk basışın kıstığı sesi geri al (sistemin kısmayı bitirmesi için kısa bekleme)
        val restore = before
        main.postDelayed({
            restore.forEach { (stream, volume) ->
                if (audio.getStreamVolume(stream) != volume) runCatching { audio.setStreamVolume(stream, volume, 0) }
            }
        }, 200)
        return true
    }

    /** Yalnız WhatsApp'tan olay gelir (bkz. tus_servisi.xml). Yaver mesajı hazırladıysa Gönder'e basar. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (SystemClock.uptimeMillis() > sendUntil || event?.packageName != Phone.WHATSAPP) return
        val root = rootInActiveWindow ?: return
        val send = root.findAccessibilityNodeInfosByViewId("${Phone.WHATSAPP}:id/send").firstOrNull { it.isEnabled && it.isVisibleToUser }
            ?: listOf("Gönder", "Send").flatMap { root.findAccessibilityNodeInfosByText(it) }
                .firstOrNull { it.isClickable && it.isEnabled && it.isVisibleToUser && it.contentDescription?.toString() in setOf("Gönder", "Send") }
            ?: return
        sendUntil = 0L
        send.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        main.postDelayed({ leaveWhatsapp(4) }, 700) // mesaj gitsin, sonra önceki ekrana dön
    }

    /** WhatsApp öndeyken Geri'ye basarak çıkar (klavye, sohbet, ana liste); çıkınca sonucu sesle söyler. */
    private fun leaveWhatsapp(left: Int) {
        if (left > 0 && rootInActiveWindow?.packageName == Phone.WHATSAPP) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            main.postDelayed({ leaveWhatsapp(left - 1) }, 450)
        } else speak("Mesajı gönderdim.")
    }

    /** Gönder düğmesi süresinde bulunamadı: mesaj WhatsApp'ta yazılı kalmıştır. */
    private fun sendTimedOut() {
        if (sendUntil == 0L) return
        sendUntil = 0L
        speak("Gönder düğmesini bulamadım. Mesaj WhatsApp'ta yazılı duruyor.")
    }

    /** Panel kapalıyken sonucu Yaver'in sesiyle söyler. */
    private fun speak(text: String) {
        val ready = tts
        if (ready != null) { ready.speak(text, TextToSpeech.QUEUE_FLUSH, null, "servis"); return }
        tts = TextToSpeech(applicationContext) { status ->
            main.post {
                val t = tts
                if (status == TextToSpeech.SUCCESS && t != null) {
                    Voice.applyVoice(t, Prefs(this).ttsVoice)
                    t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "servis")
                }
            }
        }
    }

    override fun onServiceConnected() { instance = this }

    override fun onDestroy() {
        if (instance === this) instance = null
        tts?.shutdown(); tts = null
        super.onDestroy()
    }
    override fun onInterrupt() {}
}
