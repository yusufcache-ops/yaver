package com.lexi.yaver

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.lexi.yaver.core.Assistant
import com.lexi.yaver.core.Piper
import com.lexi.yaver.ui.PanelActions
import com.lexi.yaver.ui.PanelScreen

/**
 * Asistan paneli. Yan tuş (dijital asistan) ya da uygulamadaki küre açar; açılır açılmaz dinlemeye başlar.
 * Pencere saydamdır: panel ekranın altında durur, üstünde arkadaki uygulama görünür.
 */
class PanelActivity : ComponentActivity() {
    private lateinit var assistant: Assistant

    private val micRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) assistant.listen()
    }

    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        assistant.permissionResult(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bar = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bar, bar)
        Piper.ensure(this)
        assistant = Assistant(this)
        setContent {
            PanelScreen(
                assistant,
                PanelActions(
                    close = ::finish,
                    openSettings = {
                        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    },
                    requestMic = { micRequest.launch(android.Manifest.permission.RECORD_AUDIO) },
                    requestPermission = { permissionRequest.launch(it) },
                    openWifi = { runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } },
                ),
            )
        }
        if (savedInstanceState == null) assistant.listen()
    }

    /** Panel açıkken yan tuşa yeniden basılırsa yeniden dinler. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        assistant.listen()
    }

    /** Panel arkaya düşünce mikrofonu ve sesi bırakır, kapanır. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) { assistant.stop(); finish() }
    }

    override fun onDestroy() {
        assistant.close()
        super.onDestroy()
    }
}
