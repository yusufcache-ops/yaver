package com.lexi.yaver

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lexi.yaver.core.Entry
import com.lexi.yaver.core.History
import com.lexi.yaver.ui.AppHost
import com.lexi.yaver.ui.AppScreen

/** Tam ekran uygulama: konuşma geçmişi, ayarlar, izinler. */
class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_TAB = "tab" }

    private var entries by mutableStateOf(emptyList<Entry>())
    private var isAssistant by mutableStateOf(false)
    private var micGranted by mutableStateOf(false)
    private var startTab by mutableIntStateOf(0)

    private val micRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bar = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bar, bar)
        startTab = intent.getIntExtra(EXTRA_TAB, 0)
        setContent {
            AppScreen(
                AppHost(
                    openPanel = { startActivity(Intent(this, PanelActivity::class.java)) },
                    openAssistantSettings = ::openAssistantSettings,
                    requestMic = ::requestMic,
                    isAssistant = isAssistant, micGranted = micGranted, entries = entries,
                ),
                startTab,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startTab = intent.getIntExtra(EXTRA_TAB, startTab)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        entries = History.load(this)
        micGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        isAssistant = runCatching { getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT) }.getOrDefault(false)
    }

    /** Sistem ayarlarında "dijital asistan uygulaması" seçimini açar (yan tuş buna bağlıdır). */
    private fun openAssistantSettings() {
        val tries = listOf(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        for (i in tries) if (runCatching { startActivity(i) }.isSuccess) return
    }

    /** İzin sorulabiliyorsa sorar; kalıcı olarak reddedildiyse uygulama ayarlarını açar. */
    private fun requestMic() {
        if (micGranted || shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) || !askedBefore()) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("mic_asked", true).apply()
            if (micGranted) openAppSettings() else micRequest.launch(Manifest.permission.RECORD_AUDIO)
        } else openAppSettings()
    }

    private fun askedBefore() = getPreferences(MODE_PRIVATE).getBoolean("mic_asked", false)

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}
