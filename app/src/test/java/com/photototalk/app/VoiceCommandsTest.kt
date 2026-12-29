package com.photototalk.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** Cada palavra que o app manda dizer tem que ser entendida, em todos os idiomas. */
class VoiceCommandsTest {
    private val order = listOf(VoiceCommand.CAPTURE, VoiceCommand.PLAY, VoiceCommand.PAUSE, VoiceCommand.STOP, VoiceCommand.REPEAT, VoiceCommand.NEXT, VoiceCommand.PREVIOUS, VoiceCommand.HISTORY)
    private val prompts = listOf(
        listOf("capture", "play", "pause", "stop", "repeat", "next", "previous", "history"),
        listOf("fotografar", "ouvir", "pausar", "parar", "repetir", "próximo", "anterior", "histórico"),
        listOf("capturar", "escuchar", "pausar", "detener", "repetir", "siguiente", "anterior", "historial"),
        listOf("capturer", "écouter", "pause", "arrêter", "répéter", "suivant", "précédent", "historique"),
        listOf("aufnehmen", "abspielen", "pause", "stopp", "wiederholen", "weiter", "zurück", "verlauf"),
        listOf("scatta", "ascolta", "pausa", "ferma", "ripeti", "successivo", "precedente", "cronologia"),
        listOf("拍照", "播放", "暂停", "停止", "重复", "下一个", "上一个", "历史"),
        listOf("撮影", "再生", "一時停止", "停止", "繰り返し", "次へ", "前へ", "履歴"),
        listOf("촬영", "재생", "일시정지", "중지", "반복", "다음", "이전", "기록"),
        listOf("फोटो", "चलाएं", "रोकें", "बंद करें", "दोहराएं", "अगला", "पिछला", "इतिहास")
    )
    @Test fun everyPromptWordIsUnderstood() {
        for (words in prompts) words.forEachIndexed { i, w -> assertEquals(w, order[i], commandFor(w)) }
    }
}
