package com.yazho.music.data.lyrics

import android.icu.text.Transliterator
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

object PhoneticTransliterator {

    private val INDIC_SCRIPT_REGEX = Regex("[\\u0900-\\u0D7F]")
    private val TAMIL_SCRIPT_REGEX = Regex("[\\u0B80-\\u0BFF]")
    private val MALAYALAM_SCRIPT_REGEX = Regex("[\\u0D00-\\u0D7F]")
    private val DEVANAGARI_SCRIPT_REGEX = Regex("[\\u0900-\\u097F]")
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")

    private const val MAX_CACHE_ENTRIES = 80
    private val trackLinesCache = ConcurrentHashMap<String, List<LrcLine>>()

    private val icuTransliterator: Transliterator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { Transliterator.getInstance("Any-Latin; Latin-ASCII") }.getOrNull()
        } else {
            null
        }
    }

    fun transliterateTrackLines(trackId: String, lines: List<LrcLine>): List<LrcLine> {
        if (lines.isEmpty()) return emptyList()
        val cacheKey = "$trackId|${lines.size}|${lines.first().text.hashCode()}"
        trackLinesCache[cacheKey]?.let { return it }

        val result = lines.map { line ->
            line.copy(text = transliterateLine(line.text))
        }

        if (trackLinesCache.size >= MAX_CACHE_ENTRIES) {
            trackLinesCache.clear()
        }
        trackLinesCache[cacheKey] = result
        return result
    }

    fun transliterateLine(text: String): String {
        if (text.isBlank() || !INDIC_SCRIPT_REGEX.containsMatchIn(text)) {
            return text
        }

        val converted = when {
            TAMIL_SCRIPT_REGEX.containsMatchIn(text) -> {
                val tamilOut = transliterateTamilContextual(text)
                if (INDIC_SCRIPT_REGEX.containsMatchIn(tamilOut)) {
                    transliterateWithIcu(tamilOut, isDevanagari = false)
                } else {
                    tamilOut
                }
            }
            MALAYALAM_SCRIPT_REGEX.containsMatchIn(text) -> {
                transliterateWithIcu(preMapMalayalam(text), isDevanagari = false)
            }
            DEVANAGARI_SCRIPT_REGEX.containsMatchIn(text) -> {
                transliterateWithIcu(text, isDevanagari = true)
            }
            else -> {
                transliterateWithIcu(preMapTelugu(text), isDevanagari = false)
            }
        }

        return cleanFormatting(converted)
    }

    private fun transliterateTamilContextual(input: String): String {
        val out = StringBuilder(input.length * 2)
        val len = input.length
        var i = 0
        var prevWasVowel = false

        while (i < len) {
            val ch = input[i]

            val indVowel = TAMIL_INDEPENDENT_VOWELS[ch]
            if (indVowel != null) {
                out.append(indVowel)
                prevWasVowel = true
                i++
                continue
            }

            if (ch == '\u0B83') {
                out.append("h")
                prevWasVowel = false
                i++
                continue
            }

            if (TAMIL_CONSONANTS.containsKey(ch)) {
                val next = if (i + 1 < len) input[i + 1] else null
                val next2 = if (i + 2 < len) input[i + 2] else null

                if (next == '\u0BCD' && next2 != null && TAMIL_CONSONANTS.containsKey(next2)) {
                    val clusterBase = resolveTamilCluster(ch, next2)
                    if (clusterBase != null) {
                        val afterCluster = if (i + 3 < len) input[i + 3] else null
                        val depVowel = afterCluster?.let { TAMIL_DEPENDENT_VOWELS[it] }
                        when {
                            afterCluster == '\u0BCD' -> {
                                out.append(clusterBase)
                                prevWasVowel = false
                                i += 4
                            }
                            depVowel != null -> {
                                out.append(clusterBase).append(depVowel)
                                prevWasVowel = true
                                i += 4
                            }
                            else -> {
                                out.append(clusterBase).append('a')
                                prevWasVowel = true
                                i += 3
                            }
                        }
                        continue
                    }
                }

                val isWordStart = (i == 0) || !isTamilLetter(input[i - 1])
                val isPulli = (next == '\u0BCD')
                val sound = resolveSingleTamilConsonant(ch, isWordStart, prevWasVowel, isPulli)

                val depVowel = next?.let { TAMIL_DEPENDENT_VOWELS[it] }
                when {
                    isPulli -> {
                        out.append(sound)
                        prevWasVowel = false
                        i += 2
                    }
                    depVowel != null -> {
                        out.append(sound).append(depVowel)
                        prevWasVowel = true
                        i += 2
                    }
                    else -> {
                        out.append(sound).append('a')
                        prevWasVowel = true
                        i++
                    }
                }
                continue
            }

            out.append(ch)
            prevWasVowel = false
            i++
        }

        return out.toString()
    }

    private fun resolveTamilCluster(c1: Char, c2: Char): String? = when {
        c1 == '\u0B95' && c2 == '\u0BB7' -> "ksh"
        c1 == '\u0B99' && c2 == '\u0B95' -> "ng"
        c1 == '\u0B9E' && c2 == '\u0B9A' -> "nj"
        c1 == '\u0BA3' && c2 == '\u0B9F' -> "nd"
        c1 == '\u0BA8' && c2 == '\u0BA4' -> "ndh"
        c1 == '\u0BAE' && c2 == '\u0BAA' -> "mb"
        c1 == '\u0BA9' && c2 == '\u0BB1' -> "ndr"
        c1 == '\u0B95' && c2 == '\u0B95' -> "kk"
        c1 == '\u0B9A' && c2 == '\u0B9A' -> "ch"
        c1 == '\u0B9F' && c2 == '\u0B9F' -> "tt"
        c1 == '\u0BA4' && c2 == '\u0BA4' -> "th"
        c1 == '\u0BAA' && c2 == '\u0BAA' -> "pp"
        c1 == '\u0BB1' && c2 == '\u0BB1' -> "ttr"
        else -> null
    }

    private fun resolveSingleTamilConsonant(
        ch: Char,
        isWordStart: Boolean,
        prevWasVowel: Boolean,
        isPulli: Boolean
    ): String {
        val intervocalic = !isWordStart && prevWasVowel && !isPulli
        return when (ch) {
            '\u0B95' -> if (intervocalic) "g" else "k"
            '\u0B9A' -> if (isWordStart) "ch" else "s"
            '\u0B9F' -> if (intervocalic) "d" else "t"
            '\u0BA4' -> if (intervocalic) "dh" else "th"
            '\u0BAA' -> if (intervocalic) "b" else "p"
            else -> TAMIL_CONSONANTS[ch] ?: ""
        }
    }

    private fun isTamilLetter(ch: Char): Boolean = ch in '\u0B80'..'\u0BFF'

    private fun preMapMalayalam(input: String): String = input
        .replace("\u0D34\u0D4D", "zh")
        .replace("\u0D34", "zha")
        .replace("\u0D7A", "n")
        .replace("\u0D7B", "n")
        .replace("\u0D7C", "r")
        .replace("\u0D7D", "l")
        .replace("\u0D7E", "l")
        .replace("\u0D7F", "k")
        .replace("\u0D06", "aa")
        .replace("\u0D08", "ee")
        .replace("\u0D0A", "oo")

    private fun preMapTelugu(input: String): String = input
        .replace("\u0C06", "aa")
        .replace("\u0C08", "ee")
        .replace("\u0C0A", "oo")

    private fun transliterateWithIcu(input: String, isDevanagari: Boolean): String {
        val transliterator = icuTransliterator ?: return input
        val raw = runCatching { transliterator.transliterate(input) }.getOrDefault(input)
        val cleaned = postProcessIcuPhonetics(raw)
        return if (isDevanagari) applyHindiSchwaDeletion(cleaned) else cleaned
    }

    private fun postProcessIcuPhonetics(raw: String): String = raw
        .replace("ā", "aa").replace("ī", "ee").replace("ū", "oo")
        .replace("ē", "ae").replace("ō", "o").replace("ṅ", "ng")
        .replace("ñ", "nj").replace("ṭ", "t").replace("ḍ", "d")
        .replace("ṇ", "n").replace("ś", "sh").replace("ṣ", "sh")
        .replace("ḷ", "l").replace("ḻ", "zh").replace("ṟ", "r")
        .replace("ṉ", "n").replace("ṁ", "m").replace("ṃ", "m")
        .replace("ḥ", "h").replace("c", "ch").replace("chh", "ch")

    private fun applyHindiSchwaDeletion(text: String): String =
        text.split(" ").joinToString(" ") { token ->
            if (token.length >= 4 && token.endsWith("a") &&
                !token.endsWith("aa") && !token.endsWith("ia") && !token.endsWith("ya")
            ) token.dropLast(1) else token
        }

    private fun cleanFormatting(text: String): String {
        val collapsed = text.replace(MULTI_SPACE_REGEX, " ").trim()
        if (collapsed.isEmpty()) return collapsed
        return collapsed.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase() else ch.toString()
        }
    }

    private val TAMIL_INDEPENDENT_VOWELS = mapOf(
        '\u0B85' to "a", '\u0B86' to "aa", '\u0B87' to "i", '\u0B88' to "ee",
        '\u0B89' to "u", '\u0B8A' to "oo", '\u0B8E' to "e", '\u0B8F' to "ae",
        '\u0B90' to "ai", '\u0B92' to "o", '\u0B93' to "o", '\u0B94' to "au"
    )

    private val TAMIL_DEPENDENT_VOWELS = mapOf(
        '\u0BBE' to "aa", '\u0BBF' to "i", '\u0BC0' to "ee", '\u0BC1' to "u",
        '\u0BC2' to "oo", '\u0BC6' to "e", '\u0BC7' to "ae", '\u0BC8' to "ai",
        '\u0BCA' to "o", '\u0BCB' to "o", '\u0BCC' to "au"
    )

    private val TAMIL_CONSONANTS = mapOf(
        '\u0B95' to "k", '\u0B99' to "ng", '\u0B9A' to "s", '\u0B9C' to "j",
        '\u0B9E' to "nj", '\u0B9F' to "t", '\u0BA3' to "n", '\u0BA4' to "th",
        '\u0BA8' to "n", '\u0BA9' to "n", '\u0BAA' to "p", '\u0BAE' to "m",
        '\u0BAF' to "y", '\u0BB0' to "r", '\u0BB1' to "r", '\u0BB2' to "l",
        '\u0BB3' to "l", '\u0BB4' to "zh", '\u0BB5' to "v", '\u0BB6' to "sh",
        '\u0BB7' to "sh", '\u0BB8' to "s", '\u0BB9' to "h"
    )
}