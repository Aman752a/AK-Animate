package com.akstudio.animate.feature.library

import com.akstudio.animate.core.common.IdGenerator
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.LibraryFolder
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType

enum class LibraryFilter(val label: String) {
  ALL("All"),
  GRAPHIC("Graphic"),
  MOVIE_CLIP("Movie Clip"),
  BUTTON("Button"),
  IMAGES("Images"),
  AUDIO("Audio"),
  FOLDERS("Folders"),
}

enum class LibrarySortMode(val label: String) {
  NAME("Name"),
  TYPE("Type"),
  RECENT("Recent"),
}

object LibraryController {

  fun createFolder(
    project: AnimationProject,
    name: String,
    parentFolderId: String? = null,
  ): Pair<AnimationProject, LibraryFolder> {
    val cleanName = name.trim().ifBlank { "Folder ${project.libraryFolders.size + 1}" }
    val folder =
      LibraryFolder(
        folderId = IdGenerator.newId("libfolder"),
        name = cleanName,
        parentFolderId = parentFolderId,
        createdAtMillis = System.currentTimeMillis(),
      )
    val updated = project.copy(libraryFolders = project.libraryFolders + folder)
    return updated to folder
  }

  fun renameFolder(
    project: AnimationProject,
    folderId: String,
    newName: String,
  ): AnimationProject {
    val clean = newName.trim()
    if (clean.isEmpty()) return project
    return project.copy(
      libraryFolders =
        project.libraryFolders.map { if (it.folderId == folderId) it.copy(name = clean) else it },
    )
  }

  fun deleteFolder(
    project: AnimationProject,
    folderId: String,
  ): AnimationProject {
    val target = project.libraryFolders.firstOrNull { it.folderId == folderId } ?: return project
    val fallbackParent = target.parentFolderId
    return project.copy(
      libraryFolders =
        project.libraryFolders
          .filterNot { it.folderId == folderId }
          .map { if (it.parentFolderId == folderId) it.copy(parentFolderId = fallbackParent) else it },
      symbols = project.symbols.map { if (it.folderId == folderId) it.copy(folderId = fallbackParent) else it },
      assets = project.assets.map { if (it.folderId == folderId) it.copy(folderId = fallbackParent) else it },
    )
  }

  fun moveSymbolToFolder(
    project: AnimationProject,
    symbolId: String,
    folderId: String?,
  ): AnimationProject =
    project.copy(
      symbols =
        project.symbols.map { sym ->
          if (sym.symbolId == symbolId) sym.copy(folderId = folderId, updatedAtMillis = System.currentTimeMillis()) else sym
        },
    )

  fun moveAssetToFolder(
    project: AnimationProject,
    assetId: String,
    folderId: String?,
  ): AnimationProject =
    project.copy(
      assets =
        project.assets.map { asset ->
          if (asset.assetId == assetId) asset.copy(folderId = folderId) else asset
        },
    )

  fun renameAsset(
    project: AnimationProject,
    assetId: String,
    newName: String,
  ): AnimationProject {
    val clean = newName.trim()
    if (clean.isEmpty()) return project
    return project.copy(
      assets = project.assets.map { if (it.assetId == assetId) it.copy(name = clean) else it },
    )
  }

  fun duplicateAsset(
    project: AnimationProject,
    assetId: String,
  ): AnimationProject {
    val src = project.assets.firstOrNull { it.assetId == assetId } ?: return project
    val copy =
      src.copy(
        assetId = IdGenerator.newId("asset"),
        name = "${src.name} Copy",
        addedAtMillis = System.currentTimeMillis(),
      )
    return project.copy(assets = project.assets + copy)
  }

  fun deleteAsset(
    project: AnimationProject,
    assetId: String,
  ): AnimationProject =
    project.copy(
      assets = project.assets.filterNot { it.assetId == assetId },
    )

  fun filterFolders(
    folders: List<LibraryFolder>,
    filter: LibraryFilter,
    query: String,
    activeFolderId: String?,
    sortMode: LibrarySortMode,
  ): List<LibraryFolder> {
    if (filter != LibraryFilter.ALL && filter != LibraryFilter.FOLDERS) return emptyList()
    val filtered =
      folders.filter { folder ->
        val matchesParent =
          if (query.isBlank()) folder.parentFolderId == activeFolderId
          else folder.name.contains(query, ignoreCase = true)
        matchesParent
      }
    return when (sortMode) {
      LibrarySortMode.NAME, LibrarySortMode.TYPE -> filtered.sortedBy { it.name.lowercase() }
      LibrarySortMode.RECENT -> filtered.sortedByDescending { it.createdAtMillis }
    }
  }

  fun filterAndSortSymbols(
    symbols: List<Symbol>,
    filter: LibraryFilter,
    sortMode: LibrarySortMode,
    query: String,
    activeFolderId: String?,
  ): List<Symbol> {
    val filtered =
      symbols.filter { sym ->
        val typeOk =
          when (filter) {
            LibraryFilter.ALL -> true
            LibraryFilter.GRAPHIC -> sym.symbolType == SymbolType.GRAPHIC
            LibraryFilter.MOVIE_CLIP -> sym.symbolType == SymbolType.MOVIE_CLIP
            LibraryFilter.BUTTON -> sym.symbolType == SymbolType.BUTTON
            LibraryFilter.IMAGES, LibraryFilter.AUDIO, LibraryFilter.FOLDERS -> false
          }
        val folderOk =
          if (query.isNotBlank() || filter != LibraryFilter.ALL) true
          else sym.folderId == activeFolderId
        val queryOk = query.isBlank() || sym.symbolName.contains(query, ignoreCase = true)
        typeOk && folderOk && queryOk
      }
    return when (sortMode) {
      LibrarySortMode.NAME -> filtered.sortedBy { it.symbolName.lowercase() }
      LibrarySortMode.TYPE -> filtered.sortedWith(compareBy({ it.symbolType.name }, { it.symbolName.lowercase() }))
      LibrarySortMode.RECENT -> filtered.sortedByDescending { maxOf(it.updatedAtMillis, it.createdAtMillis) }
    }
  }

  fun filterAndSortAssets(
    assets: List<AssetItem>,
    filter: LibraryFilter,
    sortMode: LibrarySortMode,
    query: String,
    activeFolderId: String?,
  ): List<AssetItem> {
    val filtered =
      assets.filter { asset ->
        val typeOk =
          when (filter) {
            LibraryFilter.ALL -> true
            LibraryFilter.IMAGES -> asset.assetType == AssetType.IMAGE || asset.assetType == AssetType.VECTOR
            LibraryFilter.AUDIO -> asset.assetType == AssetType.AUDIO
            LibraryFilter.GRAPHIC, LibraryFilter.MOVIE_CLIP, LibraryFilter.BUTTON, LibraryFilter.FOLDERS -> false
          }
        val folderOk =
          if (query.isNotBlank() || filter != LibraryFilter.ALL) true
          else asset.folderId == activeFolderId
        val queryOk = query.isBlank() || asset.name.contains(query, ignoreCase = true)
        typeOk && folderOk && queryOk
      }
    return when (sortMode) {
      LibrarySortMode.NAME -> filtered.sortedBy { it.name.lowercase() }
      LibrarySortMode.TYPE -> filtered.sortedWith(compareBy({ it.assetType.name }, { it.name.lowercase() }))
      LibrarySortMode.RECENT -> filtered.sortedByDescending { it.addedAtMillis }
    }
  }

  fun countAssetUsages(project: AnimationProject, assetId: String): Int {
    var count = project.audioTracks.count { it.assetId == assetId }
    for (sc in project.scenes) {
      for (l in sc.layers) {
        for (f in l.frames) {
          count += f.objects.count { it.objectType == ObjectType.RASTER_IMAGE && it.assetId == assetId }
        }
      }
    }
    for (sym in project.symbols) {
      for (l in sym.layers) {
        for (f in l.frames) {
          count += f.objects.count { it.objectType == ObjectType.RASTER_IMAGE && it.assetId == assetId }
        }
      }
    }
    return count
  }
}
