package com.magicube.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun timestampName(prefix: String, ext: String) =
    "${prefix}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.$ext"

/** Kırpma ve önizleme araçları: resim ve video ekranında ortak. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CropTools(crop: CropState, clock: Boolean, onClock: (Boolean) -> Unit, onRotate: (() -> Unit)?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !crop.fitMode, onClick = { crop.reset(false) },
            label = { Text("Doldur") }, leadingIcon = { Icon(Icons.Default.Crop, null) })
        FilterChip(selected = crop.fitMode, onClick = { crop.reset(true) },
            label = { Text("Sığdır") }, leadingIcon = { Icon(Icons.Default.FitScreen, null) })
        if (onRotate != null) {
            AssistChip(onClick = onRotate, label = { Text("Döndür") },
                leadingIcon = { Icon(Icons.Default.RotateRight, null) })
        }
        FilterChip(selected = clock, onClick = { onClock(!clock) },
            label = { Text("Saat önizleme") }, leadingIcon = { Icon(Icons.Default.Schedule, null) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditImageScreen(state: AppState, uri: Uri, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val crop = remember { CropState() }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var clock by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val settings = state.info?.settings ?: CubeSettings()

    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { ImageTools.decode(ctx, uri) }.onFailure { error = "Resim açılamadı: ${it.message}" }.getOrNull()
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Resmi ayarla") },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") } },
        )
    }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val b = bitmap
            Box(Modifier.widthIn(max = 480.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (b != null) {
                    CropBox(b, crop, clock, parseColor(settings.clockColor), parseColor(settings.dateColor))
                } else if (error == null) {
                    CircularProgressIndicator()
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text("Küp ekranı 240x240 kare. İki parmakla yakınlaştır, sürükleyerek konumla.",
                style = MaterialTheme.typography.bodySmall)
            CropTools(crop, clock, { clock = it }, onRotate = {
                val cur = bitmap ?: return@CropTools
                bitmap = ImageTools.rotate90(cur)
            })
            if (sending) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Button(
                enabled = b != null && !sending && crop.ready,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val src = b ?: return@Button
                    val t = crop.transform()
                    sending = true
                    scope.launch {
                        try {
                            val jpg = withContext(Dispatchers.Default) {
                                ImageTools.toJpeg(ImageTools.render(src, t), 90)
                            }
                            state.api!!.upload(timestampName("img", "jpg"), jpg, "image/jpeg", show = true) { progress = it }
                            state.refresh()
                            onDone()
                        } catch (e: Exception) {
                            error = "Gönderilemedi: ${e.message}"
                        } finally {
                            sending = false
                        }
                    }
                },
            ) { Text(if (sending) "Gönderiliyor…" else "Küpe gönder") }
        }
    }
}
