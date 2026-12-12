// magicube firmware - GeekMagic HelloCubic Lite (ESP8266 + ST7789 240x240)
//
// - Açılış animasyonu: hiperuzay yıldızları -> ışık patlaması -> gölgeli dönen küp + synthwave zemin
// - Wi-Fi: kayıtlı ağa bağlanamazsa "magicube" hotspot'u + captive portal
// - Ekran: saat (5 stil, renk modları, geçiş animasyonları) + tarih; arkada JPG veya GIF
// - Uygulama bağlanınca radar animasyonu, dosya yüklenirken Win98 tarzı kopyalama penceresi
//   (hepsi kodla çiziliyor, dosya sisteminde yer kaplamaz)
// - Saate göre parlaklık (gece modu, yumuşak geçiş)
// - HTTP API (/api/...), mDNS: magicube.local, _magicube._tcp, OTA: /update

#include <Arduino.h>
#include <ESP8266WiFi.h>
#include <ESP8266WebServer.h>
#include <ESP8266HTTPUpdateServer.h>
#include <ESP8266mDNS.h>
#include <WiFiManager.h>
#include <LittleFS.h>
#include <ArduinoJson.h>
#include <TFT_eSPI.h>
#include <AnimatedGIF.h>
#include <TJpg_Decoder.h>
#include <time.h>
#include <math.h>
#include <vector>
#include <algorithm>
#include <new>

static const char *FW_VERSION = "1.4.1";
static const char *DEVICE_NAME = "magicube";

#define W 240
#define H 240
#define SH 2  // saat gölgesi kayması (piksel)

TFT_eSPI tft;
AnimatedGIF *gif = nullptr;   // sadece GIF gösterilirken ayrılır (~24 KB)
ESP8266WebServer server(80);
ESP8266HTTPUpdateServer updater;
WiFiManager *wm = nullptr;          // sadece bağlanırken ayrılır

// ---------------------------------------------------------------- ayarlar
enum ClockStyle { ST_CLASSIC, ST_SEGMENT, ST_LED, ST_ANALOG, ST_STACKED, ST_RADAR, ST_COUNT };
enum ColorMode { CM_SOLID, CM_RAINBOW, CM_NEON };
enum ClockAnim { CA_NONE, CA_SLIDE, CA_GLITCH };

struct Settings {
  uint8_t brightness = 80;        // 0..100 (gündüz)
  uint32_t clockColor = 0xFFFFFF; // 0xRRGGBB
  uint32_t dateColor = 0xE0E0E0;
  uint32_t shadowColor = 0x000000;
  bool shadow = true;
  bool showClock = true;
  bool h24 = true;
  uint8_t rotation = 0;
  bool invert = true;
  bool mirror = true;             // küpün prizması görüntüyü yansıtır
  uint16_t slideSec = 0;          // 0 = slayt gösterisi kapalı
  String tz = "<+03>-3";          // POSIX TZ (İstanbul)
  String current = "";            // seçili arka plan dosyası
  uint8_t clockStyle = ST_CLASSIC;
  uint8_t colorMode = CM_SOLID;
  uint8_t clockAnim = CA_SLIDE;
  bool blink = true;              // iki nokta saniyede bir yanıp söner
  bool seconds = true;            // analog saatte saniye ibresi
  bool nightOn = false;           // saate göre parlaklık
  uint8_t nightFrom = 23;         // saat (0..23)
  uint8_t nightTo = 7;
  uint8_t nightBri = 10;          // 0..100
  uint8_t clockAlpha = 100;       // saat opaklığı 10..100
  bool showSec = false;           // dijital saatte saniye
  int16_t posX = 0, posY = 0;     // saat merkezinin kayması (120,100 noktasına göre)
  uint8_t clockSize = 100;        // saat boyutu %50..150
  bool dateOn = true;             // tarih ayrı bir katman
  int16_t dateX = 120, dateY = 172;   // tarih merkezi
  uint8_t dateSize = 2;           // 1..4
  uint8_t dateFont = 0;           // 0 modern, 1 retro (piksel)
  uint8_t dateFmt = 0;            // 0 "Paz 11.12.2026" 1 "11.12.2026" 2 "Paz 11.12" 3 "11 Aralik" 4 "Persembe"
  uint8_t dateMode = CM_SOLID, dateAlpha = 100;
  String text = "";               // ekrana ek yazı (ASCII)
  int16_t textX = 120, textY = 18;    // yazı merkezi
  uint8_t textSize = 2, textFont = 0;
  uint32_t textColor = 0xFFFFFF;
  uint8_t textMode = CM_SOLID, textAlpha = 100;
  uint16_t alarmFlashMs = 250;    // alarmda beyaz/siyah değişim hızı
  uint16_t alarmDur = 60;         // alarm süresi (sn)
  uint8_t bgDim = 0;              // arka plan karartma %0..90 (saat/tarih/yazı etkilenmez)
  uint8_t bgAnim = 3;
  uint32_t radarH = 0xFF3DCB, radarM = 0x8B5CFF, radarT = 0x3DF5FF;   // radar: saat yayı, dakika yayı, çentik/ışın             // resim değişimi: 0 yok, 1 araba, 2 sigara, 3 karışık
} cfg;

struct Alarm { uint8_t h, m, days; bool on; String label; };   // days: bit0=Pazar..bit6=Cmt, 0=bir kez
std::vector<Alarm> alarms;

// ---------------------------------------------------------------- durum
enum BgType { BG_NONE, BG_JPG, BG_GIF };
BgType bgType = BG_NONE;
String bgName;

struct FileInfo { String name; uint32_t size; };
std::vector<FileInfo> files;

bool portalMode = false;
bool safeMode = false;          // üst üste çökmede: sadece Wi-Fi + /update
uint32_t bootOkAt = 0;
struct RtcBoot { uint32_t magic; uint32_t crashes; };
#define RTC_MAGIC 0x6D637562
bool servicesUp = false;
uint32_t ipScreenUntil = 0;
uint32_t saveAt = 0;

#define CLOCK_CY 100                // saatin varsayılan merkez satırı
int MASK_Y0 = 20;                   // saat maskesinin ekrandaki ilk satırı
int gCX = W / 2, gCY = CLOCK_CY;    // saat merkezi
#define MASK_ROWS 160
uint8_t gMask[MASK_ROWS * W / 8];   // saat maskesi (1 bit/piksel)
// Ekrana bindirilen katman: tam genişlik, 'rows' satırlık 1-bit maske
struct Layer {
  uint8_t *mask = nullptr;
  int y0 = 0, rows = 0;             // maskenin ekrandaki yeri
  int top = H, bot = -1;            // mürekkepli satırlar (ekran koordinatı)
  uint16_t colBE = 0xFFFF, neonBE = 0xFFFF;
  uint8_t mode = CM_SOLID, alpha = 100;
  bool on = false;
};
enum { LY_CLOCK, LY_DATE, LY_TEXT, LY_COUNT };
Layer L[LY_COUNT];
int gRadD2[3] = {0, 0, 0};
uint16_t gRadBE[3] = {0xF9F9, 0xFF8A, 0xBF3F};
uint16_t gClockBE, gDateBE, gShadowBE, gTextBE;
uint8_t *gDateMask = nullptr;       // sadece tarih açıkken ayrılır
uint8_t *gTextMask = nullptr;       // sadece yazı varken ayrılır
String gDateStr = "\x01";           // son çizilen tarih
String gTextOverride;               // alarm sırasında etiket
bool gForce = false;                // alarm: tek renk zorla
uint16_t gForceBE = 0;
uint16_t *gRainLUT = nullptr;       // gökkuşağı: sütun başına renk (big-endian), sadece gerekince ayrılır
float gHue = 0;
bool gGlitch = false;
int8_t gOffX[MASK_ROWS];
int dirtyY0 = 0, dirtyY1 = H - 1;
int jpgY0 = 0, jpgY1 = H - 1;
long lastKey = -99;
long lastSec = -1;
char gCurHM[12] = "--:--", gPrevHM[12] = "--:--";

uint32_t nextFrameAt = 0, shownAt = 0;
uint16_t lineBuf[W];
File gifFile, uploadFile;
bool uploadOk = false;
String uploadName;

// parlaklık
float briCur = 0;
uint32_t previewUntil = 0, briTickAt = 0;
uint8_t previewVal = 0;

// ---------------------------------------------------------------- yardımcılar
static inline uint16_t be16(uint16_t c) { return (c >> 8) | (c << 8); }
// arka plan karartma: big-endian pikselleri koyulaştırır
uint16_t gDimK = 256;
void applyDim() { gDimK = 256 - cfg.bgDim * 256 / 100; }
static void dimLine(uint16_t *px, int n) {
  const uint32_t k = gDimK;
  if (k >= 256) return;
  for (int i = 0; i < n; i++) {
    const uint16_t c = be16(px[i]);
    const uint16_t r = ((c >> 11) * k) >> 8, g = (((c >> 5) & 63) * k) >> 8, b = ((c & 31) * k) >> 8;
    px[i] = be16((r << 11) | (g << 5) | b);
  }
}
static inline uint16_t rgb565(uint32_t rgb) {
  return ((rgb >> 8) & 0xF800) | ((rgb >> 5) & 0x07E0) | ((rgb >> 3) & 0x001F);
}
static uint16_t hsv565(float h, float s, float v) {
  h = fmodf(h, 360.0f); if (h < 0) h += 360.0f;
  float c = v * s, x = c * (1 - fabsf(fmodf(h / 60.0f, 2) - 1)), m = v - c;
  float r, g, b;
  if (h < 60) { r = c; g = x; b = 0; } else if (h < 120) { r = x; g = c; b = 0; }
  else if (h < 180) { r = 0; g = c; b = x; } else if (h < 240) { r = 0; g = x; b = c; }
  else if (h < 300) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
  return tft.color565((r + m) * 255, (g + m) * 255, (b + m) * 255);
}
// a ve b native RGB565; alpha 0..32 (b'nin payı)
static inline uint16_t blend565(uint16_t a, uint16_t b, uint8_t alpha) {
  const uint32_t ia = 32 - alpha;
  uint16_t r = (((a >> 11) * ia) + ((b >> 11) * alpha)) >> 5;
  uint16_t g = ((((a >> 5) & 63) * ia) + (((b >> 5) & 63) * alpha)) >> 5;
  uint16_t bl = (((a & 31) * ia) + ((b & 31) * alpha)) >> 5;
  return (r << 11) | (g << 5) | bl;
}
static inline uint16_t blendBE(uint16_t aBE, uint16_t bBE, uint8_t alpha) {
  return be16(blend565(be16(aBE), be16(bBE), alpha));
}
static float easeOutBack(float x) { const float c1 = 1.70158f, c3 = c1 + 1; x -= 1; return 1 + c3 * x * x * x + c1 * x * x; }
static float easeOutCubic(float x) { x = 1 - x; return 1 - x * x * x; }
static float smooth01(float x) { if (x < 0) return 0; if (x > 1) return 1; return x * x * (3 - 2 * x); }
static float clamp01(float x) { return x < 0 ? 0 : (x > 1 ? 1 : x); }

static String colorToHex(uint32_t c) { char b[8]; snprintf(b, 8, "#%06X", (unsigned)(c & 0xFFFFFF)); return b; }
static uint32_t hexToColor(const char *s, uint32_t def) {
  if (!s) return def; if (*s == '#') s++;
  if (strlen(s) != 6) return def;
  return strtoul(s, nullptr, 16) & 0xFFFFFF;
}

void setBacklight(uint8_t level) {
#if BL_ACTIVE_LOW
  analogWrite(PIN_BL, 255 - level);
#else
  analogWrite(PIN_BL, level);
#endif
}

// ---------------------------------------------------------------- parlaklık (gece modu)
bool timeValid() { return time(nullptr) > 1700000000; }
bool isNight() {
  if (!cfg.nightOn || !timeValid() || cfg.nightFrom == cfg.nightTo) return false;
  time_t now = time(nullptr); struct tm t; localtime_r(&now, &t);
  const int h = t.tm_hour;
  if (cfg.nightFrom < cfg.nightTo) return h >= cfg.nightFrom && h < cfg.nightTo;
  return h >= cfg.nightFrom || h < cfg.nightTo;
}
uint8_t wantedBrightness() {
  if (previewUntil && millis() < previewUntil) return previewVal;
  previewUntil = 0;
  return isNight() ? cfg.nightBri : cfg.brightness;
}
void applyBrightness() {          // anında
  briCur = map(wantedBrightness(), 0, 100, 0, 255);
  setBacklight((uint8_t)briCur);
}
void briTick() {                  // yumuşak geçiş
  if (millis() < briTickAt) return;
  briTickAt = millis() + 20;
  const float target = map(wantedBrightness(), 0, 100, 0, 255);
  const float d = target - briCur;
  if (fabsf(d) < 0.5f) { if (briCur != target) { briCur = target; setBacklight((uint8_t)briCur); } return; }
  float step = fabsf(d) / 25.0f; if (step < 0.6f) step = 0.6f;
  briCur += d > 0 ? min(step, d) : max(-step, d);
  setBacklight((uint8_t)(briCur + 0.5f));
}

// Döndürme + ayna. MX (sütun aynası) panelin 240 sütununa tam oturduğu için ofset gerektirmez.
void applyOrientation() {
  tft.setRotation(cfg.rotation);
  if (cfg.mirror) {
    static const uint8_t mad[4] = {
      TFT_MAD_COLOR_ORDER,
      TFT_MAD_MX | TFT_MAD_MV | TFT_MAD_COLOR_ORDER,
      TFT_MAD_MX | TFT_MAD_MY | TFT_MAD_COLOR_ORDER,
      TFT_MAD_MV | TFT_MAD_MY | TFT_MAD_COLOR_ORDER};
    tft.writecommand(TFT_MADCTL);
    tft.writedata(mad[cfg.rotation & 3] ^ TFT_MAD_MX);
  }
}

static bool rainbowUsed() {
  return cfg.colorMode == CM_RAINBOW || cfg.dateMode == CM_RAINBOW || cfg.textMode == CM_RAINBOW;
}
void updateRainbow() {
  if (!rainbowUsed()) { free(gRainLUT); gRainLUT = nullptr; return; }
  if (!gRainLUT) gRainLUT = (uint16_t *)malloc(W * 2);
  if (!gRainLUT) return;
  for (int x = 0; x < W; x++) gRainLUT[x] = be16(hsv565(gHue + x * 1.3f, 0.85f, 1.0f));
}
static void setLayerColor(Layer &l, uint32_t rgb, uint8_t mode, uint8_t alpha) {
  const uint16_t c = rgb565(rgb);
  l.colBE = be16(c);
  l.neonBE = be16(blend565(c, 0xFFFF, 20));   // neon: beyaza yakın çekirdek
  l.mode = mode;
  l.alpha = alpha;
}
void applyColors() {
  gClockBE = be16(rgb565(cfg.clockColor));
  gDateBE = be16(rgb565(cfg.dateColor));
  gTextBE = be16(rgb565(cfg.textColor));
  gShadowBE = be16(rgb565(cfg.shadowColor));
  setLayerColor(L[LY_CLOCK], cfg.clockColor, cfg.colorMode, cfg.clockAlpha);
  gRadBE[0] = be16(rgb565(cfg.radarH)); gRadBE[1] = be16(rgb565(cfg.radarM)); gRadBE[2] = be16(rgb565(cfg.radarT));
  setLayerColor(L[LY_DATE], cfg.dateColor, cfg.dateMode, cfg.dateAlpha);
  setLayerColor(L[LY_TEXT], cfg.textColor, cfg.textMode, cfg.textAlpha);
  updateRainbow();
}

// ---------------------------------------------------------------- ayar kaydı
void settingsToJson(JsonObject o) {
  o["brightness"] = cfg.brightness;
  o["clockColor"] = colorToHex(cfg.clockColor);
  o["dateColor"] = colorToHex(cfg.dateColor);
  o["shadowColor"] = colorToHex(cfg.shadowColor);
  o["shadow"] = cfg.shadow;
  o["showClock"] = cfg.showClock;
  o["h24"] = cfg.h24;
  o["rotation"] = cfg.rotation;
  o["invert"] = cfg.invert;
  o["mirror"] = cfg.mirror;
  o["slideSec"] = cfg.slideSec;
  o["tz"] = cfg.tz;
  o["current"] = cfg.current;
  o["clockStyle"] = cfg.clockStyle;
  o["colorMode"] = cfg.colorMode;
  o["clockAnim"] = cfg.clockAnim;
  o["blink"] = cfg.blink;
  o["seconds"] = cfg.seconds;
  o["nightOn"] = cfg.nightOn;
  o["nightFrom"] = cfg.nightFrom;
  o["nightTo"] = cfg.nightTo;
  o["nightBri"] = cfg.nightBri;
  o["clockAlpha"] = cfg.clockAlpha;
  o["showSec"] = cfg.showSec;
  o["posX"] = cfg.posX;
  o["posY"] = cfg.posY;
  o["clockSize"] = cfg.clockSize;
  o["dateOn"] = cfg.dateOn;
  o["dateX"] = cfg.dateX; o["dateY"] = cfg.dateY;
  o["dateSize"] = cfg.dateSize; o["dateFont"] = cfg.dateFont; o["dateFmt"] = cfg.dateFmt;
  o["dateMode"] = cfg.dateMode; o["dateAlpha"] = cfg.dateAlpha;
  o["text"] = cfg.text;
  o["textX"] = cfg.textX; o["textY"] = cfg.textY;
  o["textSize"] = cfg.textSize; o["textFont"] = cfg.textFont;
  o["textColor"] = colorToHex(cfg.textColor);
  o["textMode"] = cfg.textMode; o["textAlpha"] = cfg.textAlpha;
  o["alarmFlashMs"] = cfg.alarmFlashMs;
  o["alarmDur"] = cfg.alarmDur;
  o["bgDim"] = cfg.bgDim;
  o["bgAnim"] = cfg.bgAnim;
  o["radarH"] = colorToHex(cfg.radarH); o["radarM"] = colorToHex(cfg.radarM); o["radarT"] = colorToHex(cfg.radarT);
  JsonArray a = o["alarms"].to<JsonArray>();
  for (auto &al : alarms) {
    JsonObject j = a.add<JsonObject>();
    j["h"] = al.h; j["m"] = al.m; j["d"] = al.days; j["on"] = al.on; j["l"] = al.label;
  }
}
void settingsFromJson(JsonObjectConst o) {
  if (o["brightness"].is<int>()) cfg.brightness = constrain(o["brightness"].as<int>(), 0, 100);
  if (o["clockColor"].is<const char *>()) cfg.clockColor = hexToColor(o["clockColor"], cfg.clockColor);
  if (o["dateColor"].is<const char *>()) cfg.dateColor = hexToColor(o["dateColor"], cfg.dateColor);
  if (o["shadowColor"].is<const char *>()) cfg.shadowColor = hexToColor(o["shadowColor"], cfg.shadowColor);
  if (o["shadow"].is<bool>()) cfg.shadow = o["shadow"];
  if (o["showClock"].is<bool>()) cfg.showClock = o["showClock"];
  if (o["h24"].is<bool>()) cfg.h24 = o["h24"];
  if (o["rotation"].is<int>()) cfg.rotation = o["rotation"].as<int>() & 3;
  if (o["invert"].is<bool>()) cfg.invert = o["invert"];
  if (o["mirror"].is<bool>()) cfg.mirror = o["mirror"];
  if (o["slideSec"].is<int>()) cfg.slideSec = constrain(o["slideSec"].as<int>(), 0, 86400);
  if (o["tz"].is<const char *>()) cfg.tz = o["tz"].as<const char *>();
  if (o["current"].is<const char *>()) cfg.current = o["current"].as<const char *>();
  if (o["clockStyle"].is<int>()) cfg.clockStyle = constrain(o["clockStyle"].as<int>(), 0, ST_COUNT - 1);
  if (o["colorMode"].is<int>()) cfg.colorMode = constrain(o["colorMode"].as<int>(), 0, 2);
  if (o["clockAnim"].is<int>()) cfg.clockAnim = constrain(o["clockAnim"].as<int>(), 0, 2);
  if (o["blink"].is<bool>()) cfg.blink = o["blink"];
  if (o["seconds"].is<bool>()) cfg.seconds = o["seconds"];
  if (o["nightOn"].is<bool>()) cfg.nightOn = o["nightOn"];
  if (o["nightFrom"].is<int>()) cfg.nightFrom = constrain(o["nightFrom"].as<int>(), 0, 23);
  if (o["nightTo"].is<int>()) cfg.nightTo = constrain(o["nightTo"].as<int>(), 0, 23);
  if (o["nightBri"].is<int>()) cfg.nightBri = constrain(o["nightBri"].as<int>(), 0, 100);
  if (o["clockAlpha"].is<int>()) cfg.clockAlpha = constrain(o["clockAlpha"].as<int>(), 10, 100);
  if (o["showSec"].is<bool>()) cfg.showSec = o["showSec"];
  if (o["posX"].is<int>()) cfg.posX = constrain(o["posX"].as<int>(), -120, 120);
  if (o["posY"].is<int>()) cfg.posY = constrain(o["posY"].as<int>(), -100, 140);
  if (o["clockSize"].is<int>()) cfg.clockSize = constrain(o["clockSize"].as<int>(), 50, 150);
  if (o["dateOn"].is<bool>()) cfg.dateOn = o["dateOn"];
  if (o["dateX"].is<int>()) cfg.dateX = constrain(o["dateX"].as<int>(), 0, W);
  if (o["dateY"].is<int>()) cfg.dateY = constrain(o["dateY"].as<int>(), 0, H);
  if (o["dateSize"].is<int>()) cfg.dateSize = constrain(o["dateSize"].as<int>(), 1, 4);
  if (o["dateFont"].is<int>()) cfg.dateFont = constrain(o["dateFont"].as<int>(), 0, 1);
  if (o["dateFmt"].is<int>()) cfg.dateFmt = constrain(o["dateFmt"].as<int>(), 0, 4);
  if (o["dateMode"].is<int>()) cfg.dateMode = constrain(o["dateMode"].as<int>(), 0, 2);
  if (o["dateAlpha"].is<int>()) cfg.dateAlpha = constrain(o["dateAlpha"].as<int>(), 10, 100);
  if (o["textX"].is<int>()) cfg.textX = constrain(o["textX"].as<int>(), 0, W);
  if (o["textY"].is<int>()) cfg.textY = constrain(o["textY"].as<int>(), 0, H);
  else if (o["textPos"].is<int>()) cfg.textY = o["textPos"].as<int>() ? H - 18 : 18;   // eski ayar
  if (o["textSize"].is<int>()) cfg.textSize = constrain(o["textSize"].as<int>(), 1, 4);
  if (o["textFont"].is<int>()) cfg.textFont = constrain(o["textFont"].as<int>(), 0, 1);
  if (o["textMode"].is<int>()) cfg.textMode = constrain(o["textMode"].as<int>(), 0, 2);
  if (o["textAlpha"].is<int>()) cfg.textAlpha = constrain(o["textAlpha"].as<int>(), 10, 100);
  if (o["text"].is<const char *>()) {
    String t = o["text"].as<const char *>(), c;
    for (size_t i = 0; i < t.length() && c.length() < 40; i++) if (t[i] >= 32 && t[i] < 127) c += t[i];
    cfg.text = c;
  }
  if (o["textColor"].is<const char *>()) cfg.textColor = hexToColor(o["textColor"], cfg.textColor);
  if (o["alarmFlashMs"].is<int>()) cfg.alarmFlashMs = constrain(o["alarmFlashMs"].as<int>(), 60, 2000);
  if (o["alarmDur"].is<int>()) cfg.alarmDur = constrain(o["alarmDur"].as<int>(), 5, 600);
  if (o["bgDim"].is<int>()) cfg.bgDim = constrain(o["bgDim"].as<int>(), 0, 90);
  if (o["radarH"].is<const char *>()) cfg.radarH = hexToColor(o["radarH"], cfg.radarH);
  if (o["radarM"].is<const char *>()) cfg.radarM = hexToColor(o["radarM"], cfg.radarM);
  if (o["radarT"].is<const char *>()) cfg.radarT = hexToColor(o["radarT"], cfg.radarT);
  if (o["bgAnim"].is<int>()) cfg.bgAnim = constrain(o["bgAnim"].as<int>(), 0, 3);
  if (o["alarms"].is<JsonArrayConst>()) {
    alarms.clear();
    for (JsonObjectConst j : o["alarms"].as<JsonArrayConst>()) {
      if (alarms.size() >= 10) break;
      Alarm al;
      al.h = constrain(j["h"] | 7, 0, 23); al.m = constrain(j["m"] | 0, 0, 59);
      al.days = (j["d"] | 0) & 0x7F; al.on = j["on"] | true;
      String l = j["l"] | ""; String c;
      for (size_t i = 0; i < l.length() && c.length() < 20; i++) if (l[i] >= 32 && l[i] < 127) c += l[i];
      al.label = c;
      alarms.push_back(al);
    }
  }
}
void loadSettings() {
  File f = LittleFS.open("/config.json", "r");
  if (!f) return;
  JsonDocument doc;
  if (!deserializeJson(doc, f)) settingsFromJson(doc.as<JsonObjectConst>());
  f.close();
}
void saveSettings() {
  JsonDocument doc;
  settingsToJson(doc.to<JsonObject>());
  File f = LittleFS.open("/config.json", "w");
  if (!f) return;
  serializeJson(doc, f);
  f.close();
}

// ---------------------------------------------------------------- dosyalar
static bool isMedia(const String &n) { return n.endsWith(".jpg") || n.endsWith(".gif"); }

void refreshFiles() {
  files.clear();
  Dir d = LittleFS.openDir("/bg");
  while (d.next()) {
    String n = d.fileName();
    if (isMedia(n)) files.push_back({n, (uint32_t)d.fileSize()});
  }
  std::sort(files.begin(), files.end(), [](const FileInfo &a, const FileInfo &b) { return a.name < b.name; });
}
bool fileExists(const String &n) {
  for (auto &f : files) if (f.name == n) return true;
  return false;
}
String sanitizeName(String n) {
  int slash = n.lastIndexOf('/'); if (slash >= 0) n = n.substring(slash + 1);
  slash = n.lastIndexOf('\\'); if (slash >= 0) n = n.substring(slash + 1);
  n.toLowerCase();
  if (n.endsWith(".jpeg")) n = n.substring(0, n.length() - 5) + ".jpg";
  String out;
  for (size_t i = 0; i < n.length(); i++) {
    char c = n[i];
    if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.') out += c;
  }
  if (!isMedia(out) || out.length() < 5 || out.length() > 28 || out[0] == '.') return "";
  return out;
}

// ---------------------------------------------------------------- saat maskesi ve bindirme
static inline bool lAt(const Layer &l, int x, int y) {
  y -= l.y0;
  if ((unsigned)y >= (unsigned)l.rows || (unsigned)x >= W) return false;
  return l.mask[y * (W / 8) + (x >> 3)] & (0x80 >> (x & 7));
}
// neon parıltısı: 2 = yakın, 1 = uzak, 0 = yok
static inline uint8_t glowAt(const Layer &l, int x, int y) {
  if (lAt(l, x - 2, y) || lAt(l, x + 2, y) || lAt(l, x, y - 2) || lAt(l, x, y + 2) ||
      lAt(l, x - 1, y - 1) || lAt(l, x + 1, y + 1) || lAt(l, x + 1, y - 1) || lAt(l, x - 1, y + 1)) return 2;
  if (lAt(l, x - 4, y) || lAt(l, x + 4, y) || lAt(l, x, y - 4) || lAt(l, x, y + 4) ||
      lAt(l, x - 3, y - 3) || lAt(l, x + 3, y + 3) || lAt(l, x + 3, y - 3) || lAt(l, x - 3, y + 3)) return 1;
  return 0;
}
static inline void putA(uint16_t &px, uint16_t c, uint8_t a) { px = a >= 32 ? c : blendBE(px, c, a); }

// Radar saat: renk merkeze uzaklığa göre (dış yay pembe, dakika yayı mor, çentik/ışın camgöbeği, rakamlar saat rengi)
static inline uint16_t radarCol(int x, int y, uint16_t inner) {
  const int dx = x - gCX, dy = y - gCY, d2 = dx * dx + dy * dy;
  if (d2 >= gRadD2[0]) return gRadBE[0];
  if (d2 >= gRadD2[1]) return gRadBE[1];
  if (d2 >= gRadD2[2]) return gRadBE[2];
  return inner;
}
static void overlayLayer(const Layer &l, bool isClock, uint16_t *px, int x0, int y, int w) {
  if (!l.on || !l.mask || l.bot < l.top) return;
  const bool glitch = isClock && gGlitch;
  const int pad = l.mode == CM_NEON ? 4 : (glitch ? 6 : SH);
  if (y < l.top - pad || y > l.bot + pad) return;
  const uint8_t A = gForce ? 32 : (l.alpha * 32 + 50) / 100;
  const bool neon = !gForce && l.mode == CM_NEON;
  const bool rainbow = !gForce && l.mode == CM_RAINBOW && gRainLUT;
  const uint16_t fc = gForce ? gForceBE : l.colBE;
  const uint16_t core = neon ? l.neonBE : fc;
  const bool radar = isClock && !gForce && l.mode == CM_SOLID && cfg.clockStyle == ST_RADAR;
  const int my = y - l.y0;
  const int off = (glitch && my >= 0 && my < MASK_ROWS) ? gOffX[my] : 0;
  static const uint16_t MAGENTA_BE = 0x1FF8, CYAN_BE = 0xFF07;
  for (int i = 0; i < w; i++) {
    const int x = x0 + i;
    if (x < 0 || x >= W) continue;
    const int xm = x - off;
    if (lAt(l, xm, y)) { putA(px[i], rainbow ? gRainLUT[x] : (radar ? radarCol(x, y, core) : core), A); continue; }
    if (gForce) continue;
    if (glitch) {
      if (lAt(l, xm - 5, y)) { px[i] = MAGENTA_BE; continue; }
      if (lAt(l, xm + 5, y)) { px[i] = CYAN_BE; continue; }
    }
    if (neon) {
      const uint8_t g = glowAt(l, xm, y);
      if (g) px[i] = blendBE(px[i], rainbow ? gRainLUT[x] : fc, (g == 2 ? 22 : 11) * A / 32);
      continue;
    }
    if (cfg.shadow && lAt(l, xm - SH, y - SH)) putA(px[i], gShadowBE, A);
  }
}

// Bir satır pikselin (big-endian RGB565) üstüne tarih, yazı ve saati bindirir
static void overlayLine(uint16_t *px, int x0, int y, int w) {
  if (y < 0 || y >= H) return;
  overlayLayer(L[LY_DATE], false, px, x0, y, w);
  overlayLayer(L[LY_TEXT], false, px, x0, y, w);
  overlayLayer(L[LY_CLOCK], true, px, x0, y, w);
}

// Hazır bir arabelleğe doğrudan çizen 1-bit sprite (ayrıca bellek ayırmaz)
class MaskSprite : public TFT_eSprite {
 public:
  MaskSprite() : TFT_eSprite(&tft) { setColorDepth(1); }
  ~MaskSprite() { detach(); }
  void attach(uint8_t *buf, int w, int h) {
    _iwidth = _dwidth = _bitwidth = w;
    _iheight = _dheight = h;
    cursor_x = cursor_y = 0;
    _sx = _sy = 0; _sw = w; _sh = h; _scolor = 0;
    _img8 = _img8_1 = _img8_2 = buf;
    _img = (uint16_t *)buf; _img4 = buf;
    _created = true;
    rotation = 0;
    setViewport(0, 0, w, h);
    setPivot(w / 2, h / 2);
    setTextColor(1);
    setTextSize(1);
  }
  void detach() {
    _created = false;
    _img8 = _img8_1 = _img8_2 = nullptr; _img = nullptr; _img4 = nullptr;
  }
};

static void scanInk(Layer &l) {
  l.top = H; l.bot = -1;
  for (int r = 0; r < l.rows; r++) {
    const uint8_t *row = l.mask + r * (W / 8);
    for (int b = 0; b < W / 8; b++) if (row[b]) {
      const int y = r + l.y0;
      if (y < l.top) l.top = y;
      if (y > l.bot) l.bot = y;
      break;
    }
  }
}
static void dropLayer(Layer &l, uint8_t *&buf) {
  free(buf); buf = nullptr;
  l.mask = nullptr; l.rows = 0; l.on = false; l.top = H; l.bot = -1;
}

// Yazı/tarih boyutu: 0 modern (Font 2/4), 1 retro (piksel Font 1 büyütülmüş)
static void pickFont(uint8_t style, uint8_t size, int &font, int &mul, int &h) {
  size = constrain(size, 1, 4) - 1;
  if (style == 1) {
    static const uint8_t M[4] = {2, 3, 4, 6};
    font = 1; mul = M[size]; h = 8 * mul;
  } else {
    static const uint8_t F[4] = {2, 4, 2, 4}, M[4] = {1, 1, 2, 2}, HH[4] = {16, 26, 32, 52};
    font = F[size]; mul = M[size]; h = HH[size];
  }
}

// Tek satırlık yazıyı (cx,cy merkezli) katmana çizer; çok genişse küçültür
static void buildLine(Layer &l, uint8_t *&buf, const String &s, int cx, int cy, uint8_t style, uint8_t size) {
  int font, mul, fh;
  for (;;) {
    pickFont(style, size, font, mul, fh);
    tft.setTextSize(mul);
    const int tw = tft.textWidth(s, font);
    tft.setTextSize(1);
    if (tw <= W - 4 || size <= 1) break;
    size--;
  }
  const int rows = fh + 4;
  if (!buf || l.rows != rows) {
    free(buf);
    buf = (uint8_t *)malloc(rows * (W / 8));
    if (!buf) { dropLayer(l, buf); return; }
  }
  l.mask = buf; l.rows = rows;
  memset(buf, 0, rows * (W / 8));
  l.y0 = constrain(cy - rows / 2, 0, H - rows);
  MaskSprite spr;
  spr.attach(buf, W, rows);
  spr.setTextSize(mul);
  spr.setTextDatum(MC_DATUM);
  spr.drawString(s, cx, cy - l.y0, font);
  spr.detach();
  l.on = true;
  scanInk(l);
}

void buildText() {
  const String &t = gTextOverride.length() ? gTextOverride : cfg.text;
  if (!t.length()) { dropLayer(L[LY_TEXT], gTextMask); return; }
  buildLine(L[LY_TEXT], gTextMask, t, cfg.textX, cfg.textY, cfg.textFont, cfg.textSize);
}

static const char *DAY_TR[7] = {"Paz", "Pzt", "Sal", "Car", "Per", "Cum", "Cmt"};
static const char *DAY_FULL[7] = {"Pazar", "Pazartesi", "Sali", "Carsamba", "Persembe", "Cuma", "Cumartesi"};
static const char *MON_TR[12] = {"Ocak", "Subat", "Mart", "Nisan", "Mayis", "Haziran", "Temmuz", "Agustos", "Eylul", "Ekim", "Kasim", "Aralik"};

static String makeDate(bool valid, const struct tm *t) {
  if (!valid) return String(DEVICE_NAME);
  char b[32];
  const char *d = DAY_TR[t->tm_wday % 7];
  switch (cfg.dateFmt) {
    case 1: snprintf(b, sizeof(b), "%02d.%02d.%04d", t->tm_mday, t->tm_mon + 1, t->tm_year + 1900); break;
    case 2: snprintf(b, sizeof(b), "%s %02d.%02d", d, t->tm_mday, t->tm_mon + 1); break;
    case 3: snprintf(b, sizeof(b), "%d %s", t->tm_mday, MON_TR[t->tm_mon % 12]); break;
    case 4: snprintf(b, sizeof(b), "%s", DAY_FULL[t->tm_wday % 7]); break;
    default: snprintf(b, sizeof(b), "%s %02d.%02d.%04d", d, t->tm_mday, t->tm_mon + 1, t->tm_year + 1900);
  }
  return String(b);
}

// Tarih katmanı; metin değiştiyse true döner
bool buildDate(bool valid, const struct tm *t) {
  Layer &l = L[LY_DATE];
  const String s = cfg.dateOn ? makeDate(valid, t) : String("");
  if (s == gDateStr && (l.on || !s.length())) return false;
  gDateStr = s;
  if (!s.length()) { dropLayer(l, gDateMask); return true; }
  buildLine(l, gDateMask, s, cfg.dateX, cfg.dateY, cfg.dateFont, cfg.dateSize);
  return true;
}

// --- yazı biçimleri (glyph) ---
static const uint8_t SEG_DIGITS[10] = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};
static const uint8_t LED_FONT[11][7] = {
  {0x0E,0x11,0x13,0x15,0x19,0x11,0x0E}, {0x04,0x0C,0x04,0x04,0x04,0x04,0x0E},
  {0x0E,0x11,0x01,0x02,0x04,0x08,0x1F}, {0x1F,0x02,0x04,0x02,0x01,0x11,0x0E},
  {0x02,0x06,0x0A,0x12,0x1F,0x02,0x02}, {0x1F,0x10,0x1E,0x01,0x01,0x11,0x0E},
  {0x06,0x08,0x10,0x1E,0x11,0x11,0x0E}, {0x1F,0x01,0x02,0x04,0x08,0x08,0x08},
  {0x0E,0x11,0x11,0x0E,0x11,0x11,0x0E}, {0x0E,0x11,0x11,0x0F,0x01,0x02,0x0C},
  {0x00,0x00,0x00,0x1F,0x00,0x00,0x00}};
int SEG_W = 46, SEG_H = 96, SEG_T = 11, LED_P = 9;
int SEG_CW = 16, SEG_SQ = 10, SEG_G = 6, LED_G = 7;   // iki nokta genişliği/karesi, boşluklar
int gClassicFont = 8;

static void fillQuad(TFT_eSprite &s, int x0, int y0, int x1, int y1, int x2, int y2, int x3, int y3) {
  s.fillTriangle(x0, y0, x1, y1, x2, y2, 1);
  s.fillTriangle(x0, y0, x2, y2, x3, y3, 1);
}
static void thickLine(TFT_eSprite &s, float x0, float y0, float x1, float y1, float w) {
  float dx = x1 - x0, dy = y1 - y0, len = sqrtf(dx * dx + dy * dy);
  if (len < 0.5f) return;
  float nx = -dy / len * w / 2, ny = dx / len * w / 2;
  fillQuad(s, x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny);
  s.fillCircle(x1, y1, (int)(w / 2), 1);
}
// 7 segment: eğik (italik) altıgen segmentler
static void segPoly(TFT_eSprite &s, int ox, int oy, const float *px, const float *py) {
  int X[6], Y[6];
  for (int i = 0; i < 6; i++) {
    X[i] = ox + px[i] + (SEG_H / 2 - py[i]) * 0.14f;
    Y[i] = oy + py[i];
  }
  for (int i = 1; i < 5; i++) s.fillTriangle(X[0], Y[0], X[i], Y[i], X[i + 1], Y[i + 1], 1);
}
static void segH(TFT_eSprite &s, int ox, int oy, float x0, float x1, float yc) {
  const float t = SEG_T / 2.0f;
  const float px[6] = {x0, x0 + t, x1 - t, x1, x1 - t, x0 + t};
  const float py[6] = {yc, yc - t, yc - t, yc, yc + t, yc + t};
  segPoly(s, ox, oy, px, py);
}
static void segV(TFT_eSprite &s, int ox, int oy, float xc, float y0, float y1) {
  const float t = SEG_T / 2.0f;
  const float px[6] = {xc, xc + t, xc + t, xc, xc - t, xc - t};
  const float py[6] = {y0, y0 + t, y1 - t, y1, y1 - t, y0 + t};
  segPoly(s, ox, oy, px, py);
}
static void drawSegDigit(TFT_eSprite &s, uint8_t bits, int ox, int oy) {
  const float t = SEG_T / 2.0f, g = 1.5f, w = SEG_W, h = SEG_H;
  if (bits & 0x01) segH(s, ox, oy, t + g, w - t - g, t);
  if (bits & 0x02) segV(s, ox, oy, w - t, t + g, h / 2 - g);
  if (bits & 0x04) segV(s, ox, oy, w - t, h / 2 + g, h - t - g);
  if (bits & 0x08) segH(s, ox, oy, t + g, w - t - g, h - t);
  if (bits & 0x10) segV(s, ox, oy, t, h / 2 + g, h - t - g);
  if (bits & 0x20) segV(s, ox, oy, t, t + g, h / 2 - g);
  if (bits & 0x40) segH(s, ox, oy, t + g, w - t - g, h / 2);
}

static int glyphW(TFT_eSprite &s, uint8_t st, char c) {
  switch (st) {
    case ST_SEGMENT: return c == ':' ? SEG_CW : SEG_W;
    case ST_LED: return c == ':' ? LED_P : 5 * LED_P;
    default: { char b[2] = {c, 0}; return s.textWidth(b, gClassicFont); }
  }
}
static int glyphH(TFT_eSprite &s, uint8_t st) {
  switch (st) {
    case ST_SEGMENT: return SEG_H;
    case ST_LED: return 7 * LED_P;
    default: return s.fontHeight(gClassicFont);
  }
}
static int glyphGap(uint8_t st) {
  switch (st) {
    case ST_SEGMENT: return SEG_G;
    case ST_LED: return LED_G;
    default: return gClassicFont == 8 ? -6 : 0;
  }
}
static void drawGlyph(TFT_eSprite &s, uint8_t st, char c, int x, int y) {
  switch (st) {
    case ST_SEGMENT:
      if (c == ':') {
        const int sq = SEG_SQ;
        for (int k = 0; k < 2; k++) {
          const int cy = y + (k == 0 ? SEG_H * 3 / 10 : SEG_H * 7 / 10);
          const int sx = (SEG_H / 2 - (cy - y)) * 0.14f;
          fillQuad(s, x + 3 + sx, cy - sq / 2, x + 3 + sq + sx, cy - sq / 2, x + 3 + sq + sx, cy + sq / 2, x + 3 + sx, cy + sq / 2);
        }
      } else if (c >= '0' && c <= '9') drawSegDigit(s, SEG_DIGITS[c - '0'], x, y);
      else if (c == '-') drawSegDigit(s, 0x40, x, y);
      break;
    case ST_LED: {
      if (c == ':') {
        s.fillCircle(x + LED_P / 2, y + 2 * LED_P + LED_P / 2, LED_P / 2 - 1, 1);
        s.fillCircle(x + LED_P / 2, y + 4 * LED_P + LED_P / 2, LED_P / 2 - 1, 1);
        break;
      }
      const int gi = (c >= '0' && c <= '9') ? c - '0' : 10;
      for (int r = 0; r < 7; r++)
        for (int k = 0; k < 5; k++)
          if (LED_FONT[gi][r] & (0x10 >> k)) s.fillCircle(x + k * LED_P + LED_P / 2, y + r * LED_P + LED_P / 2, LED_P / 2 - 1, 1);
      break;
    }
    default: s.drawChar(c, x, y, gClassicFont);
  }
}

// Bir dizi glyph'i ortalayarak çizer; değişen haneler p<1 iken aşağıdan yukarı kayar.
static void drawRow(TFT_eSprite &s, uint8_t st, const char *cur, const char *prev, float p, int top, bool colonOn) {
  const int n = strlen(cur), gap = glyphGap(st), gh = glyphH(s, st);
  int wds[8], total = 0;
  for (int i = 0; i < n; i++) { wds[i] = glyphW(s, st, cur[i]); total += wds[i]; }
  total += gap * (n - 1);
  int x = gCX - total / 2;
  const int sy = top - MASK_Y0;
  for (int i = 0; i < n; i++) {
    const char c = cur[i];
    if (!(c == ':' && !colonOn)) {
      if (p < 1.0f && prev && prev[i] && prev[i] != c) {
        const float e = smooth01(p);
        s.setViewport(x - 2, sy, wds[i] + 16, gh, true);   // italik taşma payı
        drawGlyph(s, st, prev[i], 2, (int)(-e * gh));
        drawGlyph(s, st, c, 2, (int)((1 - e) * gh));
        s.resetViewport();
      } else {
        drawGlyph(s, st, c, x, sy);
      }
    }
    x += wds[i] + gap;
  }
}

static void drawAnalog(TFT_eSprite &s, bool valid, const struct tm *t) {
  const float k = min(cfg.clockSize, (uint8_t)120) / 100.0f;   // 160 satırlık maskeye sığsın
  const float cx = gCX, cy = gCY - MASK_Y0, R = 64 * k;
  for (int r = 0; r < 3; r++) s.drawCircle(cx, cy, R + r, 1);
  for (int i = 0; i < 60; i++) {
    const float a = i * 6 * DEG_TO_RAD, sa = sinf(a), ca = -cosf(a);
    if (i % 5 == 0) {
      const float r0 = (i % 15 == 0) ? R - 15 * k : R - 10 * k;
      thickLine(s, cx + sa * r0, cy + ca * r0, cx + sa * (R - 4 * k), cy + ca * (R - 4 * k), max(2.0f, (i % 15 == 0 ? 5 : 3) * k));
    } else {
      s.fillCircle(cx + sa * (R - 5 * k), cy + ca * (R - 5 * k), 0, 1);
    }
  }
  if (valid) {
    const float sec = t->tm_sec, mn = t->tm_min + (cfg.seconds ? sec / 60.0f : 0), hr = (t->tm_hour % 12) + mn / 60.0f;
    const float ah = hr * 30 * DEG_TO_RAD, am = mn * 6 * DEG_TO_RAD;
    thickLine(s, cx - sinf(ah) * 8 * k, cy + cosf(ah) * 8 * k, cx + sinf(ah) * 36 * k, cy - cosf(ah) * 36 * k, max(3.0f, 7 * k));
    thickLine(s, cx - sinf(am) * 10 * k, cy + cosf(am) * 10 * k, cx + sinf(am) * 54 * k, cy - cosf(am) * 54 * k, max(2.0f, 5 * k));
    if (cfg.seconds) {
      const float as = sec * 6 * DEG_TO_RAD;
      thickLine(s, cx - sinf(as) * 14 * k, cy + cosf(as) * 14 * k, cx + sinf(as) * 58 * k, cy - cosf(as) * 58 * k, max(1.5f, 2 * k));
    }
  }
  s.fillCircle(cx, cy, max(2.0f, 5 * k), 1);
}

// Radar stili (açılış animasyonu gibi): dış yay saat, iç yay dakika, dönen ışın saniye,
// ışının arkasında sönen çentik izi ve her saniye büyüyen nabız halkası
static void radarArc(TFT_eSprite &s, float cx, float cy, float r, float w, float frac, bool track) {
  const float end = 360 * frac;
  for (float a = 0; a <= end; a += 1.5f) {
    const float rad = (a - 90) * DEG_TO_RAD;
    s.fillCircle(cx + cosf(rad) * r, cy + sinf(rad) * r, w / 2, 1);
  }
  if (frac > 0) {   // uçta parlak düğme
    const float rad = (end - 90) * DEG_TO_RAD;
    s.fillCircle(cx + cosf(rad) * r, cy + sinf(rad) * r, w / 2 + 2, 1);
  }
  if (track)
    for (float a = end + 6; a < 360; a += 6) {
      const float rad = (a - 90) * DEG_TO_RAD;
      s.drawPixel(cx + cosf(rad) * r, cy + sinf(rad) * r, 1);
    }
}
static void drawRadar(TFT_eSprite &s, bool valid, const struct tm *t) {
  const float k = min(cfg.clockSize, (uint8_t)100) / 100.0f;   // 160 satırlık maskeye sığsın
  const float cx = gCX, cy = gCY - MASK_Y0, R = 76 * k;
  gRadD2[0] = (int)((R - 5 * k) * (R - 5 * k));
  gRadD2[1] = (int)((R - 12 * k) * (R - 12 * k));
  gRadD2[2] = (int)((R * 0.4f) * (R * 0.4f));
  const int sec = valid ? t->tm_sec : 0;
  const float mn = valid ? t->tm_min + sec / 60.0f : 0, hr = valid ? (t->tm_hour % 12) + mn / 60.0f : 0;
  radarArc(s, cx, cy, R - 2 * k, max(2.0f, 4 * k), hr / 12.0f, true);
  radarArc(s, cx, cy, R - 9 * k, max(2.0f, 3 * k), mn / 60.0f, true);
  // çentikler: ışının arkasında son 12 saniye uzun, sonra kısalıp sönüyor
  const float tr = R - 15 * k;
  for (int i = 0; i < 60; i++) {
    const float a = (i * 6 - 90) * DEG_TO_RAD, ca = cosf(a), sa = sinf(a);
    const int age = (sec - i + 60) % 60;
    if (valid && age < 12) {
      const float len = (3 + 8 * (1 - age / 12.0f)) * k;
      thickLine(s, cx + ca * (tr - len), cy + sa * (tr - len), cx + ca * tr, cy + sa * tr, max(1.5f, (age < 4 ? 3 : 2) * k));
    } else if (i % 5 == 0) {
      thickLine(s, cx + ca * (tr - 4 * k), cy + sa * (tr - 4 * k), cx + ca * tr, cy + sa * tr, max(1.5f, 2 * k));
    } else {
      s.drawPixel(cx + ca * tr, cy + sa * tr, 1);
    }
  }
  if (valid) {
    // tarama ışını: önde dolu çizgi, arkada gittikçe seyrelen noktalı çizgiler
    const float r0 = R * 0.5f, r1 = tr - 2;
    for (int j = 0; j < 7; j++) {
      const float a = (sec * 6 - j * 2.2f - 90) * DEG_TO_RAD, ca = cosf(a), sa = sinf(a);
      const float stepR = j == 0 ? 1 : 1 + j;
      for (float r = r0; r <= r1; r += stepR) s.drawPixel(cx + ca * r, cy + sa * r, 1);
    }
    {
      const float a = (sec * 6 - 90) * DEG_TO_RAD;
      thickLine(s, cx + cosf(a) * r0, cy + sinf(a) * r0, cx + cosf(a) * r1, cy + sinf(a) * r1, max(2.0f, 2 * k));
      s.fillCircle(cx + cosf(a) * r1, cy + sinf(a) * r1, max(2.0f, 3 * k), 1);
    }
    // nabız halkası (kesik çizgi), her saniye bir adım büyür
    const float pr = R * (0.44f + 0.09f * (sec % 3));
    for (float a = 0; a < 360; a += 10)
      for (float b = 0; b < 5; b += 1) {
        const float rad = (a + b - 90) * DEG_TO_RAD;
        s.drawPixel(cx + cosf(rad) * pr, cy + sinf(rad) * pr, 1);
      }
  }
  // ortada saat:dakika ve saniye
  s.setTextDatum(MC_DATUM);
  s.setTextColor(1);
  const int font = k >= 0.75f ? 4 : 2;
  s.drawString(gCurHM, cx, cy - 6 * k, font);
  if (valid) {
    char ss[3]; snprintf(ss, sizeof(ss), "%02d", sec);
    s.drawString(ss, cx, cy + 17 * k, 2);
  }
  s.setTextDatum(TL_DATUM);
}

// Klasik stil: hedef yüksekliğe ve genişliğe sığan en büyük fontu seç
static void chooseClassic(TFT_eSprite &s, const char *str, float targetH) {
  static const uint8_t F[4] = {8, 6, 4, 2};
  const int n = strlen(str);
  for (int i = 0; i < 4; i++) {
    gClassicFont = F[i];
    if (i < 3 && s.fontHeight(F[i]) > targetH * 1.08f) continue;
    int total = 0;
    for (int j = 0; j < n; j++) total += glyphW(s, ST_CLASSIC, str[j]);
    total += glyphGap(ST_CLASSIC) * (n - 1);
    if (total <= W - 4 || i == 3) return;
  }
}

void buildMask(bool valid, const struct tm *t, float p) {
  Layer &l = L[LY_CLOCK];
  const int pad = 6;
  const int oldY0 = l.top, oldY1 = l.bot;
  memset(gMask, 0, sizeof(gMask));
  gCX = W / 2 + cfg.posX;
  gCY = CLOCK_CY + cfg.posY;
  MASK_Y0 = constrain(gCY - MASK_ROWS / 2, 0, H - MASK_ROWS);
  l.mask = gMask; l.rows = MASK_ROWS; l.y0 = MASK_Y0;
  l.on = cfg.showClock;
  l.top = H; l.bot = -1;
  const float k = cfg.clockSize / 100.0f;
  const bool longStr = strlen(gCurHM) > 5;        // saniyeli
  const float b = longStr ? 0.65f : 1.0f;
  SEG_W = max(8, (int)lroundf((longStr ? 29 : 46) * k));
  SEG_H = max(16, (int)lroundf((longStr ? 62 : 96) * k));
  SEG_T = max(3, (int)lroundf((longStr ? 8 : 11) * k));
  LED_P = max(3, (int)lroundf((longStr ? 6 : 9) * k));
  SEG_CW = max(5, (int)lroundf(16 * b * k));
  SEG_SQ = max(3, (int)lroundf(10 * b * k));
  SEG_G = max(2, (int)lroundf(6 * k));
  LED_G = max(2, (int)lroundf(7 * k));

  if (cfg.showClock) {
    MaskSprite spr;
    spr.attach(gMask, W, MASK_ROWS);
    const uint8_t st = cfg.clockStyle;
    const bool colonOn = !(cfg.blink && valid && (t->tm_sec & 1));
    if (st == ST_ANALOG) {
      drawAnalog(spr, valid, t);
    } else if (st == ST_RADAR) {
      drawRadar(spr, valid, t);
    } else if (st == ST_STACKED) {
      char a[3] = {gCurHM[0], gCurHM[1], 0}, bb[3] = {gCurHM[3], gCurHM[4], 0};
      char pa[3] = {gPrevHM[0], gPrevHM[1], 0}, pb[3] = {gPrevHM[3], gPrevHM[4], 0};
      chooseClassic(spr, "00", 75 * k);
      const int gh = glyphH(spr, ST_CLASSIC);
      drawRow(spr, ST_CLASSIC, a, pa, p, gCY - gh - 1, true);
      drawRow(spr, ST_CLASSIC, bb, pb, p, gCY + 2, true);
    } else {
      if (st == ST_CLASSIC) chooseClassic(spr, gCurHM, (longStr ? 48 : 75) * k);
      const int gh = glyphH(spr, st);
      drawRow(spr, st, gCurHM, gPrevHM, p, gCY - gh / 2, colonOn);
    }
    spr.detach();
    scanInk(l);
  }

  int a0 = min(oldY0, l.top) - pad, a1 = max(oldY1, l.bot) + pad;
  dirtyY0 = max(0, a0); dirtyY1 = min(H - 1, a1);
}

// ---------------------------------------------------------------- arka planlar
void drawGradientRows(int y0, int y1) {
  tft.startWrite();
  for (int y = y0; y <= y1; y++) {
    float f = y / (float)(H - 1);
    uint16_t c = be16(tft.color565(12 + 50 * f, 16 + 4 * f, 48 + 50 * f));
    dimLine(&c, 1);
    for (int i = 0; i < W; i++) lineBuf[i] = c;
    overlayLine(lineBuf, 0, y, W);
    tft.setAddrWindow(0, y, W, 1);
    tft.pushPixels(lineBuf, W);
  }
  tft.endWrite();
}

// Alarm: düz renk zemin + ters renk saat
void drawSolidScreen(uint16_t bg, uint16_t fg) {
  gForce = true; gForceBE = be16(fg);
  const uint16_t b = be16(bg);
  tft.startWrite();
  for (int y = 0; y < H; y++) {
    for (int i = 0; i < W; i++) lineBuf[i] = b;
    overlayLine(lineBuf, 0, y, W);
    tft.setAddrWindow(0, y, W, 1);
    tft.pushPixels(lineBuf, W);
  }
  tft.endWrite();
  gForce = false;
}

bool jpgOut(int16_t x, int16_t y, uint16_t w, uint16_t h, uint16_t *bmp) {
  if (y >= H || y > jpgY1) return false;          // istenen satırlar bitti: çözmeyi durdur
  if (y + h - 1 < jpgY0) return true;
  for (int r = 0; r < h; r++) { dimLine(bmp + r * w, w); overlayLine(bmp + r * w, x, y + r, w); }
  tft.pushImage(x, y, w, h, bmp);
  return true;
}

// GIF dosya geri çağrıları (LittleFS)
void *gifOpen(const char *fname, int32_t *pSize) {
  gifFile = LittleFS.open(fname, "r");
  if (!gifFile) return nullptr;
  *pSize = gifFile.size();
  return (void *)&gifFile;
}
void gifClose(void *handle) {
  File *f = static_cast<File *>(handle);
  if (f) f->close();
}
int32_t gifRead(GIFFILE *pFile, uint8_t *pBuf, int32_t iLen) {
  File *f = static_cast<File *>(pFile->fHandle);
  int32_t n = iLen;
  if ((pFile->iSize - pFile->iPos) < iLen) n = pFile->iSize - pFile->iPos - 1;  // kütüphane önerisi
  if (n <= 0) return 0;
  n = (int32_t)f->read(pBuf, n);
  pFile->iPos = f->position();
  return n;
}
int32_t gifSeek(GIFFILE *pFile, int32_t iPosition) {
  File *f = static_cast<File *>(pFile->fHandle);
  f->seek(iPosition);
  pFile->iPos = (int32_t)f->position();
  return pFile->iPos;
}
void gifDraw(GIFDRAW *pDraw) {
  int iWidth = pDraw->iWidth;
  if (iWidth + pDraw->iX > W) iWidth = W - pDraw->iX;
  const int y = pDraw->iY + pDraw->y;
  if (y >= H || pDraw->iX >= W || iWidth < 1) return;
  uint16_t *pal = pDraw->pPalette;
  uint8_t *s = pDraw->pPixels;

  if (pDraw->ucDisposalMethod == 2) {
    for (int x = 0; x < iWidth; x++) if (s[x] == pDraw->ucTransparent) s[x] = pDraw->ucBackground;
    pDraw->ucHasTransparency = 0;
  }
  if (pDraw->ucHasTransparency) {
    const uint8_t t = pDraw->ucTransparent;
    int x = 0;
    while (x < iWidth) {
      while (x < iWidth && s[x] == t) x++;
      int start = x, cnt = 0;
      while (x < iWidth && s[x] != t) lineBuf[cnt++] = pal[s[x++]];
      if (cnt) {
        dimLine(lineBuf, cnt);
        overlayLine(lineBuf, pDraw->iX + start, y, cnt);
        tft.setAddrWindow(pDraw->iX + start, y, cnt, 1);
        tft.pushPixels(lineBuf, cnt);
      }
    }
  } else {
    for (int x = 0; x < iWidth; x++) lineBuf[x] = pal[s[x]];
    dimLine(lineBuf, iWidth);
    overlayLine(lineBuf, pDraw->iX, y, iWidth);
    tft.setAddrWindow(pDraw->iX, y, iWidth, 1);
    tft.pushPixels(lineBuf, iWidth);
  }
}

int gGifErr = 0;
uint16_t gGifFails = 0;
#define GIF_MIN_FREE 5000          // GIF açıkken Wi-Fi için bırakılacak en az bellek
static void dropLayersForGif() {
  dropLayer(L[LY_DATE], gDateMask); dropLayer(L[LY_TEXT], gTextMask);
  free(gRainLUT); gRainLUT = nullptr;
}
static void rebuildLayers() {
  buildText();
  gDateStr = "\x01";
  time_t now = time(nullptr); struct tm tmv; localtime_r(&now, &tmv);
  buildDate(now > 1700000000, &tmv);
  updateRainbow();
}

void closeBackground() {
  if (gif) { gif->close(); delete gif; gif = nullptr; }
  bgType = BG_NONE;
}

void showBackground(const String &name) {
  closeBackground();
  shownAt = millis();
  bgName = "";
  if (name.length() && fileExists(name)) {
    String path = "/bg/" + name;
    if (name.endsWith(".gif")) {
      // GIF ~24 KB'lık tek parça ister: önce küçük katmanları boşalt ki en büyük boş blok GIF'e kalsın
      dropLayersForGif();
      gif = new (std::nothrow) AnimatedGIF();
      if (gif) gif->begin(BIG_ENDIAN_PIXELS);
      bool ok = gif && gif->open(path.c_str(), gifOpen, gifClose, gifRead, gifSeek, gifDraw);
      gGifErr = !gif ? -100 : (ok ? 0 : gif->getLastError());
      if (gif && !ok) { delete gif; gif = nullptr; }
      rebuildLayers();
      if (ok && ESP.getFreeHeap() < GIF_MIN_FREE) {   // Wi-Fi'ye yer kalmadı: çökmektense GIF'i bırak
        gif->close(); delete gif; gif = nullptr; ok = false; gGifErr = -101;
      }
      if (ok) {
        bgType = BG_GIF; bgName = name; nextFrameAt = 0;
        tft.fillScreen(TFT_BLACK);
        return;
      }
      Serial.printf("GIF acilamadi, heap=%u\n", ESP.getFreeHeap());
    } else {
      jpgY0 = 0; jpgY1 = H - 1;
      if (TJpgDec.drawFsJpg(0, 0, path.c_str(), LittleFS) == JDR_OK) {
        bgType = BG_JPG; bgName = name;
        return;
      }
    }
  }
  bgType = BG_NONE;
  drawGradientRows(0, H - 1);
}

void redrawRows(int y0, int y1) {
  if (y1 < y0) return;
  if (bgType == BG_NONE) {
    drawGradientRows(y0, y1);
  } else if (bgType == BG_JPG) {
    jpgY0 = y0; jpgY1 = y1;
    TJpgDec.drawFsJpg(0, 0, ("/bg/" + bgName).c_str(), LittleFS);
    jpgY0 = 0; jpgY1 = H - 1;
  }
  // GIF: sonraki karede zaten yeniden çiziliyor
}
void redrawDirty() { redrawRows(dirtyY0, dirtyY1); }

// Ekranı baştan kur (arka plan + saat)
void refreshScreen() {
  buildText();
  gDateStr = "\x01";
  { time_t now = time(nullptr); struct tm tmv; localtime_r(&now, &tmv); buildDate(now > 1700000000, &tmv); }
  lastKey = -99; lastSec = -1; L[LY_CLOCK].top = H; L[LY_CLOCK].bot = -1;
  showBackground(bgName.length() ? bgName : (cfg.current.length() ? cfg.current : (files.empty() ? String("") : files[0].name)));
}

// ---------------------------------------------------------------- ekranlar
void drawCenterText(const char *s, int y, int font, uint16_t color) {
  tft.setTextDatum(TC_DATUM);
  tft.setTextColor(color);
  tft.drawString(s, W / 2, y, font);
}

void drawInfoScreen(const char *title, const char *l1, const char *l2, const char *l3) {
  for (auto &l : L) l.on = false;   // bilgi ekranında saat/tarih/yazı yok
  drawGradientRows(0, H - 1);
  drawCenterText(title, 50, 4, TFT_WHITE);
  if (l1) drawCenterText(l1, 105, 4, TFT_CYAN);
  if (l2) drawCenterText(l2, 145, 2, TFT_LIGHTGREY);
  if (l3) drawCenterText(l3, 170, 4, TFT_YELLOW);
  lastKey = -99;
}

// ---------------------------------------------------------------- açılış animasyonu
void bootAnimation() {
  tft.fillScreen(TFT_BLACK);
  randomSeed(ESP.getChipId() ^ micros());
  const uint32_t t0 = millis();

  // 1) hiperuzay: merkezden kaçan yıldız çizgileri
  {
    const int N = 70;
    struct Star { float x, y, z; int16_t px, py, qx, qy; } st[N];
    for (int i = 0; i < N; i++) {
      st[i].x = random(-1000, 1000) / 1000.0f; st[i].y = random(-1000, 1000) / 1000.0f;
      st[i].z = random(200, 1000) / 1000.0f; st[i].px = st[i].qx = -1;
    }
    for (;;) {
      const uint32_t e = millis() - t0;
      if (e >= 1150) break;
      setBacklight(min<uint32_t>(255, e * 255 / 400));
      const float speed = 0.004f + 0.05f * (e / 1150.0f) * (e / 1150.0f);
      tft.startWrite();
      for (int i = 0; i < N; i++) {
        Star &s = st[i];
        if (s.px >= 0) tft.drawLine(s.qx, s.qy, s.px, s.py, TFT_BLACK);
        const float z0 = s.z;
        s.z -= speed;
        if (s.z <= 0.05f) {
          s.x = random(-1000, 1000) / 1000.0f; s.y = random(-1000, 1000) / 1000.0f; s.z = 1; s.px = -1;
          continue;
        }
        const int x1 = 120 + s.x / s.z * 120, y1 = 120 + s.y / s.z * 120;
        const int x0 = 120 + s.x / z0 * 120, y0 = 120 + s.y / z0 * 120;
        if (x1 < -40 || x1 > 280 || y1 < -40 || y1 > 280) { s.z = 1; s.px = -1; continue; }
        const uint8_t v = 255 * (1 - s.z * 0.7f);
        tft.drawLine(x0, y0, x1, y1, tft.color565(v * 0.7f, v * 0.85f, v));
        s.qx = x0; s.qy = y0; s.px = x1; s.py = y1;
      }
      tft.endWrite();
      delay(8);
    }
  }
  // 2) ışık patlaması
  for (int k = 0; k < 6; k++) {
    const uint8_t v = 255 - k * 50;
    tft.fillScreen(tft.color565(v, v, min(255, v + 30)));
    delay(18);
  }
  tft.fillScreen(TFT_BLACK);
  setBacklight(255);

  // 3) gölgeli dönen küp + synthwave zemin + glitch yazı
  const int S = 140, SX = (W - S) / 2, SY = 6;
  TFT_eSprite cube(&tft);
  cube.setColorDepth(8);
  const bool haveCube = cube.createSprite(S, S) != nullptr;
  TFT_eSprite grid(&tft);
  grid.setColorDepth(4);
  const int GY = 194, GH = H - GY;
  const bool haveGrid = grid.createSprite(W, GH) != nullptr;
  if (haveGrid) {
    uint16_t pal[16] = {TFT_BLACK, tft.color565(40, 0, 60), tft.color565(255, 40, 200), tft.color565(120, 20, 160),
                        tft.color565(255, 140, 240), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    grid.createPalette(pal, 16);
  }

  static const int8_t V[8][3] = {{-1,-1,-1},{1,-1,-1},{1,1,-1},{-1,1,-1},{-1,-1,1},{1,-1,1},{1,1,1},{-1,1,1}};
  static const uint8_t F[6][4] = {{0,1,2,3},{4,7,6,5},{0,4,5,1},{3,2,6,7},{0,3,7,4},{1,5,6,2}};
  static const int8_t NRM[6][3] = {{0,0,-1},{0,0,1},{0,-1,0},{0,1,0},{-1,0,0},{1,0,0}};
  static const int16_t HUE[6] = {190, 285, 320, 200, 250, 165};
  const float Lx = -0.35f, Ly = -0.55f, Lz = -0.76f;

  const char *word = DEVICE_NAME;
  tft.setTextDatum(TC_DATUM);
  const int textY = 154;
  const uint32_t t1 = millis();
  const uint32_t T_TOTAL = 3300, T_TEXT = 1300, T_SETTLE = 1900, T_FADE = 2850;
  bool textFinal = false;

  for (;;) {
    const uint32_t e = millis() - t1;
    if (e >= T_TOTAL) break;
    const float tau = clamp01(e / 1700.0f);
    if (e > T_FADE) setBacklight(255 - min<uint32_t>(255, (e - T_FADE) * 255 / (T_TOTAL - T_FADE)));

    if (haveCube) {
      const float sc = 28 * easeOutBack(clamp01(e / 900.0f));
      const float spin = 1 - easeOutCubic(tau);
      const float ax = 0.62f + 5.0f * spin, ay = 0.785f + 7.0f * spin, az = 0.0f + 2.0f * spin;
      const float sx = sinf(ax), cx = cosf(ax), sy = sinf(ay), cy = cosf(ay), sz = sinf(az), cz = cosf(az);
      auto rot = [&](float x, float y, float z, float &ox, float &oy, float &oz) {
        float y1 = y * cx - z * sx, z1 = y * sx + z * cx;
        float x2 = x * cy + z1 * sy, z2 = -x * sy + z1 * cy;
        ox = x2 * cz - y1 * sz; oy = x2 * sz + y1 * cz; oz = z2;
      };
      int16_t px[8], py[8];
      for (int i = 0; i < 8; i++) {
        float x, y, z; rot(V[i][0], V[i][1], V[i][2], x, y, z);
        const float p = 3.2f / (z + 4.2f);
        px[i] = S / 2 + x * sc * p * 1.5f;
        py[i] = S / 2 + y * sc * p * 1.5f;
      }
      cube.fillSprite(TFT_BLACK);
      // arkadaki hale
      const float pulse = 0.5f + 0.5f * sinf(e * 0.006f);
      for (int r = 3; r >= 1; r--) cube.drawCircle(S / 2, S / 2, sc * 2.0f + r * 3, hsv565(260 + e * 0.05f, 0.8f, 0.15f * r * pulse));
      for (int f = 0; f < 6; f++) {
        float nx, ny, nz; rot(NRM[f][0], NRM[f][1], NRM[f][2], nx, ny, nz);
        if (nz >= 0) continue;
        float lam = nx * Lx + ny * Ly + nz * Lz; if (lam < 0) lam = 0;
        const uint16_t col = hsv565(HUE[f] + e * 0.04f, 0.75f, 0.22f + 0.78f * lam);
        const uint8_t *q = F[f];
        cube.fillTriangle(px[q[0]], py[q[0]], px[q[1]], py[q[1]], px[q[2]], py[q[2]], col);
        cube.fillTriangle(px[q[0]], py[q[0]], px[q[2]], py[q[2]], px[q[3]], py[q[3]], col);
        const uint16_t ec = hsv565(HUE[f] + e * 0.04f, 0.35f, 1.0f);
        for (int k = 0; k < 4; k++) cube.drawLine(px[q[k]], py[q[k]], px[q[(k + 1) & 3]], py[q[(k + 1) & 3]], ec);
      }
      cube.pushSprite(SX, SY);
    }

    if (haveGrid) {
      grid.fillSprite(0);
      grid.drawFastHLine(0, 0, W, 2);
      for (int i = -8; i <= 8; i++) grid.drawLine(120 + i * 8, 0, 120 + i * 60, GH, 3);
      const float scroll = fmodf(e * 0.0018f, 1.0f);
      for (int k = 0; k < 7; k++) {
        const float d = (k + scroll) / 7.0f;
        const int y = (int)(d * d * GH);
        grid.drawFastHLine(0, y, W, d > 0.5f ? 4 : 2);
      }
      grid.pushSprite(0, GY);
    }

    // glitch yazı
    if (e > T_TEXT && !textFinal) {
      tft.fillRect(0, textY - 4, W, 38, TFT_BLACK);
      if (e < T_SETTLE) {
        const int jx = random(-7, 8), jy = random(-2, 3);
        tft.setTextColor(tft.color565(255, 40, 200)); tft.drawString(word, W / 2 + jx - 3, textY + jy, 4);
        tft.setTextColor(tft.color565(40, 230, 255)); tft.drawString(word, W / 2 + jx + 3, textY + jy, 4);
        if (random(3)) { tft.setTextColor(TFT_WHITE); tft.drawString(word, W / 2 + jx, textY + jy, 4); }
        if (random(2)) tft.fillRect(random(30, 180), textY + random(0, 26), random(20, 60), 2, TFT_BLACK);
      } else {
        // son hal: harf harf renk geçişi + alt çizgi
        const int ww = tft.textWidth(word, 4);
        int x = (W - ww) / 2;
        tft.setTextDatum(TL_DATUM);
        for (int i = 0; word[i]; i++) {
          char c[2] = {word[i], 0};
          tft.setTextColor(hsv565(180 + i * 18, 0.65f, 1.0f));
          tft.drawString(c, x, textY, 4);
          x += tft.textWidth(c, 4);
        }
        tft.setTextDatum(TC_DATUM);
        textFinal = true;
      }
    }
    if (textFinal) {
      const int ww = tft.textWidth(word, 4) + 20;
      const int len = min<int>(ww, (e - T_SETTLE) * ww / 300);
      const int x0 = (W - ww) / 2;
      for (int i = 0; i < len; i += 2) tft.drawFastHLine(x0 + i, textY + 29, 2, hsv565(180 + i * 1.2f, 0.7f, 1.0f));
    }
    delay(4);
  }
  if (haveCube) cube.deleteSprite();
  if (haveGrid) grid.deleteSprite();
  setBacklight(0);
  tft.fillScreen(TFT_BLACK);
}

// ---------------------------------------------------------------- animasyonlar (bağlanma, kopyalama)
enum AnimKind { AN_NONE, AN_CONNECT, AN_COPYDEMO };
uint8_t anim = AN_NONE;
uint32_t animT0 = 0, animNext = 0;
String animText;
TFT_eSprite *aspr = nullptr;
bool animHadGif = false;

void animCleanup() {
  if (aspr) { aspr->deleteSprite(); delete aspr; aspr = nullptr; }
  anim = AN_NONE;
}

// --- bağlanma: radar paneli ---
#define CP_S 180
#define CP_X 30
#define CP_Y 20
void connectFrame(uint32_t e) {
  TFT_eSprite &s = *aspr;
  const int c = CP_S / 2;
  float R = 86 * easeOutBack(clamp01(e / 380.0f));
  if (R < 1) R = 1;
  if (R > 88) R = 88;
  s.fillSprite(0);
  s.fillCircle(c, c, R, 1);
  const bool done = e > 1750;
  // radar halkaları + tarama
  if (e > 250 && !done) {
    for (int k = 0; k < 3; k++) {
      const float ph = fmodf((e - 250) + k * 400, 1200) / 1200.0f;
      const int r = 10 + ph * (R - 14);
      const int idx = 8 - (int)(ph * 6);
      s.drawCircle(c, c, r, idx);
      s.drawCircle(c, c, r + 1, max(2, idx - 1));
    }
    const float a = e * 0.0065f;
    for (int j = 5; j >= 0; j--) {
      const float aj = a - j * 0.09f;
      s.drawLine(c, c, c + cosf(aj) * (R - 6), c + sinf(aj) * (R - 6), 8 - j);
    }
  }
  // Wi-Fi simgesi
  const int iy = done ? c - 18 : c + 14;
  for (int k = 0; k < 3; k++) {
    const float rr = 16 + k * 14;
    const bool lit = done || e > 450 + k * 230;
    const uint8_t col = done ? 10 : (lit ? 9 : 12);
    for (float an = -2.36f; an <= -0.78f; an += 0.09f) s.fillCircle(c + cosf(an) * rr, iy + sinf(an) * rr, 2, col);
  }
  s.fillCircle(c, iy, 5, done ? 10 : 9);
  // kenar ışığı
  const uint8_t edge = done ? 10 : 15;
  s.drawCircle(c, c, R, edge);
  s.drawCircle(c, c, R - 1, edge);
  if (done) {
    s.setTextDatum(TC_DATUM);
    s.setTextColor(9);
    s.drawString("BAGLANDI", c, c + 14, 4);
    const int nShow = min<int>(animText.length(), (e - 1850) / 35);
    if (nShow > 0) { s.setTextColor(13); s.drawString(animText.substring(0, nShow), c, c + 44, 2); }
  }
  s.pushSprite(CP_X, CP_Y, 0);
}

extern bool alarmRinging;
void startConnectAnim(const String &who) {
  if (anim != AN_NONE || portalMode || alarmRinging) return;
  animHadGif = bgType == BG_GIF;
  if (animHadGif) closeBackground();              // GIF belleğini boşalt
  aspr = new (std::nothrow) TFT_eSprite(&tft);
  if (!aspr) return;
  aspr->setColorDepth(4);
  if (!aspr->createSprite(CP_S, CP_S)) { delete aspr; aspr = nullptr; if (animHadGif) refreshScreen(); return; }
  uint16_t pal[16];
  pal[0] = 0xF81F;                                     // saydam
  pal[1] = tft.color565(6, 10, 26);                    // panel
  for (int i = 2; i <= 8; i++) { const float f = (i - 2) / 6.0f; pal[i] = tft.color565(0, 40 + 215 * f, 70 + 185 * f); }
  pal[9] = TFT_WHITE;
  pal[10] = tft.color565(60, 255, 150);
  pal[11] = tft.color565(255, 60, 200);
  pal[12] = tft.color565(50, 60, 85);
  pal[13] = tft.color565(190, 205, 230);
  pal[14] = tft.color565(20, 60, 140);
  pal[15] = tft.color565(80, 200, 255);
  aspr->createPalette(pal, 16);
  animText = who;
  anim = AN_CONNECT;
  animT0 = millis(); animNext = 0;
}

// --- Win98 kopyalama penceresi ---
#define WX 6
#define WY 34
#define WW 228
#define WH 160
#define C_FACE 0xC618
#define C_SHAD 0x8410
#define C_NAVY 0x0010
struct CopyUI {
  bool active = false;
  uint32_t total = 0, done = 0, t0 = 0, lastDraw = 0;
  int lastBlocks = -1;
  String name;
  TFT_eSprite *paper = nullptr;
  bool hadGif = false;
} cp;

static void bevel(int x, int y, int w, int h, bool raised) {
  const uint16_t tl1 = raised ? TFT_WHITE : C_SHAD, br1 = raised ? TFT_BLACK : TFT_WHITE;
  const uint16_t tl2 = raised ? C_FACE : TFT_BLACK, br2 = raised ? C_SHAD : C_FACE;
  tft.drawFastHLine(x, y, w, tl1); tft.drawFastVLine(x, y, h, tl1);
  tft.drawFastHLine(x, y + h - 1, w, br1); tft.drawFastVLine(x + w - 1, y, h, br1);
  tft.drawFastHLine(x + 1, y + 1, w - 2, tl2); tft.drawFastVLine(x + 1, y + 1, h - 2, tl2);
  tft.drawFastHLine(x + 1, y + h - 2, w - 2, br2); tft.drawFastVLine(x + w - 2, y + 1, h - 2, br2);
}
static void drawFolder(int x, int y, bool open) {
  const uint16_t yel = tft.color565(255, 210, 60), dark = tft.color565(150, 110, 0), lite = tft.color565(255, 235, 140);
  tft.fillRect(x + 1, y, 13, 5, yel); tft.drawRect(x, y, 15, 6, dark);
  tft.fillRect(x, y + 4, 34, 24, yel); tft.drawRect(x, y + 4, 34, 24, dark);
  if (open) {
    tft.fillRect(x + 6, y - 2, 18, 14, TFT_WHITE); tft.drawRect(x + 6, y - 2, 18, 14, C_SHAD);
    tft.fillTriangle(x + 4, y + 10, x + 38, y + 10, x + 34, y + 28, lite);
    tft.fillTriangle(x + 4, y + 10, x + 34, y + 28, x, y + 28, lite);
    tft.drawLine(x + 4, y + 10, x + 38, y + 10, dark); tft.drawLine(x + 38, y + 10, x + 34, y + 28, dark);
  }
}
static void titleBar(const char *text, bool error) {
  const int tx = WX + 3, ty = WY + 3, tw = WW - 6, th = 18;
  for (int i = 0; i < tw; i++) {
    const float f = i / (float)tw;
    const uint16_t c = error ? tft.color565(128 + 80 * f, 0, 0) : tft.color565(16 * f, 132 * f, 128 + 80 * f);
    tft.drawFastVLine(tx + i, ty, th, c);
  }
  tft.setTextDatum(TL_DATUM);
  tft.setTextColor(TFT_WHITE);
  tft.drawString(text, tx + 5, ty + 1, 2);
  const int bx = tx + tw - 18, by = ty + 2;
  tft.fillRect(bx, by, 16, 14, C_FACE); bevel(bx, by, 16, 14, true);
  tft.drawLine(bx + 4, by + 3, bx + 10, by + 9, TFT_BLACK); tft.drawLine(bx + 5, by + 3, bx + 11, by + 9, TFT_BLACK);
  tft.drawLine(bx + 10, by + 3, bx + 4, by + 9, TFT_BLACK); tft.drawLine(bx + 11, by + 3, bx + 5, by + 9, TFT_BLACK);
}
static void winZoom(bool opening) {
  for (int k = 1; k <= 7; k++) {
    const float f = opening ? k / 7.0f : 1 - k / 7.0f;
    const int w = 20 + (WW - 20) * f, h = 12 + (WH - 12) * f;
    const int x = W / 2 - w / 2, y = WY + WH / 2 - h / 2;
    tft.drawRect(x, y, w, h, C_NAVY); tft.drawRect(x + 1, y + 1, w - 2, h - 2, C_NAVY);
    delay(16);
  }
}
#define PB_X (WX + 12)
#define PB_Y (WY + 108)
#define PB_W (WW - 24)
#define PB_H 18
#define PP_X (WX + 54)
#define PP_Y (WY + 24)
#define PP_W (WW - 108)
#define PP_H 46

void copyBegin(const String &name, uint32_t total) {
  if (cp.active) return;
  if (anim == AN_CONNECT) { animCleanup(); }
  cp = CopyUI();
  cp.active = true; cp.total = total; cp.name = name; cp.t0 = millis();
  cp.hadGif = bgType == BG_GIF;
  if (cp.hadGif) closeBackground();
  winZoom(true);
  tft.fillRect(WX, WY, WW, WH, C_FACE);
  bevel(WX, WY, WW, WH, true);
  titleBar("Kopyalaniyor...", false);
  drawFolder(WX + 14, WY + 36, true);
  drawFolder(WX + WW - 14 - 36, WY + 36, false);
  tft.setTextDatum(TL_DATUM);
  tft.setTextColor(TFT_BLACK);
  tft.drawString(name.length() > 26 ? name.substring(0, 26) : name, WX + 12, WY + 74, 2);
  tft.setTextColor(tft.color565(60, 60, 60));
  tft.drawString("telefon  ->  magicube", WX + 12, WY + 90, 2);
  tft.fillRect(PB_X, PB_Y, PB_W, PB_H, C_FACE);
  bevel(PB_X, PB_Y, PB_W, PB_H, false);
  cp.paper = new (std::nothrow) TFT_eSprite(&tft);
  if (cp.paper) {
    cp.paper->setColorDepth(4);
    if (cp.paper->createSprite(PP_W, PP_H)) {
      uint16_t pal[16] = {C_FACE, TFT_WHITE, TFT_BLACK, C_SHAD, tft.color565(150, 170, 220), C_NAVY, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
      cp.paper->createPalette(pal, 16);
    } else { delete cp.paper; cp.paper = nullptr; }
  }
}

void copyFrame(bool force) {
  if (!cp.active) return;
  const uint32_t now = millis();
  if (!force && now - cp.lastDraw < 45) return;
  cp.lastDraw = now;
  // uçan kağıtlar
  if (cp.paper) {
    TFT_eSprite &s = *cp.paper;
    s.fillSprite(0);
    for (int k = 0; k < 2; k++) {
      const float ph = fmodf((now - cp.t0) / 1100.0f + k * 0.5f, 1.0f);
      const int cx = 6 + ph * (PP_W - 12);
      const int py = 30 - sinf(ph * PI) * 28;
      const int w = max(2, (int)(11 * fabsf(cosf(ph * PI * 2.5f))));
      s.fillRect(cx - w / 2, py, w, 14, 1);
      s.drawRect(cx - w / 2, py, w, 14, 3);
      if (w > 6) for (int l = 0; l < 3; l++) s.drawFastHLine(cx - w / 2 + 2, py + 4 + l * 3, w - 4, 4);
    }
    s.pushSprite(PP_X, PP_Y);
  }
  // ilerleme çubuğu (Win98 mavi blokları)
  const int innerX = PB_X + 3, innerW = PB_W - 6, innerY = PB_Y + 3, innerH = PB_H - 6;
  const int nb = innerW / 10;
  if (cp.total > 0) {
    const int filled = min<int>(nb, (uint64_t)cp.done * nb / cp.total);
    for (int b = max(0, cp.lastBlocks); b < filled; b++) tft.fillRect(innerX + b * 10, innerY, 8, innerH, C_NAVY);
    cp.lastBlocks = filled;
  } else {
    const int pos = ((now - cp.t0) / 90) % (nb + 4);
    tft.fillRect(innerX, innerY, innerW, innerH, C_FACE);
    for (int b = pos - 3; b <= pos; b++) if (b >= 0 && b < nb) tft.fillRect(innerX + b * 10, innerY, 8, innerH, C_NAVY);
  }
  // durum yazısı
  char st[48];
  const uint32_t el = now - cp.t0;
  if (cp.total > 0) {
    const int pct = min<uint32_t>(100, (uint64_t)cp.done * 100 / cp.total);
    int left = -1;
    if (cp.done > 1024 && el > 300) left = (int)((uint64_t)(cp.total - min(cp.done, cp.total)) * el / cp.done / 1000);
    if (left >= 0) snprintf(st, sizeof(st), "%%%d   %u/%u KB   %d sn", pct, (unsigned)(cp.done / 1024), (unsigned)(cp.total / 1024), left);
    else snprintf(st, sizeof(st), "%%%d   %u/%u KB", pct, (unsigned)(cp.done / 1024), (unsigned)(cp.total / 1024));
  } else {
    snprintf(st, sizeof(st), "%u KB", (unsigned)(cp.done / 1024));
  }
  tft.fillRect(WX + 10, WY + 132, WW - 20, 18, C_FACE);
  tft.setTextDatum(TL_DATUM);
  tft.setTextColor(TFT_BLACK);
  tft.drawString(st, WX + 12, WY + 134, 2);
}

void copyFinish(bool ok) {
  if (!cp.active) return;
  if (ok) {
    if (cp.total) cp.done = cp.total;
    copyFrame(true);
    tft.fillRect(WX + 10, WY + 132, WW - 20, 18, C_FACE);
    tft.setTextColor(TFT_BLACK);
    tft.drawString("Tamamlandi", WX + 12, WY + 134, 2);
    delay(350);
  } else {
    titleBar("Hata", true);
    tft.fillRect(WX + 10, WY + 132, WW - 20, 18, C_FACE);
    tft.setTextColor(TFT_RED);
    tft.drawString("Kopyalanamadi (yer?)", WX + 12, WY + 134, 2);
    delay(1200);
  }
  if (cp.paper) { cp.paper->deleteSprite(); delete cp.paper; cp.paper = nullptr; }
  winZoom(false);
  cp.active = false;
}

void startCopyDemo() {
  if (anim != AN_NONE || cp.active) return;
  copyBegin("demo_resim.jpg", 48 * 1024);
  anim = AN_COPYDEMO;
  animT0 = millis();
}

void makeHM(bool valid, const struct tm *t, char *out);
// ---------------------------------------------------------------- alarm
bool alarmRinging = false;
uint32_t alarmEnd = 0, alarmFlip = 0;
bool flashWhite = true;
long lastAlarmKey = -1, alarmSec = -1;

void alarmStart(const String &label) {
  if (cp.active) return;
  if (anim == AN_CONNECT) animCleanup();
  if (anim == AN_COPYDEMO) { anim = AN_NONE; cp.active = false; }
  closeBackground();
  alarmRinging = true;
  alarmEnd = millis() + cfg.alarmDur * 1000UL;
  alarmFlip = 0; alarmSec = -1;
  previewVal = 100; previewUntil = alarmEnd;
  applyBrightness();
  gTextOverride = label.length() ? label : String("ALARM");
  buildText();
}
void alarmStop() {
  if (!alarmRinging) return;
  alarmRinging = false;
  previewUntil = 0;
  gTextOverride = "";
  applyBrightness();
  refreshScreen();
}
void alarmStep() {
  if (millis() >= alarmEnd) { alarmStop(); return; }
  time_t now = time(nullptr);
  if ((long)now != alarmSec) {
    alarmSec = now;
    struct tm tmv; localtime_r(&now, &tmv);
    const bool valid = now > 1700000000;
    makeHM(valid, &tmv, gCurHM);
    strcpy(gPrevHM, gCurHM);
    buildMask(valid, &tmv, 1.0f);
  }
  if (millis() < alarmFlip) return;
  alarmFlip = millis() + cfg.alarmFlashMs;
  flashWhite = !flashWhite;
  if (flashWhite) drawSolidScreen(TFT_WHITE, TFT_BLACK);
  else drawSolidScreen(TFT_BLACK, TFT_WHITE);
}
void checkAlarms() {
  time_t now = time(nullptr);
  if (now < 1700000000 || alarms.empty()) return;
  struct tm t; localtime_r(&now, &t);
  const long key = (long)t.tm_yday * 1440 + t.tm_hour * 60 + t.tm_min;
  if (key == lastAlarmKey) return;
  const bool firstCheck = lastAlarmKey < 0;
  lastAlarmKey = key;
  if (firstCheck && t.tm_sec > 5) return;          // açılışta geçmiş dakikayı çalma
  for (auto &a : alarms) {
    if (!a.on || a.h != t.tm_hour || a.m != t.tm_min) continue;
    if (a.days && !(a.days & (1 << t.tm_wday))) continue;
    if (!a.days) { a.on = false; saveAt = millis() + 500; }
    alarmStart(a.label);
    break;
  }
}

void animStep() {
  const uint32_t e = millis() - animT0;
  if (anim == AN_CONNECT) {
    if (e >= 3300) {
      animCleanup();
      refreshScreen();
      return;
    }
    if (millis() < animNext) return;
    animNext = millis() + 25;
    connectFrame(e);
  } else if (anim == AN_COPYDEMO) {
    if (e >= 2800) {
      copyFinish(true);
      anim = AN_NONE;
      refreshScreen();
      return;
    }
    cp.done = min<uint32_t>(cp.total, (uint64_t)cp.total * e / 2600);
    copyFrame(false);
  }
}

// ---------------------------------------------------------------- resim değişim animasyonları
// Hepsi kodla çiziliyor. Ekran 240x20'lik şeritler halinde çizilip gönderiliyor:
// şerit 9.6 KB + resmin 60x60 kopyası 7.2 KB (+ yanma haritası 3.6 KB), sadece animasyon sırasında ayrılır.
#define TS_H 20
#define TX 60
#define PN 40
#define MK_N 110
enum { TR_OFF, TR_CAR, TR_BURN, TR_MIX };
struct TPart { float x, y, vx, vy, life, max, r; uint8_t k; };
struct TState {
  TPart p[PN];
  int16_t mk[MK_N][4];
  bool brk[MK_N];
  int mkN;
  // küp
  bool cubeOn; float cubeX, cubeY, cubeHalf, yaw, pitch, roll;
  // araba
  bool carOn, brake; float cx, cy, h, vx, vy, ch, sh; int side, side2; float skidK; bool wasSkid;
  // tablo / adam
  bool picOn, burnOn; float picX, picY, picSz, border; int picK;
  float ix, iy, burnR, fireI;
  bool manOn, walking; float manX, manPhase, armA; int manDir;
  uint8_t cig;   // 0 elde, 1 havada, 2 yok
  float cigX, cigY, cigA;
  uint32_t frame;
};
TFT_eSprite *tsp = nullptr;
uint16_t *SB = nullptr, *gTex = nullptr;
uint8_t *gBurn = nullptr;
TState *ts = nullptr;
int SY0 = 0;
bool pendingOn = false; String pendingBg; uint8_t pendingKind = 0; bool gTrFlip = false;

static float easeInOutCubic(float x) { x = clamp01(x); return x < 0.5f ? 4 * x * x * x : 1 - powf(-2 * x + 2, 3) / 2; }
static inline uint16_t shadeBE(uint16_t be, int k) {
  if (k >= 256) return be;
  if (k <= 0) return 0;
  const uint16_t c = be16(be);
  const uint16_t r = ((c >> 11) * k) >> 8, g = (((c >> 5) & 63) * k) >> 8, b = ((c & 31) * k) >> 8;
  return be16((r << 11) | (g << 5) | b);
}
static inline uint8_t hsh(int x, int y, uint32_t f) {
  uint32_t h = x * 374761393u + y * 668265263u + f * 2246822519u;
  h = (h ^ (h >> 13)) * 1274126177u;
  return h >> 24;
}
static inline float frand(float a, float b) { return a + (b - a) * (random(10000) / 10000.0f); }

// --- şerit içine çizim (y ekran koordinatı) ---
static inline bool rowsHit(float y0, float y1) { return !(y1 < SY0 || y0 >= SY0 + TS_H); }
static void sTri(float x0, float y0, float x1, float y1, float x2, float y2, uint16_t c) {
  if (!rowsHit(min(y0, min(y1, y2)), max(y0, max(y1, y2)))) return;
  tsp->fillTriangle(x0, y0 - SY0, x1, y1 - SY0, x2, y2 - SY0, c);
}
static void sCirc(float x, float y, float r, uint16_t c) {
  if (r < 0.5f || !rowsHit(y - r, y + r)) return;
  tsp->fillCircle(x, y - SY0, r, c);
}
static void sRect(float x, float y, float w, float h, uint16_t c) {
  if (!rowsHit(y, y + h)) return;
  tsp->fillRect(x, y - SY0, w, h, c);
}
static void sLine(float x0, float y0, float x1, float y1, uint16_t c) {
  if (!rowsHit(min(y0, y1), max(y0, y1))) return;
  tsp->drawLine(x0, y0 - SY0, x1, y1 - SY0, c);
}
static void sThick(float x0, float y0, float x1, float y1, float w, uint16_t c) {
  const float dx = x1 - x0, dy = y1 - y0, len = sqrtf(dx * dx + dy * dy);
  if (len < 0.5f) { sCirc(x0, y0, w / 2, c); return; }
  const float nx = -dy / len * w / 2, ny = dx / len * w / 2;
  sTri(x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, c);
  sTri(x0 + nx, y0 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny, c);
  sCirc(x0, y0, w / 2 - 0.5f, c);
  sCirc(x1, y1, w / 2 - 0.5f, c);
}

// --- GIF'in ilk karesinden 60x60 küçük kopya (/th/<ad>.565), geçişlerde doku olarak kullanılır ---
static File gThumbF;
static uint16_t gThumbRow[TX];
static String thumbPath(const String &name) { return "/th/" + name + ".565"; }
static void thumbDraw(GIFDRAW *pDraw) {
  const int y = pDraw->iY + pDraw->y;
  if (y >= H || (y & 3)) return;
  const uint16_t *pal = pDraw->pPalette;
  const uint8_t *src = pDraw->pPixels;
  const uint8_t tr = pDraw->ucTransparent, bgc = pDraw->ucBackground;
  int n = 0, x0 = -1;
  for (int tx = 0; tx < TX; tx++) {
    const int x = tx * 4 - pDraw->iX;
    if (x < 0 || x >= pDraw->iWidth) { if (x0 >= 0) break; continue; }
    if (x0 < 0) x0 = tx;
    uint8_t c = src[x];
    if (pDraw->ucHasTransparency && c == tr) c = bgc;
    gThumbRow[n++] = pal[c];
  }
  if (n <= 0) return;
  gThumbF.seek(((y >> 2) * TX + x0) * 2);
  gThumbF.write((const uint8_t *)gThumbRow, n * 2);
}
static void dropLayersForGif();
static void rebuildLayers();
// Yoksa üretir. Geçiş tamponları ayrılmadan ÖNCE çağrılmalı (GIF çözücü ~24 KB ister).
static void ensureGifThumb(const String &name) {
  if (!name.endsWith(".gif") || !fileExists(name)) return;
  const String tp = thumbPath(name);
  if (LittleFS.exists(tp)) return;
  LittleFS.mkdir("/th");
  gThumbF = LittleFS.open(tp, "w");
  if (!gThumbF) return;
  memset(gThumbRow, 0, sizeof(gThumbRow));
  for (int i = 0; i < TX; i++) gThumbF.write((const uint8_t *)gThumbRow, sizeof(gThumbRow));
  dropLayersForGif();
  AnimatedGIF *g = new (std::nothrow) AnimatedGIF();
  bool ok = false;
  if (g) {
    g->begin(BIG_ENDIAN_PIXELS);
    if (g->open(("/bg/" + name).c_str(), gifOpen, gifClose, gifRead, gifSeek, thumbDraw)) {
      int d; ok = g->playFrame(false, &d) >= 0;
      g->close();
    }
    delete g;
  }
  gThumbF.close();
  rebuildLayers();
  if (!ok) LittleFS.remove(tp);
}

// --- resmin küçük kopyası (doku) ---
bool texOut(int16_t x, int16_t y, uint16_t w, uint16_t h, uint16_t *bmp) {
  if (y >= TX) return false;
  for (int r = 0; r < h; r++) {
    const int yy = y + r;
    if (yy >= TX) break;
    for (int c = 0; c < w; c++) { const int xx = x + c; if (xx < TX) gTex[yy * TX + xx] = bmp[r * w + c]; }
  }
  return true;
}
static void loadTex(const String &name) {
  bool ok = false;
  if (name.endsWith(".jpg") && fileExists(name)) {
    for (int i = 0; i < TX * TX; i++) gTex[i] = 0;
    TJpgDec.setJpgScale(4);
    TJpgDec.setCallback(texOut);
    ok = TJpgDec.drawFsJpg(0, 0, ("/bg/" + name).c_str(), LittleFS) == JDR_OK;
    TJpgDec.setJpgScale(1);
    TJpgDec.setCallback(jpgOut);
  } else if (name.endsWith(".gif")) {
    File f = LittleFS.open(thumbPath(name), "r");
    if (f) { ok = f.read((uint8_t *)gTex, TX * TX * 2) == TX * TX * 2; f.close(); }
  }
  if (!ok) {   // küçük kopya yok: neon desen
    const float base = random(360);
    for (int y = 0; y < TX; y++)
      for (int x = 0; x < TX; x++) {
        const float g = ((x / 6 + y / 6) & 1) ? 1.0f : 0.8f;
        gTex[y * TX + x] = be16(hsv565(fmodf(base + x * 1.5f + y * 2.5f, 360), 0.75f, (0.35f + 0.5f * y / TX) * g));
      }
  }
  dimLine(gTex, TX * TX);
}

// --- dokulu üçgen (afin eşleme) ---
struct V2 { float x, y, u, v; };
static void texTri(const V2 &a, const V2 &b, const V2 &c, int shade) {
  const float minY = min(a.y, min(b.y, c.y)), maxY = max(a.y, max(b.y, c.y));
  int y0 = max<int>(SY0, (int)ceilf(minY - 0.5f)), y1 = min<int>(SY0 + TS_H - 1, (int)floorf(maxY - 0.5f));
  if (y0 > y1) return;
  const float d = (b.x - a.x) * (c.y - a.y) - (c.x - a.x) * (b.y - a.y);
  if (fabsf(d) < 0.5f) return;
  const float Au = ((b.u - a.u) * (c.y - a.y) - (c.u - a.u) * (b.y - a.y)) / d;
  const float Bu = ((c.u - a.u) * (b.x - a.x) - (b.u - a.u) * (c.x - a.x)) / d;
  const float Av = ((b.v - a.v) * (c.y - a.y) - (c.v - a.v) * (b.y - a.y)) / d;
  const float Bv = ((c.v - a.v) * (b.x - a.x) - (b.v - a.v) * (c.x - a.x)) / d;
  const V2 *P[3] = {&a, &b, &c};
  for (int y = y0; y <= y1; y++) {
    const float yc = y + 0.5f;
    float xl = 1e9f, xr = -1e9f;
    for (int e = 0; e < 3; e++) {
      const V2 &p = *P[e], &q = *P[(e + 1) % 3];
      if ((p.y <= yc && q.y > yc) || (q.y <= yc && p.y > yc)) {
        const float x = p.x + (yc - p.y) * (q.x - p.x) / (q.y - p.y);
        if (x < xl) xl = x;
        if (x > xr) xr = x;
      }
    }
    const int xs = max(0, (int)ceilf(xl - 0.5f)), xe = min(W - 1, (int)floorf(xr - 0.5f));
    if (xs > xe) continue;
    float u = a.u + Au * (xs + 0.5f - a.x) + Bu * (yc - a.y);
    float v = a.v + Av * (xs + 0.5f - a.x) + Bv * (yc - a.y);
    uint16_t *row = SB + (y - SY0) * W;
    for (int x = xs; x <= xe; x++) {
      int iu = (int)u, iv = (int)v;
      iu = iu < 0 ? 0 : (iu >= TX ? TX - 1 : iu);
      iv = iv < 0 ? 0 : (iv >= TX ? TX - 1 : iv);
      row[x] = shadeBE(gTex[iv * TX + iu], shade);
      u += Au; v += Av;
    }
  }
}

// --- dönen küp (her yüzünde resim) ---
static void drawCube() {
  const float D = 5.0f, S = ts->cubeHalf * (D - 1) / D;
  const float cy_ = cosf(ts->yaw), sy_ = sinf(ts->yaw), cp = cosf(ts->pitch), sp = sinf(ts->pitch), cr = cosf(ts->roll), sr = sinf(ts->roll);
  if (!rowsHit(ts->cubeY - ts->cubeHalf * 2, ts->cubeY + ts->cubeHalf * 2)) return;
  float px[8], py[8];
  auto rot = [&](float x, float y, float z, float &ox, float &oy, float &oz) {
    const float x1 = x * cy_ + z * sy_, z1 = -x * sy_ + z * cy_;
    const float y2 = y * cp - z1 * sp, z2 = y * sp + z1 * cp;
    ox = x1 * cr - y2 * sr; oy = x1 * sr + y2 * cr; oz = z2;
  };
  for (int i = 0; i < 8; i++) {
    const float X = (i == 1 || i == 2 || i == 5 || i == 6) ? 1 : -1;
    const float Y = (i == 2 || i == 3 || i == 6 || i == 7) ? 1 : -1;
    const float Z = i < 4 ? -1 : 1;
    float x, y, z;
    rot(X, Y, Z, x, y, z);
    const float k = S * D / (D + z);
    px[i] = ts->cubeX + x * k; py[i] = ts->cubeY + y * k;
  }
  static const uint8_t F[6][4] = {{0, 1, 2, 3}, {5, 4, 7, 6}, {1, 5, 6, 2}, {4, 0, 3, 7}, {4, 5, 1, 0}, {3, 2, 6, 7}};
  static const int8_t N[6][3] = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, -1, 0}, {0, 1, 0}};
  const uint16_t edge = tft.color565(0, 235, 255);
  for (int f = 0; f < 6; f++) {
    const uint8_t *q = F[f];
    const float cross = (px[q[1]] - px[q[0]]) * (py[q[3]] - py[q[0]]) - (py[q[1]] - py[q[0]]) * (px[q[3]] - px[q[0]]);
    if (cross <= 0) continue;
    float nx, ny, nz;
    rot(N[f][0], N[f][1], N[f][2], nx, ny, nz);
    const float l = -0.3f * nx - 0.5f * ny - 0.81f * nz;
    const int shade = 110 + (int)(146 * (l > 0 ? l : 0));
    const V2 a = {px[q[0]], py[q[0]], 0, 0}, b = {px[q[1]], py[q[1]], TX, 0}, c = {px[q[2]], py[q[2]], TX, TX}, d = {px[q[3]], py[q[3]], 0, TX};
    texTri(a, b, c, ts->cubeHalf >= 119 ? 256 : shade);
    texTri(a, c, d, ts->cubeHalf >= 119 ? 256 : shade);
    if (ts->cubeHalf < 110)
      for (int e = 0; e < 4; e++) sLine(px[q[e]], py[q[e]], px[q[(e + 1) % 4]], py[q[(e + 1) % 4]], edge);
  }
}

// --- parçacıklar: 0 lastik dumanı, 1 sigara dumanı, 2 alev/kıvılcım, 3 kara duman ---
static void spawn(uint8_t k, float x, float y, float vx, float vy, float life, float r) {
  for (auto &p : ts->p)
    if (p.life <= 0) { p = {x, y, vx, vy, life, life, r, k}; return; }
}
static void partsStep(float dt) {
  for (auto &p : ts->p) {
    if (p.life <= 0) continue;
    p.life -= dt; p.x += p.vx * dt; p.y += p.vy * dt;
    if (p.k == 0) { p.r += 14 * dt; p.vx *= 0.97f; p.vy *= 0.97f; }
    else if (p.k == 1) { p.r += 4 * dt; p.vx += frand(-30, 30) * dt; }
    else if (p.k == 3) { p.r += 9 * dt; }
    else { p.vy -= 60 * dt; }
  }
}
static void drawParts() {
  for (auto &p : ts->p) {
    if (p.life <= 0) continue;
    const float f = p.life / p.max;
    uint16_t c;
    float r = p.r;
    if (p.k == 0) { const int g = 40 + 90 * f; c = tft.color565(g, g, g + 8); }
    else if (p.k == 1) { const int g = 60 + 110 * f; c = tft.color565(g, g, g + 10); }
    else if (p.k == 3) { const int g = 20 + 40 * f; c = tft.color565(g, g - 4, g - 6); }
    else { c = f > 0.6f ? tft.color565(255, 235, 110) : (f > 0.3f ? tft.color565(255, 140, 20) : tft.color565(200, 45, 10)); r *= 0.4f + 0.6f * f; }
    sCirc(p.x, p.y, r, c);
  }
}

// ================================================================ sahne 1: araba
static uint16_t rdG, rdGl, rdA, rdE, rdD;
static void roadRow(int y, uint16_t *row) {
  const bool gl = (y % 30) == 0;
  for (int x = 0; x < W; x++) row[x] = (gl || x % 30 == 0) ? rdGl : rdG;
  for (int x = 64; x <= 176; x++) row[x] = rdA;
  row[66] = row[67] = row[173] = row[174] = rdE;
  if (((y + 6) % 40) < 22) for (int x = 118; x <= 121; x++) row[x] = rdD;
}
static void carPt(float f, float s, float &x, float &y) { x = ts->cx + f * ts->ch - s * ts->sh; y = ts->cy + f * ts->sh + s * ts->ch; }
static void carQuad(float f0, float s0, float f1, float s1, float f2, float s2, float f3, float s3, uint16_t c) {
  float x0, y0, x1, y1, x2, y2, x3, y3;
  carPt(f0, s0, x0, y0); carPt(f1, s1, x1, y1); carPt(f2, s2, x2, y2); carPt(f3, s3, x3, y3);
  sTri(x0, y0, x1, y1, x2, y2, c);
  sTri(x0, y0, x2, y2, x3, y3, c);
}
static void carRect(float f0, float f1, float s0, float s1, uint16_t c) { carQuad(f0, s0, f1, s0, f1, s1, f0, s1, c); }
static void drawCar() {
  if (!ts->carOn || !rowsHit(ts->cy - 90, ts->cy + 90)) return;
  // farlar
  const uint16_t beam = tft.color565(70, 64, 26);
  for (int sg = -1; sg <= 1; sg += 2) carQuad(20, sg * 6, 20, sg * 8, 88, sg * 8 + 24, 88, sg * 6 - 18, beam);
  // gölge
  const float ox = ts->cx, oy = ts->cy;
  ts->cx += 3; ts->cy += 4;
  carRect(-21, 22, -12, 12, tft.color565(6, 4, 10));
  ts->cx = ox; ts->cy = oy;
  // tekerler
  const uint16_t tire = tft.color565(14, 14, 18);
  carRect(8, 15, -13.5f, -9, tire); carRect(8, 15, 9, 13.5f, tire);
  carRect(-15, -8, -13.5f, -9, tire); carRect(-15, -8, 9, 13.5f, tire);
  // gövde
  const uint16_t body = tft.color565(255, 40, 95), roof = tft.color565(190, 25, 70), glass = tft.color565(40, 62, 115), white = TFT_WHITE;
  carRect(-20, 20, -11, 11, body);
  carQuad(20, -9, 23, -6, 23, 6, 20, 9, body);
  carQuad(9, -8.5f, 9, 8.5f, 3, 9, 3, -9, glass);
  carRect(-9, 3, -8.5f, 8.5f, roof);
  carRect(-14, -9, -8, 8, glass);
  for (int sg = -1; sg <= 1; sg += 2) {
    carRect(9, 23, sg * 1.5f, sg * 3.2f, white);
    carRect(-9, 3, sg * 1.5f, sg * 3.2f, white);
    carRect(-20, -14, sg * 1.5f, sg * 3.2f, white);
    carRect(18, 20.5f, sg * 5, sg * 9, tft.color565(255, 250, 200));
    carRect(-20.8f, -18.5f, sg * 5, sg * 9, ts->brake ? tft.color565(255, 30, 30) : tft.color565(150, 20, 30));
  }
}
static void drawCarScene() {
  for (int y = SY0; y < SY0 + TS_H; y++) roadRow(y, SB + (y - SY0) * W);
  const uint16_t mark = tft.color565(12, 12, 16);
  for (int i = 1; i < ts->mkN; i++) {
    if (ts->brk[i]) continue;
    const int16_t *a = ts->mk[i - 1], *b = ts->mk[i];
    sThick(a[0], a[1], b[0], b[1], 3, mark);
    sThick(a[2], a[3], b[2], b[3], 3, mark);
  }
  drawParts();
  drawCar();
  if (ts->cubeOn) drawCube();
}
static void carStep(float tc, float dt) {
  const float sp = sqrtf(ts->vx * ts->vx + ts->vy * ts->vy);
  float w, target, grip;
  ts->brake = false;
  if (tc < 1.0f) { w = 0; target = 250; grip = 20; }
  else if (tc < 1.6f) { w = ts->side * ts->skidK; target = sp * 0.97f; grip = 1.5f; ts->brake = true; }
  else if (tc < 2.4f) { w = -ts->side * 2.7f; target = 260; grip = 4; }
  else { w = ts->side2 * 1.7f; target = 340; grip = 7; }
  ts->h += w * dt;
  const float hx = cosf(ts->h), hy = sinf(ts->h);
  const float ns = sp + constrain(target - sp, -300 * dt, 300 * dt);
  const float a = min(1.0f, grip * dt);
  ts->vx += (hx * ns - ts->vx) * a;
  ts->vy += (hy * ns - ts->vy) * a;
  ts->cx += ts->vx * dt; ts->cy += ts->vy * dt;
}

static void renderFrame(void (*fn)()) {
  for (SY0 = 0; SY0 < H; SY0 += TS_H) { fn(); tsp->pushSprite(0, SY0); }
  ts->frame++;
  yield();
}

static void sceneCar(const String &next) {
  rdG = be16(tft.color565(16, 8, 30)); rdGl = be16(tft.color565(48, 16, 76)); rdA = be16(tft.color565(34, 32, 44));
  rdE = be16(tft.color565(0, 230, 255)); rdD = be16(tft.color565(255, 200, 0));
  ts->cubeOn = true; ts->cubeX = 120; ts->cubeY = 120;
  // 1) resim küçülüp küpe dönüşür, dönerek uçup gider
  uint32_t t0 = millis(), e;
  while ((e = millis() - t0) < 1100) {
    ts->cubeHalf = 120 - 78 * easeInOutCubic(e / 450.0f);
    const float s = clamp01((e - 300) / 800.0f);
    ts->yaw = s * s * 7; ts->pitch = s * 0.8f; ts->roll = s * 0.3f;
    const float f = clamp01((e - 650) / 450.0f);
    ts->cubeY = 120 - 230 * f * f;
    renderFrame(drawCarScene);
  }
  ts->cubeOn = false;
  // 2) araba gelir, kayar, rastgele dönüp çıkar
  ts->carOn = true; ts->cx = 120; ts->cy = 275; ts->h = -PI / 2; ts->vx = ts->vy = 0;
  ts->side = random(2) ? 1 : -1; ts->side2 = random(2) ? 1 : -1; ts->skidK = frand(3.4f, 5.6f);
  float simT = 0; int step = 0; uint32_t last = millis(), goneAt = 0;
  t0 = millis();
  while (true) {
    const float real = (millis() - t0) / 1000.0f;
    while (simT < real) {
      carStep(simT, 0.01f);
      simT += 0.01f;
      step++;
      const float sp = sqrtf(ts->vx * ts->vx + ts->vy * ts->vy);
      const bool skid = sp > 40 && (ts->vx * cosf(ts->h) + ts->vy * sinf(ts->h)) / sp < 0.95f;
      if (!skid) ts->wasSkid = false;
      if (skid && (step % 3) == 0) {
        ts->ch = cosf(ts->h); ts->sh = sinf(ts->h);
        float x0, y0, x1, y1;
        carPt(-12, -11, x0, y0); carPt(-12, 11, x1, y1);
        if (ts->mkN < MK_N) {
          int16_t *m = ts->mk[ts->mkN];
          m[0] = x0; m[1] = y0; m[2] = x1; m[3] = y1;
          ts->brk[ts->mkN] = !ts->wasSkid;
          ts->mkN++;
        }
        ts->wasSkid = true;
        if ((step % 6) == 0) spawn(0, random(2) ? x0 : x1, random(2) ? y0 : y1, frand(-20, 20), frand(-20, 20), frand(0.5f, 0.9f), 3);
      }
    }
    const uint32_t now = millis();
    partsStep((now - last) / 1000.0f);
    last = now;
    ts->ch = cosf(ts->h); ts->sh = sinf(ts->h);
    const bool gone = simT > 1.0f && (ts->cx < -70 || ts->cx > 310 || ts->cy < -70 || ts->cy > 310);
    if (gone && !goneAt) goneAt = now;
    if ((goneAt && now - goneAt > 350) || simT > 5.0f) break;
    renderFrame(drawCarScene);
  }
  ts->carOn = false;
  // 3) yeni resimli küp düşer, döner, yerine oturur ve ekranı kaplar
  loadTex(next);
  ts->cubeOn = true; ts->cubeHalf = 42;
  t0 = millis(); last = t0;
  while ((e = millis() - t0) < 1550) {
    const float p = easeOutCubic(clamp01(e / 1100.0f));
    ts->yaw = 5 * PI * (1 - p); ts->pitch = 0.9f * (1 - p); ts->roll = 0.35f * (1 - p);
    ts->cubeY = -80 + 200 * easeOutBack(clamp01(e / 700.0f));
    ts->cubeHalf = 42 + 78 * easeInOutCubic((e - 1100) / 420.0f);
    const uint32_t now = millis();
    partsStep((now - last) / 1000.0f);
    last = now;
    renderFrame(drawCarScene);
  }
  ts->yaw = ts->pitch = ts->roll = 0; ts->cubeY = 120; ts->cubeHalf = 120;
  renderFrame(drawCarScene);
}

// ================================================================ sahne 2: sigara
#define FLOOR_Y 204
static void wallRow(int y, uint16_t *row) {
  uint16_t c, s;
  if (y < FLOOR_Y - 4) {
    const float f = y / (float)FLOOR_Y;
    const int r = 32 - 18 * f + 70 * ts->fireI, g = 24 - 14 * f + 28 * ts->fireI, b = 44 - 22 * f;
    c = be16(tft.color565(r, g, b)); s = be16(tft.color565(r + 7, g + 6, b + 9));
    for (int x = 0; x < W; x++) row[x] = (x % 24) < 3 ? s : c;
    return;
  }
  if (y < FLOOR_Y) c = be16(tft.color565(70, 52, 46));
  else {
    const float f = (y - FLOOR_Y) / 36.0f;
    const int r = 46 - 18 * f + 40 * ts->fireI, g = 30 - 12 * f + 16 * ts->fireI;
    c = ((y - FLOOR_Y) % 12) == 11 ? be16(tft.color565(r / 2, g / 2, 8)) : be16(tft.color565(r, g, 16));
  }
  for (int x = 0; x < W; x++) row[x] = c;
}
static void drawPic() {
  const int px = ts->picX, py = ts->picY, sz = max(4, (int)ts->picSz), b = ts->border;
  if (b > 0) {
    sRect(px - b + 6, py - b + 7, sz + 2 * b, sz + 2 * b, tft.color565(8, 5, 12));
    sRect(px - b, py - b, sz + 2 * b, sz + 2 * b, tft.color565(205, 160, 60));
    sRect(px - 2, py - 2, sz + 4, sz + 4, tft.color565(90, 60, 20));
  }
  const int ya = max(py, SY0), yb = min(py + sz, SY0 + TS_H);
  if (ya >= yb) return;
  const int xa = max(px, 0), xb = min(px + sz, W);
  const uint32_t stp = (TX << 16) / sz;
  const uint16_t glow[4] = {be16(tft.color565(255, 240, 120)), be16(tft.color565(255, 170, 30)), be16(tft.color565(255, 110, 10)), be16(tft.color565(220, 50, 10))};
  for (int y = ya; y < yb; y++) {
    int v = ((uint32_t)(y - py) * stp) >> 16;
    if (v >= TX) v = TX - 1;
    const uint16_t *tr = gTex + v * TX;
    const uint8_t *br = gBurn ? gBurn + v * TX : nullptr;
    uint16_t *row = SB + (y - SY0) * W;
    uint32_t uf = (uint32_t)(xa - px) * stp;
    for (int x = xa; x < xb; x++, uf += stp) {
      int u = uf >> 16;
      if (u >= TX) u = TX - 1;
      uint16_t c = tr[u];
      if (ts->burnOn && br) {
        const int rr = (int)ts->burnR - br[u];
        if (rr > 16) {   // yanmış: arkası görünür, arada köz
          if (rr < 40 && hsh(x, y, ts->frame >> 1) > 250) row[x] = glow[3];
          continue;
        }
        if (rr > 6) c = glow[hsh(x >> 1, y >> 1, ts->frame) & 3];
        else if (rr > -14) c = shadeBE(c, 256 - (rr + 14) * 10);
      }
      row[x] = shadeBE(c, ts->picK);
    }
  }
}
static void manHand(float &hx, float &hy) {
  const float sx = ts->manX + ts->manDir * 2, sy = FLOOR_Y - 72;
  hx = sx + ts->manDir * sinf(ts->armA) * 32; hy = sy + cosf(ts->armA) * 32;
}
static void drawMan() {
  if (!ts->manOn || !rowsHit(FLOOR_Y - 110, FLOOR_Y + 4)) return;
  const float mx = ts->manX, fy = FLOOR_Y;
  const int d = ts->manDir;
  const float sw = ts->walking ? sinf(ts->manPhase) * 0.5f : 0;
  const uint16_t col = tft.color565(236, 236, 248), back = tft.color565(170, 170, 190), dark = tft.color565(10, 10, 14);
  const float hipX = mx, hipY = fy - 40, shX = mx + d * 2, shY = fy - 72;
  sThick(shX, shY, shX + d * sinf(-sw) * 32, shY + cosf(-sw) * 32, 5, back);           // arka kol
  sThick(hipX, hipY, hipX + d * sinf(-sw) * 40, hipY + cosf(-sw) * 40, 6, back);       // arka bacak
  sThick(hipX, hipY, hipX + d * sinf(sw) * 40, hipY + cosf(sw) * 40, 6, col);          // ön bacak
  sThick(hipX, hipY, shX, shY - 4, 9, col);                                            // gövde
  const float hx0 = mx + d * 3, hy0 = fy - 88;
  sCirc(hx0, hy0, 10, col);                                                            // kafa
  sRect(d > 0 ? hx0 : hx0 - 11, hy0 - 4, 11, 3, dark);                                 // gözlük
  sCirc(hx0 + d * 7, hy0 - 1, 2.5f, dark);
  float hx, hy;
  manHand(hx, hy);
  sThick(shX, shY, hx, hy, 5, col);                                                    // ön kol
  if (ts->cig == 0) {
    const float ex = hx + d * 8, ey = hy - 3;
    sThick(hx, hy, ex, ey, 2, TFT_WHITE);
    const bool hot = (ts->frame / 3) & 1;
    sCirc(ex, ey, 2, hot ? tft.color565(255, 210, 60) : tft.color565(255, 90, 20));
  }
}
static void drawCig() {
  if (ts->cig != 1) return;
  const float dx = cosf(ts->cigA) * 4, dy = sinf(ts->cigA) * 4;
  sThick(ts->cigX - dx, ts->cigY - dy, ts->cigX + dx, ts->cigY + dy, 2, TFT_WHITE);
  sCirc(ts->cigX + dx, ts->cigY + dy, 2.5f, tft.color565(255, 180, 40));
}
static void drawBurnScene() {
  for (int y = SY0; y < SY0 + TS_H; y++) wallRow(y, SB + (y - SY0) * W);
  if (ts->picOn) drawPic();
  drawMan();
  drawParts();
  drawCig();
}

static void sceneBurn(const String &next) {
  ts->picOn = true; ts->picK = 256; ts->manDir = 1; ts->cig = 0; ts->armA = 0.25f;
  const float PX = 104, PY = 36, PS = 120;
  const int iu = random(12, 48), iv = random(12, 48);
  ts->ix = PX + iu * PS / TX; ts->iy = PY + iv * PS / TX;
  // yanma haritası: çarpma noktasına uzaklık + pürüzlü gürültü
  {
    uint8_t g[9][9];
    for (auto &r : g) for (auto &v : r) v = random(42);
    for (int v = 0; v < TX; v++)
      for (int u = 0; u < TX; u++) {
        const float gx = u / 7.5f, gy = v / 7.5f;
        const int x0 = (int)gx, y0 = (int)gy;
        const float fx = gx - x0, fy = gy - y0;
        const float n = (g[y0][x0] * (1 - fx) + g[y0][x0 + 1] * fx) * (1 - fy) + (g[y0 + 1][x0] * (1 - fx) + g[y0 + 1][x0 + 1] * fx) * fy;
        const float dd = sqrtf((float)(u - iu) * (u - iu) + (float)(v - iv) * (v - iv)) * 2.4f + n;
        gBurn[v * TX + u] = dd > 250 ? 250 : (uint8_t)dd;
      }
  }
  uint32_t t0 = millis(), e, last = t0;
  float relX = 0, relY = 0;
  bool hit = false;
  while ((e = millis() - t0) < 6400) {
    const uint32_t now = millis();
    const float dt = (now - last) / 1000.0f;
    last = now;
    // tablo küçülüp duvara asılır
    const float s = easeInOutCubic(e / 600.0f);
    ts->picX = PX * s; ts->picY = PY * s; ts->picSz = 240 - (240 - PS) * s; ts->border = 7 * s;
    // adam yürüyerek gelir
    ts->manOn = e > 600 && e < 5200;
    if (e < 2000) { ts->walking = true; ts->manX = -25 + 87 * clamp01((e - 600) / 1400.0f); ts->manPhase += dt * 9; }
    else if (e < 3300) { ts->walking = false; ts->manX = 62; }
    if (e >= 2000 && e < 2350) ts->armA = 0.25f + 2.1f * smooth01((e - 2000) / 350.0f);
    if (e >= 2850 && e < 3200) ts->armA = 2.35f - 2.1f * smooth01((e - 2850) / 350.0f);
    if (e >= 3300) { ts->walking = true; ts->manDir = -1; ts->manX = 62 - 100 * clamp01((e - 3300) / 1600.0f); ts->manPhase += dt * 9; }
    // sigara dumanı
    if (ts->cig == 0 && ts->manOn && (ts->frame % 3) == 0) {
      float hx, hy; manHand(hx, hy);
      spawn(1, hx + ts->manDir * 8, hy - 4, frand(-6, 6), frand(-28, -18), frand(0.8f, 1.3f), 1.5f);
    }
    // fırlatma
    if (e >= 2350 && ts->cig == 0) { ts->cig = 1; manHand(relX, relY); relX += 8; }
    if (ts->cig == 1) {
      const float p = clamp01((e - 2350) / 500.0f);
      ts->cigX = relX + (ts->ix - relX) * p; ts->cigY = relY + (ts->iy - relY) * p - 55 * sinf(PI * p);
      ts->cigA = p * 14;
      if ((ts->frame & 1) == 0) spawn(2, ts->cigX, ts->cigY, frand(-10, 10), frand(-10, 10), 0.25f, 2);
      if (p >= 1) { ts->cig = 2; hit = true; for (int i = 0; i < 10; i++) spawn(2, ts->ix, ts->iy, frand(-90, 90), frand(-110, 20), frand(0.3f, 0.6f), 3); }
    }
    // yanma
    if (hit && e < 5000) {
      ts->burnOn = true;
      const float p = clamp01((e - 2850) / 2100.0f);
      ts->burnR = 275 * powf(p, 1.3f);
      ts->fireI = sinf(PI * p) * frand(0.65f, 1.0f);
      for (int i = 0; i < 3; i++) {
        const float a = frand(0, 2 * PI), r = (ts->burnR - 20) / 2.4f;
        const float fx = ts->ix + cosf(a) * r * PS / TX, fy = ts->iy + sinf(a) * r * PS / TX;
        if (r > 0 && fx > PX && fx < PX + PS && fy > PY && fy < PY + PS) spawn(2, fx, fy, frand(-15, 15), frand(-80, -40), frand(0.35f, 0.7f), frand(3, 6));
      }
      if ((ts->frame % 4) == 0 && ts->burnR > 30) spawn(3, ts->ix + frand(-30, 30), ts->iy + frand(-30, 10), frand(-8, 8), frand(-40, -25), frand(0.8f, 1.4f), 4);
    }
    // yeni resim belirir, sonra ekranı kaplar
    if (e >= 5000 && ts->burnOn) {
      ts->burnOn = false; ts->fireI = 0;
      loadTex(next);
      last = millis();
    }
    if (e >= 5000) {
      ts->picK = 256 * clamp01((e - 5000) / 700.0f);
      const float g = easeInOutCubic((e - 5800) / 500.0f);
      const float pop = e < 5800 ? 0.85f + 0.15f * easeOutBack(clamp01((e - 5000) / 600.0f)) : 1.0f;
      const float sz = PS * pop;
      ts->picSz = sz + (240 - sz) * g;
      ts->picX = (PX + (PS - sz) / 2) * (1 - g); ts->picY = (PY + (PS - sz) / 2) * (1 - g);
      ts->border = 7 * (1 - g);
    }
    partsStep(dt);
    renderFrame(drawBurnScene);
  }
  ts->picX = ts->picY = 0; ts->picSz = 240; ts->border = 0; ts->picK = 256; ts->burnOn = false;
  for (auto &p : ts->p) p.life = 0;
  renderFrame(drawBurnScene);
}

static void transFree() {
  if (tsp) { tsp->deleteSprite(); delete tsp; tsp = nullptr; }
  free(gTex); gTex = nullptr;
  free(gBurn); gBurn = nullptr;
  delete ts; ts = nullptr;
  SB = nullptr;
}
// Eski resimden yeni resme animasyonlu geçiş. Bellek yetmezse false döner.
bool bgTransition(const String &next, uint8_t kind) {
  closeBackground();   // GIF belleğini boşalt
  ensureGifThumb(bgName.length() ? bgName : cfg.current);
  ensureGifThumb(next);
  tsp = new (std::nothrow) TFT_eSprite(&tft);
  if (tsp) { tsp->setColorDepth(16); if (!tsp->createSprite(W, TS_H)) { delete tsp; tsp = nullptr; } }
  gTex = (uint16_t *)malloc(TX * TX * 2);
  if (kind == TR_BURN) gBurn = (uint8_t *)malloc(TX * TX);
  ts = new (std::nothrow) TState();
  if (!tsp || !gTex || !ts || (kind == TR_BURN && !gBurn)) {
    Serial.printf("gecis icin bellek yok, heap=%u\n", ESP.getFreeHeap());
    transFree();
    return false;
  }
  SB = (uint16_t *)tsp->getPointer();
  loadTex(bgName.length() ? bgName : cfg.current);
  if (kind == TR_CAR) sceneCar(next); else sceneBurn(next);
  transFree();
  bgName = next;
  refreshScreen();
  return true;
}
void runPendingBg() {
  pendingOn = false;
  uint8_t k = pendingKind ? pendingKind : cfg.bgAnim;
  pendingKind = 0;
  if (k == TR_MIX) { gTrFlip = !gTrFlip; k = gTrFlip ? TR_CAR : TR_BURN; }
  if (k == TR_OFF || !bgTransition(pendingBg, k)) { bgName = pendingBg; refreshScreen(); }
}
void queueBg(const String &name, uint8_t kind) {
  if (!kind && cfg.bgAnim == TR_OFF) { bgName = name; refreshScreen(); return; }
  pendingBg = name; pendingKind = kind; pendingOn = true;
}

// ---------------------------------------------------------------- HTTP API
void sendJson(int code, JsonDocument &doc) {
  String out;
  serializeJson(doc, out);
  server.send(code, "application/json", out);
}
void sendOk(bool ok, const char *msg = nullptr) {
  JsonDocument doc;
  doc["ok"] = ok;
  if (msg) doc["msg"] = msg;
  sendJson(ok ? 200 : 400, doc);
}

void handleInfo() {
  JsonDocument doc;
  doc["name"] = DEVICE_NAME;
  doc["fw"] = FW_VERSION;
  doc["w"] = W;
  doc["h"] = H;
  FSInfo fi; LittleFS.info(fi);
  doc["fsTotal"] = fi.totalBytes;
  doc["fsUsed"] = fi.usedBytes;
  doc["heap"] = ESP.getFreeHeap();
  doc["maxBlock"] = ESP.getMaxFreeBlockSize();
  doc["safeMode"] = safeMode;
  doc["night"] = isNight();
  doc["ringing"] = alarmRinging;
  doc["ip"] = WiFi.localIP().toString();
  doc["current"] = bgName;
  doc["up"] = millis() / 1000;
  doc["bgType"] = (int)bgType;
  doc["gifErr"] = gGifErr; doc["gifFails"] = gGifFails;
  doc["thumbs"] = [] () { int n = 0; Dir d = LittleFS.openDir("/th"); while (d.next()) n++; return n; } ();
  doc["reset"] = ESP.getResetInfo();
  time_t now = time(nullptr);
  doc["time"] = (uint32_t)now;
  JsonArray a = doc["files"].to<JsonArray>();
  for (auto &f : files) { JsonObject o = a.add<JsonObject>(); o["name"] = f.name; o["size"] = f.size; }
  settingsToJson(doc["settings"].to<JsonObject>());
  sendJson(200, doc);
}

void handleSettings() {
  JsonDocument doc;
  if (deserializeJson(doc, server.arg("plain"))) { sendOk(false, "bad json"); return; }
  const uint8_t oldRot = cfg.rotation; const bool oldInv = cfg.invert; const bool oldMir = cfg.mirror; const String oldTz = cfg.tz;
  settingsFromJson(doc.as<JsonObjectConst>());
  saveSettings();
  applyColors();
  applyDim();
  previewUntil = 0;
  applyBrightness();
  if (cfg.tz != oldTz) { setenv("TZ", cfg.tz.c_str(), 1); tzset(); }
  if (cfg.invert != oldInv) tft.invertDisplay(cfg.invert);
  if (cfg.rotation != oldRot || cfg.mirror != oldMir) applyOrientation();
  if (anim == AN_CONNECT) animCleanup();
  if (!alarmRinging) refreshScreen();
  handleInfo();
}

// /api/brightness?v=0..100[&night=1]  -> değeri 3 sn önizler ve kaydeder
void handleBrightness() {
  if (!server.hasArg("v")) { sendOk(false, "v?"); return; }
  const uint8_t v = constrain(server.arg("v").toInt(), 0, 100);
  if (server.arg("night") == "1") cfg.nightBri = v; else cfg.brightness = v;
  previewVal = v; previewUntil = millis() + 3000;
  applyBrightness();
  saveAt = millis() + 2000;
  sendOk(true);
}

void handleShow() {
  String n = sanitizeName(server.arg("name"));
  if (!n.length() || !fileExists(n)) { sendOk(false, "not found"); return; }
  cfg.current = n;
  saveSettings();
  if (anim == AN_CONNECT) animCleanup();
  if (n != bgName) queueBg(n, 0); else refreshScreen();
  sendOk(true);
}

void handleDelete() {
  String n = sanitizeName(server.arg("name"));
  if (!n.length() || !fileExists(n)) { sendOk(false, "not found"); return; }
  const bool wasShown = (bgName == n);
  if (wasShown) closeBackground();
  LittleFS.remove("/bg/" + n);
  LittleFS.remove(thumbPath(n));
  refreshFiles();
  if (cfg.current == n) { cfg.current = ""; saveSettings(); }
  if (wasShown) { bgName = files.empty() ? String("") : files[0].name; refreshScreen(); }
  sendOk(true);
}

String copyRestore;
void handleUploadStream() {
  HTTPUpload &up = server.upload();
  if (up.status == UPLOAD_FILE_START) {
    uploadName = sanitizeName(up.filename);
    uploadOk = uploadName.length() > 0;
    if (uploadOk) {
      alarmStop();
      copyRestore = bgName;
      if (bgName == uploadName) closeBackground();
      if (anim == AN_COPYDEMO) { anim = AN_NONE; cp.active = false; }
      copyBegin(uploadName, server.arg("size").toInt());
      uploadFile = LittleFS.open("/bg/_up.tmp", "w");
      if (!uploadFile) uploadOk = false;
    }
  } else if (up.status == UPLOAD_FILE_WRITE) {
    if (uploadOk && uploadFile && uploadFile.write(up.buf, up.currentSize) != up.currentSize) uploadOk = false;
    cp.done += up.currentSize;
    copyFrame(false);
  } else if (up.status == UPLOAD_FILE_END) {
    if (uploadFile) uploadFile.close();
    if (uploadOk) {
      LittleFS.remove("/bg/" + uploadName);
      LittleFS.remove(thumbPath(uploadName));
      uploadOk = LittleFS.rename("/bg/_up.tmp", "/bg/" + uploadName);
    }
    if (!uploadOk) LittleFS.remove("/bg/_up.tmp");
    refreshFiles();
  } else if (up.status == UPLOAD_FILE_ABORTED) {
    if (uploadFile) uploadFile.close();
    LittleFS.remove("/bg/_up.tmp");
    uploadOk = false;
  }
}
void handleUploadDone() {
  copyFinish(uploadOk);
  if (!uploadOk) {
    sendOk(false, "upload failed (name or space)");
    bgName = copyRestore; refreshScreen();
    return;
  }
  if (server.arg("show") == "1" || copyRestore == "" || copyRestore == uploadName) {
    cfg.current = uploadName;
    saveSettings();
    bgName = uploadName;
  } else {
    bgName = copyRestore;
  }
  refreshScreen();
  JsonDocument doc;
  doc["ok"] = true;
  doc["name"] = uploadName;
  sendJson(200, doc);
}

// /api/hello?name=Telefon  -> bağlanma animasyonu
void handleHello() {
  String n = server.arg("name");
  String clean;
  for (size_t i = 0; i < n.length() && clean.length() < 22; i++) {
    const char c = n[i];
    if (c >= 32 && c < 127) clean += c;
  }
  if (!clean.length()) clean = "telefon";
  sendOk(true);
  startConnectAnim(clean);
}
void handleAlarmStop() { alarmStop(); sendOk(true); }
void handleAlarmTest() { sendOk(true); alarmStart(server.hasArg("label") ? server.arg("label") : String("TEST")); }

// /api/anim?n=connect|copy|boot  -> animasyon önizleme
void handleAnim() {
  const String n = server.arg("n");
  sendOk(true);
  if (n == "connect") startConnectAnim("onizleme");
  else if (n == "copy") startCopyDemo();
  else if (n == "car" || n == "burn") {
    String next = bgName;
    for (size_t i = 0; i < files.size(); i++) if (files[i].name == bgName) { next = files[(i + 1) % files.size()].name; break; }
    if (!next.length() && !files.empty()) next = files[0].name;
    queueBg(next, n == "car" ? TR_CAR : TR_BURN);
  }
  else if (n == "boot") {
    if (anim == AN_CONNECT) animCleanup();
    if (anim != AN_NONE || cp.active) return;
    closeBackground();
    bootAnimation();
    applyBrightness();
    refreshScreen();
  }
}

void handleWifiReset() {
  sendOk(true);
  delay(300);
  WiFi.persistent(true);
  WiFi.disconnect(true);
  ESP.eraseConfig();
  ESP.restart();
}
void handleReboot() {
  sendOk(true);
  delay(300);
  ESP.restart();
}
void handleRoot() {
  String s = F("<!doctype html><meta name=viewport content='width=device-width'>"
               "<body style='font-family:sans-serif;background:#111;color:#eee;padding:20px'>"
               "<h2>magicube</h2><p>Firmware ");
  s += FW_VERSION;
  s += F("</p><p>Telefon uygulamasiyla kontrol edin.</p>"
         "<p><a style='color:#6cf' href='/api/info'>/api/info</a> &middot; "
         "<a style='color:#6cf' href='/update'>Firmware guncelle</a></p></body>");
  server.send(200, "text/html", s);
}

void startServices() {
  setenv("TZ", cfg.tz.c_str(), 1);
  tzset();
  configTime(cfg.tz.c_str(), "pool.ntp.org", "time.google.com");

  if (MDNS.begin(DEVICE_NAME)) {
    MDNS.addService("http", "tcp", 80);
    MDNS.addService(DEVICE_NAME, "tcp", 80);
    MDNS.addServiceTxt(DEVICE_NAME, "tcp", "fw", FW_VERSION);
  }

  server.on("/", HTTP_GET, handleRoot);
  server.on("/api/info", HTTP_GET, handleInfo);
  server.on("/api/settings", HTTP_POST, handleSettings);
  server.on("/api/brightness", HTTP_POST, handleBrightness);
  server.on("/api/show", HTTP_POST, handleShow);
  server.on("/api/delete", HTTP_POST, handleDelete);
  server.on("/api/upload", HTTP_POST, handleUploadDone, handleUploadStream);
  server.on("/api/hello", HTTP_POST, handleHello);
  server.on("/api/anim", HTTP_POST, handleAnim);
  server.on("/api/alarm/stop", HTTP_POST, handleAlarmStop);
  server.on("/api/alarm/test", HTTP_POST, handleAlarmTest);
  server.on("/api/wifi_reset", HTTP_POST, handleWifiReset);
  server.on("/api/reboot", HTTP_POST, handleReboot);
  server.serveStatic("/bg/", LittleFS, "/bg/");   // uygulama küçük resimleri için
  server.onNotFound([]() { server.send(404, "text/plain", "not found"); });
  updater.setup(&server, "/update");
  server.begin();
  servicesUp = true;

  String ip = WiFi.localIP().toString();
  applyBrightness();
  drawInfoScreen(safeMode ? "GUVENLI MOD" : "Wi-Fi OK", ip.c_str(), safeMode ? "/update ile yeniden yukle" : "uygulamada bu adresi kullan", "magicube.local");
  ipScreenUntil = millis() + 4000;
}

// ---------------------------------------------------------------- döngü işleri
static bool anyRainbow() {
  return (cfg.showClock && cfg.colorMode == CM_RAINBOW) || (L[LY_DATE].on && cfg.dateMode == CM_RAINBOW) ||
         (L[LY_TEXT].on && cfg.textMode == CM_RAINBOW);
}
static void redrawLayer(const Layer &l) {
  if (l.bot >= l.top) redrawRows(max(0, l.top - 5), min(H - 1, l.bot + 5));
}
static bool needsSecondTick() {
  if (anyRainbow()) return true;
  if (!cfg.showClock) return false;
  if (cfg.showSec && cfg.clockStyle != ST_ANALOG && cfg.clockStyle != ST_STACKED && cfg.clockStyle != ST_RADAR) return true;
  if (cfg.clockStyle == ST_ANALOG) return cfg.seconds;
  if (cfg.clockStyle == ST_RADAR) return true;
  if (cfg.clockStyle == ST_STACKED) return false;
  return cfg.blink;
}

void makeHM(bool valid, const struct tm *t, char *out) {
  if (valid) {
    const int hh = cfg.h24 ? t->tm_hour : ((t->tm_hour + 11) % 12 + 1);
    if (cfg.showSec && cfg.clockStyle != ST_ANALOG && cfg.clockStyle != ST_STACKED && cfg.clockStyle != ST_RADAR)
      snprintf(out, 12, "%02d:%02d:%02d", hh, t->tm_min, t->tm_sec);
    else
      snprintf(out, 12, "%02d:%02d", hh, t->tm_min);
  } else {
    strcpy(out, "--:--");
  }
}

void runTransition(bool valid, const struct tm *t) {
  if (bgType == BG_GIF || cfg.clockStyle == ST_ANALOG || cfg.clockStyle == ST_RADAR) return;
  if (cfg.clockAnim == CA_SLIDE) {
    for (int k = 1; k <= 6; k++) {
      buildMask(valid, t, k / 7.0f);
      redrawDirty();
      yield();
    }
  } else if (cfg.clockAnim == CA_GLITCH) {
    buildMask(valid, t, 1.0f);
    gGlitch = true;
    for (int k = 0; k < 5; k++) {
      int y = 0;
      while (y < MASK_ROWS) {
        const int band = random(3, 14);
        const int8_t off = random(4) == 0 ? 0 : random(-12, 13);
        for (int i = 0; i < band && y < MASK_ROWS; i++) gOffX[y++] = off;
      }
      dirtyY0 = max(0, L[LY_CLOCK].top - 6); dirtyY1 = min(H - 1, L[LY_CLOCK].bot + 6);
      redrawDirty();
      delay(30);
    }
    gGlitch = false;
    dirtyY0 = max(0, L[LY_CLOCK].top - 6); dirtyY1 = min(H - 1, L[LY_CLOCK].bot + 6);
  }
}

void clockTick() {
  time_t now = time(nullptr);
  const bool valid = now > 1700000000;
  struct tm tmv;
  localtime_r(&now, &tmv);
  const long key = valid ? (long)tmv.tm_yday * 1440 + tmv.tm_hour * 60 + tmv.tm_min : -2;
  const bool first = (lastKey == -99);
  const bool minuteChanged = key != lastKey;
  const bool secTick = needsSecondTick() && valid && (long)now != lastSec;
  if (!minuteChanged && !secTick) return;
  lastSec = now;

  const bool rb = anyRainbow();
  if (rb) { gHue = fmodf(gHue + 6, 360); updateRainbow(); }
  const int d0 = L[LY_DATE].top, d1 = L[LY_DATE].bot;
  const bool dateChanged = buildDate(valid, &tmv);

  if (minuteChanged) {
    lastKey = key;
    strcpy(gPrevHM, gCurHM);
    makeHM(valid, &tmv, gCurHM);
    if (!first && valid && strcmp(gPrevHM, gCurHM) != 0 && cfg.showClock) runTransition(valid, &tmv);
  } else {
    makeHM(valid, &tmv, gCurHM);
  }
  buildMask(valid, &tmv, 1.0f);
  if (first) { dirtyY0 = 0; dirtyY1 = H - 1; }
  redrawDirty();
  if (first) return;
  const Layer &dl = L[LY_DATE];
  if (dateChanged) {
    const int y0 = min(d0, dl.top), y1 = max(d1, dl.bot);
    if (y1 >= y0) redrawRows(max(0, y0 - 5), min(H - 1, y1 + 5));
  } else if (rb && cfg.dateMode == CM_RAINBOW) redrawLayer(dl);
  if (rb && cfg.textMode == CM_RAINBOW) redrawLayer(L[LY_TEXT]);
}

void playTick() {
  if (bgType != BG_GIF || !gif || millis() < nextFrameAt) return;
  int d = 0;
  tft.startWrite();
  int r = gif->playFrame(false, &d);
  tft.endWrite();
  if (r < 0) {   // kare okunamadı: resmi kaybetmek yerine dosyayı yeniden aç
    gGifFails++;
    const String n = bgName;
    closeBackground(); showBackground(n);
    return;
  }
  if (r == 0) gif->reset();
  nextFrameAt = millis() + (d > 0 ? d : 100);
}

void slideTick() {
  if (cfg.slideSec == 0 || files.size() < 2) return;
  if (millis() - shownAt < cfg.slideSec * 1000UL) return;
  size_t idx = 0;
  for (size_t i = 0; i < files.size(); i++) if (files[i].name == bgName) { idx = (i + 1) % files.size(); break; }
  shownAt = millis();
  queueBg(files[idx].name, 0);
}

// ---------------------------------------------------------------- setup / loop
void checkCrashLoop() {
  RtcBoot rb;
  ESP.rtcUserMemoryRead(0, (uint32_t *)&rb, sizeof(rb));
  if (rb.magic != RTC_MAGIC) { rb.magic = RTC_MAGIC; rb.crashes = 0; }
  const uint32_t reason = ESP.getResetInfoPtr()->reason;
  const bool crash = reason == REASON_EXCEPTION_RST || reason == REASON_SOFT_WDT_RST || reason == REASON_WDT_RST;
  rb.crashes = crash ? rb.crashes + 1 : 0;
  ESP.rtcUserMemoryWrite(0, (uint32_t *)&rb, sizeof(rb));
  safeMode = rb.crashes >= 3;
  Serial.printf("reset reason %u, crashes %u%s\n", reason, rb.crashes, safeMode ? " -> SAFE MODE" : "");
}
void clearCrashCount() {
  RtcBoot rb = {RTC_MAGIC, 0};
  ESP.rtcUserMemoryWrite(0, (uint32_t *)&rb, sizeof(rb));
}

void setup() {
  Serial.begin(115200);
  Serial.printf("\nmagicube %s\n", FW_VERSION);
  checkCrashLoop();
  bootOkAt = millis() + 60000;

  pinMode(PIN_BL, OUTPUT);
  analogWriteRange(255);
  analogWriteFreq(1000);
  setBacklight(0);

  tft.init();
  if (!LittleFS.begin()) { LittleFS.format(); LittleFS.begin(); }
  LittleFS.mkdir("/bg");
  LittleFS.remove("/bg/_up.tmp");
  loadSettings();
  applyOrientation();
  tft.invertDisplay(cfg.invert);
  applyColors();
  applyDim();

  TJpgDec.setJpgScale(1);
  TJpgDec.setSwapBytes(true);
  TJpgDec.setCallback(jpgOut);
  refreshFiles();

  if (!safeMode) bootAnimation();

  WiFi.mode(WIFI_STA);
  WiFi.hostname(DEVICE_NAME);
  drawInfoScreen("magicube", "Wi-Fi...", "kayitli aga baglaniyor", nullptr);
  applyBrightness();

  wm = new WiFiManager();
  wm->setConfigPortalBlocking(false);
  wm->setConnectTimeout(20);
  wm->setTitle("magicube");
  wm->setHostname(DEVICE_NAME);
  wm->setClass("invert");
  if (wm->autoConnect(DEVICE_NAME)) {
    delete wm; wm = nullptr;
    startServices();
  } else {
    portalMode = true;
    drawInfoScreen("Wi-Fi kurulumu", "Ag: magicube", "telefonla bu aga baglan, sonra ac:", "192.168.4.1");
  }
}

void loop() {
  if (portalMode) {
    wm->process();
    if (WiFi.status() == WL_CONNECTED) {
      portalMode = false;
      wm->stopConfigPortal();
      delete wm; wm = nullptr;
      startServices();
    }
    return;
  }
  if (!servicesUp) return;

  server.handleClient();
  MDNS.update();
  if (bootOkAt && millis() > bootOkAt) { bootOkAt = 0; clearCrashCount(); }
  if (safeMode) return;   // ekran işleri yok, sadece API ve /update

  briTick();
  if (saveAt && millis() > saveAt) { saveAt = 0; saveSettings(); }

  if (ipScreenUntil) {
    if (millis() < ipScreenUntil) return;
    ipScreenUntil = 0;
    refreshScreen();
  }

  checkAlarms();
  if (alarmRinging) { alarmStep(); return; }
  if (anim != AN_NONE) { animStep(); return; }
  if (pendingOn) { runPendingBg(); return; }

  clockTick();
  playTick();
  slideTick();
}
