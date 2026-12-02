package com.team8.soundwalk.data

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 캠퍼스의 실제 바깥 기온(기준 기온). [time] 은 자료 시각("2026-12-02T15:15", KST). */
data class RefTemp(val tempC: Float, val time: String, val source: String)

/**
 * 주변 온도 환산의 기준이 되는 바깥 기온을 가져온다.
 *
 * 왜 필요한가: 가로등 센서는 함체 발열·햇빛 때문에 바깥보다 밤 +8~10℃, 낮 +10~15℃ 높게 잰다(2026-12-02 비교).
 * 고정 편차를 빼는 방식은 낮에 크게 틀려서, "주변 온도 = 기준 기온 + (이 센서 − 캠퍼스 센서 평균)"으로 바꿨다.
 * 공통 편향은 평균을 빼면 사라지고, 센서 사이의 차이만 남는다.
 *
 * 지금 기준 기온은 키 없이 쓸 수 있는 Open-Meteo(기상 모델, 캠퍼스 좌표)다. 관측값이 아니라 모델값이라
 * 기상청 관측과 1~2℃ 다를 수 있다. 기상청 API 키를 받으면 [fetch] 만 바꾸면 된다.
 * 보내는 값은 캠퍼스 좌표뿐이고 사용자 정보는 보내지 않는다.
 */
class WeatherRepository(
    private val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build(),
    private val lat: Double = CAMPUS_LAT,
    private val lon: Double = CAMPUS_LON,
) {
    suspend fun fetch(): RefTemp? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m&timezone=Asia%2FSeoul"
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return@use null
                parse(r.body?.string() ?: return@use null)
            }
        }.getOrNull()
    }

    companion object {
        /** 충북대 캠퍼스 대략 중심(센서 지도 범위의 가운데) */
        const val CAMPUS_LAT = 36.628
        const val CAMPUS_LON = 127.456
        /** 기준 기온을 다시 받는 간격(Open-Meteo 자료는 15분 단위로 바뀐다) */
        const val REFRESH_MS = 15 * 60_000L

        /** Open-Meteo 응답 `{"current":{"time":"…","temperature_2m":14.2}}` 해석 */
        fun parse(json: String): RefTemp? = runCatching {
            val cur = JsonParser.parseString(json).asJsonObject.getAsJsonObject("current")
            RefTemp(cur.get("temperature_2m").asFloat, cur.get("time").asString, "Open-Meteo")
        }.getOrNull()
    }
}
