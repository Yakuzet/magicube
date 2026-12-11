package com.magicube.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** magicube'un kendi görünümü: gece mavisi zemin, neon camgöbeği/eflatun vurgular, cam kartlar. */
object Neo {
    val Bg = Color(0xFF06060E)
    val Bg2 = Color(0xFF0D0A1E)
    val Surface = Color(0xFF151230)
    val Cyan = Color(0xFF3DF5FF)
    val Magenta = Color(0xFFFF3DCB)
    val Violet = Color(0xFF8B5CFF)
    val Lime = Color(0xFF8CFF6B)
    val Amber = Color(0xFFFFC24D)
    val Red = Color(0xFFFF5470)
    val Text = Color(0xFFF2F4FF)
    val TextDim = Color(0xFFB4B8D6)
    val Glass = Color(0x14FFFFFF)
    val GlassStrong = Color(0x24FFFFFF)
    val Accent = Brush.linearGradient(listOf(Cyan, Violet, Magenta))
    val AccentSoft = Brush.linearGradient(listOf(Cyan.copy(alpha = 0.55f), Violet.copy(alpha = 0.4f), Magenta.copy(alpha = 0.55f)))
    val Mono = FontFamily.Monospace
}

private val NeoTypography = Typography(
    displayLarge = TextStyle(fontFamily = Neo.Mono, fontWeight = FontWeight.Black, fontSize = 56.sp, letterSpacing = (-2).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Black, fontSize = 28.sp, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 0.2.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.2.sp),
)

@Composable
fun MagicubeTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Neo.Cyan, onPrimary = Color(0xFF00161A),
        secondary = Neo.Magenta, tertiary = Neo.Violet,
        background = Neo.Bg, onBackground = Neo.Text,
        surface = Neo.Surface, onSurface = Neo.Text,
        surfaceVariant = Color(0xFF1E1A3D), onSurfaceVariant = Neo.TextDim,
        surfaceContainerHigh = Color(0xFF1C1838), surfaceContainer = Neo.Surface,
        outline = Color(0x55FFFFFF), error = Neo.Red,
    )
    MaterialTheme(colorScheme = scheme, typography = NeoTypography, content = content)
}

/** Yavaşça süzülen renk bulutları + ince ızgara. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "aurora")
    val a by t.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(26000, easing = LinearEasing)), label = "a")
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Neo.Bg2, Neo.Bg)))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            fun blob(cx: Float, cy: Float, r: Float, c: Color) =
                drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
            blob(w * (0.2f + 0.15f * sin(a)), h * (0.15f + 0.08f * cos(a * 1.3f)), w * 0.75f, Neo.Violet.copy(alpha = 0.28f))
            blob(w * (0.85f + 0.1f * cos(a * 0.8f)), h * (0.45f + 0.12f * sin(a * 0.7f)), w * 0.7f, Neo.Magenta.copy(alpha = 0.16f))
            blob(w * (0.4f + 0.2f * sin(a * 0.6f + 1)), h * (0.9f + 0.05f * cos(a)), w * 0.8f, Neo.Cyan.copy(alpha = 0.14f))
            val step = 44.dp.toPx()
            var y = 0f
            while (y < h) { drawLine(Color(0x08FFFFFF), Offset(0f, y), Offset(w, y), 1f); y += step }
            var x = 0f
            while (x < w) { drawLine(Color(0x08FFFFFF), Offset(x, 0f), Offset(x, h), 1f); x += step }
        }
        content()
    }
}

/** Basınca hafifçe küçülen yaylı tıklama. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 600f), label = "press")
    return this.scale(s).clickable(src, null, enabled = enabled, role = role, onClick = onClick)
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, glow: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (glow) Brush.linearGradient(listOf(Color(0x2A3DF5FF), Color(0x168B5CFF), Color(0x22FF3DCB))) else Brush.linearGradient(listOf(Neo.GlassStrong, Neo.Glass)))
            .border(1.dp, Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x10FFFFFF), Color(0x40FFFFFF))), shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, style = MaterialTheme.typography.labelSmall, color = Neo.Cyan.copy(alpha = 0.9f))
}

@Composable
fun GradientText(text: String, style: TextStyle, modifier: Modifier = Modifier, brush: Brush = Neo.Accent) {
    Text(text, modifier, style = style.copy(brush = brush))
}

@Composable
fun NeonButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    subtle: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .defaultMinSize(minHeight = 52.dp)
            .pressable(enabled, onClick = onClick)
            .clip(shape)
            .background(if (!enabled) Brush.linearGradient(listOf(Color(0x22FFFFFF), Color(0x22FFFFFF))) else if (subtle) Brush.linearGradient(listOf(Neo.GlassStrong, Neo.Glass)) else Neo.Accent)
            .border(1.dp, if (subtle) Color(0x40FFFFFF) else Color(0x00000000), shape)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val fg = if (!enabled) Neo.TextDim else if (subtle) Neo.Text else Color(0xFF0B0620)
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

/** Animasyonlu seçim hapları. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> PillChoice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, label) ->
            val on = v == selected
            val bg by animateColorAsState(if (on) Neo.Cyan else Neo.Glass, tween(260), label = "pill")
            val fg by animateColorAsState(if (on) Color(0xFF041418) else Neo.Text, tween(260), label = "pillfg")
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .semantics { this.selected = on }
                    .pressable(role = Role.RadioButton) { onSelect(v) }
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .border(1.dp, if (on) Color.Transparent else Color(0x33FFFFFF), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = fg, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
fun NeonSwitchRow(label: String, value: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(value, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = Neo.Text)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = Neo.TextDim)
        }
        Switch(
            checked = value, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF041418), checkedTrackColor = Neo.Cyan,
                uncheckedThumbColor = Neo.TextDim, uncheckedTrackColor = Color(0x22FFFFFF), uncheckedBorderColor = Color(0x44FFFFFF),
            ),
        )
    }
}

@Composable
fun NeonSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onFinished: (() -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Neo.Text)
            Text(valueText, style = MaterialTheme.typography.titleSmall.copy(fontFamily = Neo.Mono), color = Neo.Cyan)
        }
        Slider(
            value = value, onValueChange = onChange, valueRange = range, steps = steps,
            onValueChangeFinished = onFinished,
            modifier = Modifier.semantics { contentDescription = label; stateDescription = valueText },
            colors = SliderDefaults.colors(
                thumbColor = Neo.Text, activeTrackColor = Neo.Cyan, inactiveTrackColor = Color(0x26FFFFFF),
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

val SWATCHES = listOf("#FFFFFF", "#3DF5FF", "#8CFF6B", "#FFC24D", "#FF7A45", "#FF3DCB", "#8B5CFF", "#000000")

fun parseColor(hex: String): Int =
    runCatching { (0xFF000000 or hex.removePrefix("#").toLong(16)).toInt() }.getOrDefault(-1)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorSwatches(value: String, label: String, onChange: (String) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val custom = SWATCHES.none { it.equals(value, ignoreCase = true) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SWATCHES.forEach { hex ->
            val on = hex.equals(value, ignoreCase = true)
            val ring by animateFloatAsState(if (on) 1f else 0f, tween(220, easing = FastOutSlowInEasing), label = "ring")
            Box(
                Modifier
                    .size(46.dp)
                    .semantics { contentDescription = "$label $hex"; selected = on }
                    .pressable(role = Role.RadioButton) { onChange(hex) }
                    .border((1 + 2 * ring).dp, if (on) Neo.Cyan else Color(0x44FFFFFF), CircleShape)
                    .padding((3 + 3 * ring).dp)
                    .background(Color(parseColor(hex)), CircleShape),
            )
        }
        // özel renk: gökkuşağı halka, içinde seçili özel renk
        Box(
            Modifier
                .size(46.dp)
                .semantics { contentDescription = "$label: özel renk seç"; selected = custom }
                .pressable { picking = true }
                .border(if (custom) 3.dp else 2.dp, Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)), CircleShape)
                .padding(if (custom) 6.dp else 5.dp)
                .background(if (custom) Color(parseColor(value)) else Neo.Glass, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (!custom) Text("+", color = Neo.Text, style = MaterialTheme.typography.titleLarge) }
    }
    if (picking) ColorPickerDialog(value, label, onDismiss = { picking = false }) { picking = false; onChange(it) }
}

/** Ton, doygunluk ve parlaklıkla ya da onaltılık kodla renk seçimi. */
@Composable
fun ColorPickerDialog(initial: String, title: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(parseColor(initial), it) }
    }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    val cur = Color.hsv(h, sat, v)
    val hex = "#%06X".format(0xFFFFFF and cur.toArgb())
    var text by remember { mutableStateOf(hex) }
    LaunchedEffect(hex) { if (!text.equals(hex, ignoreCase = true)) text = hex }

    @Composable
    fun gradSlider(name: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, track: Brush, onValue: (Float) -> Unit) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), color = Neo.Text)
                Text(valueText, color = Neo.Cyan, style = MaterialTheme.typography.titleSmall.copy(fontFamily = Neo.Mono))
            }
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(track))
                Slider(
                    value = value, onValueChange = onValue, valueRange = range,
                    modifier = Modifier.semantics { contentDescription = name; stateDescription = valueText },
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Neo.Surface,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(cur).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(16.dp)))
                gradSlider("Ton", "${h.toInt()}°", h, 0f..360f, Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }.let { it.dropLast(1) + Color.hsv(0f, 1f, 1f) })) { h = it }
                gradSlider("Doygunluk", "${(sat * 100).toInt()}%", sat, 0f..1f, Brush.horizontalGradient(listOf(Color.hsv(h, 0f, v), Color.hsv(h, 1f, v)))) { sat = it }
                gradSlider("Parlaklık", "${(v * 100).toInt()}%", v, 0f..1f, Brush.horizontalGradient(listOf(Color.Black, Color.hsv(h, sat, 1f)))) { v = it }
                OutlinedTextField(
                    value = text,
                    onValueChange = { t ->
                        text = t.uppercase().take(7)
                        val c = parseColor(if (text.startsWith("#")) text else "#$text")
                        if (Regex("#?[0-9A-F]{6}").matches(text) && c != -1) {
                            val out = FloatArray(3); android.graphics.Color.colorToHSV(c, out)
                            h = out[0]; sat = out[1]; v = out[2]
                        }
                    },
                    label = { Text("Renk kodu") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Neo.Cyan, unfocusedBorderColor = Color(0x44FFFFFF), cursorColor = Neo.Cyan),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPick(hex) }) { Text("Seç", color = Neo.Cyan) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç", color = Neo.Text) } },
    )
}

fun formatBytes(b: Long): String = when {
    b >= 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
    b >= 1024 -> "${b / 1024} KB"
    else -> "$b B"
}

/** Türkçe harfleri küpün yazı tipinde olanlarla değiştirir. */
fun toCubeAscii(s: String): String {
    val map = mapOf('ç' to 'c', 'Ç' to 'C', 'ğ' to 'g', 'Ğ' to 'G', 'ı' to 'i', 'İ' to 'I', 'ö' to 'o', 'Ö' to 'O', 'ş' to 's', 'Ş' to 'S', 'ü' to 'u', 'Ü' to 'U')
    return s.map { map[it] ?: it }.filter { it.code in 32..126 }.joinToString("").take(40)
}
