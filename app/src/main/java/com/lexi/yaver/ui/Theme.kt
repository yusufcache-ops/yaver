package com.lexi.yaver.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lexi.yaver.R

/** Claude Design · Yaver devir notundaki renkler (yalnız açık tema). */
object Y {
    val Bg = Color(0xFFE4E7EB)        // uygulama arkası
    val Surface = Color(0xFFF3F4F6)   // panel, tam ekran sayfalar
    val Card = Color(0xFFFFFFFF)      // kart, Yaver balonu, yuvarlak düğme
    val UserBubble = Color(0xFFDADEE4)
    val Line = Color(0xFFD3D7DD)      // kart kenarı, satır ayırıcı
    val LineDark = Color(0xFFB9BFC8)  // düğme kenarı, tutamaç
    val Ink = Color(0xFF16181C)
    val Ink2 = Color(0xFF454B55)
    val Faint = Color(0xFF5A616C)
    val Gold = Color(0xFFF2B23A)      // etkin düğme dolgusu
    val GoldLine = Color(0xFFE0A526)  // ince ışık çizgisi, etkin sekme
    val GoldDark = Color(0xFF8A5A00)  // altın renkli yazı ve ikon
    val GoldEdge = Color(0xFFB87400)  // altın düğmenin kenarı
    val Error = Color(0xFFB3261E)

    /** Geçişlerin ortak eğrisi. */
    val Ease = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

    val Chakra = FontFamily(
        Font(R.font.chakra_petch_medium, FontWeight.Medium),
        Font(R.font.chakra_petch_semibold, FontWeight.SemiBold),
    )
    val Plex = FontFamily(
        Font(R.font.plex_regular, FontWeight.Normal),
        Font(R.font.plex_medium, FontWeight.Medium),
    )

    val Brand = TextStyle(fontFamily = Chakra, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = 0.40.em, color = Ink)
    val PanelTitle = TextStyle(fontFamily = Chakra, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 20.sp, letterSpacing = 0.32.em, color = Ink)
    val Tab = PanelTitle.copy(letterSpacing = 0.20.em)
    val Label = TextStyle(fontFamily = Chakra, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.18.em, color = Ink2)
    val CardTitle = TextStyle(fontFamily = Chakra, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = 0.02.em, color = Ink)
    val Big = TextStyle(fontFamily = Chakra, fontWeight = FontWeight.Medium, fontSize = 40.sp, lineHeight = 44.sp, color = Ink)
    val Button = TextStyle(fontFamily = Chakra, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 0.06.em, color = Ink)
    val Time = TextStyle(fontFamily = Chakra, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 22.sp, color = Faint)
    val Body = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp, color = Ink)
    val Helper = TextStyle(fontFamily = Plex, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp, color = Faint)
}
