package com.akstudio.animate.feature.export

import android.graphics.Bitmap
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.roundToInt

/**
 * Memory-efficient streaming GIF89a + LZW encoder.
 *
 * Uses a single 1-row pixel strip buffer (`width` ints) instead of allocating a full-frame pixel
 * array, avoiding OutOfMemoryError even for high-resolution animations.
 */
class AnimatedGifEncoder(
  private val width: Int,
  private val height: Int,
  private val fps: Int,
  private val loopForever: Boolean = true,
  private val transparentBackground: Boolean = false,
) {
  companion object {
    private const val TRANSPARENT_INDEX = 255
    private const val COLOR_DEPTH = 8
    private const val TABLE_SIZE = 256
    private const val LZW_MIN_CODE_SIZE = 8
    private const val CLEAR_CODE = 1 shl LZW_MIN_CODE_SIZE // 256
    private const val EOI_CODE = CLEAR_CODE + 1 // 257
    private const val MAX_LZW_TABLE = 4096

    // Fixed 6x6x6 RGB web-cube (216 colors) + 39 grayscale steps + 1 transparent slot = 256 colors.
    private val globalPaletteRgb: ByteArray by lazy { buildPaletteBytes() }
    private val rgb555ToPaletteLut: ByteArray by lazy { buildRgb555Lut(globalPaletteRgb) }

    private fun buildPaletteBytes(): ByteArray {
      val pal = ByteArray(TABLE_SIZE * 3)
      var idx = 0
      val levels = intArrayOf(0, 51, 102, 153, 204, 255)
      for (r in levels) {
        for (g in levels) {
          for (b in levels) {
            pal[idx++] = r.toByte()
            pal[idx++] = g.toByte()
            pal[idx++] = b.toByte()
          }
        }
      }
      // 39 grayscale entries (indices 216..254)
      for (i in 0 until 39) {
        val v = ((i * 255f) / 38f).roundToInt().coerceIn(0, 255)
        pal[idx++] = v.toByte()
        pal[idx++] = v.toByte()
        pal[idx++] = v.toByte()
      }
      // Index 255: white fallback / transparent key
      pal[idx++] = 255.toByte()
      pal[idx++] = 255.toByte()
      pal[idx] = 255.toByte()
      return pal
    }

    private fun buildRgb555Lut(pal: ByteArray): ByteArray {
      val lut = ByteArray(32768)
      for (r5 in 0..31) {
        val r = (r5 shl 3) or (r5 ushr 2)
        for (g5 in 0..31) {
          val g = (g5 shl 3) or (g5 ushr 2)
          for (b5 in 0..31) {
            val b = (b5 shl 3) or (b5 ushr 2)
            var bestIdx = 0
            var bestDist = Int.MAX_VALUE
            for (i in 0 until 255) {
              val pr = pal[i * 3].toInt() and 0xFF
              val pg = pal[i * 3 + 1].toInt() and 0xFF
              val pb = pal[i * 3 + 2].toInt() and 0xFF
              val dr = r - pr
              val dg = g - pg
              val db = b - pb
              val dist = dr * dr * 3 + dg * dg * 6 + db * db
              if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
              }
            }
            lut[(r5 shl 10) or (g5 shl 5) or b5] = bestIdx.toByte()
          }
        }
      }
      return lut
    }
  }

  private var stream: BufferedOutputStream? = null
  private var headerWritten = false
  private var finished = false
  private val rowPixels = IntArray(width.coerceAtLeast(1))
  private val delayCs = (100f / fps.coerceIn(1, 60)).roundToInt().coerceAtLeast(2)

  // Reusable LZW encoder tables (avoid per-frame allocations)
  private val hashKeys = IntArray(5003)
  private val hashCodes = IntArray(5003)
  private val subBlock = ByteArray(256)

  fun start(outputFile: File) {
    outputFile.parentFile?.mkdirs()
    start(FileOutputStream(outputFile))
  }

  fun start(rawOut: OutputStream) {
    stream = BufferedOutputStream(rawOut, 65536)
    writeHeader()
    headerWritten = true
  }

  fun addFrame(bitmap: Bitmap, customDelayCs: Int = delayCs) {
    val out = stream ?: error("AnimatedGifEncoder not started")
    check(headerWritten && !finished) { "AnimatedGifEncoder not active" }

    writeGraphicControlExt(out, customDelayCs.coerceAtLeast(2))
    writeImageDescriptor(out)
    writeLzwImageData(out, bitmap)
  }

  fun finish() {
    val out = stream ?: return
    if (!finished) {
      out.write(0x3B) // GIF Trailer
      out.flush()
      finished = true
    }
    runCatching { out.close() }
    stream = null
  }

  fun abort() {
    runCatching { stream?.close() }
    stream = null
    finished = true
  }

  private fun writeHeader() {
    val out = stream!!
    out.write("GIF89a".toByteArray(Charsets.US_ASCII))
    writeShortLe(out, width)
    writeShortLe(out, height)
    // Global Color Table Flag (1) | Color Resolution (7) | Sort (0) | GCT Size (7 => 256 entries)
    out.write(0x80 or ((COLOR_DEPTH - 1) shl 4) or 0x07)
    out.write(0) // Background color index
    out.write(0) // Pixel aspect ratio
    out.write(globalPaletteRgb)

    if (loopForever) {
      out.write(0x21)
      out.write(0xFF)
      out.write(11)
      out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
      out.write(3)
      out.write(1)
      writeShortLe(out, 0) // 0 = loop forever
      out.write(0)
    }
  }

  private fun writeGraphicControlExt(out: OutputStream, frameDelayCs: Int) {
    out.write(0x21)
    out.write(0xF9)
    out.write(4)
    val packed =
      if (transparentBackground) {
        (2 shl 2) or 0x01 // Restore to background + transparency flag
      } else {
        (1 shl 2) // Do not dispose
      }
    out.write(packed)
    writeShortLe(out, frameDelayCs)
    out.write(if (transparentBackground) TRANSPARENT_INDEX else 0)
    out.write(0)
  }

  private fun writeImageDescriptor(out: OutputStream) {
    out.write(0x2C)
    writeShortLe(out, 0)
    writeShortLe(out, 0)
    writeShortLe(out, width)
    writeShortLe(out, height)
    out.write(0) // Use Global Color Table, non-interlaced
  }

  private fun writeLzwImageData(out: OutputStream, bitmap: Bitmap) {
    out.write(LZW_MIN_CODE_SIZE)

    var codeBits = LZW_MIN_CODE_SIZE + 1
    var nextCode = EOI_CODE + 1
    var maxCodeForBits = 1 shl codeBits

    var bitAccum = 0
    var bitCount = 0
    var subLen = 0

    fun emitByte(b: Int) {
      subBlock[subLen++] = b.toByte()
      if (subLen == 255) {
        out.write(255)
        out.write(subBlock, 0, 255)
        subLen = 0
      }
    }

    fun emitCode(code: Int) {
      bitAccum = bitAccum or (code shl bitCount)
      bitCount += codeBits
      while (bitCount >= 8) {
        emitByte(bitAccum and 0xFF)
        bitAccum = bitAccum ushr 8
        bitCount -= 8
      }
    }

    fun resetTable() {
      hashKeys.fill(-1)
      codeBits = LZW_MIN_CODE_SIZE + 1
      nextCode = EOI_CODE + 1
      maxCodeForBits = 1 shl codeBits
    }

    resetTable()
    emitCode(CLEAR_CODE)

    val lut = rgb555ToPaletteLut
    val useAlpha = transparentBackground
    val srcW = bitmap.width
    val srcH = bitmap.height

    fun mapPixelToIndex(argb: Int): Int {
      val a = (argb ushr 24) and 0xFF
      if (useAlpha && a < 96) return TRANSPARENT_INDEX
      val r5 = (argb ushr 19) and 0x1F
      val g5 = (argb ushr 11) and 0x1F
      val b5 = (argb ushr 3) and 0x1F
      return lut[(r5 shl 10) or (g5 shl 5) or b5].toInt() and 0xFF
    }

    var prefix = -1
    val readW = minOf(width, srcW)

    for (y in 0 until height) {
      if (y < srcH) {
        bitmap.getPixels(rowPixels, 0, width, 0, y, readW, 1)
      } else {
        rowPixels.fill(0)
      }
      for (x in 0 until width) {
        val k = mapPixelToIndex(if (x < readW) rowPixels[x] else 0)
        if (prefix < 0) {
          prefix = k
          continue
        }
        val key = (k shl 12) or prefix
        var hIdx = ((k shl 4) xor prefix) % 5003
        if (hIdx < 0) hIdx += 5003

        var found = -1
        while (hashKeys[hIdx] != -1) {
          if (hashKeys[hIdx] == key) {
            found = hashCodes[hIdx]
            break
          }
          hIdx = (hIdx + 1) % 5003
        }

        if (found >= 0) {
          prefix = found
        } else {
          emitCode(prefix)
          if (nextCode < MAX_LZW_TABLE) {
            hashKeys[hIdx] = key
            hashCodes[hIdx] = nextCode
            if (nextCode >= maxCodeForBits && codeBits < 12) {
              codeBits++
              maxCodeForBits = 1 shl codeBits
            }
            nextCode++
          } else {
            emitCode(CLEAR_CODE)
            resetTable()
          }
          prefix = k
        }
      }
    }

    if (prefix >= 0) {
      emitCode(prefix)
    }
    emitCode(EOI_CODE)

    if (bitCount > 0) {
      emitByte(bitAccum and 0xFF)
    }
    if (subLen > 0) {
      out.write(subLen)
      out.write(subBlock, 0, subLen)
    }
    out.write(0) // Block terminator
  }

  private fun writeShortLe(out: OutputStream, value: Int) {
    out.write(value and 0xFF)
    out.write((value ushr 8) and 0xFF)
  }
}
