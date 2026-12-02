package com.akstudio.animate.feature.export

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.akstudio.animate.core.model.ExportFormat
import com.akstudio.animate.core.model.ExportHistoryEntry
import java.io.File
import java.io.FileInputStream

object ExportStoragePermissionHelper {
  fun needsLegacyWritePermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return false
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.WRITE_EXTERNAL_STORAGE,
    ) != PackageManager.PERMISSION_GRANTED
  }

  fun hasGalleryWriteAccess(context: Context): Boolean = !needsLegacyWritePermission(context)
}

data class MediaStorePublishResult(
  val uriString: String? = null,
  val savedToGallery: Boolean = false,
  val message: String = "",
)

interface ExportMediaPublisher {
  fun publishToGallery(
    context: Context,
    sourceFile: File,
    displayName: String,
    format: ExportFormat,
  ): MediaStorePublishResult

  fun deletePublishedEntry(
    context: Context,
    uriString: String?,
  ): Boolean
}

object MediaStoreExportPublisher : ExportMediaPublisher {

  fun mimeTypeFor(format: ExportFormat): String =
    when (format) {
      ExportFormat.MP4 -> "video/mp4"
      ExportFormat.GIF -> "image/gif"
      ExportFormat.PNG -> "image/png"
      ExportFormat.PNG_SEQUENCE -> "application/zip"
    }

  override fun publishToGallery(
    context: Context,
    sourceFile: File,
    displayName: String,
    format: ExportFormat,
  ): MediaStorePublishResult {
    if (!sourceFile.exists() || !sourceFile.isFile) {
      return MediaStorePublishResult(savedToGallery = false, message = "Source export file missing.")
    }
    if (!ExportStoragePermissionHelper.hasGalleryWriteAccess(context)) {
      return MediaStorePublishResult(
        savedToGallery = false,
        message = "Legacy storage permission not granted; saved inside AK Animate export vault.",
      )
    }

    val mime = mimeTypeFor(format)
    val collectionUri: Uri =
      when (format) {
        ExportFormat.MP4 -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ExportFormat.GIF, ExportFormat.PNG -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        ExportFormat.PNG_SEQUENCE -> {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
          } else {
            MediaStore.Files.getContentUri("external")
          }
        }
      }

    val values =
      ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          val relativeDir =
            when (format) {
              ExportFormat.MP4 -> "${Environment.DIRECTORY_MOVIES}/AK Animate Studio"
              ExportFormat.GIF, ExportFormat.PNG -> "${Environment.DIRECTORY_PICTURES}/AK Animate Studio"
              ExportFormat.PNG_SEQUENCE -> "${Environment.DIRECTORY_DOWNLOADS}/AK Animate Studio"
            }
          put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
      }

    val resolver = context.contentResolver
    var insertedUri: Uri? = null
    return try {
      insertedUri = resolver.insert(collectionUri, values)
      if (insertedUri == null) {
        return MediaStorePublishResult(
          savedToGallery = false,
          message = "MediaStore insert returned null; kept in app export vault.",
        )
      }
      resolver.openOutputStream(insertedUri)?.use { out ->
        FileInputStream(sourceFile).use { input ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            out.write(buffer, 0, read)
          }
          out.flush()
        }
      } ?: throw IllegalStateException("Unable to open MediaStore output stream")

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val doneValues = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        resolver.update(insertedUri, doneValues, null, null)
      }
      MediaStorePublishResult(
        uriString = insertedUri.toString(),
        savedToGallery = true,
        message = "Saved to device MediaStore.",
      )
    } catch (e: Exception) {
      insertedUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
      MediaStorePublishResult(
        savedToGallery = false,
        message = "Gallery publish skipped (${e.message ?: "unavailable"}); kept in app export vault.",
      )
    }
  }

  override fun deletePublishedEntry(
    context: Context,
    uriString: String?,
  ): Boolean {
    if (uriString.isNullOrBlank()) return false
    return runCatching {
      val uri = Uri.parse(uriString)
      context.contentResolver.delete(uri, null, null) > 0
    }.getOrDefault(false)
  }

  fun copyExportToUri(
    context: Context,
    sourceFile: File,
    destinationUri: Uri,
  ): Boolean {
    if (!sourceFile.exists() || !sourceFile.isFile) return false
    return runCatching {
      context.contentResolver.openOutputStream(destinationUri)?.use { out ->
        FileInputStream(sourceFile).use { input ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            out.write(buffer, 0, read)
          }
          out.flush()
        }
      } ?: return false
      true
    }.getOrDefault(false)
  }

  fun resolveShareableUri(context: Context, entry: ExportHistoryEntry): Uri? {
    val file = File(entry.filePath)
    if (file.exists() && file.isFile) {
      return runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      }.getOrNull() ?: entry.mediaStoreUri?.let { Uri.parse(it) }
    }
    return entry.mediaStoreUri?.let { Uri.parse(it) }
  }

  fun createShareIntent(context: Context, entry: ExportHistoryEntry): Intent? {
    val uri = resolveShareableUri(context, entry) ?: return null
    val mime = mimeTypeFor(entry.format)
    val shareIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, entry.fileName)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    return Intent.createChooser(shareIntent, "Share ${entry.fileName}").apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  fun createViewIntent(context: Context, entry: ExportHistoryEntry): Intent? {
    val uri = resolveShareableUri(context, entry) ?: return null
    val mime = mimeTypeFor(entry.format)
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mime)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }
}
