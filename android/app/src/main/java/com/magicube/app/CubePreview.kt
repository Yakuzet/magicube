package com.magicube.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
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

val STYLE_NAMES = listOf("Klasik", "Segment", "LED", "Analog", "Dikey", "Radar")
const val EL_CLOCK = 0
const val EL_DATE = 1
const val EL_TEXT = 2
val ELEMENT_NAMES = listOf("Saat", "Tarih", "Yazı")

private val DAY_TR = listOf("Paz", "Pzt", "Sal", "Car", "Per", "Cum", "Cmt")
private val DAY_FULL = listOf("Pazar", "Pazartesi", "Sali", "Carsamba", "Persembe", "Cuma", "Cumartesi")
private val MON_TR = listOf("Ocak", "Subat", "Mart", "Nisan", "Mayis", "Haziran", "Temmuz", "Agustos", "Eylul", "Ekim", "Kasim", "Aralik")
private val SEG_DIGITS = intArrayOf(0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F)
private val LED_FONT = arrayOf(
    intArrayOf(0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E), intArrayOf(0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E),
    intArrayOf(0x0E, 0x11, 0x01, 0x02, 0x04, 0x08, 0x1F), intArrayOf(0x1F, 0x02, 0x04, 0x02, 0x01, 0x11, 0x0E),
    intArrayOf(0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02), intArrayOf(0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E),
    intArrayOf(0x06, 0x08, 0x10, 0x1E, 0x11, 0x11, 0x0E), intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08),
    intArrayOf(0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E), intArrayOf(0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C),
)

/** Küpteki biçimle aynı tarih metni. */
fun formatDate(fmt: Int, cal: Calendar): String {
    val d = cal.get(Calendar.DAY_OF_MONTH); val mo = cal.get(Calendar.MONTH); val y = cal.get(Calendar.YEAR)
    val wd = cal.get(Calendar.DAY_OF_WEEK) - 1
    return when (fmt) {
        1 -> "%02d.%02d.%04d".format(d, mo + 1, y)
        2 -> "%s %02d.%02d".format(DAY_TR[wd], d, mo + 1)
        3 -> "$d ${MON_TR[mo]}"
        4 -> DAY_FULL[wd]
        else -> "%s %02d.%02d.%04d".format(DAY_TR[wd], d, mo + 1, y)
    }
}

/** Yazı/tarih boyutu → küp pikseli yükseklik (firmware ile aynı tablo). */
fun lineHeight(font: Int, size: Int): Float {
    val i = size.coerceIn(1, 4) - 1
    return if (font == 1) floatArrayOf(16f, 24f, 32f, 48f)[i] else floatArrayOf(16f, 26f, 32f, 52f)[i]
}

/** Bir öğenin merkezi (küp pikseli). */
fun elementCenter(s: CubeSettings, el: Int): Offset = when (el) {
    EL_CLOCK -> Offset(120f + s.posX, 100f + s.posY)
    EL_DATE -> Offset(s.dateX.toFloat(), s.dateY.toFloat())
    else -> Offset(s.textX.toFloat(), s.textY.toFloat())
}

/**
 * Küp ekranının (240x240) önizlemesi. [onDrag] verilirse öğeye dokunarak seçilir
 * ve parmakla taşınır (değerler küp pikseli cinsinden).
 */
@Composable
fun CubePreview(
    s: CubeSettings,
    bg: ImageBitmap?,
    modifier: Modifier = Modifier,
    live: Boolean = true,
    selected: Int? = null,
    onSelect: ((Int) -> Unit)? = null,
    onDrag: ((el: Int, dx: Float, dy: Float) -> Unit)? = null,
    onDragEnd: (() -> Unit)? = null,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (live) LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000 - now % 1000) } }
    val tm = rememberTextMeasurer()
    val bounds = remember { arrayOfNulls<Rect>(3) }
    val cur by rememberUpdatedState(s)
    val sel by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val drag by rememberUpdatedState(onDrag)
    val dragEnd by rememberUpdatedState(onDragEnd)

    fun pick(p: Offset): Int? {
        val hits = (0..2).filter { bounds[it]?.inflate(6f)?.contains(p) == true }
        if (hits.isNotEmpty()) return hits.minBy { bounds[it]!!.width * bounds[it]!!.height }
        val near = (0..2).filter { bounds[it] != null }.minByOrNull { (elementCenter(cur, it) - p).getDistance() }
        return near?.takeIf { (elementCenter(cur, it) - p).getDistance() < 50f }
    }

    val gesture = if (onDrag != null) Modifier
        .pointerInput(Unit) {
            detectTapGestures { o -> pick(o * (240f / size.width))?.let { select?.invoke(it) } }
        }
        .pointerInput(Unit) {
            var el = EL_CLOCK
            detectDragGestures(
                onDragStart = { o -> el = pick(o * (240f / size.width)) ?: sel ?: EL_CLOCK; select?.invoke(el) },
                onDragEnd = { dragEnd?.invoke() },
                onDragCancel = { dragEnd?.invoke() },
            ) { ch, d ->
                ch.consume()
                val k = 240f / size.width
                drag?.invoke(el, d.x * k, d.y * k)
            }
        } else Modifier

    Canvas(modifier.then(gesture).semantics { contentDescription = "Küp ekranı önizlemesi" }) {
        val k = size.width / 240f
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        if (bg != null) {
            drawImage(bg, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), dstOffset = IntOffset.Zero)
        } else {
            drawRect(Brush.verticalGradient(listOf(Color(12, 16, 48), Color(62, 20, 98))))
        }
        if (s.bgDim > 0) drawRect(Color.Black.copy(alpha = s.bgDim / 100f))
        drawCubeOverlay(s, cal, k, tm, bounds = bounds)
        val b = selected?.let { bounds[it] }
        if (b != null) {
            val r = b.inflate(5f)
            drawRoundRect(
                Neo.Cyan, Offset(r.left * k, r.top * k), Size(r.width * k, r.height * k), CornerRadius(6 * k),
                style = Stroke(1.5f * k.coerceAtLeast(1f), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f * k, 5f * k))),
            )
        }
    }
}

private fun hex(c: String) = Color(parseColor(c))
private fun lerp(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, 1f)

private typealias Drawer = DrawScope.(Brush?, Color, Float) -> Unit
private typealias Paint = DrawScope.(Drawer) -> Unit

/** Bir katmanı küpteki efektlerle çizer: gölge, gökkuşağı, neon parıltısı, saydamlık. */
private class Painter(val shadow: Boolean, val shadowC: Color, val k: Float, val rainbow: Brush, val force: Color?) {
    fun paint(scope: DrawScope, mode: Int, alphaPct: Int, color: Color, draw: Drawer) = with(scope) {
        if (force != null) { draw(null, force, 1f); return@with }
        val a = alphaPct / 100f
        val rb = if (mode == 1) rainbow else null
        if (mode == 2) {
            for (r in listOf(4f, 2f)) for (ang in 0 until 8) {
                translate(cos(ang * 0.785f) * r * k, sin(ang * 0.785f) * r * k) { draw(rb, color, a * (if (r > 3) 0.12f else 0.22f)) }
            }
            draw(null, lerp(color, Color.White, 0.6f), a)
        } else {
            if (shadow) translate(2 * k, 2 * k) { draw(null, shadowC, a) }
            draw(rb, color, a)
        }
    }
}

fun DrawScope.drawCubeOverlay(
    s: CubeSettings, cal: Calendar, k: Float, tm: TextMeasurer,
    forceColor: Color? = null, bounds: Array<Rect?>? = null,
) {
    val sec = cal.get(Calendar.SECOND)
    val rainbow = Brush.horizontalGradient((0..6).map { Color.hsv(((sec * 6f + it * 52f) % 360f), 0.85f, 1f) }, 0f, 240f * k)
    val pt = Painter(s.shadow, hex(s.shadowColor), k, rainbow, forceColor)
    bounds?.fill(null)

    if (s.dateOn) {
        bounds?.set(EL_DATE, drawLine(formatDate(s.dateFmt, cal), s.dateX.toFloat(), s.dateY.toFloat(), s.dateFont, s.dateSize, k, tm) { d ->
            pt.paint(this, s.dateMode, s.dateAlpha, hex(s.dateColor), d)
        })
    }
    if (s.text.isNotBlank()) {
        bounds?.set(EL_TEXT, drawLine(s.text, s.textX.toFloat(), s.textY.toFloat(), s.textFont, s.textSize, k, tm) { d ->
            pt.paint(this, s.textMode, s.textAlpha, hex(s.textColor), d)
        })
    }
    if (s.showClock) {
        bounds?.set(EL_CLOCK, drawClock(s, cal, k, tm) { d -> pt.paint(this, s.colorMode, s.clockAlpha, hex(s.clockColor), d) })
    }
}

private fun DrawScope.drawRes(res: TextLayoutResult, b: Brush?, c: Color, a: Float, o: Offset) =
    if (b != null) drawText(res, b, o, alpha = a) else drawText(res, c, o, alpha = a)

/** Tek satır yazı: merkez (cx,cy); 0 modern, 1 retro. Sınır kutusunu döner (küp pikseli). */
private fun DrawScope.drawLine(text: String, cx: Float, cy: Float, font: Int, size: Int, k: Float, tm: TextMeasurer, paint: Paint): Rect {
    var sz = size
    var res: TextLayoutResult
    while (true) {
        val h = lineHeight(font, sz)
        val style = TextStyle(
            fontSize = (h * 0.82f * k / density).sp,
            fontFamily = if (font == 1) FontFamily.Monospace else FontFamily.SansSerif,
            fontWeight = if (font == 1) FontWeight.Bold else FontWeight.SemiBold,
        )
        res = tm.measure(text, style)
        if (res.size.width / k <= 236f || sz <= 1) break
        sz--
    }
    val w = res.size.width / k; val h = res.size.height / k
    val x = cx - w / 2; val y = cy - h / 2
    paint { b, c, a -> drawRes(res, b, c, a, Offset(x * k, y * k)) }
    return Rect(x, y, x + w, y + h)
}

private fun DrawScope.drawClock(s: CubeSettings, cal: Calendar, k: Float, tm: TextMeasurer, paint: Paint): Rect {
    val sc = s.clockSize / 100f
    val sec = cal.get(Calendar.SECOND)
    val h = cal.get(Calendar.HOUR_OF_DAY).let { if (s.h24) it else ((it + 11) % 12 + 1) }
    val m = cal.get(Calendar.MINUTE)
    val showSec = s.showSec && s.clockStyle != 3 && s.clockStyle != 4 && s.clockStyle != 5
    val hm = if (showSec) "%02d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(h, m)
    val colonOn = !(s.blink && sec % 2 == 1)
    val cx = 120f + s.posX; val cy = 100f + s.posY

    // Klasik: firmware gibi sığan en büyük fontu seç (75/48/26/16 px)
    fun classic(str: String, target: Float): TextStyle {
        val hs = floatArrayOf(75f, 48f, 26f, 16f)
        var pick = 16f
        for ((i, fh) in hs.withIndex()) {
            if (i < 3 && fh > target * 1.08f) continue
            if (str.length * fh * 0.58f <= 236f || i == 3) { pick = fh; break }
        }
        return TextStyle(fontSize = (pick * k / density).sp, fontFamily = Neo.Mono, fontWeight = FontWeight.Black)
    }

    when (s.clockStyle) {
        1, 2 -> {
            val seg = s.clockStyle == 1
            val long = hm.length > 5
            val b = if (long) 0.65f else 1f
            val segW = maxOf(8f, (if (long) 29f else 46f) * sc); val segH = maxOf(16f, (if (long) 62f else 96f) * sc)
            val segT = maxOf(3f, (if (long) 8f else 11f) * sc)
            val ledP = maxOf(3f, (if (long) 6f else 9f) * sc)
            val cw = maxOf(5f, 16 * b * sc); val sq = maxOf(3f, 10 * b * sc)
            val gw: (Char) -> Float = { c -> if (seg) (if (c == ':') cw else segW) else (if (c == ':') ledP else 5 * ledP) }
            val gap = if (seg) maxOf(2f, 6 * sc) else maxOf(2f, 7 * sc)
            val gh = if (seg) segH else 7 * ledP
            val total = hm.sumOf { gw(it).toDouble() }.toFloat() + gap * (hm.length - 1)
            val top = cy - gh / 2
            val left = cx - total / 2
            paint { br, c, a ->
                var x = left
                hm.forEach { ch ->
                    if (!(ch == ':' && !colonOn)) {
                        if (seg) drawSegGlyph(ch, x, top, segW, segH, segT, sq, k, br, c, a)
                        else drawLedGlyph(ch, x, top, ledP, k, br, c, a)
                    }
                    x += gw(ch) + gap
                }
            }
            return Rect(left, top, left + total, top + gh)
        }
        3 -> {
            val kk = minOf(sc, 1.2f)
            val R = 64f * kk
            paint { b, c, a ->
                val br = b ?: Brush.linearGradient(listOf(c, c))
                drawCircle(br, (R + 1) * k, Offset(cx * k, cy * k), a, Stroke(3 * k))
                for (i in 0 until 60) {
                    val an = Math.toRadians(i * 6.0).toFloat(); val sa = sin(an); val ca = -cos(an)
                    if (i % 5 == 0) {
                        val r0 = if (i % 15 == 0) R - 15 * kk else R - 10 * kk
                        drawLine(br, Offset((cx + sa * r0) * k, (cy + ca * r0) * k), Offset((cx + sa * (R - 4 * kk)) * k, (cy + ca * (R - 4 * kk)) * k),
                            maxOf(2f, (if (i % 15 == 0) 5f else 3f) * kk) * k, StrokeCap.Butt, alpha = a)
                    } else drawCircle(br, 1f * k, Offset((cx + sa * (R - 5 * kk)) * k, (cy + ca * (R - 5 * kk)) * k), a)
                }
                val mn = m + if (s.seconds) sec / 60f else 0f
                val hr = (cal.get(Calendar.HOUR_OF_DAY) % 12) + mn / 60f
                fun hand(deg: Float, back: Float, len: Float, w: Float) {
                    val an = Math.toRadians(deg.toDouble()).toFloat()
                    drawLine(br, Offset((cx - sin(an) * back * kk) * k, (cy + cos(an) * back * kk) * k),
                        Offset((cx + sin(an) * len * kk) * k, (cy - cos(an) * len * kk) * k), w * k, StrokeCap.Round, alpha = a)
                }
                hand(hr * 30, 8f, 36f, maxOf(3f, 7 * kk)); hand(mn * 6, 10f, 54f, maxOf(2f, 5 * kk))
                if (s.seconds) hand(sec * 6f, 14f, 58f, maxOf(1.5f, 2 * kk))
                drawCircle(br, maxOf(2f, 5 * kk) * k, Offset(cx * k, cy * k), a)
            }
            return Rect(cx - R - 3, cy - R - 3, cx + R + 3, cy + R + 3)
        }
        5 -> {
            // Radar: firmware ile aynı ölçüler (küp pikseli)
            val kk = minOf(sc, 1f)
            val R = 76f * kk
            val mn = m + sec / 60f
            val hr = (cal.get(Calendar.HOUR_OF_DAY) % 12) + mn / 60f
            val main = hex(s.clockColor)
            paint { b, c, a ->
                val multi = b == null && s.colorMode == 0 && c == main
                fun br(col: Color): Brush = b ?: Brush.linearGradient(listOf(if (multi) col else c, if (multi) col else c))
                val o = Offset(cx * k, cy * k)
                fun pt(deg: Float, r: Float) = Offset((cx + cos(Math.toRadians(deg - 90.0).toFloat()) * r) * k, (cy + sin(Math.toRadians(deg - 90.0).toFloat()) * r) * k)
                fun ring(r: Float, w: Float, frac: Float, col: Color) {
                    val brush = br(col)
                    val tl = Offset((cx - r) * k, (cy - r) * k); val sz = Size(2 * r * k, 2 * r * k)
                    drawArc(brush, -90f, 360f * frac, false, tl, sz, alpha = a, style = Stroke(w * k, cap = StrokeCap.Round))
                    drawCircle(brush, (w / 2 + 2) * k, pt(360f * frac, r), a)
                    var d = 360f * frac + 6f
                    while (d < 360f) { drawCircle(brush, 0.7f * k, pt(d, r), a); d += 6f }
                }
                ring(R - 2 * kk, maxOf(2f, 4 * kk), hr / 12f, hex(s.radarH))
                ring(R - 9 * kk, maxOf(2f, 3 * kk), mn / 60f, hex(s.radarM))
                val tb = br(hex(s.radarT))
                val tr = R - 15 * kk
                for (i in 0 until 60) {
                    val age = (sec - i + 60) % 60
                    if (age < 12) {
                        val len = (3 + 8 * (1 - age / 12f)) * kk
                        drawLine(tb, pt(i * 6f, tr - len), pt(i * 6f, tr), maxOf(1.5f, (if (age < 4) 3f else 2f) * kk) * k, StrokeCap.Round, alpha = a)
                    } else if (i % 5 == 0) drawLine(tb, pt(i * 6f, tr - 4 * kk), pt(i * 6f, tr), maxOf(1.5f, 2 * kk) * k, alpha = a)
                    else drawCircle(tb, 0.7f * k, pt(i * 6f, tr), a)
                }
                val r0 = R * 0.5f; val r1 = tr - 2
                for (j in 6 downTo 1) drawLine(tb, pt(sec * 6f - j * 2.2f, r0), pt(sec * 6f - j * 2.2f, r1), 1f * k, alpha = a * (1f - j / 7f) * 0.6f)
                drawLine(tb, pt(sec * 6f, r0), pt(sec * 6f, r1), maxOf(2f, 2 * kk) * k, StrokeCap.Round, alpha = a)
                drawCircle(tb, maxOf(2f, 3 * kk) * k, pt(sec * 6f, r1), a)
                val pr = R * (0.44f + 0.09f * (sec % 3))
                var d = 0f
                while (d < 360f) { drawArc(tb, d - 90f, 5f, false, Offset((cx - pr) * k, (cy - pr) * k), Size(2 * pr * k, 2 * pr * k), alpha = a, style = Stroke(1f * k)); d += 10f }
                val big = tm.measure("%02d:%02d".format(h, m), TextStyle(fontSize = ((if (kk >= 0.75f) 26f else 16f) * 0.82f * k / density).sp, fontWeight = FontWeight.SemiBold))
                val small = tm.measure("%02d".format(sec), TextStyle(fontSize = (16f * 0.82f * k / density).sp, fontWeight = FontWeight.SemiBold))
                drawRes(big, b, c, a, Offset(o.x - big.size.width / 2f, (cy - 6 * kk) * k - big.size.height / 2f))
                drawRes(small, b, c, a, Offset(o.x - small.size.width / 2f, (cy + 17 * kk) * k - small.size.height / 2f))
            }
            return Rect(cx - R - 3, cy - R - 3, cx + R + 3, cy + R + 3)
        }
        4 -> {
            val style = classic("00", 75f * sc)
            val r1 = tm.measure("%02d".format(h), style); val r2 = tm.measure("%02d".format(m), style)
            val gh = r1.size.height / k
            val w = maxOf(r1.size.width, r2.size.width) / k
            paint { b, c, a ->
                drawRes(r1, b, c, a, Offset(cx * k - r1.size.width / 2f, (cy - gh - 1) * k))
                drawRes(r2, b, c, a, Offset(cx * k - r2.size.width / 2f, (cy + 2) * k))
            }
            return Rect(cx - w / 2, cy - gh - 1, cx + w / 2, cy + gh + 2)
        }
        else -> {
            val str = if (colonOn) hm else hm.replace(':', ' ')
            val res = tm.measure(str, classic(hm, (if (showSec) 48f else 75f) * sc))
            val w = res.size.width / k; val gh = res.size.height / k
            paint { b, c, a -> drawRes(res, b, c, a, Offset((cx - w / 2) * k, (cy - gh / 2) * k)) }
            return Rect(cx - w / 2, cy - gh / 2, cx + w / 2, cy + gh / 2)
        }
    }
}

private fun DrawScope.fillPoly(pts: List<Offset>, k: Float, b: Brush?, c: Color, a: Float) {
    val p = Path().apply { moveTo(pts[0].x * k, pts[0].y * k); pts.drop(1).forEach { lineTo(it.x * k, it.y * k) }; close() }
    if (b != null) drawPath(p, b, a) else drawPath(p, c, a)
}

private fun DrawScope.drawSegGlyph(ch: Char, ox: Float, oy: Float, w: Float, h: Float, t0: Float, sq: Float, k: Float, b: Brush?, c: Color, a: Float) {
    val sh = { x: Float, y: Float -> Offset(ox + x + (h / 2 - y) * 0.14f, oy + y) }
    if (ch == ':') {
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
    val r = maxOf(1f, p / 2 - 1) * k
    fun dot(cx: Float, cy: Float) = if (b != null) drawCircle(b, r, Offset(cx * k, cy * k), a) else drawCircle(c, r, Offset(cx * k, cy * k), a)
    if (ch == ':') { dot(x + p / 2, y + 2.5f * p); dot(x + p / 2, y + 4.5f * p); return }
    val rows = if (ch in '0'..'9') LED_FONT[ch - '0'] else intArrayOf(0, 0, 0, 0x1F, 0, 0, 0)
    for (rr in 0 until 7) for (kk in 0 until 5) if (rows[rr] and (0x10 shr kk) != 0) dot(x + kk * p + p / 2, y + rr * p + p / 2)
}
