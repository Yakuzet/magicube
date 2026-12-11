package com.magicube.app

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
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

private fun moved(b: CubeSettings, el: Int, dx: Int, dy: Int): CubeSettings = when (el) {
    EL_CLOCK -> b.copy(posX = (b.posX + dx).coerceIn(-120, 120), posY = (b.posY + dy).coerceIn(-100, 140))
    EL_DATE -> b.copy(dateX = (b.dateX + dx).coerceIn(0, 240), dateY = (b.dateY + dy).coerceIn(0, 240))
    else -> b.copy(textX = (b.textX + dx).coerceIn(0, 240), textY = (b.textY + dy).coerceIn(0, 240))
}

private fun resetPos(b: CubeSettings, el: Int): CubeSettings = when (el) {
    EL_CLOCK -> b.copy(posX = 0, posY = 0)
    EL_DATE -> b.copy(dateX = 120, dateY = 172)
    else -> b.copy(textX = 120, textY = 18)
}

private val SIZE_NAMES = listOf(1 to "Küçük", 2 to "Orta", 3 to "Büyük", 4 to "Dev")
private val FONT_NAMES = listOf(0 to "Modern", 1 to "Retro")
private val MODE_NAMES = listOf(0 to "Düz", 1 to "Gökkuşağı", 2 to "Neon")

/** Renk, efekt ve saydamlık: her öğe için ayrı. */
@Composable
private fun LookControls(name: String, mode: Int, color: String, alpha: Int, onMode: (Int) -> Unit, onColor: (String) -> Unit, onAlpha: (Int) -> Unit) {
    Text("Efekt", color = Neo.TextDim)
    PillChoice(MODE_NAMES, mode, onMode)
    Text("Renk", color = Neo.TextDim)
    ColorSwatches(color, "$name rengi", onColor)
    NeonSlider("Saydamlık", "$alpha%", alpha.toFloat(), 10f..100f) { onAlpha(it.toInt()) }
}

@Composable
fun ClockTab(state: AppState, s: CubeSettings) {
    var el by rememberSaveable { mutableIntStateOf(EL_CLOCK) }
    var dragEl by remember { mutableIntStateOf(-1) }
    var dx by remember { mutableFloatStateOf(0f) }
    var dy by remember { mutableFloatStateOf(0f) }
    val shown = if (dragEl >= 0) moved(s, dragEl, dx.roundToInt(), dy.roundToInt()) else s

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CubeFrame(Modifier.fillMaxWidth(0.82f)) {
            CubePreview(
                shown, currentBg(state), Modifier.fillMaxSize(),
                selected = el,
                onSelect = { el = it },
                onDrag = { e, x, y -> if (dragEl != e) { dragEl = e; dx = 0f; dy = 0f }; dx += x; dy += y },
                onDragEnd = {
                    val e = dragEl; val ix = dx.roundToInt(); val iy = dy.roundToInt()
                    dragEl = -1; dx = 0f; dy = 0f
                    if (e >= 0) state.edit { moved(it, e, ix, iy) }
                },
            )
        }
    }
    Text("Öğeye dokunup sürükle: saat, tarih ve yazı ayrı ayrı taşınır.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)

    Row(verticalAlignment = Alignment.CenterVertically) {
        PillChoice(ELEMENT_NAMES.indices.map { it to ELEMENT_NAMES[it] }, el, { el = it }, Modifier.weight(1f))
        IconButton(onClick = { state.edit { resetPos(it, el) } }) {
            Icon(Icons.Default.CenterFocusStrong, "${ELEMENT_NAMES[el]} konumunu sıfırla", tint = Neo.Cyan)
        }
    }

    AnimatedContent(
        targetState = el,
        transitionSpec = { (fadeIn(tween(250)) + slideInVertically(tween(300)) { it / 12 }) togetherWith fadeOut(tween(150)) },
        label = "el",
    ) { e ->
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (e) {
                EL_CLOCK -> ClockControls(state, s)
                EL_DATE -> DateControls(state, s)
                else -> TextControls(state, s)
            }
        }
    }
}

@Composable
private fun ClockControls(state: AppState, s: CubeSettings) {
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Saat · stil")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            STYLE_NAMES.forEachIndexed { i, name ->
                val on = s.clockStyle == i
                val border by animateColorAsState(if (on) Neo.Cyan else Color(0x22FFFFFF), tween(250), label = "b")
                Column(
                    Modifier
                        .width(96.dp)
                        .semantics { selected = on; contentDescription = "$name stili" }
                        .pressable(role = Role.RadioButton) { state.edit { it.copy(clockStyle = i) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(96.dp).clip(RoundedCornerShape(18.dp)).border(if (on) 3.dp else 1.dp, border, RoundedCornerShape(18.dp))) {
                        CubePreview(s.copy(clockStyle = i, posX = 0, posY = 0, clockSize = 100, text = "", dateOn = false), null, Modifier.fillMaxSize(), live = false)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(name, color = if (on) Neo.Cyan else Neo.Text, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        NeonSlider("Boyut", "${s.clockSize}%", s.clockSize.toFloat(), 50f..150f) { v -> state.edit { it.copy(clockSize = (v / 5).roundToInt() * 5) } }
        if (s.clockStyle == 0 || s.clockStyle == 4) Text("Klasik stilde boyut hazır yazı tiplerine göre kademeli değişir.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
        if (s.clockStyle == 3 && s.clockSize > 120) Text("Analog saat en çok %120 büyür.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
        if (s.clockStyle == 5 && s.clockSize > 100) Text("Radar saat en çok %100 büyür.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
        NeonSwitchRow("Saati göster", s.showClock) { v -> state.edit { it.copy(showClock = v) } }
        NeonSwitchRow("24 saat", s.h24) { v -> state.edit { it.copy(h24 = v) } }
        if (s.clockStyle != 3 && s.clockStyle != 4 && s.clockStyle != 5) {
            NeonSwitchRow("Saniyeyi göster", s.showSec, "Saat 12:34:56 biçiminde") { v -> state.edit { it.copy(showSec = v) } }
            NeonSwitchRow("İki nokta yanıp sönsün", s.blink) { v -> state.edit { it.copy(blink = v) } }
        }
        if (s.clockStyle == 3) NeonSwitchRow("Saniye ibresi", s.seconds) { v -> state.edit { it.copy(seconds = v) } }
        if (s.clockStyle != 3 && s.clockStyle != 5) {
            Text("Dakika geçişi", color = Neo.TextDim)
            PillChoice(listOf(0 to "Yok", 1 to "Kayma", 2 to "Glitch"), s.clockAnim, { v -> state.edit { it.copy(clockAnim = v) } })
        }
    }
    if (s.clockStyle == 5) GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Radar · renkler")
        Text("Efekt Düz iken halkalar bu renklerle çizilir; ortadaki rakamlar saat rengini kullanır.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
        Text("Dış halka (saat)", color = Neo.TextDim)
        ColorSwatches(s.radarH, "Saat halkası rengi") { c -> state.edit { it.copy(radarH = c) } }
        Text("İç halka (dakika)", color = Neo.TextDim)
        ColorSwatches(s.radarM, "Dakika halkası rengi") { c -> state.edit { it.copy(radarM = c) } }
        Text("Işın ve çentikler (saniye)", color = Neo.TextDim)
        ColorSwatches(s.radarT, "Işın rengi") { c -> state.edit { it.copy(radarT = c) } }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Saat · görünüm")
        LookControls("Saat", s.colorMode, s.clockColor, s.clockAlpha,
            { v -> state.edit { it.copy(colorMode = v) } }, { c -> state.edit { it.copy(clockColor = c) } }, { v -> state.edit { it.copy(clockAlpha = v) } })
        NeonSwitchRow("Gölge", s.shadow, "Saat, tarih ve yazının hepsine uygulanır") { v -> state.edit { it.copy(shadow = v) } }
    }
}

@Composable
private fun DateControls(state: AppState, s: CubeSettings) {
    val cal = remember { Calendar.getInstance() }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Tarih · stil")
        NeonSwitchRow("Tarihi göster", s.dateOn) { v -> state.edit { it.copy(dateOn = v) } }
        Text("Biçim", color = Neo.TextDim)
        PillChoice((0..4).map { it to formatDate(it, cal) }, s.dateFmt, { v -> state.edit { it.copy(dateFmt = v) } })
        Text("Yazı tipi", color = Neo.TextDim)
        PillChoice(FONT_NAMES, s.dateFont, { v -> state.edit { it.copy(dateFont = v) } })
        Text("Boyut", color = Neo.TextDim)
        PillChoice(SIZE_NAMES, s.dateSize, { v -> state.edit { it.copy(dateSize = v) } })
    }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Tarih · görünüm")
        LookControls("Tarih", s.dateMode, s.dateColor, s.dateAlpha,
            { v -> state.edit { it.copy(dateMode = v) } }, { c -> state.edit { it.copy(dateColor = c) } }, { v -> state.edit { it.copy(dateAlpha = v) } })
    }
}

@Composable
private fun TextControls(state: AppState, s: CubeSettings) {
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Yazı · içerik")
        var text by remember { mutableStateOf(s.text) }
        OutlinedTextField(
            value = text,
            onValueChange = { v ->
                text = v.take(40)
                val t = toCubeAscii(text)
                state.edit { it.copy(text = t) }
            },
            label = { Text("Yazı (en çok 40 harf)") },
            supportingText = { Text("Türkçe harfler küpte ç→c, ş→s gibi gösterilir · ${text.length}/40") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors,
        )
        Text("Yazı tipi", color = Neo.TextDim)
        PillChoice(FONT_NAMES, s.textFont, { v -> state.edit { it.copy(textFont = v) } })
        Text("Boyut", color = Neo.TextDim)
        PillChoice(SIZE_NAMES, s.textSize, { v -> state.edit { it.copy(textSize = v) } })
        Text("Sığmayan yazı küpte otomatik küçülür.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
    }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Yazı · görünüm")
        LookControls("Yazı", s.textMode, s.textColor, s.textAlpha,
            { v -> state.edit { it.copy(textMode = v) } }, { c -> state.edit { it.copy(textColor = c) } }, { v -> state.edit { it.copy(textAlpha = v) } })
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
