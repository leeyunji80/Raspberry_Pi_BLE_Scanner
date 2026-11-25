package com.team8.soundwalk.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

/** 프로토타입(CSS 변수)의 색을 그대로 옮긴 팔레트. 앱은 어두운 테마 하나만 쓴다. */
object Sw {
    val Bg = Color(0xFF121212)
    val Surface = Color(0xFF1C1C1C)
    val Surface2 = Color(0xFF2A2A2A)
    val Surface3 = Color(0xFF3A3A3A)
    val Sheet = Color(0xFF242424)
    val Line = Color(0xFF2C2C2C)
    val Line2 = Color(0xFF4D4D4D)
    val Line3 = Color(0xFF8A8A8A)
    val Text = Color.White
    val Text2 = Color(0xFFB3B3B3)
    val Text3 = Color(0xFF969696)
    val Ink = Color(0xFF121212)
    val Accent = Color(0xFFFFC83D)
    val AccentPress = Color(0xFFE6B22E)
    val OnAccent = Color(0xFF121212)
    val Cold = Color(0xFF8AB8FF)
    val Warm = Color(0xFFFF9F73)
    val Alert = Color(0xFFFF7B6B)
    val Scrim = Color(0x9E000000)
}

/** 온도 구간별 색(0 = 가장 차가움 … 5 = 가장 따뜻함). [WRAPPED] 는 랩드 전용. */
data class ToneColors(
    val bg: Color, val a: Color, val b: Color, val on: Color, val deep: Color, val top: Color,
)

const val WRAPPED_TONE = 6

private fun tone(bg: Long, a: Long, b: Long, deep: Long, top: Long, on: Color = Color.White) =
    ToneColors(Color(bg), Color(a), Color(b), on, Color(deep), Color(top))

private val tones = listOf(
    tone(0xFF2347C5, 0xFF9DB6FF, 0xFF0F1F66, 0xFF182656, 0xFF1C327D),
    tone(0xFF1B7FB5, 0xFF9ADCF5, 0xFF0B3A57, 0xFF153B50, 0xFF175374),
    tone(0xFF1E8F7E, 0xFFA4E8D5, 0xFF0C4238, 0xFF17413B, 0xFF195D53),
    tone(0xFFC9972B, 0xFFF7DE9C, 0xFF5C400A, 0xFF58441B, 0xFF806221),
    tone(0xFFDB6A2A, 0xFFFFC59C, 0xFF6B2A08, 0xFF5E331B, 0xFF8B4720),
    tone(0xFFCF3F2F, 0xFFFFB3A6, 0xFF5E120B, 0xFF5A231D, 0xFF832D23),
    tone(0xFFFFC83D, 0xFFFFF3C4, 0xFF121212, 0xFF6C5722, 0xFF8A6C1E, on = Color(0xFF121212)),
)

fun toneColors(tone: Int): ToneColors = tones[tone.coerceIn(0, WRAPPED_TONE)]

private val scheme: ColorScheme = darkColorScheme(
    primary = Sw.Accent,
    onPrimary = Sw.OnAccent,
    background = Sw.Bg,
    onBackground = Sw.Text,
    surface = Sw.Surface,
    onSurface = Sw.Text,
    surfaceVariant = Sw.Surface2,
    onSurfaceVariant = Sw.Text2,
    outline = Sw.Line2,
    error = Sw.Alert,
)

// 프로토타입은 Pretendard. 폰트 파일(res/font)을 넣으면 FontFamily 만 바꾸면 된다.
private val typography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 33.sp),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold),
)

@Composable
/** [largeText] 이면 시스템 글꼴 배율에 앱 글자를 1.125배 더한다(ST-4). */
fun SoundwalkTheme(largeText: Boolean = false, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val density = Density(base.density, base.fontScale * if (largeText) 1.125f else 1f)
    CompositionLocalProvider(LocalDensity provides density) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
