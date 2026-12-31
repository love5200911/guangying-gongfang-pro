package com.guangying.studio

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.floor
import kotlin.math.roundToInt

/** Standard .cube 3D LUT. Blue is the fastest-changing index in file data. */
class CubeLut private constructor(
    val size: Int,
    private val values: IntArray,
    val title: String,
    private val domainMin: FloatArray,
    private val domainMax: FloatArray
) {
    fun toMedia3Cube(): Array<Array<IntArray>> =
        Array(size) { r -> Array(size) { g -> IntArray(size) { b -> values[(r * size + g) * size + b] } } }

    fun applyToRgb(red: Int, green: Int, blue: Int): Int {
        val x = coord(red / 255f, 0)
        val y = coord(green / 255f, 1)
        val z = coord(blue / 255f, 2)
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val z0 = floor(z).toInt()
        val x1 = (x0 + 1).coerceAtMost(size - 1)
        val y1 = (y0 + 1).coerceAtMost(size - 1)
        val z1 = (z0 + 1).coerceAtMost(size - 1)
        val tx = x - x0
        val ty = y - y0
        val tz = z - z0

        fun interp(channel: (Int) -> Int): Int {
            fun v(r: Int, g: Int, b: Int) = channel(values[(r * size + g) * size + b]).toFloat()
            val c00 = v(x0, y0, z0) + (v(x0, y0, z1) - v(x0, y0, z0)) * tz
            val c01 = v(x0, y1, z0) + (v(x0, y1, z1) - v(x0, y1, z0)) * tz
            val c10 = v(x1, y0, z0) + (v(x1, y0, z1) - v(x1, y0, z0)) * tz
            val c11 = v(x1, y1, z0) + (v(x1, y1, z1) - v(x1, y1, z0)) * tz
            val c0 = c00 + (c01 - c00) * ty
            val c1 = c10 + (c11 - c10) * ty
            return (c0 + (c1 - c0) * tx).roundToInt().coerceIn(0, 255)
        }
        return Color.rgb(interp { Color.red(it) }, interp { Color.green(it) }, interp { Color.blue(it) })
    }

    private fun coord(value: Float, channel: Int): Float {
        val range = (domainMax[channel] - domainMin[channel]).coerceAtLeast(0.000001f)
        return (((value - domainMin[channel]) / range) * (size - 1)).coerceIn(0f, (size - 1).toFloat())
    }

    companion object {
        fun parse(text: String): CubeLut {
            var size = 0
            var oneDSize = 0
            var title = "自定义 LUT"
            val domainMin = floatArrayOf(0f, 0f, 0f)
            val domainMax = floatArrayOf(1f, 1f, 1f)
            val rows = ArrayList<FloatArray>()
            text.lineSequence().forEach { raw ->
                val line = raw.substringBefore("#").trim()
                if (line.isEmpty()) return@forEach
                val parts = line.split(Regex("\\s+"))
                when (parts[0].uppercase()) {
                    "TITLE" -> title = line.substringAfter("TITLE").trim().trim('"').ifBlank { title }
                    "LUT_3D_SIZE" -> size = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    "LUT_1D_SIZE" -> oneDSize = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    "DOMAIN_MIN" -> if (parts.size >= 4) for (i in 0..2) domainMin[i] = parts[i + 1].toFloatOrNull() ?: domainMin[i]
                    "DOMAIN_MAX" -> if (parts.size >= 4) for (i in 0..2) domainMax[i] = parts[i + 1].toFloatOrNull() ?: domainMax[i]
                    "LUT_1D_INPUT_RANGE", "LUT_3D_INPUT_RANGE" -> Unit
                    else -> if (parts.size >= 3) {
                        val triple = FloatArray(3)
                        var valid = true
                        for (i in 0..2) {
                            val n = parts[i].toFloatOrNull()
                            if (n == null || !n.isFinite()) valid = false else triple[i] = n
                        }
                        if (valid) rows.add(triple)
                    }
                }
            }
            require(size in 2..64) { "不支持的 LUT 尺寸：$size（需要 2 到 64）" }
            require(oneDSize >= 0) { "LUT_1D_SIZE 无效" }
            for (i in 0..2) require(domainMax[i] > domainMin[i]) { "DOMAIN_MAX 必须大于 DOMAIN_MIN" }
            val count = size * size * size
            require(rows.size >= oneDSize + count) { "LUT 数据不完整：需要 $count 个 3D 数据点" }
            val result = IntArray(count)
            var rowIndex = oneDSize
            for (r in 0 until size) for (g in 0 until size) for (b in 0 until size) {
                val row = rows[rowIndex++]
                result[(r * size + g) * size + b] = Color.rgb(
                    (row[0].coerceIn(0f, 1f) * 255f).roundToInt(),
                    (row[1].coerceIn(0f, 1f) * 255f).roundToInt(),
                    (row[2].coerceIn(0f, 1f) * 255f).roundToInt()
                )
            }
            return CubeLut(size, result, title, domainMin, domainMax)
        }
    }
}

fun applyColorAdjustments(
    bitmap: Bitmap,
    exposure: Float,
    contrast: Float,
    saturation: Float,
    temperature: Float,
    lut: CubeLut?
) {
    val width = bitmap.width
    val row = IntArray(width)
    val exposureScale = Math.pow(2.0, exposure.toDouble()).toFloat()
    val contrastScale = 1f + contrast
    val saturationScale = 1f + saturation
    val warm = temperature * 30f
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, width, 0, y, width, 1)
        for (x in row.indices) {
            val p = row[x]
            var r = Color.red(p) * exposureScale
            var g = Color.green(p) * exposureScale
            var b = Color.blue(p) * exposureScale
            r = (r - 128f) * contrastScale + 128f + warm
            g = (g - 128f) * contrastScale + 128f
            b = (b - 128f) * contrastScale + 128f - warm
            val luma = r * 0.299f + g * 0.587f + b * 0.114f
            r = luma + (r - luma) * saturationScale
            g = luma + (g - luma) * saturationScale
            b = luma + (b - luma) * saturationScale
            val ri = r.roundToInt().coerceIn(0, 255)
            val gi = g.roundToInt().coerceIn(0, 255)
            val bi = b.roundToInt().coerceIn(0, 255)
            row[x] = lut?.applyToRgb(ri, gi, bi) ?: Color.rgb(ri, gi, bi)
        }
        bitmap.setPixels(row, 0, width, 0, y, width, 1)
    }
}
