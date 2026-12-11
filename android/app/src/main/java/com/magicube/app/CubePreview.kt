package com.magicube.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val STYLE_NAMES = listOf("Klasik", "Segment", "LED", "Analog", "Dikey")
private val DAY_TR = listOf("Paz", "Pzt", "Sal", "Car", "Per", "Cum", "Cmt")
private val SEG_DIGITS = intArrayOf(0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F)
private val LED_FONT = arrayOf(
    intArrayOf(0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E), intArrayOf(0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E),
    intArrayOf(0x0E, 0x11, 0x01, 0x02, 0x04, 0x08, 0x1F), intArrayOf(0x1F, 0x02, 0x04, 0x02, 0x01, 0x11, 0x0E),
    intArrayOf(0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02), intArrayOf(0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E),
    intArrayOf(0x06, 0x08, 0x10, 0x1E, 0x11, 0x11, 0x0E), intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08),
    intArrayOf(0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E), intArrayOf(0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C),
)

/**
 * Küp ekranının (240x240) birebir önizlemesi. [onDrag] verilirse saat parmakla taşınır
 * (değerler küp pikseli cinsinden).
 */
@Composable
fun CubePreview(
    s: CubeSettings,
    bg: ImageBitmap?,
    modifier: Modifier = Modifier,
    live: Boolean = true,
    onDrag: ((dx: Float, dy: Float) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (live) LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
    val tm = rememberTextMeasurer()
    val drag by rememberUpdatedState(onDrag)
    val dragEnd by rememberUpdatedState(onDragEnd)
    val gesture = if (onDrag != null) Modifier.pointerInput(Unit) {
        detectDragGestures(onDragEnd = { dragEnd?.invoke() }) { ch, d ->
            ch.consume()
            val k = 240f / size.width
            drag?.invoke(d.x * k, d.y * k)
        }
    } else Modifier
    Canvas(modifier.then(gesture).semantics { contentDescription = "Küp ekranı önizlemesi" }) {
        val k = size.width / 240f
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        // arka plan
        if (bg != null) {
            drawImage(bg, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), dstOffset = IntOffset.Zero)
        } else {
            drawRect(Brush.verticalGradient(listOf(Color(12, 16, 48), Color(62, 20, 98))))
        }
        drawCubeOverlay(s, cal, k, tm)
    }
}

private fun hex(c: String) = Color(parseColor(c))

fun DrawScope.drawCubeOverlay(s: CubeSettings, cal: Calendar, k: Float, tm: TextMeasurer, forceColor: Color? = null) {
    val alpha = if (forceColor != null) 1f else s.clockAlpha / 100f
    val clockC = forceColor ?: hex(s.clockColor)
    val dateC = forceColor ?: hex(s.dateColor)
    val shadowC = hex(s.shadowColor)
    val neon = forceColor == null && s.colorMode == 2
    val rainbow = forceColor == null && s.colorMode == 1
    val hourShift = (cal.get(Calendar.SECOND) * 6f)
    val rainbowBrush = Brush.horizontalGradient(
        (0..6).map { Color.hsv(((hourShift + it * 52f) % 360f), 0.85f, 1f) }, 0f, 240f * k,
    )
    val sec = cal.get(Calendar.SECOND)
    val h = cal.get(Calendar.HOUR_OF_DAY).let { if (s.h24) it else ((it + 11) % 12 + 1) }
    val m = cal.get(Calendar.MINUTE)
    val showSec = s.showSec && s.clockStyle != 3 && s.clockStyle != 4
    val hm = if (showSec) "%02d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(h, m)
    val colonOn = !(s.blink && sec % 2 == 1)
    val yo = (40 + s.posY).coerceIn(0, 80) - 40
    val px = s.posX

    // Katmanlı çizim: gölge/parıltı, sonra çekirdek
    fun layers(draw: DrawScope.(brush: Brush?, color: Color, a: Float) -> Unit, color: Color, isClock: Boolean) {
        if (neon) {
            for (r in listOf(4f, 2f)) {
                for (ang in 0 until 8) {
                    val ox = cos(ang * 0.785f) * r * k; val oy = sin(ang * 0.785f) * r * k
                    translate(ox, oy) { draw(if (rainbow && isClock) rainbowBrush else null, color, alpha * (if (r > 3) 0.12f else 0.22f)) }
                }
            }
            draw(null, lerp(color, Color.White, 0.6f), alpha)
        } else {
            if (s.shadow && forceColor == null) translate(2 * k, 2 * k) { draw(null, shadowC, alpha) }
            draw(if (rainbow && isClock) rainbowBrush else null, color, alpha)
        }
    }

    if (s.showClock) {
        when (s.clockStyle) {
            1, 2 -> {
                val seg = s.clockStyle == 1
                val long = hm.length > 5
                val segW = if (long) 29f else 46f; val segH = if (long) 62f else 96f; val segT = if (long) 8f else 11f
                val ledP = if (long) 6f else 9f
                val gw: (Char) -> Float = { c -> if (seg) (if (c == ':') 16f else segW) else (if (c == ':') ledP else 5 * ledP) }
                val gap = if (seg) 6f else 7f
                val gh = if (seg) segH else 7 * ledP
                val total = hm.sumOf { gw(it).toDouble() }.toFloat() + gap * (hm.length - 1)
                val top = 96f + yo - gh / 2
                layers({ b, c, a ->
                    var x = (240 - total) / 2 + px
                    hm.forEach { ch ->
                        if (!(ch == ':' && !colonOn)) {
                            if (seg) drawSegGlyph(ch, x, top, segW, segH, segT, k, b, c, a)
                            else drawLedGlyph(ch, x, top, ledP, k, b, c, a)
                        }
                        x += gw(ch) + gap
                    }
                }, clockC, true)
                drawDate(s, cal, top + gh + (if (seg) 12 else 16), 4, px, k, tm, dateC, ::layers)
            }
            3 -> {
                val cx = 120f + px; val cy = 108f + yo; val R = 64f
                layers({ b, c, a ->
                    val br = b ?: Brush.linearGradient(listOf(c, c))
                    drawCircle(br, (R + 1) * k, Offset(cx * k, cy * k), a, Stroke(3 * k))
                    for (i in 0 until 60) {
                        val an = Math.toRadians(i * 6.0).toFloat(); val sa = sin(an); val ca = -cos(an)
                        if (i % 5 == 0) {
                            val r0 = if (i % 15 == 0) R - 15 else R - 10
                            drawLine(br, Offset((cx + sa * r0) * k, (cy + ca * r0) * k), Offset((cx + sa * (R - 4)) * k, (cy + ca * (R - 4)) * k), (if (i % 15 == 0) 5f else 3f) * k, StrokeCap.Butt, alpha = a)
                        } else drawCircle(br, 1f * k, Offset((cx + sa * (R - 5)) * k, (cy + ca * (R - 5)) * k), a)
                    }
                    val mn = m + if (s.seconds) sec / 60f else 0f
                    val hr = (cal.get(Calendar.HOUR_OF_DAY) % 12) + mn / 60f
                    fun hand(deg: Float, back: Float, len: Float, w: Float) {
                        val an = Math.toRadians(deg.toDouble()).toFloat()
                        drawLine(br, Offset((cx - sin(an) * back) * k, (cy + cos(an) * back) * k), Offset((cx + sin(an) * len) * k, (cy - cos(an) * len) * k), w * k, StrokeCap.Round, alpha = a)
                    }
                    hand(hr * 30, 8f, 36f, 7f); hand(mn * 6, 10f, 54f, 5f)
                    if (s.seconds) hand(sec * 6f, 14f, 58f, 2f)
                    drawCircle(br, 5 * k, Offset(cx * k, cy * k), a)
                }, clockC, true)
                val ds = "%s %02d.%02d".format(DAY_TR[cal.get(Calendar.DAY_OF_WEEK) - 1], cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1)
                drawCenteredText(ds, 180f + yo, 15f, px, k, tm, dateC, ::layers)
            }
            4 -> {
                drawCenteredText("%02d".format(h), 46f + yo, 82f, px, k, tm, clockC, ::layers, bold = true)
                drawCenteredText("%02d".format(m), 124f + yo, 82f, px, k, tm, clockC, ::layers, bold = true)
            }
            else -> {
                val fs = if (hm.length > 5) 46f else 82f
                drawCenteredText(hm.let { if (colonOn) it else it.replace(':', ' ') }, 96f + yo - fs * 0.45f, fs, px, k, tm, clockC, ::layers, bold = true)
                drawDate(s, cal, 96f + yo + fs * 0.5f + 12, 4, px, k, tm, dateC, ::layers)
            }
        }
    }
    // ek yazı
    if (s.text.isNotBlank()) {
        val y = if (s.textPos == 1) 240f - 28f - 4f else 4f
        val fsz = if (s.text.length <= 16) 20f else 12f
        drawCenteredText(s.text, y + (28f - fsz * 1.2f) / 2, fsz, 0, k, tm, forceColor ?: hex(s.textColor), ::layers)
    }
}

private fun lerp(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, 1f)

private typealias Layers = (DrawScope.(Brush?, Color, Float) -> Unit, Color, Boolean) -> Unit

private fun DrawScope.drawCenteredText(
    text: String, top: Float, sizePx: Float, px: Int, k: Float, tm: TextMeasurer, color: Color,
    layers: Layers, bold: Boolean = false,
) {
    val style = TextStyle(fontSize = (sizePx * k / density).sp, fontFamily = Neo.Mono, fontWeight = if (bold) FontWeight.Black else FontWeight.Bold)
    val res = tm.measure(text, style)
    val x = (120f + px) * k - res.size.width / 2f
    layers({ b, c, a ->
        if (b != null) drawText(res, b, Offset(x, top * k), alpha = a)
        else drawText(res, c, Offset(x, top * k), alpha = a)
    }, color, bold)
}

private fun DrawScope.drawDate(s: CubeSettings, cal: Calendar, top: Float, font: Int, px: Int, k: Float, tm: TextMeasurer, color: Color, layers: Layers) {
    val ds = "%s %02d.%02d.%04d".format(DAY_TR[cal.get(Calendar.DAY_OF_WEEK) - 1], cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.YEAR))
    drawCenteredText(ds, top, if (font == 4) 20f else 14f, px, k, tm, color, layers)
}

private fun DrawScope.fillPoly(pts: List<Offset>, k: Float, b: Brush?, c: Color, a: Float) {
    val p = Path().apply { moveTo(pts[0].x * k, pts[0].y * k); pts.drop(1).forEach { lineTo(it.x * k, it.y * k) }; close() }
    if (b != null) drawPath(p, b, a) else drawPath(p, c, a)
}

private fun DrawScope.drawSegGlyph(ch: Char, ox: Float, oy: Float, w: Float, h: Float, t0: Float, k: Float, b: Brush?, c: Color, a: Float) {
    val sh = { x: Float, y: Float -> Offset(ox + x + (h / 2 - y) * 0.14f, oy + y) }
    if (ch == ':') {
        val sq = 10f
        for (yy in listOf(h * 0.3f, h * 0.7f)) fillPoly(listOf(sh(3f, yy - sq / 2), sh(3f + sq, yy - sq / 2), sh(3f + sq, yy + sq / 2), sh(3f, yy + sq / 2)), k, b, c, a)
        return
    }
    val bits = when (ch) { in '0'..'9' -> SEG_DIGITS[ch - '0']; '-' -> 0x40; else -> 0 }
    val t = t0 / 2; val g = 1.5f
    fun hz(x0: Float, x1: Float, yc: Float) = fillPoly(listOf(sh(x0, yc), sh(x0 + t, yc - t), sh(x1 - t, yc - t), sh(x1, yc), sh(x1 - t, yc + t), sh(x0 + t, yc + t)), k, b, c, a)
    fun vt(xc: Float, y0: Float, y1: Float) = fillPoly(listOf(sh(xc, y0), sh(xc + t, y0 + t), sh(xc + t, y1 - t), sh(xc, y1), sh(xc - t, y1 - t), sh(xc - t, y0 + t)), k, b, c, a)
    if (bits and 0x01 != 0) hz(t + g, w - t - g, t)
    if (bits and 0x02 != 0) vt(w - t, t + g, h / 2 - g)
    if (bits and 0x04 != 0) vt(w - t, h / 2 + g, h - t - g)
    if (bits and 0x08 != 0) hz(t + g, w - t - g, h - t)
    if (bits and 0x10 != 0) vt(t, h / 2 + g, h - t - g)
    if (bits and 0x20 != 0) vt(t, t + g, h / 2 - g)
    if (bits and 0x40 != 0) hz(t + g, w - t - g, h / 2)
}

private fun DrawScope.drawLedGlyph(ch: Char, x: Float, y: Float, p: Float, k: Float, b: Brush?, c: Color, a: Float) {
    val r = (p / 2 - 1) * k
    fun dot(cx: Float, cy: Float) = if (b != null) drawCircle(b, r, Offset(cx * k, cy * k), a) else drawCircle(c, r, Offset(cx * k, cy * k), a)
    if (ch == ':') { dot(x + p / 2, y + 2.5f * p); dot(x + p / 2, y + 4.5f * p); return }
    val rows = if (ch in '0'..'9') LED_FONT[ch - '0'] else intArrayOf(0, 0, 0, 0x1F, 0, 0, 0)
    for (rr in 0 until 7) for (kk in 0 until 5) if (rows[rr] and (0x10 shr kk) != 0) dot(x + kk * p + p / 2, y + rr * p + p / 2)
}

@Suppress("unused")
private fun Size.minDim() = minOf(width, height)
