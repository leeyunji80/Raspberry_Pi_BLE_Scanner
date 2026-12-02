package com.team8.soundwalk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.fmtTemp
import com.team8.soundwalk.mock.sensorCover
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.Sheet
import com.team8.soundwalk.ui.components.CampusMap
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.LevelBar
import com.team8.soundwalk.ui.components.SectionTitle
import com.team8.soundwalk.ui.components.SwChip
import com.team8.soundwalk.ui.theme.Sw

@Composable
fun MapScreen(vm: AppViewModel) {
    val campus = vm.campus
    var filter by remember { mutableStateOf("all") }
    val visible: (String) -> Boolean = { id -> filter == "all" || (filter == "heard") == (id in vm.heard) }
    val selected = (vm.sheet as? Sheet.SensorInfo)?.id
    val rows = campus.ranked.filter { visible(it.id) }
    // 걷는 중이면 내 위치(GPS, MP-5)를 그린다. 위치를 못 얻으면 점을 숨긴다.
    val gps = vm.myPosition
    val me = if (vm.live != null) gps?.let { it.x to it.y } else null

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 48.dp, bottom = 180.dp)) {
        item { Text("사운드 지도", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SwChip("전체", filter == "all") { filter = "all" }
                SwChip("들어 본 곳", filter == "heard") { filter = "heard" }
                SwChip("못 들어 본 곳", filter == "new") { filter = "new" }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Sw.Surface).padding(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Legend("들어 본 곳", filled = true)
                    Legend("못 들어 본 곳", filled = false)
                    Legend("오래된 데이터", filled = true, dim = true)
                }
                CampusMap(campus, vm.heard, selected = selected, visible = visible, me = me, levels = vm.live?.levels?.toMap().orEmpty(), meRadius = if (vm.live != null) gps?.accuracyUnits ?: 0f else 0f, onSelect = { vm.openSheet(Sheet.SensorInfo(it)) })
            }
        }
        item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("들어 본 센서", color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${vm.heard.size} / ${campus.sensors.size}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Spacer(Modifier.height(8.dp))
            LevelBar(vm.heard.size / campus.sensors.size.toFloat(), Modifier.padding(horizontal = 20.dp).fillMaxWidth(), height = 6.dp)
        }
        item { SectionTitle("지금 따뜻한 순서", Modifier.padding(top = 22.dp)) }
        if (!campus.real) item {
            Text("서버에서 센서 값을 받지 못해 온도를 보여 드릴 수 없어요. ${vm.serverStatus}", color = Sw.Text2, modifier = Modifier.padding(20.dp))
        } else if (!campus.hasFresh) item {
            Text("지금 1시간 안에 갱신된 센서가 없어요. 아래는 마지막으로 받은 값이에요", color = Sw.Text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        if (campus.real && rows.isEmpty()) {
            item { Text("여기에 맞는 센서가 없어요", color = Sw.Text2, modifier = Modifier.padding(20.dp)) }
        }
        items(if (campus.real) rows else emptyList(), key = { it.id }) { s ->
            val isHeard = s.id in vm.heard
            Row(
                Modifier.fillMaxWidth().clickable { vm.openSheet(Sheet.SensorInfo(s.id)) }.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (s.usable) "${campus.rank(s.id)}" else "–", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.size(28.dp))
                Cover(sensorCover(campus, s.id, vm.genre), Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(s.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (isHeard) Sw.Accent else Sw.Line2))
                        Text(
                            if (s.problemText != null) "  ${s.problemText}" else if (isHeard) "  들어 본 센서" else "  아직 못 들은 센서",
                            color = Sw.Text2, fontSize = 12.sp,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (s.usable) fmtTemp(campus.aroundTemp(s.id)) else "–", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                    // 환산한 주변 기온 아래에 센서가 잰 값을 작게 둔다.
                    Text(com.team8.soundwalk.mock.fmtMeasuredTemp(s.temp), color = Sw.Text3, fontSize = 11.sp)
                    if (s.usable && (!campus.real || campus.trends.containsKey(s.id))) Change(s.d1h)
                }
            }
        }
    }
}

@Composable
private fun Legend(text: String, filled: Boolean, dim: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(12.dp).clip(CircleShape)
                .background(if (filled) Sw.Text2.copy(alpha = if (dim) .45f else 1f) else Color.Transparent)
                .border(if (filled) 0.dp else 1.5.dp, Sw.Line3, CircleShape),
        )
        Text("  $text", color = Sw.Text2, fontSize = 12.sp)
    }
}

/** 최근 1시간 변화(▲ 따뜻해짐 / ▼ 차가워짐). */
@Composable
fun Change(d: Float) {
    val (icon, color, text) = when {
        d > .05f -> Triple(Icons.Filled.TrendingUp, Sw.Warm, "%.1f".format(d))
        d < -.05f -> Triple(Icons.Filled.TrendingDown, Sw.Cold, "%.1f".format(-d))
        else -> Triple(Icons.Filled.Remove, Sw.Text2, "0.0")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, "최근 1시간 변화", tint = color, modifier = Modifier.size(14.dp))
        Text(" $text", color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
