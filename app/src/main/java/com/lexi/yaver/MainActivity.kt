package com.lexi.yaver

import android.Manifest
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
import com.lexi.yaver.core.KeyService
import com.lexi.yaver.ui.AppHost
import com.lexi.yaver.ui.AppScreen

/** Tam ekran uygulama: konuşma geçmişi, ayarlar, izinler. */
class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_TAB = "tab" }

    private var entries by mutableStateOf(emptyList<Entry>())
    private var keyOn by mutableStateOf(false)
    private var granted by mutableStateOf(emptyMap<String, Boolean>())
    private var startTab by mutableIntStateOf(0)

    private val permRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bar = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bar, bar)
        startTab = intent.getIntExtra(EXTRA_TAB, 0)
        setContent {
            AppScreen(
                AppHost(
                    openPanel = { startActivity(Intent(this, PanelActivity::class.java)) },
                    openKeySettings = ::openKeySettings,
                    request = ::request,
                    keyOn = keyOn, granted = granted, entries = entries,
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
        granted = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS)
            .associateWith { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        keyOn = KeyService.enabled(this)
        // Önceki sürümlerde indirilen Piper ses dosyaları artık kullanılmıyor
        Thread { java.io.File(filesDir, "sesler").deleteRecursively() }.start()
    }

    /** Sistem ayarlarında erişilebilirlik sayfasını açar: ses tuşuyla açma oradan "Yaver" açılarak verilir. */
    private fun openKeySettings() {
        val tries = listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))
        for (i in tries) if (runCatching { startActivity(i) }.isSuccess) return
    }

    /** İzin sorulabiliyorsa sorar; verilmişse ya da kalıcı olarak reddedildiyse uygulama ayarlarını açar. */
    private fun request(permission: String) {
        val has = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        val sp = getPreferences(MODE_PRIVATE)
        val asked = sp.getBoolean("asked_$permission", false)
        if (has || (asked && !shouldShowRequestPermissionRationale(permission))) { openAppSettings(); return }
        sp.edit().putBoolean("asked_$permission", true).apply()
        permRequest.launch(permission)
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}
