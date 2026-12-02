package com.akstudio.animate.core.model

import kotlinx.serialization.Serializable

const val AKANI_SCHEMA_VERSION = 1

@Serializable
data class ProjectOnionSkinSettings(
  val enabled: Boolean = false,
  val framesBefore: Int = 2,
  val framesAfter: Int = 2,
  val beforeTintArgb: Long = 0xFF29B6F6,
  val afterTintArgb: Long = 0xFFFF7043,
  val baseOpacity: Float = 0.28f,
)

@Serializable
data class TimelinePlaybackSettings(
  val isLooping: Boolean = true,
  val startFrame: Int = 1,
  val endFrame: Int? = null,
)

@Serializable
data class AnimationProject(
  val schemaVersion: Int = AKANI_SCHEMA_VERSION,
  val projectId: String,
  val projectName: String,
  val canvasWidth: Int = 1920,
  val canvasHeight: Int = 1080,
  val fps: Int = 24,
  val background: StageBackground = StageBackground(),
  val scenes: List<Scene> = emptyList(),
  val activeSceneId: String = "",
  val symbols: List<Symbol> = emptyList(),
  val assets: List<AssetItem> = emptyList(),
  val libraryFolders: List<LibraryFolder> = emptyList(),
  val audioTracks: List<AudioTrack> = emptyList(),
  val exportSettings: ExportSettings = ExportSettings(),
  val onionSkinSettings: ProjectOnionSkinSettings = ProjectOnionSkinSettings(),
  val playbackSettings: TimelinePlaybackSettings = TimelinePlaybackSettings(),
  val audioMixer: AudioMixerSettings = AudioMixerSettings(),
  val waveformCaches: List<AudioWaveformCache> = emptyList(),
  val voiceRecordings: List<VoiceRecordingMeta> = emptyList(),
  val speechAnalyses: List<SpeechAnalysisResult> = emptyList(),
  val phonemeVisemeConfig: PhonemeVisemeMappingConfig = PhonemeVisemeMappingConfig(),
  val mouthLibraries: List<CharacterMouthLibrary> = emptyList(),
  val lipSyncTracks: List<CharacterLipSyncTrack> = emptyList(),
  val facialTracks: List<CharacterFacialTrack> = emptyList(),
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
  val appVersion: String = "1.0.0",
  val metadataExtras: Map<String, String> = emptyMap(),
) {
  val activeScene: Scene?
    get() = scenes.firstOrNull { it.sceneId == activeSceneId } ?: scenes.firstOrNull()
}

@Serializable
data class StageBackground(
  val mode: BackgroundMode = BackgroundMode.WHITE,
  val colorArgb: Long = 0xFFFFFFFF,
  val secondaryCheckerColorArgb: Long = 0xFFE2E6EE,
)

@Serializable
enum class BackgroundMode {
  WHITE,
  TRANSPARENT,
  CUSTOM,
}

@Serializable
data class Scene(
  val sceneId: String,
  val sceneName: String,
  val layers: List<AnimationLayer> = emptyList(),
  val totalFrames: Int = 120,
  val currentFrame: Int = 1,
  val rigs: List<CharacterRig> = emptyList(),
)

@Serializable
data class AnimationLayer(
  val layerId: String,
  val layerName: String,
  val layerType: LayerType = LayerType.NORMAL,
  val isVisible: Boolean = true,
  val isLocked: Boolean = false,
  val isExpanded: Boolean = true,
  val parentFolderId: String? = null,
  val outlineColorArgb: Long = 0xFF00D2FF,
  val opacity: Float = 1f,
  val frames: List<AnimationFrame> = emptyList(),
)

@Serializable
enum class LayerType {
  NORMAL,
  FOLDER,
  GUIDE,
  MASK,
  MASKED,
  AUDIO,
}

@Serializable
data class AnimationFrame(
  val frameNumber: Int,
  val frameType: FrameType = FrameType.KEYFRAME,
  val durationFrames: Int = 1,
  val label: String = "",
  val objects: List<AnimationObject> = emptyList(),
  val tweenData: TweenData? = null,
  val notes: String = "",
  val rigKeyframes: List<RigKeyframeState> = emptyList(),
)

@Serializable
enum class FrameType {
  KEYFRAME,
  BLANK_KEYFRAME,
  EXTENDED,
}

@Serializable
enum class FillType {
  NONE,
  SOLID,
  LINEAR_GRADIENT,
  RADIAL_GRADIENT,
}

@Serializable
data class GradientStop(
  val offset: Float,
  val colorArgb: Long,
)

@Serializable
data class FillStyle(
  val type: FillType = FillType.SOLID,
  val colorArgb: Long = 0xFF00D2FF,
  val secondaryColorArgb: Long = 0xFF6C63FF,
  val gradientAngleDegrees: Float = 0f,
  val opacity: Float = 1f,
  val stops: List<GradientStop> = emptyList(),
)

@Serializable
enum class StrokeType {
  NONE,
  SOLID,
}

@Serializable
enum class StrokeCapStyle {
  BUTT,
  ROUND,
  SQUARE,
}

@Serializable
enum class StrokeJoinStyle {
  MITER,
  ROUND,
  BEVEL,
}

@Serializable
data class StrokeStyle(
  val type: StrokeType = StrokeType.SOLID,
  val colorArgb: Long = 0xFF141821,
  val width: Float = 4f,
  val opacity: Float = 1f,
  val cap: StrokeCapStyle = StrokeCapStyle.ROUND,
  val join: StrokeJoinStyle = StrokeJoinStyle.ROUND,
)

@Serializable
data class AnimationObject(
  val objectId: String,
  val name: String = "Object",
  val objectType: ObjectType,
  val x: Float = 0f,
  val y: Float = 0f,
  val width: Float = 0f,
  val height: Float = 0f,
  val rotationDegrees: Float = 0f,
  val scaleX: Float = 1f,
  val scaleY: Float = 1f,
  val opacity: Float = 1f,
  val fillColorArgb: Long? = 0xFF00D2FF,
  val strokeColorArgb: Long? = 0xFF141821,
  val strokeWidth: Float = 4f,
  val points: List<PathPoint> = emptyList(),
  val isClosedPath: Boolean = false,
  val polygonSides: Int = 5,
  val textContent: String = "",
  val textSizeSp: Float = 42f,
  val assetId: String? = null,
  val symbolId: String? = null,
  val blendMode: String = "NORMAL",
  val isVisible: Boolean = true,
  val pivotOffsetX: Float = 0.5f,
  val pivotOffsetY: Float = 0.5f,
  val cornerRadius: Float = 0f,
  val isStarShape: Boolean = false,
  val starInnerRatio: Float = 0.45f,
  val brushPresetId: String = "round",
  val smoothingLevel: Float = 0.5f,
  val fillStyle: FillStyle? = null,
  val strokeStyle: StrokeStyle? = null,
  val tintColorArgb: Long? = null,
  val tintAmount: Float = 0f,
  val graphicLoopMode: GraphicLoopMode = GraphicLoopMode.LOOP,
  val symbolStartFrame: Int = 1,
  val buttonState: ButtonState = ButtonState.UP,
  val rigOverrides: List<RigKeyframeState> = emptyList(),
) {
  fun resolvedFillStyle(): FillStyle =
    fillStyle
      ?: if (fillColorArgb == null) {
        FillStyle(type = FillType.NONE)
      } else {
        FillStyle(type = FillType.SOLID, colorArgb = fillColorArgb)
      }

  fun resolvedStrokeStyle(): StrokeStyle =
    strokeStyle
      ?: if (strokeColorArgb == null || strokeWidth <= 0f) {
        StrokeStyle(type = StrokeType.NONE, width = strokeWidth)
      } else {
        StrokeStyle(type = StrokeType.SOLID, colorArgb = strokeColorArgb, width = strokeWidth)
      }
}

@Serializable
enum class ObjectType {
  BRUSH_STROKE,
  PENCIL_STROKE,
  PEN_PATH,
  LINE,
  RECTANGLE,
  OVAL,
  POLYGON,
  TEXT,
  RASTER_IMAGE,
  SYMBOL_INSTANCE,
}

@Serializable
data class PathPoint(
  val x: Float,
  val y: Float,
  val pressure: Float = 1f,
  val controlInX: Float? = null,
  val controlInY: Float? = null,
  val controlOutX: Float? = null,
  val controlOutY: Float? = null,
  val isCorner: Boolean = false,
)

@Serializable
enum class TweenType {
  MOTION,
  CLASSIC,
  SHAPE,
}

@Serializable
enum class MotionPathMode {
  STRAIGHT,
  CURVED,
  BEZIER,
}

@Serializable
data class MotionPathData(
  val mode: MotionPathMode = MotionPathMode.STRAIGHT,
  val points: List<PathPoint> = emptyList(),
  val orientToPath: Boolean = false,
)

@Serializable
enum class MotionTrackProperty {
  POSITION_X,
  POSITION_Y,
  ROTATION,
  SCALE,
  OPACITY,
}

@Serializable
data class TweenPropertyKeyframe(
  val normalizedTime: Float,
  val value: Float,
)

@Serializable
data class TweenPropertyTrack(
  val property: MotionTrackProperty,
  val startNormalizedTime: Float = 0f,
  val endNormalizedTime: Float = 1f,
  val easingType: EasingType? = null,
  val customBezierP1X: Float = 0.25f,
  val customBezierP1Y: Float = 0.1f,
  val customBezierP2X: Float = 0.25f,
  val customBezierP2Y: Float = 1.0f,
  val keyframes: List<TweenPropertyKeyframe> = emptyList(),
)

@Serializable
data class ObjectTweenSnapshot(
  val objectId: String,
  val x: Float,
  val y: Float,
  val scaleX: Float = 1f,
  val scaleY: Float = 1f,
  val rotationDegrees: Float = 0f,
  val opacity: Float = 1f,
)

@Serializable
data class TweenData(
  val startFrame: Int,
  val endFrame: Int,
  val startX: Float = 0f,
  val startY: Float = 0f,
  val startScaleX: Float = 1f,
  val startScaleY: Float = 1f,
  val startRotation: Float = 0f,
  val startOpacity: Float = 1f,
  val endX: Float = 0f,
  val endY: Float = 0f,
  val endScaleX: Float = 1f,
  val endScaleY: Float = 1f,
  val endRotation: Float = 0f,
  val endOpacity: Float = 1f,
  val easingType: EasingType = EasingType.LINEAR,
  val customCurvePoints: List<PathPoint> = emptyList(),
  val tweenType: TweenType = TweenType.CLASSIC,
  val targetObjectIds: List<String> = emptyList(),
  val startObjectsSnapshot: List<ObjectTweenSnapshot> = emptyList(),
  val endObjectsSnapshot: List<ObjectTweenSnapshot> = emptyList(),
  val motionPath: MotionPathData = MotionPathData(),
  val customBezierP1X: Float = 0.25f,
  val customBezierP1Y: Float = 0.1f,
  val customBezierP2X: Float = 0.25f,
  val customBezierP2Y: Float = 1.0f,
  val propertyTracks: List<TweenPropertyTrack> = emptyList(),
)

@Serializable
enum class EasingType {
  LINEAR,
  EASE_IN,
  EASE_OUT,
  EASE_IN_OUT,
  BOUNCE,
  ELASTIC,
  BACK,
  CUBIC_BEZIER,
}

@Serializable
data class Symbol(
  val symbolId: String,
  val symbolName: String,
  val symbolType: SymbolType = SymbolType.GRAPHIC,
  val layers: List<AnimationLayer> = emptyList(),
  val totalFrames: Int = 1,
  val registrationX: Float = 0.5f,
  val registrationY: Float = 0.5f,
  val folderId: String? = null,
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
  val rigs: List<CharacterRig> = emptyList(),
)

@Serializable
enum class SymbolType {
  GRAPHIC,
  MOVIE_CLIP,
  BUTTON,
}

@Serializable
enum class ButtonState(val frameNumber: Int, val label: String) {
  UP(1, "Up"),
  OVER(2, "Over"),
  DOWN(3, "Down"),
  HIT(4, "Hit"),
}

@Serializable
enum class GraphicLoopMode(val label: String) {
  LOOP("Loop"),
  PLAY_ONCE("Play Once"),
  SINGLE_FRAME("Single Frame"),
}

@Serializable
enum class RegistrationPointPreset(
  val normX: Float,
  val normY: Float,
  val shortLabel: String,
) {
  TOP_LEFT(0f, 0f, "TL"),
  TOP_CENTER(0.5f, 0f, "TC"),
  TOP_RIGHT(1f, 0f, "TR"),
  CENTER_LEFT(0f, 0.5f, "CL"),
  CENTER(0.5f, 0.5f, "C"),
  CENTER_RIGHT(1f, 0.5f, "CR"),
  BOTTOM_LEFT(0f, 1f, "BL"),
  BOTTOM_CENTER(0.5f, 1f, "BC"),
  BOTTOM_RIGHT(1f, 1f, "BR"),
}

@Serializable
data class LibraryFolder(
  val folderId: String,
  val name: String,
  val parentFolderId: String? = null,
  val createdAtMillis: Long = 0L,
)

@Serializable
data class AssetItem(
  val assetId: String,
  val name: String,
  val assetType: AssetType,
  val relativePath: String,
  val mimeType: String = "image/png",
  val widthPx: Int = 0,
  val heightPx: Int = 0,
  val durationMs: Long = 0L,
  val fileSizeBytes: Long = 0L,
  val folderId: String? = null,
  val parsedObjects: List<AnimationObject> = emptyList(),
  val addedAtMillis: Long = 0L,
)

@Serializable
enum class AssetType {
  IMAGE,
  AUDIO,
  FONT,
  VECTOR,
}

@Serializable
data class AudioTrack(
  val trackId: String,
  val name: String,
  val assetId: String = "",
  val startFrame: Int = 1,
  val volume: Float = 1f,
  val isMuted: Boolean = false,
  val syncMode: String = "STREAM",
  val pan: Float = 0f,
  val isSolo: Boolean = false,
  val isLocked: Boolean = false,
  val isVisible: Boolean = true,
  val colorArgb: Long = 0xFF38BDF8,
  val clips: List<AudioClip> = emptyList(),
)

@Serializable
data class ExportSettings(
  val resolution: ExportResolution = ExportResolution.FHD_1080P,
  val format: ExportFormat = ExportFormat.MP4,
  val fpsOverride: Int? = null,
  val includeAudio: Boolean = true,
  val transparentBackground: Boolean = false,
  val qualityPercent: Int = 90,
  val videoCodec: VideoCodecOption = VideoCodecOption.H264_AVC,
  val bitratePreset: ExportBitratePreset = ExportBitratePreset.HIGH,
  val customBitrateKbps: Int = 12_000,
  val audioBitrateKbps: Int = 192,
  val gifLoopForever: Boolean = true,
  val saveToGallery: Boolean = true,
  val startFrame: Int = 1,
  val endFrame: Int? = null,
)

@Serializable
enum class ExportResolution(
  val widthPx: Int,
  val heightPx: Int,
  val displayLabel: String,
) {
  HD_720P(1280, 720, "720p HD"),
  FHD_1080P(1920, 1080, "1080p Full HD"),
  UHD_4K(3840, 2160, "4K UHD"),
  PROJECT_NATIVE(0, 0, "Project Native"),
}

@Serializable
enum class ExportFormat(val extension: String, val displayLabel: String) {
  MP4("mp4", "MP4 Video"),
  GIF("gif", "Animated GIF"),
  PNG("png", "PNG Image"),
  PNG_SEQUENCE("zip", "PNG Sequence"),
}
