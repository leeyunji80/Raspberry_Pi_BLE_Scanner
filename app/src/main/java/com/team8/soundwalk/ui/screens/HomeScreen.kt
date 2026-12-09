package com.team8.soundwalk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.READY_GENRES
import com.team8.soundwalk.mock.fmtDate
import com.team8.soundwalk.mock.fmtTemp
import com.team8.soundwalk.mock.sensorCover
import com.team8.soundwalk.mock.sensorTrack
import com.team8.soundwalk.mock.walkCover
import com.team8.soundwalk.mock.walkTrack
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.Page
import com.team8.soundwalk.ui.Tab
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.LevelBar
import com.team8.soundwalk.ui.components.Meta
import com.team8.soundwalk.ui.components.PrimaryButton
import com.team8.soundwalk.ui.components.SectionTitle
import com.team8.soundwalk.ui.components.SwChip
import com.team8.soundwalk.ui.theme.Sw
import com.team8.soundwalk.ui.theme.toneColors
import java.time.LocalDate

@Composable
fun HomeScreen(vm: AppViewModel, onStartWalk: () -> Unit) {
    val campus = vm.campus
    val recent = vm.walks.take(6)
    val allWalkTracks = vm.walks.map { campus.walkTrack(it) }
    // 멈췄거나 값이 이상한 센서는 카드에서 뺀다.
    // 1시간 안에 실제로 측정된 서버 값만 카드로 보여 준다(예시 값·오래된 값 제외).
    val cardSensors = if (campus.real) campus.ranked.filter { it.usable } else emptyList()
    val sensorTracks = cardSensors.map { campus.sensorTrack(it, vm.genre) }
    val hero = toneColors(0)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 48.dp, bottom = 180.dp)) {
        item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Sw.Surface2).clickable { vm.push(Page.Settings) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Person, "설정", tint = Sw.Text, modifier = Modifier.size(18.dp)) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    READY_GENRES.forEach { g -> SwChip(g.name, selected = vm.genre == g.id) { vm.setGenreChoice(g.id) } }
                    SwChip("장르 전체", icon = Icons.Filled.ViewModule) { vm.push(Page.Genre) }
                }
            }
        }
        item {
            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(hero.deep).padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(fmtDate(LocalDate.now()), color = Sw.Text2, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            heroText(vm),
                            fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp,
                        )
                        if (vm.yesterdayDiff != null) vm.yesterdayBasis?.let { Text(it, color = Sw.Text2, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                        Text(vm.serverStatus, color = if (vm.serverOk) Sw.Text3 else Sw.Alert, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    Cover(CoverSpec(0, vm.genre, 20261113), Modifier.size(88.dp).clip(RoundedCornerShape(8.dp)))
                }
                Spacer(Modifier.height(16.dp))
                val warmest = campus.warmest
                val coldest = campus.coldest
                if (campus.hasFresh && warmest != null && coldest != null) {
                    Fact("가장 따뜻한 곳", tiedNames(campus, warmest.calibratedTemp), fmtTemp(campus.aroundTemp(warmest.id)), com.team8.soundwalk.mock.fmtMeasuredTemp(warmest.temp))
                    Fact("가장 추운 곳", tiedNames(campus, coldest.calibratedTemp), fmtTemp(campus.aroundTemp(coldest.id)), com.team8.soundwalk.mock.fmtMeasuredTemp(coldest.temp))
                } else {
                    // 예시 값이나 오래된 값을 "지금 온도"처럼 보여 주지 않는다.
                    Text(
                        if (!campus.real) "서버에서 센서 값을 받으면 가장 따뜻한 곳과 추운 곳을 보여 드려요" else "지금 1시간 안에 갱신된 센서가 없어요",
                        color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.padding(vertical = 10.dp),
                    )
                }
                campus.basisText()?.let { Text(it, color = Sw.Text3, fontSize = 12.sp) }
                // 주변 온도를 어떻게 구했는지 밝힌다(기준 기온 + 센서 사이의 차이).
                Text(
                    vm.refTemp?.let { "주변 온도 = 바깥 기온 ${"%.1f".format(it.tempC)}℃(${it.source} ${it.time.substringAfter('T')}) + 센서 사이의 차이" }
                        ?: "바깥 기온을 받지 못해 센서 보정값으로 추정했어요",
                    color = Sw.Text3, fontSize = 12.sp,
                )
                Spacer(Modifier.height(18.dp))
                if (vm.live != null) {
                    PrimaryButton("걷는 중 화면 열기", Modifier.fillMaxWidth(), Icons.Filled.DirectionsWalk) { vm.changePlayerOpen(true) }
                } else {
                    PrimaryButton("걷기 시작", Modifier.fillMaxWidth(), Icons.Filled.PlayArrow, onStartWalk)
                }
            }
        }
        if (recent.isEmpty()) item {
            Text(
                "아직 걷기가 없어요. 걷기 시작을 눌러 첫 번째 곡을 만들어 보세요",
                color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
            )
        }
        if (recent.isNotEmpty()) item { SectionTitle("최근 걷기", Modifier.padding(top = 16.dp)) }
        if (recent.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recent.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { w ->
                            Row(
                                Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(6.dp)).background(Sw.Surface2)
                                    .clickable { vm.play(allWalkTracks, vm.walks.indexOf(w)) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Cover(campus.walkCover(w), Modifier.size(56.dp))
                                Text(w.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, modifier = Modifier.padding(horizontal = 10.dp))
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("지금 캠퍼스 소리", style = androidx.compose.material3.MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text("지도 보기", color = Sw.Text2, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clickable { vm.changeTab(Tab.MAP) })
            }
        }
        if (cardSensors.isEmpty()) item {
            Text(
                if (!campus.real) "서버에서 센서 값을 받는 중이에요" else "지금 1시간 안에 갱신된 센서가 없어요",
                color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
        if (cardSensors.isNotEmpty()) item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(cardSensors.size) { i ->
                    val s = cardSensors[i]
                    Column(Modifier.width(150.dp).clip(RoundedCornerShape(10.dp)).clickable { vm.play(sensorTracks, i) }) {
                        Cover(sensorCover(campus, s.id, vm.genre), Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)))
                        Spacer(Modifier.height(8.dp))
                        Text(s.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                        // 카드 폭이 좁아 한 줄에 넣으면 CO2 값이 잘린다 → 온도와 CO2 를 두 줄로
                        // 주변 실제 기온(환산)과 센서가 잰 값을 함께 보여 준다.
                        Text(com.team8.soundwalk.mock.fmtAroundTemp(campus.aroundTemp(s.id)), color = Sw.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(com.team8.soundwalk.mock.fmtMeasuredTemp(s.temp), color = Sw.Text3, fontSize = 11.sp, maxLines = 1)
                        s.co2Text?.let { Text(it, color = Sw.Text2, fontSize = 12.sp, maxLines = 1) }
                        s.measuredAtMs?.let { at ->
                            val t = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.of("Asia/Seoul")).toLocalTime()
                            Text("%02d:%02d 측정".format(t.hour, t.minute), color = Sw.Text3, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        item {
            val heardCount = vm.heard.size
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                    .background(Sw.Accent).clickable { vm.changeWrappedOpen(true) }.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("캠퍼스 랩드", color = Sw.OnAccent, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                    Text("한 학기 걷기를 모아 봤어요",color = Sw.OnAccent.copy(alpha = .74f), fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    Row {
                        Text("들어 본 센서", color = Sw.OnAccent.copy(alpha = .74f), fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text("$heardCount / ${campus.sensors.size}", color = Sw.OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    LevelBar(heardCount / campus.sensors.size.toFloat(), color = Sw.OnAccent, track = Sw.OnAccent.copy(alpha = .2f))
                }
                Icon(Icons.Filled.ChevronRight, null, tint = Sw.OnAccent, modifier = Modifier.padding(start = 12.dp).size(22.dp))
            }
        }
    }
}

@Composable
private fun Fact(label: String, place: String, temp: String, measured: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(place, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) {
            // 위: 주변 실제 기온(환산), 아래: 센서가 잰 값
            Text(temp, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            if (measured != null) Text(measured, color = Sw.Text3, fontSize = 11.sp)
        }
    }
}

/** 오늘 캠퍼스 요약(HM-1): 어제 같은 시각과 비교한다. 이력이 부족하면 지금 평균을 보여 준다. */
private fun heroText(vm: AppViewModel): String {
    val c = vm.campus
    if (!c.real) return "캠퍼스 센서 값을\n불러오는 중이에요"
    val d = vm.yesterdayDiff
    return when {
        d == null && !c.hasFresh -> c.refTemp?.let { "외부 기준 기온\n${fmtTemp(it)}" }
            ?: "비교 가능한 최신 온도 데이터 없음"
        d == null -> "지금 캠퍼스 평균\n${fmtTemp(c.aroundAverage)}예요"
        kotlin.math.abs(d) < 0.05f -> "오늘 캠퍼스는\n어제와 비슷해요"
        d < 0 -> "오늘 캠퍼스는\n어제보다 ${"%.1f".format(-d)}℃ 추워요"
        else -> "오늘 캠퍼스는\n어제보다 ${"%.1f".format(d)}℃ 따뜻해요"
    }
}

/** 가장 따뜻한/추운 곳이 동률이면 이름 오름차순으로 최대 3곳, 나머지는 "외 N곳"(HM-2). */
private fun tiedNames(c: com.team8.soundwalk.mock.Campus, temp: Float): String {
    val names = c.sensors.filter { it.usable && it.calibratedTemp == temp }.map { it.name }.sorted()
    if (names.isEmpty()) return "-"
    return names.take(3).joinToString(", ") + if (names.size > 3) " 외 ${names.size - 3}곳" else ""
}
