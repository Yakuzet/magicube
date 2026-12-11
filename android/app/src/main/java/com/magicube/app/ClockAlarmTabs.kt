package com.magicube.app

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.roundToInt

private val fieldColors @Composable get() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Neo.Cyan, unfocusedBorderColor = Color(0x44FFFFFF), cursorColor = Neo.Cyan,
)

// ───────────────────────── Saat sekmesi ─────────────────────────

@Composable
fun ClockTab(state: AppState, s: CubeSettings) {
    // önizleme: saati parmakla sürükleyerek konumla
    var dx by remember { mutableStateOf(0f) }
    var dy by remember { mutableStateOf(0f) }
    val shown = s.copy(posX = (s.posX + dx).roundToInt().coerceIn(-40, 40), posY = (s.posY + dy).roundToInt().coerceIn(-40, 40))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CubeFrame(Modifier.fillMaxWidth(0.78f)) {
            CubePreview(
                shown, currentBg(state), Modifier.fillMaxSize(),
                onDrag = { x, y -> dx += x; dy += y },
                onDragEnd = {
                    val nx = shown.posX; val ny = shown.posY
                    dx = 0f; dy = 0f
                    state.edit { it.copy(posX = nx, posY = ny) }
                },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Saati önizlemede sürükleyerek taşı", Modifier.weight(1f), color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
        if (s.posX != 0 || s.posY != 0) {
            NeonButton("Ortala", icon = Icons.Default.CenterFocusStrong, subtle = true) { state.edit { it.copy(posX = 0, posY = 0) } }
        }
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Stil")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            STYLE_NAMES.forEachIndexed { i, name ->
                val on = s.clockStyle == i
                val border by animateColorAsState(if (on) Neo.Cyan else Color(0x22FFFFFF), tween(250), label = "b")
                Column(
                    Modifier
                        .width(104.dp)
                        .semantics { selected = on; contentDescription = "$name stili" }
                        .pressable(role = Role.RadioButton) { state.edit { it.copy(clockStyle = i) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(104.dp).clip(RoundedCornerShape(18.dp))
                            .border(if (on) 3.dp else 1.dp, border, RoundedCornerShape(18.dp)),
                    ) {
                        CubePreview(s.copy(clockStyle = i, posX = 0, posY = 0, text = ""), null, Modifier.fillMaxSize(), live = false)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(name, color = if (on) Neo.Cyan else Neo.Text, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        NeonSwitchRow("Saati göster", s.showClock) { v -> state.edit { it.copy(showClock = v) } }
        NeonSwitchRow("24 saat", s.h24) { v -> state.edit { it.copy(h24 = v) } }
        if (s.clockStyle != 3 && s.clockStyle != 4) {
            NeonSwitchRow("Saniyeyi göster", s.showSec, "Saat 12:34:56 biçiminde") { v -> state.edit { it.copy(showSec = v) } }
            NeonSwitchRow("İki nokta yanıp sönsün", s.blink) { v -> state.edit { it.copy(blink = v) } }
        }
        if (s.clockStyle == 3) NeonSwitchRow("Saniye ibresi", s.seconds) { v -> state.edit { it.copy(seconds = v) } }
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Renk ve efekt")
        PillChoice(listOf(0 to "Düz", 1 to "Gökkuşağı", 2 to "Neon"), s.colorMode, { v -> state.edit { it.copy(colorMode = v) } })
        Text("Saat rengi", color = Neo.TextDim)
        ColorSwatches(s.clockColor, "Saat rengi") { c -> state.edit { it.copy(clockColor = c) } }
        Text("Tarih rengi", color = Neo.TextDim)
        ColorSwatches(s.dateColor, "Tarih rengi") { c -> state.edit { it.copy(dateColor = c) } }
        NeonSlider("Saydamlık", "${s.clockAlpha}%", s.clockAlpha.toFloat(), 10f..100f) { v -> state.edit { it.copy(clockAlpha = v.toInt()) } }
        NeonSwitchRow("Gölge", s.shadow) { v -> state.edit { it.copy(shadow = v) } }
        Text("Dakika geçişi", color = Neo.TextDim)
        PillChoice(listOf(0 to "Yok", 1 to "Kayma", 2 to "Glitch"), s.clockAnim, { v -> state.edit { it.copy(clockAnim = v) } })
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Ekrana yazı")
        var text by remember(s.text) { mutableStateOf(s.text) }
        OutlinedTextField(
            value = text,
            onValueChange = { v ->
                text = v.take(40)
                state.edit { it.copy(text = toCubeAscii(text)) }
            },
            label = { Text("Yazı (en çok 40 harf)") },
            supportingText = { Text("Türkçe harfler küpte ç→c, ş→s gibi gösterilir · ${text.length}/40") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors,
        )
        PillChoice(listOf(0 to "Üstte", 1 to "Altta"), s.textPos, { v -> state.edit { it.copy(textPos = v) } })
        ColorSwatches(s.textColor, "Yazı rengi") { c -> state.edit { it.copy(textColor = c) } }
    }
}

// ───────────────────────── Alarm sekmesi ─────────────────────────

/** Pazartesiden başlayarak: (gösterim, bit). bit0 = Pazar. */
private val DAYS = listOf("Pt" to 1, "Sa" to 2, "Ça" to 3, "Pe" to 4, "Cu" to 5, "Ct" to 6, "Pz" to 0)
private val DAY_FULL = mapOf(0 to "Pazar", 1 to "Pazartesi", 2 to "Salı", 3 to "Çarşamba", 4 to "Perşembe", 5 to "Cuma", 6 to "Cumartesi")

private fun daysText(d: Int) = when (d) {
    0 -> "Bir kez"
    0x7F -> "Her gün"
    0x3E -> "Hafta içi"
    0x41 -> "Hafta sonu"
    else -> DAYS.filter { d and (1 shl it.second) != 0 }.joinToString(" ") { it.first }
}

/** Bir sonraki çalmaya kalan süre (dakika), kapalıysa null. */
private fun minutesUntil(a: Alarm): Int? {
    if (!a.on) return null
    val c = Calendar.getInstance()
    val nowMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    val dow = c.get(Calendar.DAY_OF_WEEK) - 1
    for (k in 0..7) {
        val day = (dow + k) % 7
        val diff = k * 1440 + a.h * 60 + a.m - nowMin
        if (diff <= 0) continue
        if (a.days == 0 || a.days and (1 shl day) != 0) return diff
    }
    return null
}

@Composable
fun AlarmTab(state: AppState, s: CubeSettings) {
    val ctx = LocalContext.current
    fun update(i: Int, f: (Alarm) -> Alarm) = state.edit { st -> st.copy(alarms = st.alarms.toMutableList().also { it[i] = f(it[i]) }) }

    val next = s.alarms.mapNotNull { minutesUntil(it) }.minOrNull()
    GlassCard(Modifier.fillMaxWidth(), glow = true) {
        SectionTitle("Sıradaki alarm")
        Text(
            if (next == null) "Kurulu alarm yok" else "${next / 60} sa ${next % 60} dk sonra",
            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = Neo.Mono),
        )
    }

    s.alarms.forEachIndexed { i, a ->
        val alpha = if (a.on) 1f else 0.55f
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "%02d:%02d".format(a.h, a.m),
                    Modifier
                        .weight(1f)
                        .semantics { contentDescription = "Alarm saati %02d:%02d, değiştirmek için dokun".format(a.h, a.m) }
                        .pressable {
                            TimePickerDialog(ctx, { _, h, m -> update(i) { it.copy(h = h, m = m) } }, a.h, a.m, true).show()
                        },
                    style = MaterialTheme.typography.displayLarge.copy(color = Neo.Text.copy(alpha = alpha), fontSize = 52.sp),
                )
                Switch(
                    checked = a.on, onCheckedChange = { v -> update(i) { it.copy(on = v) } },
                    modifier = Modifier.semantics { contentDescription = "Alarm açık" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF041418), checkedTrackColor = Neo.Cyan,
                        uncheckedThumbColor = Neo.TextDim, uncheckedTrackColor = Color(0x22FFFFFF), uncheckedBorderColor = Color(0x44FFFFFF),
                    ),
                )
            }
            Text(daysText(a.days) + (minutesUntil(a)?.let { " · ${it / 60} sa ${it % 60} dk sonra" } ?: ""), color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DAYS.forEach { (lbl, bit) ->
                    val on = a.days and (1 shl bit) != 0
                    val bg by animateColorAsState(if (on) Neo.Violet else Color(0x18FFFFFF), tween(220), label = "d")
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .semantics { selected = on; contentDescription = DAY_FULL[bit] ?: lbl; stateDescription = if (on) "seçili" else "seçili değil" }
                            .pressable(role = Role.Checkbox) { update(i) { it.copy(days = it.days xor (1 shl bit)) } }
                            .clip(CircleShape)
                            .background(bg),
                        contentAlignment = Alignment.Center,
                    ) { Text(lbl, color = if (on) Color.White else Neo.TextDim, style = MaterialTheme.typography.labelLarge) }
                }
            }
            var label by remember(a.label) { mutableStateOf(a.label) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { v -> label = v.take(20); update(i) { it.copy(label = toCubeAscii(label).take(20)) } },
                    label = { Text("Ekranda yazacak not") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = fieldColors,
                )
                IconButton(onClick = {
                    state.edit { st -> st.copy(alarms = st.alarms.toMutableList().also { it.removeAt(i) }) }
                }) { Icon(Icons.Default.Delete, "Alarmı sil", tint = Neo.Red) }
            }
        }
    }

    if (s.alarms.size < 10) {
        NeonButton("Alarm ekle", Modifier.fillMaxWidth(), icon = Icons.Default.Add) {
            val c = Calendar.getInstance()
            TimePickerDialog(ctx, { _, h, m ->
                state.edit { st -> st.copy(alarms = st.alarms + Alarm(h = h, m = m, days = 0, on = true)) }
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
        }
    } else {
        Text("En çok 10 alarm kurulabilir.", color = Neo.TextDim)
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Çalma görünümü")
        FlashPreview(s)
        NeonSlider(
            "Yanıp sönme hızı", "${s.alarmFlashMs} ms",
            s.alarmFlashMs.toFloat(), 60f..2000f,
        ) { v -> state.edit { it.copy(alarmFlashMs = (v / 10).toInt() * 10) } }
        NeonSlider(
            "Çalma süresi", if (s.alarmDur >= 60) "${s.alarmDur / 60} dk ${s.alarmDur % 60} sn" else "${s.alarmDur} sn",
            s.alarmDur.toFloat(), 5f..600f,
        ) { v -> state.edit { it.copy(alarmDur = (v / 5).toInt() * 5) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeonButton("Dene", Modifier.weight(1f), icon = Icons.Default.NotificationsActive) {
                state.fire { alarmTest("TEST"); state.refresh() }
            }
            NeonButton("Sustur", Modifier.weight(1f), icon = Icons.Default.NotificationsOff, subtle = true) {
                state.fire { alarmStop(); state.refresh() }
            }
        }
    }
}

/** Küpte alarm çalınca nasıl görüneceği: beyaz/siyah zemin, saat ters renkte. */
@Composable
private fun FlashPreview(s: CubeSettings) {
    var white by remember { mutableStateOf(true) }
    LaunchedEffect(s.alarmFlashMs) { while (true) { delay(s.alarmFlashMs.toLong().coerceAtLeast(60)); white = !white } }
    val c = Calendar.getInstance()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(84.dp).clip(RoundedCornerShape(14.dp)).background(if (white) Color.White else Color.Black)
                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(14.dp))
                .semantics { contentDescription = "Alarm yanıp sönme önizlemesi" },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "%02d:%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)),
                color = if (white) Color.Black else Color.White,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = Neo.Mono, fontWeight = FontWeight.Black),
            )
        }
        Spacer(Modifier.width(14.dp))
        Text("Alarm çalınca ekran beyaz-siyah yanıp söner, saat zeminin tersi renkte görünür.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
    }
}
