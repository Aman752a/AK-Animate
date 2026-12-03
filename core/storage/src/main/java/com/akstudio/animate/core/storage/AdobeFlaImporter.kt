package com.akstudio.animate.core.storage

import android.util.Xml
import com.akstudio.animate.core.model.AnimationFrame
import com.akstudio.animate.core.model.AnimationLayer
import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.AnimationProject
import com.akstudio.animate.core.model.FrameType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.Scene
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * First-pass data-only importer for ZIP/XFL-based Adobe Animate FLA files.
 * It imports document settings, layer structure, frame spans and symbol instances.
 * It does not execute ActionScript, JavaScript, JSFL or other embedded code.
 */
internal object AdobeFlaImporter {
    private const val MAX_ENTRIES = 5000
    private const val MAX_ENTRY_BYTES = 16L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 96L * 1024 * 1024

    fun import(file: File, projectName: String): AnimationProject {
        require(file.isFile && file.length() > 0L) { "FLA file is empty or missing" }
        var total = 0L
        var entries = 0
        var documentXml: ByteArray? = null
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= MAX_ENTRIES) { "FLA archive has too many entries" }
                val name = entry.name.replace('\\', '/')
                require(!name.startsWith("/") && name.split('/').none { it == ".." }) {
                    "FLA archive contains an unsafe path"
                }
                if (!entry.isDirectory) {
                    val capture = name == "DOMDocument.xml"
                    val out = if (capture) java.io.ByteArrayOutputStream() else null
                    val buffer = ByteArray(8192)
                    var entryBytes = 0L
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        entryBytes += count
                        total += count
                        require(entryBytes <= MAX_ENTRY_BYTES && total <= MAX_TOTAL_BYTES) {
                            "FLA archive exceeds the safe import limits"
                        }
                        out?.write(buffer, 0, count)
                    }
                    if (capture) documentXml = out?.toByteArray()
                }
                zip.closeEntry()
            }
        }
        val xml = documentXml ?: error(
            "यह पुराना binary FLA है। अभी केवल ZIP/XFL आधारित Adobe Animate FLA समर्थित है।"
        )
        return parseDocument(xml, projectName)
    }

    private fun parseDocument(xml: ByteArray, projectName: String): AnimationProject {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(xml.inputStream(), "UTF-8")

        var width = 1920
        var height = 1080
        var fps = 24
        val layers = mutableListOf<AnimationLayer>()
        var currentLayerName: String? = null
        var currentVisible = true
        var currentLocked = false
        var currentFrames = mutableListOf<AnimationFrame>()
        var frameIndex = 0
        var frameDuration = 1
        var frameLabel = ""
        var frameObjects = mutableListOf<AnimationObject>()
        var insideFrame = false
        var objectIndex = 0

        fun finishFrame() {
            if (!insideFrame) return
            currentFrames.add(
                AnimationFrame(
                    frameNumber = frameIndex + 1,
                    frameType = if (frameObjects.isEmpty()) FrameType.BLANK_KEYFRAME else FrameType.KEYFRAME,
                    durationFrames = frameDuration.coerceIn(1, 100000),
                    label = frameLabel,
                    objects = frameObjects.toList()
                )
            )
            insideFrame = false
            frameObjects = mutableListOf()
        }
        fun finishLayer() {
            finishFrame()
            val name = currentLayerName ?: return
            layers.add(
                AnimationLayer(
                    layerId = "fla_layer_${layers.size + 1}",
                    layerName = name.ifBlank { "Layer ${layers.size + 1}" },
                    isVisible = currentVisible,
                    isLocked = currentLocked,
                    frames = currentFrames.toList()
                )
            )
            currentLayerName = null
            currentFrames = mutableListOf()
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "DOMDocument" -> {
                        width = parser.getAttributeValue(null, "width")?.toFloatOrNull()?.toInt()?.coerceIn(1, 16384) ?: width
                        height = parser.getAttributeValue(null, "height")?.toFloatOrNull()?.toInt()?.coerceIn(1, 16384) ?: height
                        fps = parser.getAttributeValue(null, "frameRate")?.toFloatOrNull()?.toInt()?.coerceIn(1, 120) ?: fps
                    }
                    "DOMLayer" -> {
                        finishLayer()
                        currentLayerName = parser.getAttributeValue(null, "name") ?: "Layer ${layers.size + 1}"
                        currentVisible = parser.getAttributeValue(null, "visible") != "false"
                        currentLocked = parser.getAttributeValue(null, "locked") == "true"
                    }
                    "DOMFrame" -> if (currentLayerName != null) {
                        finishFrame()
                        insideFrame = true
                        frameIndex = parser.getAttributeValue(null, "index")?.toIntOrNull() ?: 0
                        frameDuration = parser.getAttributeValue(null, "duration")?.toIntOrNull() ?: 1
                        frameLabel = parser.getAttributeValue(null, "name") ?: ""
                    }
                    "DOMSymbolInstance" -> if (insideFrame) {
                        val symbolName = parser.getAttributeValue(null, "libraryItemName") ?: "Imported Symbol"
                        objectIndex++
                        frameObjects.add(
                            AnimationObject(
                                objectId = "fla_object_$objectIndex",
                                name = symbolName.substringAfterLast('/'),
                                objectType = ObjectType.SYMBOL_INSTANCE,
                                symbolId = symbolName
                            )
                        )
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "DOMFrame" -> finishFrame()
                    "DOMLayer" -> finishLayer()
                }
            }
            event = parser.next()
        }
        finishLayer()
        require(layers.isNotEmpty()) { "FLA document में कोई timeline layer नहीं मिली" }

        val sceneId = "fla_scene_${UUID.randomUUID().toString().take(8)}"
        val frameCount = layers.maxOfOrNull { layer ->
            layer.frames.sumOf { it.durationFrames }
        }?.coerceAtLeast(1) ?: 1
        val scene = Scene(
            sceneId = sceneId,
            sceneName = "Scene 1",
            layers = layers,
            totalFrames = frameCount
        )
        val now = System.currentTimeMillis()
        return AnimationProject(
            projectId = "fla_${UUID.randomUUID()}",
            projectName = projectName.ifBlank { "Imported Adobe Animate" },
            canvasWidth = width,
            canvasHeight = height,
            fps = fps,
            scenes = listOf(scene),
            activeSceneId = sceneId,
            createdAtMillis = now,
            updatedAtMillis = now,
            metadataExtras = mapOf(
                "importedFrom" to "Adobe Animate FLA/XFL",
                "importLimitations" to "First pass: stage, layers, frame spans and symbol instances. Vector shape conversion, nested symbol timelines, filters, audio and scripts are not imported yet."
            )
        )
    }

}
