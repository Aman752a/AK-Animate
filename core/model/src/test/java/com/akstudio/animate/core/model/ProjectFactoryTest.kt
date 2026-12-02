package com.akstudio.animate.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ProjectFactoryTest {
  @Test
  fun `default project contains scene layer and blank keyframe`() {
    val project = ProjectFactory.createNewProject("  ", 1280, 720, 30)
    assertEquals("Untitled Animation", project.projectName)
    assertEquals(1280, project.canvasWidth)
    assertEquals(720, project.canvasHeight)
    assertEquals(30, project.fps)
    val scene = project.activeScene
    assertNotNull(scene)
    assertEquals(1, scene!!.layers.size)
    assertEquals(FrameType.BLANK_KEYFRAME, scene.layers.first().frames.first().frameType)
  }

  @Test
  fun `all 18 studio tools have unique ids and shortcuts`() {
    val tools = StudioTool.entries
    assertEquals(18, tools.size)
    assertEquals(18, tools.map { it.id }.toSet().size)
    assertEquals(18, tools.map { it.shortcut }.toSet().size)
  }
}
