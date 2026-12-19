package com.lexi.yaver.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lexi.yaver.core.Assistant
import com.lexi.yaver.core.Card
import com.lexi.yaver.core.Phone
import com.lexi.yaver.core.Notice
import com.lexi.yaver.core.OrbState

/** Panelin dışarıya bıraktığı işler. */
class PanelActions(
    val close: () -> Unit,
    val openSettings: () -> Unit,
    val requestMic: () -> Unit,
    val requestPermission: (String) -> Unit,
    val openWifi: () -> Unit,
)

/** Şu an gerçekten çalışan örnek istekler (telefon işleri bağlandıkça değişecek). */
private val Suggestions = listOf("Annemi ara", "WhatsApp'ı aç", "Bugün günlerden ne?")

/**
 * Asistan paneli (Claude Design · Panel): ekranın altında açılır, üstünde arkadaki uygulama görünür.
 * Tutamaç, başlık ve hal etiketi, altın çizgi, sohbet balonları, altta klavye · küre · mikrofon.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PanelScreen(a: Assistant, actions: PanelActions) {
    val still = reduceMotion()
    var typing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    val slide = remember { Animatable(if (still) 1f else 0f) }
    val orbIn = remember { Animatable(if (still) 1f else 0.6f) }
    LaunchedEffect(Unit) { slide.animateTo(1f, tween(360, easing = Y.Ease)) }
    LaunchedEffect(Unit) { orbIn.animateTo(1f, tween(360, delayMillis = 120, easing = Y.Ease)) }

    val card = a.card != null || (a.notice != null && a.notice != Notice.NOT_UNDERSTOOD)
    val tall = a.turns.size > 2 || (card && a.turns.isNotEmpty())
    val max = if (a.card is Card.Choose) 640 else 540
    val screen = LocalConfiguration.current.screenHeightDp
    val height by animateDpAsState((if (tall) max else 440).coerceAtMost(screen - 80).dp, tween(320, easing = Y.Ease), label = "panel")
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

    Box(Modifier.fillMaxSize().background(Y.Bg.copy(alpha = 0.4f * slide.value)).quietClick("Kapat", actions.close).imePadding()) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height)
                .graphicsLayer { translationY = (1f - slide.value) * size.height }
                .shadow(24.dp, shape, clip = false, ambientColor = Y.Ink, spotColor = Y.Ink)
                .clip(shape).background(Y.Surface)
                .quietClick { } // panele dokunmak kapatmasın
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Y.LineDark))
            Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                BasicText("YAVER", style = Y.PanelTitle)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (a.state == OrbState.IDLE) Y.LineDark else Y.GoldLine))
                    BasicText(
                        when (a.state) { OrbState.IDLE -> "BEKLİYOR"; OrbState.LISTENING -> "DİNLİYOR"; OrbState.THINKING -> "DÜŞÜNÜYOR"; OrbState.SPEAKING -> "KONUŞUYOR" },
                        style = Y.Label,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, Y.GoldLine, Color.Transparent))))

            // Sohbet: alta yaslı, yeni balon gelince en alta kayar
            val scroll = rememberScrollState()
            LaunchedEffect(a.turns.size, a.partial, a.notice, a.state, a.card) { scroll.animateScrollTo(scroll.maxValue) }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
            ) {
                val empty = a.turns.isEmpty() && a.partial.isEmpty() && a.notice == null && a.card == null && a.state == OrbState.IDLE
                if (empty && typing) Bubble("Buyur, yazabilirsin.", mine = false)
                if (empty && !typing) {
                    BasicText("Konuşmak için mikrofona dokun. Açmak için ses kısma tuşuna iki kere bas.", style = Y.Body.copy(color = Y.Ink2))
                    BasicText("ŞUNLARI SÖYLEYEBİLİRSİN", style = Y.Label)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Suggestions.forEach { s -> Chip(s) { a.send(s) } }
                    }
                }
                a.turns.forEachIndexed { i, turn ->
                    key(i) { Bubble(turn.text, mine = turn.role == "user", alpha = if (i < a.turns.size - 2) 0.5f else 1f) }
                }
                if (a.partial.isNotEmpty()) Bubble(a.partial, mine = true, alpha = 0.7f)
                if (a.state == OrbState.THINKING) Bubble("Bakıyorum…", mine = false)
                when (val c = a.card) {
                    is Card.Confirm -> {
                        val first = c.contact.name.substringBefore(' ')
                        if (c.text == null) ConfirmCard("ONAY · ARAMA", "${Phone.accusative(first)} arıyorum", c.contact.name, c.contact.kind, null, "Ara", a::cancel, a::confirm)
                        else ConfirmCard("ONAY · ${c.channel?.title.orEmpty().uppercase()}", "${Phone.dative(first)} şunu gönderiyorum", c.contact.name, c.channel?.title.orEmpty(), c.text, "Gönder", a::cancel, a::confirm)
                    }
                    is Card.Choose -> ChooseCard("Hangi ${c.query}?", c.options.map { o -> Triple(o.name, o.kind) { a.choose(o) } }, a::cancel)
                    is Card.Permission -> NoticeCard(
                        Icons.Alert, "İZİN GEREKLİ", c.title, c.body, false,
                        "Şimdi değil", a::cancel, "İzin ver", { actions.requestPermission(c.permission) },
                    )
                    null -> {}
                }
                when (a.notice) {
                    Notice.NOT_UNDERSTOOD -> Bubble("Bunu anlayamadım. Bir daha söyler misin?", mine = false)
                    Notice.NO_INTERNET -> NoticeCard(
                        Icons.WifiOff, "BAĞLANTI", "İnternet yok", "Seni anlayabilmem için internet gerekiyor. Bağlantı gelince yeniden dene.", true,
                        "Wi-Fi ayarları", actions.openWifi, "Tekrar dene", a::retry,
                    )
                    Notice.MIC_PERMISSION -> NoticeCard(
                        Icons.Mic, "İZİN GEREKLİ", "Mikrofon izni kapalı", "Seni duyabilmem için mikrofona erişmem gerekiyor.", false,
                        "Şimdi değil", a::dismissNotice, "İzin ver", actions.requestMic,
                    )
                    Notice.NO_RECOGNIZER -> NoticeCard(
                        Icons.Mic, "SES", "Konuşma tanıma yok", "Telefonda konuşma tanıma servisi bulunamadı. Yazarak sorabilirsin.", true,
                        null, {}, "Yazarak sor", { a.dismissNotice(); typing = true },
                    )
                    Notice.SETUP -> NoticeCard(
                        Icons.Alert, "BAĞLANTI", "Bağlantı kurulmamış", "Cevap verebilmem için Ayarlar'da bağlantı adresi ve parolası girilmeli.", false,
                        "Şimdi değil", a::dismissNotice, "Ayarları aç", actions.openSettings,
                    )
                    Notice.BAD_KEY -> NoticeCard(
                        Icons.Alert, "BAĞLANTI", "Parola kabul edilmedi", "Ayarlar'daki bağlantı parolası sunucudakiyle aynı olmalı.", true,
                        "Şimdi değil", a::dismissNotice, "Ayarları aç", actions.openSettings,
                    )
                    Notice.SERVER -> NoticeCard(
                        Icons.Alert, "BAĞLANTI", "Cevap alınamadı", "Sunucu hata verdi. Biraz sonra yeniden dene." + if (a.detail.isNotBlank()) "\n${a.detail}" else "", true,
                        "Şimdi değil", a::dismissNotice, "Tekrar dene", a::retry,
                    )
                    null -> {}
                }
            }

            if (typing) {
                // Yazarak: küçük küre (sese döner), yazı kutusu, altın gönder düğmesi
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                val submit = { if (draft.isNotBlank()) { a.send(draft); draft = "" } }
                Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Orb(a.state, a.level, 44.dp, Modifier.quietClick("Sesle konuş") { typing = false; a.listen() }, a.voiceLevel)
                    val box = RoundedCornerShape(16.dp)
                    BasicTextField(
                        draft, { draft = it },
                        Modifier.weight(1f).height(52.dp).clip(box).background(Y.Card).border(1.dp, Y.GoldLine, box).focusRequester(focus),
                        textStyle = Y.Body, singleLine = true, cursorBrush = SolidColor(Y.GoldDark),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        decorationBox = { inner ->
                            Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                                if (draft.isEmpty()) BasicText("Yaver'e yaz", style = Y.Body.copy(color = Y.Faint))
                                inner()
                            }
                        },
                    )
                    RoundButton(Icons.Send, "Gönder", active = true, onClick = submit)
                }
            } else {
                // Sesle: klavye · küre · mikrofon. Kart açıkken küre 88 → 52 dp küçülür.
                val orb by animateDpAsState(if (card) 52.dp else 88.dp, tween(260, easing = Y.Ease), label = "küre")
                val row by animateDpAsState(if (card) 64.dp else 104.dp, tween(260, easing = Y.Ease), label = "alt sıra")
                val toggle = { if (a.state == OrbState.LISTENING || a.state == OrbState.SPEAKING) a.stop() else a.listen() }
                Row(Modifier.fillMaxWidth().height(row).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    RoundButton(Icons.Keyboard, "Klavye") { a.stop(); typing = true }
                    Orb(a.state, a.level, orb, Modifier.graphicsLayer { scaleX = orbIn.value; scaleY = orbIn.value }.quietClick("Dinle", toggle), a.voiceLevel)
                    RoundButton(Icons.Mic, "Mikrofon", active = a.state == OrbState.LISTENING, onClick = toggle)
                }
            }
        }
    }
}

/** Öneri çipi: tam yuvarlak, 44 dp. */
@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Box(
        Modifier.height(44.dp).clip(CircleShape).background(Y.Card).border(1.dp, Y.LineDark, CircleShape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = Y.Body.copy(fontSize = 14.sp)) }
}
