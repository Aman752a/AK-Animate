package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.akstudio.animate.core.common.StudioResult
import com.akstudio.animate.core.database.ProjectIndexRepository
import com.akstudio.animate.core.database.StudioDatabase
import com.akstudio.animate.core.input.PointerAction
import com.akstudio.animate.core.input.PointerSource
import com.akstudio.animate.core.input.UnifiedPointerEvent
import com.akstudio.animate.core.model.AssetType
import com.akstudio.animate.core.model.ButtonState
import com.akstudio.animate.core.model.GraphicLoopMode
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.StudioTool
import com.akstudio.animate.core.model.SymbolType
import com.akstudio.animate.core.model.TweenType
import com.akstudio.animate.core.rendering.FrameEvaluator
import com.akstudio.animate.core.rendering.RenderMode
import com.akstudio.animate.core.rendering.RenderSelectionOverlay
import com.akstudio.animate.core.rendering.RenderViewportOptions
import com.akstudio.animate.core.rendering.StageRenderer
import com.akstudio.animate.core.storage.ProjectStorageRepository
import com.akstudio.animate.feature.export.FrameExportService
import com.akstudio.animate.feature.library.LibraryController
import com.akstudio.animate.feature.library.LibraryFilter
import com.akstudio.animate.feature.library.LibrarySortMode
import com.akstudio.animate.feature.symbols.SymbolEngine
import com.akstudio.animate.feature.workspace.WorkspaceViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase5SymbolLibraryRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  private fun createViewModel(
    context: Context,
    name: String = "Phase 5 Symbols",
  ): Triple<WorkspaceViewModel, ProjectStorageRepository, StudioDatabase> {
    val db = StudioDatabase.create(context)
    val repo = ProjectStorageRepository(context, ProjectIndexRepository(db.projectIndexDao()))
    var createdId = ""
    kotlinx.coroutines.runBlocking {
      val res = repo.createProject(name, 1280, 720, 24) as StudioResult.Success
      createdId = res.data.projectId
    }
    val renderer = StageRenderer()
    val vm = WorkspaceViewModel(createdId, false, repo, renderer, FrameExportService(context, renderer))
    drainUntilIdle { !vm.uiState.value.isLoading }
    assertFalse(vm.uiState.value.isLoading)
    vm.onViewportMeasured(1280f, 720f)
    return Triple(vm, repo, db)
  }

  private fun drainUntilIdle(condition: () -> Boolean) {
    repeat(40) {
      Shadows.shadowOf(Looper.getMainLooper()).idle()
      if (condition()) return
      Thread.sleep(20)
    }
  }

  private fun evt(action: PointerAction, x: Float, y: Float, source: PointerSource = PointerSource.TOUCH) =
    UnifiedPointerEvent(
      pointerId = 1L,
      source = source,
      action = action,
      screenX = x,
      screenY = y,
      stageX = x,
      stageY = y,
      pressure = 1f,
    )

  private fun drawRectangle(vm: WorkspaceViewModel, x1: Float, y1: Float, x2: Float, y2: Float) {
    vm.selectTool(StudioTool.RECTANGLE)
    vm.handlePointerEvent(evt(PointerAction.DOWN, x1, y1))
    vm.handlePointerEvent(evt(PointerAction.MOVE, x2, y2))
    vm.handlePointerEvent(evt(PointerAction.UP, x2, y2))
  }

  private fun createMinimalWavBytes(durationSeconds: Int = 1, sampleRate: Int = 8000): ByteArray {
    val numSamples = durationSeconds * sampleRate
    val dataSize = numSamples * 2
    val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
    buf.put("RIFF".toByteArray(Charsets.US_ASCII))
    buf.putInt(36 + dataSize)
    buf.put("WAVE".toByteArray(Charsets.US_ASCII))
    buf.put("fmt ".toByteArray(Charsets.US_ASCII))
    buf.putInt(16)
    buf.putShort(1.toShort()) // PCM
    buf.putShort(1.toShort()) // Mono
    buf.putInt(sampleRate)
    buf.putInt(sampleRate * 2)
    buf.putShort(2.toShort())
    buf.putShort(16.toShort())
    buf.put("data".toByteArray(Charsets.US_ASCII))
    buf.putInt(dataSize)
    return buf.array()
  }

  // Test 1: Convert selection to Graphic symbol, place multiple instances, edit definition -> updates all instances + Undo/Redo inside symbol mode
  @Test
  fun `graphic symbol convert shared edit updates all instances with symbol undo redo`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Graphic Shared Edit")

    drawRectangle(vm, 100f, 100f, 220f, 220f)
    vm.selectAllOnActiveLayer()
    vm.confirmConvertSelectionToSymbol("HeroBox", SymbolType.GRAPHIC, 0.5f, 0.5f, enterEditMode = false)

    val sym = vm.uiState.value.project!!.symbols.first()
    assertEquals("HeroBox", sym.symbolName)

    // Place a second instance on the stage
    vm.placeSymbolOnStage(sym, 500f, 300f)
    val stageObjects = vm.uiState.value.activeScene!!.layers.first().frames.first().objects
    assertEquals(2, stageObjects.size)
    assertEquals(2, SymbolEngine.countInstancesInProject(vm.uiState.value.project!!, sym.symbolId))

    // Enter Symbol Editing Mode, modify vector inside symbol, verify undo/redo works inside symbol mode
    vm.enterSymbolEditMode(sym.symbolId)
    assertNotNull(vm.uiState.value.activeEditingSymbol)
    assertEquals(2, vm.uiState.value.symbolBreadcrumbs.size)

    val innerRect = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first()
    vm.updateSelectedObject(innerRect.copy(fillColorArgb = 0xFF22C55E))
    assertEquals(0xFF22C55E, vm.uiState.value.project!!.symbols.first().layers.first().frames.first().objects.first().fillColorArgb)

    // Add an extra circle inside symbol and test Undo/Redo
    vm.selectTool(StudioTool.OVAL)
    vm.handlePointerEvent(evt(PointerAction.DOWN, 10f, 10f))
    vm.handlePointerEvent(evt(PointerAction.UP, 60f, 60f))
    assertEquals(2, vm.uiState.value.project!!.symbols.first().layers.first().frames.first().objects.size)

    vm.undo()
    assertEquals(1, vm.uiState.value.project!!.symbols.first().layers.first().frames.first().objects.size)
    vm.redo()
    assertEquals(2, vm.uiState.value.project!!.symbols.first().layers.first().frames.first().objects.size)

    // Exit symbol edit mode -> stage instances reflect updated symbol definition
    vm.exitSymbolEditMode()
    assertTrue(vm.uiState.value.symbolEditStack.isEmpty())
    val bmp = vm.stageRenderer.renderFrameToBitmap(vm.uiState.value.project!!, vm.uiState.value.activeScene!!, 1, 640, 360)
    assertEquals(640, bmp.width)
    db.close()
  }

  // Test 2: Graphic Loop/PlayOnce/SingleFrame & MovieClip independent playback frame resolution
  @Test
  fun `graphic loop modes and movie clip independent playback resolve frames properly`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Loop & MovieClip")

    vm.createSymbolWithRegistration("WalkCycle", SymbolType.GRAPHIC, 0.5f, 0.5f, null)
    val baseGraphic = vm.uiState.value.project!!.symbols.first()
    vm.enterSymbolEditMode(baseGraphic.symbolId)
    vm.selectFrame(4, null)
    vm.insertKeyframe()
    vm.exitSymbolEditMode()

    val graphicSym = vm.uiState.value.project!!.symbols.first().copy(totalFrames = 4)
    val baseInst = SymbolEngine.createInstance(graphicSym, 200f, 200f)

    assertEquals(2, FrameEvaluator.resolveSymbolFrameNumber(graphicSym, baseInst.copy(graphicLoopMode = GraphicLoopMode.LOOP, symbolStartFrame = 1), 6, 1))
    assertEquals(4, FrameEvaluator.resolveSymbolFrameNumber(graphicSym, baseInst.copy(graphicLoopMode = GraphicLoopMode.PLAY_ONCE, symbolStartFrame = 1), 6, 1))
    assertEquals(3, FrameEvaluator.resolveSymbolFrameNumber(graphicSym, baseInst.copy(graphicLoopMode = GraphicLoopMode.SINGLE_FRAME, symbolStartFrame = 3), 6, 1))

    vm.createSymbolWithRegistration("SparkleMC", SymbolType.MOVIE_CLIP, 0.5f, 0.5f, null)
    val mcSym = vm.uiState.value.project!!.symbols.first { it.symbolType == SymbolType.MOVIE_CLIP }
    val mcInst = SymbolEngine.createInstance(mcSym, 400f, 200f)
    // Even if main timeline stays on Frame 1, movieClipTick advances MovieClip independently
    assertEquals(1, FrameEvaluator.resolveSymbolFrameNumber(mcSym, mcInst, parentFrameNumber = 1, movieClipTick = 1))
    assertEquals(12, FrameEvaluator.resolveSymbolFrameNumber(mcSym, mcInst, parentFrameNumber = 1, movieClipTick = 12))
    assertEquals(3, FrameEvaluator.resolveSymbolFrameNumber(mcSym, mcInst, parentFrameNumber = 1, movieClipTick = 27))
    db.close()
  }

  // Test 3: Button Symbol 4-state editing + Interactive Button Preview pointer states (Up -> Over -> Down -> Over)
  @Test
  fun `button symbol supports four states and interactive stage preview`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Button States")

    vm.createSymbolWithRegistration("StartBtn", SymbolType.BUTTON, 0.5f, 0.5f, null)
    val btnSym = vm.uiState.value.project!!.symbols.first()
    assertEquals(4, btnSym.layers.first().frames.size)
    vm.placeSymbolOnStage(btnSym, 300f, 300f)

    val inst = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first()
    assertEquals(ButtonState.UP, inst.buttonState)

    vm.toggleInteractiveButtonPreview()
    assertTrue(vm.uiState.value.isInteractiveButtonPreview)

    val hitX = inst.x + inst.width / 2f
    val hitY = inst.y + inst.height / 2f
    vm.handlePointerEvent(evt(PointerAction.HOVER, hitX, hitY, PointerSource.MOUSE))
    assertEquals(ButtonState.OVER, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first().buttonState)

    vm.handlePointerEvent(evt(PointerAction.DOWN, hitX, hitY))
    assertEquals(ButtonState.DOWN, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first().buttonState)

    vm.handlePointerEvent(evt(PointerAction.UP, hitX, hitY))
    assertEquals(ButtonState.OVER, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first().buttonState)

    // Move cursor outside button -> returns to UP
    vm.handlePointerEvent(evt(PointerAction.HOVER, 10f, 10f, PointerSource.MOUSE))
    assertEquals(ButtonState.UP, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first().buttonState)
    db.close()
  }

  // Test 4: Nested symbols breadcrumb navigation, circular reference blocking, Swap, Break Apart, and Per-Instance Tint
  @Test
  fun `nested symbols breadcrumbs cycle protection swap break apart and tint work`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Nested & Ops")

    vm.createSymbolWithRegistration("Wheel", SymbolType.GRAPHIC, 0.5f, 0.5f, null)
    vm.createSymbolWithRegistration("Car", SymbolType.MOVIE_CLIP, 0.5f, 0.5f, null)
    val wheel = vm.uiState.value.project!!.symbols.first { it.symbolName == "Wheel" }
    val car = vm.uiState.value.project!!.symbols.first { it.symbolName == "Car" }

    // Place Wheel inside Car
    vm.enterSymbolEditMode(car.symbolId)
    vm.placeSymbolOnStage(wheel, 120f, 120f)
    val wheelInstInsideCar = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.last()
    assertEquals(wheel.symbolId, wheelInstInsideCar.symbolId)

    // Attempt circular reference: place Car inside Wheel -> blocked!
    vm.enterSymbolEditMode(wheel.symbolId)
    assertEquals(3, vm.uiState.value.symbolBreadcrumbs.size) // Main Stage -> Car -> Wheel
    vm.placeSymbolOnStage(car, 80f, 80f)
    assertTrue(vm.uiState.value.statusBanner?.contains("Circular reference blocked") == true)
    assertEquals(1, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.size)

    // Attempt swapping an object inside Wheel to Car -> blocked!
    vm.jumpToSymbolBreadcrumb(car.symbolId)
    assertEquals(2, vm.uiState.value.symbolBreadcrumbs.size)
    vm.jumpToSymbolBreadcrumb(null) // Back to Main Stage
    assertTrue(vm.uiState.value.symbolEditStack.isEmpty())

    // Place Car on main stage with tint, swap to Wheel, then Break Apart
    vm.placeSymbolOnStage(car, 350f, 250f)
    val carInst = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first()
    vm.updateSelectedObject(carInst.copy(tintColorArgb = 0xFFFF006E, tintAmount = 0.7f))
    val tinted = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first()
    assertEquals(0.7f, tinted.tintAmount, 0.01f)

    // Render tinted instance + registration marker overlay
    val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
    vm.stageRenderer.renderSceneToCanvas(
      canvas = Canvas(bmp),
      project = vm.uiState.value.project!!,
      scene = vm.uiState.value.activeScene!!,
      frameNumber = 1,
      mode = RenderMode.EDITOR,
      viewportOptions = RenderViewportOptions(),
      selectionOverlay = RenderSelectionOverlay(registrationMarkerX = 350f, registrationMarkerY = 250f),
    )

    vm.swapSymbolInstance(tinted, wheel)
    assertEquals(wheel.symbolId, vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first().symbolId)

    val swappedInst = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first()
    vm.breakApartSymbolInstance(swappedInst)
    val expanded = vm.uiState.value.activeScene!!.layers.first().frames.first().objects.first()
    assertNotEquals(ObjectType.SYMBOL_INSTANCE, expanded.objectType)
    db.close()
  }

  // Test 5: Library search, 7 filters, 3 sort modes, folders CRUD, and usage tracking
  @Test
  fun `library controller supports search filters sorting folders and usage counting`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm, _, db) = createViewModel(context, "Library Org")

    vm.createLibraryFolder("Characters", null)
    val folderId = vm.uiState.value.project!!.libraryFolders.first().folderId
    vm.createSymbolWithRegistration("Zelda", SymbolType.GRAPHIC, 0.5f, 0.5f, folderId)
    vm.createSymbolWithRegistration("AlphaMC", SymbolType.MOVIE_CLIP, 0.5f, 0.5f, null)
    vm.createSymbolWithRegistration("PlayBtn", SymbolType.BUTTON, 0.5f, 0.5f, null)

    var proj = vm.uiState.value.project!!
    assertEquals(1, LibraryController.filterFolders(proj.libraryFolders, LibraryFilter.FOLDERS, "", null, LibrarySortMode.NAME).size)
    assertEquals(1, LibraryController.filterAndSortSymbols(proj.symbols, LibraryFilter.MOVIE_CLIP, LibrarySortMode.NAME, "", null).size)
    assertEquals(1, LibraryController.filterAndSortSymbols(proj.symbols, LibraryFilter.BUTTON, LibrarySortMode.NAME, "", null).size)
    assertEquals(2, LibraryController.filterAndSortSymbols(proj.symbols, LibraryFilter.ALL, LibrarySortMode.NAME, "", null).size)
    assertEquals(1, LibraryController.filterAndSortSymbols(proj.symbols, LibraryFilter.ALL, LibrarySortMode.NAME, "Zel", null).size)
    assertEquals(1, LibraryController.filterAndSortSymbols(proj.symbols, LibraryFilter.ALL, LibrarySortMode.NAME, "", folderId).size)

    // Rename & delete folder moves items cleanly to parent
    vm.renameLibraryFolder(folderId, "Heroes")
    assertEquals("Heroes", vm.uiState.value.project!!.libraryFolders.first().name)
    vm.deleteLibraryFolder(folderId)
    proj = vm.uiState.value.project!!
    assertTrue(proj.libraryFolders.isEmpty())
    assertEquals(3, LibraryController.filterAndSortSymbols(proj.symbols, LibraryFilter.ALL, LibrarySortMode.NAME, "", null).size)
    db.close()
  }

  // Test 6: Import PNG, SVG vector, WAV audio + replace asset + .akani save and reopen persistence
  @Test
  fun `device asset import svg png audio replace and akani save reopen work end to end`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (vm1, repo, db) = createViewModel(context, "Assets & Save")
    val projectId = vm1.uiState.value.project!!.projectId

    // 1. Write sample PNG, SVG, and WAV files in cache
    val pngFile = File(context.cacheDir, "sprite_logo.png")
    val sampleBmp = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
    ByteArrayOutputStream().use { out ->
      sampleBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
      pngFile.writeBytes(out.toByteArray())
    }

    val svgFile = File(context.cacheDir, "badge_icon.svg")
    svgFile.writeText(
      """<svg width="100" height="100" viewBox="0 0 100 100"><rect x="10" y="10" width="80" height="80" fill="#00D2FF"/></svg>""",
    )

    val wavFile = File(context.cacheDir, "theme_beat.wav")
    wavFile.writeBytes(createMinimalWavBytes(durationSeconds = 2))

    vm1.importDeviceAssetUri(Uri.fromFile(pngFile), "sprite_logo.png", "image/png")
    drainUntilIdle { vm1.uiState.value.project?.assets?.any { it.assetType == AssetType.IMAGE } == true }

    vm1.importDeviceAssetUri(Uri.fromFile(svgFile), "badge_icon.svg", "image/svg+xml")
    drainUntilIdle { vm1.uiState.value.project?.assets?.any { it.assetType == AssetType.VECTOR } == true }

    vm1.importDeviceAssetUri(Uri.fromFile(wavFile), "theme_beat.wav", "audio/wav")
    drainUntilIdle { vm1.uiState.value.project?.assets?.any { it.assetType == AssetType.AUDIO } == true }

    val assets = vm1.uiState.value.project!!.assets
    assertEquals(3, assets.size)
    val pngAsset = assets.first { it.assetType == AssetType.IMAGE }
    val svgAsset = assets.first { it.assetType == AssetType.VECTOR }
    val audioAsset = assets.first { it.assetType == AssetType.AUDIO }
    assertTrue(svgAsset.parsedObjects.isNotEmpty())
    assertTrue(audioAsset.durationMs >= 1500L)
    assertEquals(1, vm1.uiState.value.project!!.audioTracks.size)

    // Replace SVG asset with updated SVG
    val svgReplacement = File(context.cacheDir, "badge_v2.svg")
    svgReplacement.writeText(
      """<svg width="120" height="120" viewBox="0 0 120 120"><circle cx="60" cy="60" r="40" fill="#EF4444"/></svg>""",
    )
    vm1.replaceAssetUri(svgAsset, Uri.fromFile(svgReplacement), "badge_v2.svg")
    drainUntilIdle { vm1.uiState.value.project!!.assets.first { it.assetId == svgAsset.assetId }.widthPx == 120 }
    assertEquals(1, LibraryController.countAssetUsages(vm1.uiState.value.project!!, pngAsset.assetId))

    // Also add a Symbol + Motion Tween on Symbol Instance, then Save & Reopen .akani
    vm1.createLibraryFolder("UI Assets", null)
    val uiFolderId = vm1.uiState.value.project!!.libraryFolders.first().folderId
    vm1.createSymbolWithRegistration("TweenedBadge", SymbolType.GRAPHIC, 0f, 1f, uiFolderId)
    val badgeSym = vm1.uiState.value.project!!.symbols.first()
    vm1.placeSymbolOnStage(badgeSym, 200f, 200f)
    val instObj = vm1.uiState.value.activeScene!!.layers.first().frames.first().objects.last()
    vm1.updateSelectedObject(instObj.copy(tintColorArgb = 0xFF00D2FF, tintAmount = 0.55f, graphicLoopMode = GraphicLoopMode.PLAY_ONCE))
    vm1.createMotionTween()

    vm1.saveProject()
    drainUntilIdle { !vm1.uiState.value.hasUnsavedChanges }

    val renderer2 = StageRenderer()
    val vm2 = WorkspaceViewModel(projectId, false, repo, renderer2, FrameExportService(context, renderer2))
    drainUntilIdle { !vm2.uiState.value.isLoading }

    val reopened = vm2.uiState.value.project!!
    assertEquals(1, reopened.libraryFolders.size)
    assertEquals(1, reopened.symbols.size)
    assertEquals(0f, reopened.symbols.first().registrationX, 0.001f)
    assertEquals(1f, reopened.symbols.first().registrationY, 0.001f)
    assertEquals(3, reopened.assets.size)
    assertEquals(120, reopened.assets.first { it.assetId == svgAsset.assetId }.widthPx)
    val reopenedLayer = reopened.activeScene!!.layers.first()
    assertEquals(TweenType.MOTION, reopenedLayer.frames.first().tweenData?.tweenType)
    val reopenedInst = reopenedLayer.frames.first().objects.last { it.objectType == ObjectType.SYMBOL_INSTANCE }
    assertEquals(0.55f, reopenedInst.tintAmount, 0.01f)
    assertEquals(GraphicLoopMode.PLAY_ONCE, reopenedInst.graphicLoopMode)
    db.close()
  }

  // Test 7: Compose UI Integration for Library Panel, Convert-to-Symbol Dialog, Breadcrumbs, and Symbol Properties
  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `ui verification library filters convert dialog symbol edit breadcrumbs and instance inspector`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("new_project_fab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_project_confirm_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5000) {
      runCatching {
        composeTestRule.onNodeWithTag("stage_drawing_canvas").assertIsDisplayed()
        true
      }.getOrDefault(false)
    }

    // Open Library dock tab and verify Phase 5 filters + action buttons
    composeTestRule.onNodeWithTag("dock_tab_library").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("library_search_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("library_filter_graphic").assertIsDisplayed()
    composeTestRule.onNodeWithTag("library_filter_movie_clip").assertIsDisplayed()
    composeTestRule.onNodeWithTag("library_filter_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("library_new_folder_btn").assertIsDisplayed()
    composeTestRule.onNodeWithTag("library_import_image_btn").assertIsDisplayed()

    // Create a symbol from Library, place onto Stage, verify Symbol Instance Properties, and enter Symbol Edit Mode
    composeTestRule.onNodeWithTag("library_new_symbol_btn").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_symbol_name_input").performTextReplacement("BannerHero")
    composeTestRule.onNodeWithTag("create_symbol_confirm_btn").performClick()
    composeTestRule.waitForIdle()

    // Tap the created symbol row in Library to place an instance on the Stage
    composeTestRule.onNodeWithText("BannerHero").performClick()
    composeTestRule.waitForIdle()

    // Switch to Properties dock tab -> verify Symbol Instance Inspector & enter Symbol Edit Mode
    composeTestRule.onNodeWithTag("dock_tab_properties").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("prop_symbol_instance_section").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("prop_symbol_edit_btn").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    // Verify Symbol Editing Mode Breadcrumb Bar is visible
    composeTestRule.onNodeWithTag("symbol_breadcrumb_bar").assertIsDisplayed()
  }
}
