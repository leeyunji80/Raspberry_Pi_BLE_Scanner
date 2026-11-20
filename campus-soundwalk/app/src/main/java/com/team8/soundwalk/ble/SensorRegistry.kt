package com.team8.soundwalk.ble

import com.team8.soundwalk.domain.SensorSite
import java.util.Locale

/**
 * 등록된 센서 목록. 기존 실습 앱의 5대(opensrc1~5)를 그대로 옮겼다.
 * TODO: 캠퍼스 전체 센서로 확장하려면 서버의 센서 목록 API 로 교체.
 */
class SensorRegistry(private val sites: List<SensorSite>) {

    val all: List<SensorSite> get() = sites

    private val byMac: Map<String, SensorSite> = sites.associateBy { normalizeMac(it.macAddress) }

    fun findByMac(mac: String?): SensorSite? = mac?.let { byMac[normalizeMac(it)] }

    /** 광고 이름 `opensrc1`~`opensrc5` (대소문자 무시, `opensrc_team1` 등 변형 허용). */
    fun findByAdvertisedName(name: String?): SensorSite? {
        if (name == null) return null
        val m = NAME_REGEX.matchEntire(name.trim()) ?: return null
        val idx = m.groupValues[1].toInt() - 1
        return sites.getOrNull(idx)
    }

    /** 이름과 MAC 을 둘 다 확인한다(기존 앱과 동일). 일치하지 않으면 null. */
    fun identify(name: String?, mac: String?): SensorSite? {
        val byName = findByAdvertisedName(name) ?: return null
        val byAddress = findByMac(mac) ?: return null
        return byName.takeIf { it.id == byAddress.id }
    }

    companion object {
        private val NAME_REGEX = Regex("^opensrc(?:_team|_week)?_?([1-5])$", RegexOption.IGNORE_CASE)

        fun normalizeMac(mac: String): String = mac.trim().uppercase(Locale.ROOT)

        /**
         * 오픈소스 수업용 센서 5대. 센서 공용 API 명세(v4) 부록 B 의 대응표 그대로.
         * BLE 광고와 4번 API 는 opensrcN, 1·2·5번 API 는 연구실 이름(sensor 07 …)을 쓴다.
         */
        fun default(): SensorRegistry = SensorRegistry(
            listOf(
                SensorSite("opensrc1", "opensrc1", "88:A2:9E:9B:5F:09", "도서관 뒷편 (진로창업본부 입구)", "sensor 07"),
                SensorSite("opensrc2", "opensrc2", "88:A2:9E:9B:5E:6A", "사회과학대 입구", "sensor 15"),
                SensorSite("opensrc3", "opensrc3", "B8:27:EB:D3:40:06", "사회과학대 옆 이마트24 건너편", "sensor 31"),
                SensorSite("opensrc4", "opensrc4", "D8:3A:DD:79:8F:80", "테니스장 앞", "sensor 32"),
                SensorSite("opensrc5", "opensrc5", "D8:3A:DD:C1:89:5B", "테니스장 건너편", "sensor 33"),
            )
        )
    }
}
