package com.lexi.yaver.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lexi.yaver.core.OrbState
import kotlin.math.PI
import kotlin.math.sin

private val RingColor = Color(0xFF8A5A00)
private val GlowColor = Color(0xFFF2A91E)
private val CoreStops = arrayOf(0f to Color(0xFFFFF7DC), 0.30f to Color(0xFFFFD466), 0.64f to Color(0xFFF2A91E), 1f to Color(0xFFB87400))

/** Sistemde "animasyonları kaldır" açık mı. */
@Composable
fun reduceMotion(): Boolean {
    val ctx = LocalContext.current
    return remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/**
 * Yaver küresi (devir notu · kürenin çizimi ve dört hali).
 * [level] dinlerken mikrofonun, [voice] konuşurken Yaver'in ses seviyesidir (0..1; -1: bilinmiyor).
 */
@Composable
fun Orb(state: OrbState, level: Float, size: Dp, modifier: Modifier = Modifier, voice: Float = -1f) {
    val still = reduceMotion()
    val label = when (state) {
        OrbState.IDLE -> "bekliyor"; OrbState.LISTENING -> "dinliyor"; OrbState.THINKING -> "düşünüyor"; OrbState.SPEAKING -> "konuşuyor"
    }
    // Haller arası: 320 ms, çap, parıltı ve halka opaklığı ara değerlenir
    val t = tween<Float>(320, easing = Y.Ease)
    val core by animateFloatAsState(if (state == OrbState.THINKING) 0.44f else 0.54f, t, label = "çap")
    val glow by animateFloatAsState(if (state == OrbState.IDLE) 0f else 1f, t, label = "parıltı")
    val spread by animateFloatAsState(if (!still && (state == OrbState.LISTENING || state == OrbState.SPEAKING)) 1f else 0f, t, label = "yayılma")
    val arcs by animateFloatAsState(if (!still && state == OrbState.THINKING) 1f else 0f, t, label = "yaylar")
    // Dinlerken çekirdek sese yay gibi tepki verir (sertlik 300, sönüm 20)
    val heard by animateFloatAsState(if (state == OrbState.LISTENING) level else 0f, spring(dampingRatio = 0.58f, stiffness = 300f), label = "ses")

    // Konuşurken çekirdek Yaver'in sesiyle atar (sertlik 260, sönüm 18)
    val spoken by animateFloatAsState(if (state == OrbState.SPEAKING && voice >= 0f) voice else 0f, spring(dampingRatio = 0.56f, stiffness = 260f), label = "konuşma sesi")

    val zero = rememberUpdatedState(0f)
    val loop = if (still) null else rememberInfiniteTransition(label = "küre")
    val breath = loop?.animateFloat(0f, 1f, infiniteRepeatable(tween(2400), RepeatMode.Reverse), label = "nefes") ?: zero
    val ring = loop?.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "halka") ?: zero
    val outer = loop?.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "dış yay") ?: zero
    val inner = loop?.animateFloat(0f, -360f, infiniteRepeatable(tween(1900, easing = LinearEasing)), label = "iç yay") ?: zero
    val pulse = loop?.animateFloat(1f, 0.7f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "atım") ?: rememberUpdatedState(1f)
    val talk = loop?.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "konuşma") ?: zero

    Canvas(modifier.size(size).semantics { contentDescription = "Yaver küresi, $label" }) {
        val s = this.size.minDimension
        val c = center
        val scale = when (state) {
            OrbState.IDLE -> 1f - 0.06f * breath.value
            OrbState.LISTENING -> 1f + 0.30f * heard
            OrbState.THINKING -> 1f
            // Telefonun sesi genlik vermez: o zaman tasarımdaki konuşma atımı (1,12 · 0,98 · 1,16)
            OrbState.SPEAKING -> if (voice >= 0f) 1f + 0.16f * spoken else 1f + 0.16f * (0.5f + 0.5f * sin(talk.value * 4 * PI).toFloat()) * (0.7f + 0.3f * sin(talk.value * 2 * PI).toFloat())
        }
        val r = s * core / 2f * scale
        val alpha = if (state == OrbState.THINKING) pulse.value else 1f

        // Halkalar: sabit ikili; dinlerken ve konuşurken dışa doğru yayılıp solar
        val hair = 1.dp.toPx()
        ring(c, s * 0.44f, RingColor.copy(alpha = 0.45f * (1f - spread) * (1f - arcs)), hair)
        ring(c, s * 0.32f, RingColor.copy(alpha = 0.22f * (1f - spread) * (1f - arcs)), hair)
        if (spread > 0f) {
            for ((base, shift, a) in listOf(Triple(0.44f, 0f, 0.45f), Triple(0.32f, 0.5f, 0.22f))) {
                val p = (ring.value + shift) % 1f
                val ease = 1f - (1f - p) * (1f - p) // ease-out
                ring(c, s * base * (0.7f + 0.6f * ease), RingColor.copy(alpha = a / 0.45f * 0.8f * (1f - ease) * spread), hair)
            }
        }
        // Düşünürken: dış yay saat yönünde, iç yay ters yönde döner
        if (arcs > 0f) {
            arc(c, s * 0.48f, outer.value, Y.GoldLine.copy(alpha = arcs), 2.dp.toPx())
            arc(c, s * 0.36f, inner.value, Y.GoldLine.copy(alpha = arcs), hair)
        }
        // Parıltı: beklerken kısık (14 dp, %40); diğer hallerde tam (22 dp %60 + 56 dp %35)
        glow(c, r, 14.dp.toPx(), 0.40f * (1f - glow) * alpha)
        glow(c, r, 22.dp.toPx(), 0.60f * glow * alpha)
        glow(c, r, 56.dp.toPx(), 0.35f * glow * alpha)
        // Çekirdek: ışığı sol üstte dairesel geçiş
        val light = Offset(c.x - r + 0.38f * 2 * r, c.y - r + 0.30f * 2 * r)
        drawCircle(Brush.radialGradient(*CoreStops, center = light, radius = r * 1.87f), r, c, alpha)
        drawCircle(Color(0xFFB87400).copy(alpha = 0.4f * alpha), r, c, style = Stroke(hair))
    }
}

private fun DrawScope.ring(c: Offset, radius: Float, color: Color, width: Float) {
    if (color.alpha > 0.005f) drawCircle(color, radius, c, style = Stroke(width))
}

private fun DrawScope.arc(c: Offset, radius: Float, start: Float, color: Color, width: Float) {
    drawArc(color, start - 90f, 90f, false, Offset(c.x - radius, c.y - radius), Size(radius * 2, radius * 2), style = Stroke(width, cap = StrokeCap.Round))
}

/** Çekirdeğin çevresinde yumuşak ışık: bulanık gölge gibi, çekirdeğin kenarında yarı güçte başlar ve söner. */
private fun DrawScope.glow(c: Offset, coreRadius: Float, blur: Float, alpha: Float) {
    if (alpha <= 0.005f) return
    val outer = coreRadius + blur
    val edge = (coreRadius / outer).coerceIn(0f, 0.99f)
    drawCircle(
        Brush.radialGradient(0f to GlowColor.copy(alpha = alpha), edge to GlowColor.copy(alpha = alpha * 0.5f), 1f to GlowColor.copy(alpha = 0f), center = c, radius = outer),
        outer, c,
    )
}
