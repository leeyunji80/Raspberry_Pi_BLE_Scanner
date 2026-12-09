package com.team8.soundwalk.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.team8.soundwalk.BuildConfig
import com.team8.soundwalk.data.CampusMapper
import com.team8.soundwalk.data.Fix
import com.team8.soundwalk.data.GenreSegment
import com.team8.soundwalk.data.Geo
import com.team8.soundwalk.data.HistoryRepository
import com.team8.soundwalk.data.LocationTracker
import com.team8.soundwalk.data.MapProjection
import com.team8.soundwalk.data.SensorStats
import com.team8.soundwalk.data.SpeedEstimator
import com.team8.soundwalk.data.WalkRepository
import com.team8.soundwalk.data.local.WalkDatabase
import com.team8.soundwalk.mock.BASE_SENSORS
import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.LiveValue
import com.team8.soundwalk.mock.MAP_H
import com.team8.soundwalk.mock.MAP_W
import com.team8.soundwalk.mock.MockSensor
import com.team8.soundwalk.mock.Track
import com.team8.soundwalk.mock.Walk
import com.team8.soundwalk.mock.WalkPass
import com.team8.soundwalk.mock.genreName
import com.team8.soundwalk.mock.walkTitleFor
import com.team8.soundwalk.mock.walkTrack
import com.team8.soundwalk.music.HoldPolicy
import com.team8.soundwalk.music.Music
import com.team8.soundwalk.music.MusicInput
import com.team8.soundwalk.music.MusicParams
import com.team8.soundwalk.network.ApiClient
import com.team8.soundwalk.preprocess.InputSmoother
import com.team8.soundwalk.service.WalkService
import com.team8.soundwalk.service.WalkState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

enum class Tab { HOME, MAP, RECORDS }

sealed interface Page {
    data object Genre : Page
    data class WalkDetail(val id: String) : Page
    data object Settings : Page
    data object Diagnostics : Page
}

sealed interface Sheet {
    data class WalkMenu(val id: String) : Sheet
    /** [walkId] 가 있으면 그 걷기를 다른 장르로 다시 듣기, 없으면 지금 장르 바꾸기 */
    data class GenreChoice(val walkId: String?) : Sheet
    data class Share(val title: String, val meta: String, val cover: CoverSpec) : Sheet
    data class SensorInfo(val id: String) : Sheet
}

data class Playback(
    val queue: List<Track> = emptyList(),
    val index: Int = 0,
    val position: Float = 0f,
    val playing: Boolean = false,
) {
    val track: Track? get() = queue.getOrNull(index)
}

/** 걷는 중 상태. 값은 모두 실제 BLE 수신(WalkService)에서 온다. */
data class Live(
    val elapsed: Float = 0f,
    val passed: List<String> = emptyList(),
    val paused: Boolean = false,
    val levels: List<Pair<String, Float>> = emptyList(),
    /** 지금 가장 가까운 센서(없으면 null) */
    val nearest: String? = null,
    /** 음악에 쓰는 현재 구역. 센서가 끊겨도 마지막 구역을 유지한다(QR-01). */
    val zone: String? = null,
    /** 마지막으로 센서가 들린 시각(ms). 끊긴 뒤 경과 시간 표시에 쓴다. */
    val lastHeardMs: Long? = null,
    /** 구역 안내 자막(AC-1) */
    val caption: String? = null,
    /** 걷는 속도(m/s, 최근 5개 이동평균). 모르면 null */
    val speed: Float? = null,
)

/** 걷는 중 지도에 그릴 내 위치(MP-5). */
data class MyPosition(val x: Float, val y: Float, val accuracyUnits: Float, val accuracyM: Float)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("soundwalk", Context.MODE_PRIVATE)
    private val db = WalkDatabase.get(app)
    private val walkRepo = WalkRepository(db.walks(), prefs)
    private val history = HistoryRepository(ApiClient.api, BuildConfig.TEAM_API_KEY, db.history(), log = { WalkState.log(it) })

    var onboarded by mutableStateOf(prefs.getBoolean("onboarded", false)); private set
    var genre by mutableStateOf(prefs.getString("genre", "hiphop") ?: "hiphop"); private set
    /** 음성 안내(ST-3). 처음 값은 꺼짐 */
    var voice by mutableStateOf(prefs.getBoolean("voice", false)); private set
    /** 소리 크기(ST-2). 처음 값은 70 */
    var volume by mutableStateOf(prefs.getInt("volume", 70)); private set
    /** 큰 글씨(ST-4): 시스템 글꼴 배율에 앱 글자를 1.125배 더한다. */
    var large by mutableStateOf(prefs.getBoolean("large", prefs.getInt("text_level", 0) > 0)); private set
    /** 가까운 센서가 바뀔 때 진동으로 알린다. */
    var haptic by mutableStateOf(prefs.getBoolean("haptic", true)); private set
    var bluetoothOn by mutableStateOf(true); private set
    /** 받은 센서 값을 서버로 보낼지. 운영 데이터 오염을 막으려고 처음 값은 꺼짐(팀 결정). */
    var upload by mutableStateOf(prefs.getBoolean("upload", false)); private set

    var tab by mutableStateOf(Tab.HOME); private set
    var pages by mutableStateOf(listOf<Page>()); private set
    var sheet by mutableStateOf<Sheet?>(null); private set
    var snack by mutableStateOf<Pair<Int, String>?>(null); private set
    var playerOpen by mutableStateOf(false); private set
    var wrappedOpen by mutableStateOf(false); private set

    var walks by mutableStateOf(listOf<Walk>()); private set
    var heard by mutableStateOf(prefs.getStringSet("heard", emptySet())!!.toList()); private set
    var playback by mutableStateOf(Playback()); private set
    var live by mutableStateOf<Live?>(null); private set

    private var liveReadings by mutableStateOf<Map<String, LiveValue>>(emptyMap())
    /** 서버 지도(API-02)에서 받은 센서. 받기 전·실패 때는 null 이라 예시 값을 쓴다. */
    private var serverSensors by mutableStateOf<List<MockSensor>?>(null)
    private var projection by mutableStateOf<MapProjection?>(null)
    /** 센서별 이력 파생 값(DP-4). 캐시에서 계산한다. */
    private var stats by mutableStateOf<Map<String, SensorStats>>(emptyMap())
    /** 서버 상태 안내문: "마지막 갱신 12:03" 또는 연결 실패 문구 */
    var serverStatus by mutableStateOf("서버에 연결하는 중"); private set
    var serverOk by mutableStateOf(false); private set

    /** 기준 기온(바깥 실제 기온). 주변 온도 환산에 쓴다(방법 A). */
    var refTemp by mutableStateOf<com.team8.soundwalk.data.RefTemp?>(null); private set
    private val weather = com.team8.soundwalk.data.WeatherRepository()

    val campus: Campus by derivedStateOf {
        val base = serverSensors?.map { s ->
            val st = stats[s.id] ?: return@map s
            s.copy(d1h = st.d1hTemp ?: s.d1h, trendKnown = st.d1hTemp != null, d1hCo2 = st.d1hCo2, dailyRange = st.dailyRange)
        }
        Campus(base ?: BASE_SENSORS, real = base != null, trends = stats.mapValues { it.value.todayPoints }, refTemp = refTemp?.tempC).withLive(liveReadings)
    }

    /**
     * 캠퍼스 평균을 어제 같은 시각과 비교(HM-1). 이력 캐시가 있는 센서(3곳 이상)만으로 계산하고, 부족하면 null.
     * 양수면 오늘이 더 따뜻하다.
     */
    val yesterdayDiff: Float? by derivedStateOf {
        val c = campus
        if (!c.real) return@derivedStateOf null
        val pairs = c.sensors.filter { it.usable }.mapNotNull { s -> stats[s.id]?.yesterdayTemp?.let { s.temp to it } }
        if (pairs.size < 3) null else pairs.map { it.first }.average().toFloat() - pairs.map { it.second }.average().toFloat()
    }

    /** 홈의 어제 비교가 무엇을 비교했는지. 예: "지금(11:42)과 어제 같은 시각 · 센서 5곳 평균" */
    val yesterdayBasis: String? by derivedStateOf {
        val c = campus
        if (!c.real) return@derivedStateOf null
        val n = c.sensors.count { it.usable && stats[it.id]?.yesterdayTemp != null }
        if (n < 3) null else "지금(${com.team8.soundwalk.mock.fmtMeasured(System.currentTimeMillis())})과 어제 같은 시각 비교 · 센서 ${n}곳 평균"
    }

    private var myFix by mutableStateOf<Fix?>(null)
    private val speedEstimator = SpeedEstimator()
    private val tracker = LocationTracker(app) { fix, speed -> myFix = fix; speedEstimator.add(fix, speed) }

    /** 걷는 중 지도의 내 위치(MP-5). 걷는 중이 아니거나 위치를 못 얻었거나 캠퍼스 밖이면 null. */
    val myPosition: MyPosition? by derivedStateOf {
        val fix = myFix ?: return@derivedStateOf null
        val proj = projection ?: return@derivedStateOf null
        if (live == null || !campus.real) return@derivedStateOf null
        val x = proj.x(fix.lon); val y = proj.y(fix.lat)
        if (x !in -10f..(MAP_W + 10) || y !in -10f..(MAP_H + 10)) return@derivedStateOf null
        MyPosition(x, y, (fix.accuracyM / proj.metersPerUnit).toFloat(), fix.accuracyM)
    }

    private val guide = VoiceGuide(app)
    private val smoother = InputSmoother()
    private var lastZoneAnnounced: String? = null
    private var silentAnnounced = false
    private var btTick = 0
    private var statTick = 0
    private var snackId = 0
    private val music = Music.get(app)
    private var playbackMusic = false
    private var musicTick = 0
    /** 마지막으로 음악 변수를 보낸 구역. 구역이 바뀌면 1초를 기다리지 않고 바로 보낸다. */
    private var paramZone: String? = null
    private val passLog = ArrayList<WalkPass>()
    private val sensorListeningTicks = HashMap<String, Int>()
    private val segments = ArrayList<GenreSegment>()
    private val speedSamples = ArrayList<Float>()
    private var walkStartMs = 0L
    private var walkStartClock = "00:00"
    private val historyLoading = HashSet<String>()

    /** 이어폰이 빠지면 자동 일시정지한다(ON-6, WK-7). */
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) autoPause("이어폰이 빠져서 일시정지했어요")
        }
    }

    init {
        music.setVolume(volume)
        music.onFocusLost = { viewModelScope.launch(Dispatchers.Main) { autoPause("다른 소리 때문에 일시정지했어요") } }
        ContextCompat.registerReceiver(app, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        viewModelScope.launch { walks = runCatching { walkRepo.load() }.getOrDefault(emptyList()) }
        viewModelScope.launch { WalkState.endRequests.collect { endWalk() } }
        // 센서 지도(API-02)는 60초마다 갱신한다. 실패하면 마지막 값을 유지하고 같은 간격으로 다시 시도한다(SV-5).
        // 기준 기온은 15분마다 받는다(자료가 15분 단위로 바뀐다). 실패하면 마지막 값을 쓴다.
        viewModelScope.launch {
            while (true) {
                weather.fetch()?.let { refTemp = it } ?: WalkState.log("기준 기온을 받지 못했어요")
                delay(com.team8.soundwalk.data.WeatherRepository.REFRESH_MS)
            }
        }
        viewModelScope.launch {
            var warmed = false
            while (true) {
                refreshMap()
                if (!warmed && serverSensors != null) { warmed = true; warmHistory() }
                delay(60_000)
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(200)
                tick(0.2f)
            }
        }
    }

    private suspend fun refreshMap() {
        try {
            val items = ApiClient.api.map()
            val sensors = CampusMapper.toSensors(items, System.currentTimeMillis())
            projection = CampusMapper.projection(items)
            if (sensors == null) { serverOk = false; serverStatus = "서버에서 센서 목록을 받지 못했어요" }
            else {
                serverSensors = sensors
                serverOk = true
                serverStatus = "마지막 갱신 " + LocalTime.now().let { "%02d:%02d".format(it.hour, it.minute) }
            }
        } catch (e: Exception) {
            serverOk = false
            serverStatus = if (serverSensors != null) "서버에 연결하지 못했어요. 마지막 값을 보여 드려요" else "서버에 연결하지 못했어요. 예시 값을 보여 드려요"
            WalkState.log("지도 조회 실패: ${e.message}")
        }
    }

    /** 이미 캐시된 센서의 파생 값을 다시 계산하고, 홈의 어제 비교(HM-1)를 위해 오픈소스 5대 이력을 준비한다. */
    private fun warmHistory() {
        viewModelScope.launch {
            runCatching { history.cachedSensors() }.getOrDefault(emptyList()).forEach { lab -> refreshStats(lab) }
            CampusMapper.OPENSRC_LAB_TO_ID.keys.forEach { lab -> ensureHistoryLab(lab) }
        }
    }

    private suspend fun refreshStats(lab: String) {
        val st = runCatching { history.stats(lab) }.getOrNull() ?: return
        stats = stats + (CampusMapper.idOf(lab) to st)
    }

    private suspend fun ensureHistoryLab(lab: String, includeYesterday: Boolean = true) {
        if (!history.enabled || !historyLoading.add(lab)) return
        try {
            history.ensure(lab, includeYesterday)
            refreshStats(lab)
        } finally {
            historyLoading.remove(lab)
        }
    }

    /** 센서 정보를 열거나 새 구역에 들어설 때 그 센서의 이력을 준비한다(SV-4: 처음 필요할 때만 서버 호출). */
    fun loadTrend(sensorId: String) {
        val lab = CampusMapper.labOf(sensorId) ?: return
        if (!campus.real) return
        viewModelScope.launch { ensureHistoryLab(lab) }
    }

    // ───── 탐색 ─────
    fun changeTab(t: Tab) { tab = t; pages = emptyList() }
    fun push(p: Page) { pages = pages + p }
    fun pop() { pages = pages.dropLast(1) }
    fun openSheet(s: Sheet) { sheet = s }
    fun closeSheet() { sheet = null }
    fun changePlayerOpen(v: Boolean) { playerOpen = v }
    fun changeWrappedOpen(v: Boolean) { wrappedOpen = v }
    fun showSnack(text: String) { snack = ++snackId to text }
    fun clearSnack(id: Int) { if (snack?.first == id) snack = null }

    // ───── 설정 ─────
    fun finishOnboarding() { prefs.edit().putBoolean("onboarded", true).apply(); onboarded = true }
    fun restartOnboarding() { pages = emptyList(); tab = Tab.HOME; onboarded = false }

    /** 장르 바꾸기(GE-2). 걷는 중이면 알림을 띄우고 다음 마디부터 새 장르로 연주하며 장르 구간을 남긴다. */
    fun setGenreChoice(id: String) {
        if (id == genre) return
        genre = id
        prefs.edit().putString("genre", id).apply()
        if (live != null) {
            music.setGenre(id)
            segments += GenreSegment(id, System.currentTimeMillis())
            showSnack("장르를 ${withRo(genreName(id))} 바꿨어요")
        }
    }
    fun changeVoice(v: Boolean) { voice = v; prefs.edit().putBoolean("voice", v).apply() }
    /** 걷는 중 화면의 음성 안내 버튼(AC-2) */
    fun toggleVoiceFromWalk() {
        changeVoice(!voice)
        showSnack(if (voice) "음성 안내를 켰어요" else "음성 안내를 껐어요")
    }
    fun changeVolume(v: Int) { volume = v; prefs.edit().putInt("volume", v).apply(); music.setVolume(v) }
    fun changeLarge(v: Boolean) { large = v; prefs.edit().putBoolean("large", v).apply() }
    fun changeHaptic(v: Boolean) { haptic = v; prefs.edit().putBoolean("haptic", v).apply() }
    fun changeUpload(v: Boolean) { upload = v; prefs.edit().putBoolean("upload", v).apply() }

    // ───── 재생(30초 요약, 센서 소리, 장르 미리 듣기) ─────
    fun play(queue: List<Track>, index: Int = 0) {
        if (live != null) { showSnack("걷기를 끝내면 들을 수 있어요"); return } // WK-11
        val chosen = queue.getOrNull(index) ?: return
        // 들은 센서가 없는 걷기는 요약 음악의 재료가 없다. 다른 센서 값으로 대신 만들지 않는다.
        if (!hasSummary(chosen)) { showSnack("이 걷기에서는 들은 센서가 없어서 요약 음악이 없어요"); return }
        val playable = queue.filter { hasSummary(it) }
        playback = Playback(playable, playable.indexOf(chosen).coerceAtLeast(0), 0f, true)
    }

    /** 걷기 곡이면 지나간 센서가 한 곳 이상 있어야 요약 음악을 만들 수 있다. 다른 곡은 항상 재생 가능. */
    fun hasSummary(t: Track): Boolean {
        val id = t.walkId ?: return true
        return walks.firstOrNull { it.id == id }?.sensorIds?.isNotEmpty() == true
    }

    fun toggle() { if (playback.queue.isNotEmpty()) playback = playback.copy(playing = !playback.playing) }
    fun next() {
        val p = playback
        if (p.index < p.queue.size - 1) playback = p.copy(index = p.index + 1, position = 0f, playing = true)
    }
    /** "이전": 3초 넘게 들었거나 첫 곡이면 처음부터, 아니면 앞 곡(PL-2) */
    fun prev() {
        val p = playback
        playback = if (p.position > 3 || p.index == 0) p.copy(position = 0f) else p.copy(index = p.index - 1, position = 0f, playing = true)
    }
    fun seek(sec: Float) { playback = playback.copy(position = sec) }
    fun stopPlayback() { playback = Playback() }

    /**
     * 처음 실행의 소리 규칙 미리 듣기(ON-4): 'warm' 따뜻한 날, 'cold' 추운 날, 'co2low'/'co2high' CO2 가 낮은/높은 날.
     * 같은 버튼을 다시 누르면 멈춘다.
     */
    fun playRulePreview(kind: String) {
        val id = "rule:$kind"
        if (playback.track?.id == id) { toggle(); return }
        val title = mapOf("warm" to "따뜻한 날", "cold" to "추운 날", "co2low" to "CO2가 낮은 날", "co2high" to "CO2가 높은 날")[kind] ?: kind
        play(listOf(Track(id, "preview", title, genreName(genre), "처음 실행", 10, CoverSpec(if (kind == "cold") 0 else 4, genre, kind.hashCode()), genre)))
    }

    /** 재생 중인 걷기를 다른 장르로 다시 듣기(PL-4). 저장된 걷기의 장르는 바꾸지 않는다. */
    fun swapGenre(newGenre: String) {
        val p = playback
        val t = p.track ?: return
        val w = walks.firstOrNull { it.id == t.walkId } ?: return
        playback = p.copy(queue = p.queue.toMutableList().also { it[p.index] = campus.walkTrack(w, newGenre) }, playing = true)
    }

    // ───── 걷기 ─────
    /**
     * 걷기 시작: WalkService 가 BLE 를 스캔한다(권한·이어폰 확인은 화면에서 끝낸 뒤 부른다).
     * 2026-12-02: 데모 걷기(가상 경로)는 없앴다. 실제 걷기와 섞여 혼란을 줬다.
     */
    fun startWalk() {
        playback = Playback() // 재생 대기열을 비운다(WK-1)
        playbackMusic = false
        live = Live()
        music.setHold(0f)
        // 이전 걷기·미리 듣기의 변수가 첫 구역 소리에 섞이지 않게 기본값(0.5)으로 비운다.
        paramZone = null
        music.updateParams(emptyMap())
        music.start(genre)
        playerOpen = true
        lastZoneAnnounced = null; silentAnnounced = false
        passLog.clear(); speedSamples.clear(); smoother.clear()
        sensorListeningTicks.clear()
        walkStartMs = System.currentTimeMillis()
        walkStartClock = LocalTime.now().let { "%02d:%02d".format(it.hour, it.minute) }
        segments.clear(); segments += GenreSegment(genre, walkStartMs)
        WalkState.setPaused(false)
        tracker.start()
        if (voice) guide.speak("걷기를 시작해요")
        WalkService.start(getApplication())
    }

    /** 일시정지와 이어 걷기(WK-6): 음악·걸은 시간·업로드를 멈춘다. BLE 는 저전력으로 계속한다. */
    fun toggleWalkPause() {
        val l = live ?: return
        live = l.copy(paused = !l.paused)
        WalkState.setPaused(!l.paused)
        if (!l.paused) music.stop() else music.start(genre)
    }

    /** 이어폰 해제·전화로 자동 일시정지. 다시 재생하려면 사용자가 재개 버튼을 눌러야 한다. */
    private fun autoPause(reason: String) {
        val l = live
        if (l != null && !l.paused) { toggleWalkPause(); showSnack(reason) }
        else if (l == null && playback.playing) { playback = playback.copy(playing = false); showSnack(reason) }
    }

    fun endWalk() {
        val l = live ?: return
        music.stop()
        tracker.stop()
        WalkState.setPaused(false)
        WalkService.stop(getApplication())
        val endMs = System.currentTimeMillis()
        val now = LocalTime.now()
        val w = Walk(
            id = "w$endMs", title = walkTitleFor(now.hour), date = LocalDate.now().toString(),
            time = walkStartClock, genre = WalkRepository.mainGenre(segments, endMs), seconds = maxOf(1, Math.round(l.elapsed)),
            sensorIds = passLog.map { it.sensorId }, offset = 0f, saved = false,
            passes = passLog.toList(), avgSpeed = speedSamples.takeIf { it.isNotEmpty() }?.average()?.toFloat(),
            seed = (endMs % Int.MAX_VALUE).toInt(),
            representativeSensorId = passLog.maxByOrNull { sensorListeningTicks[it.sensorId] ?: 0 }?.sensorId,
        )
        walks = listOf(w) + walks
        val segs = segments.toList()
        viewModelScope.launch {
            runCatching { walkRepo.save(w, segs) }.onFailure { showSnack("기록을 저장하지 못했어요") }
        }
        if (voice) guide.speak("걷기를 끝냈어요. 센서 ${w.sensorIds.size}곳을 지났어요")
        live = null
        liveReadings = emptyMap()
        playerOpen = false
        pages = listOf(Page.WalkDetail(w.id))
        showSnack("걷기를 기록에 담았어요")
    }

    fun deleteWalk(id: String) {
        walks = walks.filterNot { it.id == id }
        viewModelScope.launch { runCatching { walkRepo.delete(id) } }
        val p = playback
        if (p.queue.any { it.walkId == id }) {
            val cur = p.track
            val rest = p.queue.filter { it.walkId != id }
            playback = if (cur?.walkId == id || rest.isEmpty()) Playback() else p.copy(queue = rest, index = rest.indexOf(cur))
        }
        pages = pages.filterNot { it is Page.WalkDetail && it.id == id }
        showSnack("걷기를 삭제했어요")
    }

    fun toggleSaved(id: String) {
        val w = walks.firstOrNull { it.id == id } ?: return
        walks = walks.map { if (it.id == id) it.copy(saved = !it.saved) else it }
        viewModelScope.launch { runCatching { walkRepo.setSaved(id, !w.saved) } }
        showSnack(if (w.saved) "저장한 걷기에서 뺐어요" else "저장한 걷기에 담았어요")
    }

    // ───── 1틱(0.2초) ─────
    private fun tick(dt: Float) {
        if (btTick++ % 10 == 0) {
            bluetoothOn = runCatching {
                (getApplication<Application>().getSystemService(android.bluetooth.BluetoothManager::class.java))?.adapter?.isEnabled ?: false
            }.getOrDefault(true)
        }
        // 5분마다 캐시에서 다시 계산한다. 걷는 중에는 수신 중인 센서의 빠진 오늘 구간도 채운다.
        if (statTick++ % 1500 == 0) {
            val activeLab = live?.takeIf { !it.paused && campus.real }?.nearest?.let(CampusMapper::labOf)
            viewModelScope.launch {
                stats.keys.mapNotNull { CampusMapper.labOf(it) }.forEach { refreshStats(it) }
                if (activeLab != null) ensureHistoryLab(activeLab, includeYesterday = false)
            }
        }
        val l = live
        if (l != null) {
            if (l.paused) return
            val moved = realTick(l, dt)
            val speed = speedEstimator.speed(System.currentTimeMillis())
            if (speed != null && btTick % 10 == 0) speedSamples += speed
            live = updateZone(moved.copy(speed = speed))
            // 디버그 빌드에서만 5초마다 걷기 상태를 logcat 에 남긴다(adb logcat -s Soundwalk).
            if (com.team8.soundwalk.BuildConfig.DEBUG && btTick % 25 == 0) live?.let { s ->
                android.util.Log.i("Soundwalk", "걷기 상태: 스냅샷 센서 ${WalkState.snapshot.value?.sensors?.size ?: -1}개, " +
                    "들림 ${s.levels.filter { it.second > 0.02f }.joinToString { it.first + " " + "%.2f".format(it.second) }.ifEmpty { "없음" }}, " +
                    "구역 ${s.zone ?: "-"}, 음악 ${if (music.isRunning) "재생" else "멈춤"}")
            }
            live?.let { noteHeard(it); driveWalkMusic(it); announce(it) }
            return
        }
        val p = playback
        drivePlaybackMusic(p)
        val t = p.track ?: return
        if (!p.playing) return
        val pos = p.position + dt
        playback = when {
            pos < t.duration -> p.copy(position = pos)
            p.index < p.queue.size - 1 -> p.copy(index = p.index + 1, position = 0f)
            else -> p.copy(playing = false, position = 0f) // PL-3
        }
    }

    /** 실제 BLE 스냅샷(WalkState)을 같은 모양으로 바꾼다. 캠퍼스 센서 전부가 대상이다. */
    private fun realTick(l: Live, dt: Float): Live {
        // 서비스는 0.5초마다 스냅샷을 새로 낸다. 서비스가 시스템에 의해 끝나 마지막 스냅샷이 남아 있으면
        // 그 음량으로 음악이 계속 나므로(2026-12-01 점검), [SNAPSHOT_MAX_AGE_MS] 보다 오래된 스냅샷은 없는 것으로 본다.
        val snap = WalkState.snapshot.value?.takeIf { System.currentTimeMillis() - it.timestampMs <= SNAPSHOT_MAX_AGE_MS }
            ?: return l.copy(elapsed = l.elapsed + dt, levels = emptyList(), nearest = null)
        val heardNow = snap.sensors.mapNotNull { st -> CampusMapper.campusIdOfBle(st.sensorId)?.let { it to st } }
        val levels = heardNow.filter { it.second.level > 0f }.map { (id, st) -> id to st.level }
        val values = heardNow.mapNotNull { (id, st) ->
            val r = st.reading
            if (r == null && !st.temperatureRejected) return@mapNotNull null
            if (r != null && !st.temperatureRejected) smoother.add(id, r.measuredAtMs, r.tempC, r.eco2Ppm)
            val staleHours = st.staleMinutes?.div(60) ?: 1
            id to LiveValue(r?.tempC, r?.humidity, r?.eco2Ppm, if (st.sensorId.startsWith("opensrc")) "eCO2" else "CO2",
                r?.aqi, r?.tvocPpb, r?.measuredAtMs, staleHours, st.temperatureRejected)
        }.toMap()
        if (values != liveReadings) liveReadings = values
        val nearest = snap.user.nearestSensorId?.let { CampusMapper.campusIdOfBle(it) }?.takeIf { id -> levels.any { it.first == id } }
        return l.copy(elapsed = l.elapsed + dt, levels = levels, nearest = nearest)
    }

    /** 현재 구역(QR-01): 가까운 센서가 있으면 그 센서, 없으면 마지막 구역을 유지한다. */
    private fun updateZone(l: Live): Live {
        val audible = l.levels.any { it.second > 0.02f }
        val now = System.currentTimeMillis()
        return l.copy(
            zone = l.nearest ?: l.zone,
            lastHeardMs = if (audible) now else l.lastHeardMs,
        )
    }

    private fun inputFor(sensorId: String, speed: Float?, hour: Int, temp: Float? = null, co2: Int? = null): MusicInput {
        val c = campus
        val s = c.sensor(sensorId)
        val liveValue = liveReadings[sensorId]
        val raw = temp ?: smoother.temp(sensorId)?.takeIf {
            s.usable && liveValue?.measuredAtMs != null && liveValue.measuredAtMs == s.measuredAtMs &&
                liveValue.temp == s.temp
        }
        val calibrated = c.calibratedTemperature(sensorId, raw)
        return MusicInput(
            tempC = c.aroundOf(calibrated).takeIf { it.isFinite() }, co2 = co2 ?: smoother.co2(sensorId) ?: s.co2.takeIf { it >= 0 },
            diffC = c.differenceOf(calibrated), d1hTemp = if (s.usable && s.trendKnown) s.d1h else null, d1hCo2 = s.d1hCo2,
            rank = if (s.usable) c.rank(sensorId) else 0, sensorCount = c.usableCount.takeIf { s.usable } ?: 0,
            dailyRange = s.dailyRange.takeIf { s.usable },
            stale = s.staleHours > 0 || s.bad, speedMps = speed, hour = hour,
        )
    }

    /** 걷는 중: 센서별 level 을 소리 크기로, 현재 구역의 값을 음악 변수로 넘긴다(엔진은 마디 경계에서 반영). */
    private fun driveWalkMusic(l: Live) {
        music.start(genre)
        music.updateLevels(l.levels.toMap())
        val zone = l.zone
        // 한 번 들은 구역은 센서가 끊겨도 잠시 작게 유지하고(센서 사이 빈 구간), 아직 아무것도 못 들었으면 무음이다(QR-01).
        // 2026-12-01: 예전에는 유지 시간에 끝이 없어 센서에서 멀리 떠나도, 스캔이 멈춰도(서비스 오류·블루투스 꺼짐) 음악이 계속 났다.
        // 이제 실제 걷기는 스캔이 돌고 있을 때만, 마지막으로 들은 뒤 [HoldPolicy.HOLD_MS] 동안만 유지하고 [HoldPolicy.HOLD_FADE_MS] 동안 줄여 끈다.
        val audible = l.levels.any { it.second > 0.02f }
        val scanning = WalkState.running.value && bluetoothOn
        val since = l.lastHeardMs?.let { System.currentTimeMillis() - it }
        music.setHold(if (zone != null && !audible && scanning) HoldPolicy.levelAfter(since) else 0f)
        if (zone != null && (zone != paramZone || musicTick++ % 5 == 0)) {
            paramZone = zone
            music.updateParams(MusicParams.of(inputFor(zone, l.speed, LocalTime.now().hour)))
        }
    }

    /** 다시 듣기 재생 중에도 같은 엔진으로 소리를 낸다. 걷기 곡은 그때 기록한 값으로 다시 만든다(WD-2). */
    private fun drivePlaybackMusic(p: Playback) {
        val t = p.track
        if (t == null || !p.playing) {
            if (playbackMusic) { music.stop(); playbackMusic = false }
            return
        }
        if (!playbackMusic || music.genre != t.genre) { music.start(t.genre); music.setGenre(t.genre); playbackMusic = true }
        val c = campus
        val w = t.walkId?.let { id -> walks.firstOrNull { it.id == id } }
        // 랩드 사운드트랙: 한 학기 걷기에서 들은 센서를 오래된 걷기부터 차례로 이어 한 곡으로 만든다(12/09).
        // 예전에는 지금 캠퍼스에서 가장 따뜻한 센서 하나로 만들어 "한 학기의 소리"와 맞지 않았다.
        val soundtrack = t.kind == "soundtrack"
        val steps: List<Pair<Walk?, String>> = when {
            soundtrack -> walks.reversed().flatMap { sw -> sw.sensorIds.map { sw to it } }
            t.sensorId != null -> listOf(null to t.sensorId)
            w != null -> w.sensorIds.map { w to it }
            else -> emptyList()
        }
        val ids = steps.map { it.second }
        // 걷기 곡·사운드트랙인데 들은 센서가 없으면 소리를 내지 않는다(다른 센서 값으로 대신 만들지 않음).
        if ((w != null || soundtrack) && ids.isEmpty()) { music.updateLevels(emptyMap()); music.setHold(0f); return }
        val idx = (p.position / t.duration * ids.size).toInt().coerceIn(0, maxOf(0, ids.size - 1))
        val current = ids.getOrNull(idx) ?: c.ranked.firstOrNull()?.id ?: return
        val stepWalk = steps.getOrNull(idx)?.first ?: w
        music.setHold(0f)
        music.updateLevels(mapOf(current to 1f))
        if (t.id.startsWith("rule:")) {
            // 소리 규칙 미리 듣기: 온도는 주선율 음역, CO2 는 반주 음색만 바꿔 들려준다.
            val kind = t.id.removePrefix("rule:")
            music.updateParams(MusicParams.of(MusicInput(
                tempC = when (kind) { "warm" -> 28f; "cold" -> 2f; else -> 15f },
                co2 = when (kind) { "co2low" -> 420; "co2high" -> 1900; else -> 700 },
                diffC = when (kind) { "warm" -> 1f; "cold" -> -1f; else -> 0f }, d1hTemp = null, d1hCo2 = null,
                rank = 2, sensorCount = 3, dailyRange = null, stale = false, speedMps = null, hour = LocalTime.now().hour,
            )))
            return
        }
        if (musicTick++ % 5 == 0) {
            val pass = stepWalk?.passes?.firstOrNull { it.sensorId == current }
            val hour = stepWalk?.time?.substringBefore(":")?.toIntOrNull() ?: LocalTime.now().hour
            music.updateParams(MusicParams.of(inputFor(current, stepWalk?.avgSpeed, hour, pass?.temp, pass?.co2)))
        }
    }

    override fun onCleared() {
        music.stop(); guide.shutdown(); tracker.stop()
        runCatching { getApplication<Application>().unregisterReceiver(noisy) }
    }

    /** 새 구역에 들어서면 "{센서 이름}, {순위 설명}"을 말하고 자막으로 보여 준다(AC-1). 한참 안 들리면 한 번 알린다. */
    private fun announce(l: Live) {
        val nearest = l.nearest
        if (nearest != null && nearest != lastZoneAnnounced) {
            lastZoneAnnounced = nearest
            silentAnnounced = false
            val text = "${campus.sensor(nearest).name}, ${campus.place(nearest)}"
            live = live?.copy(caption = text)
            if (voice) guide.speak(text)
            if (haptic) guide.vibrate()
            loadTrend(nearest)
        } else if (nearest == null && !silentAnnounced) {
            val since = l.lastHeardMs
            if (since == null || System.currentTimeMillis() - since > 15_000) {
                silentAnnounced = true
                lastZoneAnnounced = null
                live = live?.copy(caption = "주변 센서를 찾는 중")
                if (voice && since != null) guide.speak("주변 센서를 찾는 중이에요")
            }
        }
    }

    /** 들어 본 센서(WK-8): 정규화 음량 0.5 이상(약 -72dBm 이상)이면 들어 본 센서로 기록하고 그때 값을 걷기에 남긴다. */
    private fun noteHeard(l: Live) {
        val c = campus
        l.levels.filter { it.second >= 0.5f }.forEach { (id, _) ->
            sensorListeningTicks[id] = (sensorListeningTicks[id] ?: 0) + 1
            if (id in l.passed) return@forEach
            val s = c.sensor(id)
            passLog += WalkPass(id, System.currentTimeMillis(), s.temp.takeIf { s.usable }, s.co2.takeIf { it >= 0 }, s.co2Kind, s.hum.takeIf { it >= 0 }?.toFloat())
            live = live?.copy(passed = (live?.passed ?: emptyList()) + id)
        }
        val fresh = (live?.passed ?: emptyList()).filter { it !in heard }
        if (fresh.isNotEmpty()) {
            heard = heard + fresh
            prefs.edit().putStringSet("heard", heard.toSet()).apply()
            showSnack("새로 들은 센서 ${c.sensor(fresh.last()).name}")
        }
    }

    /** 위치 권한이 있는지(걷는 속도, 내 위치 점) */
    fun hasLocationPermission() = tracker.hasPermission()

    /** 내 위치에서 가장 가까운 센서까지 거리(m). 걷는 중 지도 안내용 */
    fun nearestSensorDistance(): Pair<String, Double>? {
        val fix = myFix ?: return null
        val s = campus.sensors.filter { !it.lat.isNaN() }.minByOrNull { Geo.distanceM(fix.lat, fix.lon, it.lat, it.lon) } ?: return null
        return s.name to Geo.distanceM(fix.lat, fix.lon, s.lat, s.lon)
    }

    companion object {
        /** 이보다 오래된 BLE 스냅샷은 버린다(서비스가 멈췄다는 뜻). 서비스 주기 0.5초의 여러 배. */
        const val SNAPSHOT_MAX_AGE_MS = 3_000L
    }
}
