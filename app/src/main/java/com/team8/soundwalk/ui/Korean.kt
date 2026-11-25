package com.team8.soundwalk.ui

/** 마지막 글자에 받침이 있는지(한글이 아니면 false). */
fun hasBatchim(word: String): Boolean {
    val c = word.trim().lastOrNull() ?: return false
    if (c !in '가'..'힣') return false
    return (c - '가') % 28 != 0
}

/** "힙합으로", "재즈로"처럼 받침에 맞춰 "로/으로"를 붙인다. ㄹ 받침은 "로"(예: "발라드로"는 받침 없음). */
fun withRo(word: String): String {
    val c = word.trim().lastOrNull() ?: return word
    if (c !in '가'..'힣') return word + "로"
    val jong = (c - '가') % 28
    return word + if (jong == 0 || jong == 8) "로" else "으로"
}
