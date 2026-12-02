package com.akstudio.animate.core.model

import kotlinx.serialization.Serializable

@Serializable
data class AudioClip(
  val clipId: String,
  val name: String,
  val assetId: String,
  val startTimeMs: Long = 0L,
  val trimStartMs: Long = 0L,
  val durationMs: Long = 0L,
  val sourceDurationMs: Long = 0L,
  val volume: Float = 1f,
  val gainDb: Float = 0f,
  val fadeInMs: Long = 0L,
  val fadeOutMs: Long = 0L,
  val loopCount: Int = 1,
  val isMuted: Boolean = false,
  val isLocked: Boolean = false,
  val linkedSceneId: String? = null,
) {
  val totalPlayDurationMs: Long
    get() = (durationMs.coerceAtLeast(0L) * loopCount.coerceAtLeast(1))

  val endTimeMs: Long
    get() = startTimeMs + totalPlayDurationMs
}

@Serializable
data class AudioWaveformCache(
  val assetId: String,
  val sampleRateHz: Int = 44100,
  val channels: Int = 1,
  val durationMs: Long = 0L,
  val peaksPerSecond: Int = 50,
  val peaks: List<Float> = emptyList(),
)

@Serializable
data class AudioMixerSettings(
  val masterVolume: Float = 1f,
  val masterMuted: Boolean = false,
  val limiterEnabled: Boolean = true,
  val lipSyncFrameOffsetMs: Long = 0L,
)

@Serializable
data class VoiceRecordingMeta(
  val recordingId: String,
  val name: String,
  val assetId: String,
  val durationMs: Long = 0L,
  val sampleRateHz: Int = 44100,
  val recordedAtMillis: Long = 0L,
)

@Serializable
enum class SpeechAnalysisMode(val label: String) {
  OFFLINE("Offline"),
  ONLINE("Online AI"),
}

@Serializable
enum class SpeechAnalysisStatus {
  IDLE,
  ANALYZING,
  SUCCESS,
  MODEL_UNAVAILABLE,
  NETWORK_ERROR,
  INVALID_AUDIO,
  CONFIG_REQUIRED,
  AUTH_ERROR,
  RATE_LIMITED,
}

@Serializable
enum class OfflineSpeechEngineMode(val label: String) {
  VOSK_ASR("Vosk Offline ASR"),
  ACOUSTIC_FORMANT("Acoustic Formant DSP"),
}

@Serializable
enum class SpeechModelInstallStatus(val label: String) {
  NOT_INSTALLED("Not Installed"),
  DOWNLOADING("Downloading"),
  VERIFYING("Verifying"),
  INSTALLED("Installed"),
  UPDATE_AVAILABLE("Update Available"),
  CORRUPT("Corrupt"),
  ERROR("Error"),
}

@Serializable
data class SpeechModelSpec(
  val modelId: String,
  val displayName: String,
  val languageCode: String,
  val languageLabel: String,
  val version: String,
  val downloadUrl: String,
  val expectedBytes: Long,
  val requiredMarkers: List<String> = emptyList(),
)

@Serializable
data class SpeechModelInstallState(
  val spec: SpeechModelSpec,
  val status: SpeechModelInstallStatus = SpeechModelInstallStatus.NOT_INSTALLED,
  val installedVersion: String? = null,
  val installedSizeBytes: Long = 0L,
  val progress: Float = 0f,
  val statusMessage: String = "",
  val localPath: String? = null,
)

@Serializable
data class WordTimestamp(
  val wordId: String,
  val word: String,
  val startMs: Long,
  val endMs: Long,
  val confidence: Float = 1f,
)

@Serializable
data class PhonemeTimestamp(
  val phonemeId: String,
  val phoneme: String,
  val word: String = "",
  val startMs: Long,
  val endMs: Long,
  val confidence: Float = 1f,
)

@Serializable
data class SpeechSegment(
  val segmentId: String,
  val startMs: Long,
  val endMs: Long,
  val isSpeech: Boolean,
  val averageRms: Float = 0f,
  val label: String = "",
)

@Serializable
data class SpeechAnalysisResult(
  val analysisId: String,
  val assetId: String,
  val clipId: String? = null,
  val mode: SpeechAnalysisMode = SpeechAnalysisMode.OFFLINE,
  val status: SpeechAnalysisStatus = SpeechAnalysisStatus.IDLE,
  val statusMessage: String = "",
  val languageCode: String = "en-US",
  val transcript: String = "",
  val words: List<WordTimestamp> = emptyList(),
  val phonemes: List<PhonemeTimestamp> = emptyList(),
  val segments: List<SpeechSegment> = emptyList(),
  val analyzedAtMillis: Long = 0L,
  val engineUsed: String = "",
  val isAcousticOnly: Boolean = false,
)

@Serializable
enum class Viseme(
  val code: String,
  val label: String,
  val defaultAperture: Float,
  val defaultWidth: Float,
  val defaultRoundness: Float,
) {
  REST("REST", "Rest", 0.04f, 0.56f, 0.1f),
  CLOSED("CLOSED", "Closed", 0.0f, 0.54f, 0.05f),
  OPEN("OPEN", "Open", 0.72f, 0.62f, 0.3f),
  WIDE("WIDE", "Wide", 0.42f, 0.88f, 0.05f),
  NARROW("NARROW", "Narrow", 0.25f, 0.38f, 0.45f),
  ROUND("ROUND", "Round", 0.48f, 0.44f, 0.9f),
  OVAL("OVAL", "Oval", 0.64f, 0.52f, 0.68f),
  F_V("F_V", "F / V", 0.16f, 0.62f, 0.1f),
  L("L", "L", 0.36f, 0.60f, 0.2f),
  M_B_P("M_B_P", "M / B / P", 0.02f, 0.58f, 0.05f),
  E("E", "E", 0.34f, 0.80f, 0.12f),
  A("A", "A", 0.78f, 0.72f, 0.25f),
  O("O", "O", 0.66f, 0.48f, 0.85f),
  U("U", "U", 0.34f, 0.32f, 0.96f),
  TH("TH", "TH", 0.22f, 0.64f, 0.1f),
  SMILE("SMILE", "Smile", 0.24f, 0.92f, 0.05f),
}

@Serializable
data class PhonemeVisemeMappingConfig(
  val configId: String = "default_viseme_map",
  val name: String = "Standard Animation 16-Viseme Map",
  val rules: Map<String, Viseme> = emptyMap(),
)

@Serializable
data class LipSyncKeyframe(
  val keyframeId: String,
  val timeMs: Long,
  val durationMs: Long = 70L,
  val viseme: Viseme = Viseme.REST,
  val phoneme: String = "",
  val word: String = "",
  val intensity: Float = 1f,
  val smoothing: Float = 0.25f,
  val isManualOverride: Boolean = false,
)

@Serializable
enum class MouthSymbolSourceType {
  DEFAULT_PRESET,
  PROJECT_SYMBOL,
  CUSTOM_VECTOR,
}

@Serializable
data class MouthShapeAsset(
  val shapeId: String,
  val viseme: Viseme,
  val label: String,
  val sourceType: MouthSymbolSourceType = MouthSymbolSourceType.DEFAULT_PRESET,
  val symbolId: String? = null,
  val customObjects: List<AnimationObject> = emptyList(),
)

@Serializable
data class CharacterMouthLibrary(
  val libraryId: String,
  val characterId: String,
  val characterName: String,
  val shapes: Map<Viseme, MouthShapeAsset> = emptyMap(),
  val mouthWidth: Float = 86f,
  val mouthHeight: Float = 54f,
  val lipColorArgb: Long = 0xFFD94A5A,
  val innerMouthColorArgb: Long = 0xFF420D1A,
  val teethColorArgb: Long = 0xFFF8FAFC,
  val tongueColorArgb: Long = 0xFFFB7185,
)

@Serializable
data class CharacterLipSyncTrack(
  val lipSyncTrackId: String,
  val characterId: String,
  val characterName: String,
  val rigId: String? = null,
  val targetLayerId: String = "",
  val targetObjectId: String? = null,
  val anchorX: Float = 960f,
  val anchorY: Float = 540f,
  val audioTrackId: String? = null,
  val audioClipId: String? = null,
  val mouthLibraryId: String = "",
  val keyframes: List<LipSyncKeyframe> = emptyList(),
  val timingOffsetMs: Long = 0L,
  val transitionSmoothing: Float = 0.3f,
  val globalIntensity: Float = 1f,
  val isEnabled: Boolean = true,
  val isAutoSync: Boolean = true,
  val lastSpeechAnalysisId: String? = null,
)

@Serializable
enum class FacialExpressionPreset(val label: String) {
  NEUTRAL("Neutral"),
  HAPPY("Happy"),
  SAD("Sad"),
  SURPRISED("Surprised"),
  ANGRY("Angry"),
  WINK("Wink"),
  THINKING("Thinking"),
}

@Serializable
data class FacialKeyframe(
  val keyframeId: String,
  val frameNumber: Int,
  val jawOpenOffset: Float = 0f,
  val headTiltDeg: Float = 0f,
  val headNodDeg: Float = 0f,
  val eyebrowLift: Float = 0f,
  val eyeBlinkLeft: Float = 0f,
  val eyeBlinkRight: Float = 0f,
  val expression: FacialExpressionPreset = FacialExpressionPreset.NEUTRAL,
)

@Serializable
data class CharacterFacialTrack(
  val facialTrackId: String,
  val characterId: String,
  val rigId: String? = null,
  val autoJawFromLipSync: Boolean = true,
  val jawSensitivity: Float = 0.65f,
  val keyframes: List<FacialKeyframe> = emptyList(),
)
