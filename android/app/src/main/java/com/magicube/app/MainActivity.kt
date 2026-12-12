package com.magicube.app

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MagicubeTheme { App() } }
    }
}

/** Uygulama genel durumu: bağlı küp, son bilgisi, düzenlenen ayarlar (otomatik kaydedilir). */
class AppState(context: Context) {
    private val prefs = context.getSharedPreferences("magicube", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var host by mutableStateOf(prefs.getString("host", null))
        private set
    var info by mutableStateOf<CubeInfo?>(null)
    var settings by mutableStateOf<CubeSettings?>(null)
        private set
    var error by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var saving by mutableStateOf(false)
        private set
    var api by mutableStateOf(host?.let { CubeApi(it) })
        private set
    val thumbs = mutableStateMapOf<String, ImageBitmap>()
    /** Açıkken küpün saat dilimi telefonunkiyle eşitlenir. */
    var tzAuto by mutableStateOf(prefs.getBoolean("tzAuto", true))
        private set
    fun changeTzAuto(on: Boolean) {
        tzAuto = on; prefs.edit().putBoolean("tzAuto", on).apply()
        if (on) runCatching { TimeZones.phonePosix() }.getOrNull()?.let { tz -> edit { it.copy(tz = tz) } }
    }
    private var saveJob: Job? = null
    private var briJob: Job? = null
    private var helloSent = false

    fun connect(h: String?) {
        host = h?.trim()?.removePrefix("http://")?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        prefs.edit().putString("host", host).apply()
        api = host?.let { CubeApi(it) }
        info = null; settings = null; error = null
        thumbs.clear()
        helloSent = false
    }

    suspend fun refresh(): Boolean {
        val a = api ?: return false
        loading = true
        return try {
            val i = a.info()
            info = i
            if (saveJob?.isActive != true) settings = i.settings
            error = null
            // küpün saat dilimini telefonunkine eşitle (yanlış saat gösterilmesin)
            val tz = runCatching { TimeZones.phonePosix() }.getOrNull()
            if (tzAuto && tz != null && saveJob?.isActive != true && i.settings.tz != tz) edit { it.copy(tz = tz) }
            if (!helloSent) {
                helloSent = true
                scope.launch { runCatching { a.hello("${Build.MANUFACTURER} ${Build.MODEL}".trim()) } }
            }
            true
        } catch (e: Exception) {
            error = "Küpe ulaşılamadı (${a.host}). Telefon ve küp aynı Wi-Fi'de mi?"
            false
        } finally {
            loading = false
        }
    }

    /** Ayarı hemen önizlemede uygular, küpe 0,7 sn sonra toplu gönderir. */
    fun edit(f: (CubeSettings) -> CubeSettings) {
        val s = settings ?: return
        settings = f(s)
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(700)
            val a = api ?: return@launch
            saving = true
            runCatching { a.saveSettings(settings!!) }
                .onSuccess { info = it; error = null }
                .onFailure { error = "Kaydedilemedi: ${it.message}" }
            saving = false
        }
    }

    /** Parlaklık kaydırıcısı: küpte anında önizlenir. */
    fun brightness(v: Int, night: Boolean) {
        val s = settings ?: return
        settings = if (night) s.copy(nightBri = v) else s.copy(brightness = v)
        briJob?.cancel()
        briJob = scope.launch {
            delay(120)
            runCatching { api?.brightness(v, night) }
        }
    }

    fun fire(block: suspend CubeApi.() -> Unit) {
        val a = api ?: return
        scope.launch { runCatching { a.block() }.onFailure { error = it.message } }
    }
}

sealed interface Screen {
    data object Splash : Screen
    data object Connect : Screen
    data object Main : Screen
    data class EditImage(val uri: Uri) : Screen
    data class EditVideo(val uri: Uri, val gif: Boolean) : Screen
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val state = remember { AppState(ctx.applicationContext) }
    var screen by remember { mutableStateOf<Screen>(if (state.host == null) Screen.Connect else Screen.Splash) }

    BackHandler(enabled = screen is Screen.EditImage || screen is Screen.EditVideo) { screen = Screen.Main }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            (fadeIn(tween(380)) + scaleIn(tween(420), initialScale = 0.94f)) togetherWith
                (fadeOut(tween(220)) + scaleOut(tween(300), targetScale = 1.04f))
        },
        contentKey = { it::class },
        label = "screen",
    ) { s ->
        when (s) {
            Screen.Splash -> SplashScreen(state, onReady = { screen = Screen.Main }, onFail = { screen = Screen.Connect })
            Screen.Connect -> ConnectScreen(state, onConnected = { screen = Screen.Main })
            Screen.Main -> MainScreen(
                state,
                onChangeCube = { screen = Screen.Connect },
                onPickImage = { screen = Screen.EditImage(it) },
                onPickVideo = { uri, gif -> screen = Screen.EditVideo(uri, gif) },
            )
            is Screen.EditImage -> EditImageScreen(state, s.uri, onDone = { screen = Screen.Main })
            is Screen.EditVideo -> EditVideoScreen(state, s.uri, s.gif, onDone = { screen = Screen.Main })
        }
    }
}
