package com.team8.soundwalk.data

/** 서버(API-2)로 보낼 한 건. [sensor] 는 BLE 이름이 아니라 연구실 이름(sensor 07). */
data class UploadItem(
    val mac: String,
    val sensor: String,
    val sender: String,
    val temp: Float,
    val co2: Int,
    val timeSec: Double,
    val rssi: Int?,
    /** 같은 값을 다시 보내지 않기 위한 키(센서+측정 시각) */
    val key: String,
)

enum class SendResult { OK, RETRY, DROP }

/**
 * 업로드 큐(FR-UP-02, FR-UP-05).
 *  - 같은 센서는 [minIntervalMs](60초)에 1건 이하, 같은 측정값은 다시 보내지 않는다.
 *  - 실패(RETRY)하면 큐에 두고 5초→10초→20초…(최대 5분) 뒤에 다시 시도한다.
 *  - 400 같은 DROP 은 재시도하지 않고 버린다. 큐는 최대 [maxSize] 건, 넘으면 가장 오래된 것부터 버린다.
 */
class UploadQueue(
    private val clock: () -> Long = System::currentTimeMillis,
    private val minIntervalMs: Long = 60_000L,
    private val maxSize: Int = 100,
    private val send: suspend (UploadItem) -> SendResult,
) {
    private val queue = ArrayDeque<UploadItem>()
    private val lastOffered = HashMap<String, Long>()
    private val seen = LinkedHashSet<String>()
    private var failures = 0
    private var nextAttemptAt = 0L

    val pending: Int get() = synchronized(queue) { queue.size }

    /** 큐에 넣는다. 보낼 수 없는 값이면 false. */
    fun offer(item: UploadItem): Boolean = synchronized(queue) {
        val now = clock()
        if (item.key in seen) return false
        val last = lastOffered[item.sensor]
        if (last != null && now - last < minIntervalMs) return false
        lastOffered[item.sensor] = now
        seen += item.key
        if (seen.size > 500) seen.remove(seen.first())
        queue.addLast(item)
        while (queue.size > maxSize) queue.removeFirst()
        true
    }

    /** 보낼 때가 되었으면 앞에서부터 보낸다. 실패하면 거기서 멈추고 대기 시간을 늘린다. */
    suspend fun flush(): Int {
        var sent = 0
        while (clock() >= nextAttemptAt) {
            val item = synchronized(queue) { queue.firstOrNull() } ?: break
            when (send(item)) {
                SendResult.OK -> { synchronized(queue) { queue.removeFirstOrNull() }; failures = 0; sent++ }
                SendResult.DROP -> synchronized(queue) { queue.removeFirstOrNull() }
                SendResult.RETRY -> {
                    failures++
                    nextAttemptAt = clock() + minOf(300_000L, 5_000L shl minOf(failures - 1, 6))
                    break
                }
            }
        }
        return sent
    }
}
