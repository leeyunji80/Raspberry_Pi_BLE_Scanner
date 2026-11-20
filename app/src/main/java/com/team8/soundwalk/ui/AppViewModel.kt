package com.team8.soundwalk.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.team8.soundwalk.BuildConfig
import com.team8.soundwalk.data.CampusMapper
import com.team8.soundwalk.data.HistoryRepository
import com.team8.soundwalk.mock.BASE_SENSORS
import com.team8.soundwalk.mock.MockSensor
import com.team8.soundwalk.music.Music
import com.team8.soundwalk.music.MusicParams
import com.team8.soundwalk.network.ApiClient
import com.team8.soundwalk.mock.Campus
import com.team8.soundwalk.mock.CoverSpec
import com.team8.soundwalk.mock.INITIAL_HEARD
import com.team8.soundwalk.mock.INITIAL_WALKS
import com.team8.soundwalk.mock.Track
import com.team8.soundwalk.mock.WALK_LENGTH
import com.team8.soundwalk.mock.WALK_PATH
import com.team8.soundwalk.mock.WALK_SPEED
import com.team8.soundwalk.mock.Walk
import com.team8.soundwalk.mock.nearestOnPath
import com.team8.soundwalk.mock.walkLevels
import com.team8.soundwalk.mock.walkTitleFor
import com.team8.soundwalk.mock.walkTrack
import com.team8.soundwalk.service.WalkService
import com.team8.soundwalk.service.WalkState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

enum class Tab { HOME, MAP, RECORDS }

sealed interface Page {
    data object Genre : Page
    data class WalkDetail(val id: String) : Page
    data object Settings : Page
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

/** 걷는 중 상태. [real] 이면 BLE 에서, 아니면 데모(시뮬레이션)에서 값이 온다. */
data class Live(
    val elapsed: Float = 0f,
    val dist: Float = 0f,
    val passed: List<String> = emptyList(),
    val paused: Boolean = false,
    val real: Boolean = false,
    val levels: List<Pair<String, Float>> = WALK_PATH.map { it to 0f },
    val nearest: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("soundwalk", Context.MODE_PRIVATE)

    var onboarded by mutableStateOf(prefs.getBoolean("onboarded", false)); private set
    var genre by mutableStateOf(prefs.getString("genre", "hiphop") ?: "hiphop"); private set
    var voice by mutableStateOf(prefs.getBoolean("voice", false)); private set
    var volume by mutableStateOf(prefs.getInt("volume", 70)); private set
    var large by mutableStateOf(prefs.getBoolean("large", false)); private set
    /** 센서 없이 화면을 시연하기 위한 데모 걷기(시뮬레이션). */
    var demoMode by mutableStateOf(prefs.getBoolean("demo", true)); private set
    /** 내가 받은 센서 값을 서버로 보낼지(FR-UP-01). 온보딩에서 동의를 받는다. */
    var upload by mutableStateOf(prefs.getBoolean("upload", false)); private set

    var tab by mutableStateOf(Tab.HOME); private set
    var pages by mutableStateOf(listOf<Page>()); private set
    var sheet by mutableStateOf<Sheet?>(null); private set
    var snack by mutableStateOf<Pair<Int, String>?>(null); private set
    var playerOpen by mutableStateOf(false); private set
    var wrappedOpen by mutableStateOf(false); private set

    var walks by mutableStateOf(INITIAL_WALKS); private set
    var heard by mutableStateOf(INITIAL_HEARD); private set
    var playback by mutableStateOf(Playback()); private set
    var live by mutableStateOf<Live?>(null); private set

    private var liveReadings by mutableStateOf<Map<String, Pair<Float?, Float?>>>(emptyMap())
    /** 서버 지도(API-1)에서 받은 센서. 받기 전·실패 때는 null 이라 목업을 쓴다. */
    private var serverSensors by mutableStateOf<List<MockSensor>?>(null)
    private var trends by mutableStateOf<Map<String, List<Float>>>(emptyMap())
    private var d1h by mutableStateOf<Map<String, Float>>(emptyMap())
    /** 서버 상태 안내문(FR-UI-07): "마지막 갱신 12:03" 또는 연결 실패 문구 */
    var serverStatus by mutableStateOf("서버에 연결하는 중"); private set
    var serverOk by mutableStateOf(false); private set

    val campus: Campus by derivedStateOf {
        val base = serverSensors?.map { s -> d1h[s.id]?.let { s.copy(d1h = it) } ?: s }
        Campus(base ?: BASE_SENSORS, real = base != null, trends = trends).withLive(liveReadings)
    }

    private val history = HistoryRepository(ApiClient.api, BuildConfig.TEAM_API_KEY, log = { WalkState.log(it) })

    /** 센서 정보를 열 때만 호출한다. 어제~오늘의 짧은 구간만 조회한다(HistoryRepository 가 한도를 지킨다). */
    fun loadTrend(sensorId: String) {
        val lab = CampusMapper.labOf(sensorId) ?: return
        if (!campus.real || sensorId in trends) return
        viewModelScope.launch {
            val t = history.trend(lab) ?: return@launch
            trends = trends + (sensorId to t.points)
            t.d1h?.let { d1h = d1h + (sensorId to it) }
        }
    }

    private suspend fun refreshMap() {
        try {
            val items = ApiClient.api.map()
            val sensors = CampusMapper.toSensors(items, System.currentTimeMillis())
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

    private var snackId = 0
    private val music = Music.get(app)
    private var playbackMusic = false
    private var musicTick = 0

    init {
        music.setVolume(volume)
        // 센서 지도(API-1)는 60초마다 갱신한다. 실패하면 마지막 값을 유지하고 같은 간격으로 다시 시도한다.
        viewModelScope.launch {
            while (true) {
                refreshMap()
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
    fun setGenreChoice(id: String) { genre = id; prefs.edit().putString("genre", id).apply(); if (live != null) music.setGenre(id) }
    fun changeVoice(v: Boolean) { voice = v; prefs.edit().putBoolean("voice", v).apply() }
    fun changeVolume(v: Int) { volume = v; prefs.edit().putInt("volume", v).apply(); music.setVolume(v) }
    fun changeLarge(v: Boolean) { large = v; prefs.edit().putBoolean("large", v).apply() }
    fun changeUpload(v: Boolean) { upload = v; prefs.edit().putBoolean("upload", v).apply() }
    fun changeDemoMode(v: Boolean) { demoMode = v; prefs.edit().putBoolean("demo", v).apply() }

    // ───── 재생(30초 요약, 미리 듣기 등) ─────
    // TODO: 박종은 님의 MusicEngine 과 연결하면 실제 소리가 난다. 지금은 재생 위치만 흘러간다.
    fun play(queue: List<Track>, index: Int = 0) {
        if (live != null) { showSnack("걷기를 끝내면 들을 수 있어요"); return }
        if (queue.isNotEmpty()) playback = Playback(queue, index, 0f, true)
    }

    fun toggle() { if (playback.queue.isNotEmpty()) playback = playback.copy(playing = !playback.playing) }
    fun next() {
        val p = playback
        if (p.index < p.queue.size - 1) playback = p.copy(index = p.index + 1, position = 0f, playing = true)
    }
    fun prev() {
        val p = playback
        playback = if (p.position > 3 || p.index == 0) p.copy(position = 0f) else p.copy(index = p.index - 1, position = 0f, playing = true)
    }
    fun seek(sec: Float) { playback = playback.copy(position = sec) }
    fun stopPlayback() { playback = Playback() }

    /** 재생 중인 걷기를 다른 장르로 다시 듣기 */
    fun swapGenre(newGenre: String) {
        val p = playback
        val t = p.track ?: return
        val w = walks.firstOrNull { it.id == t.walkId } ?: return
        playback = p.copy(queue = p.queue.toMutableList().also { it[p.index] = campus.walkTrack(w, newGenre) }, playing = true)
    }

    // ───── 걷기 ─────
    /** [real] = true 면 WalkService 가 BLE 를 스캔한다(권한은 호출 전에 확보). */
    fun startWalk(real: Boolean) {
        playback = Playback()
        playbackMusic = false
        live = Live(real = real)
        music.start(genre)
        playerOpen = true
        if (real) WalkService.start(getApplication())
    }

    fun toggleWalkPause() {
        val l = live ?: return
        live = l.copy(paused = !l.paused)
        if (live!!.paused) music.stop() else music.start(genre)
    }

    fun endWalk() {
        val l = live ?: return
        music.stop()
        if (l.real) WalkService.stop(getApplication())
        val now = LocalTime.now()
        val w = Walk(
            id = "w${System.currentTimeMillis()}", title = walkTitleFor(now.hour), date = LocalDate.now().toString(),
            time = "%02d:%02d".format(now.hour, now.minute), genre = genre, seconds = maxOf(1, Math.round(l.elapsed)),
            sensorIds = l.passed.ifEmpty { listOf(WALK_PATH.first()) }, offset = 0f, saved = false,
        )
        walks = listOf(w) + walks
        live = null
        liveReadings = emptyMap()
        playerOpen = false
        pages = listOf(Page.WalkDetail(w.id))
        showSnack("걷기를 기록에 담았어요")
    }

    fun deleteWalk(id: String) {
        walks = walks.filterNot { it.id == id }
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
        showSnack(if (w.saved) "저장한 걷기에서 뺐어요" else "저장한 걷기에 담았어요")
    }

    // ───── 1틱(0.2초) ─────
    private fun tick(dt: Float) {
        val l = live
        if (l != null) {
            if (l.paused) return
            live = if (l.real) realTick(l, dt) else demoTick(l, dt)
            live?.let { noteHeard(it); driveWalkMusic(it) }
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
            else -> p.copy(playing = false, position = 0f)
        }
    }

    private fun demoTick(l: Live, dt: Float): Live {
        val dist = minOf(WALK_LENGTH, l.dist + WALK_SPEED * dt)
        val levels = walkLevels(dist)
        val passed = (l.passed + levels.filter { it.second >= .5f }.map { it.first }.filter { it !in l.passed })
        return l.copy(elapsed = l.elapsed + dt, dist = dist, levels = levels, passed = passed, nearest = nearestOnPath(dist))
    }

    /** 실제 BLE 스냅샷(WalkState)을 같은 모양으로 바꾼다. */
    private fun realTick(l: Live, dt: Float): Live {
        val snap = WalkState.snapshot.value
        if (snap == null) return l.copy(elapsed = l.elapsed + dt)
        val byId = snap.sensors.associateBy { it.sensorId }
        // 목업의 s1..s5 가 실제 opensrc1..5 와 같은 센서다.
        val levels = WALK_PATH.map { id -> id to (byId["opensrc" + id.drop(1)]?.level ?: 0f) }
        val live = byId.entries.mapNotNull { (rid, st) ->
            val mid = com.team8.soundwalk.mock.mockIdOf(rid) ?: return@mapNotNull null
            val r = st.reading ?: return@mapNotNull null
            mid to (r.tempC to r.humidity)
        }.toMap()
        if (live != liveReadings) liveReadings = live
        val nearest = snap.user.nearestSensorId?.let { com.team8.soundwalk.mock.mockIdOf(it) }
        val passed = l.passed + levels.filter { it.second >= .5f }.map { it.first }.filter { it !in l.passed }
        val dist = nearest?.let { WALK_PATH.indexOf(it) * 100f } ?: l.dist
        return l.copy(elapsed = l.elapsed + dt, dist = dist, levels = levels, passed = passed, nearest = nearest)
    }

    /** 걷는 중: 센서별 level 을 소리 크기로, 가까운 센서들의 값을 음악 변수로 넘긴다. */
    private fun driveWalkMusic(l: Live) {
        music.start(genre)
        music.updateLevels(l.levels.toMap())
        if (musicTick++ % 5 == 0) {
            val c = campus
            val parts = l.levels.filter { it.second > 0.02f }.map { (id, w) -> MusicParams.of(c.sensor(id), c) to w }
            val fallback = listOf(MusicParams.of(c.sensor(l.nearest ?: c.ranked.first().id), c) to 1f)
            music.updateParams(MusicParams.blend(parts.ifEmpty { fallback }))
        }
    }

    /** 30초 요약·센서 소리·장르 미리 듣기 재생 중에 같은 엔진으로 소리를 낸다. */
    private fun drivePlaybackMusic(p: Playback) {
        val t = p.track
        if (t == null || !p.playing) {
            if (playbackMusic) { music.stop(); playbackMusic = false }
            return
        }
        if (!playbackMusic || music.genre != t.genre) { music.start(t.genre); music.setGenre(t.genre); playbackMusic = true }
        val c = campus
        val ids = when {
            t.sensorId != null -> listOf(t.sensorId)
            t.walkId != null -> walks.firstOrNull { it.id == t.walkId }?.sensorIds.orEmpty()
            else -> emptyList()
        }
        val current = if (ids.isEmpty()) c.ranked.first().id
        else ids[(p.position / t.duration * ids.size).toInt().coerceIn(0, ids.size - 1)]
        music.updateLevels(mapOf(current to 1f))
        if (musicTick++ % 5 == 0) music.updateParams(MusicParams.of(c.sensor(current), c))
    }

    override fun onCleared() { music.stop() }

    private fun noteHeard(l: Live) {
        val fresh = l.passed.filter { it !in heard }
        if (fresh.isNotEmpty()) {
            heard = heard + fresh
            showSnack("새로 들은 센서 ${campus.sensor(fresh.last()).name}")
        }
    }
}
