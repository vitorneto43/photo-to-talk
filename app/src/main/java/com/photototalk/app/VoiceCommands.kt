package com.photototalk.app

import java.util.Locale

/** A ordem importa: a primeira lista que tiver a palavra falada vence. */
enum class VoiceCommand(vararg val words: String) {
    CAPTURE("capture", "photo", "fotografar", "foto", "capturar", "capturer", "aufnehmen", "scatta", "拍照", "撮影", "写真", "촬영", "사진", "फोटो"),
    PAUSE("pause", "pausar", "pausa", "pausieren", "暂停", "一時停止", "일시정지", "일시 정지", "रोकें", "रुको"),
    STOP("stop", "parar", "detener", "arrêter", "arrête", "anhalten", "ferma", "停止", "중지", "बंद"),
    REPEAT("repeat", "repetir", "répéter", "répète", "wiederholen", "ripeti", "重复", "繰り返し", "반복", "दोहरा"),
    NEXT("next", "próximo", "siguiente", "suivant", "weiter", "nächste", "successivo", "avanti", "下一个", "次", "다음", "अगला"),
    PREVIOUS("previous", "anterior", "atrás", "précédent", "zurück", "vorherige", "precedente", "indietro", "上一个", "前", "이전", "पिछला"),
    HISTORY("history", "histórico", "historial", "historique", "verlauf", "cronologia", "历史", "履歴", "기록", "इतिहास"),
    PLAY("play", "read", "continue", "ouvir", "ler", "continuar", "escuchar", "leer", "écouter", "lire", "abspielen", "vorlesen", "ascolta", "leggi", "播放", "朗读", "再生", "読", "재생", "읽", "चलाएं", "चलाओ", "पढ़")
}

fun commandFor(raw: String): VoiceCommand? {
    val spoken = raw.lowercase(Locale.ROOT).trim()
    return VoiceCommand.entries.firstOrNull { c -> c.words.any { spoken.contains(it) } }
}
