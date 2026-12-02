package uz.famillyapp.parent

import kotlin.math.abs

/**
 * A QR code made here, without a library: text in, a square of dark and light modules out.
 *
 * Byte mode, error correction M (the code still reads with 15% of it damaged), versions 1 to 6:
 * up to 106 bytes, which is more than the pairing link needs. There is no Android in this file,
 * so it is checked on any computer against codes made by an independent encoder (checks/QrTest.kt).
 */
object Qr {
    const val MAX_BYTES = 106

    // Per version 1..6 at level M: data codewords, error-correction codewords per block, blocks.
    // In these versions every block of a code has the same length.
    private val DATA = intArrayOf(16, 28, 44, 64, 86, 108)
    private val EC_PER_BLOCK = intArrayOf(10, 16, 26, 18, 24, 16)
    private val BLOCKS = intArrayOf(1, 1, 1, 2, 2, 4)

    /** [size] modules each way; [dark] says which are dark. A light border 4 modules wide is the drawer's job. */
    class Code(val size: Int, val mask: Int, private val modules: BooleanArray) {
        fun dark(row: Int, column: Int): Boolean = modules[row * size + column]
    }

    /** null when the text is longer than [MAX_BYTES] bytes. */
    fun encode(text: String): Code? {
        val bytes = text.toByteArray(Charsets.UTF_8)
        // Two codewords go to the mode, the length and the end mark.
        val version = (1..6).firstOrNull { bytes.size <= DATA[it - 1] - 2 } ?: return null
        val codewords = withErrorCorrection(dataCodewords(bytes, DATA[version - 1]), version)
        val size = 17 + 4 * version
        val grid = Grid(size)
        grid.drawFixed(version)
        grid.drawData(codewords)
        // The mask that leaves the calmest picture: the fewest long runs, blocks and finder look-alikes.
        var best = 0
        var bestPenalty = Int.MAX_VALUE
        for (mask in 0..7) {
            grid.applyMask(mask)
            grid.drawFormat(mask)
            val penalty = grid.penalty()
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                best = mask
            }
            grid.applyMask(mask) // the same mask again takes it off
        }
        grid.applyMask(best)
        grid.drawFormat(best)
        return Code(size, best, grid.dark)
    }

    /** Mode 0100 (bytes), the length in 8 bits, the bytes, 0000, then the filler the standard asks for. */
    private fun dataCodewords(bytes: ByteArray, capacity: Int): IntArray {
        val out = IntArray(capacity)
        val n = bytes.size
        out[0] = 0x40 or (n ushr 4)
        var carry = n and 0x0F
        for (i in 0 until n) {
            val b = bytes[i].toInt() and 0xFF
            out[i + 1] = (carry shl 4) or (b ushr 4)
            carry = b and 0x0F
        }
        out[n + 1] = carry shl 4
        var filler = 0xEC
        for (i in n + 2 until capacity) {
            out[i] = filler
            filler = if (filler == 0xEC) 0x11 else 0xEC
        }
        return out
    }

    /** Splits the data into blocks, adds Reed-Solomon codewords to each, and deals them out in turn. */
    private fun withErrorCorrection(data: IntArray, version: Int): IntArray {
        val blocks = BLOCKS[version - 1]
        val ecLength = EC_PER_BLOCK[version - 1]
        val blockLength = data.size / blocks
        val divisor = rsDivisor(ecLength)
        val dataBlocks = Array(blocks) { data.copyOfRange(it * blockLength, (it + 1) * blockLength) }
        val ecBlocks = Array(blocks) { rsRemainder(dataBlocks[it], divisor) }
        val out = IntArray(data.size + blocks * ecLength)
        var at = 0
        for (i in 0 until blockLength) for (block in dataBlocks) out[at++] = block[i]
        for (i in 0 until ecLength) for (block in ecBlocks) out[at++] = block[i]
        return out
    }

    // --- Reed-Solomon over GF(256), polynomial x^8 + x^4 + x^3 + x^2 + 1 ---

    private fun gfMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    /** The polynomial (x - 2^0)(x - 2^1)...(x - 2^(degree-1)), without its leading 1. */
    private fun rsDivisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        repeat(degree) {
            for (j in result.indices) {
                result[j] = gfMultiply(result[j], root)
                if (j + 1 < result.size) result[j] = result[j] xor result[j + 1]
            }
            root = gfMultiply(root, 0x02)
        }
        return result
    }

    private fun rsRemainder(data: IntArray, divisor: IntArray): IntArray {
        val result = IntArray(divisor.size)
        for (b in data) {
            val factor = b xor result[0]
            System.arraycopy(result, 1, result, 0, result.size - 1)
            result[result.size - 1] = 0
            for (i in result.indices) result[i] = result[i] xor gfMultiply(divisor[i], factor)
        }
        return result
    }

    /** The square while it is being drawn. x = column, y = row, both from the top left corner. */
    private class Grid(val size: Int) {
        val dark = BooleanArray(size * size)

        /** Finder, timing and alignment patterns and the format bits: data and masks keep off them. */
        private val fixed = BooleanArray(size * size)

        private fun get(x: Int, y: Int): Boolean = dark[y * size + x]

        private fun setFixed(x: Int, y: Int, isDark: Boolean) {
            dark[y * size + x] = isDark
            fixed[y * size + x] = true
        }

        fun drawFixed(version: Int) {
            for (i in 0 until size) {
                setFixed(6, i, i % 2 == 0)
                setFixed(i, 6, i % 2 == 0)
            }
            finder(3, 3)
            finder(size - 4, 3)
            finder(3, size - 4)
            if (version >= 2) {
                // Versions 2 to 6 have one alignment pattern, near the corner without a finder.
                val centre = size - 7
                for (dy in -2..2) for (dx in -2..2) setFixed(centre + dx, centre + dy, maxOf(abs(dx), abs(dy)) != 1)
            }
            drawFormat(0) // keeps the places of the format bits; the real bits come with the mask
        }

        /** The three big squares, each with its light border. */
        private fun finder(centreX: Int, centreY: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val x = centreX + dx
                    val y = centreY + dy
                    if (x !in 0 until size || y !in 0 until size) continue
                    val ring = maxOf(abs(dx), abs(dy))
                    setFixed(x, y, ring != 2 && ring != 4)
                }
            }
        }

        /** Level M and the mask, 15 bits with their own error correction, written twice. */
        fun drawFormat(mask: Int) {
            val data = mask // level M is 00 in the two bits above the mask
            var rest = data
            repeat(10) { rest = (rest shl 1) xor ((rest ushr 9) * 0x537) }
            val bits = ((data shl 10) or rest) xor 0x5412
            fun bit(i: Int) = ((bits ushr i) and 1) != 0
            for (i in 0..5) setFixed(8, i, bit(i))
            setFixed(8, 7, bit(6))
            setFixed(8, 8, bit(7))
            setFixed(7, 8, bit(8))
            for (i in 9..14) setFixed(14 - i, 8, bit(i))
            for (i in 0..7) setFixed(size - 1 - i, 8, bit(i))
            for (i in 8..14) setFixed(8, size - 15 + i, bit(i))
            setFixed(8, size - 8, true)
        }

        /** The codewords bit by bit, in the zigzag from the bottom right corner, two columns at a time. */
        fun drawData(codewords: IntArray) {
            var bit = 0
            val bits = codewords.size * 8
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5 // the timing column is skipped
                val upward = ((right + 1) and 2) == 0
                for (step in 0 until size) {
                    val y = if (upward) size - 1 - step else step
                    for (j in 0..1) {
                        val x = right - j
                        if (fixed[y * size + x] || bit >= bits) continue
                        dark[y * size + x] = ((codewords[bit ushr 3] ushr (7 - (bit and 7))) and 1) != 0
                        bit++
                    }
                }
                right -= 2
            }
        }

        fun applyMask(mask: Int) {
            for (y in 0 until size) {
                for (x in 0 until size) {
                    if (fixed[y * size + x]) continue
                    val flip = when (mask) {
                        0 -> (x + y) % 2 == 0
                        1 -> y % 2 == 0
                        2 -> x % 3 == 0
                        3 -> (x + y) % 3 == 0
                        4 -> (x / 3 + y / 2) % 2 == 0
                        5 -> x * y % 2 + x * y % 3 == 0
                        6 -> (x * y % 2 + x * y % 3) % 2 == 0
                        else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                    }
                    if (flip) dark[y * size + x] = !dark[y * size + x]
                }
            }
        }

        /** The standard's four measures of how hard a picture is to read; lower is better. */
        fun penalty(): Int {
            var total = 0
            // 1. Five or more modules of one colour in a row or a column.
            for (line in 0 until size) {
                for (rows in listOf(true, false)) {
                    var run = 1
                    for (i in 1 until size) {
                        val same = if (rows) get(i, line) == get(i - 1, line) else get(line, i) == get(line, i - 1)
                        if (same) {
                            run++
                            if (run == 5) total += 3 else if (run > 5) total++
                        } else {
                            run = 1
                        }
                    }
                }
            }
            // 2. Blocks of 2 by 2 in one colour.
            for (y in 0 until size - 1) {
                for (x in 0 until size - 1) {
                    val colour = get(x, y)
                    if (colour == get(x + 1, y) && colour == get(x, y + 1) && colour == get(x + 1, y + 1)) total += 3
                }
            }
            // 3. Anything that looks like a finder pattern: 1011101 with four light modules on one side.
            val before = booleanArrayOf(false, false, false, false, true, false, true, true, true, false, true)
            val after = booleanArrayOf(true, false, true, true, true, false, true, false, false, false, false)
            for (line in 0 until size) {
                for (start in 0..size - 11) {
                    for (rows in listOf(true, false)) {
                        var isBefore = true
                        var isAfter = true
                        for (k in 0 until 11) {
                            val value = if (rows) get(start + k, line) else get(line, start + k)
                            if (value != before[k]) isBefore = false
                            if (value != after[k]) isAfter = false
                        }
                        if (isBefore) total += 40
                        if (isAfter) total += 40
                    }
                }
            }
            // 4. Far from half dark, half light.
            val darkCount = dark.count { it }
            total += abs(darkCount * 100 / (size * size) - 50) / 5 * 10
            return total
        }
    }
}
