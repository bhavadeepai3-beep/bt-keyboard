package com.example.btkeyboard

import kotlinx.coroutines.delay
import kotlin.random.Random

/** Turns text into key presses. Two styles: direct (fast) and human (slow + mistakes). */
class Typer(private val kb: HidKeyboard) {
    private val rnd = Random.Default

    private suspend fun tap(s: KeyMap.Stroke, holdMs: Long) {
        kb.press(s.mod, s.key)
        delay(holdMs)
        kb.release()
    }

    /** Type text as fast as possible. Returns count of chars skipped (no key for them). */
    suspend fun direct(raw: String): Int {
        val text = KeyMap.normalize(raw)
        var skipped = 0
        for (c in text) {
            val s = KeyMap.of(c)
            if (s == null) {
                skipped++
                continue
            }
            tap(s, 6)
            delay(2)
        }
        return skipped
    }

    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm", "1234567890")

    private fun neighbor(c: Char): Char? {
        val lower = c.lowercaseChar()
        for (row in rows) {
            val i = row.indexOf(lower)
            if (i >= 0) {
                val opts = mutableListOf<Char>()
                if (i > 0) opts.add(row[i - 1])
                if (i < row.length - 1) opts.add(row[i + 1])
                val n = opts.random(rnd)
                return if (c.isUpperCase()) n.uppercaseChar() else n
            }
        }
        return null
    }

    private suspend fun key(c: Char, baseMs: Double) {
        val s = KeyMap.of(c) ?: return
        tap(s, rnd.nextLong(25, 70))
        var gap = baseMs * (0.6 + rnd.nextDouble() * 0.9)
        if (c == ' ') gap *= 1.3
        if (c == '\n') gap += rnd.nextLong(300, 700)
        if (c == '.' || c == ',' || c == '!' || c == '?') gap += rnd.nextLong(100, 400)
        if (rnd.nextInt(100) == 0) gap += rnd.nextLong(500, 1200) // thinking pause
        delay(gap.toLong())
    }

    private suspend fun backspaces(n: Int, baseMs: Double) {
        repeat(n) {
            tap(KeyMap.Stroke(0, KeyMap.BACKSPACE), rnd.nextLong(25, 60))
            delay((baseMs * 0.5).toLong().coerceAtLeast(20))
        }
    }

    /**
     * Type like a human. wpm = speed, mistakePct = chance (0-100) per letter/digit of a slip.
     * Slips: extra letter, doubled letter, wrong key noticed a few chars later. All get fixed.
     */
    suspend fun human(raw: String, wpm: Int, mistakePct: Int): Int {
        val chars = KeyMap.normalize(raw).filter { KeyMap.of(it) != null }
        val skipped = KeyMap.normalize(raw).length - chars.length
        val baseMs = 60000.0 / (wpm.coerceAtLeast(5) * 5)
        var i = 0
        while (i < chars.length) {
            val c = chars[i]
            val canSlip = c.isLetterOrDigit() && rnd.nextInt(100) < mistakePct
            val nb = if (canSlip) neighbor(c) else null
            if (nb == null) {
                key(c, baseMs)
                i++
                continue
            }
            when (rnd.nextInt(3)) {
                0 -> { // extra letter after the right one
                    key(c, baseMs)
                    key(nb, baseMs)
                    delay(rnd.nextLong(150, 450))
                    backspaces(1, baseMs)
                    i++
                }
                1 -> { // doubled letter
                    key(c, baseMs)
                    key(c, baseMs)
                    delay(rnd.nextLong(150, 450))
                    backspaces(1, baseMs)
                    i++
                }
                else -> { // wrong key, notice after 0-2 more chars
                    key(nb, baseMs)
                    var k = 0
                    val want = rnd.nextInt(3)
                    while (k < want && i + 1 + k < chars.length &&
                        (chars[i + 1 + k].isLetterOrDigit() || chars[i + 1 + k] == ' ')
                    ) {
                        key(chars[i + 1 + k], baseMs)
                        k++
                    }
                    delay(rnd.nextLong(250, 600))
                    backspaces(k + 1, baseMs)
                    for (j in 0..k) key(chars[i + j], baseMs)
                    i += k + 1
                }
            }
        }
        return skipped
    }
}
