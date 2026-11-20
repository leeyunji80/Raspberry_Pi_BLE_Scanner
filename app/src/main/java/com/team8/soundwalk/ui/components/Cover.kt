package com.team8.soundwalk.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.ui.theme.WRAPPED_TONE
import com.team8.soundwalk.ui.theme.toneColors
import kotlin.math.PI
import kotlin.math.sin

/** 프로토타입의 mulberry32 와 같은 시드 기반 난수. 같은 시드면 항상 같은 그림이 나온다. */
class SeededRng(seed: Int) {
    private var t = if (seed == 0) 1 else seed

    fun next(): Float {
        t += 0x6D2B79F5
        var e = (t xor (t ushr 15)) * (1 or t)
        e = (e + (e xor (e ushr 7)) * (61 or e)) xor e
        return ((e xor (e ushr 14)).toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
    }
}

/**
 * 장르·온도 구간·시드로 만드는 생성형 커버 아트(100×100 좌표계).
 * 장르마다 그림이 다르고(발라드=해와 물결, 힙합=막대, 재즈=동심원, 팝=격자, 인디=선) 색은 온도 구간을 따른다.
 */
@Composable
fun Cover(spec: CoverSpec, modifier: Modifier = Modifier) {
    val c = toneColors(spec.tone)
    Canvas(modifier.aspectRatio(1f)) {
        val s = size.width / 100f
        drawRect(c.bg, size = size)
        val r = SeededRng(spec.seed)
        if (spec.tone == WRAPPED_TONE) wrapped(s, c.b, c.bg) else when (spec.genre) {
            "ballad" -> ballad(s, r, c.a, c.b)
            "hiphop" -> hiphop(s, r, c.a, c.b)
            "jazz" -> jazz(s, r, c.a, c.b, c.bg)
            "pop" -> pop(s, r, c.a, c.b)
            else -> indie(s, r, c.a, c.b)
        }
    }
}

private fun DrawScope.ballad(s: Float, r: SeededRng, a: Color, b: Color) {
    val sunX = 26 + r.next() * 48
    val sunY = 22 + r.next() * 8
    val waves = (0..2).map { i ->
        val base = 46 + i * 17
        val amp = 5 + r.next() * 5
        val phase = r.next() * 6
        val freq = 0.8f + r.next() * 0.8f
        Triple(i, Path().apply {
            moveTo(0f, 100f * s)
            var x = 0
            while (x <= 100) {
                lineTo(x * s, (base + amp * sin(phase + x / 100f * 2 * PI.toFloat() * freq)) * s)
                x += 5
            }
            lineTo(100f * s, 100f * s)
            close()
        }, i)
    }
    drawCircle(a, radius = (10 + r.next() * 4) * s, center = Offset(sunX * s, sunY * s))
    waves.forEach { (i, path, _) ->
        drawPath(path, if (i == 1) b else a, alpha = if (i == 0) 0.55f else 1f)
    }
}

private fun DrawScope.hiphop(s: Float, r: SeededRng, a: Color, b: Color) {
    val cx = 30 + r.next() * 40
    val cy = 34 + r.next() * 8
    val hi = (r.next() * 7).toInt()
    val bars = (0 until 7).map { 18 + r.next() * 52 }
    drawCircle(b, radius = 25 * s, center = Offset(cx * s, cy * s))
    bars.forEachIndexed { i, h ->
        drawRect(
            if (i == hi) Color.White else a,
            topLeft = Offset((6.5f + i * 13) * s, (100 - h) * s),
            size = Size(9 * s, h * s),
        )
    }
}

private fun DrawScope.jazz(s: Float, r: SeededRng, a: Color, b: Color, bg: Color) {
    val corner = (r.next() * 4).toInt()
    val ox = if (corner % 2 == 0) 0f else 100f
    val oy = if (corner < 2) 100f else 0f
    listOf(96f to a, 74f to bg, 52f to b, 28f to a).forEach { (rad, col) ->
        drawCircle(col, radius = rad * s, center = Offset(ox * s, oy * s))
    }
    val dx = 100 - ox + if (ox == 0f) -20 else 20
    val dy = 100 - oy + if (oy == 0f) -20 else 20
    drawCircle(Color.White, radius = (9 + r.next() * 4) * s, center = Offset(dx * s, dy * s))
}

private fun DrawScope.pop(s: Float, r: SeededRng, a: Color, b: Color) {
    for (n in 0 until 4) for (m in 0 until 4) {
        val size = 6 + r.next() * 5
        val col = if ((n + m) % 2 == 0) a else b
        val cx = (12.5f + n * 25) * s
        val cy = (12.5f + m * 25) * s
        if (r.next() > 0.7f) {
            drawRect(col, Offset(cx - size * s, cy - size * s), Size(size * 2 * s, size * 2 * s))
        } else {
            drawCircle(col, size * s, Offset(cx, cy))
        }
    }
}

private fun DrawScope.indie(s: Float, r: SeededRng, a: Color, b: Color) {
    val lines = (0 until 6).map { i -> Triple(i, 10 + r.next() * 22, 90 - r.next() * 22) }
    val cx = 42 + r.next() * 16
    drawCircle(a, radius = 20 * s, center = Offset(cx * s, 36 * s), style = Stroke(3 * s))
    lines.forEach { (i, x1, x2) ->
        val y = (62 + i * 6) * s
        drawLine(if (i % 3 == 2) b else a, Offset(x1 * s, y), Offset(x2 * s, y), 3 * s, StrokeCap.Round)
    }
}

private fun DrawScope.wrapped(s: Float, ink: Color, bg: Color) {
    listOf(44f, 31f, 18f).forEach {
        drawCircle(ink, radius = it * s, center = Offset(50 * s, 50 * s), style = Stroke(7 * s))
    }
    drawCircle(ink, radius = 6 * s, center = Offset(50 * s, 50 * s))
}
