package com.team8.soundwalk.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.ui.theme.Sw

/** 장르·필터 칩. 선택되면 흰 바탕에 검은 글씨. */
@Composable
fun SwChip(text: String, selected: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val chosen = selected
    val bg = if (selected) Color.White else Sw.Surface2
    val fg = if (selected) Sw.Ink else Sw.Text
    // 눈에 보이는 크기는 36dp 지만 터치 영역은 48dp 이상으로 둔다(FR-UI-04).
    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        Surface(
            color = bg, shape = CircleShape, onClick = onClick,
            modifier = Modifier.height(36.dp).semantics { role = Role.Button; this.selected = chosen },
        ) {
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(15.dp))
                Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** "a · b · c" 형태의 보조 정보. */
@Composable
fun Meta(items: List<String?>, modifier: Modifier = Modifier, color: Color = Sw.Text2, size: Int = 13) {
    Text(items.filterNotNull().joinToString("  ·  "), color = color, fontSize = size.sp, modifier = modifier, maxLines = 1)
}

@Composable
fun SwIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Sw.Text, size: Dp = 24.dp) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(size))
    }
}

@Composable
fun PageHead(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SwIconButton(Icons.Filled.ChevronLeft, "뒤로", onBack, size = 28.dp)
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(end = 44.dp).semantics { heading() }, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() })
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Surface(color = Sw.Accent, shape = CircleShape, onClick = onClick, modifier = modifier.height(52.dp)) {
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) { Icon(icon, null, tint = Sw.OnAccent, modifier = Modifier.size(20.dp)); Box(Modifier.size(8.dp)) }
            Text(text, color = Sw.OnAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Surface(
        color = Color.Transparent, shape = CircleShape, onClick = onClick,
        border = BorderStroke(1.dp, Sw.Line3), modifier = modifier.height(48.dp),
    ) {
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) { Icon(icon, null, tint = Sw.Text, modifier = Modifier.size(18.dp)); Box(Modifier.size(8.dp)) }
            Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

@Composable
fun WhiteButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Surface(color = Color.White, shape = CircleShape, onClick = onClick, modifier = modifier.height(48.dp)) {
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) { Icon(icon, null, tint = Sw.Ink, modifier = Modifier.size(20.dp)); Box(Modifier.size(8.dp)) }
            Text(text, color = Sw.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

/** 동그란 재생 버튼. */
@Composable
fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, container: Color = Color.White, content: Color = Sw.Ink, size: Dp = 48.dp, iconSize: Dp = 24.dp) {
    Surface(color = container, shape = CircleShape, onClick = onClick, modifier = modifier.size(size).semantics { contentDescription = description }) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = content, modifier = Modifier.size(iconSize)) }
    }
}

/** 가는 진행/크기 막대. */
@Composable
fun LevelBar(progress: Float, modifier: Modifier = Modifier, color: Color = Sw.Accent, track: Color = Sw.Surface3, height: Dp = 4.dp) {
    Box(
        modifier.height(height).clip(CircleShape).background(track)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f); stateDescription = "${(progress.coerceIn(0f, 1f) * 100).toInt()}퍼센트" },
    ) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(height).clip(CircleShape).background(color))
    }
}

@Composable
fun SwSwitch(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = label },
        colors = SwitchDefaults.colors(
            checkedThumbColor = Sw.OnAccent, checkedTrackColor = Sw.Accent,
            uncheckedThumbColor = Color.White, uncheckedTrackColor = Sw.Surface3, uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** 오늘 온도 변화 미니 그래프. */
@Composable
fun Sparkline(values: List<Float>, modifier: Modifier = Modifier, line: Color = Sw.Accent) {
    Canvas(modifier.fillMaxWidth().height(64.dp)) {
        val lo = values.min(); val hi = values.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1f
        val pts = values.mapIndexed { i, v -> Offset(i.toFloat() / (values.size - 1) * size.width, (6 + (1 - (v - lo) / span) * 52).dp.toPx()) }
        val path = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        val area = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(line.copy(alpha = .28f), Color.Transparent)))
        drawPath(path, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(line, 4.dp.toPx(), pts.last().copy(x = pts.last().x - 4.dp.toPx()))
    }
}

@Composable
fun Clickable(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.clickable(onClick = onClick)) { content() }
}

val CardShape = RoundedCornerShape(20.dp)
