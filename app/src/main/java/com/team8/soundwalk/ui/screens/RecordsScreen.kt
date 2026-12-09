package com.team8.soundwalk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.SwapVert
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
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.READY_GENRES
import com.team8.soundwalk.mock.Walk
import com.team8.soundwalk.mock.fmtDate
import com.team8.soundwalk.mock.fmtDuration
import com.team8.soundwalk.mock.genreName
import com.team8.soundwalk.mock.parseDate
import com.team8.soundwalk.mock.walkCover
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.Page
import com.team8.soundwalk.ui.Sheet
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.Meta
import com.team8.soundwalk.ui.components.SwChip
import com.team8.soundwalk.ui.components.SwIconButton
import com.team8.soundwalk.ui.theme.Sw
import java.time.LocalDate

@Composable
fun RecordsScreen(vm: AppViewModel) {
    var mode by remember { mutableStateOf("list") }
    var filter by remember { mutableStateOf("all") }
    var newestFirst by remember { mutableStateOf(true) }
    val walks = vm.walks.filter { filter == "all" || (if (filter == "saved") it.saved else it.genre == filter) }
    val ordered = if (newestFirst) walks else walks.reversed()
    val groups = ordered.groupBy { it.date }.toList()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 48.dp, bottom = 180.dp)) {
        item {
            Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("내 기록", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                SwIconButton(
                    if (mode == "list") Icons.Filled.CalendarMonth else Icons.Filled.FormatListBulleted,
                    if (mode == "list") "달력으로 보기" else "목록으로 보기", { mode = if (mode == "list") "calendar" else "list" },
                )
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SwChip("전체", filter == "all") { filter = "all" }
                SwChip("저장한 걷기", filter == "saved") { filter = "saved" }
                READY_GENRES.forEach { g -> SwChip(g.name, filter == g.id) { filter = g.id } }
            }
        }
        if (mode == "calendar") {
            item { CalendarView(vm, walks) }
        } else {
            item {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clickable { newestFirst = !newestFirst }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SwapVert, null, tint = Sw.Text2, modifier = Modifier.size(16.dp))
                        Text(if (newestFirst) "  최근 순" else "  오래된 순", color = Sw.Text2, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.weight(1f))
                    Text("걷기 ${walks.size}개", color = Sw.Text2, fontSize = 13.sp)
                }
            }
            if (filter == "all") {
                item {
                    Row(Modifier.fillMaxWidth().clickable { vm.changeWrappedOpen(true) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(CoverSpec(6, vm.genre, 7), Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("캠퍼스 랩드", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PushPin, null, tint = Sw.Accent, modifier = Modifier.size(14.dp))
                                Text("  한 학기 걷기를 모아 봤어요", color = Sw.Text2, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            if (groups.isEmpty()) item { Text(if (vm.walks.isEmpty()) "아직 걷기가 없어요. 홈에서 걷기를 시작하면 여기에 기록돼요" else "여기에 맞는 걷기가 없어요", color = Sw.Text2, modifier = Modifier.padding(20.dp)) }
            groups.forEach { (date, list) ->
                item(key = "h$date") { Text(fmtDate(date), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Sw.Text2, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp)) }
                items(list, key = { it.id }) { WalkRow(vm, it) }
            }
        }
    }
}

@Composable
fun WalkRow(vm: AppViewModel, w: Walk) {
    val current = vm.playback.track?.walkId == w.id
    Row(Modifier.fillMaxWidth().clickable { vm.push(Page.WalkDetail(w.id)) }.padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(vm.campus.walkCover(w), Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(w.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (current) Sw.Accent else Sw.Text, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (w.saved) { Icon(Icons.Filled.CheckCircle, "저장한 걷기", tint = Sw.Accent, modifier = Modifier.size(14.dp)); Box(Modifier.size(6.dp)) }
                Meta(listOf(genreName(w.genre), fmtDuration(w.seconds), w.time), size = 13)
            }
        }
        SwIconButton(Icons.Filled.MoreVert, "${w.title} 메뉴", { vm.openSheet(Sheet.WalkMenu(w.id)) }, tint = Sw.Text2)
    }
}

@Composable
private fun CalendarView(vm: AppViewModel, walks: List<Walk>) {
    val start = walks.firstOrNull()?.date?.let(::parseDate) ?: LocalDate.now()
    var month by remember { mutableStateOf(start.withDayOfMonth(1)) }
    var selected by remember { mutableStateOf(start.toString()) }
    val first = month.dayOfWeek.value % 7
    val days = month.lengthOfMonth()
    val cells = List(first) { null } + (1..days).toList()
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SwIconButton(Icons.Filled.ChevronLeft, "이전 달", { month = month.minusMonths(1) })
            Text("${month.year}년 ${month.monthValue}월", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            SwIconButton(Icons.Filled.ChevronRight, "다음 달", { month = month.plusMonths(1) })
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("일", "월", "화", "수", "목", "금", "토").forEach {
                Text(it, color = Sw.Text3, fontSize = 12.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until 7) {
                    val d = week.getOrNull(i)
                    if (d == null) { Box(Modifier.weight(1f).aspectRatio(1f)); continue }
                    val date = month.withDayOfMonth(d).toString()
                    val has = walks.any { it.date == date }
                    val sel = date == selected
                    Column(
                        Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(CircleShape).background(if (sel) Color.White else Color.Transparent)
                            .clickable { selected = date },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("$d", fontSize = 14.sp, color = if (sel) Sw.Ink else Sw.Text, fontWeight = FontWeight.Bold)
                        Box(Modifier.padding(top = 2.dp).size(5.dp).clip(CircleShape).background(if (has) Sw.Accent else Color.Transparent))
                    }
                }
            }
        }
        Text(fmtDate(selected), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Sw.Text2, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
        val day = walks.filter { it.date == selected }
        if (day.isEmpty()) Text("이 날은 걷기 기록이 없어요", color = Sw.Text2, modifier = Modifier.padding(vertical = 12.dp))
        day.forEach { WalkRow(vm, it) }
    }
}
