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
)

/** 스캔 시작 실패 등 오류. */
class BleScanException(val errorCode: Int) : Exception("BLE 스캔 실패. 오류 코드: $errorCode")

/**
 * BLE 스캔을 Flow 로 감싼다. collect 하는 동안만 스캔하고, 취소되면 스캔을 멈춘다.
 * start/stop 을 반복하지 않도록(Android 는 30초에 5회 시작 제한) **연속 스캔 하나**만 유지한다.
 *
 * 기존 실습 앱은 ScanFilter 없이 전부 받아서 콜백에서 걸러냈다. 그 방식이 기본이다.
 * [useHardwareFilter] 를 켜면 Service Data UUID 0x181A 만 받도록 필터링해 배터리를 아낀다.
 * 일부 기기에서 필터가 무시/오동작할 수 있어 기본은 꺼 둠 → 현장 테스트 후 결정.
 */
class BleScanner(
    private val adapter: BluetoothAdapter?,
    private val useHardwareFilter: Boolean = false,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @SuppressLint("MissingPermission") // 호출 전에 BLUETOOTH_SCAN 권한을 확인해야 한다(서비스에서 확인).
    fun advertisements(): Flow<RawAdvertisement> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            close(IllegalStateException("BLE 스캐너를 사용할 수 없습니다."))
            return@callbackFlow
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord
                trySend(
                    RawAdvertisement(
                        name = record?.deviceName,
                        mac = result.device?.address,
                        rssi = result.rssi,
                        serviceData = record?.getServiceData(ENV_SENSING_UUID),
                        receivedAtMs = clock(),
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
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        val filters = if (useHardwareFilter) {
            // 13바이트 전체를 마스크 0 으로 두어 "UUID 만 일치하면 통과"
            listOf(
                ScanFilter.Builder()
                    .setServiceData(ENV_SENSING_UUID, ByteArray(13), ByteArray(13))
                    .build()
            )
        } else {
            emptyList()
        }

        scanner.startScan(filters, settings, callback)
        awaitClose { scanner.stopScan(callback) }
    }

    companion object {
        /** Environmental Sensing (0x181A) */
        val ENV_SENSING_UUID: ParcelUuid = ParcelUuid.fromString("0000181a-0000-1000-8000-00805f9b34fb")
    }
}
