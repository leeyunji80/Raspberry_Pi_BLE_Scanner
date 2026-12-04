package com.team8.soundwalk.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.READY_GENRES
import com.team8.soundwalk.mock.fmtTemp
import com.team8.soundwalk.mock.fmtSensorTemp
import com.team8.soundwalk.mock.genreName
import com.team8.soundwalk.mock.meanings
import com.team8.soundwalk.mock.sensorCover
import com.team8.soundwalk.mock.sensorTrack
import com.team8.soundwalk.mock.walkTrack
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.PrimaryButton
import com.team8.soundwalk.ui.components.Sparkline
import com.team8.soundwalk.ui.theme.Sw

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetHost(vm: AppViewModel) {
    val sheet = vm.sheet ?: return
    ModalBottomSheet(
        onDismissRequest = vm::closeSheet,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Sw.Sheet,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            when (sheet) {
                is Sheet.WalkMenu -> WalkMenu(vm, sheet.id)
                is Sheet.GenreChoice -> GenreChoice(vm, sheet.walkId)
                is Sheet.Share -> ShareSheet(vm, sheet)
                is Sheet.SensorInfo -> SensorInfo(vm, sheet.id)
            }
        }
    }
}

@Composable
private fun Item(text: String, onClick: () -> Unit) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 16.dp))
}

@Composable
private fun WalkMenu(vm: AppViewModel, id: String) {
    val w = vm.walks.firstOrNull { it.id == id } ?: return
    var confirm by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Text(w.title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 4.dp))
    if (confirm) {
        Text("이 걷기를 삭제할까요", fontSize = 16.sp, modifier = Modifier.padding(vertical = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            com.team8.soundwalk.ui.components.OutlineButton("취소", Modifier.weight(1f)) { confirm = false }
            PrimaryButton("삭제", Modifier.weight(1f)) { vm.closeSheet(); vm.deleteWalk(id) }
        }
        return
    }
    Item(if (w.saved) "저장한 걷기에서 빼기" else "저장한 걷기에 담기") { vm.toggleSaved(id); vm.closeSheet() }
    Item("다른 장르로 다시 듣기") { vm.openSheet(Sheet.GenreChoice(id)) }
    Item("삭제") { confirm = true }
}

@Composable
private fun GenreChoice(vm: AppViewModel, walkId: String?) {
    Text("장르 고르기", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 4.dp))
    READY_GENRES.forEach { g ->
        Item(g.name + if (walkId == null && g.id == vm.genre) "  ✓" else "") {
            vm.closeSheet()
            if (walkId == null) vm.setGenreChoice(g.id)
            else {
                val w = vm.walks.firstOrNull { it.id == walkId } ?: return@Item
                if (vm.playback.track?.walkId == walkId) vm.swapGenre(g.id) else vm.play(listOf(vm.campus.walkTrack(w, g.id)))
                vm.showSnack("${withRo(g.name)} 다시 들려 드려요")
            }
        }
    }
}

@Composable
private fun ShareSheet(vm: AppViewModel, s: Sheet.Share) {
    val context = LocalContext.current
    Cover(s.cover, Modifier.fillMaxWidth(.5f).clip(RoundedCornerShape(10.dp)))
    Spacer(Modifier.height(14.dp))
    Text(s.title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
    Text(s.meta, color = Sw.Text2, fontSize = 14.sp)
    Spacer(Modifier.height(18.dp))
    PrimaryButton("공유하기", Modifier.fillMaxWidth()) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "${s.title} · ${s.meta} — 캠퍼스 사운드워크")
        }
        context.startActivity(Intent.createChooser(send, "공유"))
        vm.closeSheet()
    }
}

@Composable
private fun SensorInfo(vm: AppViewModel, id: String) {
    val campus = vm.campus
    val s = campus.sensor(id)
    androidx.compose.runtime.LaunchedEffect(id) { vm.loadTrend(id) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Cover(sensorCover(campus, id, vm.genre), Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.padding(start = 14.dp)) {
            Text(s.name, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(s.problemText ?: if (id in vm.heard) "들어 본 센서" else "아직 못 들은 센서", color = Sw.Text2, fontSize = 13.sp)
            if (!s.lat.isNaN()) Text("%.5f, %.5f".format(s.lat, s.lon), color = Sw.Text3, fontSize = 12.sp)
        }
    }
    Spacer(Modifier.height(12.dp))
    Info("측정 시각", s.measuredAtMs?.let { com.team8.soundwalk.mock.fmtMeasured(it) } ?: "알 수 없음")
    Info("주변 온도(바깥 기온 + 센서 차이)", if (s.usable) fmtTemp(campus.aroundTemp(id)) else s.problemText ?: "온도 데이터 없음")
    if (s.usable) Info("센서 측정값", fmtSensorTemp(s.temp) + if (com.team8.soundwalk.preprocess.SensorCalibration.hasVerifiedOffset(s.id))
        " (보정 전, 편차 ${"%.1f".format(com.team8.soundwalk.preprocess.SensorCalibration.offset(s.id))}℃)"
        else " (보정 전, 센서별 보정값이 없어 공통 추정 편차 ${"%.1f".format(com.team8.soundwalk.preprocess.SensorCalibration.DEFAULT_OFFSET)}℃)")
    Info(if (s.co2Kind == "eCO2") "eCO₂ (오픈소스 센서 추정값)" else "CO₂ (실측값)", if (s.co2 >= 0) "${s.co2}ppm" else "데이터 없음")
    Info("온도 순위", if (s.usable) "${campus.rank(id)}위 / ${campus.usableCount}곳 (1시간 안에 갱신된 센서 중)" else "비교 가능한 온도 데이터 없음")
    Info("최근 1시간 온도 변화", if (s.trendKnown) "%+.1f℃".format(s.d1h) else "데이터 부족")
    Info("최근 1시간 CO₂ 변화", s.d1hCo2?.let { "%+dppm".format(it) } ?: "데이터 부족")
    if (s.hum >= 0 || s.aqi != null || s.tvoc != null) {
        Info("습도 · AQI · TVOC (오픈소스 센서)", listOfNotNull(s.humText, s.aqi?.let { "AQI $it" }, s.tvoc?.let { "TVOC ${it}ppb" }).joinToString("  ·  "))
    }
    Spacer(Modifier.height(8.dp))
    Text("오늘 온도", fontWeight = FontWeight.Bold, fontSize = 15.sp)
    val today = campus.history(id).map { com.team8.soundwalk.preprocess.Preprocessor.actualTemp(id, it) }
    if (campus.real && today.toSet().size <= 1) Text("데이터 부족", color = Sw.Text2, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
    else Sparkline(today)
    Spacer(Modifier.height(8.dp))
    Text("${withRo(genreName(vm.genre))}는 이렇게 들려요", fontWeight = FontWeight.Bold, fontSize = 15.sp)
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        campus.meanings(id, vm.genre).forEach { m ->
            Row(Modifier.semantics(mergeDescendants = true) {}) {
                Text(m.sound, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(m.reason, color = Sw.Text2, fontSize = 12.sp, modifier = Modifier.weight(1f))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    // 지금 소리 미리 듣기(MP-7): 온도 순위 순서의 센서 대기열을 이 센서부터 재생하고 시트를 닫는다.
    PrimaryButton("지금 소리 미리 듣기", Modifier.fillMaxWidth(), Icons.Filled.PlayArrow) {
        vm.closeSheet()
        val order = campus.ranked.filter { it.usable }
        val queue = order.map { campus.sensorTrack(it, vm.genre) }
        vm.play(queue, order.indexOfFirst { it.id == id }.coerceAtLeast(0))
    }
}

@Composable
private fun Info(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) {}) {
        Text(label, color = Sw.Text2, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}
