package person.lancelotgaronne.gstickers.data

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * 轻量 GIF89a 编码器。
 *
 * 用途：
 * - 把静态 PNG/JPG/WebP 转成单帧 GIF（微信/QQ 表情只识别 GIF）；
 * - 生成低质量动画缓存。
 *
 * 特性：中位切分调色板（最多 255 色 + 1 个透明索引）、LZW 压缩、循环播放、
 * 帧处置方式 2（还原为背景），GIF 的透明为 1-bit（alpha < 128 视为透明）。
 */
object Gif89aEncoder {

    private const val MAX_COLORS = 255
    private const val MAX_CODE_BEFORE_CLEAR = 500
    private const val TRANSPARENT_ALPHA_THRESHOLD = 128

    fun encode(
        frames: List<Bitmap>,
        delaysCs: List<Int>,
        loop: Boolean = true,
    ): ByteArray {
        require(frames.isNotEmpty()) { "frames 不能为空" }
        val width = frames.first().width
        val height = frames.first().height
        require(width > 0 && height > 0) { "帧尺寸无效" }
        require(frames.all { it.width == width && it.height == height }) { "所有帧尺寸必须一致" }

        val pixelFrames = frames.map { frame ->
            IntArray(width * height).also { pixels ->
                frame.getPixels(pixels, 0, width, 0, 0, width, height)
            }
        }

        val palette = buildPalette(pixelFrames)
        val transparentIndex = palette.size
        // 固定 256 色表：避免 LZW 码宽增长与系统解码器的边界差异，
        // 同时在码表接近 512 项前主动输出 clear 重置。
        val lzwMinCodeSize = 8

        val output = ByteArrayOutputStream()
        output.write("GIF89a".toByteArray(Charsets.US_ASCII))

        // Logical Screen Descriptor
        writeShort(output, width)
        writeShort(output, height)
        output.write(0x80 or 0x70 or 0x07) // 全局 256 色表 + 8 位色深
        output.write(0) // 背景色索引
        output.write(0) // 像素宽高比

        palette.forEach { rgb ->
            output.write((rgb shr 16) and 0xFF)
            output.write((rgb shr 8) and 0xFF)
            output.write(rgb and 0xFF)
        }
        repeat(256 - palette.size) {
            output.write(0)
            output.write(0)
            output.write(0)
        }

        if (loop) {
            // NETSCAPE2.0 循环扩展
            output.write(0x21)
            output.write(0xFF)
            output.write(0x0B)
            output.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            output.write(0x03)
            output.write(0x01)
            writeShort(output, 0)
            output.write(0)
        }

        val mapper = PaletteMapper(palette)
        pixelFrames.forEachIndexed { index, pixels ->
            val indices = mapper.map(pixels, transparentIndex)

            // Graphic Control Extension：处置方式 2 + 透明色
            output.write(0x21)
            output.write(0xF9)
            output.write(0x04)
            output.write(0x08 or 0x01)
            writeShort(output, delaysCs.getOrElse(index) { 0 }.coerceIn(0, 0xFFFF))
            output.write(transparentIndex)
            output.write(0)

            // Image Descriptor（整帧、无局部色表、非交错）
            output.write(0x2C)
            writeShort(output, 0)
            writeShort(output, 0)
            writeShort(output, width)
            writeShort(output, height)
            output.write(0)

            writeLzw(output, indices, lzwMinCodeSize)
        }

        output.write(0x3B)
        return output.toByteArray()
    }

    fun encodeSingleFrame(bitmap: Bitmap): ByteArray = encode(
        frames = listOf(bitmap),
        delaysCs = listOf(0),
        loop = false,
    )

    // ---- 调色板 ----

    private fun buildPalette(frames: List<IntArray>): IntArray {
        val histogram = IntArray(32768)
        var sampled = 0L
        val total = frames.sumOf { it.size }.toLong()
        val step = (total / 200_000L).coerceAtLeast(1L).toInt()

        frames.forEach { pixels ->
            var i = 0
            while (i < pixels.size) {
                val color = pixels[i]
                if (Color.alpha(color) >= TRANSPARENT_ALPHA_THRESHOLD) {
                    val r = (Color.red(color) shr 3)
                    val g = (Color.green(color) shr 3)
                    val b = (Color.blue(color) shr 3)
                    histogram[(r shl 10) or (g shl 5) or b]++
                    sampled++
                }
                i += step
            }
        }
        if (sampled == 0L) return intArrayOf(0x000000)

        val entries = ArrayList<ColorEntry>()
        for (key in histogram.indices) {
            val count = histogram[key]
            if (count > 0) {
                entries += ColorEntry(
                    r = (key shr 10) and 0x1F,
                    g = (key shr 5) and 0x1F,
                    b = key and 0x1F,
                    count = count,
                )
            }
        }

        val boxes = ArrayList<ColorBox>()
        boxes += ColorBox(0, entries.size - 1)
        while (boxes.size < MAX_COLORS) {
            val box = boxes.filter { it.canSplit(entries) }
                .maxByOrNull { it.longestRange(entries) * it.weight(entries) }
                ?: break
            val split = box.split(entries) ?: break
            boxes.remove(box)
            boxes += split.first
            boxes += split.second
        }

        val palette = IntArray(boxes.size)
        boxes.forEachIndexed { index, box ->
            palette[index] = box.average(entries)
        }
        return palette
    }

    private data class ColorEntry(val r: Int, val g: Int, val b: Int, val count: Int)

    private data class ColorBox(val start: Int, val end: Int) {
        fun weight(entries: List<ColorEntry>): Long =
            (start..end).sumOf { entries[it].count.toLong() }

        fun channelRange(entries: List<ColorEntry>, channel: Int): Int {
            var min = 31
            var max = 0
            for (i in start..end) {
                val value = when (channel) {
                    0 -> entries[i].r
                    1 -> entries[i].g
                    else -> entries[i].b
                }
                if (value < min) min = value
                if (value > max) max = value
            }
            return max - min
        }

        fun longestRange(entries: List<ColorEntry>): Int =
            maxOf(channelRange(entries, 0), channelRange(entries, 1), channelRange(entries, 2))

        fun canSplit(entries: List<ColorEntry>): Boolean = end > start

        fun split(entries: MutableList<ColorEntry>): Pair<ColorBox, ColorBox>? {
            if (end <= start) return null
            val channel = listOf(0, 1, 2).maxBy { channelRange(entries, it) }
            if (channelRange(entries, channel) == 0) return null

            val slice = entries.subList(start, end + 1)
            val sorted = slice.sortedWith(
                compareBy(
                    { entry -> when (channel) { 0 -> entry.r; 1 -> entry.g; else -> entry.b } },
                    { it.count },
                ),
            )
            for (i in slice.indices) {
                entries[start + i] = sorted[i]
            }

            val total = (start..end).sumOf { entries[it].count.toLong() }
            var accumulated = 0L
            var splitAt = start
            for (i in start..end) {
                accumulated += entries[i].count
                if (accumulated * 2 >= total) {
                    splitAt = i
                    break
                }
            }
            if (splitAt == start || splitAt >= end) return null
            return ColorBox(start, splitAt) to ColorBox(splitAt + 1, end)
        }

        fun average(entries: List<ColorEntry>): Int {
            var r = 0L
            var g = 0L
            var b = 0L
            var count = 0L
            for (i in start..end) {
                val entry = entries[i]
                r += entry.r.toLong() * entry.count
                g += entry.g.toLong() * entry.count
                b += entry.b.toLong() * entry.count
                count += entry.count
            }
            if (count == 0L) return 0
            val r8 = ((r / count).toInt() shl 3) or ((r / count).toInt() shr 2)
            val g8 = ((g / count).toInt() shl 3) or ((g / count).toInt() shr 2)
            val b8 = ((b / count).toInt() shl 3) or ((b / count).toInt() shr 2)
            return (r8 shl 16) or (g8 shl 8) or b8
        }
    }

    private class PaletteMapper(private val palette: IntArray) {
        private val cache = IntArray(32768) { -1 }

        fun map(pixels: IntArray, transparentIndex: Int): IntArray {
            val result = IntArray(pixels.size)
            for (i in pixels.indices) {
                val color = pixels[i]
                if (Color.alpha(color) < TRANSPARENT_ALPHA_THRESHOLD) {
                    result[i] = transparentIndex
                    continue
                }
                val key = ((Color.red(color) shr 3) shl 10) or
                    ((Color.green(color) shr 3) shl 5) or
                    (Color.blue(color) shr 3)
                var index = cache[key]
                if (index < 0) {
                    index = nearest(Color.red(color), Color.green(color), Color.blue(color))
                    cache[key] = index
                }
                result[i] = index
            }
            return result
        }

        private fun nearest(r: Int, g: Int, b: Int): Int {
            var best = 0
            var bestDistance = Int.MAX_VALUE
            palette.forEachIndexed { index, rgb ->
                val dr = r - ((rgb shr 16) and 0xFF)
                val dg = g - ((rgb shr 8) and 0xFF)
                val db = b - (rgb and 0xFF)
                val distance = dr * dr + dg * dg + db * db
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = index
                    if (distance == 0) return@forEachIndexed
                }
            }
            return best
        }
    }

    // ---- LZW ----

    private fun writeLzw(output: OutputStream, indices: IntArray, minCodeSize: Int) {
        output.write(minCodeSize)
        val clearCode = 1 shl minCodeSize
        val endCode = clearCode + 1
        var nextCode = endCode + 1
        val codeSize = minCodeSize + 1
        val dictionary = HashMap<Int, Int>(512)
        val writer = BitWriter(output)

        writer.write(clearCode, codeSize)
        var current = indices[0]
        for (i in 1 until indices.size) {
            val next = indices[i]
            val key = (current shl 8) or next
            val known = dictionary[key]
            if (known != null) {
                current = known
            } else {
                writer.write(current, codeSize)
                if (nextCode < MAX_CODE_BEFORE_CLEAR) {
                    dictionary[key] = nextCode++
                } else {
                    // 保持 9 位码宽；在解码器码表增长前主动重置。
                    writer.write(clearCode, codeSize)
                    dictionary.clear()
                    nextCode = endCode + 1
                }
                current = next
            }
        }
        writer.write(current, codeSize)
        writer.write(endCode, codeSize)
        writer.flush()
        output.write(0)
    }

    private class BitWriter(private val output: OutputStream) {
        private val block = ByteArray(255)
        private var blockSize = 0
        private var bitBuffer = 0
        private var bitCount = 0

        fun write(code: Int, length: Int) {
            bitBuffer = bitBuffer or (code shl bitCount)
            bitCount += length
            while (bitCount >= 8) {
                block[blockSize++] = (bitBuffer and 0xFF).toByte()
                bitBuffer = bitBuffer ushr 8
                bitCount -= 8
                if (blockSize == 255) flushBlock()
            }
        }

        fun flush() {
            if (bitCount > 0) {
                block[blockSize++] = (bitBuffer and 0xFF).toByte()
                bitBuffer = 0
                bitCount = 0
                if (blockSize == 255) flushBlock()
            }
            if (blockSize > 0) flushBlock()
        }

        private fun flushBlock() {
            output.write(blockSize)
            output.write(block, 0, blockSize)
            blockSize = 0
        }
    }

    private fun writeShort(output: OutputStream, value: Int) {
        output.write(value and 0xFF)
        output.write((value shr 8) and 0xFF)
    }
}
