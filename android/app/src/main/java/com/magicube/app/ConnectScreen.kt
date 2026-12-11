package com.magicube.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** Dönen tarama ışını, genişleyen halkalar ve ortada izometrik küp. */
@Composable
fun Radar(modifier: Modifier = Modifier, active: Boolean = true) {
    val t = rememberInfiniteTransition(label = "radar")
    val sweep by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "sweep")
    val ring by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "ring")
    val spin by t.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "spin")
    Canvas(modifier.semantics { contentDescription = if (active) "Küp aranıyor" else "Radar" }) {
        val c = center; val R = size.minDimension / 2
        for (i in 1..3) drawCircle(Color(0x22FFFFFF), R * i / 3, c, style = Stroke(1.dp.toPx()))
        drawLine(Color(0x18FFFFFF), Offset(c.x - R, c.y), Offset(c.x + R, c.y))
        drawLine(Color(0x18FFFFFF), Offset(c.x, c.y - R), Offset(c.x, c.y + R))
        if (active) {
            for (k in 0..2) {
                val p = (ring + k / 3f) % 1f
                drawCircle(Neo.Cyan.copy(alpha = (1 - p) * 0.55f), R * p, c, style = Stroke((3 - 2 * p).dp.toPx()))
            }
            rotate(sweep, c) {
                drawCircle(
                    Brush.sweepGradient(listOf(Color.Transparent, Color.Transparent, Neo.Cyan.copy(alpha = 0.05f), Neo.Cyan.copy(alpha = 0.45f)), c),
                    R, c,
                )
                drawLine(Neo.Cyan, c, Offset(c.x + R, c.y), 2.dp.toPx(), StrokeCap.Round)
            }
        }
        // izometrik küp
        val s = R * 0.26f
        val pts = (0 until 6).map { i -> val a = spin * 0.15f + i * 1.0472f - 1.5708f; Offset(c.x + cos(a) * s, c.y + sin(a) * s) }
        val top = Path().apply { moveTo(pts[0].x, pts[0].y); lineTo(pts[1].x, pts[1].y); lineTo(c.x, c.y); lineTo(pts[5].x, pts[5].y); close() }
        val left = Path().apply { moveTo(pts[5].x, pts[5].y); lineTo(c.x, c.y); lineTo(pts[3].x, pts[3].y); lineTo(pts[4].x, pts[4].y); close() }
        val right = Path().apply { moveTo(c.x, c.y); lineTo(pts[1].x, pts[1].y); lineTo(pts[2].x, pts[2].y); lineTo(pts[3].x, pts[3].y); close() }
        drawPath(top, Neo.Cyan.copy(alpha = 0.9f))
        drawPath(left, Neo.Violet.copy(alpha = 0.9f))
        drawPath(right, Neo.Magenta.copy(alpha = 0.85f))
    }
}

/** Bağlantı kurulunca: genişleyen halka + çizilen onay işareti. */
@Composable
fun ConnectedBurst(name: String, onFinished: () -> Unit) {
    val ring = remember { Animatable(0f) }
    val check = remember { Animatable(0f) }
    val textA = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { ring.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        delay(250)
        launch { check.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
        delay(300)
        textA.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        delay(650)
        onFinished()
    }
    Box(Modifier.fillMaxSize().background(Neo.Bg.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(200.dp)) {
                val R = size.minDimension / 2
                val p = ring.value
                drawCircle(Brush.radialGradient(listOf(Neo.Lime.copy(alpha = 0.35f * (1 - p)), Color.Transparent), center, R), R * (0.4f + p * 0.6f) + 1f)
                drawCircle(Neo.Lime.copy(alpha = 1 - p * 0.6f), R * (0.35f + 0.55f * p), style = Stroke((6 - 4 * p).dp.toPx()))
                drawCircle(Neo.Lime, R * 0.35f, style = Stroke(4.dp.toPx()))
                val path = Path().apply {
                    moveTo(center.x - R * 0.16f, center.y + R * 0.01f)
                    lineTo(center.x - R * 0.04f, center.y + R * 0.13f)
                    lineTo(center.x + R * 0.18f, center.y - R * 0.12f)
                }
                val pm = PathMeasure().apply { setPath(path, false) }
                val seg = Path()
                pm.getSegment(0f, pm.length * check.value, seg, true)
                drawPath(seg, Neo.Lime, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round))
            }
            Spacer(Modifier.height(16.dp))
            Column(
                Modifier.graphicsLayer { alpha = textA.value; scaleX = 0.8f + 0.2f * textA.value; scaleY = scaleX }
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GradientText("BAĞLANDI", MaterialTheme.typography.headlineMedium, brush = Brush.linearGradient(listOf(Neo.Lime, Neo.Cyan)))
                Text(name, color = Neo.TextDim, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Kayıtlı küpe otomatik bağlanma ekranı. */
@Composable
fun SplashScreen(state: AppState, onReady: () -> Unit, onFail: () -> Unit) {
    var ok by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val t0 = System.currentTimeMillis()
        val success = state.refresh()
        delay((900 - (System.currentTimeMillis() - t0)).coerceAtLeast(0))
        if (success) ok = true else onFail()
    }
    AuroraBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            GradientText("magicube", MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(28.dp))
            Radar(Modifier.size(240.dp), active = !ok)
            Spacer(Modifier.height(20.dp))
            Text("${state.host ?: ""} adresine bağlanılıyor…", color = Neo.TextDim, textAlign = TextAlign.Center)
        }
        if (ok) ConnectedBurst(state.host ?: "", onReady)
    }
}

@Composable
fun ConnectScreen(state: AppState, onConnected: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateListOf<Pair<String, String>>() }
    var manual by remember { mutableStateOf(state.host ?: "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var connectedTo by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val d = Discovery(ctx) { name, host -> if (found.none { it.second == host }) found.add(name to host) }
        d.start()
        onDispose { d.stop() }
    }

    fun tryConnect(host: String) {
        busy = true; error = null
        scope.launch {
            state.connect(host)
            if (state.refresh()) connectedTo = host else error = state.error
            busy = false
        }
    }

    AuroraBackground {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            GradientText("magicube", MaterialTheme.typography.headlineMedium)
            Text("Aynı Wi-Fi'deki küpünü arıyorum", color = Neo.TextDim)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Radar(Modifier.size(230.dp), active = connectedTo == null) }

            found.forEachIndexed { i, (name, host) ->
                var shown by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(i * 90L); shown = true }
                AnimatedVisibility(shown, enter = fadeIn(tween(400)) + slideInVertically(tween(450)) { it / 2 }) {
                    GlassCard(Modifier.fillMaxWidth().pressable(!busy) { tryConnect(host) }, glow = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).background(Neo.Cyan.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Wifi, null, tint = Neo.Cyan)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleMedium)
                                Text(host, color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, "Bağlan", tint = Neo.Cyan)
                        }
                    }
                }
            }

            GlassCard(Modifier.fillMaxWidth()) {
                SectionTitle("Adresi elle gir")
                OutlinedTextField(
                    value = manual, onValueChange = { manual = it },
                    label = { Text("IP adresi (örn. 192.168.0.21)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Neo.Cyan, unfocusedBorderColor = Color(0x44FFFFFF), cursorColor = Neo.Cyan),
                )
                NeonButton(if (busy) "Bağlanıyor…" else "Bağlan", Modifier.fillMaxWidth(), enabled = !busy && manual.isNotBlank()) { tryConnect(manual) }
                error?.let { Text(it, color = Neo.Red, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) }
            }

            GlassCard(Modifier.fillMaxWidth()) {
                SectionTitle("Küp ilk kez mi kuruluyor?")
                Text("1. Küp Wi-Fi bulamazsa ekranında \"Wi-Fi kurulumu\" yazar ve \"magicube\" ağını açar.", color = Neo.TextDim)
                Text("2. Telefonla \"magicube\" ağına bağlan; sayfa açılmazsa 192.168.4.1 adresine git.", color = Neo.TextDim)
                Text("3. Ev Wi-Fi'ni seç, şifreni gir. Sonra telefonu ev Wi-Fi'ne bağlayıp buraya dön.", color = Neo.TextDim)
            }
        }
        connectedTo?.let { ConnectedBurst(it, onConnected) }
    }
}
