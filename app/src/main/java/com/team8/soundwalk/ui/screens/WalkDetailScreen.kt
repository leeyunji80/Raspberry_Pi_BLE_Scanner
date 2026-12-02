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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.fmtDate
import com.team8.soundwalk.mock.fmtDuration
import com.team8.soundwalk.mock.fmtTemp
import com.team8.soundwalk.mock.genreName
import com.team8.soundwalk.mock.sensorTrack
import com.team8.soundwalk.mock.walkCold
import com.team8.soundwalk.mock.walkCover
import com.team8.soundwalk.mock.walkCalibratedTemp
import com.team8.soundwalk.mock.walkTemp
import com.team8.soundwalk.mock.walkTrack
import com.team8.soundwalk.mock.walkWarm
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.Sheet
import com.team8.soundwalk.ui.components.CampusMap
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.Meta
import com.team8.soundwalk.ui.components.OutlineButton
import com.team8.soundwalk.ui.components.PageHead
import com.team8.soundwalk.ui.components.RoundButton
import com.team8.soundwalk.ui.components.SectionTitle
import com.team8.soundwalk.ui.components.SwIconButton
import com.team8.soundwalk.ui.theme.Sw
import com.team8.soundwalk.ui.theme.toneColors

/** 걷기 결과/상세: 걸은 길, 가장 따뜻한 곳·추운 곳, 지나간 센서, 30초 요약 듣기. */
@Composable
fun WalkDetailScreen(vm: AppViewModel, id: String) {
    val w = vm.walks.firstOrNull { it.id == id }
    if (w == null) {
        Column(Modifier.fillMaxSize().background(Sw.Bg).padding(top = 40.dp)) {
            PageHead("", vm::pop)
            Text("삭제한 걷기예요", color = Sw.Text2, modifier = Modifier.padding(20.dp))
        }
        return
    }
    val campus = vm.campus
    val cover = campus.walkCover(w)
    val tone = toneColors(cover.tone)
    val idx = vm.walks.indexOf(w)
    val other = vm.walks.getOrNull(idx + 1) ?: vm.walks.getOrNull(idx - 1)
    val current = vm.playback.track?.walkId == w.id
    val playing = current && vm.playback.playing
    val sensorTracks = w.sensorIds.map { campus.sensorTrack(campus.sensor(it), w.genre) }

    Box(Modifier.fillMaxSize().background(Sw.Bg)) {
        Box(Modifier.fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(tone.top, Sw.Bg))))
        Column(Modifier.fillMaxSize().padding(top = 40.dp)) {
            PageHead("", vm::pop)
            LazyColumn(contentPadding = PaddingValues(bottom = 180.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.Start) {
                        Cover(cover, Modifier.fillMaxWidth(.62f).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(8.dp)))
                        Spacer(Modifier.height(16.dp))
                        Text(w.title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                        Text("${fmtDate(w.date)} ${w.time}", color = Sw.Text2, fontSize = 14.sp)
                        Meta(listOf(genreName(w.genre), fmtDuration(w.seconds), "센서 ${w.sensorIds.size}곳"), color = Sw.Text2)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SwIconButton(
                                if (w.saved) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                                if (w.saved) "저장한 걷기에서 빼기" else "저장한 걷기에 담기", { vm.toggleSaved(w.id) },
                                tint = if (w.saved) Sw.Accent else Sw.Text, size = 26.dp,
                            )
                            SwIconButton(Icons.Filled.Share, "공유", { vm.openSheet(Sheet.Share(w.title, "${fmtDate(w.date)} ${genreName(w.genre)}", cover)) })
                            SwIconButton(Icons.Filled.MoreVert, "걷기 메뉴", { vm.openSheet(Sheet.WalkMenu(w.id)) })
                            Box(Modifier.weight(1f))
                            if (w.sensorIds.isEmpty()) {
                                // 들은 센서가 없으면 요약 음악을 만들 수 없다(예외 처리: '기록 없음').
                                Text("요약 음악 없음", color = Sw.Text3, fontSize = 13.sp)
                            } else RoundButton(
                                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                if (playing) "일시정지" else "30초 요약 듣기",
                                { if (current) vm.toggle() else vm.play(listOf(campus.walkTrack(w))) },
                                container = Sw.Accent, content = Sw.OnAccent, size = 56.dp, iconSize = 28.dp,
                            )
                        }
                    }
                }
                if (w.sensorIds.size > 1) item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                        val warm = campus.walkWarm(w)
                        val cold = campus.walkCold(w)
                        if (warm != null) campus.walkCalibratedTemp(w, warm)?.let {
                            Fact("가장 따뜻한 곳", campus.sensor(warm).name, fmtTemp(it))
                        }
                        if (cold != null && cold != warm) campus.walkCalibratedTemp(w, cold)?.let {
                            Fact("가장 추운 곳", campus.sensor(cold).name, fmtTemp(it))
                        }
                    }
                }
                item { SectionTitle("걸은 길", Modifier.padding(top = 12.dp)) }
                item {
                    Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Sw.Surface).padding(14.dp)) {
                        CampusMap(campus, vm.heard, path = w.sensorIds)
                    }
                }
                item { SectionTitle("지나간 센서", Modifier.padding(top = 16.dp)) }
                if (w.sensorIds.isEmpty()) item { Text("기록 없음", color = Sw.Text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
                w.sensorIds.forEachIndexed { i, sid ->
                    item(key = "s$sid$i") {
                        val s = campus.sensor(sid)
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.play(sensorTracks, i) }.padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${i + 1}", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.widthIn(min = 28.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                // 통과 당시 CO2/eCO2 와 종류, 통과 시각(WD-5). 오픈소스 센서는 습도를 더한다.
                                val pass = w.passes.getOrNull(i)
                                val co2 = pass?.co2?.let { if (pass.co2Kind == "eCO2") "eCO₂ ${it}ppm(추정)" else "CO₂ ${it}ppm" }
                                val at = pass?.atMs?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { t -> "%02d:%02d 통과".format(t.hour, t.minute) } }
                                val hum = pass?.humidity?.let { "습도 ${it.toInt()}%" }
                                Text(listOfNotNull(co2, hum, at).joinToString("  ·  ").ifEmpty { "기록된 값 없음" }, color = Sw.Text2, fontSize = 12.sp)
                            }
                            Text(campus.walkCalibratedTemp(w, sid)?.let(::fmtTemp) ?: "온도 데이터 없음", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        }
                    }
                }
                if (other != null) item {
                    OutlineButton(
                        "지난 걷기와 비교해 듣기", Modifier.padding(20.dp).fillMaxWidth(), Icons.Filled.SwapHoriz,
                    ) {
                        vm.play(listOf(campus.walkTrack(other), campus.walkTrack(w)))
                        vm.showSnack("${other.title}부터 이어서 들려 드려요")
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, place: String, temp: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(place, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(temp, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, modifier = Modifier.padding(start = 12.dp))
    }
}
