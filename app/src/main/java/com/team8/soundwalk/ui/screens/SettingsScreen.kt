package com.team8.soundwalk.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.genreName
import com.team8.soundwalk.ui.AppViewModel
import com.team8.soundwalk.ui.Page
import com.team8.soundwalk.ui.components.PageHead
import com.team8.soundwalk.ui.components.SwChip
import com.team8.soundwalk.ui.components.SwSwitch
import com.team8.soundwalk.ui.theme.Sw

@Composable
fun SettingsScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize().background(Sw.Bg).padding(top = 40.dp)) {
        PageHead("설정", vm::pop)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 160.dp)) {
            Group("듣기")
            Setting(Icons.Filled.Album, "장르", onClick = { vm.push(Page.Genre) }) {
                Text(genreName(vm.genre), color = Sw.Text2, fontSize = 14.sp)
                Icon(Icons.Filled.ChevronRight, null, tint = Sw.Text3, modifier = Modifier.size(20.dp))
            }
            Setting(Icons.Filled.VolumeUp, "소리 크기") {
                Slider(
                    value = vm.volume.toFloat(), onValueChange = { vm.changeVolume(it.toInt()) }, valueRange = 0f..100f,
                    modifier = Modifier.width(140.dp),
                    colors = SliderDefaults.colors(thumbColor = Sw.Text, activeTrackColor = Sw.Text, inactiveTrackColor = Sw.Surface3),
                )
                Text("${vm.volume}", fontSize = 14.sp, color = Sw.Text2, modifier = Modifier.width(30.dp))
            }
            Group("접근성")
            Setting(Icons.Filled.RecordVoiceOver, "음성 안내") { SwSwitch(vm.voice, "음성 안내", vm::changeVoice) }
            Hint("새 구역에 들어서면 센서 이름과 순위를 말로 알려 줘요")
            Setting(Icons.Filled.Vibration, "진동 안내") { SwSwitch(vm.haptic, "진동 안내. 가까운 센서가 바뀔 때 진동해요", vm::changeHaptic) }
            Setting(Icons.Filled.TextFields, "큰 글씨") { SwSwitch(vm.large, "큰 글씨", vm::changeLarge) }
            Hint("휴대폰 글꼴 크기에 앱 글자를 1.125배 더 키워요")
            Group("서버")
            Setting(Icons.Filled.CloudUpload, "내가 받은 센서 값 서버로 보내기") { SwSwitch(vm.upload, "센서 값 서버로 보내기", vm::changeUpload) }
            val pending by com.team8.soundwalk.service.WalkState.uploadPending.collectAsState()
            Setting(Icons.Filled.Cloud, "서버 상태") { Text(if (pending > 0) "${vm.serverStatus} · 보내지 못한 값 ${pending}건" else vm.serverStatus, color = if (vm.serverOk) Sw.Text2 else Sw.Alert, fontSize = 12.sp) }
            Setting(Icons.Filled.Sensors, "센서 수신 상태", onClick = { vm.push(Page.Diagnostics) }) {
                Icon(Icons.Filled.ChevronRight, null, tint = Sw.Text3, modifier = Modifier.size(20.dp))
            }
            Group("개발")
            Setting(Icons.Filled.Bluetooth, "데모 걷기 (센서 없이)") { SwSwitch(vm.demoMode, "데모 걷기", vm::changeDemoMode) }
            Group("앱")
            Setting(Icons.Filled.Replay, "처음 화면 다시 보기", onClick = vm::restartOnboarding) {
                Icon(Icons.Filled.ChevronRight, null, tint = Sw.Text3, modifier = Modifier.size(20.dp))
            }
            // 악기 샘플 출처(docs/CREDITS_audio.md). jRhodes 원본은 CC BY 4.0 이라 앱 안에 표기한다.
            Hint("악기 소리: Electric piano samples from jRhodes3d by Jeff Learman (CC BY 4.0). VCSL, VSCO 2 CE, Virtuosity Drums, Swirly Drums, Growlybass, D. Smolken double bass, stargate-sample-pack (CC0).")
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = Sw.Text3, fontSize = 12.sp, modifier = Modifier.padding(start = 58.dp, end = 20.dp, bottom = 4.dp))
}

@Composable
private fun Group(title: String) {
    Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Sw.Text2, modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 6.dp))
}

@Composable
private fun Setting(icon: ImageVector, name: String, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Sw.Text, modifier = Modifier.size(22.dp))
        Text(name, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(start = 16.dp))
        trailing()
    }
}
