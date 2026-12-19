package com.lexi.yaver.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lexi.yaver.BuildConfig
import com.lexi.yaver.core.Brain
import com.lexi.yaver.core.BrainException
import com.lexi.yaver.core.Entry
import com.lexi.yaver.core.History
import com.lexi.yaver.core.Install
import com.lexi.yaver.core.Piper
import com.lexi.yaver.core.PiperPlayer
import com.lexi.yaver.core.OrbState
import com.lexi.yaver.core.Prefs
import com.lexi.yaver.core.Turn
import com.lexi.yaver.update.UpdateState
import com.lexi.yaver.update.Updater
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Tam ekran uygulamanın dışarıya bıraktığı işler ve anlık durumlar. */
class AppHost(
    val openPanel: () -> Unit,
    val openKeySettings: () -> Unit,
    val requestMic: () -> Unit,
    val keyOn: Boolean,
    val micGranted: Boolean,
    val entries: List<Entry>,
)

private val Tabs = listOf("GEÇMİŞ", "AYARLAR", "İZİNLER")

/** Tam ekran uygulama (Claude Design · Uygulama): marka başlığı, üç sekme, altında sayfa. */
@Composable
fun AppScreen(host: AppHost, startTab: Int) {
    var tab by rememberSaveable(startTab) { mutableStateOf(startTab) }
    Column(
        Modifier.fillMaxSize().background(Y.Surface).statusBarsPadding().imePadding().padding(start = 20.dp, end = 20.dp, top = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText("YAVER", style = Y.Brand)
            // Paneli uygulamanın içinden de açar (yan tuş ayarlanmadan önce denemek için)
            Orb(OrbState.IDLE, 0f, 44.dp, Modifier.quietClick("Yaver'i aç", host.openPanel))
        }
        Row(
            Modifier.fillMaxWidth().drawBehind { drawLine(Y.LineDark, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) },
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Tabs.forEachIndexed { i, name ->
                Box(
                    Modifier.height(44.dp).clickable(role = Role.Tab) { tab = i }
                        .drawBehind { if (tab == i) drawLine(Y.GoldLine, Offset(0f, size.height - 1.dp.toPx()), Offset(size.width, size.height - 1.dp.toPx()), 2.dp.toPx()) },
                    contentAlignment = Alignment.Center,
                ) { BasicText(name, style = Y.Tab.copy(color = if (tab == i) Y.Ink else Y.Faint)) }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (tab) {
                0 -> HistoryPage(host)
                1 -> SettingsPage(host)
                else -> PermissionsPage(host)
            }
        }
    }
}

@Composable
private fun HistoryPage(host: AppHost) {
    if (host.entries.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(top = 96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Orb(OrbState.IDLE, 0f, 128.dp, Modifier.quietClick("Yaver'i aç", host.openPanel))
            BasicText("Henüz konuşma yok", style = Y.CardTitle)
            BasicText("Ses kısma tuşuna iki kere bas ve konuşmaya başla. Yaptıklarım burada sıralanır.", style = Y.Body.copy(color = Y.Ink2, textAlign = TextAlign.Center))
        }
        return
    }
    val now = System.currentTimeMillis()
    val clock = remember { SimpleDateFormat("HH:mm", Locale("tr", "TR")) }
    host.entries.groupBy { History.dayLabel(it.time, now) }.forEach { (day, list) ->
        BasicText(day, style = Y.Label)
        Column {
            list.forEach { e ->
                Row(Modifier.fillMaxWidth().bottomLine().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BasicText(clock.format(Date(e.time)), Modifier.width(44.dp), style = Y.Time)
                    Column(Modifier.weight(1f)) {
                        BasicText(e.question, style = Y.Body)
                        BasicText(e.answer, style = Y.Helper, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(host: AppHost) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }

    BasicText("ÇAĞIRMA", style = Y.Label)
    SettingRow(
        "Ses kısma tuşuna iki kere bas",
        if (host.keyOn) "Panel her ekranın üstünde açılır (ekran kapalıyken çalışmaz)" else "Erişilebilirlik ayarlarında Yaver'i aç",
        if (host.keyOn) "AÇIK" else "KAPALI", host.keyOn, host.openKeySettings,
    )

    BasicText("SES", style = Y.Label)
    VoiceRows(prefs)

    BasicText("BAĞLANTI", style = Y.Label)
    var endpoint by rememberSaveable { mutableStateOf(prefs.endpoint) }
    var key by rememberSaveable { mutableStateOf(prefs.key) }
    var test by remember { mutableStateOf("") }
    Field("Adres (Supabase fonksiyonu)", endpoint, false) { endpoint = it }
    Field("Parola", key, true) { key = it }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionButton("Kaydet ve dene", true) {
            prefs.endpoint = endpoint; prefs.key = key
            test = "Deneniyor…"
            val e = prefs.endpoint; val k = prefs.key
            Thread {
                val r = runCatching { Brain.ask(e, k, listOf(Turn("user", "Merhaba"))) }
                val msg = r.fold({ "Bağlantı çalışıyor. Yaver: $it" }) { err ->
                    when ((err as? BrainException)?.fail) {
                        BrainException.Fail.INTERNET -> "İnternete ulaşılamadı."
                        BrainException.Fail.SETUP -> "Adres ya da parola eksik veya adres yanlış."
                        BrainException.Fail.KEY -> "Parola kabul edilmedi."
                        else -> "Sunucu hata verdi: ${err.message.orEmpty()}"
                    }
                }
                Handler(Looper.getMainLooper()).post { test = msg }
            }.start()
        }
    }
    if (test.isNotEmpty()) BasicText(test, style = Y.Helper)

    BasicText("HAKKINDA", style = Y.Label)
    var update by remember { mutableStateOf(Updater.state) }
    DisposableEffect(Unit) {
        val l: (UpdateState) -> Unit = { update = it }
        Updater.listeners.add(l); Updater.check()
        onDispose { Updater.listeners.remove(l) }
    }
    val u = update
    SettingRow(
        when (u) {
            is UpdateState.Available -> "Güncelle: ${u.info.name}"
            is UpdateState.Downloading -> "İndiriliyor %${u.percent}"
            is UpdateState.Installing -> "Kuruluyor…"
            else -> "Güncellemeleri denetle"
        },
        when (u) {
            UpdateState.Checking -> "Denetleniyor…"
            UpdateState.UpToDate -> "Sürüm ${BuildConfig.VERSION_NAME} · güncel"
            UpdateState.Failed -> "Sürüm ${BuildConfig.VERSION_NAME} · denetlenemedi"
            is UpdateState.Available -> u.info.notes.ifBlank { "Sürüm ${BuildConfig.VERSION_NAME}" }
            else -> "Sürüm ${BuildConfig.VERSION_NAME}"
        },
        null, false,
    ) { if (u is UpdateState.Available) Updater.install(ctx) else Updater.check(force = true) }
}

@Composable
private fun PermissionsPage(host: AppHost) {
    // Şimdilik iki izin var; arama, mesaj, fotoğraf adımlarıyla diğerleri eklenecek
    val open = (if (host.micGranted) 1 else 0) + (if (host.keyOn) 1 else 0)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText("$open / 2", style = Y.Big)
            BasicText("izin açık", Modifier.padding(bottom = 6.dp), style = Y.Body.copy(color = Y.Ink2))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(2) { i -> Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i < open) Y.GoldLine else Y.LineDark)) }
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).bottomLine().clickable(role = Role.Button, onClick = host.requestMic), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconBox(Icons.Mic, Y.GoldDark, 40)
        Column(Modifier.weight(1f)) {
            BasicText("Mikrofon", style = Y.Body)
            BasicText("Seni duymak için", style = Y.Helper)
        }
        BasicText(if (host.micGranted) "AÇIK" else "KAPALI", style = Y.Label.copy(color = if (host.micGranted) Y.GoldDark else Y.Ink2))
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).bottomLine().clickable(role = Role.Button, onClick = host.openKeySettings), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconBox(Icons.Alert, Y.GoldDark, 40)
        Column(Modifier.weight(1f)) {
            BasicText("Erişilebilirlik", style = Y.Body)
            BasicText("Ses tuşuyla açmak için", style = Y.Helper)
        }
        BasicText(if (host.keyOn) "AÇIK" else "KAPALI", style = Y.Label.copy(color = if (host.keyOn) Y.GoldDark else Y.Ink2))
    }
}

/** Ses seçimi: telefonun kendi sesi ya da indirilen Piper Türkçe seslerinden biri. */
@Composable
private fun VoiceRows(prefs: Prefs) {
    val ctx = LocalContext.current
    var chosen by remember { mutableStateOf(prefs.voice) }
    val player = remember { PiperPlayer(ctx.applicationContext, {}, {}) }
    DisposableEffect(Unit) { onDispose { player.stop() } }
    fun choose(id: String) {
        prefs.voice = id; chosen = id
        Piper.voice(id)?.let { player.speak(it, "Merhaba, ben Yaver.") } ?: player.stop()
    }
    SettingRow("Telefonun sesi", "Telefonda yüklü Türkçe sesli okuma", if (chosen == Piper.PHONE) "SEÇİLİ" else null, true) { choose(Piper.PHONE) }
    Piper.voices.forEach { v ->
        val s = Piper.states[v.id] ?: Install.Missing
        val sub = when (s) {
            Install.Missing -> "Piper · indirmek için dokun (67 MB)"
            is Install.Downloading -> "Piper · indiriliyor %${s.percent}"
            Install.Unpacking -> "Piper · açılıyor…"
            Install.Ready -> "Piper · telefonda yüklü"
            is Install.Failed -> "Piper · indirilemedi: ${s.reason}"
        }
        Row(Modifier.fillMaxWidth().bottomLine(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.weight(1f).heightIn(min = 60.dp).clickable(role = Role.Button) {
                    if (s == Install.Ready) choose(v.id) else Piper.install(ctx, v.id) { choose(v.id) }
                }.padding(vertical = 8.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                BasicText(v.title, style = Y.Body)
                BasicText(sub, style = Y.Helper)
            }
            if (chosen == v.id && s == Install.Ready) BasicText("SEÇİLİ", style = Y.Label.copy(color = Y.GoldDark))
            else if (s == Install.Ready) BasicText("SİL", Modifier.clickable(role = Role.Button) { Piper.delete(ctx, v.id) }.padding(vertical = 14.dp, horizontal = 4.dp), style = Y.Label)
        }
    }
}

/** Ayar satırı: başlık, alt yazı, sağda isteğe bağlı durum etiketi. */
@Composable
private fun SettingRow(title: String, sub: String, status: String?, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).bottomLine().clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            BasicText(title, style = Y.Body)
            BasicText(sub, style = Y.Helper)
        }
        if (status != null) BasicText(status, style = Y.Label.copy(color = if (on) Y.GoldDark else Y.Ink2))
    }
}

/** Yazı kutusu: 16 dp köşe, beyaz; üstünde gri etiket. */
@Composable
private fun Field(label: String, value: String, secret: Boolean, onChange: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(label, style = Y.Helper)
        BasicTextField(
            value, onChange,
            Modifier.fillMaxWidth().height(52.dp).clip(shape).background(Y.Card).border(1.dp, Y.LineDark, shape),
            textStyle = Y.Body, singleLine = true, cursorBrush = SolidColor(Y.GoldDark),
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri, autoCorrectEnabled = false),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            decorationBox = { inner -> Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) { inner() } },
        )
    }
}

private fun Modifier.bottomLine() = drawBehind { drawLine(Y.Line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
