package com.akstudio.animate.core.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import com.akstudio.animate.core.model.StudioTool
import org.junit.Assert.assertEquals
import org.junit.Test

class InputNormalizerTest {
  @Test
  fun `stage viewport coordinate mapping round trips accurately`() {
    val transform = StageViewportTransform(zoom = 0.5f, panX = 40f, panY = -20f, canvasWidth = 1920, canvasHeight = 1080)
    val (sx, sy) = transform.stageToScreen(960f, 540f, 1280f, 720f)
    val (rx, ry) = transform.screenToStage(sx, sy, 1280f, 720f)
    assertEquals(960f, rx, 0.1f)
    assertEquals(540f, ry, 0.1f)
  }

  @Test
  fun `all studio tools map from distinct shortcuts`() {
    assertEquals("V", StudioTool.SELECTION.shortcut)
    assertEquals("B", StudioTool.BRUSH.shortcut)
    assertEquals("T", StudioTool.TEXT.shortcut)
  }
}
