package com.akstudio.animate.feature.export

import android.content.Context
import com.akstudio.animate.core.model.ExportHistoryEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ExportHistoryStore(
  private val context: Context,
  private val mediaPublisher: ExportMediaPublisher = MediaStoreExportPublisher,
) {
  private val json =
    Json {
      ignoreUnknownKeys = true
      prettyPrint = true
      encodeDefaults = true
    }
  private val mutex = Mutex()

  private val exportsDir: File
    get() = File(context.filesDir, "ak_exports").apply { mkdirs() }

  private val tempDir: File
    get() = File(context.cacheDir, "ak_export_tmp").apply { mkdirs() }

  private val historyFile: File
    get() = File(exportsDir, "export_history.json")

  private val _history = MutableStateFlow(loadFromDisk())
  val history: StateFlow<List<ExportHistoryEntry>> = _history.asStateFlow()

  fun getExportsDirectory(): File = exportsDir

  fun getTempDirectory(): File = tempDir

  private fun loadFromDisk(): List<ExportHistoryEntry> {
    val file = historyFile
    if (!file.exists() || !file.isFile) return emptyList()
    return runCatching {
      json.decodeFromString<List<ExportHistoryEntry>>(file.readText())
        .sortedByDescending { it.createdAtMillis }
    }.getOrDefault(emptyList())
  }

  private fun persistList(entries: List<ExportHistoryEntry>) {
    val dir = exportsDir
    val tmp = File(dir, "export_history.json.tmp")
    runCatching {
      tmp.writeText(json.encodeToString(entries))
      if (historyFile.exists()) historyFile.delete()
      if (!tmp.renameTo(historyFile)) {
        tmp.copyTo(historyFile, overwrite = true)
        tmp.delete()
      }
    }
  }

  suspend fun recordExport(entry: ExportHistoryEntry): List<ExportHistoryEntry> =
    mutex.withLock {
      val updated = (listOf(entry) + _history.value.filterNot { it.exportId == entry.exportId })
        .sortedByDescending { it.createdAtMillis }
        .take(150)
      persistList(updated)
      _history.value = updated
      updated
    }

  suspend fun deleteExport(
    exportId: String,
    deleteBackingFile: Boolean = true,
    deleteFromMediaStore: Boolean = true,
  ): Boolean =
    mutex.withLock {
      val current = _history.value
      val target = current.firstOrNull { it.exportId == exportId } ?: return@withLock false
      if (deleteBackingFile) {
        val f = File(target.filePath)
        if (f.exists()) runCatching { f.delete() }
      }
      if (deleteFromMediaStore && !target.mediaStoreUri.isNullOrBlank()) {
        mediaPublisher.deletePublishedEntry(context, target.mediaStoreUri)
      }
      val updated = current.filterNot { it.exportId == exportId }
      persistList(updated)
      _history.value = updated
      true
    }

  suspend fun pruneMissingFiles(): Int =
    mutex.withLock {
      val current = _history.value
      val kept =
        current.filter { entry ->
          val file = File(entry.filePath)
          file.exists() && file.length() > 0L
        }
      val removedCount = current.size - kept.size
      if (removedCount > 0) {
        persistList(kept)
        _history.value = kept
      }
      removedCount
    }

  fun refreshFromDisk(): List<ExportHistoryEntry> {
    val loaded = loadFromDisk()
    _history.value = loaded
    return loaded
  }

  fun cleanupStaleTempFiles(maxAgeMs: Long = 0L): Int {
    var deleted = 0
    val now = System.currentTimeMillis()
    val dirs = listOf(tempDir, exportsDir)
    for (dir in dirs) {
      if (!dir.exists()) continue
      dir.listFiles()?.forEach { f ->
        val isTemp = f.name.endsWith(".tmp") || (dir == tempDir && f.isFile)
        val oldEnough = maxAgeMs <= 0L || (now - f.lastModified()) >= maxAgeMs
        if (isTemp && oldEnough && f.name != "export_history.json") {
          if (runCatching { f.delete() }.getOrDefault(false)) {
            deleted++
          }
        }
      }
    }
    return deleted
  }
}
