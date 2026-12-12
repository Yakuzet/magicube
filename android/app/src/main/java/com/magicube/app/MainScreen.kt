package com.magicube.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class Tab(val title: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("Ana", Icons.Default.Home),
    Tab("Ekran", Icons.Default.Wallpaper),
    Tab("Saat", Icons.Default.Schedule),
    Tab("Alarm", Icons.Default.Alarm),
    Tab("Cihaz", Icons.Default.Memory),
)

@Composable
fun MainScreen(
    state: AppState,
    onChangeCube: () -> Unit,
    onPickImage: (Uri) -> Unit,
    onPickVideo: (Uri, Boolean) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // küp durumunu (alarm çalıyor mu vb.) arada bir tazele
    LaunchedEffect(state.host) {
        while (true) {
            if (!state.saving) state.refresh()
            delay(4000)
        }
    }

    AuroraBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header(state, onChangeCube)
            RingingBanner(state)
            Box(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(380, easing = FastOutSlowInEasing)) { it / 4 * dir } + fadeIn(tween(300))) togetherWith
                            (slideOutHorizontally(tween(300)) { -it / 4 * dir } + fadeOut(tween(200)))
                    },
                    label = "tab",
                ) { t ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val s = state.settings
                        if (s == null) {
                            Text(state.error ?: "Yükleniyor…", color = Neo.TextDim, modifier = Modifier.padding(top = 40.dp))
                        } else when (t) {
                            0 -> HomeTab(state, s) { tab = it }
                            1 -> ScreenTab(state, s, onPickImage, onPickVideo)
                            2 -> ClockTab(state, s)
                            3 -> AlarmTab(state, s)
                            else -> DeviceTab(state, s, onChangeCube)
                        }
                    }
                }
            }
            BottomNav(tab) { tab = it }
        }
    }
}

@Composable
private fun Header(state: AppState, onChangeCube: () -> Unit) {
    val ok = state.error == null && state.info != null
    val t = rememberInfiniteTransition(label = "dot")
    val pulse by t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "p")
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            GradientText("magicube", MaterialTheme.typography.headlineMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).graphicsLayer { alpha = if (ok) pulse else 1f }.background(if (ok) Neo.Lime else Neo.Red, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (ok) "Bağlı · ${state.host}" else "Bağlantı yok · ${state.host ?: ""}",
                    color = Neo.TextDim, style = MaterialTheme.typography.bodySmall,
                )
                AnimatedVisibility(state.saving, enter = fadeIn(), exit = fadeOut()) {
                    Text("  · kaydediliyor", color = Neo.Cyan, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!ok) TextButton(onClick = onChangeCube) { Text("Küp seç", color = Neo.Cyan) }
    }
}

@Composable
private fun RingingBanner(state: AppState) {
    val ringing = state.info?.ringing == true
    val t = rememberInfiniteTransition(label = "ring")
    val flash by t.animateFloat(0f, 1f, infiniteRepeatable(tween(state.settings?.alarmFlashMs ?: 250, easing = LinearEasing), RepeatMode.Reverse), label = "f")
    AnimatedVisibility(ringing, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Row(
            Modifier
                .padding(horizontal = 18.dp, vertical = 4.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFFFFFFFF).copy(alpha = 0.15f + 0.75f * flash))
                .semantics { liveRegion = LiveRegionMode.Assertive }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Alarm, null, tint = if (flash > 0.5f) Color.Black else Color.White)
            Spacer(Modifier.width(10.dp))
            Text("Alarm çalıyor", Modifier.weight(1f), color = if (flash > 0.5f) Color.Black else Color.White, style = MaterialTheme.typography.titleMedium)
            NeonButton("Sustur", icon = Icons.Default.NotificationsOff) {
                state.fire { alarmStop() }
                state.info = state.info?.copy(ringing = false)
            }
        }
    }
}

@Composable
private fun BottomNav(selected: Int, onSelect: (Int) -> Unit) {
    Box(
        Modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(Color(0xCC120F28))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(34.dp)),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
            val w = maxWidth / TABS.size
            val x by animateDpAsState(w * selected, spring(dampingRatio = 0.72f, stiffness = 380f), label = "pill")
            Box(Modifier.offset(x = x).width(w).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(Neo.AccentSoft))
            Row(Modifier.fillMaxSize()) {
                TABS.forEachIndexed { i, t ->
                    val on = i == selected
                    val c by animateColorAsState(if (on) Color.White else Neo.TextDim, tween(250), label = "c")
                    val sc by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "s")
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics { this.selected = on }
                            .pressable(role = Role.Tab) { onSelect(i) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(t.icon, null, tint = c, modifier = Modifier.size(22.dp).graphicsLayer { scaleX = sc; scaleY = sc })
                        Text(t.title, color = c, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/** Küpte gösterilen arka planın küçük resmi (JPG ise). */
@Composable
fun currentBg(state: AppState): ImageBitmap? {
    val cur = state.info?.current ?: return null
    return state.thumbs[cur]
}

@Composable
private fun rememberThumb(state: AppState, file: CubeFile): ImageBitmap? {
    val cached = state.thumbs[file.name]
    LaunchedEffect(file.name, file.size) {
        if (cached == null && !file.isGif) {
            val api = state.api ?: return@LaunchedEffect
            val b = withContext(Dispatchers.IO) {
                runCatching { ImageTools.decodeThumb(api.download(file.name))?.asImageBitmap() }.getOrNull()
            }
            if (b != null) state.thumbs[file.name] = b
        }
    }
    return cached
}

// ───────────────────────── Ekran sekmesi ─────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScreenTab(state: AppState, s: CubeSettings, onPickImage: (Uri) -> Unit, onPickVideo: (Uri, Boolean) -> Unit) {
    val ctx = LocalContext.current
    val info = state.info
    var toDelete by remember { mutableStateOf<CubeFile?>(null) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { if (ctx.contentResolver.getType(uri) == "image/gif") onPickVideo(uri, true) else onPickImage(uri) }
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onPickVideo(uri, false) }
    val pickGif = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) onPickVideo(uri, true) }

    // küpün canlı önizlemesi
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CubeFrame(Modifier.fillMaxWidth(0.78f)) { CubePreview(s, currentBg(state), Modifier.fillMaxSize()) }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MediaButton("Resim", Icons.Default.Image, Neo.Cyan, Modifier.weight(1f)) {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        MediaButton("Video", Icons.Default.Movie, Neo.Violet, Modifier.weight(1f)) {
            pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }
        MediaButton("GIF", Icons.Default.Gif, Neo.Magenta, Modifier.weight(1f)) { pickGif.launch("image/gif") }
    }

    if (info != null) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Arka planlar · ${info.files.size}", Modifier.weight(1f))
                Text("${formatBytes(info.fsUsed)} / ${formatBytes(info.fsTotal)}", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
            }
            if (info.files.isEmpty()) {
                Text("Henüz arka plan yok. Yukarıdan resim, video ya da GIF ekle.", color = Neo.TextDim)
            } else {
                Text("Dokun: küpte göster · Basılı tut: sil", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
                info.files.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { f ->
                            Thumb(
                                state, f, f.name == info.current, Modifier.weight(1f),
                                onClick = {
                                    state.info = info.copy(current = f.name)
                                    state.fire { show(f.name); state.refresh() }
                                },
                                onLongClick = { toDelete = f },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            SectionTitle("Slayt gösterisi")
            NeonSlider(
                "Resim değiştirme", if (s.slideSec == 0) "kapalı" else "${s.slideSec} sn",
                s.slideSec.toFloat(), 0f..300f, steps = 0,
            ) { v -> state.edit { it.copy(slideSec = (v / 5).toInt() * 5) } }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            SectionTitle("Arka plan ve geçiş")
            NeonSlider("Arka planı karart", if (s.bgDim == 0) "kapalı" else "%${s.bgDim}", s.bgDim.toFloat(), 0f..90f) { v ->
                state.edit { it.copy(bgDim = (v / 5).toInt() * 5) }
            }
            Text("Sadece resim koyulaşır; saat, tarih ve yazı aynı kalır.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Text("Resim değişirken", style = MaterialTheme.typography.bodyLarge)
            PillChoice(TRANSITION_NAMES.mapIndexed { i, n -> i to n }, s.bgAnim, { v -> state.edit { it.copy(bgAnim = v) } })
            Text(
                when (s.bgAnim) {
                    1 -> "Ekran küçülüp tüplü bir televizyona girer, biri TV'nin yanına vurur, görüntü karlanıp değişir, TV yine tam ekran olur."
                    2 -> "Bir adam gelip sigarasını resme atar, resim yanar ve yenisi belirir."
                    3 -> "TV ve sigara sırayla oynar."
                    else -> "Resim animasyonsuz değişir."
                },
                color = Neo.TextDim, style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeonButton("TV", Modifier.weight(1f), icon = Icons.Default.Tv, subtle = true) { state.fire { anim("tv") } }
                NeonButton("Sigara", Modifier.weight(1f), icon = Icons.Default.LocalFireDepartment, subtle = true) { state.fire { anim("burn") } }
            }
        }
    }

    toDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            containerColor = Neo.Surface,
            title = { Text("Silinsin mi?") },
            text = { Text("${f.name} küpten silinecek. Geri alınamaz.") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    state.thumbs.remove(f.name)
                    state.fire { delete(f.name); state.refresh() }
                }) { Text("Sil", color = Neo.Red) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Vazgeç", color = Neo.Text) } },
        )
    }
}

/** Küpün kasası gibi duran çerçeve. */
@Composable
fun CubeFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val t = rememberInfiniteTransition(label = "frame")
    val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(8000, easing = LinearEasing)), label = "a")
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(30.dp))
            .background(Brush.sweepGradient(listOf(Neo.Cyan, Neo.Violet, Neo.Magenta, Neo.Cyan)))
            .padding(2.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF16161C))
            .padding(14.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black),
    ) {
        content()
        // camdaki yansıma
        Canvas(Modifier.fillMaxSize()) {
            val rad = Math.toRadians(a.toDouble())
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, Color(0x14FFFFFF), Color.Transparent),
                    Offset(size.width * (0.5f + 0.5f * kotlin.math.cos(rad).toFloat()), 0f),
                    Offset(size.width, size.height),
                ),
            )
        }
    }
}

@Composable
private fun MediaButton(text: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .pressable(onClick = onClick)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.22f), tint.copy(alpha = 0.06f))))
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(4.dp))
        Text("+ $text", color = Neo.Text, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Thumb(state: AppState, file: CubeFile, selected: Boolean, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val bmp = rememberThumb(state, file)
    val shape = RoundedCornerShape(16.dp)
    val ring by animateFloatAsState(if (selected) 1f else 0f, tween(300), label = "sel")
    Box(
        modifier
            .aspectRatio(1f)
            .graphicsLayer { scaleX = 1f - 0.04f * ring; scaleY = scaleX }
            .clip(shape)
            .background(Color(0x22FFFFFF))
            .border((1 + 2 * ring).dp, if (selected) Neo.Cyan else Color(0x22FFFFFF), shape)
            .semantics { this.selected = selected; contentDescription = "${if (file.isGif) "GIF" else "Resim"} ${formatBytes(file.size)}" }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Sil"),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(if (file.isGif) Icons.Default.Gif else Icons.Default.Image, null, Modifier.size(36.dp), tint = Neo.TextDim)
        Text(
            if (file.isGif) "GIF" else formatBytes(file.size),
            style = MaterialTheme.typography.labelSmall, color = Color.White,
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                .background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// ───────────────────────── Cihaz sekmesi ─────────────────────────

@Composable
private fun DeviceTab(state: AppState, s: CubeSettings, onChangeCube: () -> Unit) {
    val info = state.info
    var confirm by remember { mutableStateOf<String?>(null) }

    if (info != null) {
        GlassCard(Modifier.fillMaxWidth(), glow = true) {
            SectionTitle("Hafıza")
            Row(verticalAlignment = Alignment.CenterVertically) {
                val used = if (info.fsTotal > 0) info.fsUsed.toFloat() / info.fsTotal else 0f
                Ring(used, Modifier.size(120.dp), "Depolama yüzde ${(used * 100).toInt()} dolu") {
                    Text("${(used * 100).toInt()}%", style = MaterialTheme.typography.titleLarge.copy(fontFamily = Neo.Mono))
                    Text("dolu", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.width(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stat("Depolama", "${formatBytes(info.fsUsed)} / ${formatBytes(info.fsTotal)}")
                    Stat("Boş", formatBytes(info.fsTotal - info.fsUsed))
                    Stat("Dosya", "${info.files.size} adet")
                }
            }
            Bar("RAM (boş)", info.heap / 81920f, "${formatBytes(info.heap.toLong())} · en büyük blok ${formatBytes(info.maxBlock.toLong())}")
            Text("GIF oynatmak için ~24 KB tek parça RAM gerekir.", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
            Row {
                Stat("Firmware", info.fw, Modifier.weight(1f))
                Stat("IP", info.ip, Modifier.weight(1f))
                Stat("Ekran", "${info.width}×${info.height}", Modifier.weight(1f))
            }
        }
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Parlaklık")
        NeonSlider("Gündüz", "${s.brightness}%", s.brightness.toFloat(), 1f..100f, onFinished = { state.edit { it } }) {
            state.brightness(it.toInt(), night = false)
        }
        NeonSwitchRow("Gece modu", s.nightOn, "Belirtilen saatlerde ekranı kısar") { v -> state.edit { it.copy(nightOn = v) } }
        AnimatedVisibility(s.nightOn, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NightTimeline(s.nightFrom, s.nightTo)
                NeonSlider("Başlangıç", "%02d:00".format(s.nightFrom), s.nightFrom.toFloat(), 0f..23f, steps = 22) { v -> state.edit { it.copy(nightFrom = v.toInt()) } }
                NeonSlider("Bitiş", "%02d:00".format(s.nightTo), s.nightTo.toFloat(), 0f..23f, steps = 22) { v -> state.edit { it.copy(nightTo = v.toInt()) } }
                NeonSlider("Gece parlaklığı", "${s.nightBri}%", s.nightBri.toFloat(), 1f..100f, onFinished = { state.edit { it } }) {
                    state.brightness(it.toInt(), night = true)
                }
            }
        }
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Ekran yönü")
        PillChoice(listOf(0 to "0°", 1 to "90°", 2 to "180°", 3 to "270°"), s.rotation, { v -> state.edit { it.copy(rotation = v) } })
        NeonSwitchRow("Ayna", s.mirror, "Görüntü ters görünüyorsa değiştir") { v -> state.edit { it.copy(mirror = v) } }
        NeonSwitchRow("Renkleri çevir", s.invert, "Renkler negatif görünüyorsa değiştir") { v -> state.edit { it.copy(invert = v) } }
    }

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Animasyonları dene")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeonButton("Bağlanma", Modifier.weight(1f), subtle = true) { state.fire { anim("connect") } }
            NeonButton("Kopyala", Modifier.weight(1f), subtle = true) { state.fire { anim("copy") } }
            NeonButton("Açılış", Modifier.weight(1f), subtle = true) { state.fire { anim("boot") } }
        }
    }

    TimeZoneCard(state, s)

    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Cihaz")
        NeonButton("Başka küp seç", Modifier.fillMaxWidth(), subtle = true, onClick = onChangeCube)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeonButton("Yeniden başlat", Modifier.weight(1f), subtle = true) { confirm = "reboot" }
            NeonButton("Wi-Fi sıfırla", Modifier.weight(1f), subtle = true) { confirm = "wifi" }
        }
    }

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = Neo.Surface,
            title = { Text(if (c == "reboot") "Yeniden başlatılsın mı?" else "Wi-Fi sıfırlansın mı?") },
            text = {
                Text(
                    if (c == "reboot") "Küp birkaç saniye içinde yeniden açılır."
                    else "Kayıtlı Wi-Fi silinir. Küp \"magicube\" ağını açar; telefonla bağlanıp yeniden kurman gerekir.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    state.fire { if (c == "reboot") reboot() else wifiReset() }
                }) { Text("Evet", color = Neo.Red) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Vazgeç", color = Neo.Text) } },
        )
    }
}

@Composable
private fun Ring(frac: Float, modifier: Modifier, desc: String, center: @Composable () -> Unit) {
    var start by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { start = true }
    val p by animateFloatAsState(if (start) frac.coerceIn(0f, 1f) else 0f, tween(1200, easing = FastOutSlowInEasing), label = "ring")
    Box(modifier.semantics(mergeDescendants = true) { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 12.dp.toPx()
            val inset = sw / 2
            drawArc(Color(0x22FFFFFF), 0f, 360f, false, Offset(inset, inset), Size(size.width - sw, size.height - sw), style = Stroke(sw))
            drawArc(
                Brush.sweepGradient(listOf(Neo.Cyan, Neo.Violet, Neo.Magenta, Neo.Cyan)), -90f, 360f * p, false,
                Offset(inset, inset), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { center() }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(label, color = Neo.TextDim, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontFamily = Neo.Mono))
    }
}

@Composable
private fun Bar(label: String, frac: Float, sub: String) {
    var start by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { start = true }
    val p by animateFloatAsState(if (start) frac.coerceIn(0f, 1f) else 0f, tween(1000, easing = FastOutSlowInEasing), label = "bar")
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, color = Neo.TextDim, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x22FFFFFF))) {
            Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Neo.Accent))
        }
        Spacer(Modifier.height(4.dp))
        Text(sub, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Neo.Mono))
    }
}

/** 24 saatlik şerit üzerinde gece aralığı. */
@Composable
private fun NightTimeline(from: Int, to: Int) {
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "Gece modu saat $from ile $to arası" }) {
        Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val w = size.width; val h = size.height
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF1B1840), Color(0x55FFC24D), Color(0xFF1B1840))), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2))
            fun seg(a: Int, b: Int) = drawRoundRect(Neo.Violet.copy(alpha = 0.85f), Offset(w * a / 24f, 3f), Size(w * (b - a) / 24f, h - 6f), androidx.compose.ui.geometry.CornerRadius(h / 2))
            if (from < to) seg(from, to) else if (from > to) { seg(from, 24); seg(0, to) }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("00", "06", "12", "18", "24").forEachIndexed { i, l ->
                Text(l, Modifier.weight(1f), color = Neo.TextDim, style = MaterialTheme.typography.labelSmall,
                    textAlign = when (i) { 0 -> TextAlign.Start; 4 -> TextAlign.End; else -> TextAlign.Center })
            }
        }
    }
}

private val TZ_LIST = listOf(
    "Europe/Istanbul" to "İstanbul", "Europe/London" to "Londra", "Europe/Lisbon" to "Lizbon",
    "Europe/Berlin" to "Berlin", "Europe/Paris" to "Paris", "Europe/Amsterdam" to "Amsterdam",
    "Europe/Rome" to "Roma", "Europe/Madrid" to "Madrid", "Europe/Athens" to "Atina",
    "Europe/Kiev" to "Kiev", "Europe/Moscow" to "Moskova", "Asia/Baku" to "Bakü",
    "Asia/Dubai" to "Dubai", "Asia/Tashkent" to "Taşkent", "Asia/Kolkata" to "Hindistan",
    "Asia/Shanghai" to "Çin", "Asia/Tokyo" to "Tokyo", "Australia/Sydney" to "Sidney",
    "America/New_York" to "New York", "America/Chicago" to "Chicago", "America/Denver" to "Denver",
    "America/Los_Angeles" to "Los Angeles", "America/Sao_Paulo" to "São Paulo", "UTC" to "UTC",
)

/** Saat dilimi: telefonla otomatik eşitleme ya da listeden elle seçim. */
@Composable
private fun TimeZoneCard(state: AppState, s: CubeSettings) {
    val options = remember { TZ_LIST.mapNotNull { (id, n) -> runCatching { TimeZones.phonePosix(java.time.ZoneId.of(id)) to n }.getOrNull() } }
    val phone = remember { runCatching { java.time.ZoneId.systemDefault().id }.getOrDefault("?") }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionTitle("Saat dilimi")
        NeonSwitchRow("Telefonla aynı", state.tzAuto, "Telefonun saat dilimi: $phone") { state.changeTzAuto(it) }
        if (!state.tzAuto) {
            val cur = options.firstOrNull { it.first == s.tz }?.second
            Text("Seçili: ${cur ?: s.tz}", color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.distinctBy { it.second }.forEach { (tz, n) ->
                    val on = tz == s.tz && n == cur
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (on) Neo.Cyan.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable { state.edit { it.copy(tz = tz) } }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(n, Modifier.weight(1f), color = if (on) Neo.Cyan else Neo.Text)
                        Text(tz.substringBefore(","), color = Neo.TextDim, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
