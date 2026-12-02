package com.akstudio.animate.feature.audio.lipsync

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.PhonemeTimestamp
import com.akstudio.animate.core.model.PhonemeVisemeMappingConfig
import com.akstudio.animate.core.model.SpeechSegment
import com.akstudio.animate.core.model.Viseme
import com.akstudio.animate.core.model.WordTimestamp
import java.util.Locale
import kotlin.math.max

object PhonemeVisemeMapper {

  val defaultRules: Map<String, Viseme> =
    linkedMapOf(
      "SIL" to Viseme.REST,
      "PAU" to Viseme.REST,
      "SP" to Viseme.REST,
      "REST" to Viseme.REST,
      "M" to Viseme.M_B_P,
      "B" to Viseme.M_B_P,
      "P" to Viseme.M_B_P,
      "MBP" to Viseme.M_B_P,
      "F" to Viseme.F_V,
      "V" to Viseme.F_V,
      "TH" to Viseme.TH,
      "DH" to Viseme.TH,
      "L" to Viseme.L,
      "EL" to Viseme.L,
      "R" to Viseme.NARROW,
      "ER" to Viseme.NARROW,
      "S" to Viseme.SMILE,
      "Z" to Viseme.SMILE,
      "SH" to Viseme.ROUND,
      "ZH" to Viseme.ROUND,
      "CH" to Viseme.ROUND,
      "JH" to Viseme.ROUND,
      "K" to Viseme.CLOSED,
      "G" to Viseme.CLOSED,
      "NG" to Viseme.CLOSED,
      "T" to Viseme.NARROW,
      "D" to Viseme.NARROW,
      "N" to Viseme.NARROW,
      "Y" to Viseme.WIDE,
      "HH" to Viseme.OPEN,
      "W" to Viseme.U,
      "AA" to Viseme.A,
      "AE" to Viseme.A,
      "AH" to Viseme.OPEN,
      "AO" to Viseme.O,
      "AW" to Viseme.OVAL,
      "AY" to Viseme.A,
      "EH" to Viseme.E,
      "EY" to Viseme.E,
      "IH" to Viseme.WIDE,
      "IY" to Viseme.SMILE,
      "OW" to Viseme.O,
      "OY" to Viseme.OVAL,
      "UH" to Viseme.U,
      "UW" to Viseme.U,
      "A" to Viseme.A,
      "E" to Viseme.E,
      "I" to Viseme.WIDE,
      "O" to Viseme.O,
      "U" to Viseme.U,
    )

  fun defaultConfig(): PhonemeVisemeMappingConfig =
    PhonemeVisemeMappingConfig(
      configId = "default_viseme_map",
      name = "Standard Animation 16-Viseme Map",
      rules = defaultRules,
    )

  fun resolvedRules(config: PhonemeVisemeMappingConfig): Map<String, Viseme> =
    if (config.rules.isEmpty()) defaultRules else defaultRules + config.rules

  fun mapPhoneme(
    phoneme: String,
    config: PhonemeVisemeMappingConfig = defaultConfig(),
  ): Viseme {
    val norm = normalizePhonemeToken(phoneme)
    if (norm.isEmpty()) return Viseme.REST
    val rules = resolvedRules(config)
    rules[norm]?.let { return it }
    val stripped = norm.replace(Regex("[0-9]"), "")
    rules[stripped]?.let { return it }
    return when (stripped.firstOrNull()) {
      'M', 'B', 'P' -> Viseme.M_B_P
      'F', 'V' -> Viseme.F_V
      'L' -> Viseme.L
      'A' -> Viseme.A
      'E' -> Viseme.E
      'I' -> Viseme.WIDE
      'O' -> Viseme.O
      'U', 'W' -> Viseme.U
      'S', 'Z' -> Viseme.SMILE
      'T', 'D', 'N', 'R' -> Viseme.NARROW
      else -> Viseme.OPEN
    }
  }

  fun normalizePhonemeToken(raw: String): String =
    raw.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_]"), "")

  fun withRuleOverride(
    config: PhonemeVisemeMappingConfig,
    phoneme: String,
    viseme: Viseme,
  ): PhonemeVisemeMappingConfig {
    val norm = normalizePhonemeToken(phoneme)
    if (norm.isEmpty()) return config
    return config.copy(rules = resolvedRules(config) + (norm to viseme))
  }

  fun resetToDefaults(): PhonemeVisemeMappingConfig = defaultConfig()

  /**
   * Rule-based grapheme-to-phoneme decomposition supporting English (Latin) and Hindi (Devanagari)
   * words for offline script alignment and ASR word-to-phoneme expansion.
   */
  fun wordToPhonemes(word: String): List<String> {
    if (word.any { it in '\u0900'..'\u097F' }) {
      val hindi = hindiDevanagariToPhonemes(word)
      if (hindi.isNotEmpty()) return hindi
    }
    return englishWordToPhonemes(word)
  }

  fun englishWordToPhonemes(word: String): List<String> {
    val clean = word.lowercase(Locale.US).replace(Regex("[^a-z]"), "")
    if (clean.isEmpty()) return emptyList()
    val tokens = ArrayList<String>(clean.length)
    var i = 0
    while (i < clean.length) {
      val two = if (i + 1 < clean.length) clean.substring(i, i + 2) else ""
      when (two) {
        "th" -> {
          tokens.add("TH"); i += 2; continue
        }
        "sh" -> {
          tokens.add("SH"); i += 2; continue
        }
        "ch" -> {
          tokens.add("CH"); i += 2; continue
        }
        "ph" -> {
          tokens.add("F"); i += 2; continue
        }
        "oo" -> {
          tokens.add("UW"); i += 2; continue
        }
        "ee", "ea" -> {
          tokens.add("IY"); i += 2; continue
        }
        "oa", "ow" -> {
          tokens.add("OW"); i += 2; continue
        }
        "ou", "aw" -> {
          tokens.add("AW"); i += 2; continue
        }
        "ai", "ay", "ey" -> {
          tokens.add("EY"); i += 2; continue
        }
        "ng" -> {
          tokens.add("NG"); i += 2; continue
        }
      }
      when (clean[i]) {
        'a' -> tokens.add("AA")
        'e' -> if (i < clean.lastIndex) tokens.add("EH")
        'i' -> tokens.add("IH")
        'o' -> tokens.add("AO")
        'u' -> tokens.add("AH")
        'b' -> tokens.add("B")
        'c' -> tokens.add("K")
        'd' -> tokens.add("D")
        'f' -> tokens.add("F")
        'g' -> tokens.add("G")
        'h' -> tokens.add("HH")
        'j' -> tokens.add("JH")
        'k' -> tokens.add("K")
        'l' -> tokens.add("L")
        'm' -> tokens.add("M")
        'n' -> tokens.add("N")
        'p' -> tokens.add("P")
        'q' -> tokens.add("K")
        'r' -> tokens.add("R")
        's' -> tokens.add("S")
        't' -> tokens.add("T")
        'v' -> tokens.add("V")
        'w' -> tokens.add("W")
        'x' -> {
          tokens.add("K"); tokens.add("S")
        }
        'y' -> tokens.add("Y")
        'z' -> tokens.add("Z")
      }
      i++
    }
    return tokens.ifEmpty { listOf("AH") }
  }

  /**
   * Devanagari (Hindi) grapheme-to-phoneme decomposition handling independent vowels, dependent
   * matras, consonants, halant/virama clusters, nukta variants, anusvara/candrabindu, and final
   * schwa deletion.
   */
  fun hindiDevanagariToPhonemes(word: String): List<String> {
    val chars = word.filter { it in '\u0900'..'\u097F' }
    if (chars.isEmpty()) return emptyList()
    val tokens = ArrayList<String>(chars.length * 2)

    fun independentVowel(ch: Char): List<String>? =
      when (ch) {
        'अ' -> listOf("AH")
        'आ', 'ऑ' -> listOf("AA")
        'इ' -> listOf("IH")
        'ई' -> listOf("IY")
        'उ' -> listOf("UH")
        'ऊ' -> listOf("UW")
        'ऋ' -> listOf("R", "IH")
        'ए', 'ऍ' -> listOf("EY")
        'ऐ' -> listOf("AE")
        'ओ' -> listOf("OW")
        'औ' -> listOf("AW")
        else -> null
      }

    fun matraVowel(ch: Char): List<String>? =
      when (ch) {
        'ा', 'ॉ' -> listOf("AA")
        'ि' -> listOf("IH")
        'ी' -> listOf("IY")
        'ु' -> listOf("UH")
        'ू' -> listOf("UW")
        'ृ' -> listOf("R", "IH")
        'े', 'ॅ' -> listOf("EY")
        'ै' -> listOf("AE")
        'ो' -> listOf("OW")
        'ौ' -> listOf("AW")
        else -> null
      }

    fun consonantPhoneme(ch: Char, withNukta: Boolean): List<String>? =
      when (ch) {
        'क' -> listOf("K")
        'ख' -> listOf(if (withNukta) "HH" else "K")
        'ग' -> listOf("G")
        'घ' -> listOf("G")
        'ङ' -> listOf("NG")
        'च', 'छ' -> listOf("CH")
        'ज' -> listOf(if (withNukta) "Z" else "JH")
        'झ' -> listOf("JH")
        'ञ' -> listOf("N")
        'ट', 'ठ', 'त' -> listOf("T")
        'थ' -> listOf("TH")
        'ड', 'ढ' -> listOf(if (withNukta) "R" else "D")
        'द' -> listOf("D")
        'ध' -> listOf("DH")
        'ण', 'न', 'ऩ' -> listOf("N")
        'प' -> listOf("P")
        'फ' -> listOf(if (withNukta) "F" else "P")
        'ब', 'भ' -> listOf("B")
        'म' -> listOf("M")
        'य', 'य़' -> listOf("Y")
        'र', 'ऱ' -> listOf("R")
        'ल', 'ळ', 'ऴ' -> listOf("L")
        'व' -> listOf("V")
        'श', 'ष' -> listOf("SH")
        'स' -> listOf("S")
        'ह' -> listOf("HH")
        'क़' -> listOf("K")
        'ख़' -> listOf("HH")
        'ग़' -> listOf("G")
        'ज़' -> listOf("Z")
        'ड़', 'ढ़' -> listOf("R")
        'फ़' -> listOf("F")
        else -> null
      }

    var i = 0
    while (i < chars.length) {
      val ch = chars[i]
      val indep = independentVowel(ch)
      if (indep != null) {
        tokens.addAll(indep)
        i++
        continue
      }

      val hasNukta = i + 1 < chars.length && chars[i + 1] == '\u093C'
      val cons = consonantPhoneme(ch, hasNukta)
      if (cons != null) {
        tokens.addAll(cons)
        i += if (hasNukta) 2 else 1

        if (i < chars.length && chars[i] == '\u094D') {
          // Virama / halant suppresses inherent schwa
          i++
          continue
        }
        val nextMatra = if (i < chars.length) matraVowel(chars[i]) else null
        if (nextMatra != null) {
          tokens.addAll(nextMatra)
          i++
        } else {
          // Inherent schwa for non-final consonants (or single-syllable words)
          val hasMoreBaseChars = i < chars.length && chars[i] !in setOf('\u0901', '\u0902', '\u0903')
          if (hasMoreBaseChars || tokens.size <= 1) {
            tokens.add("AH")
          }
        }
        continue
      }

      when (ch) {
        '\u0901', '\u0902' -> tokens.add("N") // Candrabindu / Anusvara
        '\u0903' -> tokens.add("HH") // Visarga
      }
      i++
    }
    return tokens.ifEmpty { listOf("AH") }
  }

  /**
   * Aligns a user-entered/edited dialogue transcript cleanly onto detected speech segments (or full window if none).
   */
  fun alignTranscriptToSegments(
    transcript: String,
    segments: List<SpeechSegment>,
    fallbackDurationMs: Long,
  ): Pair<List<WordTimestamp>, List<PhonemeTimestamp>> {
    val rawWords =
      transcript.trim()
        .split(Regex("\\s+"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    if (rawWords.isEmpty()) return emptyList<WordTimestamp>() to emptyList()

    val activeSegs =
      segments.filter { it.isSpeech && it.endMs > it.startMs }
        .ifEmpty {
          listOf(
            SpeechSegment(
              segmentId = "fallback_seg",
              startMs = 0L,
              endMs = max(500L, fallbackDurationMs),
              isSpeech = true,
              averageRms = 0.25f,
              label = "Audio Span",
            ),
          )
        }

    val totalSpeechMs = activeSegs.sumOf { (it.endMs - it.startMs).coerceAtLeast(1L) }
    val phonemesPerWord = rawWords.map { w -> wordToPhonemes(w).ifEmpty { listOf("AH") } }
    val totalPhonemeUnits = phonemesPerWord.sumOf { it.size }.coerceAtLeast(1)

    val wordTimestamps = ArrayList<WordTimestamp>(rawWords.size)
    val phonemeTimestamps = ArrayList<PhonemeTimestamp>(totalPhonemeUnits)

    var segIdx = 0
    var segCursorMs = activeSegs[0].startMs
    var unitCursor = 0

    for (wIdx in rawWords.indices) {
      val word = rawWords[wIdx]
      val phList = phonemesPerWord[wIdx]
      val wordDurMs = ((totalSpeechMs * phList.size) / totalPhonemeUnits.toDouble()).toLong().coerceAtLeast(60L)

      while (segIdx < activeSegs.lastIndex && segCursorMs >= activeSegs[segIdx].endMs) {
        segIdx++
        segCursorMs = activeSegs[segIdx].startMs
      }
      val seg = activeSegs[segIdx]
      val wStart = segCursorMs.coerceIn(seg.startMs, (seg.endMs - 20L).coerceAtLeast(seg.startMs))
      val wEnd = (wStart + wordDurMs).coerceAtMost(seg.endMs).coerceAtLeast(wStart + 20L)
      segCursorMs = wEnd

      wordTimestamps.add(
        WordTimestamp(
          wordId = IdGenerator.newId("word"),
          word = word,
          startMs = wStart,
          endMs = wEnd,
          confidence = 1f,
        ),
      )

      val stepMs = ((wEnd - wStart).toDouble() / phList.size.coerceAtLeast(1)).coerceAtLeast(15.0)
      phList.forEachIndexed { pIdx, ph ->
        val pStart = (wStart + (pIdx * stepMs).toLong()).coerceAtMost(wEnd - 10L).coerceAtLeast(wStart)
        val pEnd = if (pIdx == phList.lastIndex) wEnd else (wStart + ((pIdx + 1) * stepMs).toLong()).coerceIn(pStart + 10L, wEnd)
        phonemeTimestamps.add(
          PhonemeTimestamp(
            phonemeId = IdGenerator.newId("ph"),
            phoneme = ph,
            word = word,
            startMs = pStart,
            endMs = pEnd,
            confidence = 1f,
          ),
        )
        unitCursor++
      }
    }

    return wordTimestamps to phonemeTimestamps
  }
}
