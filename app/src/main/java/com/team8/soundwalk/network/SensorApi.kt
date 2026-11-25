package com.team8.soundwalk.network

import com.google.gson.GsonBuilder
import com.google.gson.annotations.SerializedName
import com.team8.soundwalk.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/** API-1 `/sensor/api/map` 한 항목. */
data class MapItem(
    val sensor: String?,
    val latitude: Double?,
    val longitude: Double?,
    val temperature: Double?,
    val co2: Int?,
    val time: String?,
    val fresh: Boolean?,
    val mode: String?,
)

/** API-2 응답. 실패 때는 `error` 에 사유가 온다. */
data class SensingResponse(val status: String?, val message: String?, val id: Long?, val error: String?)

data class HistoryRow(val timestamp: Double?, val temp: Double?, val co2: Int?, val mode: String?)

/** API-3 응답. 다음 페이지가 있으면 `next_cursor` 에 값이 온다. */
data class HistoryResponse(
    val count: Int?,
    val rows: List<HistoryRow>?,
    @SerializedName("next_cursor") val nextCursor: String?,
)

/** 센서 공용 API v4 (03_API_명세서.md 와 같은 내용). */
interface SensorApi {
    @GET("sensor/api/map")
    suspend fun map(): List<MapItem>

    /** 업로드. 주소 끝 `/` 가 필수이고, 마지막 값 뒤에는 `/` 를 붙이지 않는다. */
    @GET("sensor/sensing/")
    suspend fun sensing(
        @Query("mac") mac: String,
        @Query("sensor") sensor: String,
        @Query("sender") sender: String,
        @Query("mode") mode: String,
        @Query("temp") temp: Float,
        @Query("co2") co2: Int,
        /** unix 초. 지수 표기(1.79E9)로 잘리지 않도록 문자열로 보낸다. */
        @Query("time") time: String,
        @Query("rssi") rssi: Int?,
    ): Response<SensingResponse>

    /**
     * 과거 값(API-03). 센서 1대·최대 7일·한 번에 최대 5,000행. 다음 페이지는 [cursor] 로 이어 받는다.
     * 호출 횟수·간격·캐시는 [com.team8.soundwalk.data.HistoryRepository] 가 관리한다(SV-4).
     */
    @GET("sensor/api/history")
    suspend fun history(
        @Header("X-API-Key") apiKey: String,
        @Query("sensor") sensor: String,
        @Query("start") start: Long,
        @Query("end") end: Long,
        @Query("limit") limit: Int,
        @Query("cursor") cursor: String? = null,
    ): Response<HistoryResponse>
}

object ApiClient {
    val api: SensorApi by lazy {
        val logging = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
        val http = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
        Retrofit.Builder()
            .baseUrl(BuildConfig.SERVER_BASE_URL)
            .client(http)
            .addConverterFactory(GsonConverterFactory.create(GsonBuilder().setLenient().create()))
            .build()
            .create(SensorApi::class.java)
    }
}
