package com.akstudio.animate.feature.audio.speech

import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.model.SpeechModelInstallState
import com.akstudio.animate.core.model.SpeechModelInstallStatus
import com.akstudio.animate.core.model.SpeechModelSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

@Serializable
data class InstalledModelManifest(
  val modelId: String,
  val version: String,
  val languageCode: String,
  val installedAtMillis: Long,
)

object SpeechModelCatalog {
  val englishSmall =
    SpeechModelSpec(
      modelId = "vosk-model-small-en-us-0.15",
      displayName = "Vosk Small English (en-US)",
      languageCode = "en-US",
      languageLabel = "English (US)",
      version = "0.15",
      downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
      expectedBytes = 41_200_000L,
      requiredMarkers = listOf("am/final.mdl", "conf/mfcc.conf"),
    )

  val hindiSmall =
    SpeechModelSpec(
      modelId = "vosk-model-small-hi-0.22",
      displayName = "Vosk Small Hindi (hi-IN)",
      languageCode = "hi-IN",
      languageLabel = "Hindi (IN)",
      version = "0.22",
      downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
      expectedBytes = 43_800_000L,
      requiredMarkers = listOf("am/final.mdl", "conf/mfcc.conf"),
    )

  val allModels: List<SpeechModelSpec> = listOf(englishSmall, hindiSmall)

  fun findByLanguage(languageCode: String): SpeechModelSpec? {
    val norm = languageCode.trim().lowercase()
    return allModels.firstOrNull { it.languageCode.lowercase() == norm }
      ?: allModels.firstOrNull { norm.startsWith(it.languageCode.substringBefore('-').lowercase()) }
  }

  fun findById(modelId: String): SpeechModelSpec? =
    allModels.firstOrNull { it.modelId == modelId }
}

class SpeechModelManager(
  private val modelsRootDir: File,
  private val catalog: List<SpeechModelSpec> = SpeechModelCatalog.allModels,
  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(120, TimeUnit.SECONDS)
      .build(),
  private val dispatchers: AppDispatchers = AppDispatchers(),
) {
  private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
  private val _states = MutableStateFlow<List<SpeechModelInstallState>>(emptyList())
  val states: StateFlow<List<SpeechModelInstallState>> = _states.asStateFlow()

  init {
    refreshStates()
  }

  fun refreshStates(): List<SpeechModelInstallState> {
    val list = catalog.map { inspectModel(it) }
    _states.value = list
    return list
  }

  fun inspectModel(spec: SpeechModelSpec): SpeechModelInstallState {
    val dir = File(modelsRootDir, spec.modelId)
    if (!dir.exists() || !dir.isDirectory) {
      return SpeechModelInstallState(
        spec = spec,
        status = SpeechModelInstallStatus.NOT_INSTALLED,
        statusMessage = "Model not downloaded. Tap Install (~${spec.expectedBytes / (1024 * 1024)} MB) for offline ASR.",
      )
    }

    val missingMarkers =
      spec.requiredMarkers.filter { marker ->
        val f = File(dir, marker)
        !f.exists() || f.length() <= 0L
      }
    if (missingMarkers.isNotEmpty()) {
      return SpeechModelInstallState(
        spec = spec,
        status = SpeechModelInstallStatus.CORRUPT,
        installedSizeBytes = computeDirBytes(dir),
        localPath = dir.absolutePath,
        statusMessage = "Incomplete or corrupt model files (missing: ${missingMarkers.joinToString()}).",
      )
    }

    val manifestFile = File(dir, MANIFEST_FILE)
    val manifest =
      if (manifestFile.exists()) {
        runCatching { json.decodeFromString<InstalledModelManifest>(manifestFile.readText()) }.getOrNull()
      } else null

    val installedVer = manifest?.version ?: spec.version
    val sizeBytes = computeDirBytes(dir)
    val isOutdated = manifest != null && installedVer != spec.version
    return SpeechModelInstallState(
      spec = spec,
      status = if (isOutdated) SpeechModelInstallStatus.UPDATE_AVAILABLE else SpeechModelInstallStatus.INSTALLED,
      installedVersion = installedVer,
      installedSizeBytes = sizeBytes,
      progress = 1f,
      localPath = dir.absolutePath,
      statusMessage =
        if (isOutdated) "Installed v$installedVer (update v${spec.version} available)."
        else "Installed v$installedVer (${formatSizeLabel(sizeBytes)}).",
    )
  }

  fun resolveInstalledModelDir(languageCode: String): File? {
    val spec = SpeechModelCatalog.findByLanguage(languageCode) ?: return null
    val state = inspectModel(spec)
    if (state.status != SpeechModelInstallStatus.INSTALLED && state.status != SpeechModelInstallStatus.UPDATE_AVAILABLE) {
      return null
    }
    return state.localPath?.let(::File)?.takeIf { it.exists() && it.isDirectory }
  }

  suspend fun downloadAndInstallModel(
    modelId: String,
    downloadUrlOverride: String? = null,
  ): SpeechModelInstallState =
    withContext(dispatchers.io) {
      val spec = catalog.firstOrNull { it.modelId == modelId }
        ?: return@withContext SpeechModelInstallState(
          spec = SpeechModelSpec(modelId, modelId, "en-US", "Unknown", "0", "", 0L),
          status = SpeechModelInstallStatus.ERROR,
          statusMessage = "Unknown speech model '$modelId'.",
        )

      val url = (downloadUrlOverride ?: spec.downloadUrl).trim()
      if (!isSafeDownloadUrl(url)) {
        val errState =
          SpeechModelInstallState(
            spec = spec,
            status = SpeechModelInstallStatus.ERROR,
            statusMessage = "Rejected insecure model download URL. HTTPS is required.",
          )
        upsertState(errState)
        return@withContext errState
      }

      upsertState(
        SpeechModelInstallState(
          spec = spec,
          status = SpeechModelInstallStatus.DOWNLOADING,
          progress = 0.02f,
          statusMessage = "Connecting to download ${spec.displayName} v${spec.version}...",
        ),
      )

      try {
        val req = Request.Builder().url(url).get().build()
        httpClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) {
            val fail =
              SpeechModelInstallState(
                spec = spec,
                status = SpeechModelInstallStatus.ERROR,
                statusMessage = "Download failed (HTTP ${resp.code}). Check network and retry.",
              )
            upsertState(fail)
            return@withContext fail
          }
          val body = resp.body
            ?: run {
              val fail =
                SpeechModelInstallState(
                  spec = spec,
                  status = SpeechModelInstallStatus.ERROR,
                  statusMessage = "Empty HTTP response while downloading ${spec.displayName}.",
                )
              upsertState(fail)
              return@withContext fail
            }
          val contentLen = body.contentLength().takeIf { it > 0L } ?: spec.expectedBytes
          body.byteStream().use { stream ->
            return@withContext installModelFromZipStreamInternal(spec, stream, contentLen)
          }
        }
      } catch (e: Exception) {
        val fail =
          SpeechModelInstallState(
            spec = spec,
            status = SpeechModelInstallStatus.ERROR,
            statusMessage = "Download error: ${e.message ?: e::class.java.simpleName}",
          )
        upsertState(fail)
        fail
      }
    }

  suspend fun installModelFromZipStream(
    modelId: String,
    zipInputStream: InputStream,
    expectedTotalBytes: Long = 0L,
  ): SpeechModelInstallState =
    withContext(dispatchers.io) {
      val spec = catalog.firstOrNull { it.modelId == modelId }
        ?: return@withContext SpeechModelInstallState(
          spec = SpeechModelSpec(modelId, modelId, "en-US", "Unknown", "0", "", 0L),
          status = SpeechModelInstallStatus.ERROR,
          statusMessage = "Unknown speech model '$modelId'.",
        )
      installModelFromZipStreamInternal(spec, zipInputStream, expectedTotalBytes)
    }

  private fun installModelFromZipStreamInternal(
    spec: SpeechModelSpec,
    zipInputStream: InputStream,
    expectedTotalBytes: Long,
  ): SpeechModelInstallState {
    modelsRootDir.mkdirs()
    val stagingDir = File(modelsRootDir, ".staging_${spec.modelId}_${System.nanoTime()}")
    stagingDir.mkdirs()
    val canonicalStaging = stagingDir.canonicalFile

    try {
      var bytesExtracted = 0L
      val buffer = ByteArray(16 * 1024)
      ZipInputStream(zipInputStream).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          val entryName = entry.name.trimStart('/')
          if (entryName.isNotEmpty()) {
            val outFile = File(stagingDir, entryName)
            val canonicalOut = outFile.canonicalFile
            val stagingPrefix = canonicalStaging.path + File.separator
            if (canonicalOut != canonicalStaging && !canonicalOut.path.startsWith(stagingPrefix)) {
              throw SecurityException("Blocked unsafe ZIP path traversal entry: ${entry.name}")
            }
            if (entry.isDirectory) {
              canonicalOut.mkdirs()
            } else {
              canonicalOut.parentFile?.mkdirs()
              FileOutputStream(canonicalOut).use { fos ->
                while (true) {
                  val n = zis.read(buffer)
                  if (n <= 0) break
                  fos.write(buffer, 0, n)
                  bytesExtracted += n
                  if (expectedTotalBytes > 0L) {
                    val pct = (bytesExtracted.toFloat() / (expectedTotalBytes * 2f)).coerceIn(0.05f, 0.9f)
                    upsertState(
                      SpeechModelInstallState(
                        spec = spec,
                        status = SpeechModelInstallStatus.DOWNLOADING,
                        progress = pct,
                        statusMessage = "Installing ${spec.displayName}...",
                      ),
                    )
                  }
                }
              }
            }
          }
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }

      upsertState(
        SpeechModelInstallState(
          spec = spec,
          status = SpeechModelInstallStatus.VERIFYING,
          progress = 0.95f,
          statusMessage = "Verifying ${spec.displayName} v${spec.version}...",
        ),
      )

      // Unwrap nested root directory (official Vosk archives wrap files inside <model-name>/)
      val topEntries = stagingDir.listFiles().orEmpty()
      val contentSourceDir =
        if (topEntries.size == 1 && topEntries[0].isDirectory) topEntries[0] else stagingDir

      val missingMarkers =
        spec.requiredMarkers.filter { marker ->
          val f = File(contentSourceDir, marker)
          !f.exists() || f.length() <= 0L
        }
      if (missingMarkers.isNotEmpty()) {
        val corruptState =
          SpeechModelInstallState(
            spec = spec,
            status = SpeechModelInstallStatus.CORRUPT,
            statusMessage = "Extracted archive failed verification (missing: ${missingMarkers.joinToString()}).",
          )
        upsertState(corruptState)
        return corruptState
      }

      val targetDir = File(modelsRootDir, spec.modelId)
      if (targetDir.exists()) targetDir.deleteRecursively()
      targetDir.mkdirs()
      contentSourceDir.copyRecursively(targetDir, overwrite = true)

      val manifest =
        InstalledModelManifest(
          modelId = spec.modelId,
          version = spec.version,
          languageCode = spec.languageCode,
          installedAtMillis = System.currentTimeMillis(),
        )
      File(targetDir, MANIFEST_FILE).writeText(json.encodeToString(manifest))

      val installed = inspectModel(spec)
      upsertState(installed)
      return installed
    } catch (e: SecurityException) {
      val fail =
        SpeechModelInstallState(
          spec = spec,
          status = SpeechModelInstallStatus.CORRUPT,
          statusMessage = e.message ?: "Blocked unsafe model archive.",
        )
      upsertState(fail)
      return fail
    } catch (e: IOException) {
      val fail =
        SpeechModelInstallState(
          spec = spec,
          status = SpeechModelInstallStatus.CORRUPT,
          statusMessage = "Corrupt or unreadable model ZIP: ${e.message}",
        )
      upsertState(fail)
      return fail
    } finally {
      stagingDir.deleteRecursively()
    }
  }

  fun deleteModel(modelId: String): SpeechModelInstallState? {
    val spec = catalog.firstOrNull { it.modelId == modelId } ?: return null
    val dir = File(modelsRootDir, spec.modelId)
    if (dir.exists()) dir.deleteRecursively()
    val updated = inspectModel(spec)
    upsertState(updated)
    return updated
  }

  private fun upsertState(next: SpeechModelInstallState) {
    _states.update { current ->
      if (current.any { it.spec.modelId == next.spec.modelId }) {
        current.map { if (it.spec.modelId == next.spec.modelId) next else it }
      } else {
        (current + next)
      }
    }
  }

  private fun computeDirBytes(dir: File): Long =
    dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

  private fun formatSizeLabel(bytes: Long): String {
    val kb = bytes / 1024L
    val mb = bytes / (1024L * 1024L)
    return when {
      mb >= 1L -> "$mb MB"
      kb >= 1L -> "$kb KB"
      else -> "$bytes B"
    }
  }

  private fun isSafeDownloadUrl(url: String): Boolean {
    val lower = url.lowercase()
    return lower.startsWith("https://") ||
      lower.startsWith("http://127.0.0.1") ||
      lower.startsWith("http://localhost")
  }

  companion object {
    const val MANIFEST_FILE = "ak_model_manifest.json"
  }
}
