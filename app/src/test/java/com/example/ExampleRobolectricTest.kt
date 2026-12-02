package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `read app name from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("AK Animate Studio", appName)
  }

  @Test
  fun `home screen launches creates project and opens adaptive portrait workspace`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("AK Animate Studio").assertIsDisplayed()
    composeTestRule.onNodeWithTag("new_project_fab").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("create_project_confirm_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5000) {
      runCatching {
        composeTestRule.onNodeWithTag("stage_drawing_canvas").assertIsDisplayed()
        true
      }.getOrDefault(false)
    }
    composeTestRule.onNodeWithTag("stage_drawing_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tool_selection").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tools_lazy_list").performScrollToNode(hasTestTag("tool_brush"))
    composeTestRule.onNodeWithTag("tool_brush").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    // In portrait mode, open the expandable Timeline drawer and verify transport controls
    composeTestRule.onNodeWithTag("portrait_panel_timeline").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("timeline_play_pause").assertIsDisplayed()
    composeTestRule.onNodeWithTag("timeline_insert_keyframe").assertIsDisplayed()

    // Switch to Properties panel
    composeTestRule.onNodeWithTag("portrait_panel_properties").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("prop_apply_stage_size").performScrollTo().assertIsDisplayed()
  }

  @Test
  @Config(sdk = [36], qualifiers = "w1280dp-h800dp")
  fun `landscape desktop workspace shows tools stage right dock and bottom timeline simultaneously`() {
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
    composeTestRule.onNodeWithTag("stage_drawing_canvas").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tool_selection").assertIsDisplayed()
    composeTestRule.onNodeWithTag("timeline_play_pause").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dock_tab_properties").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dock_tab_library").performClick()
    composeTestRule.waitForIdle()

    // Open Phase 2 ColorPanel and verify Gradient & HEX controls
    composeTestRule.onNodeWithTag("dock_tab_color_swatches").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("color_hex_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("fill_type_linear_gradient").performClick()
    composeTestRule.waitForIdle()

    // Select Brush tool and verify Brush presets strip appears
    composeTestRule.onNodeWithTag("tools_lazy_list").performScrollToNode(hasTestTag("tool_brush"))
    composeTestRule.onNodeWithTag("tool_brush").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("brush_preset_ink").assertIsDisplayed()
  }
}
