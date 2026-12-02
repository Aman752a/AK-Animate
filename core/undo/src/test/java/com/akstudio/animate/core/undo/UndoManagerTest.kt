package com.akstudio.animate.core.undo

import com.akstudio.animate.core.model.ProjectFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoManagerTest {
  @Test
  fun `undo redo and jumpTo preserve snapshot history`() {
    val manager = UndoManager(maxHistorySize = 5)
    val p0 = ProjectFactory.createNewProject("V0")
    manager.initialize(p0)
    assertFalse(manager.state.value.canUndo)

    val p1 = p0.copy(projectName = "V1")
    val p2 = p0.copy(projectName = "V2")
    manager.record("Rename V1", p1)
    manager.record("Rename V2", p2)

    assertTrue(manager.state.value.canUndo)
    assertEquals("V1", manager.undo()?.projectName)
    assertEquals("V0", manager.undo()?.projectName)
    assertEquals("V2", manager.jumpTo(2)?.projectName)
  }
}
