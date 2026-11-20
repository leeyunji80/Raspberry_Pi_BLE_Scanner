package com.team8.soundwalk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.WALK_PATH
import com.team8.soundwalk.mock.fmtClock
import com.team8.soundwalk.mock.fmtTemp
import com.team8.soundwalk.mock.genreName
import com.team8.soundwalk.mock.meanings
import com.team8.soundwalk.mock.positionOnPath
import com.team8.soundwalk.mock.sensorCover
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

/** 전체 화면 플레이어. 걷는 중이면 걷기 화면, 아니면 30초 요약·센서 소리 재생 화면. */
@Composable
fun PlayerScreen(vm: AppViewModel) {
    val live = vm.live
    if (live != null) WalkingPlayer(vm) else TrackPlayer(vm)
}

@Composable
private fun WalkingPlayer(vm: AppViewModel) {
    val live = vm.live ?: return
    val campus = vm.campus
    val nearestId = live.nearest ?: WALK_PATH.first()
    val nearest = campus.sensor(nearestId)
    val tone = toneColors(campus.tone(nearestId))
    val cover: CoverSpec = sensorCover(campus, nearestId, vm.genre)
    val level = live.levels.firstOrNull { it.first == nearestId }?.second ?: 0f
    val silent = live.levels.all { it.second < .05f }

    Box(Modifier.fillMaxSize().background(Sw.Bg)) {
        Box(Modifier.fillMaxWidth().height(420.dp).background(Brush.verticalGradient(listOf(tone.top, Sw.Bg))))
        Column(Modifier.fillMaxSize().padding(top = 40.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SwIconButton(Icons.Filled.KeyboardArrowDown, "플레이어 접기", { vm.changePlayerOpen(false) }, size = 28.dp)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (live.real) "걷는 중 · 실제 센서" else "걷는 중 · 데모", color = Sw.Text2, fontSize = 12.sp)
                    Text(fmtClock(live.elapsed), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Box(Modifier.size(44.dp))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Cover(cover, Modifier.padding(horizontal = 56.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)))
            Column(Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                Text(
                    if (silent) "가까운 센서가 없어요" else nearest.name,
                    fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    if (silent) "도서관 뒤쪽 길로 가 보세요. 그동안 캠퍼스 평균 소리를 들려 드려요" else "${fmtTemp(nearest.temp)}  ·  ${campus.place(nearestId)}",
                    color = Sw.Text2, fontSize = 14.sp,
                )
                Spacer(Modifier.height(10.dp))
                LevelBar(level, Modifier.fillMaxWidth(), height = 6.dp)
            }
            Text("지나가는 센서", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 24.dp))
            Column(Modifier.padding(horizontal = 24.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                live.levels.forEach { (id, lv) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(campus.sensor(id).name, fontSize = 13.sp, color = if (id == nearestId) Sw.Text else Sw.Text2, modifier = Modifier.weight(1.2f))
                        LevelBar(lv, Modifier.weight(2f), color = if (id == nearestId) Sw.Accent else Sw.Line3)
                    }
                }
            }
            Text("이 소리의 뜻", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                campus.meanings(nearestId, vm.genre).forEach { m ->
                    Row {
                        Text(m.sound, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(m.reason, color = Sw.Text2, fontSize = 12.sp)
                    }
                }
            }
            Box(Modifier.padding(horizontal = 24.dp, vertical = 18.dp).clip(RoundedCornerShape(20.dp)).background(Sw.Surface).padding(10.dp)) {
                CampusMap(campus, vm.heard, path = null, me = if (live.real) null else campus.positionOnPath(live.dist))
            }
            }
            Row(Modifier.fillMaxWidth().background(Sw.Bg).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                OutlineButton("장르 ${genreName(vm.genre)}", icon = Icons.Filled.SwapHoriz) { vm.openSheet(Sheet.GenreChoice(null)) }
                RoundButton(
                    if (live.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    if (live.paused) "계속 걷기" else "일시정지", vm::toggleWalkPause,
                    container = Sw.Accent, content = Sw.OnAccent, size = 64.dp, iconSize = 30.dp,
                )
                RoundButton(Icons.Filled.Stop, "걷기 끝내기", vm::endWalk, container = Sw.Surface2, content = Sw.Text, size = 52.dp)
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
    Box(Modifier.fillMaxSize().background(Sw.Bg)) {
        Box(Modifier.fillMaxWidth().height(460.dp).background(Brush.verticalGradient(listOf(tone.top, Sw.Bg))))
        Column(Modifier.fillMaxSize().padding(top = 40.dp)) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SwIconButton(Icons.Filled.KeyboardArrowDown, "플레이어 접기", { vm.changePlayerOpen(false) }, size = 28.dp)
                Text(t.context, modifier = Modifier.weight(1f), color = Sw.Text2, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Box(Modifier.size(44.dp))
            }
            Cover(t.cover, Modifier.padding(horizontal = 40.dp, vertical = 12.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)))
            Column(Modifier.padding(horizontal = 28.dp, vertical = 12.dp)) {
                Text(t.title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
                Text(t.subtitle, color = Sw.Text2, fontSize = 14.sp)
            }
            Column(Modifier.padding(horizontal = 20.dp)) {
                Slider(
                    value = p.position.coerceIn(0f, t.duration.toFloat()), onValueChange = vm::seek, valueRange = 0f..t.duration.toFloat(),
                    colors = SliderDefaults.colors(thumbColor = Sw.Text, activeTrackColor = Sw.Text, inactiveTrackColor = Sw.Surface3),
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    Text(fmtClock(p.position), color = Sw.Text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(fmtClock(t.duration.toFloat()), color = Sw.Text2, fontSize = 12.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                SwIconButton(Icons.Filled.SkipPrevious, "이전", vm::prev, size = 32.dp)
                RoundButton(if (p.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (p.playing) "일시정지" else "재생", vm::toggle, size = 64.dp, iconSize = 32.dp)
                SwIconButton(Icons.Filled.SkipNext, "다음", vm::next, size = 32.dp)
            }
            if (t.walkId != null) {
                OutlineButton("다른 장르로 다시 듣기", Modifier.padding(horizontal = 28.dp).fillMaxWidth(), Icons.Filled.SwapHoriz) {
                    vm.openSheet(Sheet.GenreChoice(t.walkId))
                }
            }
        }
    }
}
