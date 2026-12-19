package com.lexi.yaver.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Tasarımdaki çizgi ikonlar: 24 birimlik tuval, 1,6 kalınlık, yuvarlak uç. */
private fun strokeIcon(name: String, d: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString(d).toNodes(),
        stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

object Icons {
    val Keyboard by lazy { strokeIcon("klavye", "M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM7 10h.01M11 10h.01M15 10h.01M8 14h8") }
    val Mic by lazy { strokeIcon("mikrofon", "M12 3a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3zM5 11a7 7 0 0 0 14 0M12 18v3") }
    val Send by lazy { strokeIcon("gönder", "M4 12l16-8-6 16-3-7z") }
    val WifiOff by lazy { strokeIcon("internet yok", "M3 9a13 13 0 0 1 18 0M6.5 12.5a8 8 0 0 1 11 0M10 16a3 3 0 0 1 4 0M4 4l16 16") }
    val Alert by lazy { strokeIcon("uyarı", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18zM12 8v5M12 16h.01") }
}

/** Yuvarlak düğme (52 dp): beyaz zemin, koyu çizgi kenar; [active] iken altın dolgu. */
@Composable
fun RoundButton(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape)
            .background(if (active) Y.Gold else Y.Card)
            .border(1.dp, if (active) Y.GoldEdge else Y.LineDark, CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(22.dp), tint = Y.Ink) }
}

/** Dikdörtgen düğme (48 dp): [primary] altın dolgulu, diğeri çerçeveli. */
@Composable
fun RowScope.ActionButton(text: String, primary: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.weight(1f).height(48.dp).clip(shape)
            .background(if (primary) Y.Gold else Color.Transparent)
            .border(1.dp, if (primary) Y.GoldEdge else Y.LineDark, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = Y.Button.copy(textAlign = TextAlign.Center), maxLines = 1) }
}

/** Konuşma balonu: konuşanın tarafındaki üst köşe 4 dp, diğerleri 18 dp. Alttan kayarak ve solarak girer. */
@Composable
fun Bubble(text: String, mine: Boolean, alpha: Float = 1f) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(220, easing = Y.Ease)) }
    val shape = if (mine) RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp) else RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        BasicText(
            text,
            Modifier.widthIn(max = 300.dp)
                .graphicsLayer { this.alpha = enter.value * alpha; translationY = (1f - enter.value) * 12.dp.toPx() }
                .clip(shape)
                .background(if (mine) Y.UserBubble else Y.Card)
                .border(BorderStroke(1.dp, if (mine) Y.UserBubble else Y.Line), shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            style = Y.Body,
        )
    }
}

/** Kart: beyaz, 20 dp köşe, üst kenarında kısa altın çizgi. İkon kutusu, etiket, başlık, metin ve iki düğme. */
@Composable
fun NoticeCard(
    icon: ImageVector, label: String, title: String, body: String, error: Boolean,
    secondary: String?, onSecondary: () -> Unit, primary: String, onPrimary: () -> Unit,
) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(260, easing = Y.Ease)) }
    val shape = RoundedCornerShape(20.dp)
    val tone = if (error) Y.Error else Y.GoldDark
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer { alpha = enter.value; translationY = (1f - enter.value) * 12.dp.toPx() }
            .clip(shape).background(Y.Card).border(1.dp, Y.Line, shape)
            .drawBehind { drawRect(Y.GoldLine, Offset(20.dp.toPx(), 0f), Size(28.dp.toPx(), 2.dp.toPx())) }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBox(icon, tone, 44)
            Column {
                BasicText(label, style = Y.Label.copy(color = tone))
                BasicText(title, style = Y.CardTitle)
            }
        }
        BasicText(body, style = Y.Body.copy(color = Y.Ink2))
        Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (secondary != null) ActionButton(secondary, false, onSecondary)
            ActionButton(primary, true, onPrimary)
        }
    }
}

/** İkon kutusu: 12 dp köşe, yüzey rengi, ince kenar. */
@Composable
fun IconBox(icon: ImageVector, tint: Color, size: Int) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.size(size.dp).clip(shape).background(Y.Surface).border(1.dp, Y.Line, shape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
    }
}

/** Dokunma dalgası olmayan tıklama (zemin, küre). */
@Composable
fun Modifier.quietClick(label: String? = null, onClick: () -> Unit): Modifier =
    clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = label, onClick = onClick)
