package com.magicube.app

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.widget.ImageView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer

private const val MAX_CLIP_MS = 10_000f
private const val EST_BYTES_PER_FRAME = 22_000

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditVideoScreen(state: AppState, uri: Uri, isGif: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val crop = remember { CropState() }
    val srcLock = remember { Mutex() }
    var source by remember { mutableStateOf<FrameSource?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var range by remember { mutableStateOf(0f..3000f) }
    var fps by remember { mutableIntStateOf(10) }
    var clock by remember { mutableStateOf(true) }
    var working by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf<ByteArray?>(null) }
    val info = state.info
    val settings = info?.settings ?: CubeSettings()

    LaunchedEffect(uri) {
        val s = withContext(Dispatchers.IO) {
            runCatching { if (isGif) GifSource(ctx, uri) else VideoSource(ctx, uri) }
                .onFailure { error = "Dosya açılamadı: ${it.message}" }.getOrNull()
        }
        if (s != null) {
            val d = s.durationMs.toFloat().coerceAtLeast(100f)
            range = 0f..minOf(d, if (isGif) MAX_CLIP_MS else 3000f)
            source = s
        }
    }
    DisposableEffect(Unit) { onDispose { source?.close() } }

    // başlangıç karesini önizle
    LaunchedEffect(source, range.start) {
        val s = source ?: return@LaunchedEffect
        delay(200)
        val b = withContext(Dispatchers.IO) { srcLock.withLock { runCatching { s.frameAt(range.start.toLong()) }.getOrNull() } }
        if (b != null) preview = b
    }

    val durationMs = ((range.endInclusive - range.start).toLong()).coerceAtLeast(1)
    val frameCount = ((durationMs * fps) / 1000).toInt().coerceAtLeast(1)

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (isGif) "GIF'i ayarla" else "Videodan GIF yap") },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
        )
    }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val res = result
            if (res != null) {
                // ---- sonuç önizleme
                Box(Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1f)) { AnimatedGif(res) }
                val free = info?.fsFree ?: 0L
                val fits = res.size < free * 0.95
                Text("GIF hazır: $frameCount kare, ${formatBytes(res.size.toLong())} · küpte boş: ${formatBytes(free)}")
                if (!fits) Text("Küpte yer yetmiyor. Süreyi ya da kare hızını azalt, veya küpten dosya sil.",
                    color = MaterialTheme.colorScheme.error)
                if (working != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { result = null }, enabled = working == null) { Text("Geri dön, düzenle") }
                    Button(enabled = fits && working == null, onClick = {
                        working = "Gönderiliyor…"
                        progress = 0f
                        scope.launch {
                            try {
                                state.api!!.upload(timestampName("anim", "gif"), res, "image/gif", show = true) { progress = it }
                                state.refresh()
                                onDone()
                            } catch (e: Exception) {
                                error = "Gönderilemedi: ${e.message}"
                            } finally {
                                working = null
                            }
                        }
                    }) { Text(working ?: "Küpe gönder") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                return@Column
            }

            // ---- düzenleme
            val p = preview
            Box(Modifier.widthIn(max = 480.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (p != null) CropBox(p, crop, clock, parseColor(settings.clockColor), parseColor(settings.dateColor))
                else if (error == null) CircularProgressIndicator()
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            CropTools(crop, clock, { clock = it }, onRotate = null)

            val src = source
            if (src != null) {
                val total = src.durationMs.toFloat().coerceAtLeast(100f)
                Text("Bölüm: %.1f sn – %.1f sn (%.1f sn)".format(range.start / 1000, range.endInclusive / 1000, durationMs / 1000f))
                RangeSlider(
                    value = range,
                    valueRange = 0f..total,
                    onValueChange = { r ->
                        var a = r.start; var b = r.endInclusive
                        if (b - a > MAX_CLIP_MS) { if (a != range.start) b = a + MAX_CLIP_MS else a = b - MAX_CLIP_MS }
                        if (b - a < 100f) b = minOf(total, a + 100f)
                        range = a..b
                    },
                )
                Text("En fazla 10 sn. Kısa klipler küpte daha akıcı oynar.", style = MaterialTheme.typography.bodySmall)
            }

            Text("Kare hızı", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(6, 8, 10, 12, 15).forEach { f ->
                    FilterChip(selected = fps == f, onClick = { fps = f }, label = { Text("$f fps") })
                }
            }
            val est = frameCount.toLong() * EST_BYTES_PER_FRAME
            Text("$frameCount kare · tahmini ${formatBytes(est)}" + (info?.let { " · küpte boş ${formatBytes(it.fsFree)}" } ?: ""),
                style = MaterialTheme.typography.bodySmall)

            working?.let {
                Text(it)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            Button(
                enabled = src != null && working == null && crop.ready,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val s = src ?: return@Button
                    val t = crop.transform()
                    val start = range.start.toLong()
                    val count = frameCount
                    val stepMs = 1000.0 / fps
                    val delayCs = (100.0 / fps).toInt().coerceAtLeast(2)
                    error = null
                    scope.launch {
                        try {
                            working = "Kareler çıkarılıyor…"
                            progress = 0f
                            val frames = withContext(Dispatchers.IO) {
                                srcLock.withLock {
                                    val list = ArrayList<IntArray>(count)
                                    var last: IntArray? = null
                                    for (i in 0 until count) {
                                        val bmp = s.frameAt(start + (i * stepMs).toLong())
                                        val px = if (bmp != null) {
                                            val sq = ImageTools.render(bmp, t)
                                            IntArray(ImageTools.SIZE * ImageTools.SIZE).also {
                                                sq.getPixels(it, 0, ImageTools.SIZE, 0, 0, ImageTools.SIZE, ImageTools.SIZE)
                                            }
                                        } else last
                                        if (px != null) { list.add(px); last = px }
                                        progress = (i + 1f) / count
                                    }
                                    list
                                }
                            }
                            if (frames.isEmpty()) throw IllegalStateException("Kare alınamadı")
                            working = "GIF oluşturuluyor…"
                            progress = 0f
                            result = withContext(Dispatchers.Default) {
                                GifEncoder.encode(frames, ImageTools.SIZE, ImageTools.SIZE, delayCs) { progress = it }
                            }
                        } catch (e: Exception) {
                            error = "Dönüştürülemedi: ${e.message}"
                        } finally {
                            working = null
                        }
                    }
                },
            ) { Text("GIF oluştur") }
        }
    }
}

@Composable
private fun AnimatedGif(bytes: ByteArray) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c -> ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        update = { v ->
            val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
            v.setImageDrawable(d)
            (d as? AnimatedImageDrawable)?.start()
        },
    )
}
