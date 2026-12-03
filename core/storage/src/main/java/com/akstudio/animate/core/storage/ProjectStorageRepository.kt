package com.akstudio.animate.core.storage

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.akstudio.animate.core.common.AppDispatchers
import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.common.SvgVectorParser
import com.akstudio.animate.core.database.ProjectIndexEntity
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.ProjectFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ProjectStorageRepository(
  private val context: Context,
  private val indexRepository: ProjectIndexRepository,
  private val dispatchers: AppDispatchers = AppDispatchers(),
) {
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
  }

  private val projectsRootDir: File
    get() = File(context.filesDir, "ak_projects").apply { mkdirs() }

  private val backupsRootDir: File
    get() = File(context.filesDir, "ak_backups").apply { mkdirs() }

  private val settingsFile: File
    get() = File(context.filesDir, "studio_settings.json")

  val appContext: Context
    get() = context

  val recentProjects: Flow<List<ProjectIndexEntity>> = indexRepository.recentProjects

  fun getProjectAssetsDir(projectId: String): File =
    File(File(projectsRootDir, projectId), "assets").apply { mkdirs() }

  fun resolveAssetFile(projectId: String, asset: AssetItem): File =
    File(getProjectAssetsDir(projectId), asset.relativePath)

  fun findMissingAudioAssets(project: AnimationProject): List<AssetItem> =
    project.assets.filter { asset ->
      asset.assetType == AssetType.AUDIO && !resolveAssetFile(project.projectId, asset).exists()
    }

  fun getProjectArchiveFile(projectId: String): File {
    val dir = File(projectsRootDir, projectId).apply { mkdirs() }
    return File(dir, "$projectId.akani")
  }

  private fun getAutoSaveFile(projectId: String): File {
    val dir = File(projectsRootDir, projectId).apply { mkdirs() }
    return File(dir, "$projectId.akani.autosave")
  }

  /**
   * Imports a ZIP/XFL-based Adobe Animate .fla into the native AKANI project store.
   * The source is copied to cache first; the importer never executes embedded scripts.
   */
  suspend fun importAdobeFla(
    sourceUri: Uri,
    projectName: String,
  ): StudioResult<AnimationProject> =
    withContext(dispatchers.io) {
      val tempFile = File.createTempFile("adobe_fla_import_", ".fla", context.cacheDir)
      try {
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
          FileOutputStream(tempFile).use { output ->
            val buffer = ByteArray(8192)
            var copied = 0L
            while (true) {
              val count = input.read(buffer)
              if (count < 0) break
              copied += count
              require(copied <= 100L * 1024 * 1024) { "FLA file is larger than the 100 MB import limit" }
              output.write(buffer, 0, count)
            }
          }
        } ?: error("Selected FLA file could not be opened")
        val imported = AdobeFlaImporter.import(tempFile, projectName)
        when (val saved = createProject(
          name = imported.projectName,
          width = imported.canvasWidth,
          height = imported.canvasHeight,
          fps = imported.fps,
          projectTemplate = imported,
        )) {
          is StudioResult.Success -> saved
          is StudioResult.Error -> saved
        }
      } catch (e: Exception) {
        StudioResult.Error("Adobe FLA import failed: ${e.message}", e)
      } finally {
        tempFile.delete()
      }
    }

  suspend fun createProject(
    name: String,
    width: Int,
    height: Int,
    fps: Int,
    projectTemplate: AnimationProject? = null,
  ): StudioResult<AnimationProject> =
    withContext(dispatchers.io) {
      try {
        val project =
          projectTemplate?.copy(projectName = name.trim().ifBlank { "Untitled Animation" })
            ?: ProjectFactory.createNewProject(
              projectName = name,
              canvasWidth = width,
              canvasHeight = height,
              fps = fps,
            )
        saveProjectInternal(project, isAutoSave = false)
        StudioResult.Success(project)
      } catch (e: Exception) {
        StudioResult.Error("Failed to create project: ${e.message}", e)
      }
    }

  suspend fun saveProject(project: AnimationProject): StudioResult<AnimationProject> =
    withContext(dispatchers.io) {
      try {
        val updated = project.copy(updatedAtMillis = System.currentTimeMillis())
        saveProjectInternal(updated, isAutoSave = false)
        getAutoSaveFile(updated.projectId).delete()
        indexRepository.updateAutoSave(updated.projectId, hasRecovery = false, autoSavePath = null)
        StudioResult.Success(updated)
      } catch (e: Exception) {
        StudioResult.Error("Failed to save project: ${e.message}", e)
      }
    }

  suspend fun saveProjectAs(
    sourceProject: AnimationProject,
    newName: String,
  ): StudioResult<AnimationProject> =
    withContext(dispatchers.io) {
      try {
        val now = System.currentTimeMillis()
        val newId = IdGenerator.newId("proj")
        val cloned =
          sourceProject.copy(
            projectId = newId,
            projectName = newName.trim().ifBlank { "${sourceProject.projectName} Copy" },
            createdAtMillis = now,
            updatedAtMillis = now,
          )
        val sourceAssets = getProjectAssetsDir(sourceProject.projectId)
        val targetAssets = getProjectAssetsDir(newId)
        if (sourceAssets.exists()) {
          sourceAssets.copyRecursively(targetAssets, overwrite = true)
        }
        saveProjectInternal(cloned, isAutoSave = false)
        StudioResult.Success(cloned)
      } catch (e: Exception) {
        StudioResult.Error("Save As failed: ${e.message}", e)
      }
    }

  suspend fun autoSaveProject(project: AnimationProject): StudioResult<Unit> =
    withContext(dispatchers.io) {
      try {
        val autoSaveFile = getAutoSaveFile(project.projectId)
        writeAkaniZip(
          targetFile = autoSaveFile,
          project = project.copy(updatedAtMillis = System.currentTimeMillis()),
          assetsDir = getProjectAssetsDir(project.projectId),
        )
        indexRepository.updateAutoSave(
          projectId = project.projectId,
          hasRecovery = true,
          autoSavePath = autoSaveFile.absolutePath,
        )
        StudioResult.Success(Unit)
      } catch (e: Exception) {
        StudioResult.Error("Auto-save failed: ${e.message}", e)
      }
    }

  suspend fun openProject(
    projectId: String,
    preferRecovery: Boolean = false,
  ): StudioResult<AnimationProject> =
    withContext(dispatchers.io) {
      try {
        val archiveFile =
          if (preferRecovery && getAutoSaveFile(projectId).exists()) {
            getAutoSaveFile(projectId)
          } else {
            getProjectArchiveFile(projectId)
          }
        if (!archiveFile.exists()) {
          return@withContext StudioResult.Error("Project archive not found for $projectId")
        }
        val project = readAkaniZip(archiveFile, getProjectAssetsDir(projectId))
        StudioResult.Success(project)
      } catch (e: Exception) {
        StudioResult.Error("Failed to open project: ${e.message}", e)
      }
    }

  suspend fun exportAkaniToUri(project: AnimationProject, targetUri: Uri): StudioResult<Unit> =
    withContext(dispatchers.io) {
      try {
        val tempFile = File.createTempFile("export_", ".akani", context.cacheDir)
        writeAkaniZip(tempFile, project, getProjectAssetsDir(project.projectId))
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
          tempFile.inputStream().use { it.copyTo(out) }
        } ?: error("Unable to open destination URI")
        tempFile.delete()
        StudioResult.Success(Unit)
      } catch (e: Exception) {
        StudioResult.Error("Export .akani failed: ${e.message}", e)
      }
    }

  suspend fun createBackup(projectId: String): StudioResult<File> =
    withContext(dispatchers.io) {
      try {
        val source = getProjectArchiveFile(projectId)
        if (!source.exists()) return@withContext StudioResult.Error("No saved archive to back up")
        val backupFile = File(backupsRootDir, "${projectId}_backup_${System.currentTimeMillis()}.akani")
        source.copyTo(backupFile, overwrite = true)
        StudioResult.Success(backupFile)
      } catch (e: Exception) {
        StudioResult.Error("Backup failed: ${e.message}", e)
      }
    }

  suspend fun renameProject(projectId: String, newName: String): StudioResult<Unit> =
    withContext(dispatchers.io) {
      try {
        val cleanName = newName.trim().ifBlank { return@withContext StudioResult.Error("Project name cannot be empty") }
        val openRes = openProject(projectId)
        if (openRes is StudioResult.Success) {
          saveProject(openRes.data.copy(projectName = cleanName))
        } else {
          indexRepository.renameProject(projectId, cleanName)
        }
        StudioResult.Success(Unit)
      } catch (e: Exception) {
        StudioResult.Error("Rename failed: ${e.message}", e)
      }
    }

  suspend fun duplicateProject(projectId: String): StudioResult<AnimationProject> =
    withContext(dispatchers.io) {
      when (val opened = openProject(projectId)) {
        is StudioResult.Error -> opened
        is StudioResult.Success -> saveProjectAs(opened.data, "${opened.data.projectName} Copy")
      }
    }

  suspend fun deleteProject(projectId: String): StudioResult<Unit> =
    withContext(dispatchers.io) {
      try {
        File(projectsRootDir, projectId).deleteRecursively()
        indexRepository.deleteProjectMeta(projectId)
        StudioResult.Success(Unit)
      } catch (e: Exception) {
        StudioResult.Error("Delete failed: ${e.message}", e)
      }
    }

  fun resolveUriDisplayName(uri: Uri, fallback: String): String {
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) {
            val name = cursor.getString(idx)
            if (!name.isNullOrBlank()) return name
          }
        }
      }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
  }

  suspend fun importImageAsset(projectId: String, sourceUri: Uri, displayName: String): StudioResult<AssetItem> =
    importDeviceAsset(projectId = projectId, sourceUri = sourceUri, displayName = displayName)

  suspend fun importDeviceAsset(
    projectId: String,
    sourceUri: Uri,
    displayName: String,
    mimeTypeHint: String? = null,
    folderId: String? = null,
  ): StudioResult<AssetItem> =
    withContext(dispatchers.io) {
      try {
        val resolvedName = resolveUriDisplayName(sourceUri, displayName).ifBlank { "Imported_Asset" }
        val assetId = IdGenerator.newId("asset")
        writeAndBuildAssetItem(
          projectId = projectId,
          assetId = assetId,
          sourceUri = sourceUri,
          displayName = resolvedName,
          mimeTypeHint = mimeTypeHint,
          folderId = folderId,
          addedAtMillis = System.currentTimeMillis(),
        )
      } catch (e: Exception) {
        StudioResult.Error("Failed to import asset: ${e.message}", e)
      }
    }

  suspend fun replaceAssetFile(
    projectId: String,
    existingAsset: AssetItem,
    newSourceUri: Uri,
    newDisplayName: String,
    mimeTypeHint: String? = null,
  ): StudioResult<AssetItem> =
    withContext(dispatchers.io) {
      try {
        val assetsDir = getProjectAssetsDir(projectId)
        val oldFile = File(assetsDir, existingAsset.relativePath)
        val resolvedName = resolveUriDisplayName(newSourceUri, newDisplayName).ifBlank { existingAsset.name }
        val res =
          writeAndBuildAssetItem(
            projectId = projectId,
            assetId = existingAsset.assetId,
            sourceUri = newSourceUri,
            displayName = resolvedName,
            mimeTypeHint = mimeTypeHint,
            folderId = existingAsset.folderId,
            addedAtMillis = existingAsset.addedAtMillis,
          )
        if (res is StudioResult.Success && oldFile.exists() && oldFile.name != res.data.relativePath) {
          oldFile.delete()
        }
        res
      } catch (e: Exception) {
        StudioResult.Error("Failed to replace asset: ${e.message}", e)
      }
    }

  private fun writeAndBuildAssetItem(
    projectId: String,
    assetId: String,
    sourceUri: Uri,
    displayName: String,
    mimeTypeHint: String?,
    folderId: String?,
    addedAtMillis: Long,
  ): StudioResult<AssetItem> {
    val assetsDir = getProjectAssetsDir(projectId)
    val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "$assetId.bin" }
    val fileName = "${assetId}_$safeName"
    val outFile = File(assetsDir, fileName)
    context.contentResolver.openInputStream(sourceUri)?.use { input ->
      FileOutputStream(outFile).use { output -> input.copyTo(output) }
    } ?: return StudioResult.Error("Could not read selected file")

    val detectedMime =
      (context.contentResolver.getType(sourceUri) ?: mimeTypeHint ?: inferMimeFromExtension(displayName)).lowercase()
    val ext = displayName.substringAfterLast('.', "").lowercase()

    val isSvg = detectedMime.contains("svg") || ext == "svg"
    val isAudio = detectedMime.startsWith("audio/") || ext in setOf("mp3", "wav", "ogg", "m4a", "aac")

    val assetType: AssetType
    var widthPx = 0
    var heightPx = 0
    var durationMs = 0L
    var parsedObjects: List<AnimationObject> = emptyList()

    when {
      isSvg -> {
        assetType = AssetType.VECTOR
        val svgText = outFile.readText(Charsets.UTF_8)
        val parsed = SvgVectorParser.parse(svgText)
        widthPx = parsed.widthPx
        heightPx = parsed.heightPx
        parsedObjects = parsed.objects
      }
      isAudio -> {
        assetType = AssetType.AUDIO
        durationMs = extractAudioDurationMs(outFile)
      }
      else -> {
        assetType = AssetType.IMAGE
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(outFile.absolutePath, bounds)
        widthPx = bounds.outWidth.coerceAtLeast(100)
        heightPx = bounds.outHeight.coerceAtLeast(100)
      }
    }

    val item =
      AssetItem(
        assetId = assetId,
        name = displayName,
        assetType = assetType,
        relativePath = fileName,
        mimeType = detectedMime,
        widthPx = widthPx,
        heightPx = heightPx,
        durationMs = durationMs,
        fileSizeBytes = outFile.length(),
        folderId = folderId,
        parsedObjects = parsedObjects,
        addedAtMillis = addedAtMillis,
      )
    return StudioResult.Success(item)
  }

  private fun inferMimeFromExtension(name: String): String =
    when (name.substringAfterLast('.', "").lowercase()) {
      "png" -> "image/png"
      "jpg", "jpeg" -> "image/jpeg"
      "webp" -> "image/webp"
      "svg" -> "image/svg+xml"
      "mp3" -> "audio/mpeg"
      "wav" -> "audio/wav"
      else -> "application/octet-stream"
    }

  private fun extractAudioDurationMs(file: File): Long {
    val retriever = MediaMetadataRetriever()
    val retrieved =
      try {
        retriever.setDataSource(file.absolutePath)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
      } catch (_: Exception) {
        0L
      } finally {
        runCatching { retriever.release() }
      }
    if (retrieved > 0L) return retrieved
    return parseWavDurationMs(file)
  }

  private fun parseWavDurationMs(file: File): Long =
    try {
      if (file.length() < 44L) 0L
      else {
        val header = ByteArray(44)
        file.inputStream().use { it.read(header) }
        val riff = String(header, 0, 4, Charsets.US_ASCII)
        val wave = String(header, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") {
          0L
        } else {
          val byteRate =
            (header[28].toInt() and 0xFF) or
              ((header[29].toInt() and 0xFF) shl 8) or
              ((header[30].toInt() and 0xFF) shl 16) or
              ((header[31].toInt() and 0xFF) shl 24)
          val dataSize =
            (header[40].toInt() and 0xFF) or
              ((header[41].toInt() and 0xFF) shl 8) or
              ((header[42].toInt() and 0xFF) shl 16) or
              ((header[43].toInt() and 0xFF) shl 24)
          if (byteRate <= 0) 0L
          else ((dataSize.toLong().coerceAtLeast(0L) * 1000L) / byteRate.toLong()).coerceAtLeast(0L)
        }
      }
    } catch (_: Exception) {
      0L
    }

  suspend fun loadSettings(): StudioSettingsData =
    withContext(dispatchers.io) {
      try {
        if (!settingsFile.exists()) return@withContext StudioSettingsData()
        json.decodeFromString<StudioSettingsData>(settingsFile.readText())
      } catch (_: Exception) {
        StudioSettingsData()
      }
    }

  suspend fun saveSettings(settings: StudioSettingsData) =
    withContext(dispatchers.io) {
      settingsFile.writeText(json.encodeToString(settings))
    }

  private suspend fun saveProjectInternal(project: AnimationProject, isAutoSave: Boolean) {
    val archiveFile = if (isAutoSave) getAutoSaveFile(project.projectId) else getProjectArchiveFile(project.projectId)
    val assetsDir = getProjectAssetsDir(project.projectId)
    writeAkaniZip(archiveFile, project, assetsDir)
    indexRepository.upsertProjectMeta(
      ProjectIndexEntity(
        projectId = project.projectId,
        projectName = project.projectName,
        filePath = archiveFile.absolutePath,
        canvasWidth = project.canvasWidth,
        canvasHeight = project.canvasHeight,
        fps = project.fps,
        sceneCount = project.scenes.size,
        hasAutoSaveRecovery = false,
        autoSavePath = null,
        createdAtMillis = project.createdAtMillis,
        updatedAtMillis = project.updatedAtMillis,
      ),
    )
  }

  private fun writeAkaniZip(targetFile: File, project: AnimationProject, assetsDir: File) {
    targetFile.parentFile?.mkdirs()
    val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
    val manifest =
      AkaniArchiveManifest(
        projectId = project.projectId,
        projectName = project.projectName,
        canvasWidth = project.canvasWidth,
        canvasHeight = project.canvasHeight,
        fps = project.fps,
        sceneCount = project.scenes.size,
        savedAtMillis = System.currentTimeMillis(),
      )
    ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpFile))).use { zip ->
      zip.putNextEntry(ZipEntry("manifest.json"))
      zip.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
      zip.closeEntry()

      zip.putNextEntry(ZipEntry("project.json"))
      zip.write(json.encodeToString(project).toByteArray(Charsets.UTF_8))
      zip.closeEntry()

      if (assetsDir.exists()) {
        assetsDir.listFiles()?.forEach { file ->
          if (file.isFile) {
            zip.putNextEntry(ZipEntry("assets/${file.name}"))
            BufferedInputStream(FileInputStream(file)).use { it.copyTo(zip) }
            zip.closeEntry()
          }
        }
      }
    }
    if (targetFile.exists()) targetFile.delete()
    if (!tmpFile.renameTo(targetFile)) {
      tmpFile.copyTo(targetFile, overwrite = true)
      tmpFile.delete()
    }
  }

  private fun readAkaniZip(archiveFile: File, assetsDir: File): AnimationProject {
    assetsDir.mkdirs()
    var projectJson: String? = null
    ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zip ->
      var entry = zip.nextEntry
      while (entry != null) {
        if (!entry.isDirectory) {
          when {
            entry.name == "project.json" -> {
              projectJson = zip.readBytes().toString(Charsets.UTF_8)
            }
            entry.name.startsWith("assets/") -> {
              val assetName = entry.name.removePrefix("assets/").substringAfterLast('/')
              if (assetName.isNotBlank()) {
                val outFile = File(assetsDir, assetName)
                FileOutputStream(outFile).use { out -> zip.copyTo(out) }
              }
            }
          }
        }
        zip.closeEntry()
        entry = zip.nextEntry
      }
    }
    val raw = projectJson ?: error("Missing project.json in .akani archive")
    return json.decodeFromString<AnimationProject>(raw)
  }
}
