package com.team8.soundwalk.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.team8.soundwalk.R
import com.team8.soundwalk.ble.BleScanner
import com.team8.soundwalk.ble.SensorRegistry
import com.team8.soundwalk.data.BleSensorRepository
import com.team8.soundwalk.data.SnapshotUploader
import com.team8.soundwalk.network.ApiClient
import com.team8.soundwalk.music.LogMusicEngine
import com.team8.soundwalk.music.MusicEngine
import com.team8.soundwalk.music.toLevels
import com.team8.soundwalk.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * 화면을 꺼도 BLE 스캔과 음악 갱신을 유지하는 Foreground Service.
 * 흐름: BleScanner → BleSensorRepository(스냅샷) → [WalkState] 와 [MusicEngine].
 */
class WalkService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var engine: MusicEngine? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopWalk()
            // 알림의 "걷기 끝": 앱이 기록을 저장하고 서비스를 멈춘다(AC-3).
            ACTION_END_WALK -> { WalkState.requestEnd(); stopWalk() }
            else -> startWalk()
        }
        return START_NOT_STICKY
    }

    private fun startWalk() {
        if (job?.isActive == true) {
            WalkState.log("이미 실행 중입니다.")
            return
        }
        if (!hasPermission(Manifest.permission.BLUETOOTH_SCAN)) {
            WalkState.log("블루투스 권한이 없어 시작하지 못했습니다.")
            stopSelf()
            return
        }
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null) {
            WalkState.log("이 기기는 블루투스를 지원하지 않아요.")
            stopSelf()
            return
        }
        if (!adapter.isEnabled) WalkState.log("블루투스가 꺼져 있어요. 켜면 자동으로 센서를 찾기 시작해요.")

        startAsForeground()

        // 소리는 AppViewModel 이 Music(SynthMusicEngine)으로 낸다. 서비스는 BLE 수신·업로드와 프로세스 유지를 맡는다.

        val repo = BleSensorRepository(
            scanner = BleScanner(adapter),
            registry = SensorRegistry.default(),
            onDiagnostic = { WalkState.log(it) },
            onCounts = { total, matched -> WalkState.setAdCounts(total, matched) },
            lowPower = WalkState.paused,
            injected = if (com.team8.soundwalk.BuildConfig.DEBUG) WalkState.debugAds else kotlinx.coroutines.flow.emptyFlow(),
        )
        if (com.team8.soundwalk.BuildConfig.DEBUG) registerDebugReceiver()

        val prefs = getSharedPreferences("soundwalk", Context.MODE_PRIVATE)
        val senderId = prefs.getString("sender_uuid", null)
            ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("sender_uuid", it).apply() }
        val uploader = SnapshotUploader(
            api = ApiClient.api, registry = SensorRegistry.default(), senderId = senderId,
            enabled = { prefs.getBoolean("upload", false) },
            log = { WalkState.log(it) }, onPending = { WalkState.setUploadPending(it) },
            paused = { WalkState.paused.value }, onOffline = { WalkState.setOffline(it) },
        )

        WalkState.setRunning(true)
        WalkState.log("BLE 스캔을 시작했습니다.")
        job = scope.launch {
            repo.snapshots()
                .catch { WalkState.log("오류: ${it.message}"); stopWalk() }
                .collect { snap ->
                    WalkState.setSnapshot(snap)
                    uploader.onSnapshot(snap)
                    // TODO: 전처리(이현지) 결과를 music.updateParams(...) 로 전달
                }
        }
    }

    private var debugReceiver: android.content.BroadcastReceiver? = null

    /**
     * 디버그 빌드 전용. 센서 없이 수신 → 화면 → 음악 경로를 점검한다.
     * adb shell am broadcast -a com.team8.soundwalk.DEBUG_AD --es name opensrc1 --es mac 88:A2:9E:9B:5F:09 --ei rssi -65 --es hex "A4 04 ..."
     */
    private fun registerDebugReceiver() {
        if (debugReceiver != null) return
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                i ?: return
                val bytes = i.getStringExtra("hex")?.trim()?.split(" ")?.filter { it.isNotEmpty() }?.map { it.toInt(16).toByte() }?.toByteArray()
                WalkState.debugAds.tryEmit(
                    com.team8.soundwalk.ble.RawAdvertisement(
                        name = i.getStringExtra("name"), mac = i.getStringExtra("mac"), rssi = i.getIntExtra("rssi", -65),
                        serviceData = bytes, receivedAtMs = System.currentTimeMillis(),
                    )
                )
            }
        }
        ContextCompat.registerReceiver(this, r, android.content.IntentFilter("com.team8.soundwalk.DEBUG_AD"), ContextCompat.RECEIVER_EXPORTED)
        debugReceiver = r
    }

    private fun stopWalk() {
        debugReceiver?.let { runCatching { unregisterReceiver(it) } }
        debugReceiver = null
        job?.cancel()
        job = null
        engine?.stop()
        engine = null
        WalkState.setRunning(false)
        WalkState.setSnapshot(null)
        WalkState.setPaused(false)
        WalkState.setOffline(false)
        WalkState.log("스캔을 중지했습니다.")
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        WalkState.setRunning(false)
        WalkState.setSnapshot(null) // 시스템이 서비스를 끝낸 경우에도 마지막 음량이 남아 음악이 계속 나지 않게 한다
        super.onDestroy()
    }

    private fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "캠퍼스 사운드워크", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, WalkService::class.java).setAction(ACTION_END_WALK), PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_walk)
            .setContentTitle("캠퍼스 사운드워크")
            .setContentText("화면을 꺼도 계속 들려요")
            .setContentIntent(open)
            .addAction(0, "걷기 끝", stop)
            .setOngoing(true)
            .build()
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    companion object {
        const val ACTION_STOP = "com.team8.soundwalk.action.STOP"
        const val ACTION_END_WALK = "com.team8.soundwalk.action.END_WALK"
        private const val CHANNEL_ID = "walk"
        private const val NOTIFICATION_ID = 1

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, WalkService::class.java))

        fun stop(context: Context) =
            context.startService(Intent(context, WalkService::class.java).setAction(ACTION_STOP))
    }
}
