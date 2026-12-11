package com.magicube.app

import java.io.ByteArrayOutputStream

/**
 * Basit animasyonlu GIF kodlayıcı.
 * - Tüm kareler için ortak 256 renk palet (median-cut) -> kareler arası titreme olmaz
 * - Her kare tam boy, şeffaflık yok (küpteki saat bindirmesi için gerekli)
 * - Sonsuz döngü
 */
object GifEncoder {

    fun encode(frames: List<IntArray>, w: Int, h: Int, delayCs: Int, onProgress: (Float) -> Unit = {}): ByteArray {
        require(frames.isNotEmpty())
        val lut = IntArray(32768) { -1 }
        val palette = buildPalette(frames, lut)   // histogramdaki renkler doğrudan kendi kutusuna eşlenir
        val out = ByteArrayOutputStream(frames.size * 24_000 + 2048)

        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        short(out, w); short(out, h)
        out.write(0xF7); out.write(0); out.write(0)           // global palet, 256 renk
        for (i in 0 until 256) {
            val c = if (i < palette.size) palette[i] else 0
            out.write((c shr 16) and 0xFF); out.write((c shr 8) and 0xFF); out.write(c and 0xFF)
        }
        // NETSCAPE2.0 sonsuz döngü
        out.write(0x21); out.write(0xFF); out.write(11)
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(3); out.write(1); short(out, 0); out.write(0)

        val idx = ByteArray(w * h)
        val lzw = LzwEncoder()
        frames.forEachIndexed { fi, px ->
            for (i in idx.indices) {
                val c = px[i]
                val key = ((c shr 9) and 0x7C00) or ((c shr 6) and 0x03E0) or ((c shr 3) and 0x001F)
                var p = lut[key]
                if (p < 0) { p = nearest(palette, key); lut[key] = p }
                idx[i] = p.toByte()
            }
            out.write(0x21); out.write(0xF9); out.write(4)
            out.write(0x04)                                    // disposal: yerinde bırak
            short(out, delayCs); out.write(0); out.write(0)
            out.write(0x2C); short(out, 0); short(out, 0); short(out, w); short(out, h); out.write(0)
            lzw.encode(idx, out)
            onProgress((fi + 1f) / frames.size)
        }
        out.write(0x3B)
        return out.toByteArray()
    }

    private fun short(o: ByteArrayOutputStream, v: Int) { o.write(v and 0xFF); o.write((v shr 8) and 0xFF) }

    private fun nearest(pal: IntArray, key: Int): Int {
        val r = ((key shr 10) and 31) * 255 / 31
        val g = ((key shr 5) and 31) * 255 / 31
        val b = (key and 31) * 255 / 31
        var best = 0; var bestD = Int.MAX_VALUE
        for (i in pal.indices) {
            val c = pal[i]
            val dr = r - ((c shr 16) and 0xFF); val dg = g - ((c shr 8) and 0xFF); val db = b - (c and 0xFF)
            val d = 2 * dr * dr + 4 * dg * dg + 3 * db * db
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }

    /** Median-cut: 15 bit renk histogramından en fazla 256 renk. */
    private fun buildPalette(frames: List<IntArray>, lut: IntArray): IntArray {
        val count = IntArray(32768)
        val sr = LongArray(32768); val sg = LongArray(32768); val sb = LongArray(32768)
        val total = frames.size.toLong() * frames[0].size
        val step = maxOf(1, (total / 3_000_000L).toInt())
        var n = 0L
        for (f in frames) {
            var i = (n % step).toInt()
            while (i < f.size) {
                val c = f[i]
                val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
                val k = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
                count[k]++; sr[k] += r.toLong(); sg[k] += g.toLong(); sb[k] += b.toLong()
                i += step
            }
            n += f.size
        }
        val keys = (0 until 32768).filter { count[it] > 0 }.toIntArray()
        fun avg(from: Int, to: Int): Int {
            var c = 0L; var r = 0L; var g = 0L; var b = 0L
            for (i in from until to) { val k = keys[i]; c += count[k]; r += sr[k]; g += sg[k]; b += sb[k] }
            if (c == 0L) return 0
            return ((r / c).toInt() shl 16) or ((g / c).toInt() shl 8) or (b / c).toInt()
        }
        if (keys.size <= 256) {
            for (i in keys.indices) lut[keys[i]] = i
            return IntArray(keys.size) { avg(it, it + 1) }
        }

        data class Box(val from: Int, val to: Int) {
            var cnt = 0L; var axis = 0; var range = 0
        }
        fun measure(bx: Box) {
            var lo = intArrayOf(31, 31, 31); var hi = intArrayOf(0, 0, 0); var c = 0L
            for (i in bx.from until bx.to) {
                val k = keys[i]; c += count[k]
                val ch = intArrayOf((k shr 10) and 31, (k shr 5) and 31, k and 31)
                for (a in 0..2) { if (ch[a] < lo[a]) lo[a] = ch[a]; if (ch[a] > hi[a]) hi[a] = ch[a] }
            }
            bx.cnt = c
            val rr = intArrayOf((hi[0] - lo[0]) * 2, (hi[1] - lo[1]) * 4, (hi[2] - lo[2]) * 3)  // göz duyarlılığı
            bx.axis = (0..2).maxBy { rr[it] }
            bx.range = rr[bx.axis]
        }

        val boxes = mutableListOf(Box(0, keys.size).also { measure(it) })
        val tmp = LongArray(keys.size)
        while (boxes.size < 256) {
            val bx = boxes.filter { it.to - it.from >= 2 && it.range > 0 }
                .maxByOrNull { it.cnt.toDouble() * it.range } ?: break
            val shift = when (bx.axis) { 0 -> 10; 1 -> 5; else -> 0 }
            val len = bx.to - bx.from
            for (i in 0 until len) { val k = keys[bx.from + i]; tmp[i] = (((k shr shift) and 31).toLong() shl 16) or k.toLong() }
            java.util.Arrays.sort(tmp, 0, len)
            for (i in 0 until len) keys[bx.from + i] = (tmp[i] and 0xFFFF).toInt()
            var acc = 0L; var cut = bx.from + 1
            for (i in bx.from until bx.to) {
                acc += count[keys[i]]
                if (acc * 2 >= bx.cnt) { cut = i + 1; break }
            }
            cut = cut.coerceIn(bx.from + 1, bx.to - 1)
            boxes.remove(bx)
            boxes.add(Box(bx.from, cut).also { measure(it) })
            boxes.add(Box(cut, bx.to).also { measure(it) })
        }
        boxes.forEachIndexed { bi, bx -> for (i in bx.from until bx.to) lut[keys[i]] = bi }
        return IntArray(boxes.size) { avg(boxes[it].from, boxes[it].to) }
    }
}

/** GIF LZW kodlayıcı (değişken kod uzunluğu, 8 bit piksel). */
private class LzwEncoder {
    private val hKeys = IntArray(HSIZE)
    private val hVals = IntArray(HSIZE)
    private val block = ByteArray(256)
    private var blockLen = 0
    private var bitBuf = 0
    private var bitCnt = 0
    private var codeSize = 9
    private var maxCode = 511
    private var next = 258
    private var clearFlag = false
    private lateinit var out: ByteArrayOutputStream

    fun encode(px: ByteArray, out: ByteArrayOutputStream) {
        this.out = out
        out.write(8)
        bitBuf = 0; bitCnt = 0; blockLen = 0
        hKeys.fill(-1)
        codeSize = 9; maxCode = 511; next = 258; clearFlag = false
        output(CLEAR)
        var ent = px[0].toInt() and 0xFF
        for (i in 1 until px.size) {
            val c = px[i].toInt() and 0xFF
            val key = (ent shl 8) or c
            val v = find(key)
            if (v >= 0) { ent = v; continue }
            output(ent)
            ent = c
            if (next < 4096) {
                insert(key, next++)
            } else {
                hKeys.fill(-1)
                next = 258
                clearFlag = true
                output(CLEAR)
            }
        }
        output(ent)
        output(EOI)
        if (bitCnt > 0) { addByte(bitBuf and 0xFF); bitBuf = 0; bitCnt = 0 }
        flush()
        out.write(0)
    }

    private fun output(code: Int) {
        bitBuf = bitBuf or (code shl bitCnt)
        bitCnt += codeSize
        while (bitCnt >= 8) { addByte(bitBuf and 0xFF); bitBuf = bitBuf ushr 8; bitCnt -= 8 }
        if (clearFlag) {
            codeSize = 9; maxCode = 511; clearFlag = false
        } else if (next > maxCode) {
            codeSize++
            maxCode = if (codeSize == 12) 4096 else (1 shl codeSize) - 1
        }
    }

    private fun slot(key: Int) = (key * -0x61c88647) ushr (32 - HBITS)

    private fun find(key: Int): Int {
        var h = slot(key)
        while (true) {
            val k = hKeys[h]
            if (k == -1) return -1
            if (k == key) return hVals[h]
            h = (h + 1) and (HSIZE - 1)
        }
    }

    private fun insert(key: Int, v: Int) {
        var h = slot(key)
        while (hKeys[h] != -1) h = (h + 1) and (HSIZE - 1)
        hKeys[h] = key; hVals[h] = v
    }

    private fun addByte(b: Int) {
        block[blockLen++] = b.toByte()
        if (blockLen == 255) flush()
    }

    private fun flush() {
        if (blockLen > 0) { out.write(blockLen); out.write(block, 0, blockLen); blockLen = 0 }
    }

    companion object {
        const val CLEAR = 256
        const val EOI = 257
        const val HBITS = 13
        const val HSIZE = 1 shl HBITS
    }
}
