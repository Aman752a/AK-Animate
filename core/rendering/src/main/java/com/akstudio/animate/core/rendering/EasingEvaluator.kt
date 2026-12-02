package com.akstudio.animate.core.rendering

import com.akstudio.animate.core.model.EasingType
import com.akstudio.animate.core.model.PathPoint
import com.akstudio.animate.core.model.TweenPropertyTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

object EasingEvaluator {

  fun evaluate(
    rawT: Float,
    easingType: EasingType,
    p1x: Float = 0.25f,
    p1y: Float = 0.1f,
    p2x: Float = 0.25f,
    p2y: Float = 1.0f,
    customCurvePoints: List<PathPoint> = emptyList(),
  ): Float {
    val t = rawT.coerceIn(0f, 1f)
    if (t <= 0f) return 0f
    if (t >= 1f) return 1f
    return when (easingType) {
      EasingType.LINEAR -> t
      EasingType.EASE_IN -> t * t
      EasingType.EASE_OUT -> 1f - (1f - t) * (1f - t)
      EasingType.EASE_IN_OUT ->
        if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).pow(2) / 2f
      EasingType.BOUNCE -> easeOutBounce(t)
      EasingType.ELASTIC -> easeOutElastic(t)
      EasingType.BACK -> easeOutBack(t)
      EasingType.CUBIC_BEZIER -> {
        val (ax1, ay1, ax2, ay2) = resolveBezierControlPoints(p1x, p1y, p2x, p2y, customCurvePoints)
        evaluateCubicBezier(t, ax1, ay1, ax2, ay2)
      }
    }
  }

  fun evaluateTrackProgress(
    rawT: Float,
    track: TweenPropertyTrack?,
    fallbackEasing: EasingType,
    fallbackP1X: Float,
    fallbackP1Y: Float,
    fallbackP2X: Float,
    fallbackP2Y: Float,
    fallbackCurvePoints: List<PathPoint> = emptyList(),
  ): Float {
    val clampedRaw = rawT.coerceIn(0f, 1f)
    if (track == null) {
      return evaluate(clampedRaw, fallbackEasing, fallbackP1X, fallbackP1Y, fallbackP2X, fallbackP2Y, fallbackCurvePoints)
    }
    val startN = track.startNormalizedTime.coerceIn(0f, 0.98f)
    val endN = track.endNormalizedTime.coerceIn(startN + 0.01f, 1f)
    val localT = ((clampedRaw - startN) / (endN - startN)).coerceIn(0f, 1f)
    val easing = track.easingType ?: fallbackEasing
    val p1x = if (track.easingType == EasingType.CUBIC_BEZIER) track.customBezierP1X else fallbackP1X
    val p1y = if (track.easingType == EasingType.CUBIC_BEZIER) track.customBezierP1Y else fallbackP1Y
    val p2x = if (track.easingType == EasingType.CUBIC_BEZIER) track.customBezierP2X else fallbackP2X
    val p2y = if (track.easingType == EasingType.CUBIC_BEZIER) track.customBezierP2Y else fallbackP2Y
    val eased = evaluate(localT, easing, p1x, p1y, p2x, p2y, fallbackCurvePoints)

    val kfs = track.keyframes
    if (kfs.isEmpty()) return eased
    val sorted =
      if (isSortedKeyframes(kfs)) kfs else kfs.sortedBy { it.normalizedTime }
    // Anchor 0 -> 0f and 1 -> 1f around any user-inserted normalized keyframes
    var prevT = 0f
    var prevV = 0f
    for (kf in sorted) {
      val kt = kf.normalizedTime.coerceIn(0f, 1f)
      if (eased <= kt) {
        val seg = ((eased - prevT) / (kt - prevT).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
        return prevV + (kf.value - prevV) * seg
      }
      prevT = kt
      prevV = kf.value
    }
    val tailSeg = ((eased - prevT) / (1f - prevT).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
    return prevV + (1f - prevV) * tailSeg
  }

  private fun isSortedKeyframes(list: List<com.akstudio.animate.core.model.TweenPropertyKeyframe>): Boolean {
    for (i in 1 until list.size) {
      if (list[i].normalizedTime < list[i - 1].normalizedTime) return false
    }
    return true
  }

  private fun resolveBezierControlPoints(
    p1x: Float,
    p1y: Float,
    p2x: Float,
    p2y: Float,
    customCurvePoints: List<PathPoint>,
  ): FloatArray {
    if (customCurvePoints.size >= 2) {
      return floatArrayOf(
        customCurvePoints[0].x.coerceIn(0f, 1f),
        customCurvePoints[0].y.coerceIn(-0.5f, 1.5f),
        customCurvePoints[1].x.coerceIn(0f, 1f),
        customCurvePoints[1].y.coerceIn(-0.5f, 1.5f),
      )
    }
    return floatArrayOf(
      p1x.coerceIn(0f, 1f),
      p1y.coerceIn(-0.5f, 1.5f),
      p2x.coerceIn(0f, 1f),
      p2y.coerceIn(-0.5f, 1.5f),
    )
  }

  fun evaluateCubicBezier(xTarget: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val cx1 = x1.coerceIn(0f, 1f)
    val cx2 = x2.coerceIn(0f, 1f)
    // Solve X(s) = xTarget for s in [0, 1] using Newton-Raphson + bisection fallback
    var lo = 0f
    var hi = 1f
    var s = xTarget.coerceIn(0f, 1f)
    for (iter in 0 until 8) {
      val xVal = cubicComponent(s, cx1, cx2) - xTarget
      if (abs(xVal) < 1e-4f) break
      val dx = cubicDerivative(s, cx1, cx2)
      if (abs(dx) > 1e-5f) {
        val next = s - xVal / dx
        if (next in lo..hi) {
          s = next
          continue
        }
      }
      if (xVal < 0f) lo = s else hi = s
      s = (lo + hi) * 0.5f
    }
    // Refine once with bisection if Newton stepped close
    if (abs(cubicComponent(s, cx1, cx2) - xTarget) > 5e-4f) {
      lo = 0f
      hi = 1f
      for (iter in 0 until 12) {
        s = (lo + hi) * 0.5f
        val xVal = cubicComponent(s, cx1, cx2)
        if (abs(xVal - xTarget) < 1e-4f) break
        if (xVal < xTarget) lo = s else hi = s
      }
    }
    return cubicComponent(s, y1, y2)
  }

  private fun cubicComponent(s: Float, p1: Float, p2: Float): Float {
    val u = 1f - s
    return 3f * u * u * s * p1 + 3f * u * s * s * p2 + s * s * s
  }

  private fun cubicDerivative(s: Float, p1: Float, p2: Float): Float {
    val u = 1f - s
    return 3f * u * u * p1 + 6f * u * s * (p2 - p1) + 3f * s * s * (1f - p2)
  }

  private fun easeOutBounce(x: Float): Float {
    val n1 = 7.5625f
    val d1 = 2.75f
    return when {
      x < 1f / d1 -> n1 * x * x
      x < 2f / d1 -> {
        val t = x - 1.5f / d1
        n1 * t * t + 0.75f
      }
      x < 2.5f / d1 -> {
        val t = x - 2.25f / d1
        n1 * t * t + 0.9375f
      }
      else -> {
        val t = x - 2.625f / d1
        n1 * t * t + 0.984375f
      }
    }
  }

  private fun easeOutElastic(x: Float): Float {
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    val c4 = (2.0 * PI) / 3.0
    return (2.0.pow((-10.0 * x)) * sin((x * 10.0 - 0.75) * c4) + 1.0).toFloat()
  }

  private fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val u = x - 1f
    return 1f + c3 * u * u * u + c1 * u * u
  }
}
