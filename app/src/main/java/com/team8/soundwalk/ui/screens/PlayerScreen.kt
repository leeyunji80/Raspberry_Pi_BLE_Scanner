package com.team8.soundwalk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VoiceOverOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.Meaning
import com.team8.soundwalk.mock.fmtClock
import com.team8.soundwalk.mock.fmtAroundTemp
import com.team8.soundwalk.mock.fmtSensorTemp
import com.team8.soundwalk.mock.genreName
import com.team8.soundwalk.mock.meanings
import com.team8.soundwalk.mock.sensorCover
import com.team8.soundwalk.preprocess.SensorCalibration
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.Sheet
import com.team8.soundwalk.ui.components.CampusMap
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.LevelBar
import com.team8.soundwalk.ui.components.OutlineButton
import com.team8.soundwalk.ui.components.RoundButton
import com.team8.soundwalk.ui.components.SwIconButton
import com.team8.soundwalk.ui.theme.Sw
import com.team8.soundwalk.ui.theme.toneColors

/** 전체 화면 플레이어. 걷는 중이면 걷는 중 화면(SC-04), 아니면 다시 듣기 화면(SC-06). */
@Composable
fun PlayerScreen(vm: AppViewModel) {
    if (vm.live != null) WalkingPlayer(vm) else TrackPlayer(vm)
}

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Sw.Surface).padding(16.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
        content()
    }
}

@Composable
private fun MeaningRows(list: List<Meaning>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { m ->
            Row(Modifier.semantics(mergeDescendants = true) {}) {
                Text(m.sound, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(m.reason, color = Sw.Text2, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WalkingMetric(label: String, value: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).background(Sw.Surface2).padding(12.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, color = Sw.Text2, fontSize = 12.sp)
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

private fun ago(ms: Long): String {
    val s = ms / 1000
    return when {
        s < 60 -> "${s}초 전"
        s < 3600 -> "${s / 60}분 전"
        else -> "${s / 3600}시간 전"
    }
}

@Composable
private fun WalkingPlayer(vm: AppViewModel) {
    val live = vm.live ?: return
    val campus = vm.campus
    val zoneId = live.zone
    val zone = zoneId?.let { campus.sensor(it) }
    val audible = live.levels.filter { it.second > 0.02f }.sortedByDescending { it.second }
    val nearbyPair = audible.filter { (_, level) -> level >= 0.40f }.take(2).takeIf {
        live.nearest != null && it.size == 2 && it.any { (id, _) -> id == zoneId }
    }
    val areaTitle = nearbyPair?.sortedBy { it.first }
        ?.let { (first, second) ->
            val firstName = campus.sensor(first.first).name
            val lastChar = firstName.lastOrNull()
            val particle = if (lastChar != null && lastChar in '가'..'힣' && (lastChar - '가') % 28 != 0) "과" else "와"
            "$firstName$particle ${campus.sensor(second.first).name} 사이"
        }
        ?: zone?.name
    val tone = toneColors(zoneId?.let { campus.tone(it) } ?: 0)
    val now = System.currentTimeMillis()

    Box(Modifier.fillMaxSize().background(Sw.Bg)) {
        Box(Modifier.fillMaxWidth().height(420.dp).background(Brush.verticalGradient(listOf(tone.top, Sw.Bg))))
        Column(Modifier.fillMaxSize().padding(top = 40.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SwIconButton(Icons.Filled.KeyboardArrowDown, "걷는 중 화면 내리기", { vm.changePlayerOpen(false) }, size = 28.dp)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (live.paused) "잠시 멈춤" else "걷는 중",
                        color = Sw.Text2, fontSize = 12.sp,
                    )
                    Text(fmtClock(live.elapsed), fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.semantics { contentDescription = "걸은 시간 ${fmtClock(live.elapsed)}" })
                }
                // 음성 안내 켜고 끄기(AC-2)
                SwIconButton(
                    if (vm.voice) Icons.Filled.RecordVoiceOver else Icons.Filled.VoiceOverOff,
                    if (vm.voice) "음성 안내 끄기" else "음성 안내 켜기", vm::toggleVoiceFromWalk,
                    tint = if (vm.voice) Sw.Accent else Sw.Text2,
                )
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(
                        sensorCover(campus, zoneId ?: campus.ranked.first().id, vm.genre),
                        Modifier.size(112.dp).clip(RoundedCornerShape(10.dp)),
                    )
                    Column(
                        Modifier.weight(1f).padding(start = 16.dp)
                            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (zone != null) Text("현재 구역", color = Sw.Text2, fontSize = 13.sp)
                        Text(
                            areaTitle ?: "주변 센서를 찾는 중",
                            fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (live.nearest == null) {
                            Text(
                                live.lastHeardMs?.let { "마지막 신호 ${ago(now - it)}" }
                                    ?: "센서 가까이 가면 소리가 시작돼요",
                                color = Sw.Text2, fontSize = 13.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (zone != null && zoneId != null) {
                    Card("구역 환경") {
                        if (nearbyPair != null) {
                            Text(
                                zone.name,
                                color = Sw.Text2, fontSize = 13.sp,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                WalkingMetric(
                                    "주변 온도",
                                    if (zone.usable) fmtAroundTemp(campus.aroundTemp(zoneId))
                                    else zone.problemText ?: "온도 데이터 없음",
                                    Modifier.weight(1f),
                                )
                                if (zone.co2 >= 0) {
                                    WalkingMetric(
                                        if (zone.co2Kind == "eCO2") "eCO₂ (추정)" else "CO₂",
                                        "${zone.co2} ppm",
                                        Modifier.weight(1f),
                                    )
                                }
                            }

                            val extra = listOfNotNull(
                                zone.humText,
                                zone.aqi?.let { "AQI $it" },
                                zone.tvoc?.let { "TVOC $it ppb" },
                            )
                            if (extra.isNotEmpty()) {
                                Text(extra.joinToString(" · "), color = Sw.Text2, fontSize = 13.sp)
                            }

                            if (zone.usable) {
                                val source = if (live.nearest == zoneId) "방금 수신" else "서버 데이터"
                                Text(
                                    "$source · 캠퍼스 온도 ${campus.rank(zoneId)}위",
                                    color = Sw.Text2, fontSize = 13.sp,
                                )

                                val offset = SensorCalibration.offset(zone.id)
                                val offsetQualifier = if (SensorCalibration.hasVerifiedOffset(zone.id)) "" else " (공통 추정)"
                                Text(
                                    "센서 원값 ${fmtSensorTemp(zone.temp)} · 보정 편차 ${fmtSensorTemp(offset)}$offsetQualifier",
                                    color = Sw.Text2, fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
                // 센서별 소리 크기(WK-4): SG-10 의 소리 크기와 같은 값
                Card("센서별 소리 크기") {
                    if (audible.isEmpty()) Text("지금 들리는 센서가 없어요", color = Sw.Text2, fontSize = 13.sp)
                    audible.take(6).forEach { (id, lv) ->
                        Row(Modifier.padding(vertical = 4.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                            Text(campus.sensor(id).name, fontSize = 13.sp, color = if (id == zoneId) Sw.Text else Sw.Text2, modifier = Modifier.weight(1.3f))
                            LevelBar(lv, Modifier.weight(2f), color = if (id == zoneId) Sw.Accent else Sw.Line3)
                            Text("${(lv * 100).toInt()}%", fontSize = 12.sp, color = Sw.Text2, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
                        }
                    }
                }
                if (zoneId != null) Card("소리의 뜻") { MeaningRows(campus.meanings(zoneId, vm.genre)) }
                Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).background(Sw.Surface).padding(10.dp)) {
                    val gps = vm.myPosition
                    CampusMap(
                        campus, vm.heard, path = null,
                        me = gps?.let { it.x to it.y },
                        levels = live.levels.toMap(), meRadius = gps?.accuracyUnits ?: 0f,
                    )
                }
                Text(
                    "화면을 꺼도 계속 들려요" + (live.speed?.let { "  ·  걷는 속도 ${"%.1f".format(it)}m/s" } ?: ""),
                    color = Sw.Text3, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().background(Sw.Bg).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlineButton(genreName(vm.genre), icon = Icons.Filled.SwapHoriz) { vm.openSheet(Sheet.GenreChoice(null)) }
                RoundButton(
                    if (live.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    if (live.paused) "이어 걷기" else "일시정지", vm::toggleWalkPause,
                    container = Sw.Accent, content = Sw.OnAccent, size = 64.dp, iconSize = 30.dp,
                )
                // 걷기 끝(WK-9, AC-3: 48dp 이상)
                Surface(color = Sw.Surface2, shape = RoundedCornerShape(24.dp), onClick = vm::endWalk, modifier = Modifier.height(52.dp)) {
                    Box(Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                        Text("걷기 끝", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackPlayer(vm: AppViewModel) {
    val p = vm.playback
    val t = p.track
    if (t == null) { vm.changePlayerOpen(false); return }
    val tone = toneColors(t.cover.tone)
    val walk = t.walkId?.let { id -> vm.walks.firstOrNull { it.id == id } }
    val hasNext = p.index < p.queue.size - 1
    Box(Modifier.fillMaxSize().background(Sw.Bg)) {
        Box(Modifier.fillMaxWidth().height(460.dp).background(Brush.verticalGradient(listOf(tone.top, Sw.Bg))))
        Column(Modifier.fillMaxSize().padding(top = 40.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SwIconButton(Icons.Filled.KeyboardArrowDown, "다시 듣기 화면 내리기", { vm.changePlayerOpen(false) }, size = 28.dp)
                // 출처(PL-1): 내 기록 / 사운드 지도 / 장르 / 캠퍼스 랩드
                Text(t.context, modifier = Modifier.weight(1f), color = Sw.Text2, fontSize = 13.sp, textAlign = TextAlign.Center)
                if (walk != null) {
                    SwIconButton(
                        if (walk.saved) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
                        if (walk.saved) "저장한 걷기에서 빼기" else "저장한 걷기에 담기", { vm.toggleSaved(walk.id) },
                        tint = if (walk.saved) Sw.Accent else Sw.Text,
                    )
                } else Box(Modifier.size(48.dp))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Cover(t.cover, Modifier.padding(horizontal = 56.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)))
                Column(Modifier.padding(horizontal = 28.dp, vertical = 8.dp)) {
                    Text(t.title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
                    Text(t.subtitle, color = Sw.Text2, fontSize = 14.sp)
                }
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Slider(
                        value = p.position.coerceIn(0f, t.duration.toFloat()), onValueChange = vm::seek, valueRange = 0f..t.duration.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = Sw.Text, activeTrackColor = Sw.Text, inactiveTrackColor = Sw.Surface3),
                        modifier = Modifier.semantics { contentDescription = "재생 위치" },
                    )
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        Text(fmtClock(p.position), color = Sw.Text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(fmtClock(t.duration.toFloat()), color = Sw.Text2, fontSize = 12.sp)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    SwIconButton(Icons.Filled.SkipPrevious, "이전", vm::prev, size = 32.dp)
                    RoundButton(if (p.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (p.playing) "일시정지" else "재생", vm::toggle, size = 64.dp, iconSize = 32.dp)
                    // 다음 곡이 없으면 누를 수 없다(PL-2)
                    IconButton(onClick = vm::next, enabled = hasNext, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.SkipNext, "다음", tint = if (hasNext) Sw.Text else Sw.Line2, modifier = Modifier.size(32.dp))
                    }
                }
                // 구간별 소리의 뜻(PL-5): 재생 위치에 따라 지난 센서 순서대로 바뀐다
                if (walk != null && walk.sensorIds.isNotEmpty()) {
                    val n = walk.sensorIds.size
                    val idx = (p.position / t.duration * n).toInt().coerceIn(0, n - 1)
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        walk.sensorIds.forEachIndexed { i, _ ->
                            Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (i == idx) Sw.Accent else Sw.Surface3))
                        }
                    }
                    val sid = walk.sensorIds[idx]
                    Card("소리의 뜻  ·  ${idx + 1}. ${vm.campus.sensor(sid).name}") {
                        MeaningRows(vm.campus.meanings(sid, t.genre, tempOverride = walk.passes.getOrNull(idx)?.temp))
                    }
                }
                if (t.walkId != null) {
                    OutlineButton("다른 장르로 다시 듣기", Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth(), Icons.Filled.SwapHoriz) {
                        vm.openSheet(Sheet.GenreChoice(t.walkId))
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
