package com.team8.soundwalk.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 걷기 한 번(RC-8, 6.6절 "걷기 기록 데이터 항목").
 * [genreSegments] 는 "장르@시작ms" 를 쉼표로 이은 문자열이다(걷는 중 장르를 바꾸면 구간이 늘어난다).
 * 요약 음악은 오디오 파일을 저장하지 않고 통과 기록·장르 구간·걷는 속도·[seed] 로 다시 만든다.
 */
@Entity(tableName = "walk")
data class WalkEntity(
    @PrimaryKey val id: String,
    val title: String,
    /** YYYY-MM-DD */
    val date: String,
    /** 시작 시각 HH:MM */
    val startTime: String,
    /** 대표 장르(누적 재생 시간이 가장 긴 장르, 동률이면 마지막 구간) */
    val genre: String,
    val genreSegments: String,
    val seconds: Int,
    /** 평균 걷는 속도(m/s). 위치를 못 얻었으면 null */
    val avgSpeed: Float?,
    val seed: Int,
    val saved: Boolean,
    val representativeSensorId: String? = null,
)

/** 걷기 중 지난 센서와 그때의 값. 걷기를 지우면 함께 지워진다(CASCADE). */
@Entity(
    tableName = "walk_pass",
    primaryKeys = ["walkId", "order"],
    foreignKeys = [ForeignKey(entity = WalkEntity::class, parentColumns = ["id"], childColumns = ["walkId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("walkId")],
)
data class WalkPassEntity(
    val walkId: String,
    val order: Int,
    val sensorId: String,
    val atMs: Long,
    val temp: Float?,
    val co2: Int?,
    /** "CO2"(일반 센서 실측) 또는 "eCO2"(오픈소스 센서 추정) */
    val co2Kind: String?,
    val humidity: Float?,
)

/** 과거 이력 캐시(SV-4). 원시 행을 5분 평균으로 줄여 저장한다. */
@Entity(tableName = "history_point", primaryKeys = ["sensor", "bucketSec"])
data class HistoryPointEntity(
    /** 연구실 이름(sensor 07) */
    val sensor: String,
    /** 5분 구간 시작(unix 초) */
    val bucketSec: Long,
    val temp: Float?,
    val co2: Int?,
)

/** 이미 받아 둔 기간. 같은 기간은 서버를 다시 부르지 않는다. */
@Entity(tableName = "history_range", primaryKeys = ["sensor", "startSec"])
data class HistoryRangeEntity(val sensor: String, val startSec: Long, val endSec: Long)

@Dao
interface WalkDao {
    @Query("SELECT * FROM walk ORDER BY date DESC, startTime DESC")
    suspend fun walks(): List<WalkEntity>

    @Query("SELECT * FROM walk_pass ORDER BY walkId, `order`")
    suspend fun passes(): List<WalkPassEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWalk(w: WalkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPasses(p: List<WalkPassEntity>)

    @Transaction
    suspend fun insert(w: WalkEntity, p: List<WalkPassEntity>) {
        insertWalk(w)
        insertPasses(p)
    }

    @Query("DELETE FROM walk WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE walk SET saved = :saved WHERE id = :id")
    suspend fun setSaved(id: String, saved: Boolean)
}

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoints(p: List<HistoryPointEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRange(r: HistoryRangeEntity)

    @Query("SELECT * FROM history_range WHERE sensor = :sensor ORDER BY startSec")
    suspend fun ranges(sensor: String): List<HistoryRangeEntity>

    @Query("SELECT * FROM history_point WHERE sensor = :sensor AND bucketSec >= :fromSec AND bucketSec < :toSec ORDER BY bucketSec")
    suspend fun points(sensor: String, fromSec: Long, toSec: Long): List<HistoryPointEntity>

    @Query("SELECT DISTINCT sensor FROM history_range")
    suspend fun cachedSensors(): List<String>

    /** 7일보다 오래된 캐시는 지운다(쓰지 않는 데이터가 쌓이지 않게). */
    @Query("DELETE FROM history_point WHERE bucketSec < :beforeSec")
    suspend fun prunePoints(beforeSec: Long)

    @Query("DELETE FROM history_range WHERE endSec < :beforeSec")
    suspend fun pruneRanges(beforeSec: Long)
}

@Database(entities = [WalkEntity::class, WalkPassEntity::class, HistoryPointEntity::class, HistoryRangeEntity::class], version = 2, exportSchema = false)
abstract class WalkDatabase : RoomDatabase() {
    abstract fun walks(): WalkDao
    abstract fun history(): HistoryDao

    companion object {
        @Volatile private var instance: WalkDatabase? = null

        private val addRepresentativeSensor = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE walk ADD COLUMN representativeSensorId TEXT")
            }
        }

        fun get(context: Context): WalkDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, WalkDatabase::class.java, "soundwalk.db")
                .addMigrations(addRepresentativeSensor)
                .build().also { instance = it }
        }
    }
}
