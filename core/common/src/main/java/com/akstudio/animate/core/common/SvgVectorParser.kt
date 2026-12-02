package com.akstudio.animate.core.common

import com.akstudio.animate.core.model.AnimationObject
import com.akstudio.animate.core.model.FillStyle
import com.akstudio.animate.core.model.FillType
import com.akstudio.animate.core.model.ObjectType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.StrokeStyle
import com.akstudio.animate.core.model.StrokeType
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.max
import kotlin.math.min

data class SvgParseResult(
  val widthPx: Int,
  val heightPx: Int,
  val objects: List<AnimationObject>,
)

object SvgVectorParser {

  private data class InheritedSvgStyle(
    val fillColorArgb: Long? = 0xFF141821,
    val hasExplicitFill: Boolean = false,
    val strokeColorArgb: Long? = null,
    val strokeWidth: Float = 2f,
    val opacity: Float = 1f,
  )

  fun parse(svgText: String): SvgParseResult {
    if (svgText.isBlank()) return SvgParseResult(200, 200, emptyList())
    return try {
      val factory =
        DocumentBuilderFactory.newInstance().apply {
          isNamespaceAware = false
          runCatching {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
          }
        }
      val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(svgText.toByteArray(Charsets.UTF_8)))
      val root = doc.documentElement ?: return SvgParseResult(200, 200, emptyList())

      val viewBoxNums = parseNumberList(root.getAttribute("viewBox"))
      val vbMinX = viewBoxNums.getOrNull(0) ?: 0f
      val vbMinY = viewBoxNums.getOrNull(1) ?: 0f
      val vbW = viewBoxNums.getOrNull(2)?.takeIf { it > 0f }
      val vbH = viewBoxNums.getOrNull(3)?.takeIf { it > 0f }

      val attrW = parseDimension(root.getAttribute("width"))
      val attrH = parseDimension(root.getAttribute("height"))

      val objects = mutableListOf<AnimationObject>()
      collectElementObjects(
        element = root,
        inherited = InheritedSvgStyle(),
        offsetX = -vbMinX,
        offsetY = -vbMinY,
        out = objects,
      )

      val resolvedW =
        (attrW ?: vbW ?: objects.maxOfOrNull { it.x + it.width } ?: 200f)
          .coerceAtLeast(16f)
          .toInt()
      val resolvedH =
        (attrH ?: vbH ?: objects.maxOfOrNull { it.y + it.height } ?: 200f)
          .coerceAtLeast(16f)
          .toInt()

      val scaleX = if (vbW != null && attrW != null && vbW > 0f) attrW / vbW else 1f
      val scaleY = if (vbH != null && attrH != null && vbH > 0f) attrH / vbH else 1f
      val finalObjects =
        if (kotlin.math.abs(scaleX - 1f) < 0.001f && kotlin.math.abs(scaleY - 1f) < 0.001f) {
          objects
        } else {
          objects.map { scaleObject(it, scaleX, scaleY) }
        }

      SvgParseResult(widthPx = resolvedW, heightPx = resolvedH, objects = finalObjects)
    } catch (_: Exception) {
      SvgParseResult(200, 200, emptyList())
    }
  }

  private fun collectElementObjects(
    element: Element,
    inherited: InheritedSvgStyle,
    offsetX: Float,
    offsetY: Float,
    out: MutableList<AnimationObject>,
  ) {
    val style = mergeStyle(element, inherited)
    val tag = element.tagName.substringAfter(':').lowercase()

    when (tag) {
      "rect" -> parseRect(element, style, offsetX, offsetY)?.let(out::add)
      "circle" -> parseCircle(element, style, offsetX, offsetY)?.let(out::add)
      "ellipse" -> parseEllipse(element, style, offsetX, offsetY)?.let(out::add)
      "line" -> parseLine(element, style, offsetX, offsetY)?.let(out::add)
      "polygon" -> parsePoly(element, style, offsetX, offsetY, closed = true)?.let(out::add)
      "polyline" -> parsePoly(element, style, offsetX, offsetY, closed = false)?.let(out::add)
      "path" -> out.addAll(parsePathElement(element, style, offsetX, offsetY))
    }

    val children = element.childNodes
    for (i in 0 until children.length) {
      val node = children.item(i)
      if (node.nodeType == Node.ELEMENT_NODE) {
        collectElementObjects(node as Element, style, offsetX, offsetY, out)
      }
    }
  }

  private fun parseRect(
    el: Element,
    style: InheritedSvgStyle,
    offsetX: Float,
    offsetY: Float,
  ): AnimationObject? {
    val x = (parseDimension(el.getAttribute("x")) ?: 0f) + offsetX
    val y = (parseDimension(el.getAttribute("y")) ?: 0f) + offsetY
    val w = parseDimension(el.getAttribute("width")) ?: return null
    val h = parseDimension(el.getAttribute("height")) ?: return null
    if (w <= 0f || h <= 0f) return null
    val rx = parseDimension(el.getAttribute("rx")) ?: parseDimension(el.getAttribute("ry")) ?: 0f
    return buildStyledObject(
      name = "SVG Rect",
      type = ObjectType.RECTANGLE,
      x = x,
      y = y,
      w = w,
      h = h,
      style = style,
      cornerRadius = rx,
    )
  }

  private fun parseCircle(
    el: Element,
    style: InheritedSvgStyle,
    offsetX: Float,
    offsetY: Float,
  ): AnimationObject? {
    val cx = (parseDimension(el.getAttribute("cx")) ?: 0f) + offsetX
    val cy = (parseDimension(el.getAttribute("cy")) ?: 0f) + offsetY
    val r = parseDimension(el.getAttribute("r")) ?: return null
    if (r <= 0f) return null
    return buildStyledObject(
      name = "SVG Circle",
      type = ObjectType.OVAL,
      x = cx - r,
      y = cy - r,
      w = r * 2f,
      h = r * 2f,
      style = style,
    )
  }

  private fun parseEllipse(
    el: Element,
    style: InheritedSvgStyle,
    offsetX: Float,
    offsetY: Float,
  ): AnimationObject? {
    val cx = (parseDimension(el.getAttribute("cx")) ?: 0f) + offsetX
    val cy = (parseDimension(el.getAttribute("cy")) ?: 0f) + offsetY
    val rx = parseDimension(el.getAttribute("rx")) ?: return null
    val ry = parseDimension(el.getAttribute("ry")) ?: return null
    if (rx <= 0f || ry <= 0f) return null
    return buildStyledObject(
      name = "SVG Ellipse",
      type = ObjectType.OVAL,
      x = cx - rx,
      y = cy - ry,
      w = rx * 2f,
      h = ry * 2f,
      style = style,
    )
  }

  private fun parseLine(
    el: Element,
    style: InheritedSvgStyle,
    offsetX: Float,
    offsetY: Float,
  ): AnimationObject {
    val x1 = (parseDimension(el.getAttribute("x1")) ?: 0f) + offsetX
    val y1 = (parseDimension(el.getAttribute("y1")) ?: 0f) + offsetY
    val x2 = (parseDimension(el.getAttribute("x2")) ?: 0f) + offsetX
    val y2 = (parseDimension(el.getAttribute("y2")) ?: 0f) + offsetY
    val strokeCol = style.strokeColorArgb ?: style.fillColorArgb ?: 0xFF141821
    val lineStyle = style.copy(fillColorArgb = null, strokeColorArgb = strokeCol)
    return buildStyledObject(
      name = "SVG Line",
      type = ObjectType.LINE,
      x = min(x1, x2),
      y = min(y1, y2),
      w = max(1f, kotlin.math.abs(x2 - x1)),
      h = max(1f, kotlin.math.abs(y2 - y1)),
      style = lineStyle,
      points = listOf(PathPoint(x1, y1), PathPoint(x2, y2)),
    )
  }

  private fun parsePoly(
    el: Element,
    style: InheritedSvgStyle,
    offsetX: Float,
    offsetY: Float,
    closed: Boolean,
  ): AnimationObject? {
    val nums = parseNumberList(el.getAttribute("points"))
    if (nums.size < 4) return null
    val pts = mutableListOf<PathPoint>()
    var i = 0
    while (i + 1 < nums.size) {
      pts.add(PathPoint(nums[i] + offsetX, nums[i + 1] + offsetY))
      i += 2
    }
    if (pts.size < 2) return null
    val bounds = pointsBounds(pts)
    return buildStyledObject(
      name = if (closed) "SVG Polygon" else "SVG Polyline",
      type = ObjectType.PEN_PATH,
      x = bounds[0],
      y = bounds[1],
      w = max(1f, bounds[2] - bounds[0]),
      h = max(1f, bounds[3] - bounds[1]),
      style = if (closed) style else style.copy(fillColorArgb = null),
      points = pts,
      closed = closed,
    )
  }

  private fun parsePathElement(
    el: Element,
    style: InheritedSvgStyle,
    offsetX: Float,
    offsetY: Float,
  ): List<AnimationObject> {
    val d = el.getAttribute("d")
    if (d.isBlank()) return emptyList()
    val subpaths = parseSvgPathData(d, offsetX, offsetY)
    return subpaths.mapNotNull { (pts, closed) ->
      if (pts.isEmpty()) return@mapNotNull null
      val bounds = pointsBounds(pts)
      buildStyledObject(
        name = "SVG Path",
        type = ObjectType.PEN_PATH,
        x = bounds[0],
        y = bounds[1],
        w = max(1f, bounds[2] - bounds[0]),
        h = max(1f, bounds[3] - bounds[1]),
        style = style,
        points = pts,
        closed = closed,
      )
    }
  }

  private fun buildStyledObject(
    name: String,
    type: ObjectType,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    style: InheritedSvgStyle,
    points: List<PathPoint> = emptyList(),
    closed: Boolean = false,
    cornerRadius: Float = 0f,
  ): AnimationObject {
    val fillCol = style.fillColorArgb
    val strokeCol = style.strokeColorArgb
    return AnimationObject(
      objectId = IdGenerator.newId("svgobj"),
      name = name,
      objectType = type,
      x = x,
      y = y,
      width = w.coerceAtLeast(1f),
      height = h.coerceAtLeast(1f),
      opacity = style.opacity.coerceIn(0f, 1f),
      fillColorArgb = fillCol,
      strokeColorArgb = strokeCol,
      strokeWidth = if (strokeCol != null) style.strokeWidth.coerceAtLeast(0.5f) else 0f,
      points = points,
      isClosedPath = closed,
      cornerRadius = cornerRadius,
      fillStyle =
        if (fillCol == null) FillStyle(type = FillType.NONE)
        else FillStyle(type = FillType.SOLID, colorArgb = fillCol),
      strokeStyle =
        if (strokeCol == null) StrokeStyle(type = StrokeType.NONE, width = 0f)
        else StrokeStyle(type = StrokeType.SOLID, colorArgb = strokeCol, width = style.strokeWidth.coerceAtLeast(0.5f)),
    )
  }

  private fun parseSvgPathData(
    d: String,
    offsetX: Float,
    offsetY: Float,
  ): List<Pair<List<PathPoint>, Boolean>> {
    val tokens = tokenizePathData(d)
    val subpaths = mutableListOf<Pair<List<PathPoint>, Boolean>>()
    var currentPts = mutableListOf<PathPoint>()
    var closed = false

    var idx = 0
    var cmd = 'M'
    var curX = 0f
    var curY = 0f
    var startX = 0f
    var startY = 0f
    var lastControlX: Float? = null
    var lastControlY: Float? = null
    var lastCmd = ' '

    fun hasNum(): Boolean = idx < tokens.size && tokens[idx].toFloatOrNull() != null
    fun nextNum(): Float = tokens[idx++].toFloat()

    while (idx < tokens.size) {
      val tk = tokens[idx]
      if (tk.length == 1 && tk[0].isLetter()) {
        cmd = tk[0]
        idx++
        if (cmd == 'Z' || cmd == 'z') {
          closed = true
          curX = startX
          curY = startY
          lastControlX = null
          lastControlY = null
          if (currentPts.isNotEmpty()) {
            subpaths.add(currentPts to true)
            currentPts = mutableListOf()
            closed = false
          }
          lastCmd = cmd
          continue
        }
      }

      when (cmd) {
        'M', 'm' -> {
          if (!hasNum()) { idx++; continue }
          var first = true
          while (hasNum()) {
            val nx = nextNum()
            if (!hasNum()) break
            val ny = nextNum()
            val absX = if (cmd == 'm') curX + nx else nx
            val absY = if (cmd == 'm') curY + ny else ny
            if (first) {
              if (currentPts.isNotEmpty()) {
                subpaths.add(currentPts to closed)
                currentPts = mutableListOf()
              }
              closed = false
              startX = absX
              startY = absY
              first = false
            }
            curX = absX
            curY = absY
            currentPts.add(PathPoint(curX + offsetX, curY + offsetY))
            lastControlX = null
            lastControlY = null
            // Subsequent coordinate pairs after M/m are treated as L/l per SVG spec
            cmd = if (cmd == 'm') 'l' else 'L'
          }
        }
        'L', 'l' -> {
          while (hasNum()) {
            val nx = nextNum()
            if (!hasNum()) break
            val ny = nextNum()
            curX = if (cmd == 'l') curX + nx else nx
            curY = if (cmd == 'l') curY + ny else ny
            currentPts.add(PathPoint(curX + offsetX, curY + offsetY))
            lastControlX = null
            lastControlY = null
          }
        }
        'H', 'h' -> {
          while (hasNum()) {
            val nx = nextNum()
            curX = if (cmd == 'h') curX + nx else nx
            currentPts.add(PathPoint(curX + offsetX, curY + offsetY))
            lastControlX = null
            lastControlY = null
          }
        }
        'V', 'v' -> {
          while (hasNum()) {
            val ny = nextNum()
            curY = if (cmd == 'v') curY + ny else ny
            currentPts.add(PathPoint(curX + offsetX, curY + offsetY))
            lastControlX = null
            lastControlY = null
          }
        }
        'C', 'c' -> {
          while (hasNum()) {
            val c1x = nextNum().let { if (cmd == 'c') curX + it else it }
            if (!hasNum()) break
            val c1y = nextNum().let { if (cmd == 'c') curY + it else it }
            if (!hasNum()) break
            val c2x = nextNum().let { if (cmd == 'c') curX + it else it }
            if (!hasNum()) break
            val c2y = nextNum().let { if (cmd == 'c') curY + it else it }
            if (!hasNum()) break
            val x = nextNum().let { if (cmd == 'c') curX + it else it }
            if (!hasNum()) break
            val y = nextNum().let { if (cmd == 'c') curY + it else it }

            if (currentPts.isNotEmpty()) {
              val prev = currentPts.last()
              currentPts[currentPts.lastIndex] =
                prev.copy(controlOutX = c1x + offsetX, controlOutY = c1y + offsetY)
            }
            currentPts.add(
              PathPoint(
                x = x + offsetX,
                y = y + offsetY,
                controlInX = c2x + offsetX,
                controlInY = c2y + offsetY,
              ),
            )
            curX = x
            curY = y
            lastControlX = c2x
            lastControlY = c2y
          }
        }
        'S', 's' -> {
          while (hasNum()) {
            val c1x =
              if (lastCmd in listOf('C', 'c', 'S', 's') && lastControlX != null) 2f * curX - lastControlX else curX
            val c1y =
              if (lastCmd in listOf('C', 'c', 'S', 's') && lastControlY != null) 2f * curY - lastControlY else curY
            val c2x = nextNum().let { if (cmd == 's') curX + it else it }
            if (!hasNum()) break
            val c2y = nextNum().let { if (cmd == 's') curY + it else it }
            if (!hasNum()) break
            val x = nextNum().let { if (cmd == 's') curX + it else it }
            if (!hasNum()) break
            val y = nextNum().let { if (cmd == 's') curY + it else it }
            if (currentPts.isNotEmpty()) {
              val prev = currentPts.last()
              currentPts[currentPts.lastIndex] =
                prev.copy(controlOutX = c1x + offsetX, controlOutY = c1y + offsetY)
            }
            currentPts.add(
              PathPoint(
                x = x + offsetX,
                y = y + offsetY,
                controlInX = c2x + offsetX,
                controlInY = c2y + offsetY,
              ),
            )
            curX = x
            curY = y
            lastControlX = c2x
            lastControlY = c2y
            lastCmd = cmd
          }
        }
        'Q', 'q' -> {
          while (hasNum()) {
            val cx = nextNum().let { if (cmd == 'q') curX + it else it }
            if (!hasNum()) break
            val cy = nextNum().let { if (cmd == 'q') curY + it else it }
            if (!hasNum()) break
            val x = nextNum().let { if (cmd == 'q') curX + it else it }
            if (!hasNum()) break
            val y = nextNum().let { if (cmd == 'q') curY + it else it }
            if (currentPts.isNotEmpty()) {
              val prev = currentPts.last()
              currentPts[currentPts.lastIndex] =
                prev.copy(controlOutX = cx + offsetX, controlOutY = cy + offsetY)
            }
            currentPts.add(PathPoint(x = x + offsetX, y = y + offsetY))
            curX = x
            curY = y
            lastControlX = cx
            lastControlY = cy
          }
        }
        'T', 't' -> {
          while (hasNum()) {
            val cx =
              if (lastCmd in listOf('Q', 'q', 'T', 't') && lastControlX != null) 2f * curX - lastControlX else curX
            val cy =
              if (lastCmd in listOf('Q', 'q', 'T', 't') && lastControlY != null) 2f * curY - lastControlY else curY
            val x = nextNum().let { if (cmd == 't') curX + it else it }
            if (!hasNum()) break
            val y = nextNum().let { if (cmd == 't') curY + it else it }
            if (currentPts.isNotEmpty()) {
              val prev = currentPts.last()
              currentPts[currentPts.lastIndex] =
                prev.copy(controlOutX = cx + offsetX, controlOutY = cy + offsetY)
            }
            currentPts.add(PathPoint(x = x + offsetX, y = y + offsetY))
            curX = x
            curY = y
            lastControlX = cx
            lastControlY = cy
            lastCmd = cmd
          }
        }
        else -> {
          // Skip unsupported command arguments (e.g. 'A'/'a' arc numbers) gracefully
          if (hasNum()) nextNum() else idx++
        }
      }
      lastCmd = cmd
    }
    if (currentPts.isNotEmpty()) {
      subpaths.add(currentPts to closed)
    }
    return subpaths
  }

  private fun tokenizePathData(d: String): List<String> {
    val tokens = mutableListOf<String>()
    var i = 0
    while (i < d.length) {
      val c = d[i]
      when {
        c.isWhitespace() || c == ',' -> i++
        c.isLetter() -> {
          tokens.add(c.toString())
          i++
        }
        c == '-' || c == '+' || c == '.' || c.isDigit() -> {
          val start = i
          var hasDot = c == '.'
          i++
          while (i < d.length) {
            val ch = d[i]
            if (ch.isDigit()) {
              i++
            } else if (ch == '.' && !hasDot) {
              hasDot = true
              i++
            } else if ((ch == 'e' || ch == 'E') && i + 1 < d.length) {
              i++
              if (i < d.length && (d[i] == '-' || d[i] == '+')) i++
            } else {
              break
            }
          }
          tokens.add(d.substring(start, i))
        }
        else -> i++
      }
    }
    return tokens
  }

  private fun mergeStyle(el: Element, parent: InheritedSvgStyle): InheritedSvgStyle {
    var fill = parent.fillColorArgb
    var hasExplicitFill = parent.hasExplicitFill
    var stroke = parent.strokeColorArgb
    var strokeWidth = parent.strokeWidth
    var opacity = parent.opacity

    val styleMap = parseInlineStyle(el.getAttribute("style"))

    val fillAttr = styleMap["fill"] ?: el.getAttribute("fill")
    if (fillAttr.isNotBlank()) {
      hasExplicitFill = true
      fill = parseSvgColor(fillAttr)
    }
    val strokeAttr = styleMap["stroke"] ?: el.getAttribute("stroke")
    if (strokeAttr.isNotBlank()) {
      stroke = parseSvgColor(strokeAttr)
    }
    val swAttr = styleMap["stroke-width"] ?: el.getAttribute("stroke-width")
    if (swAttr.isNotBlank()) {
      parseDimension(swAttr)?.let { strokeWidth = it.coerceAtLeast(0.5f) }
    }
    val opAttr = styleMap["opacity"] ?: el.getAttribute("opacity")
    if (opAttr.isNotBlank()) {
      opAttr.trim().toFloatOrNull()?.let { opacity = (opacity * it).coerceIn(0f, 1f) }
    }
    return InheritedSvgStyle(fill, hasExplicitFill, stroke, strokeWidth, opacity)
  }

  private fun parseInlineStyle(style: String): Map<String, String> {
    if (style.isBlank()) return emptyMap()
    val map = mutableMapOf<String, String>()
    style.split(';').forEach { entry ->
      val idx = entry.indexOf(':')
      if (idx > 0) {
        val k = entry.substring(0, idx).trim().lowercase()
        val v = entry.substring(idx + 1).trim()
        if (k.isNotEmpty() && v.isNotEmpty()) map[k] = v
      }
    }
    return map
  }

  private fun parseSvgColor(raw: String): Long? {
    val clean = raw.trim().lowercase()
    if (clean == "none" || clean == "transparent") return null
    if (clean.startsWith("#")) {
      val hex = clean.removePrefix("#")
      return when (hex.length) {
        3 -> {
          val r = hex[0].toString().repeat(2)
          val g = hex[1].toString().repeat(2)
          val b = hex[2].toString().repeat(2)
          "FF$r$g$b".toLongOrNull(16)
        }
        6 -> "FF$hex".toLongOrNull(16)
        8 -> hex.toLongOrNull(16)
        else -> null
      }
    }
    if (clean.startsWith("rgb(") && clean.endsWith(")")) {
      val parts = clean.removePrefix("rgb(").removeSuffix(")").split(',').mapNotNull { it.trim().toIntOrNull() }
      if (parts.size == 3) {
        val r = parts[0].coerceIn(0, 255)
        val g = parts[1].coerceIn(0, 255)
        val b = parts[2].coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
      }
    }
    return when (clean) {
      "black" -> 0xFF000000
      "white" -> 0xFFFFFFFF
      "red" -> 0xFFFF0000
      "green" -> 0xFF008000
      "lime" -> 0xFF00FF00
      "blue" -> 0xFF0000FF
      "yellow" -> 0xFFFFFF00
      "cyan", "aqua" -> 0xFF00FFFF
      "magenta", "fuchsia" -> 0xFFFF00FF
      "orange" -> 0xFFFFA500
      "purple" -> 0xFF800080
      "gray", "grey" -> 0xFF808080
      else -> 0xFF141821
    }
  }

  private fun parseDimension(raw: String): Float? {
    if (raw.isBlank()) return null
    val cleaned = raw.trim().lowercase().removeSuffix("px").removeSuffix("pt").removeSuffix("dp")
    return cleaned.toFloatOrNull()
  }

  private fun parseNumberList(raw: String): List<Float> {
    if (raw.isBlank()) return emptyList()
    return raw.trim().split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
  }

  private fun pointsBounds(pts: List<PathPoint>): FloatArray {
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (p in pts) {
      minX = min(minX, p.x)
      minY = min(minY, p.y)
      maxX = max(maxX, p.x)
      maxY = max(maxY, p.y)
    }
    return floatArrayOf(minX, minY, maxX, maxY)
  }

  private fun scaleObject(obj: AnimationObject, sx: Float, sy: Float): AnimationObject =
    obj.copy(
      x = obj.x * sx,
      y = obj.y * sy,
      width = (obj.width * sx).coerceAtLeast(1f),
      height = (obj.height * sy).coerceAtLeast(1f),
      points =
        obj.points.map { pt ->
          pt.copy(
            x = pt.x * sx,
            y = pt.y * sy,
            controlInX = pt.controlInX?.times(sx),
            controlInY = pt.controlInY?.times(sy),
            controlOutX = pt.controlOutX?.times(sx),
            controlOutY = pt.controlOutY?.times(sy),
          )
        },
    )
}
