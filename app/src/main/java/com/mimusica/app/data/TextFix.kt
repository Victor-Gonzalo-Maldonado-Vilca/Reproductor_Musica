package com.mimusica.app.data

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Repara nombres "rotos" tipo "serÃ¡" o "canciÃ³n": son textos en UTF-8 que otro programa guardó
 * en una etiqueta marcada como Latin-1, y Android los muestra letra por letra.
 * Se deshace el error (texto → bytes Latin-1/Windows-1252 → UTF-8) solo si el resultado es UTF-8
 * válido; un nombre normal con tildes ("Canción") no lo es, así que queda intacto.
 */
object TextFix {
    private val latin1 = Charsets.ISO_8859_1
    private val cp1252: Charset? = runCatching { Charset.forName("windows-1252") }.getOrNull()

    fun repair(text: String?): String? {
        if (text.isNullOrEmpty() || text.all { it.code < 0x80 }) return text
        // Solo vale la pena intentarlo si aparece la marca típica (Ã, Â, â€…).
        if (text.none { it == 'Ã' || it == 'Â' || it == 'â' || it == 'Ð' || it == 'Ñ' }) return text
        for (charset in listOfNotNull(latin1, cp1252)) {
            val bytes = encodeStrict(text, charset) ?: continue
            val fixed = decodeUtf8Strict(bytes) ?: continue
            if (fixed != text) return fixed
        }
        return text
    }

    private fun encodeStrict(text: String, charset: Charset): ByteArray? = runCatching {
        val buf = charset.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .encode(CharBuffer.wrap(text))
        ByteArray(buf.remaining()).also { buf.get(it) }
    }.getOrNull()

    private fun decodeUtf8Strict(bytes: ByteArray): String? = runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    }.getOrNull()
}
