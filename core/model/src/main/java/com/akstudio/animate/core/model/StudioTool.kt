package com.akstudio.animate.core.model

enum class ToolGroup {
  TRANSFORM,
  DRAW,
  SHAPE,
  COLOR,
  NAV_TEXT,
}

enum class StudioTool(
  val id: String,
  val label: String,
  val shortcut: String,
  val group: ToolGroup,
) {
  SELECTION("selection", "Selection", "V", ToolGroup.TRANSFORM),
  SUBSELECTION("subselection", "Subselection", "A", ToolGroup.TRANSFORM),
  FREE_TRANSFORM("free_transform", "Free Transform", "Q", ToolGroup.TRANSFORM),
  LASSO("lasso", "Lasso", "L", ToolGroup.TRANSFORM),
  PEN("pen", "Pen", "P", ToolGroup.DRAW),
  PENCIL("pencil", "Pencil", "Y", ToolGroup.DRAW),
  BRUSH("brush", "Brush", "B", ToolGroup.DRAW),
  ERASER("eraser", "Eraser", "E", ToolGroup.DRAW),
  LINE("line", "Line", "N", ToolGroup.SHAPE),
  RECTANGLE("rectangle", "Rectangle", "R", ToolGroup.SHAPE),
  OVAL("oval", "Oval", "O", ToolGroup.SHAPE),
  POLYGON("polygon", "Polygon", "G", ToolGroup.SHAPE),
  PAINT_BUCKET("paint_bucket", "Paint Bucket", "K", ToolGroup.COLOR),
  INK_BOTTLE("ink_bottle", "Ink Bottle", "S", ToolGroup.COLOR),
  EYEDROPPER("eyedropper", "Eyedropper", "I", ToolGroup.COLOR),
  HAND("hand", "Hand", "H", ToolGroup.NAV_TEXT),
  ZOOM("zoom", "Zoom", "Z", ToolGroup.NAV_TEXT),
  TEXT("text", "Text", "T", ToolGroup.NAV_TEXT),
}

enum class WorkspacePanel(val title: String) {
  TOOLS("Tools"),
  TIMELINE("Timeline"),
  PROPERTIES("Properties"),
  LIBRARY("Library"),
  LAYERS("Layers"),
  COLOR_SWATCHES("Color & Swatches"),
  HISTORY("History"),
  MOTION("Motion Editor"),
  SCENES("Scene Manager"),
  AUDIO("Audio"),
  RIGGING("Rigging"),
  EXPORT("Export"),
  SETTINGS("Preferences"),
}

enum class CanvasPreset(
  val label: String,
  val width: Int,
  val height: Int,
) {
  FHD_1080P("Full HD 1080p (16:9)", 1920, 1080),
  HD_720P("HD 720p (16:9)", 1280, 720),
  UHD_4K("4K UHD (16:9)", 3840, 2160),
  SQUARE_1080("Square (1:1)", 1080, 1080),
  VERTICAL_REEL("Vertical 1080x1920 (9:16)", 1080, 1920),
}
