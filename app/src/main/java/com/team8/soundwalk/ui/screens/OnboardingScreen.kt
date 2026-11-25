package com.team8.soundwalk.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.GENRES
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.OutlineButton
import com.team8.soundwalk.ui.components.PrimaryButton
import com.team8.soundwalk.ui.components.SwIconButton
import com.team8.soundwalk.ui.components.SwSwitch
import com.team8.soundwalk.ui.theme.Sw

/** BLE 스캔과 걷는 속도에 필요한 권한(ON-5). Android 12 이상. */
val WALK_PERMISSIONS: Array<String> = buildList {
    add(Manifest.permission.BLUETOOTH_SCAN)
    add(Manifest.permission.BLUETOOTH_CONNECT)
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    if (android.os.Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

/** 알림 권한을 빼고 BLE 걷기에 꼭 필요한 권한이 모두 있는지 */
fun hasWalkPermissions(context: android.content.Context) = WALK_PERMISSIONS
    .filter { it != Manifest.permission.POST_NOTIFICATIONS }
    .all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

fun openAppSettings(context: android.content.Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

private val INTRO = listOf(
    "캠퍼스의 공기를 소리로 들려주는 앱",
    "센서에 가까워지면 그 구역의 소리가 커져요",
    "학기 말에는 캠퍼스 랩드를 받아요",
)

/** 처음 실행(SC-01, ON-1~ON-8): 소개 3장 → 장르 → 소리 규칙 미리 듣기 → 권한 → 음성 안내 */
@Composable
fun OnboardingScreen(vm: AppViewModel) {
    var i by remember { mutableIntStateOf(0) }
    val last = 6
    val context = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf(hasWalkPermissions(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasWalkPermissions(context)
        denied = !granted
        if (granted) i++
    }
    fun finish() { vm.stopPlayback(); vm.finishOnboarding() }

    Column(
        Modifier.fillMaxSize().background(Sw.Bg).navigationBarsPadding().padding(horizontal = 24.dp).padding(top = 44.dp, bottom = 20.dp)
            .pointerInput(i) {
                // 소개 화면은 좌우로 밀어 넘길 수 있다(ON-1)
                var dx = 0f
                detectHorizontalDragGestures(onDragEnd = {
                    if (i <= 2 && dx < -80) i++ else if (i in 1..3 && dx > 80) i--
                    dx = 0f
                }) { _, d -> dx += d }
            },
    ) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (i > 0) SwIconButton(Icons.Filled.ChevronLeft, "이전", { i-- }, size = 28.dp) else Box(Modifier.size(48.dp))
            Box(Modifier.weight(1f))
            // 마지막 단계 전까지 건너뛸 수 있다. 건너뛰면 장르는 기본 장르인 힙합(ON-2).
            if (i < last) Text(
                "건너뛰기", color = Sw.Text2, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.setGenreChoice("hiphop"); finish() }.padding(12.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            repeat(last + 1) { n -> Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(if (n <= i) Sw.Text else Sw.Surface3)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(16.dp))
            when (i) {
                0, 1, 2 -> {
                    Cover(CoverSpec(listOf(1, 4, 6)[i], listOf("ballad", "hiphop", "jazz")[i], 11 + i), Modifier.fillMaxWidth(.6f).clip(RoundedCornerShape(12.dp)))
                    Spacer(Modifier.height(28.dp))
                    Title(INTRO[i])
                }
                3 -> {
                    Title("좋아하는 장르를 골라 주세요")
                    Text("나중에 언제든 바꿀 수 있어요", color = Sw.Text2, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
                    GENRES.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                            pair.forEach { g ->
                                val on = vm.genre == g.id
                                Row(
                                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Sw.Surface)
                                        .border(if (on) 2.dp else 0.dp, if (on) Sw.Accent else Sw.Surface, RoundedCornerShape(14.dp))
                                        .clickable { vm.setGenreChoice(g.id) }.padding(10.dp)
                                        .semantics(mergeDescendants = true) { selected = on; contentDescription = "${g.name}, ${g.inst}" },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Cover(CoverSpec(3, g.id, 5), Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)))
                                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                        Text(g.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        Text(g.inst, color = Sw.Text2, fontSize = 12.sp)
                                    }
                                    if (on) Icon(Icons.Filled.CheckCircle, null, tint = Sw.Accent, modifier = Modifier.size(22.dp))
                                }
                            }
                            if (pair.size == 1) Box(Modifier.weight(1f))
                        }
                    }
                }
                4 -> {
                    Title("이런 소리가 나요")
                    Text(
                        "온도는 주선율의 음역을, CO2/eCO2는 반주의 음색을 바꿔요. 들어 보세요.",
                        color = Sw.Text2, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                    )
                    listOf("warm" to "따뜻한 날", "cold" to "추운 날", "co2low" to "CO2가 낮은 날", "co2high" to "CO2가 높은 날").forEach { (k, label) ->
                        val playing = vm.playback.track?.id == "rule:$k" && vm.playback.playing
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(12.dp)).background(Sw.Surface)
                                .clickable { vm.playRulePreview(k) }.padding(horizontal = 14.dp, vertical = 12.dp)
                                .semantics(mergeDescendants = true) { contentDescription = if (playing) "$label 멈추기" else "$label 소리 듣기" },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Sw.Accent, modifier = Modifier.size(26.dp))
                            Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    Text("CO2 소리는 공기질 경보가 아니라 음악 표현이에요.", color = Sw.Text3, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
                5 -> {
                    Title("블루투스와 위치를 쓸게요")
                    Text(
                        "가까운 센서를 찾고 걷는 속도를 재려면 블루투스와 위치 권한이 필요해요. 위치는 서버로 보내지 않아요.",
                        color = Sw.Text2, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp),
                    )
                    if (denied && !granted) {
                        Spacer(Modifier.height(16.dp))
                        Text("주변 센서와 걷는 속도를 확인하려면 블루투스와 위치 권한이 필요해요", color = Sw.Alert, fontSize = 14.sp)
                        Spacer(Modifier.height(10.dp))
                        OutlineButton("설정 열기", Modifier.fillMaxWidth()) { openAppSettings(context) }
                    }
                    if (granted) Text("권한을 허용했어요", color = Sw.Accent, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
                }
                else -> {
                    Title("음성 안내를 쓸까요?")
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("음성 안내", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        SwSwitch(vm.voice, "음성 안내", vm::changeVoice)
                    }
                    Text("음성 안내를 켜면 모든 화면을 소리로 쓸 수 있어요", color = Sw.Text2, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        when (i) {
            5 -> if (granted) PrimaryButton("다음", Modifier.fillMaxWidth()) { i++ }
                 else PrimaryButton("권한 허용하기", Modifier.fillMaxWidth()) { launcher.launch(WALK_PERMISSIONS) }
            last -> PrimaryButton("시작하기", Modifier.fillMaxWidth()) { finish() }
            else -> PrimaryButton("다음", Modifier.fillMaxWidth()) { vm.stopPlayback(); i++ }
        }
        if (i == 5 && !granted) {
            Spacer(Modifier.height(8.dp))
            OutlineButton("나중에 하기", Modifier.fillMaxWidth()) { i++ }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 36.sp, modifier = Modifier.semantics { heading() })
}
