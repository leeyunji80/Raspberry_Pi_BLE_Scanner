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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.READY_GENRES
import com.team8.soundwalk.mock.fmtTemp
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
    Text(w.title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 4.dp))
    Item(if (w.saved) "저장한 걷기에서 빼기" else "저장한 걷기에 담기") { vm.toggleSaved(id); vm.closeSheet() }
    Item("다른 장르로 다시 듣기") { vm.openSheet(Sheet.GenreChoice(id)) }
    Item("삭제") { vm.closeSheet(); vm.deleteWalk(id) }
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
                vm.showSnack("${g.name}로 다시 들려 드려요")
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
            Text(listOfNotNull(fmtTemp(s.temp), s.humText, if (s.co2 >= 0) "CO₂ ${s.co2}ppm" else null).joinToString("  ·  "), color = Sw.Text2, fontSize = 14.sp)
            Text(campus.place(id), color = Sw.Text2, fontSize = 13.sp)
        }
    }
    Spacer(Modifier.height(12.dp))
    Sparkline(campus.history(id))
    Spacer(Modifier.height(8.dp))
    Text("${genreName(vm.genre)}로는 이렇게 들려요", fontWeight = FontWeight.Bold, fontSize = 15.sp)
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        campus.meanings(id, vm.genre).forEach { m ->
            Row {
                Text(m.sound, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(m.reason, color = Sw.Text2, fontSize = 12.sp)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    PrimaryButton("이 센서 소리 듣기", Modifier.fillMaxWidth(), Icons.Filled.PlayArrow) {
        vm.closeSheet()
        vm.play(listOf(campus.sensorTrack(s, vm.genre)))
        if (vm.live == null) vm.changePlayerOpen(true)
    }
}
