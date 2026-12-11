package com.magicube.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CubeFile(val name: String, val size: Long) {
    val isGif get() = name.endsWith(".gif")
}

data class Alarm(
    val h: Int = 7,
    val m: Int = 0,
    val days: Int = 0,          // bit0 = Pazar ... bit6 = Cumartesi, 0 = bir kez
    val on: Boolean = true,
    val label: String = "",
) {
    fun toJson() = JSONObject().apply { put("h", h); put("m", m); put("d", days); put("on", on); put("l", label) }
    companion object {
        fun from(o: JSONObject) = Alarm(o.optInt("h", 7), o.optInt("m", 0), o.optInt("d", 0), o.optBoolean("on", true), o.optString("l", ""))
    }
}

data class CubeSettings(
    val brightness: Int = 80,
    val clockColor: String = "#FFFFFF",
    val dateColor: String = "#E0E0E0",
    val shadowColor: String = "#000000",
    val shadow: Boolean = true,
    val showClock: Boolean = true,
    val h24: Boolean = true,
    val rotation: Int = 0,
    val invert: Boolean = true,
    val mirror: Boolean = true,
    val slideSec: Int = 0,
    val tz: String = "<+03>-3",
    val current: String = "",
    val clockStyle: Int = 0,
    val colorMode: Int = 0,
    val clockAnim: Int = 1,
    val blink: Boolean = true,
    val seconds: Boolean = true,
    val nightOn: Boolean = false,
    val nightFrom: Int = 23,
    val nightTo: Int = 7,
    val nightBri: Int = 10,
    val clockAlpha: Int = 100,
    val showSec: Boolean = false,
    val posX: Int = 0,
    val posY: Int = 0,
    val clockSize: Int = 100,
    val dateOn: Boolean = true,
    val dateX: Int = 120,
    val dateY: Int = 172,
    val dateSize: Int = 2,
    val dateFont: Int = 0,
    val dateFmt: Int = 0,
    val dateMode: Int = 0,
    val dateAlpha: Int = 100,
    val text: String = "",
    val textX: Int = 120,
    val textY: Int = 18,
    val textSize: Int = 2,
    val textFont: Int = 0,
    val textColor: String = "#FFFFFF",
    val textMode: Int = 0,
    val textAlpha: Int = 100,
    val alarmFlashMs: Int = 250,
    val alarmDur: Int = 60,
    val bgDim: Int = 0,
    val bgAnim: Int = 3,
    val radarH: String = "#FF3DCB",
    val radarM: String = "#8B5CFF",
    val radarT: String = "#3DF5FF",
    val alarms: List<Alarm> = emptyList(),
) {
    fun toJson() = JSONObject().apply {
        put("brightness", brightness); put("clockColor", clockColor); put("dateColor", dateColor)
        put("shadowColor", shadowColor); put("shadow", shadow); put("showClock", showClock)
        put("h24", h24); put("rotation", rotation); put("invert", invert); put("mirror", mirror)
        put("slideSec", slideSec); put("tz", tz)
        put("clockStyle", clockStyle); put("colorMode", colorMode); put("clockAnim", clockAnim)
        put("blink", blink); put("seconds", seconds)
        put("nightOn", nightOn); put("nightFrom", nightFrom); put("nightTo", nightTo); put("nightBri", nightBri)
        put("clockAlpha", clockAlpha); put("showSec", showSec); put("posX", posX); put("posY", posY)
        put("clockSize", clockSize); put("dateOn", dateOn); put("dateX", dateX); put("dateY", dateY)
        put("dateSize", dateSize); put("dateFont", dateFont); put("dateFmt", dateFmt); put("dateMode", dateMode); put("dateAlpha", dateAlpha)
        put("text", text); put("textX", textX); put("textY", textY); put("textSize", textSize); put("textFont", textFont)
        put("textColor", textColor); put("textMode", textMode); put("textAlpha", textAlpha)
        put("alarmFlashMs", alarmFlashMs); put("alarmDur", alarmDur)
        put("bgDim", bgDim); put("bgAnim", bgAnim)
        put("radarH", radarH); put("radarM", radarM); put("radarT", radarT)
        put("alarms", JSONArray().apply { alarms.forEach { put(it.toJson()) } })
    }

    companion object {
        fun from(o: JSONObject): CubeSettings {
            val d = CubeSettings()
            val arr = o.optJSONArray("alarms")
            return CubeSettings(
                brightness = o.optInt("brightness", d.brightness),
                clockColor = o.optString("clockColor", d.clockColor),
                dateColor = o.optString("dateColor", d.dateColor),
                shadowColor = o.optString("shadowColor", d.shadowColor),
                shadow = o.optBoolean("shadow", d.shadow),
                showClock = o.optBoolean("showClock", d.showClock),
                h24 = o.optBoolean("h24", d.h24),
                rotation = o.optInt("rotation", d.rotation),
                invert = o.optBoolean("invert", d.invert),
                mirror = o.optBoolean("mirror", d.mirror),
                slideSec = o.optInt("slideSec", d.slideSec),
                tz = o.optString("tz", d.tz),
                current = o.optString("current", d.current),
                clockStyle = o.optInt("clockStyle", d.clockStyle),
                colorMode = o.optInt("colorMode", d.colorMode),
                clockAnim = o.optInt("clockAnim", d.clockAnim),
                blink = o.optBoolean("blink", d.blink),
                seconds = o.optBoolean("seconds", d.seconds),
                nightOn = o.optBoolean("nightOn", d.nightOn),
                nightFrom = o.optInt("nightFrom", d.nightFrom),
                nightTo = o.optInt("nightTo", d.nightTo),
                nightBri = o.optInt("nightBri", d.nightBri),
                clockAlpha = o.optInt("clockAlpha", d.clockAlpha),
                showSec = o.optBoolean("showSec", d.showSec),
                posX = o.optInt("posX", d.posX),
                posY = o.optInt("posY", d.posY),
                clockSize = o.optInt("clockSize", d.clockSize),
                dateOn = o.optBoolean("dateOn", d.dateOn),
                dateX = o.optInt("dateX", d.dateX),
                dateY = o.optInt("dateY", d.dateY),
                dateSize = o.optInt("dateSize", d.dateSize),
                dateFont = o.optInt("dateFont", d.dateFont),
                dateFmt = o.optInt("dateFmt", d.dateFmt),
                dateMode = o.optInt("dateMode", d.dateMode),
                dateAlpha = o.optInt("dateAlpha", d.dateAlpha),
                text = o.optString("text", d.text),
                textX = o.optInt("textX", d.textX),
                textY = o.optInt("textY", d.textY),
                textSize = o.optInt("textSize", d.textSize),
                textFont = o.optInt("textFont", d.textFont),
                textColor = o.optString("textColor", d.textColor),
                textMode = o.optInt("textMode", d.textMode),
                textAlpha = o.optInt("textAlpha", d.textAlpha),
                alarmFlashMs = o.optInt("alarmFlashMs", d.alarmFlashMs),
                alarmDur = o.optInt("alarmDur", d.alarmDur),
                bgDim = o.optInt("bgDim", d.bgDim),
                bgAnim = o.optInt("bgAnim", d.bgAnim),
                radarH = o.optString("radarH", d.radarH),
                radarM = o.optString("radarM", d.radarM),
                radarT = o.optString("radarT", d.radarT),
                alarms = buildList { if (arr != null) for (i in 0 until arr.length()) add(Alarm.from(arr.getJSONObject(i))) },
            )
        }
    }
}

data class CubeInfo(
    val name: String,
    val fw: String,
    val width: Int,
    val height: Int,
    val fsTotal: Long,
    val fsUsed: Long,
    val heap: Int,
    val maxBlock: Int,
    val night: Boolean,
    val ringing: Boolean,
    val ip: String,
    val current: String,
    val files: List<CubeFile>,
    val settings: CubeSettings,
) {
    val fsFree get() = (fsTotal - fsUsed).coerceAtLeast(0)

    companion object {
        fun from(o: JSONObject): CubeInfo {
            val arr = o.optJSONArray("files")
            val files = buildList {
                if (arr != null) for (i in 0 until arr.length()) {
                    val f = arr.getJSONObject(i)
                    add(CubeFile(f.getString("name"), f.optLong("size")))
                }
            }
            return CubeInfo(
                name = o.optString("name", "magicube"),
                fw = o.optString("fw", "?"),
                width = o.optInt("w", 240),
                height = o.optInt("h", 240),
                fsTotal = o.optLong("fsTotal"),
                fsUsed = o.optLong("fsUsed"),
                heap = o.optInt("heap"),
                maxBlock = o.optInt("maxBlock"),
                night = o.optBoolean("night"),
                ringing = o.optBoolean("ringing"),
                ip = o.optString("ip"),
                current = o.optString("current"),
                files = files,
                settings = CubeSettings.from(o.optJSONObject("settings") ?: JSONObject()),
            )
        }
    }
}

class CubeException(msg: String) : Exception(msg)

/** Küpün HTTP API'si. ESP8266 aynı anda tek istek kaldırdığı için tüm istekler sıraya alınır. */
class CubeApi(val host: String) {
    private val base = "http://$host"

    suspend fun info(): CubeInfo = CubeInfo.from(JSONObject(request("GET", "/api/info")))

    suspend fun saveSettings(s: CubeSettings): CubeInfo =
        CubeInfo.from(JSONObject(request("POST", "/api/settings", s.toJson().toString().toByteArray(), "application/json")))

    suspend fun brightness(v: Int, night: Boolean = false) {
        request("POST", "/api/brightness?v=$v${if (night) "&night=1" else ""}")
    }
    suspend fun hello(name: String) { request("POST", "/api/hello?name=${enc(name)}") }
    suspend fun anim(name: String) { request("POST", "/api/anim?n=${enc(name)}") }
    suspend fun alarmTest(label: String) { request("POST", "/api/alarm/test?label=${enc(label)}") }
    suspend fun alarmStop() { request("POST", "/api/alarm/stop") }
    suspend fun show(name: String) { request("POST", "/api/show?name=${enc(name)}") }
    suspend fun delete(name: String) { request("POST", "/api/delete?name=${enc(name)}") }
    suspend fun wifiReset() { runCatching { request("POST", "/api/wifi_reset") } }
    suspend fun reboot() { runCatching { request("POST", "/api/reboot") } }
    suspend fun download(name: String): ByteArray = requestBytes("GET", "/bg/${enc(name)}")

    suspend fun upload(name: String, data: ByteArray, mime: String, show: Boolean, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val boundary = "----magicube${System.nanoTime()}"
                val head = ("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\n" +
                        "Content-Type: $mime\r\n\r\n").toByteArray()
                val tail = "\r\n--$boundary--\r\n".toByteArray()
                val c = open("POST", "/api/upload?show=${if (show) 1 else 0}&size=${data.size}", 120_000)
                c.doOutput = true
                c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                c.setFixedLengthStreamingMode(head.size + data.size + tail.size)
                c.outputStream.use { os ->
                    os.write(head)
                    var off = 0
                    while (off < data.size) {
                        val n = minOf(4096, data.size - off)
                        os.write(data, off, n)
                        off += n
                        onProgress(off.toFloat() / data.size)
                    }
                    os.write(tail)
                }
                val body = readBody(c)
                if (c.responseCode != 200) throw CubeException(errorText(String(body)))
            }
        }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun open(method: String, path: String, readTimeout: Int = 15_000): HttpURLConnection =
        (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5_000
            this.readTimeout = readTimeout
            useCaches = false
        }

    private suspend fun request(method: String, path: String, body: ByteArray? = null, type: String? = null): String =
        String(requestBytes(method, path, body, type))

    private suspend fun requestBytes(method: String, path: String, body: ByteArray? = null, type: String? = null): ByteArray =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val c = open(method, path)
                if (method == "POST") {
                    c.doOutput = true
                    if (type != null) c.setRequestProperty("Content-Type", type)
                    val b = body ?: ByteArray(0)
                    c.setFixedLengthStreamingMode(b.size)
                    c.outputStream.use { it.write(b) }
                }
                val bytes = readBody(c)
                if (c.responseCode !in 200..299) throw CubeException(errorText(String(bytes)))
                bytes
            }
        }

    private fun readBody(c: HttpURLConnection): ByteArray {
        val stream = if (c.responseCode in 200..299) c.inputStream else (c.errorStream ?: return ByteArray(0))
        return stream.use { s -> ByteArrayOutputStream().also { s.copyTo(it) }.toByteArray() }
    }

    private fun errorText(body: String) =
        runCatching { JSONObject(body).optString("msg") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Küp hata döndürdü"

    companion object {
        private val lock = Mutex()
    }
}
