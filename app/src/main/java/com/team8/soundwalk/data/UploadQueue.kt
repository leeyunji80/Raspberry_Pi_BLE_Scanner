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
 * 업로드 큐(SV-1, SV-3, QR-02).
 *  - 같은 센서는 [minIntervalMs](초기 10초)에 1건 이하, 같은 측정값은 다시 보내지 않는다.
 *  - 연결 실패·5xx·시간 초과(RETRY)면 2초, 4초 뒤 두 번 다시 시도한다. 그래도 실패하면 대기열에 두고
 *    [recoveryMs](30초)마다 연결이 돌아왔는지 확인해 오래된 순으로 보낸다.
 *  - 400(DROP)은 요청 오류라 재시도하지 않고 버린다. 대기열은 최대 [maxSize] 건, 넘으면 가장 오래된 것부터 버린다.
 */
class UploadQueue(
    private val clock: () -> Long = System::currentTimeMillis,
    private val minIntervalMs: Long = 10_000L,
    private val maxSize: Int = 100,
    private val recoveryMs: Long = 30_000L,
    private val send: suspend (UploadItem) -> SendResult,
) {
    private val queue = ArrayDeque<UploadItem>()
    private val lastOffered = HashMap<String, Long>()
    private val seen = LinkedHashSet<String>()
    private var failures = 0
    private var nextAttemptAt = 0L

    val pending: Int get() = synchronized(queue) { queue.size }

    /** 두 번 재시도해도 실패해 연결 회복을 기다리는 중인지(QR-02 "오프라인" 표시) */
    val offline: Boolean get() = failures > 2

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
                    nextAttemptAt = clock() + when (failures) { 1 -> 2_000L; 2 -> 4_000L; else -> recoveryMs }
                    break
                }
            }
        }
        return sent
    }
}
