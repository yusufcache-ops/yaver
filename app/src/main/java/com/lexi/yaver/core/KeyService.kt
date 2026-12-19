package com.lexi.yaver.core

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
 * Ayrıca Yaver bir WhatsApp mesajı hazırladığında WhatsApp'taki Gönder düğmesine basar.
 * İlk basış sesi her zamanki gibi kısar; çift basış anlaşılınca ses eski düzeyine geri alınır.
 */
class KeyService : AccessibilityService() {
    private val detector = DoublePress()
    private val main = Handler(Looper.getMainLooper())
    private var swallowUp = false
    private var before = emptyMap<Int, Int>()
    private val streams = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_VOICE_CALL)

    companion object {
        @Volatile private var sendUntil = 0L

        /** Yaver az önce WhatsApp'ı mesaj yazılı açtı: 12 saniye içinde Gönder düğmesi görünürse basılır. */
        fun armSend() { sendUntil = android.os.SystemClock.uptimeMillis() + 12_000 }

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
        if (android.os.SystemClock.uptimeMillis() > sendUntil || event?.packageName != Phone.WHATSAPP) return
        val root = rootInActiveWindow ?: return
        val send = root.findAccessibilityNodeInfosByViewId("${Phone.WHATSAPP}:id/send").firstOrNull { it.isEnabled && it.isVisibleToUser }
            ?: listOf("Gönder", "Send").flatMap { root.findAccessibilityNodeInfosByText(it) }
                .firstOrNull { it.isClickable && it.isEnabled && it.isVisibleToUser && it.contentDescription?.toString() in setOf("Gönder", "Send") }
            ?: return
        sendUntil = 0L
        send.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
    override fun onInterrupt() {}
}
