package com.example.btkeyboard

/** US-layout map: char -> HID modifier + usage code. Host PC must use US keyboard layout. */
object KeyMap {
    data class Stroke(val mod: Int, val key: Int)

    const val SHIFT = 0x02
    const val ENTER = 0x28
    const val ESC = 0x29
    const val BACKSPACE = 0x2A
    const val TAB = 0x2B
    const val RIGHT = 0x4F
    const val LEFT = 0x50
    const val DOWN = 0x51
    const val UP = 0x52

    private val map = HashMap<Char, Stroke>().apply {
        for (c in 'a'..'z') put(c, Stroke(0, 0x04 + (c - 'a')))
        for (c in 'A'..'Z') put(c, Stroke(SHIFT, 0x04 + (c - 'A')))
        "1234567890".forEachIndexed { i, c -> put(c, Stroke(0, 0x1E + i)) }
        "!@#$%^&*()".forEachIndexed { i, c -> put(c, Stroke(SHIFT, 0x1E + i)) }
        put('\n', Stroke(0, ENTER))
        put('\t', Stroke(0, TAB))
        put(' ', Stroke(0, 0x2C))
        put('\b', Stroke(0, BACKSPACE)) // '\b' = backspace marker
        val plain = "-=[]\\;'`,./"
        val plainCodes = intArrayOf(0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38)
        plain.forEachIndexed { i, c -> put(c, Stroke(0, plainCodes[i])) }
        val shifted = "_+{}|:\"~<>?"
        shifted.forEachIndexed { i, c -> put(c, Stroke(SHIFT, plainCodes[i])) }
    }

    fun of(c: Char): Stroke? = map[c]

    /** Fix line endings and swap fancy chars (from web/docs) for plain ones. Returns text with only newline = '\n'. */
    fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when (c) {
                '\r' -> { sb.append('\n'); if (i + 1 < text.length && text[i + 1] == '\n') i++ }
                '‘', '’' -> sb.append('\'')
                '“', '”' -> sb.append('"')
                '–', '—' -> sb.append('-')
                '…' -> sb.append("...")
                ' ', ' ', ' ' -> sb.append(' ')
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    /** Count chars that have no key (non-US-ASCII). */
    fun unsupported(text: String): Int = text.count { of(it) == null }
}
