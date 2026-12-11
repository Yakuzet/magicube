package com.magicube.app

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Kare (küp ekranı oranında) kırpma durumu. */
class CropState {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var viewport by mutableFloatStateOf(0f)
    var fitMode by mutableStateOf(false)
    private var imgW = 0
    private var imgH = 0

    private fun coverScale() = viewport / min(imgW, imgH)
    private fun containScale() = viewport / max(imgW, imgH)
    fun minScale() = if (fitMode) containScale() else coverScale()

    fun reset(fit: Boolean = fitMode) {
        fitMode = fit
        if (viewport <= 0f || imgW == 0) return
        scale = if (fit) containScale() else coverScale()
        offset = Offset((viewport - imgW * scale) / 2, (viewport - imgH * scale) / 2)
    }

    fun setImage(w: Int, h: Int) {
        if (w != imgW || h != imgH) { imgW = w; imgH = h; reset() }
    }

    fun clamp() {
        val sw = imgW * scale
        val sh = imgH * scale
        val x = if (sw >= viewport) offset.x.coerceIn(viewport - sw, 0f) else offset.x.coerceIn(0f, viewport - sw)
        val y = if (sh >= viewport) offset.y.coerceIn(viewport - sh, 0f) else offset.y.coerceIn(0f, viewport - sh)
        offset = Offset(x, y)
    }

    fun transform() = CropTransform(scale, offset.x, offset.y, viewport)
    val ready get() = viewport > 0f && imgW > 0
}

@Composable
fun CropBox(bitmap: Bitmap, state: CropState, clockPreview: Boolean, clockColor: Int, dateColor: Int, modifier: Modifier = Modifier) {
    val img = remember(bitmap) { bitmap.asImageBitmap() }
    LaunchedEffect(bitmap) { state.setImage(bitmap.width, bitmap.height) }

    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black)
            .onSizeChanged {
                val v = it.width.toFloat()
                if (v != state.viewport) { state.viewport = v; state.reset() }
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val minS = state.minScale()
                    val ns = (state.scale * zoom).coerceIn(minS, minS * 10f)
                    val f = ns / state.scale
                    state.offset = Offset(
                        centroid.x - (centroid.x - state.offset.x) * f + pan.x,
                        centroid.y - (centroid.y - state.offset.y) * f + pan.y,
                    )
                    state.scale = ns
                    state.clamp()
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawImage(
                image = img,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(img.width, img.height),
                dstOffset = IntOffset(state.offset.x.roundToInt(), state.offset.y.roundToInt()),
                dstSize = IntSize((img.width * state.scale).roundToInt(), (img.height * state.scale).roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
            if (clockPreview) drawClockPreview(clockColor, dateColor)
            // üçte bir kılavuz çizgileri
            val v = size.width
            val c = Color(0x40FFFFFF)
            for (i in 1..2) {
                drawLine(c, Offset(v * i / 3, 0f), Offset(v * i / 3, v), 1f)
                drawLine(c, Offset(0f, v * i / 3), Offset(v, v * i / 3), 1f)
            }
            drawRect(Color(0x60FFFFFF), style = Stroke(2f))
        }
    }
}

// Küpteki yerleşimle aynı oranlar (240 px ekranda saat merkezi y=96, tarih ~y=160)
private fun DrawScope.drawClockPreview(clockColor: Int, dateColor: Int) {
    val v = size.width
    val now = Date()
    drawIntoCanvas { cv ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = clockColor
            textAlign = Paint.Align.CENTER
            textSize = v * 72f / 240f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(v * 1.5f / 240f, v * 2f / 240f, v * 2f / 240f, 0xFF000000.toInt())
        }
        cv.nativeCanvas.drawText(SimpleDateFormat("HH:mm", Locale.getDefault()).format(now), v / 2, v * 96f / 240f + p.textSize * 0.36f, p)
        p.textSize = v * 22f / 240f
        p.color = dateColor
        p.typeface = Typeface.DEFAULT
        cv.nativeCanvas.drawText(SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(now), v / 2, v * 168f / 240f, p)
    }
}

