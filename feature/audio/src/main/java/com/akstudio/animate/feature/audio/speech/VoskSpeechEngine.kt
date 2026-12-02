package com.akstudio.animate.feature.audio.speech

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.PhonemeTimestamp
import com.akstudio.animate.core.model.WordTimestamp
import com.akstudio.animate.feature.audio.engine.AudioPcmBuffer
import com.akstudio.animate.feature.audio.lipsync.PhonemeVisemeMapper
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

sealed class VoskRecognitionOutcome {
  data class Success(
    val transcript: String,
    val words: List<WordTimestamp>,
    val phonemes: List<PhonemeTimestamp>,
  ) : VoskRecognitionOutcome()

  data class ModelUnavailable(val reason: String) : VoskRecognitionOutcome()

  data class Error(val reason: String) : VoskRecognitionOutcome()
}

interface VoskSpeechEngine {
  fun recognizeAudio(
    modelDir: File,
    buffer: AudioPcmBuffer,
    languageCode: String,
  ): VoskRecognitionOutcome
}

@Serializable
internal data class VoskWordPayload(
  val word: String = "",
  val start: Double = 0.0,
  val end: Double = 0.0,
  val conf: Float = 1f,
)

@Serializable
internal data class VoskChunkPayload(
  val text: String = "",
  val result: List<VoskWordPayload> = emptyList(),
)

object VoskJsonResultParser {
  private val json = Json { ignoreUnknownKeys = true }

  fun parseChunks(rawJsonChunks: List<String>): VoskRecognitionOutcome.Success {
    val words = ArrayList<WordTimestamp>()
    val textParts = ArrayList<String>()

    for (chunk in rawJsonChunks) {
      if (chunk.isBlank()) continue
      val parsed = runCatching { json.decodeFromString<VoskChunkPayload>(chunk) }.getOrNull() ?: continue
      val cleanText = parsed.text.trim()
      if (cleanText.isNotEmpty()) textParts.add(cleanText)
      for (w in parsed.result) {
        val cleanWord = w.word.trim()
        if (cleanWord.isEmpty()) continue
        val startMs = (w.start * 1000.0).roundToLong().coerceAtLeast(0L)
        val endMs = max(startMs + 20L, (w.end * 1000.0).roundToLong())
        words.add(
          WordTimestamp(
            wordId = IdGenerator.newId("word"),
            word = cleanWord,
            startMs = startMs,
            endMs = endMs,
            confidence = w.conf.coerceIn(0f, 1f),
          ),
        )
      }
    }

    val phonemes = expandWordsToPhonemes(words)
    val fullTranscript =
      if (textParts.isNotEmpty()) textParts.joinToString(" ")
      else words.joinToString(" ") { it.word }

    return VoskRecognitionOutcome.Success(
      transcript = fullTranscript.trim(),
      words = words,
      phonemes = phonemes,
    )
  }

  fun expandWordsToPhonemes(words: List<WordTimestamp>): List<PhonemeTimestamp> {
    val phonemes = ArrayList<PhonemeTimestamp>(words.size * 3)
    for (w in words) {
      val tokens = PhonemeVisemeMapper.wordToPhonemes(w.word).ifEmpty { listOf("AH") }
      val dur = (w.endMs - w.startMs).coerceAtLeast(20L)
      val step = dur.toDouble() / tokens.size.coerceAtLeast(1)
      tokens.forEachIndexed { idx, ph ->
        val pStart = (w.startMs + (idx * step).toLong()).coerceIn(w.startMs, max(w.startMs, w.endMs - 10L))
        val pEnd =
          if (idx == tokens.lastIndex) w.endMs
          else (w.startMs + ((idx + 1) * step).toLong()).coerceIn(pStart + 10L, w.endMs)
        phonemes.add(
          PhonemeTimestamp(
            phonemeId = IdGenerator.newId("ph"),
            phoneme = ph,
            word = w.word,
            startMs = pStart,
            endMs = pEnd,
            confidence = w.confidence,
          ),
        )
      }
    }
    return phonemes
  }
}

class AndroidVoskSpeechEngine : VoskSpeechEngine {
  override fun recognizeAudio(
    modelDir: File,
    buffer: AudioPcmBuffer,
    languageCode: String,
  ): VoskRecognitionOutcome {
    if (!modelDir.exists() || !modelDir.isDirectory) {
      return VoskRecognitionOutcome.ModelUnavailable(
        "Vosk model directory missing for '$languageCode'. Install the offline model first.",
      )
    }

    val pcm16Bytes = PcmResampler.to16kMonoPcm16Bytes(buffer)
    if (pcm16Bytes.isEmpty()) {
      return VoskRecognitionOutcome.Error("Audio buffer produced no resampled 16 kHz PCM samples.")
    }

    return try {
      Model(modelDir.absolutePath).use { model ->
        Recognizer(model, PcmResampler.TARGET_SAMPLE_RATE_HZ.toFloat()).use { recognizer ->
          recognizer.setWords(true)
          val chunksJson = ArrayList<String>()
          val chunkSize = 8192
          var offset = 0
          val buf = ByteArray(chunkSize)
          while (offset < pcm16Bytes.size) {
            val len = min(chunkSize, pcm16Bytes.size - offset)
            System.arraycopy(pcm16Bytes, offset, buf, 0, len)
            if (recognizer.acceptWaveForm(buf, len)) {
              chunksJson.add(recognizer.result)
            }
            offset += len
          }
          chunksJson.add(recognizer.finalResult)
          VoskJsonResultParser.parseChunks(chunksJson)
        }
      }
    } catch (e: UnsatisfiedLinkError) {
      VoskRecognitionOutcome.ModelUnavailable(
        "Vosk native JNI library (libvosk.so) is unavailable in this runtime (${e.message ?: "JVM"}).",
      )
    } catch (e: NoClassDefFoundError) {
      VoskRecognitionOutcome.ModelUnavailable(
        "Vosk native runtime could not initialize (${e.message ?: "NoClassDefFoundError"}).",
      )
    } catch (e: Throwable) {
      VoskRecognitionOutcome.Error("Vosk offline recognition failed: ${e.message ?: e::class.java.simpleName}")
    }
  }
}
