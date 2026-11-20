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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.fmtTemp
import com.team8.soundwalk.mock.soundtrackTrack
import com.team8.soundwalk.mock.walkAverage
import com.team8.soundwalk.mock.wrappedStats
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.SwIconButton
import com.team8.soundwalk.ui.components.WhiteButton
import com.team8.soundwalk.ui.theme.Sw
import com.team8.soundwalk.ui.theme.WRAPPED_TONE
import com.team8.soundwalk.ui.theme.toneColors

/** 캠퍼스 랩드: 한 학기 걷기를 6장의 카드로 보여 준다(옆으로 넘김). */
@Composable
fun WrappedScreen(vm: AppViewModel) {
    val stats = remember(vm.walks, vm.heard) { vm.campus.wrappedStats(vm.walks, vm.heard.size) }
    val pager = rememberPagerState { 6 }
    val tones = listOf(0, 4, 2, 1, 3, WRAPPED_TONE)

    Box(Modifier.fillMaxSize().background(Sw.Bg)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            val c = toneColors(tones[page])
            Box(Modifier.fillMaxSize().background(c.bg).padding(horizontal = 28.dp, vertical = 96.dp)) {
                val on = c.on
                when (page) {
                    0 -> Card(on, "2026 가을 학기", "나의\n캠퍼스 사운드워크", "${stats.count}번 걸으며 캠퍼스의 소리를 모았어요") {
                        Cover(CoverSpec(WRAPPED_TONE, stats.favorite, 99), Modifier.fillMaxWidth(.7f).clip(RoundedCornerShape(10.dp)))
                    }
                    1 -> Card(on, "걸은 시간", "${stats.totalSeconds / 60}분", "${stats.count}번의 걷기, 센서 ${stats.heardCount}곳을 들었어요") {}
                    2 -> Card(on, "가장 많이 들은 센서", stats.top.firstOrNull()?.first?.name ?: "-", "") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            stats.top.forEachIndexed { i, (s, n) -> Text("${i + 1}  ${s.name}  ·  ${n}번", color = on, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                    3 -> Card(on, "가장 추웠던 걷기", stats.coldest?.title ?: "-", stats.coldest?.let { "평균 ${fmtTemp(vm.campus.walkAverage(it))}" } ?: "") {}
                    4 -> Card(on, "장르별 시간", stats.genres.firstOrNull()?.second ?: "-", "") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            stats.genres.forEach { (_, name, sec) -> Text("$name  ·  ${sec / 60}분", color = on, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                    else -> Card(on, "나의 캠퍼스 사운드트랙", "96초", "한 학기의 소리를 한 곡으로 모았어요") {
                        WhiteButton("들어 보기", icon = Icons.Filled.PlayArrow) {
                            vm.play(listOf(soundtrackTrack(stats.favorite)))
                            vm.changeWrappedOpen(false)
                            vm.changePlayerOpen(true)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 44.dp, start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(6) { i ->
                    Box(
                        Modifier.weight(1f).height(3.dp).clip(CircleShape)
                            .background(if (i <= pager.currentPage) Color.White else Color.White.copy(alpha = .3f)),
                    )
                }
            }
            SwIconButton(Icons.Filled.Close, "랩드 닫기", { vm.changeWrappedOpen(false) })
        }
    }
}

@Composable
private fun Card(on: Color, kicker: String, big: String, sub: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Text(kicker, color = on.copy(alpha = .8f), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(big, color = on, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 50.sp)
        if (sub.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Text(sub, color = on.copy(alpha = .85f), fontSize = 16.sp) }
        Spacer(Modifier.height(28.dp))
        content()
    }
}
