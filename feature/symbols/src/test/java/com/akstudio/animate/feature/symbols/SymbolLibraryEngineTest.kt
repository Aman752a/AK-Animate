package com.akstudio.animate.feature.symbols

import com.akstudio.animate.core.common.SvgVectorParser
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.ButtonState
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.ProjectFactory
import com.akstudio.animate.core.model.RegistrationPointPreset
import com.akstudio.animate.core.model.SymbolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SymbolLibraryEngineTest {

  @Test
  fun `graphic movie clip and 4 state button symbol creation normalize geometry and pivot`() {
    val body =
      AnimationObject(
        objectId = "o1",
        name = "Body",
        objectType = ObjectType.RECTANGLE,
        x = 200f,
        y = 100f,
        width = 80f,
        height = 60f,
        fillColorArgb = 0xFFE63946,
      )
    val head =
      AnimationObject(
        objectId = "o2",
        name = "Head",
        objectType = ObjectType.OVAL,
        x = 220f,
        y = 60f,
        width = 40f,
        height = 40f,
        fillColorArgb = 0xFFFFB703,
      )

    val (graphicSym, graphicInst) =
      SymbolFactory.createFromObjects(
        sources = listOf(body, head),
        symbolName = "Hero",
        type = SymbolType.GRAPHIC,
        registrationX = RegistrationPointPreset.BOTTOM_CENTER.normX,
        registrationY = RegistrationPointPreset.BOTTOM_CENTER.normY,
      )
    assertEquals(SymbolType.GRAPHIC, graphicSym.symbolType)
    assertEquals(1, graphicSym.totalFrames)
    assertEquals(0.5f, graphicSym.registrationX, 0.001f)
    assertEquals(1.0f, graphicSym.registrationY, 0.001f)
    assertEquals(ObjectType.SYMBOL_INSTANCE, graphicInst.objectType)
    assertEquals(200f, graphicInst.x, 0.01f)
    assertEquals(60f, graphicInst.y, 0.01f)
    assertEquals(80f, graphicInst.width, 0.01f)
    assertEquals(100f, graphicInst.height, 0.01f)

    // Children normalized relative to group minX=200, minY=60
    val symChildren = graphicSym.layers.first().frames.first().objects
    assertEquals(2, symChildren.size)
    assertEquals(0f, symChildren[0].x, 0.01f)
    assertEquals(40f, symChildren[0].y, 0.01f)
    assertEquals(20f, symChildren[1].x, 0.01f)
    assertEquals(0f, symChildren[1].y, 0.01f)

    val mcSym = SymbolFactory.createEmptySymbol("Spinner", SymbolType.MOVIE_CLIP)
    assertEquals(SymbolType.MOVIE_CLIP, mcSym.symbolType)
    assertEquals(24, mcSym.totalFrames)

    val btnSym = SymbolFactory.createEmptySymbol("PlayBtn", SymbolType.BUTTON)
    assertEquals(SymbolType.BUTTON, btnSym.symbolType)
    assertEquals(4, btnSym.totalFrames)
    val btnFrames = btnSym.layers.first().frames.map { it.frameNumber }
    assertEquals(listOf(1, 2, 3, 4), btnFrames)
    assertEquals(ButtonState.UP.frameNumber, 1)
    assertEquals(ButtonState.HIT.frameNumber, 4)
  }

  @Test
  fun `nested symbol cycle detection blocks direct and transitive cycles`() {
    val leafC = SymbolFactory.createEmptySymbol("LeafC", SymbolType.GRAPHIC)
    val leafCInst = SymbolEngine.createInstance(leafC, 50f, 50f)
    val midB =
      SymbolFactory.createEmptySymbol("MidB", SymbolType.MOVIE_CLIP).let { base ->
        val updatedLayer =
          base.layers.first().copy(
            frames = listOf(AnimationFrame(1, FrameType.KEYFRAME, objects = listOf(leafCInst))),
          )
        base.copy(layers = listOf(updatedLayer))
      }
    val midBInst = SymbolEngine.createInstance(midB, 50f, 50f)
    val rootA =
      SymbolFactory.createEmptySymbol("RootA", SymbolType.GRAPHIC).let { base ->
        val updatedLayer =
          base.layers.first().copy(
            frames = listOf(AnimationFrame(1, FrameType.KEYFRAME, objects = listOf(midBInst))),
          )
        base.copy(layers = listOf(updatedLayer))
      }

    val all = listOf(rootA, midB, leafC)

    // Self cycle: A -> A
    assertTrue(SymbolEngine.wouldCreateCycle(all, rootA.symbolId, rootA.symbolId))
    // Reverse cycle: placing RootA inside MidB (A -> B -> A)
    assertTrue(SymbolEngine.wouldCreateCycle(all, midB.symbolId, rootA.symbolId))
    // Deep transitive cycle: placing RootA inside LeafC (A -> B -> C -> A)
    assertTrue(SymbolEngine.wouldCreateCycle(all, leafC.symbolId, rootA.symbolId))
    // Valid nesting: placing LeafC inside RootA (does not create a cycle)
    assertFalse(SymbolEngine.wouldCreateCycle(all, rootA.symbolId, leafC.symbolId))
    // Valid placement on Main Stage (targetParentSymbolId = null)
    assertFalse(SymbolEngine.wouldCreateCycle(all, null, rootA.symbolId))
    assertTrue(SymbolEngine.wouldObjectsCreateCycle(all, leafC.symbolId, listOf(midBInst)))
  }

  @Test
  fun `swap duplicate rename replaceAll and break apart behave accurately`() {
    val baseProj = ProjectFactory.createNewProject("SymOps")
    val symA = SymbolFactory.createEmptySymbol("HeroA", SymbolType.GRAPHIC)
    val symB = SymbolFactory.createEmptySymbol("HeroB", SymbolType.MOVIE_CLIP)

    val inst1 = SymbolEngine.createInstance(symA, 200f, 200f)
    assertEquals(symA.symbolId, inst1.symbolId)

    val swapped = SymbolEngine.swapSymbolInstance(inst1, symB)
    assertEquals(symB.symbolId, swapped.symbolId)
    assertEquals("HeroB", swapped.name)

    val dup = SymbolEngine.duplicateSymbol(symA, listOf(symA, symB))
    assertNotEquals(symA.symbolId, dup.symbolId)
    assertEquals("HeroA Copy", dup.symbolName)

    val scene0 = baseProj.activeScene!!
    val layer0 =
      scene0.layers.first().copy(
        frames = listOf(AnimationFrame(1, FrameType.KEYFRAME, objects = listOf(inst1))),
      )
    val projWithInst =
      baseProj.copy(
        scenes = listOf(scene0.copy(layers = listOf(layer0))),
        symbols = listOf(symA, symB),
      )
    assertEquals(1, SymbolEngine.countInstancesInProject(projWithInst, symA.symbolId))
    assertEquals(0, SymbolEngine.countInstancesInProject(projWithInst, symB.symbolId))

    val renamed = SymbolEngine.renameSymbol(projWithInst, symA.symbolId, "RenamedHero")
    assertEquals("RenamedHero", renamed.symbols.first { it.symbolId == symA.symbolId }.symbolName)

    val replaced = SymbolEngine.replaceAllSymbolUsages(renamed, symA.symbolId, symB.symbolId)
    assertEquals(0, SymbolEngine.countInstancesInProject(replaced, symA.symbolId))
    assertEquals(1, SymbolEngine.countInstancesInProject(replaced, symB.symbolId))

    val broken = SymbolEngine.breakApartInstance(inst1.copy(scaleX = 1.5f, rotationDegrees = 15f), symA, 1)
    assertEquals(1, broken.size)
    assertEquals(ObjectType.RECTANGLE, broken.first().objectType)
    assertEquals(15f, broken.first().rotationDegrees, 0.01f)
  }

  @Test
  fun `svg vector parser extracts shapes curves and inherited group styles`() {
    val svg =
      """
      <svg width="240" height="120" viewBox="0 0 240 120">
        <g fill="#FF5500" stroke="#002244" stroke-width="3">
          <rect x="10" y="15" width="60" height="40" rx="6" />
          <circle cx="120" cy="40" r="20" style="fill: rgb(0, 128, 255);" />
          <ellipse cx="190" cy="60" rx="25" ry="12" />
          <path d="M 10 80 L 60 80 C 80 80 90 100 110 100 Z" />
        </g>
      </svg>
      """.trimIndent()

    val parsed = SvgVectorParser.parse(svg)
    assertEquals(240, parsed.widthPx)
    assertEquals(120, parsed.heightPx)
    assertEquals(4, parsed.objects.size)

    val rect = parsed.objects[0]
    assertEquals(ObjectType.RECTANGLE, rect.objectType)
    assertEquals(6f, rect.cornerRadius, 0.01f)
    assertEquals(0xFFFF5500, rect.fillColorArgb)
    assertEquals(0xFF002244, rect.strokeColorArgb)

    val circle = parsed.objects[1]
    assertEquals(ObjectType.OVAL, circle.objectType)
    assertEquals(40f, circle.width, 0.01f)
    assertEquals(0xFF0080FF, circle.fillColorArgb)

    val ellipse = parsed.objects[2]
    assertEquals(ObjectType.OVAL, ellipse.objectType)
    assertEquals(50f, ellipse.width, 0.01f)
    assertEquals(24f, ellipse.height, 0.01f)

    val pathObj = parsed.objects[3]
    assertEquals(ObjectType.PEN_PATH, pathObj.objectType)
    assertTrue(pathObj.isClosedPath)
    assertEquals(3, pathObj.points.size)
    assertEquals(80f, pathObj.points[1].controlOutX!!, 0.01f)
    assertEquals(90f, pathObj.points[2].controlInX!!, 0.01f)
  }
}
