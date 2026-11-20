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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.team8.soundwalk.mock.fmtClock
import com.team8.soundwalk.ui.components.Cover
import com.team8.soundwalk.ui.components.LevelBar
import com.team8.soundwalk.ui.components.RoundButton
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
    val permissions = buildList {
        add(Manifest.permission.BLUETOOTH_SCAN)
        add(Manifest.permission.BLUETOOTH_CONNECT)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.BLUETOOTH_SCAN] == true) vm.startWalk(real = true)
        else {
            // 권한을 거부해도 앱은 쓸 수 있다(EX-02). 데모 걷기로 안내한다.
            vm.showSnack("블루투스 권한이 없어 데모 걷기로 시작해요")
            vm.startWalk(real = false)
        }
    }
    val startWalk: () -> Unit = { if (vm.demoMode) vm.startWalk(real = false) else launcher.launch(permissions) }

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
            is Page.WalkDetail -> WalkDetailScreen(vm, page.id)
            null -> when (vm.tab) {
                Tab.HOME -> HomeScreen(vm, startWalk)
                Tab.MAP -> MapScreen(vm)
                Tab.RECORDS -> RecordsScreen(vm)
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).background(Sw.Bg).navigationBarsPadding()) {
            MiniPlayer(vm)
            if (vm.pages.isEmpty()) TabBar(vm)
        }

        vm.snack?.let { (id, text) ->
            LaunchedEffect(id) { kotlinx.coroutines.delay(2600); vm.clearSnack(id) }
            Box(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 150.dp, start = 20.dp, end = 20.dp)
                    .clip(RoundedCornerShape(10.dp)).background(Sw.Text).padding(horizontal = 16.dp, vertical = 12.dp),
            ) { Text(text, color = Sw.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }

        if (vm.playerOpen && (vm.live != null || vm.playback.track != null)) PlayerScreen(vm)
        if (vm.wrappedOpen) WrappedScreen(vm)
        SheetHost(vm)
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
                    Text("걷는 중  ${fmtClock(live.elapsed)}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(live.nearest?.let { vm.campus.sensor(it).name } ?: "가까운 센서를 찾는 중", color = Sw.Text2, fontSize = 12.sp, maxLines = 1)
                }
                RoundButton(if (live.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (live.paused) "계속 걷기" else "일시정지", vm::toggleWalkPause, size = 40.dp, iconSize = 20.dp)
            } else if (t != null) {
                Cover(t.cover, Modifier.size(56.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(t.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    Text(t.subtitle, color = Sw.Text2, fontSize = 12.sp, maxLines = 1)
                }
                RoundButton(if (vm.playback.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (vm.playback.playing) "일시정지" else "재생", vm::toggle, size = 40.dp, iconSize = 20.dp)
            }
            Box(Modifier.size(8.dp))
        }
        if (live == null && t != null) LevelBar(vm.playback.position / t.duration, Modifier.fillMaxWidth(), height = 2.dp)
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
        Modifier.clickable(onClick = onClick).semantics { role = Role.Tab }.padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (selected) Sw.Text else Sw.Text3, modifier = Modifier.size(24.dp))
        Text(label, color = if (selected) Sw.Text else Sw.Text3, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
