package com.team8.soundwalk.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.LABELLED_SENSORS
import com.team8.soundwalk.mock.MAP_H
import com.team8.soundwalk.mock.MAP_W
import com.team8.soundwalk.mock.ROADS
import com.team8.soundwalk.ui.theme.Sw
import com.team8.soundwalk.ui.theme.toneColors
import kotlin.math.hypot

/**
 * 캠퍼스 센서 지도. 센서 핀의 색은 지금 온도 순위, 점선 핀은 아직 못 들은 센서, 흐린 핀은 오래된 데이터.
 * [path] 를 주면 "걸은 길" 모드: 지나간 센서만 번호(1,2,3…)를 달고 선으로 잇는다.
 */
@Composable
fun CampusMap(
    campus: Campus,
    heard: List<String>,
    modifier: Modifier = Modifier,
    selected: String? = null,
    visible: (String) -> Boolean = { true },
    path: List<String>? = null,
    me: Pair<Float, Float>? = null,
    onSelect: ((String) -> Unit)? = null,
    /** 걷는 중 센서별 거리 기반 음량(0..1). 들리는 센서에 고리를 그려 강조한다. */
    levels: Map<String, Float> = emptyMap(),
    /** 내 위치(GPS)의 오차 반경(지도 그림 단위). 0 이면 그리지 않는다(MP-5). */
    meRadius: Float = 0f,
) {
    val measurer = rememberTextMeasurer()
    Canvas(
        modifier.fillMaxWidth().aspectRatio(MAP_W / MAP_H)
            .semantics { contentDescription = "캠퍼스 센서 지도. 센서 ${campus.sensors.size}개. 센서 목록은 아래에서 읽을 수 있어요" }
            .pointerInput(campus, heard, path) {
            if (onSelect == null || path != null) return@pointerInput
            detectTapGestures { tap ->
                val s = size.width / MAP_W
                campus.sensors
                    .filter { visible(it.id) }
                    .minByOrNull { hypot(it.x * s - tap.x, it.y * s - tap.y) }
                    ?.takeIf { hypot(it.x * s - tap.x, it.y * s - tap.y) <= 24 * s }
                    ?.let { onSelect(it.id) }
            }
        },
    ) {
        val s = size.width / MAP_W
        if (!campus.real) ROADS.forEach { pts ->
            val p = Path().apply { pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * s, y * s) else lineTo(x * s, y * s) } }
            drawPath(p, Sw.Surface3, style = Stroke(9 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (path != null && path.size > 1) {
            val p = Path().apply { path.forEachIndexed { i, id -> val c = campus.sensor(id); if (i == 0) moveTo(c.x * s, c.y * s) else lineTo(c.x * s, c.y * s) } }
            drawPath(p, Sw.Text, style = Stroke(3 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        campus.sensors.forEach { sensor ->
            val center = Offset(sensor.x * s, sensor.y * s)
            val tone = toneColors(campus.tone(sensor.id))
            if (path != null) {
                val idx = path.indexOf(sensor.id)
                if (idx < 0) drawCircle(Sw.Line2, 3.5f * s, center) else pin(measurer, center, s, tone.bg, tone.on, "${idx + 1}", filled = true, alpha = 1f)
                return@forEach
            }
            val isHeard = sensor.id in heard
            val alpha = when {
                !visible(sensor.id) -> .12f
                sensor.staleHours > 0 -> .45f
                else -> 1f
            }
            val lv = levels[sensor.id] ?: 0f
            if (lv > 0.02f) drawCircle(Sw.Accent, (14 + 9 * lv) * s, center, alpha = .3f + .7f * lv, style = Stroke(2.5f * s))
            if (selected == sensor.id) drawCircle(Sw.Accent, 16 * s, center, style = Stroke(2 * s))
            pin(measurer, center, s, tone.bg, if (isHeard) tone.on else Sw.Text2, sensor.no, filled = isHeard, alpha = alpha)
        }
        // 이름 라벨은 센서가 모여 있으면 겹치므로, 중요한 것부터 그리고 이미 그린 라벨·핀과 겹치면 건너뛴다.
        if (path == null) {
            val pinRects = campus.sensors.map { Rect(Offset(it.x * s - 12 * s, it.y * s - 12 * s), androidx.compose.ui.geometry.Size(24 * s, 24 * s)) }
            val drawn = ArrayList<Rect>()
            campus.sensors
                .filter { it.id in LABELLED_SENSORS || (levels[it.id] ?: 0f) > 0.02f || it.id == selected }
                .sortedByDescending { if (it.id == selected) 2f else (levels[it.id] ?: 0f) + if (it.id in LABELLED_SENSORS) .01f else 0f }
                .forEach { sensor ->
                    val layout = measurer.measure(sensor.name, TextStyle(color = Sw.Text2, fontSize = (10f * s).toSp(), fontWeight = FontWeight.Medium))
                    val c = Offset(sensor.x * s, sensor.y * s)
                    val w = layout.size.width.toFloat(); val h = layout.size.height.toFloat()
                    // 오른쪽 아래, 오른쪽 위, 왼쪽 아래, 왼쪽 위 순서로 빈 자리를 찾는다.
                    val spots = listOf(Offset(c.x + 14 * s, c.y + 4 * s), Offset(c.x + 14 * s, c.y - 4 * s - h), Offset(c.x - 14 * s - w, c.y + 4 * s), Offset(c.x - 14 * s - w, c.y - 4 * s - h))
                    val spot = spots.firstOrNull { tl ->
                        val r = Rect(tl, androidx.compose.ui.geometry.Size(w, h))
                        r.left >= 0 && r.right <= size.width && r.top >= 0 && r.bottom <= size.height &&
                            drawn.none { it.overlaps(r) } && pinRects.indices.none { i -> campus.sensors[i].id != sensor.id && pinRects[i].overlaps(r) }
                    }
                    if (spot != null) {
                        drawText(layout, topLeft = spot, alpha = if (sensor.staleHours > 0) .45f else 1f)
                        drawn += Rect(spot, androidx.compose.ui.geometry.Size(w, h))
                    }
                }
        }
        if (me != null) {
            val c = Offset(me.first * s, me.second * s)
            if (meRadius > 0f) {
                val r = minOf(meRadius, 70f) * s
                drawCircle(Sw.Text, r, c, alpha = .12f)
                drawCircle(Sw.Text, r, c, alpha = .35f, style = Stroke(1.5f * s))
            }
            drawCircle(Sw.Text, 13 * s, c, alpha = .25f)
            drawCircle(Sw.Bg, 8 * s, c)
            drawCircle(Sw.Text, 6 * s, c)
        }
    }
}

private fun DrawScope.pin(
    measurer: androidx.compose.ui.text.TextMeasurer, c: Offset, s: Float,
    bg: Color, on: Color, label: String, filled: Boolean, alpha: Float,
) {
    if (filled) {
        drawCircle(bg, 11 * s, c, alpha = alpha)
        drawCircle(Sw.Text, 11 * s, c, alpha = alpha, style = Stroke(2 * s))
    } else {
        drawCircle(Sw.Surface, 11 * s, c, alpha = alpha)
        drawCircle(Sw.Line3, 11 * s, c, alpha = alpha, style = Stroke(1.5f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * s, 3 * s))))
    }
    val t = measurer.measure(label, TextStyle(color = on, fontSize = (9f * s).toSp(), fontWeight = FontWeight.Bold))
    drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f), alpha = alpha)
}
