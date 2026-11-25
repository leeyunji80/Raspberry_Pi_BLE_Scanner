package com.team8.soundwalk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.data.CampusMapper
import com.team8.soundwalk.mock.fmtSensorTemp
import com.team8.soundwalk.service.WalkState
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.components.LevelBar
import com.team8.soundwalk.ui.components.PageHead
import com.team8.soundwalk.ui.theme.Sw

/** 센서 수신 상태: 지금 어떤 센서가 어떤 세기로 들리는지, 못 알아본 광고는 없는지. 현장 시험용이다. */
@Composable
fun DiagnosticsScreen(vm: AppViewModel) {
    val running by WalkState.running.collectAsState()
    val snap by WalkState.snapshot.collectAsState()
    val counts by WalkState.adCounts.collectAsState()
    val logs by WalkState.logs.collectAsState()
    val heard = snap?.sensors.orEmpty().sortedByDescending { it.rssi ?: -200f }

    Column(Modifier.fillMaxSize().background(Sw.Bg).padding(top = 40.dp)) {
        PageHead("센서 수신 상태", vm::pop)
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 160.dp)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (running) "BLE 스캔 중" else "스캔하지 않는 중",
                        fontWeight = FontWeight.ExtraBold, fontSize = 20.sp,
                        color = if (running) Sw.Accent else Sw.Text2,
                    )
                    if (running) {
                        val audibleCount = heard.count { it.rssi != null }
                        // 센서 신호가 핵심이다. 전체 BLE 신호는 폰·이어폰 등 센서가 아닌 기기도 세므로 작게, 따로 보여 준다.
                        Text(
                            "센서 신호 ${counts.second}개",
                            fontWeight = FontWeight.ExtraBold, fontSize = 28.sp,
                            color = if (counts.second > 0) Sw.Accent else Sw.Text,
                            modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        Text(
                            if (audibleCount > 0) "지금 들리는 센서 ${audibleCount}대" else "지금 들리는 센서 없음 · 센서 근처(약 50m 안)로 가면 나타나요",
                            fontWeight = FontWeight.Bold, fontSize = 15.sp,
                        )
                        Text(
                            "받은 BLE 광고 ${counts.first}개 — 센서 형식(0x181A)이거나 opensrc 이름인 광고만 받아요",
                            color = Sw.Text3, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                        )
                    } else {
                        Text(
                            if (vm.demoMode) "설정에서 '데모 걷기'를 끄고 걷기를 시작하면 실제 센서가 여기에 나타나요"
                            else "걷기를 시작하면 가까운 센서가 여기에 나타나요",
                            color = Sw.Text2, fontSize = 13.sp,
                        )
                    }
                }
            }
            items(heard, key = { it.sensorId }) { st ->
                val campusId = CampusMapper.campusIdOfBle(st.sensorId)
                val name = campusId?.let { vm.campus.sensor(it).name } ?: st.sensorId
                val r = st.reading
                val audible = st.rssi != null
                val desc = buildString {
                    append("$name, ")
                    append(if (audible) "신호 ${"%.0f".format(st.rssi)} dBm, 소리 크기 ${(st.level * 100).toInt()}퍼센트" else "지금은 들리지 않음")
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp).clip(RoundedCornerShape(14.dp)).background(Sw.Surface)
                        .padding(14.dp).semantics(mergeDescendants = true) { contentDescription = desc },
                ) {
                    Row {
                        Text(name, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text(if (audible) "${"%.0f".format(st.rssi)} dBm" else "끊김", color = if (audible) Sw.Text else Sw.Text3, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    Text(
                        listOfNotNull(
                            st.sensorId,
                            r?.tempC?.let { "센서 " + fmtSensorTemp(it) },
                            r?.eco2Ppm?.let { "CO₂ ${it}ppm" },
                            r?.humidity?.let { "습도 ${"%.0f".format(it)}%" },
                            r?.mac,
                        ).joinToString("  ·  "),
                        color = Sw.Text2, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                    )
                    LevelBar(st.level, Modifier.fillMaxWidth(), height = 6.dp)
                }
            }
            item { Text("최근 기록", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 6.dp)) }
            if (logs.isEmpty()) item { Text("아직 기록이 없어요", color = Sw.Text2, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp)) }
            items(logs.take(40)) { Text(it, color = Sw.Text2, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) }
        }
    }
}
