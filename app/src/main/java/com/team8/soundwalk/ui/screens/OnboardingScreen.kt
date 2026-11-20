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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.READY_GENRES
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.OutlineButton
import com.team8.soundwalk.ui.components.PrimaryButton
import com.team8.soundwalk.ui.components.SwChip
import com.team8.soundwalk.ui.components.SwSwitch
import com.team8.soundwalk.ui.theme.Sw

private data class Step(val title: String, val body: String)

private val steps = listOf(
    Step("캠퍼스를 걸으면\n음악이 되어요", "가로등 센서가 재는 온도와 공기가 걷는 길 위에서 소리로 바뀌어요."),
    Step("센서에 가까울수록\n소리가 커져요", "센서 곁을 지나면 그 센서의 소리가 또렷하게 들리고, 멀어지면 사라져요."),
    Step("장르를 골라요", "같은 캠퍼스도 장르에 따라 다른 곡이 돼요. 나중에 언제든 바꿀 수 있어요."),
    Step("블루투스와 위치를\n쓸게요", "가까운 센서를 찾으려면 블루투스와 위치 권한이 필요해요. 위치는 걷는 속도를 재는 데만 쓰고 서버로 보내지 않아요."),
    Step("센서 값을\n서버에 보낼까요?", "내 폰이 들은 센서 값(온도, 이산화탄소)을 학교 서버에 보내 지도를 더 정확하게 만들어요. 이름과 위치는 보내지 않아요. 설정에서 언제든 끌 수 있어요."),
    Step("준비됐어요", "권한을 허용하지 않아도 '데모 걷기'로 먼저 둘러볼 수 있어요."),
)

@Composable
fun OnboardingScreen(vm: AppViewModel) {
    var i by remember { mutableIntStateOf(0) }
    val step = steps[i]
    Column(Modifier.fillMaxSize().background(Sw.Bg).padding(horizontal = 28.dp).navigationBarsPadding().padding(top = 72.dp, bottom = 24.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            repeat(steps.size) { n ->
                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(if (n <= i) Sw.Text else Sw.Surface3))
            }
        }
        Spacer(Modifier.height(32.dp))
        Cover(CoverSpec(i.coerceAtMost(5), READY_GENRES[i % READY_GENRES.size].id, 11 + i), Modifier.fillMaxWidth(.5f).clip(RoundedCornerShape(10.dp)))
        Spacer(Modifier.height(28.dp))
        Text(step.title, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 37.sp)
        Spacer(Modifier.height(12.dp))
        Text(step.body, color = Sw.Text2, fontSize = 16.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(20.dp))
        if (i == 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                READY_GENRES.forEach { g -> SwChip(g.name, selected = vm.genre == g.id) { vm.setGenreChoice(g.id) } }
            }
        }
        if (i == 4) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("센서 값 서버로 보내기", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                SwSwitch(vm.upload, "센서 값 서버로 보내기") { vm.changeUpload(it) }
            }
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton(if (i == steps.lastIndex) "시작하기" else "다음", Modifier.fillMaxWidth()) {
            if (i == steps.lastIndex) vm.finishOnboarding() else i++
        }
        if (i > 0) {
            Spacer(Modifier.height(8.dp))
            OutlineButton("이전", Modifier.fillMaxWidth()) { i-- }
        }
    }
}
