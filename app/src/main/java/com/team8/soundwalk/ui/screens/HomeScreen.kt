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
    val sensorTracks = campus.sensors.map { campus.sensorTrack(it, vm.genre) }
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
                            if (campus.real) "지금 캠퍼스 평균\n${"%.1f".format(campus.average)}℃예요" else "오늘 캠퍼스는\n어제보다 2℃ 추워요",
                            fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp,
                        )
                        Text(vm.serverStatus, color = if (vm.serverOk) Sw.Text3 else Sw.Alert, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    Cover(CoverSpec(0, vm.genre, 20261113), Modifier.size(88.dp).clip(RoundedCornerShape(8.dp)))
                }
                Spacer(Modifier.height(16.dp))
                Fact("가장 따뜻한 곳", campus.warmest.name, fmtTemp(campus.warmest.temp))
                Fact("가장 추운 곳", campus.coldest.name, fmtTemp(campus.coldest.temp))
                Spacer(Modifier.height(18.dp))
                if (vm.live != null) {
                    PrimaryButton("걷는 중 화면 열기", Modifier.fillMaxWidth(), Icons.Filled.DirectionsWalk) { vm.changePlayerOpen(true) }
                } else {
                    PrimaryButton("걷기 시작", Modifier.fillMaxWidth(), Icons.Filled.PlayArrow, onStartWalk)
                }
            }
        }
        item { SectionTitle("최근 걷기", Modifier.padding(top = 16.dp)) }
        item {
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
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(campus.sensors.size) { i ->
                    val s = campus.sensors[i]
                    Column(Modifier.width(150.dp).clip(RoundedCornerShape(10.dp)).clickable { vm.play(sensorTracks, i) }) {
                        Cover(sensorCover(campus, s.id, vm.genre), Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)))
                        Spacer(Modifier.height(8.dp))
                        Text(s.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                        Meta(listOf(fmtTemp(s.temp), s.humText ?: if (s.co2 >= 0) "CO₂ ${s.co2}" else null), size = 12)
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
                    Text("12월 첫 주에 열려요", color = Sw.OnAccent.copy(alpha = .74f), fontSize = 13.sp)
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
private fun Fact(label: String, place: String, temp: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(place, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(temp, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, modifier = Modifier.padding(start = 12.dp))
    }
}
