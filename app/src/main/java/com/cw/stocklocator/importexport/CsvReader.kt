package com.cw.stocklocator.importexport

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * CSV 读取：BOM 优先 → UTF-8 严格校验 → GB18030 回退（PRD：UTF-8 / GBK 自动识别）。
 */
object CsvReader {

    private val GB18030: Charset = Charset.forName("GB18030")

    fun read(file: File): SheetTable = SheetTable(parse(decode(file.readBytes())))

    fun read(bytes: ByteArray): SheetTable = SheetTable(parse(decode(bytes)))

    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, Charsets.UTF_16BE)
        }
        strictUtf8(bytes)?.let { return it }
        return try {
            String(bytes, GB18030)
        } catch (t: Throwable) {
            String(bytes, Charsets.UTF_8)
        }
    }

    private fun strictUtf8(bytes: ByteArray): String? = try {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        null
    }

    /** 分隔符自动识别（, / ; / 制表符），按首行出现次数取最大。 */
    internal fun detectDelimiter(text: String): Char {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
        return listOf(',', ';', '\t')
            .maxByOrNull { firstLine.count { ch -> ch == it } }
            ?.takeIf { firstLine.count { ch -> ch == it } > 0 }
            ?: ','
    }

    fun parse(text: String, delimiter: Char = detectDelimiter(text)): List<List<String>> {
        val rows = ArrayList<List<String>>(256)
        var row = ArrayList<String>(8)
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        val n = text.length
        while (i < n) {
            val ch = text[i]
            when {
                inQuotes -> when {
                    ch == '"' && i + 1 < n && text[i + 1] == '"' -> { cell.append('"'); i++ }
                    ch == '"' -> inQuotes = false
                    else -> cell.append(ch)
                }
                ch == '"' -> inQuotes = true
                ch == delimiter -> { row.add(cell.toString().trim()); cell.setLength(0) }
                ch == '\r' -> { /* 等待 \n 或单独 \r 视作换行 */ 
                    if (i + 1 >= n || text[i + 1] != '\n') {
                        row.add(cell.toString().trim()); cell.setLength(0); rows.add(row); row = ArrayList(8)
                    }
                }
                ch == '\n' -> { row.add(cell.toString().trim()); cell.setLength(0); rows.add(row); row = ArrayList(8) }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString().trim())
            rows.add(row)
        }
        return rows.dropLastWhile { r -> r.all { it.isBlank() } }
    }
}
