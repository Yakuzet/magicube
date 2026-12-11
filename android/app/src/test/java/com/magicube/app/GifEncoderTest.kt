package com.magicube.app

import org.junit.Test
import java.io.DataOutputStream
import java.io.File
import kotlin.random.Random

/** GIF ve kaynak kareleri build/giftest altına yazar; tools/check_gif.py bağımsız olarak doğrular. */
class GifEncoderTest {
    private val dir = File("build/giftest").apply { mkdirs() }

    private fun dump(name: String, src: List<IntArray>, w: Int, h: Int) {
        File(dir, "$name.gif").writeBytes(GifEncoder.encode(src, w, h, 10))
        DataOutputStream(File(dir, "$name.raw").outputStream().buffered()).use { o ->
            o.writeInt(src.size); o.writeInt(w); o.writeInt(h)
            src.forEach { f -> f.forEach { o.writeInt(it) } }
        }
    }

    @Test
    fun writeSamples() {
        val w = 240; val h = 240
        val r = Random(1)
        val pal = IntArray(200) { (0xFF shl 24) or r.nextInt(0xFFFFFF) }
        // az renk + gürültü: kayıpsız olmalı, LZW tablo sıfırlamayı zorlar
        dump("few", List(4) { f -> IntArray(w * h) { i -> if (f % 2 == 0) pal[r.nextInt(200)] else pal[(i / 7 + f) % 200] } }, w, h)
        // çok renk (gradyan): küçük hata beklenir
        dump("many", List(3) { f -> IntArray(w * h) { i -> val x = i % w; val y = i / w
            (0xFF shl 24) or ((x + f * 10) % 256 shl 16) or ((y * 255 / h) shl 8) or ((x + y) / 2 % 256) } }, w, h)
        // tek renk: en uzun LZW dizileri
        dump("flat", List(2) { IntArray(w * h) { 0xFF336699.toInt() } }, w, h)
    }
}
