package com.magicube.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

val TRANSITION_NAMES = listOf("Kapalı", "Araba", "Sigara", "Karışık")

/** Telefonun saatine bağlı, her karede güncellenen zaman. */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) withFrameMillis { now = System.currentTimeMillis() } }
    return now
}

/** Açılış ekranındaki radar gibi: tarama ışını saniyeyi gösterir, halkalar dakika ve saati. */
@Composable
fun RadarClock(modifier: Modifier = Modifier) {
    val now = rememberNow()
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val h = cal.get(Calendar.HOUR_OF_DAY); val m = cal.get(Calendar.MINUTE); val sec = cal.get(Calendar.SECOND)
    val ms = cal.get(Calendar.MILLISECOND)
    val secF = sec + ms / 1000f
    val minF = m + secF / 60f
    val hourF = (h % 12) + minF / 60f
    val tr = Locale.forLanguageTag("tr")
    val date = remember(cal.get(Calendar.DAY_OF_YEAR)) { SimpleDateFormat("EEEE, d MMMM", tr).format(cal.time) }
    val hm = "%02d:%02d".format(h, m)

    Box(modifier.aspectRatio(1f).semantics { contentDescription = "Saat $hm, $date" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val R = size.minDimension / 2
            // arka ışıma
            drawCircle(Brush.radialGradient(listOf(Neo.Violet.copy(alpha = 0.22f), Neo.Cyan.copy(alpha = 0.05f), Color.Transparent), c, R), R)
            // sabit halkalar ve artı
            for (i in 1..3) drawCircle(Color(0x1EFFFFFF), R * 0.78f * i / 3, c, style = Stroke(1.dp.toPx()))
            drawLine(Color(0x14FFFFFF), Offset(c.x - R * 0.78f, c.y), Offset(c.x + R * 0.78f, c.y))
            drawLine(Color(0x14FFFFFF), Offset(c.x, c.y - R * 0.78f), Offset(c.x, c.y + R * 0.78f))
            // her saniye dışa yayılan halka
            val p = ms / 1000f
            drawCircle(Neo.Cyan.copy(alpha = (1 - p) * 0.35f), R * 0.25f + R * 0.55f * p, c, style = Stroke((2.5f - 2f * p).dp.toPx()))
            // saat ve dakika yayları
            val arcW = 5.dp.toPx()
            fun arc(r: Float, frac: Float, col: Brush, track: Color) {
                val tl = Offset(c.x - r, c.y - r); val sz = Size(r * 2, r * 2)
                drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(arcW))
                drawArc(col, -90f, 360f * frac, false, tl, sz, style = Stroke(arcW, cap = StrokeCap.Round))
            }
            arc(R * 0.97f, hourF / 12f, Brush.sweepGradient(listOf(Neo.Magenta, Neo.Violet, Neo.Magenta), c), Color(0x12FFFFFF))
            arc(R * 0.89f, minF / 60f, Brush.sweepGradient(listOf(Neo.Violet, Neo.Cyan, Neo.Violet), c), Color(0x12FFFFFF))
            // 60 çentik: ışının arkasında sönerek kalan iz
            val tickR = R * 0.82f
            for (i in 0 until 60) {
                val a = Math.toRadians(i * 6.0 - 90).toFloat()
                var age = secF - i
                if (age < 0) age += 60f
                val lit = (1f - age / 14f).coerceIn(0f, 1f)
                val major = i % 5 == 0
                val len = if (major) R * 0.07f else R * 0.035f
                val col = if (lit > 0f) Neo.Cyan.copy(alpha = 0.25f + 0.75f * lit) else Color(if (major) 0x55FFFFFF else 0x26FFFFFF)
                drawLine(
                    col,
                    Offset(c.x + cos(a) * (tickR - len), c.y + sin(a) * (tickR - len)),
                    Offset(c.x + cos(a) * tickR, c.y + sin(a) * tickR),
                    (if (major) 2.5f else 1.5f).dp.toPx(), StrokeCap.Round,
                )
            }
            // tarama ışını (saniye)
            rotate(secF * 6f - 90f, c) {
                drawCircle(
                    Brush.sweepGradient(
                        0f to Color.Transparent, 0.8f to Color.Transparent, 0.97f to Neo.Cyan.copy(alpha = 0.10f), 1f to Neo.Cyan.copy(alpha = 0.38f),
                        center = c,
                    ),
                    R * 0.78f, c,
                )
                drawLine(Brush.linearGradient(listOf(Neo.Cyan.copy(alpha = 0f), Neo.Cyan), c, Offset(c.x + R * 0.78f, c.y)), c, Offset(c.x + R * 0.78f, c.y), 2.dp.toPx(), StrokeCap.Round)
                drawCircle(Neo.Cyan.copy(alpha = 0.35f), 9.dp.toPx(), Offset(c.x + R * 0.78f, c.y))
                drawCircle(Color.White, 3.5f.dp.toPx(), Offset(c.x + R * 0.78f, c.y))
            }
            // dakika ve saat uçlarındaki noktalar
            fun knob(r: Float, frac: Float, col: Color) {
                val a = Math.toRadians(frac * 360.0 - 90).toFloat()
                val o = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
                drawCircle(col.copy(alpha = 0.35f), 7.dp.toPx(), o)
                drawCircle(col, 3.5f.dp.toPx(), o)
            }
            knob(R * 0.97f, hourF / 12f, Neo.Magenta)
            knob(R * 0.89f, minF / 60f, Neo.Cyan)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GradientText(hm, MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp, fontWeight = FontWeight.Light, letterSpacing = 2.sp))
            Text("%02d".format(sec), color = Neo.Cyan, style = MaterialTheme.typography.titleMedium.copy(fontFamily = Neo.Mono))
            Spacer(Modifier.height(4.dp))
            Text(date.replaceFirstChar { it.titlecase(tr) }, color = Neo.TextDim, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun HomeTab(state: AppState, s: CubeSettings, onGoTab: (Int) -> Unit) {
    val info = state.info
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { RadarClock(Modifier.fillMaxWidth(0.92f)) }

    // küpte şu an ne var
    GlassCard(Modifier.fillMaxWidth().pressable { onGoTab(1) }, glow = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CubeFrame(Modifier.width(96.dp)) { CubePreview(s, currentBg(state), Modifier.fillMaxSize()) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionTitle("Küpte şu an")
                Text(
                    info?.current?.takeIf { it.isNotEmpty() }?.let { if (it.endsWith(".gif")) "Hareketli GIF" else "Resim" } ?: "Renk geçişi",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Geçiş: ${TRANSITION_NAMES.getOrElse(s.bgAnim) { "" }} · Karartma %${s.bgDim}",
                    color = Neo.TextDim, style = MaterialTheme.typography.bodySmall,
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, "Ekran ayarları", tint = Neo.Cyan)
        }
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Hızlı ayar")
        NeonSlider("Parlaklık", "${s.brightness}%", s.brightness.toFloat(), 1f..100f, onFinished = { state.edit { it } }) {
            state.brightness(it.toInt(), night = false)
        }
        NeonSlider("Arka planı karart", if (s.bgDim == 0) "kapalı" else "%${s.bgDim}", s.bgDim.toFloat(), 0f..90f) { v ->
            state.edit { it.copy(bgDim = (v / 5).toInt() * 5) }
        }
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Resim değişim animasyonu")
        Text("Küpte resim değişirken oynar. İzlemek için birine dokun.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonButton("Araba", Modifier.weight(1f), icon = Icons.Default.DirectionsCar, subtle = true) { state.fire { anim("car") } }
            NeonButton("Sigara", Modifier.weight(1f), icon = Icons.Default.LocalFireDepartment, subtle = true) { state.fire { anim("burn") } }
        }
    }
}
