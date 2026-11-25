package com.team8.soundwalk.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.team8.soundwalk.ui.screens.WALK_PERMISSIONS
import com.team8.soundwalk.ui.screens.hasWalkPermissions
import com.team8.soundwalk.ui.screens.openAppSettings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.fmtClock
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.LevelBar
import com.team8.soundwalk.ui.components.RoundButton
import com.team8.soundwalk.ui.screens.DiagnosticsScreen
import com.team8.soundwalk.ui.screens.GenreScreen
import com.team8.soundwalk.ui.screens.HomeScreen
import com.team8.soundwalk.ui.screens.MapScreen
import com.team8.soundwalk.ui.screens.OnboardingScreen
import com.team8.soundwalk.ui.screens.PlayerScreen
import com.team8.soundwalk.ui.screens.RecordsScreen
import com.team8.soundwalk.ui.screens.SettingsScreen
import com.team8.soundwalk.ui.screens.WalkDetailScreen
import com.team8.soundwalk.ui.screens.WrappedScreen
import com.team8.soundwalk.ui.theme.Sw
import com.team8.soundwalk.ui.theme.SoundwalkTheme

@Composable
fun AppRoot(vm: AppViewModel) {
    SoundwalkTheme(largeText = vm.large) {
        // Surface 가 기본 글자색(LocalContentColor)을 흰색으로 정해 준다. 없으면 어두운 배경에 검은 글씨가 된다.
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = Sw.Bg, contentColor = Sw.Text) {
            if (!vm.onboarded) {
                OnboardingScreen(vm)
            } else {
                MainContent(vm)
            }
        }
    }
}

@Composable
private fun MainContent(vm: AppViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var permissionNeeded by remember { mutableStateOf(false) }
    var speakerAsk by remember { mutableStateOf(false) }

    // 이어폰 확인(ON-6): 연결돼 있지 않으면 스피커로 재생할지 묻는다.
    val begin: () -> Unit = {
        if (hasHeadphones(context)) vm.startWalk(real = !vm.demoMode) else speakerAsk = true
    }
    // 권한 확인(ON-5): 거부하면 걷기를 시작하지 않고 설명과 설정 열기 버튼을 보여 준다.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasWalkPermissions(context)) begin() else permissionNeeded = true
    }
    val startWalk: () -> Unit = {
        if (vm.demoMode || hasWalkPermissions(context)) begin() else launcher.launch(WALK_PERMISSIONS)
    }

    BackHandler(enabled = vm.sheet != null || vm.wrappedOpen || vm.playerOpen || vm.pages.isNotEmpty() || vm.tab != Tab.HOME) {
        when {
            vm.sheet != null -> vm.closeSheet()
            vm.wrappedOpen -> vm.changeWrappedOpen(false)
            vm.playerOpen -> vm.changePlayerOpen(false)
            vm.pages.isNotEmpty() -> vm.pop()
            else -> vm.changeTab(Tab.HOME)
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (val page = vm.pages.lastOrNull()) {
            Page.Genre -> GenreScreen(vm)
            Page.Settings -> SettingsScreen(vm)
            Page.Diagnostics -> DiagnosticsScreen(vm)
            is Page.WalkDetail -> WalkDetailScreen(vm, page.id)
            null -> when (vm.tab) {
                Tab.HOME -> HomeScreen(vm, startWalk)
                Tab.MAP -> MapScreen(vm)
                Tab.RECORDS -> RecordsScreen(vm)
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).background(Sw.Bg).navigationBarsPadding()) {
            StatusBanner(vm)
            MiniPlayer(vm)
            if (vm.pages.isEmpty()) TabBar(vm)
        }

        vm.snack?.let { (id, text) ->
            LaunchedEffect(id) { kotlinx.coroutines.delay(4000); vm.clearSnack(id) }
            Box(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 150.dp, start = 20.dp, end = 20.dp)
                    .clip(RoundedCornerShape(10.dp)).background(Sw.Text).padding(horizontal = 16.dp, vertical = 12.dp),
            ) { Text(text, color = Sw.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }

        if (vm.playerOpen && (vm.live != null || vm.playback.track != null)) PlayerScreen(vm)
        if (vm.wrappedOpen) WrappedScreen(vm)
        SheetHost(vm)

        if (permissionNeeded) AlertDialog(
            onDismissRequest = { permissionNeeded = false },
            text = { Text("주변 센서와 걷는 속도를 확인하려면 블루투스와 위치 권한이 필요해요") },
            confirmButton = { TextButton(onClick = { permissionNeeded = false; openAppSettings(context) }) { Text("설정 열기") } },
            dismissButton = { TextButton(onClick = { permissionNeeded = false }) { Text("취소") } },
            containerColor = Sw.Sheet,
        )
        if (speakerAsk) AlertDialog(
            onDismissRequest = { speakerAsk = false },
            text = { Text("이어폰이 연결되지 않았어요. 스피커로 재생할까요?") },
            confirmButton = { TextButton(onClick = { speakerAsk = false; vm.startWalk(real = !vm.demoMode) }) { Text("스피커로 시작") } },
            dismissButton = { TextButton(onClick = { speakerAsk = false }) { Text("취소") } },
            containerColor = Sw.Sheet,
        )
    }
}

@Composable
private fun MiniPlayer(vm: AppViewModel) {
    if (vm.playerOpen) return
    val live = vm.live
    val t = vm.playback.track
    if (live == null && t == null) return
    Column(Modifier.padding(horizontal = 8.dp).clip(RoundedCornerShape(8.dp)).background(Sw.Surface2).clickable { vm.changePlayerOpen(true) }) {
        Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (live != null) {
                Box(Modifier.size(56.dp).background(Sw.Accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.DirectionsWalk, null, tint = Sw.OnAccent)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(live.nearest?.let { vm.campus.sensor(it).name } ?: "주변 센서를 찾는 중", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    Text("${if (live.paused) "잠시 멈춤" else "걷는 중"}  ·  ${com.team8.soundwalk.mock.genreName(vm.genre)}  ·  ${fmtClock(live.elapsed)}", color = Sw.Text2, fontSize = 12.sp, maxLines = 1)
                }
                RoundButton(if (live.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (live.paused) "이어 걷기" else "일시정지", vm::toggleWalkPause, size = 48.dp, iconSize = 22.dp)
            } else if (t != null) {
                Cover(t.cover, Modifier.size(56.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(t.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    Text(t.subtitle, color = Sw.Text2, fontSize = 12.sp, maxLines = 1)
                }
                RoundButton(if (vm.playback.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (vm.playback.playing) "일시정지" else "재생", vm::toggle, size = 48.dp, iconSize = 22.dp)
            }
            Box(Modifier.size(8.dp))
        }
        if (live == null && t != null) LevelBar(vm.playback.position / t.duration, Modifier.fillMaxWidth(), height = 2.dp)
    }
}

/** 블루투스가 꺼져 있으면 알리고 켜는 설정으로 안내한다(EX-01, FR-UI-07). 데모 걷기 중에는 필요 없다. */
@Composable
private fun StatusBanner(vm: AppViewModel) {
    val offline by com.team8.soundwalk.service.WalkState.offline.collectAsState()
    if (offline && vm.upload && vm.live != null) {
        Text(
            "오프라인 - 연결되면 전송해요", fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .background(Sw.Surface2).padding(horizontal = 14.dp, vertical = 12.dp)
                .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        )
    }
    if (vm.demoMode || vm.bluetoothOn) return
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        Modifier.padding(horizontal = 8.dp, vertical = 4.dp).clip(RoundedCornerShape(8.dp)).background(Sw.Alert.copy(alpha = .2f))
            .heightIn(min = 48.dp).padding(start = 14.dp)
            .semantics(mergeDescendants = true) { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("블루투스가 꺼져 있어요. 켜면 가까운 센서 소리가 들려요", fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            "켜기", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Sw.Accent,
            modifier = Modifier.clickable {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.heightIn(min = 48.dp).padding(horizontal = 16.dp).wrapContentHeight(),
        )
    }
}

@Composable
private fun TabBar(vm: AppViewModel) {
    Row(
        Modifier.fillMaxWidth().background(Sw.Bg).height(64.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
    ) {
        TabItem(Icons.Filled.Home, "홈", vm.tab == Tab.HOME) { vm.changeTab(Tab.HOME) }
        TabItem(Icons.Filled.Map, "사운드 지도", vm.tab == Tab.MAP) { vm.changeTab(Tab.MAP) }
        TabItem(Icons.Filled.LibraryMusic, "내 기록", vm.tab == Tab.RECORDS) { vm.changeTab(Tab.RECORDS) }
    }
}

@Composable
private fun TabItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Tab; this.selected = selected; contentDescription = label }
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (selected) Sw.Text else Sw.Text3, modifier = Modifier.size(24.dp))
        Text(label, color = if (selected) Sw.Text else Sw.Text3, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** 유선·블루투스·USB 이어폰이 연결돼 있는지(ON-6) */
private fun hasHeadphones(context: android.content.Context): Boolean {
    val am = context.getSystemService(android.media.AudioManager::class.java) ?: return true
    val types = setOf(
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
        android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
    )
    return am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { it.type in types }
}
