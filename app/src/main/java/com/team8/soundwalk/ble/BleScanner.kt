package com.team8.soundwalk.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.ParcelUuid
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** 스캔 결과에서 우리가 필요한 것만 뽑은 원시 광고. */
class RawAdvertisement(
    val name: String?,
    val mac: String?,
    val rssi: Int,
    val serviceData: ByteArray?,
    val receivedAtMs: Long,
    /** 광고에 들어 있는 모든 Service Data(UUID 앞 4자리 → 바이트). 진단용 */
    val allServiceData: Map<String, ByteArray> = emptyMap(),
    /** 필터 스캔으로 받았는지(화면이 꺼져도 동작하는 쪽). 진단용 */
    val viaFilter: Boolean = false,
)

/** 스캔 시작 실패 등 오류. */
class BleScanException(val errorCode: Int) : Exception("BLE 스캔 실패. 오류 코드: $errorCode")

/**
 * BLE 스캔을 Flow 로 감싼다. collect 하는 동안만 스캔하고, 취소되면 스캔을 멈춘다.
 * start/stop 을 반복하지 않도록(Android 는 30초에 5회 시작 제한) **연속 스캔 하나**만 유지한다.
 *
 * 필터 스캔과 필터 없는 스캔을 함께 돌린다(2026-11-25 현장 시험 뒤 수정).
 *  - 필터 스캔: "0x181A Service Data 가 있는 광고"(길이 무관) 또는 이름 opensrc1~5. Android 8.1 이후 화면이 꺼져도 계속 받는 쪽.
 *  - 필터 없는 스캔: 화면이 켜져 있을 때 모든 광고를 받는다. 기기의 하드웨어 필터가 오동작해도 화면이 켜져 있으면 놓치지 않는다.
 * [useHardwareFilter] 를 켜면 필터 스캔만 쓴다.
 */
class BleScanner(
    private val adapter: BluetoothAdapter?,
    /** true 면 필터 스캔만, false(기본) 면 필터 스캔 + 필터 없는 스캔을 함께 돌린다. */
    private val useHardwareFilter: Boolean = false,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @SuppressLint("MissingPermission") // 호출 전에 BLUETOOTH_SCAN 권한을 확인해야 한다(서비스에서 확인).
    fun advertisements(lowPower: Boolean = false): Flow<RawAdvertisement> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            close(IllegalStateException("BLE 스캐너를 사용할 수 없습니다."))
            return@callbackFlow
        }

        fun callback(viaFilter: Boolean) = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord
                trySend(
                    RawAdvertisement(
                        name = record?.deviceName ?: runCatching { result.device?.name }.getOrNull(),
                        mac = result.device?.address,
                        rssi = result.rssi,
                        serviceData = record?.getServiceData(ENV_SENSING_UUID),
                        receivedAtMs = clock(),
                        allServiceData = record?.serviceData.orEmpty().mapKeys { it.key.uuid.toString().substring(4, 8) },
                        viaFilter = viaFilter,
                    )
                )
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, it) }
            }

            override fun onScanFailed(errorCode: Int) {
                close(BleScanException(errorCode))
            }
        }

        val settings = ScanSettings.Builder()
            // 일시정지 중에는 현재 센서 상태만 유지하도록 저전력으로 스캔한다(WK-6).
            .setScanMode(if (lowPower) ScanSettings.SCAN_MODE_LOW_POWER else ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        // 데이터 1바이트 + 마스크 0 = "0x181A Service Data 가 1바이트 이상이면 통과". 빈 배열(길이 0)은 이 폰(Galaxy)의
        // 하드웨어 필터에서 한 건도 통과하지 못했다(2026-11-25). 8바이트 마스크는 4바이트 연구실 센서를 떨어뜨린다.
        // opensrc 는 0x181A 가 빠진 경우도 잡도록 이름으로도 받는다.
        val filters = listOf(ScanFilter.Builder().setServiceData(ENV_SENSING_UUID, ByteArray(1), ByteArray(1)).build()) +
            (1..5).map { ScanFilter.Builder().setDeviceName("opensrc$it").build() }

        // 두 스캔을 함께 돌린다. 필터 없는 스캔은 화면이 켜져 있을 때 무엇이든 받고(필터가 기기에서 오동작해도 안전),
        // 필터 스캔은 화면이 꺼져도 계속 받는다(Android 8.1+ 는 화면이 꺼지면 필터 없는 스캔을 멈춘다).
        val filtered = callback(viaFilter = true)
        val open = if (useHardwareFilter) null else callback(viaFilter = false)
        scanner.startScan(filters, settings, filtered)
        open?.let { scanner.startScan(emptyList(), settings, it) }
        awaitClose {
            runCatching { scanner.stopScan(filtered) }
            open?.let { runCatching { scanner.stopScan(it) } }
        }
    }

    companion object {
        /** Environmental Sensing (0x181A) */
        val ENV_SENSING_UUID: ParcelUuid = ParcelUuid.fromString("0000181a-0000-1000-8000-00805f9b34fb")
    }
}
