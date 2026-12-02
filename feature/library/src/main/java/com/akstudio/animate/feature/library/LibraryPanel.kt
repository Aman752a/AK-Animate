package com.akstudio.animate.feature.library

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartButton
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.akstudio.animate.core.common.StudioPanelHeader
import com.akstudio.animate.core.model.AssetItem
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.LibraryFolder
import com.akstudio.animate.core.model.RegistrationPointPreset
import com.akstudio.animate.core.model.Symbol
import com.akstudio.animate.core.model.SymbolType
import java.io.File

sealed interface LibraryDragPayload {
  val displayLabel: String

  data class SymbolPayload(val symbol: Symbol) : LibraryDragPayload {
    override val displayLabel: String get() = symbol.symbolName
  }

  data class AssetPayload(val asset: AssetItem) : LibraryDragPayload {
    override val displayLabel: String get() = asset.name
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryPanel(
  symbols: List<Symbol>,
  assets: List<AssetItem>,
  onCreateSymbol: (name: String, type: SymbolType) -> Unit,
  onPlaceSymbol: (Symbol) -> Unit,
  onImportImage: () -> Unit,
  onPlaceImageAsset: (AssetItem) -> Unit,
  onCollapse: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  folders: List<LibraryFolder> = emptyList(),
  assetsDirectory: File? = null,
  onCreateSymbolWithReg: ((name: String, type: SymbolType, regX: Float, regY: Float, folderId: String?) -> Unit)? = null,
  onEditSymbol: ((Symbol) -> Unit)? = null,
  onRenameSymbol: ((String, String) -> Unit)? = null,
  onDuplicateSymbol: ((Symbol) -> Unit)? = null,
  onDeleteSymbol: ((String) -> Unit)? = null,
  onMoveSymbolToFolder: ((String, String?) -> Unit)? = null,
  onRenameAsset: ((String, String) -> Unit)? = null,
  onDuplicateAsset: ((String) -> Unit)? = null,
  onDeleteAsset: ((String) -> Unit)? = null,
  onMoveAssetToFolder: ((String, String?) -> Unit)? = null,
  onReplaceAsset: ((AssetItem) -> Unit)? = null,
  onAttachAudioAsset: ((AssetItem) -> Unit)? = null,
  onCreateFolder: ((String, String?) -> Unit)? = null,
  onRenameFolder: ((String, String) -> Unit)? = null,
  onDeleteFolder: ((String) -> Unit)? = null,
  onDragPayloadStart: ((LibraryDragPayload, Offset) -> Unit)? = null,
  onDragPayloadMove: ((Offset) -> Unit)? = null,
  onDragPayloadEnd: ((Offset) -> Unit)? = null,
  symbolUsageCount: ((String) -> Int)? = null,
  assetUsageCount: ((String) -> Int)? = null,
) {
  var searchQuery by remember { mutableStateOf("") }
  var filter by remember { mutableStateOf(LibraryFilter.ALL) }
  var sortMode by remember { mutableStateOf(LibrarySortMode.NAME) }
  var activeFolderId by remember { mutableStateOf<String?>(null) }

  var showSortMenu by remember { mutableStateOf(false) }
  var showCreateSymbolDialog by remember { mutableStateOf(false) }
  var showCreateFolderDialog by remember { mutableStateOf(false) }
  var renameTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) } // kind("sym"|"asset"|"folder"), id, currentName
  var moveTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // kind("sym"|"asset"), id
  var inspectingAsset by remember { mutableStateOf<AssetItem?>(null) }
  var inspectingSymbol by remember { mutableStateOf<Symbol?>(null) }

  val currentFolder = folders.firstOrNull { it.folderId == activeFolderId }
  val filteredFolders =
    remember(folders, filter, searchQuery, activeFolderId, sortMode) {
      LibraryController.filterFolders(folders, filter, searchQuery, activeFolderId, sortMode)
    }
  val filteredSymbols =
    remember(symbols, filter, sortMode, searchQuery, activeFolderId) {
      LibraryController.filterAndSortSymbols(symbols, filter, sortMode, searchQuery, activeFolderId)
    }
  val filteredAssets =
    remember(assets, filter, sortMode, searchQuery, activeFolderId) {
      LibraryController.filterAndSortAssets(assets, filter, sortMode, searchQuery, activeFolderId)
    }

  Column(modifier = modifier) {
    StudioPanelHeader(
      title = "Library (${symbols.size + assets.size})",
      icon = Icons.Default.Collections,
      trailingIcon = if (onCollapse != null) Icons.Default.Close else null,
      trailingContentDescription = "Close Library",
      onTrailingClick = onCollapse,
    )

    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Search library...") },
          leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("library_search_input"),
        )
        Box {
          IconButton(
            onClick = { showSortMenu = true },
            modifier = Modifier.size(40.dp).testTag("library_sort_btn"),
          ) {
            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort Library")
          }
          DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
            LibrarySortMode.entries.forEach { mode ->
              DropdownMenuItem(
                text = { Text("Sort by ${mode.label}") },
                onClick = {
                  sortMode = mode
                  showSortMenu = false
                },
                modifier = Modifier.testTag("library_sort_${mode.name.lowercase()}"),
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        LibraryFilter.entries.forEach { tab ->
          FilterChip(
            selected = filter == tab,
            onClick = { filter = tab },
            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
            modifier = Modifier.testTag("library_filter_${tab.name.lowercase()}"),
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
          onClick = { showCreateSymbolDialog = true },
          modifier = Modifier.weight(1f).testTag("library_new_symbol_btn"),
        ) {
          Icon(Icons.Default.AddBox, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(3.dp))
          Text("Symbol", maxLines = 1, style = MaterialTheme.typography.labelSmall)
        }
        OutlinedButton(
          onClick = onImportImage,
          modifier = Modifier.weight(1f).testTag("library_import_image_btn"),
        ) {
          Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(3.dp))
          Text("Import", maxLines = 1, style = MaterialTheme.typography.labelSmall)
        }
        if (onCreateFolder != null) {
          OutlinedButton(
            onClick = { showCreateFolderDialog = true },
            modifier = Modifier.weight(1f).testTag("library_new_folder_btn"),
          ) {
            Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            Text("Folder", maxLines = 1, style = MaterialTheme.typography.labelSmall)
          }
        }
      }

      if (currentFolder != null) {
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = { activeFolderId = currentFolder.parentFolderId },
              modifier = Modifier.size(28.dp).testTag("library_folder_up_btn"),
            ) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Parent Folder", modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = currentFolder.name,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (filteredFolders.isEmpty() && filteredSymbols.isEmpty() && filteredAssets.isEmpty()) {
        item {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
          ) {
            Text(
              text =
                if (activeFolderId != null) {
                  "This folder is empty. Create a Symbol or move items here."
                } else {
                  "No symbols or imported assets yet. Create a Symbol or Import PNG/JPG/WebP/SVG/MP3/WAV assets."
                },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(14.dp),
            )
          }
        }
      } else {
        items(filteredFolders, key = { "folder_${it.folderId}" }) { folder ->
          LibraryFolderCard(
            folder = folder,
            itemCount =
              symbols.count { it.folderId == folder.folderId } +
                assets.count { it.folderId == folder.folderId } +
                folders.count { it.parentFolderId == folder.folderId },
            onOpen = {
              activeFolderId = folder.folderId
              if (filter == LibraryFilter.FOLDERS) filter = LibraryFilter.ALL
            },
            onRename = { renameTarget = Triple("folder", folder.folderId, folder.name) },
            onDelete = { onDeleteFolder?.invoke(folder.folderId) },
          )
        }

        items(filteredSymbols, key = { "sym_${it.symbolId}" }) { symbol ->
          LibrarySymbolCard(
            symbol = symbol,
            usageCount = symbolUsageCount?.invoke(symbol.symbolId) ?: 0,
            onPlace = { onPlaceSymbol(symbol) },
            onEdit = { onEditSymbol?.invoke(symbol) },
            onInspect = { inspectingSymbol = symbol },
            onRename = { renameTarget = Triple("sym", symbol.symbolId, symbol.symbolName) },
            onDuplicate = { onDuplicateSymbol?.invoke(symbol) },
            onMoveToFolder = { moveTarget = "sym" to symbol.symbolId },
            onDelete = { onDeleteSymbol?.invoke(symbol.symbolId) },
            hasFolders = folders.isNotEmpty(),
            onDragStart = onDragPayloadStart,
            onDragMove = onDragPayloadMove,
            onDragEnd = onDragPayloadEnd,
          )
        }

        items(filteredAssets, key = { "asset_${it.assetId}" }) { asset ->
          LibraryAssetCard(
            asset = asset,
            assetsDirectory = assetsDirectory,
            usageCount = assetUsageCount?.invoke(asset.assetId) ?: 0,
            hasFolders = folders.isNotEmpty(),
            onPlaceOrUse = {
              if (asset.assetType == AssetType.AUDIO) {
                onAttachAudioAsset?.invoke(asset)
              } else {
                onPlaceImageAsset(asset)
              }
            },
            onInspect = { inspectingAsset = asset },
            onReplace = { onReplaceAsset?.invoke(asset) },
            onRename = { renameTarget = Triple("asset", asset.assetId, asset.name) },
            onDuplicate = { onDuplicateAsset?.invoke(asset.assetId) },
            onMoveToFolder = { moveTarget = "asset" to asset.assetId },
            onDelete = { onDeleteAsset?.invoke(asset.assetId) },
            onDragStart = onDragPayloadStart,
            onDragMove = onDragPayloadMove,
            onDragEnd = onDragPayloadEnd,
          )
        }
      }
      item { Spacer(Modifier.height(10.dp)) }
    }
  }

  if (showCreateSymbolDialog) {
    CreateSymbolDialog(
      onDismiss = { showCreateSymbolDialog = false },
      onConfirm = { name, type, preset ->
        showCreateSymbolDialog = false
        if (onCreateSymbolWithReg != null) {
          onCreateSymbolWithReg(name, type, preset.normX, preset.normY, activeFolderId)
        } else {
          onCreateSymbol(name, type)
        }
      },
    )
  }

  if (showCreateFolderDialog) {
    CreateFolderDialog(
      onDismiss = { showCreateFolderDialog = false },
      onConfirm = { name ->
        showCreateFolderDialog = false
        onCreateFolder?.invoke(name, activeFolderId)
      },
    )
  }

  renameTarget?.let { (kind, id, currentName) ->
    RenameLibraryItemDialog(
      initialName = currentName,
      onDismiss = { renameTarget = null },
      onConfirm = { nextName ->
        renameTarget = null
        when (kind) {
          "sym" -> onRenameSymbol?.invoke(id, nextName)
          "asset" -> onRenameAsset?.invoke(id, nextName)
          "folder" -> onRenameFolder?.invoke(id, nextName)
        }
      },
    )
  }

  moveTarget?.let { (kind, id) ->
    MoveToFolderDialog(
      folders = folders,
      onDismiss = { moveTarget = null },
      onSelectFolder = { targetFolderId ->
        moveTarget = null
        if (kind == "sym") {
          onMoveSymbolToFolder?.invoke(id, targetFolderId)
        } else {
          onMoveAssetToFolder?.invoke(id, targetFolderId)
        }
      },
    )
  }

  inspectingAsset?.let { asset ->
    AssetInfoDialog(
      asset = asset,
      assetsDirectory = assetsDirectory,
      usageCount = assetUsageCount?.invoke(asset.assetId) ?: 0,
      onDismiss = { inspectingAsset = null },
      onPlace = {
        inspectingAsset = null
        if (asset.assetType == AssetType.AUDIO) onAttachAudioAsset?.invoke(asset)
        else onPlaceImageAsset(asset)
      },
      onReplace = {
        inspectingAsset = null
        onReplaceAsset?.invoke(asset)
      },
    )
  }

  inspectingSymbol?.let { sym ->
    SymbolInfoDialog(
      symbol = sym,
      usageCount = symbolUsageCount?.invoke(sym.symbolId) ?: 0,
      onDismiss = { inspectingSymbol = null },
      onEdit = {
        inspectingSymbol = null
        onEditSymbol?.invoke(sym)
      },
      onPlace = {
        inspectingSymbol = null
        onPlaceSymbol(sym)
      },
    )
  }
}

@Composable
private fun LibraryFolderCard(
  folder: LibraryFolder,
  itemCount: Int,
  onOpen: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
) {
  var showMenu by remember { mutableStateOf(false) }
  Surface(
    onClick = onOpen,
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().testTag("library_folder_item_${folder.folderId}"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp))
      Spacer(Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(folder.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$itemCount item(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Box {
        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Default.MoreVert, contentDescription = "Folder Actions", modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
          DropdownMenuItem(text = { Text("Open Folder") }, onClick = { showMenu = false; onOpen() })
          DropdownMenuItem(text = { Text("Rename") }, onClick = { showMenu = false; onRename() })
          DropdownMenuItem(text = { Text("Delete Folder") }, onClick = { showMenu = false; onDelete() })
        }
      }
    }
  }
}

@Composable
private fun LibrarySymbolCard(
  symbol: Symbol,
  usageCount: Int,
  hasFolders: Boolean,
  onPlace: () -> Unit,
  onEdit: () -> Unit,
  onInspect: () -> Unit,
  onRename: () -> Unit,
  onDuplicate: () -> Unit,
  onMoveToFolder: () -> Unit,
  onDelete: () -> Unit,
  onDragStart: ((LibraryDragPayload, Offset) -> Unit)?,
  onDragMove: ((Offset) -> Unit)?,
  onDragEnd: ((Offset) -> Unit)?,
) {
  var showMenu by remember { mutableStateOf(false) }
  var rootOrigin by remember { mutableStateOf(Offset.Zero) }
  var dragPos by remember { mutableStateOf(Offset.Zero) }

  Surface(
    onClick = onPlace,
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier =
      Modifier
        .fillMaxWidth()
        .testTag("library_symbol_item_${symbol.symbolId}")
        .onGloballyPositioned { coords -> rootOrigin = coords.positionInRoot() }
        .pointerInput(symbol.symbolId) {
          detectDragGesturesAfterLongPress(
            onDragStart = { localOffset ->
              val global = rootOrigin + localOffset
              dragPos = global
              onDragStart?.invoke(LibraryDragPayload.SymbolPayload(symbol), global)
            },
            onDrag = { change, dragAmount ->
              change.consume()
              dragPos += dragAmount
              onDragMove?.invoke(dragPos)
            },
            onDragEnd = { onDragEnd?.invoke(dragPos) },
            onDragCancel = { onDragEnd?.invoke(Offset(-1f, -1f)) },
          )
        },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        modifier = Modifier.size(34.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector =
              when (symbol.symbolType) {
                SymbolType.GRAPHIC -> Icons.Default.Extension
                SymbolType.MOVIE_CLIP -> Icons.Default.Theaters
                SymbolType.BUTTON -> Icons.Default.SmartButton
              },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
        }
      }
      Spacer(Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = symbol.symbolName,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${symbol.symbolType.name.replace("_", " ")} • ${symbol.totalFrames}f • $usageCount uses",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Box {
        IconButton(
          onClick = { showMenu = true },
          modifier = Modifier.size(28.dp).testTag("library_symbol_menu_${symbol.symbolId}"),
        ) {
          Icon(Icons.Default.MoreVert, contentDescription = "Symbol Actions", modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
          DropdownMenuItem(text = { Text("Place on Stage") }, onClick = { showMenu = false; onPlace() })
          DropdownMenuItem(text = { Text("Edit Symbol") }, onClick = { showMenu = false; onEdit() })
          DropdownMenuItem(text = { Text("Info & Stats") }, onClick = { showMenu = false; onInspect() })
          DropdownMenuItem(text = { Text("Rename") }, onClick = { showMenu = false; onRename() })
          DropdownMenuItem(text = { Text("Duplicate") }, onClick = { showMenu = false; onDuplicate() })
          if (hasFolders) {
            DropdownMenuItem(text = { Text("Move to Folder...") }, onClick = { showMenu = false; onMoveToFolder() })
          }
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Delete") }, onClick = { showMenu = false; onDelete() })
        }
      }
    }
  }
}

@Composable
private fun LibraryAssetCard(
  asset: AssetItem,
  assetsDirectory: File?,
  usageCount: Int,
  hasFolders: Boolean,
  onPlaceOrUse: () -> Unit,
  onInspect: () -> Unit,
  onReplace: () -> Unit,
  onRename: () -> Unit,
  onDuplicate: () -> Unit,
  onMoveToFolder: () -> Unit,
  onDelete: () -> Unit,
  onDragStart: ((LibraryDragPayload, Offset) -> Unit)?,
  onDragMove: ((Offset) -> Unit)?,
  onDragEnd: ((Offset) -> Unit)?,
) {
  var showMenu by remember { mutableStateOf(false) }
  var rootOrigin by remember { mutableStateOf(Offset.Zero) }
  var dragPos by remember { mutableStateOf(Offset.Zero) }

  val thumbBitmap =
    remember(asset.assetId, asset.relativePath, assetsDirectory) {
      if (asset.assetType == AssetType.IMAGE && assetsDirectory != null) {
        val file = File(assetsDirectory, asset.relativePath)
        if (file.exists()) {
          val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
          BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        } else {
          null
        }
      } else {
        null
      }
    }

  val subtitle =
    when (asset.assetType) {
      AssetType.AUDIO -> "AUDIO • ${formatDuration(asset.durationMs)} • ${formatBytes(asset.fileSizeBytes)}"
      AssetType.VECTOR -> "SVG Vector • ${asset.widthPx}×${asset.heightPx} • ${asset.parsedObjects.size} paths"
      else -> "${asset.assetType.name} • ${asset.widthPx}×${asset.heightPx} • $usageCount uses"
    }

  Surface(
    onClick = onPlaceOrUse,
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier =
      Modifier
        .fillMaxWidth()
        .testTag("library_asset_item_${asset.assetId}")
        .onGloballyPositioned { coords -> rootOrigin = coords.positionInRoot() }
        .pointerInput(asset.assetId) {
          if (asset.assetType != AssetType.AUDIO) {
            detectDragGesturesAfterLongPress(
              onDragStart = { localOffset ->
                val global = rootOrigin + localOffset
                dragPos = global
                onDragStart?.invoke(LibraryDragPayload.AssetPayload(asset), global)
              },
              onDrag = { change, dragAmount ->
                change.consume()
                dragPos += dragAmount
                onDragMove?.invoke(dragPos)
              },
              onDragEnd = { onDragEnd?.invoke(dragPos) },
              onDragCancel = { onDragEnd?.invoke(Offset(-1f, -1f)) },
            )
          }
        },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (thumbBitmap != null) {
        Image(
          bitmap = thumbBitmap,
          contentDescription = asset.name,
          contentScale = ContentScale.Crop,
          modifier = Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
      } else {
        Surface(
          shape = RoundedCornerShape(6.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
          modifier = Modifier.size(34.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector =
                when (asset.assetType) {
                  AssetType.AUDIO -> Icons.Default.Audiotrack
                  AssetType.VECTOR -> Icons.Default.Draw
                  else -> Icons.Default.Image
                },
              contentDescription = null,
              tint = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
      Spacer(Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = asset.name,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Box {
        IconButton(
          onClick = { showMenu = true },
          modifier = Modifier.size(28.dp).testTag("library_asset_menu_${asset.assetId}"),
        ) {
          Icon(Icons.Default.MoreVert, contentDescription = "Asset Actions", modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
          DropdownMenuItem(
            text = { Text(if (asset.assetType == AssetType.AUDIO) "Attach to Audio Track" else "Place on Stage") },
            onClick = { showMenu = false; onPlaceOrUse() },
          )
          DropdownMenuItem(text = { Text("Asset Info & Preview") }, onClick = { showMenu = false; onInspect() })
          DropdownMenuItem(text = { Text("Replace Asset File...") }, onClick = { showMenu = false; onReplace() })
          DropdownMenuItem(text = { Text("Rename") }, onClick = { showMenu = false; onRename() })
          DropdownMenuItem(text = { Text("Duplicate") }, onClick = { showMenu = false; onDuplicate() })
          if (hasFolders) {
            DropdownMenuItem(text = { Text("Move to Folder...") }, onClick = { showMenu = false; onMoveToFolder() })
          }
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Delete") }, onClick = { showMenu = false; onDelete() })
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateSymbolDialog(
  onDismiss: () -> Unit,
  onConfirm: (String, SymbolType, RegistrationPointPreset) -> Unit,
) {
  var name by remember { mutableStateOf("Symbol 1") }
  var type by remember { mutableStateOf(SymbolType.GRAPHIC) }
  var regPreset by remember { mutableStateOf(RegistrationPointPreset.CENTER) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Create New Symbol") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Symbol Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("create_symbol_name_input"),
        )
        Text("Symbol Type", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SymbolType.entries.forEach { st ->
            FilterChip(
              selected = type == st,
              onClick = { type = st },
              label = { Text(st.name.replace("_", " ")) },
              modifier = Modifier.testTag("create_symbol_type_${st.name.lowercase()}"),
            )
          }
        }
        Text("Registration Point", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          listOf(
            RegistrationPointPreset.TOP_LEFT,
            RegistrationPointPreset.TOP_CENTER,
            RegistrationPointPreset.CENTER,
            RegistrationPointPreset.BOTTOM_CENTER,
            RegistrationPointPreset.BOTTOM_RIGHT,
          ).forEach { preset ->
            FilterChip(
              selected = regPreset == preset,
              onClick = { regPreset = preset },
              label = { Text(preset.shortLabel, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(name.ifBlank { "Symbol" }, type, regPreset) },
        modifier = Modifier.testTag("create_symbol_confirm_btn"),
      ) {
        Text("Create")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun CreateFolderDialog(
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var name by remember { mutableStateOf("Characters") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New Library Folder") },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Folder Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("create_folder_name_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(name.ifBlank { "New Folder" }) },
        modifier = Modifier.testTag("create_folder_confirm_btn"),
      ) { Text("Create") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun RenameLibraryItemDialog(
  initialName: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var name by remember(initialName) { mutableStateOf(initialName) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rename Item") },
    text = {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
    },
    confirmButton = {
      Button(onClick = { if (name.isNotBlank()) onConfirm(name.trim()) }) { Text("Save") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun MoveToFolderDialog(
  folders: List<LibraryFolder>,
  onDismiss: () -> Unit,
  onSelectFolder: (String?) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Move to Folder") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { onSelectFolder(null) }, modifier = Modifier.fillMaxWidth()) {
          Text("Library Root")
        }
        folders.forEach { folder ->
          OutlinedButton(onClick = { onSelectFolder(folder.folderId) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(folder.name)
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun AssetInfoDialog(
  asset: AssetItem,
  assetsDirectory: File?,
  usageCount: Int,
  onDismiss: () -> Unit,
  onPlace: () -> Unit,
  onReplace: () -> Unit,
) {
  val previewBmp =
    remember(asset.assetId, asset.relativePath, assetsDirectory) {
      if (asset.assetType == AssetType.IMAGE && assetsDirectory != null) {
        val file = File(assetsDirectory, asset.relativePath)
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() else null
      } else null
    }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(asset.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (previewBmp != null) {
          Image(
            bitmap = previewBmp,
            contentDescription = asset.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp)),
          )
        }
        Text("Type: ${asset.assetType.name} (${asset.mimeType})", style = MaterialTheme.typography.bodySmall)
        if (asset.assetType == AssetType.AUDIO) {
          Text("Duration: ${formatDuration(asset.durationMs)}", style = MaterialTheme.typography.bodySmall)
        } else {
          Text("Dimensions: ${asset.widthPx} × ${asset.heightPx} px", style = MaterialTheme.typography.bodySmall)
        }
        if (asset.assetType == AssetType.VECTOR) {
          Text("Vector Paths: ${asset.parsedObjects.size}", style = MaterialTheme.typography.bodySmall)
        }
        Text("File Size: ${formatBytes(asset.fileSizeBytes)}", style = MaterialTheme.typography.bodySmall)
        Text("Stage/Track Uses: $usageCount", style = MaterialTheme.typography.bodySmall)
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = onReplace) { Text("Replace") }
        Button(onClick = onPlace) {
          Text(if (asset.assetType == AssetType.AUDIO) "Attach Audio" else "Place")
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

@Composable
private fun SymbolInfoDialog(
  symbol: Symbol,
  usageCount: Int,
  onDismiss: () -> Unit,
  onEdit: () -> Unit,
  onPlace: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(symbol.symbolName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Type: ${symbol.symbolType.name.replace("_", " ")}", style = MaterialTheme.typography.bodySmall)
        Text("Timeline: ${symbol.totalFrames} frames • ${symbol.layers.size} layer(s)", style = MaterialTheme.typography.bodySmall)
        Text("Registration Pivot: (${String.format("%.2f", symbol.registrationX)}, ${String.format("%.2f", symbol.registrationY)})", style = MaterialTheme.typography.bodySmall)
        Text("Instances in Project: $usageCount", style = MaterialTheme.typography.bodySmall)
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = onEdit) { Text("Edit") }
        Button(onClick = onPlace) { Text("Place") }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Close") }
    },
  )
}

private fun formatDuration(ms: Long): String {
  if (ms <= 0L) return "0.0s"
  val secs = ms / 1000.0
  return String.format("%.1fs", secs)
}

private fun formatBytes(bytes: Long): String =
  when {
    bytes <= 0L -> "—"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
    else -> String.format("%.1f MB", bytes / (1024f * 1024f))
  }
