package com.team8.soundwalk.music

/**
 * 장르별 화성·선율 재료. 근거는 docs/음악엔진_설계.md 3~4절(음악 이론 조사).
 * 음 높이는 MIDI 번호, 화음은 근음(조성의 으뜸음으로부터 반음 수)과 구성음(근음으로부터 반음 수)으로 적는다.
 */
internal class Chord(val root: Int, val tones: IntArray) {
    /** 위로 쌓은 구성음 중 [k] 번째(구성음 수를 넘으면 한 옥타브 위로 이어진다) */
    fun tone(k: Int): Int = tones[Math.floorMod(k, tones.size)] + 12 * Math.floorDiv(k, tones.size)

    /** 이 화음의 구성음인가(옥타브 무시, [tonic] 은 조성의 으뜸음 MIDI) */
    fun contains(midi: Int, tonic: Int): Boolean = tones.any { Math.floorMod(midi - tonic - root - it, 12) == 0 }
}

internal object Q {
    val MAJ = intArrayOf(0, 4, 7)
    val MIN = intArrayOf(0, 3, 7)
    val SUS2 = intArrayOf(0, 2, 7)
    val SUS4 = intArrayOf(0, 5, 7)
    val ADD9 = intArrayOf(0, 4, 7, 14)
    val MADD9 = intArrayOf(0, 3, 7, 14)
    val MAJ7 = intArrayOf(0, 4, 7, 11)
    val MIN7 = intArrayOf(0, 3, 7, 10)
    val DOM7 = intArrayOf(0, 4, 7, 10)
    val HDIM7 = intArrayOf(0, 3, 6, 10)
    val MAJ9 = intArrayOf(0, 4, 7, 11, 14)
    val MIN9 = intArrayOf(0, 3, 7, 10, 14)
    val DOM9 = intArrayOf(0, 4, 7, 10, 14)
    val DOM7B9 = intArrayOf(0, 4, 7, 10, 13)
}

/**
 * 장르 한 개의 기본값. 진행은 밝음/중간/어두움(SG-3) 별로 2개씩이고, 8마디마다 번갈아 쓴다.
 * 중간은 밝음과 근음 진행이 같고 3음을 빼거나(sus2·sus4) 9음을 더해 색을 흐린다.
 */
internal class Style(
    val tonic: Int,            // 으뜸음 MIDI (예: 60 = C4)
    val majorScale: IntArray,  // 선율 음계(밝음·중간)
    val minorScale: IntArray,  // 선율 음계(어두움)
    val bright: List<List<Chord>>,
    val neutral: List<List<Chord>>,
    val dark: List<List<Chord>>,
    val melodyBase: Int,       // 선율의 으뜸음(MIDI). 온도 5단계는 여기서 음계 두 칸씩 옮긴다(SG-2)
    val compBase: Int,         // 반주 화음의 가장 낮은 음 근처
    val bassBase: Int,         // 베이스 근음 옥타브(MIDI, 으뜸음)
)

internal object Styles {
    private fun c(root: Int, q: IntArray) = Chord(root, q)
    private val IONIAN = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    private val AEOLIAN = intArrayOf(0, 2, 3, 5, 7, 8, 10)
    private val DORIAN = intArrayOf(0, 2, 3, 5, 7, 9, 10)

    val ALL: Map<String, Style> = mapOf(
        // 발라드: C 장조. I–V–vi–IV, IV–V–iii–vi(로열 로드). 어두움은 나란한 단조 i–♭VI–♭III–♭VII.
        "ballad" to Style(
            tonic = 60, majorScale = IONIAN, minorScale = AEOLIAN,
            bright = listOf(
                listOf(c(0, Q.ADD9), c(7, Q.MAJ), c(9, Q.MIN7), c(5, Q.MAJ7)),
                listOf(c(5, Q.MAJ7), c(7, Q.DOM7), c(4, Q.MIN7), c(9, Q.MIN7)),
            ),
            neutral = listOf(
                listOf(c(0, Q.SUS2), c(7, Q.SUS4), c(9, Q.MIN7), c(5, Q.SUS2)),
                listOf(c(5, Q.SUS2), c(7, Q.SUS4), c(4, Q.MIN7), c(9, Q.MIN7)),
            ),
            dark = listOf(
                listOf(c(0, Q.MADD9), c(8, Q.MAJ7), c(3, Q.MAJ), c(10, Q.MAJ)),
                listOf(c(5, Q.MIN7), c(10, Q.MAJ), c(3, Q.MAJ7), c(8, Q.MAJ7)),
            ),
            melodyBase = 72, compBase = 55, bassBase = 36,
        ),
        // 힙합(로파이 붐뱁): A 단조. 밝음은 Dorian i9–IV9 와 나란한 장조의 ii9–V9–Imaj9–IVmaj7.
        "hiphop" to Style(
            tonic = 57, majorScale = DORIAN, minorScale = AEOLIAN,
            bright = listOf(
                listOf(c(0, Q.MIN9), c(5, Q.DOM9), c(0, Q.MIN9), c(5, Q.DOM9)),
                listOf(c(5, Q.MIN9), c(10, Q.DOM9), c(3, Q.MAJ9), c(8, Q.MAJ7)),
            ),
            neutral = listOf(
                listOf(c(0, Q.MIN9), c(5, Q.MIN9), c(0, Q.MIN9), c(5, Q.MIN9)),
                listOf(c(8, Q.MAJ7), c(7, Q.MIN7), c(5, Q.MIN9), c(0, Q.MIN9)),
            ),
            dark = listOf(
                listOf(c(0, Q.MIN7), c(8, Q.MAJ7), c(7, Q.MIN7), c(0, Q.MIN7)),
                listOf(c(0, Q.MIN7), c(5, Q.MIN7), c(8, Q.MAJ7), c(7, Q.DOM7B9)),
            ),
            melodyBase = 69, compBase = 55, bassBase = 33,
        ),
        // 재즈: F 장조. ii7–V7–Imaj7–VI7(되돌이), iii7–VI7–ii7–V7. 어두움은 단조 iiø7–V7♭9–im9.
        "jazz" to Style(
            tonic = 53, majorScale = IONIAN, minorScale = DORIAN,
            bright = listOf(
                listOf(c(2, Q.MIN9), c(7, Q.DOM9), c(0, Q.MAJ9), c(9, Q.DOM7B9)),
                listOf(c(4, Q.MIN7), c(9, Q.DOM7), c(2, Q.MIN9), c(7, Q.DOM9)),
            ),
            neutral = listOf(
                listOf(c(2, Q.MIN9), c(7, Q.DOM9), c(0, Q.MAJ9), c(0, Q.MAJ9)),
                listOf(c(0, Q.MAJ9), c(9, Q.MIN7), c(2, Q.MIN9), c(7, Q.DOM9)),
            ),
            dark = listOf(
                listOf(c(2, Q.HDIM7), c(7, Q.DOM7B9), c(0, Q.MIN9), c(0, Q.MIN9)),
                listOf(c(0, Q.MIN9), c(5, Q.MIN7), c(2, Q.HDIM7), c(7, Q.DOM7B9)),
            ),
            melodyBase = 65, compBase = 52, bassBase = 29,
        ),
        // 팝: G 장조. I–V–vi–IV, I–vi–IV–V.
        "pop" to Style(
            tonic = 55, majorScale = IONIAN, minorScale = AEOLIAN,
            bright = listOf(
                listOf(c(0, Q.MAJ), c(7, Q.MAJ), c(9, Q.MIN), c(5, Q.MAJ)),
                listOf(c(0, Q.MAJ), c(9, Q.MIN), c(5, Q.MAJ), c(7, Q.MAJ)),
            ),
            neutral = listOf(
                listOf(c(0, Q.ADD9), c(7, Q.SUS4), c(9, Q.MIN7), c(5, Q.ADD9)),
                listOf(c(0, Q.SUS2), c(9, Q.MIN7), c(5, Q.ADD9), c(7, Q.SUS4)),
            ),
            dark = listOf(
                listOf(c(9, Q.MIN), c(5, Q.MAJ), c(0, Q.MAJ), c(7, Q.MAJ)),
                listOf(c(0, Q.MIN), c(8, Q.MAJ), c(3, Q.MAJ), c(10, Q.MAJ)),
            ),
            melodyBase = 67, compBase = 55, bassBase = 31,
        ),
        // 인디(어쿠스틱 기타): D 장조. I–IV–vi–V, I–V–vi–IV. 어두움은 vi–IV–I–V 와 Dorian i–IV.
        "indie" to Style(
            tonic = 50, majorScale = IONIAN, minorScale = DORIAN,
            bright = listOf(
                listOf(c(0, Q.MAJ), c(5, Q.MAJ), c(9, Q.MIN), c(7, Q.MAJ)),
                listOf(c(0, Q.ADD9), c(7, Q.MAJ), c(9, Q.MIN7), c(5, Q.MAJ7)),
            ),
            neutral = listOf(
                listOf(c(0, Q.SUS2), c(5, Q.SUS2), c(9, Q.MIN7), c(7, Q.SUS4)),
                listOf(c(0, Q.ADD9), c(7, Q.SUS4), c(9, Q.MIN7), c(5, Q.MAJ7)),
            ),
            dark = listOf(
                listOf(c(9, Q.MIN), c(5, Q.MAJ), c(0, Q.MAJ), c(7, Q.MAJ)),
                listOf(c(0, Q.MIN), c(5, Q.MAJ), c(0, Q.MIN), c(5, Q.MAJ)),
            ),
            melodyBase = 74, compBase = 50, bassBase = 38,
        ),
    )
}
