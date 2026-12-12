package com.example.firmware

import com.example.model.HudSettings
import com.example.model.PacketFormat

enum class FirmwareTemplateMode(val label: String) {
    ST7735_NIMBLE("ESP32-C3 + TFT 1.8\" ST7735S (NimBLE)"),
    ST7735_BLEDEVICE("ESP32-C3 + TFT 1.8\" ST7735S (BLEDevice)")
}

/**
 * Generates production-ready Arduino firmware for ESP32-C3 SuperMini + 1.8" SPI TFT ST7735S:
 * - Safe non-strapping GPIO mapping for ESP32-C3 SuperMini (avoids GPIO 2/8/9 boot strapping pins)
 * - Thread-safe BLE RX queue with portMUX spinlock (prevents SPI crash from BLE callback task)
 * - Auto-compatible with BOTH NimBLE-Arduino 1.x & 2.x (via __has_include(<NimBLEConnInfo.h>))
 *   and ESP32 Arduino Core 2.x & 3.x (BLEDevice with MTU 247)
 * - Dynamic orientation over BLE Nordic UART Service (NUS):
 *     ROT|0 -> Portrait 128x160 (default): OSM Mini-Map + side roads + GFXcanvas16 LED marquee
 *     ROT|1 -> Landscape 160x128: Google Maps turn-by-turn HUD
 * - Full maneuver vector icons (Straight, Left/Right, Slight, Sharp, U-turn, Roundabout, Arrive)
 * - Zero 1Hz flicker in Portrait mode (clock tick only redraws when clock is visible)
 */
object Esp32FirmwareGenerator {

    fun generateSketch(
        settings: HudSettings,
        mode: FirmwareTemplateMode = FirmwareTemplateMode.ST7735_NIMBLE
    ): String {
        val isJson = settings.packetFormat == PacketFormat.JSON
        val useNimBle = mode == FirmwareTemplateMode.ST7735_NIMBLE

        val bleIncludes = if (useNimBle) {
            """
#include <NimBLEDevice.h>
#if __has_include(<NimBLEConnInfo.h>)
  #define NDH_NIMBLE_V2 1
#else
  #define NDH_NIMBLE_V2 0
#endif
            """.trimIndent()
        } else {
            """
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>
            """.trimIndent()
        }

        val jsonInclude = if (isJson) "#include <ArduinoJson.h>\n" else ""

        val navParseBody = if (isJson) {
            """
void parseNavData(const String& raw) {
  JsonDocument doc;
  if (deserializeJson(doc, raw)) return;
  navActive   = (doc["nav"] | 0) == 1;
  maneuver    = String((const char*)(doc["m"] | "IDLE"));
  nextDist    = String((const char*)(doc["d"] | "--"));
  String newStreet = String((const char*)(doc["s"] | ""));
  if (newStreet != streetName) { streetName = newStreet; marqueeOffsetPx = 0; }
  remDist     = String((const char*)(doc["rd"] | "--"));
  travDist    = String((const char*)(doc["td"] | "0m"));
  remTime     = String((const char*)(doc["t"] | "--"));
  etaStr      = String((const char*)(doc["e"] | "--:--"));
  progressPct = doc["p"] | 0;
  speedKmh    = doc["v"] | 0;
  rbExit      = doc["rb"] | 0;
  syncClockFromString(String((const char*)(doc["clk"] | "")));
  needRedraw  = true;
}
            """.trimIndent()
        } else {
            """
void parseNavData(const String& raw) {
  if (!raw.startsWith("NAV|")) return;
  maneuver    = getField(raw, '|', 1);
  navActive   = (maneuver != "IDLE");
  nextDist    = getField(raw, '|', 2);
  String newStreet = getField(raw, '|', 3);
  if (newStreet != streetName) { streetName = newStreet; marqueeOffsetPx = 0; }
  remDist     = getField(raw, '|', 4);
  travDist    = getField(raw, '|', 5);
  remTime     = getField(raw, '|', 6);
  etaStr      = getField(raw, '|', 7);
  progressPct = getField(raw, '|', 8).toInt();
  speedKmh    = getField(raw, '|', 9).toInt();
  rbExit      = getField(raw, '|', 10).toInt();
  String clk  = getField(raw, '|', 11);
  if (clk.length() >= 8) syncClockFromString(clk);
  needRedraw  = true;
}
            """.trimIndent()
        }

        val bleCallbacksAndInit = if (useNimBle) {
            """
class ServerCallbacks : public NimBLEServerCallbacks {
#if NDH_NIMBLE_V2
  void onConnect(NimBLEServer* pServer, NimBLEConnInfo& connInfo) override {
    bleConnected = true;
    bleStateDirty = true;
  }
  void onDisconnect(NimBLEServer* pServer, NimBLEConnInfo& connInfo, int reason) override {
    bleConnected = false;
    bleDisconnectedFlag = true;
    NimBLEDevice::startAdvertising();
  }
#else
  void onConnect(NimBLEServer* pServer) {
    bleConnected = true;
    bleStateDirty = true;
  }
  void onDisconnect(NimBLEServer* pServer) {
    bleConnected = false;
    bleDisconnectedFlag = true;
    NimBLEDevice::startAdvertising();
  }
#endif
};

class RxCallbacks : public NimBLECharacteristicCallbacks {
#if NDH_NIMBLE_V2
  void onWrite(NimBLECharacteristic* pChar, NimBLEConnInfo& connInfo) override {
    std::string val = pChar->getValue();
    if (!val.empty()) enqueueRxBytes(val.c_str(), val.length());
  }
#else
  void onWrite(NimBLECharacteristic* pChar) {
    std::string val = pChar->getValue();
    if (!val.empty()) enqueueRxBytes(val.c_str(), val.length());
  }
#endif
};

void initBle() {
  NimBLEDevice::init("NDH_NAVI_C3");
  NimBLEDevice::setMTU(247);
  NimBLEServer* pServer = NimBLEDevice::createServer();
  pServer->setCallbacks(new ServerCallbacks());
  NimBLEService* pService = pServer->createService(SERVICE_UUID);
  NimBLECharacteristic* pRxChar = pService->createCharacteristic(
    CHAR_RX_UUID,
    NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR
  );
  pRxChar->setCallbacks(new RxCallbacks());
  pService->createCharacteristic(CHAR_TX_UUID, NIMBLE_PROPERTY::NOTIFY);
  pService->start();
  NimBLEAdvertising* pAdv = NimBLEDevice::getAdvertising();
  pAdv->addServiceUUID(SERVICE_UUID);
#if NDH_NIMBLE_V2
  pAdv->enableScanResponse(true);
#else
  pAdv->setScanResponse(true);
#endif
  pAdv->start();
}
            """.trimIndent()
        } else {
            """
class ServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* pServer) {
    bleConnected = true;
    bleStateDirty = true;
  }
  void onDisconnect(BLEServer* pServer) {
    bleConnected = false;
    bleDisconnectedFlag = true;
    BLEDevice::startAdvertising();
  }
};

class RxCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* pChar) {
    String chunk = pChar->getValue().c_str();
    if (chunk.length() > 0) enqueueRxBytes(chunk.c_str(), chunk.length());
  }
};

void initBle() {
  BLEDevice::init("NDH_NAVI_C3");
  BLEDevice::setMTU(247);
  BLEServer* pServer = BLEDevice::createServer();
  pServer->setCallbacks(new ServerCallbacks());
  BLEService* pService = pServer->createService(SERVICE_UUID);
  BLECharacteristic* pRxChar = pService->createCharacteristic(
    CHAR_RX_UUID,
    BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR
  );
  pRxChar->setCallbacks(new RxCallbacks());
  BLECharacteristic* pTxChar = pService->createCharacteristic(
    CHAR_TX_UUID,
    BLECharacteristic::PROPERTY_NOTIFY
  );
  pTxChar->addDescriptor(new BLE2902());
  pService->start();
  BLEAdvertising* pAdv = BLEDevice::getAdvertising();
  pAdv->addServiceUUID(SERVICE_UUID);
  pAdv->setScanResponse(true);
  pAdv->setMinPreferred(0x06);
  BLEDevice::startAdvertising();
}
            """.trimIndent()
        }

        return """
/*
 * NDH Navi — ESP32-C3 SuperMini + TFT 1.8" SPI ST7735S (16-bit RGB 65K)
 * Che do mac dinh (ROT|0): Doc 128x160 — Ban do OSM Mini-Map + nhanh re phu + ten duong lon cuon LED
 * Che do Google Maps (ROT|1): Ngang 160x128 — Thong bao chi duong tu Google Maps
 *
 * Thu vien can cai trong Arduino IDE:
 *   1. Adafruit GFX Library
 *   2. Adafruit ST7735 and ST7789 Library
 *   3. ${if (useNimBle) "NimBLE-Arduino (tuong thich ca v1.x va v2.x)" else "ESP32 BLE Arduino (co san trong goi Board esp32)"}${if (isJson) "\n *   4. ArduinoJson (v7+)" else ""}
 *
 * So do noi day SPI an toan cho ESP32-C3 SuperMini -> TFT 1.8" ST7735S
 * (tranh cac chan strapping GPIO 2, GPIO 8, GPIO 9 de mach boot on dinh 100%):
 *   VCC      -> 3.3V
 *   GND      -> GND
 *   SCL(SCK) -> GPIO 4  (SPI2 SCK mac dinh)
 *   SDA(MOSI)-> GPIO 6  (SPI2 MOSI mac dinh)
 *   CS       -> GPIO 7  (SPI2 SS mac dinh)
 *   DC (A0)  -> GPIO 1  (GPIO an toan, khong phai chan strapping)
 *   RES(RST) -> GPIO 3  (GPIO an toan)
 *   LED(BL)  -> 3.3V    (hoac GPIO 10 neu muon dieu chinh do sang PWM)
 *   (Neu dung khe the SD tren man hinh: MISO -> GPIO 5, SD_CS -> GPIO 10)
 */
#include <SPI.h>
#include <Adafruit_GFX.h>
#include <Adafruit_ST7735.h>
$bleIncludes
$jsonInclude
#define TFT_SCK  4
#define TFT_MOSI 6
#define TFT_CS   7
#define TFT_DC   1
#define TFT_RST  3

#define SERVICE_UUID "${settings.serviceUuid}"
#define CHAR_RX_UUID "${settings.rxCharacteristicUuid}"
#define CHAR_TX_UUID "${settings.txCharacteristicUuid}"

// 16-bit RGB565 Palette (#4168E1 Cobalt)
#define COL_BG       0x0862 // #080C15
#define COL_PANEL    0x10C5 // #121A2C
#define COL_DIVIDER  0x2189 // #25324E
#define COL_SIDEROAD 0x63AD // #64748B (nhanh duong khong re)
#define COL_COBALT   0x435C // #4168E1
#define COL_OFFROUTE 0xB2A0 // #B45309 (canh bao lech tuyen)
#define COL_CYAN     0x3DFB // #38BDF8
#define COL_GREEN    0x262B // #22C55E
#define COL_AMBER    0xFDE4 // #FBBF24
#define COL_WHITE    0xFFFF
#define COL_MUTED    0x8D18 // #8FA1C4

Adafruit_ST7735 tft = Adafruit_ST7735(TFT_CS, TFT_DC, TFT_RST);
GFXcanvas16 streetCanvas(90, 18); // Vung dem cuon LED muot, khong bao gio lap mui ten

// Thread-safe BLE RX buffer (xu ly hoan toan trong loop() de tranh xung dot SPI)
portMUX_TYPE rxMux = portMUX_INITIALIZER_UNLOCKED;
String pendingRxData = "";
String rxBuffer = "";
volatile bool bleConnected = false;
volatile bool bleStateDirty = false;
volatile bool bleDisconnectedFlag = false;

bool navActive = false;
bool isPortraitMode = true; // Mac dinh: Doc 128x160 (OSM Mini-Map)
bool needRedraw = true;

String maneuver = "IDLE";
String nextDist = "--";
String streetName = "";
String remDist = "--";
String travDist = "0m";
String remTime = "--";
String etaStr = "--:--";
String clockStr = "--:--:--";
int progressPct = 0;
int speedKmh = 0;
int rbExit = 0;

// Trang thai cuon LED cho ten duong co lon
int marqueeOffsetPx = 0;
unsigned long lastMarqueeMillis = 0;

// Bo dem Mini-Map vector (toa do pixel cho khung 128x86)
#define MAX_MAP_PTS 20
#define MAX_SIDE_ROADS 8
int mapX[MAX_MAP_PTS];
int mapY[MAX_MAP_PTS];
int mapPtCount = 0;
int sideX0[MAX_SIDE_ROADS], sideY0[MAX_SIDE_ROADS];
int sideX1[MAX_SIDE_ROADS], sideY1[MAX_SIDE_ROADS];
int sideRoadCount = 0;
int turnX = -1, turnY = -1;
int mapScaleM = 250;

int clkHour = 0, clkMin = 0, clkSec = 0;
bool hasClockSync = false;
unsigned long lastClockMillis = 0;

void enqueueRxBytes(const char* data, size_t len) {
  portENTER_CRITICAL(&rxMux);
  if (pendingRxData.length() + len > 1024) {
    pendingRxData = "";
  }
  for (size_t i = 0; i < len; i++) {
    pendingRxData += data[i];
  }
  portEXIT_CRITICAL(&rxMux);
}

String getField(const String& data, char sep, int index) {
  int found = 0;
  int strIndex[] = {0, -1};
  int maxIndex = data.length() - 1;
  for (int i = 0; i <= maxIndex && found <= index; i++) {
    if (data.charAt(i) == sep || i == maxIndex) {
      found++;
      strIndex[0] = strIndex[1] + 1;
      strIndex[1] = (i == maxIndex && data.charAt(i) != sep) ? i + 1 : i;
    }
  }
  return found > index ? data.substring(strIndex[0], strIndex[1]) : "";
}

void formatClockBuffer() {
  char buf[9];
  snprintf(buf, sizeof(buf), "%02d:%02d:%02d", clkHour, clkMin, clkSec);
  clockStr = String(buf);
}

void syncClockFromString(const String& clk) {
  if (clk.length() < 8 || clk.charAt(2) != ':' || clk.charAt(5) != ':') return;
  int h = clk.substring(0, 2).toInt();
  int m = clk.substring(3, 5).toInt();
  int s = clk.substring(6, 8).toInt();
  if (h < 0 || h >= 24 || m < 0 || m >= 60 || s < 0 || s >= 60) return;
  clkHour = h; clkMin = m; clkSec = s;
  hasClockSync = true;
  lastClockMillis = millis();
  formatClockBuffer();
}

bool tickLocalClock() {
  if (!hasClockSync) return false;
  unsigned long now = millis();
  if (now - lastClockMillis < 1000UL) return false;
  unsigned long elapsed = (now - lastClockMillis) / 1000UL;
  lastClockMillis += elapsed * 1000UL;
  unsigned long total = (unsigned long)clkHour * 3600UL + (unsigned long)clkMin * 60UL + (unsigned long)clkSec + elapsed;
  total %= 86400UL;
  clkHour = (int)(total / 3600UL);
  clkMin = (int)((total % 3600UL) / 60UL);
  clkSec = (int)(total % 60UL);
  formatClockBuffer();
  return true;
}

// Cat doan thang Cohen-Sutherland de net ve mini-map KHONG BAO GIO tran len banner tren/duoi
int computeOutCode(int x, int y, int xmin, int ymin, int xmax, int ymax) {
  int code = 0;
  if (x < xmin) code |= 1;
  else if (x > xmax) code |= 2;
  if (y < ymin) code |= 4;
  else if (y > ymax) code |= 8;
  return code;
}

void drawClippedLine(int x0, int y0, int x1, int y1, int xmin, int ymin, int xmax, int ymax, uint16_t col) {
  int out0 = computeOutCode(x0, y0, xmin, ymin, xmax, ymax);
  int out1 = computeOutCode(x1, y1, xmin, ymin, xmax, ymax);
  for (int iter = 0; iter < 12; iter++) {
    if (!(out0 | out1)) {
      tft.drawLine(x0, y0, x1, y1, col);
      return;
    }
    if (out0 & out1) return;
    int out = out0 ? out0 : out1;
    int x = 0, y = 0;
    if (out & 8) {
      if (y1 == y0) return;
      x = x0 + (int)((long)(x1 - x0) * (ymax - y0) / (y1 - y0));
      y = ymax;
    } else if (out & 4) {
      if (y1 == y0) return;
      x = x0 + (int)((long)(x1 - x0) * (ymin - y0) / (y1 - y0));
      y = ymin;
    } else if (out & 2) {
      if (x1 == x0) return;
      y = y0 + (int)((long)(y1 - y0) * (xmax - x0) / (x1 - x0));
      x = xmax;
    } else {
      if (x1 == x0) return;
      y = y0 + (int)((long)(y1 - y0) * (xmin - x0) / (x1 - x0));
      x = xmin;
    }
    if (out == out0) {
      x0 = x; y0 = y;
      out0 = computeOutCode(x0, y0, xmin, ymin, xmax, ymax);
    } else {
      x1 = x; y1 = y;
      out1 = computeOutCode(x1, y1, xmin, ymin, xmax, ymax);
    }
  }
}

void parseMiniMapPacket(const String& raw) {
  // Format: MAP|x0,y0;x1,y1;...|tx,ty|scaleMeters|sx0,sy0-sx1,sy1;...
  String ptsStr = getField(raw, '|', 1);
  String turnStr = getField(raw, '|', 2);
  String scaleStr = getField(raw, '|', 3);
  String sideStr = getField(raw, '|', 4);

  mapPtCount = 0;
  int start = 0;
  while (start < (int)ptsStr.length() && mapPtCount < MAX_MAP_PTS) {
    int semi = ptsStr.indexOf(';', start);
    if (semi == -1) semi = ptsStr.length();
    String pair = ptsStr.substring(start, semi);
    int comma = pair.indexOf(',');
    if (comma > 0) {
      mapX[mapPtCount] = pair.substring(0, comma).toInt();
      mapY[mapPtCount] = pair.substring(comma + 1).toInt();
      mapPtCount++;
    }
    start = semi + 1;
  }

  sideRoadCount = 0;
  start = 0;
  while (start < (int)sideStr.length() && sideRoadCount < MAX_SIDE_ROADS) {
    int semi = sideStr.indexOf(';', start);
    if (semi == -1) semi = sideStr.length();
    String seg = sideStr.substring(start, semi);
    int dash = seg.indexOf('-');
    if (dash > 0) {
      String pA = seg.substring(0, dash);
      String pB = seg.substring(dash + 1);
      int cA = pA.indexOf(',');
      int cB = pB.indexOf(',');
      if (cA > 0 && cB > 0) {
        sideX0[sideRoadCount] = pA.substring(0, cA).toInt();
        sideY0[sideRoadCount] = pA.substring(cA + 1).toInt();
        sideX1[sideRoadCount] = pB.substring(0, cB).toInt();
        sideY1[sideRoadCount] = pB.substring(cB + 1).toInt();
        sideRoadCount++;
      }
    }
    start = semi + 1;
  }

  int tComma = turnStr.indexOf(',');
  if (tComma > 0) {
    turnX = turnStr.substring(0, tComma).toInt();
    turnY = turnStr.substring(tComma + 1).toInt();
  } else {
    turnX = -1;
    turnY = -1;
  }
  if (scaleStr.length() > 0) {
    mapScaleM = scaleStr.toInt();
  }
  needRedraw = true;
}

$navParseBody

void handleIncomingLine(const String& line) {
  if (line.startsWith("ROT|")) {
    int rot = getField(line, '|', 1).toInt();
    bool portrait = (rot == 0);
    if (portrait != isPortraitMode) {
      isPortraitMode = portrait;
      tft.setRotation(isPortraitMode ? 0 : 1);
    }
    needRedraw = true;
    return;
  }
  if (line.startsWith("MAP|")) {
    parseMiniMapPacket(line);
    return;
  }
  parseNavData(line);
}

void processPendingBleData() {
  if (bleDisconnectedFlag) {
    bleDisconnectedFlag = false;
    navActive = false;
    mapPtCount = 0;
    sideRoadCount = 0;
    needRedraw = true;
  }
  if (bleStateDirty) {
    bleStateDirty = false;
    needRedraw = true;
  }

  String chunk = "";
  portENTER_CRITICAL(&rxMux);
  if (pendingRxData.length() > 0) {
    chunk = pendingRxData;
    pendingRxData = "";
  }
  portEXIT_CRITICAL(&rxMux);

  if (chunk.length() == 0) return;
  if (rxBuffer.length() + chunk.length() > 1024) rxBuffer = "";
  rxBuffer += chunk;

  int nl = rxBuffer.indexOf('\n');
  while (nl != -1) {
    String line = rxBuffer.substring(0, nl);
    line.trim();
    rxBuffer = rxBuffer.substring(nl + 1);
    if (line.length() > 0) handleIncomingLine(line);
    nl = rxBuffer.indexOf('\n');
  }
}

$bleCallbacksAndInit

uint16_t arrowColorFor(const String& m) {
  if (m == "AR") return COL_GREEN;
  if (m == "HL" || m == "HR" || m == "UL" || m == "UR") return COL_AMBER;
  return COL_CYAN;
}

uint16_t portraitBannerColor() {
  if (streetName.startsWith("Quay lai")) return COL_OFFROUTE;
  return COL_COBALT;
}

void drawNavArrow(int ox, int oy, int sz, const String& m, int exitNum, uint16_t col) {
  float s = sz / 48.0f;
  auto sx = [&](int v) { return ox + (int)(v * s); };
  auto sy = [&](int v) { return oy + (int)(v * s); };
  auto sw = [&](int v) { return max(1, (int)(v * s)); };

  if (m == "TL" || m == "KL") {
    tft.fillRect(sx(28), sy(16), sw(8), sw(28), col);
    tft.fillRect(sx(16), sy(16), sw(20), sw(8), col);
    tft.fillTriangle(sx(4), sy(20), sx(18), sy(8), sx(18), sy(32), col);
  } else if (m == "TR" || m == "KR") {
    tft.fillRect(sx(12), sy(16), sw(8), sw(28), col);
    tft.fillRect(sx(12), sy(16), sw(20), sw(8), col);
    tft.fillTriangle(sx(44), sy(20), sx(30), sy(8), sx(30), sy(32), col);
  } else if (m == "SL") {
    tft.fillRect(sx(26), sy(24), sw(7), sw(20), col);
    for (int d = -2; d <= 2; d++) {
      tft.drawLine(sx(29) + d, sy(26), sx(14) + d, sy(11), col);
    }
    tft.fillTriangle(sx(8), sy(6), sx(24), sy(8), sx(10), sy(22), col);
  } else if (m == "SR") {
    tft.fillRect(sx(15), sy(24), sw(7), sw(20), col);
    for (int d = -2; d <= 2; d++) {
      tft.drawLine(sx(19) + d, sy(26), sx(34) + d, sy(11), col);
    }
    tft.fillTriangle(sx(40), sy(6), sx(24), sy(8), sx(38), sy(22), col);
  } else if (m == "HL") {
    tft.fillRect(sx(30), sy(12), sw(7), sw(32), col);
    for (int d = -2; d <= 2; d++) {
      tft.drawLine(sx(32) + d, sy(14), sx(14) + d, sy(32), col);
    }
    tft.fillTriangle(sx(6), sy(38), sx(22), sy(36), sx(10), sy(24), col);
  } else if (m == "HR") {
    tft.fillRect(sx(11), sy(12), sw(7), sw(32), col);
    for (int d = -2; d <= 2; d++) {
      tft.drawLine(sx(15) + d, sy(14), sx(33) + d, sy(32), col);
    }
    tft.fillTriangle(sx(42), sy(38), sx(26), sy(36), sx(38), sy(24), col);
  } else if (m == "UL") {
    tft.fillRect(sx(30), sy(12), sw(7), sw(32), col);
    tft.fillRect(sx(14), sy(8), sw(23), sw(7), col);
    tft.fillRect(sx(12), sy(12), sw(7), sw(18), col);
    tft.fillTriangle(sx(15), sy(40), sx(6), sy(28), sx(24), sy(28), col);
  } else if (m == "UR") {
    tft.fillRect(sx(11), sy(12), sw(7), sw(32), col);
    tft.fillRect(sx(11), sy(8), sw(23), sw(7), col);
    tft.fillRect(sx(29), sy(12), sw(7), sw(18), col);
    tft.fillTriangle(sx(33), sy(40), sx(24), sy(28), sx(42), sy(28), col);
  } else if (m == "RB") {
    tft.drawCircle(sx(24), sy(24), sw(12), col);
    tft.fillRect(sx(21), sy(36), sw(6), sw(10), col);
    tft.fillTriangle(sx(24), sy(2), sx(16), sy(12), sx(32), sy(12), col);
    if (exitNum > 0) {
      tft.setTextSize(1);
      tft.setTextColor(COL_WHITE);
      tft.setCursor(sx(21), sy(20));
      tft.print(exitNum);
    }
  } else if (m == "AR") {
    tft.drawCircle(sx(24), sy(18), sw(12), col);
    tft.fillCircle(sx(24), sy(18), sw(5), col);
    tft.fillTriangle(sx(24), sy(42), sx(14), sy(26), sx(34), sy(26), col);
  } else {
    tft.fillRect(sx(20), sy(16), sw(8), sw(28), col);
    tft.fillTriangle(sx(24), sy(2), sx(10), sy(18), sx(38), sy(18), col);
  }
}

void drawPortraitStreetMarquee() {
  // Chu ten duong co lon (12x16px) cuon LED vo han trong vung cat rieng x=36..126, y=22..40
  streetCanvas.fillScreen(portraitBannerColor());
  streetCanvas.setTextWrap(false);
  streetCanvas.setTextSize(2);
  streetCanvas.setTextColor(COL_WHITE);
  int textWidth = (int)streetName.length() * 12;
  if (textWidth <= 88) {
    streetCanvas.setCursor(0, 1);
    streetCanvas.print(streetName);
  } else {
    int loopWidth = textWidth + 32;
    int x = -(marqueeOffsetPx % loopWidth);
    streetCanvas.setCursor(x, 1);
    streetCanvas.print(streetName);
    streetCanvas.setCursor(x + loopWidth, 1);
    streetCanvas.print(streetName);
  }
  tft.drawRGBBitmap(36, 22, streetCanvas.getBuffer(), 90, 18);
}

void renderTftPortrait() {
  // 128x160 Doc — Che do OSM Mini-Map (Mac dinh)
  tft.fillScreen(COL_BG);
  tft.setTextWrap(false);

  if (!navActive) {
    tft.setTextSize(2);
    tft.setTextColor(COL_WHITE);
    tft.setCursor(16, 66);
    tft.print(clockStr);
    if (speedKmh > 0) {
      tft.setTextSize(1);
      tft.setTextColor(COL_AMBER);
      tft.setCursor(42, 92);
      tft.print(String(speedKmh) + " km/h");
    }
    return;
  }

  // 1. Banner tren (0..46): Mui ten ben trai | Ben phai: khoang cach nho o tren + ten duong LON cuon LED o duoi
  tft.fillRect(0, 0, 128, 46, portraitBannerColor());
  drawNavArrow(4, 9, 28, maneuver, rbExit, COL_WHITE);
  tft.setTextSize(1);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(36, 7);
  tft.print(nextDist.substring(0, 12));
  drawPortraitStreetMarquee();

  // 2. Khung Mini-Map duoc cat gon trong y=46..131 (cao 86px)
  const int mapY0 = 46;
  const int mapH = 86;
  const int mapYMax = mapY0 + mapH - 1;
  for (int gx = 32; gx < 128; gx += 32) {
    tft.drawFastVLine(gx, mapY0, mapH, COL_PANEL);
  }
  for (int gy = mapY0 + 22; gy <= mapYMax; gy += 22) {
    tft.drawFastHLine(0, gy, 128, COL_PANEL);
  }

  // Ve cac nhanh duong phu (khong re) truoc bang mau xam da
  for (int i = 0; i < sideRoadCount; i++) {
    int x0 = sideX0[i];
    int y0 = mapY0 + sideY0[i];
    int x1 = sideX1[i];
    int y1 = mapY0 + sideY1[i];
    drawClippedLine(x0, y0, x1, y1, 0, mapY0, 127, mapYMax, COL_SIDEROAD);
    drawClippedLine(x0 + 1, y0, x1 + 1, y1, 0, mapY0, 127, mapYMax, COL_SIDEROAD);
  }

  // Ve tuyen duong chinh dan duong de len tren (cat gon tuyet doi trong y=46..131)
  for (int i = 0; i < mapPtCount - 1; i++) {
    int x0 = mapX[i];
    int y0 = mapY0 + mapY[i];
    int x1 = mapX[i + 1];
    int y1 = mapY0 + mapY[i + 1];
    drawClippedLine(x0, y0, x1, y1, 0, mapY0, 127, mapYMax, COL_CYAN);
    drawClippedLine(x0 + 1, y0, x1 + 1, y1, 0, mapY0, 127, mapYMax, COL_CYAN);
    drawClippedLine(x0, y0 + 1, x1, y1 + 1, 0, mapY0, 127, mapYMax, COL_COBALT);
  }

  // Cham vang danh dau diem re sap toi
  if (turnX >= 3 && turnX <= 124 && turnY >= 3 && turnY <= mapH - 4) {
    tft.fillCircle(turnX, mapY0 + turnY, 3, COL_AMBER);
  }

  // Mui ten vi tri xe co dinh tai (64, mapY0 + 62) huong len tren
  int vx = 64;
  int vy = mapY0 + 62;
  tft.fillTriangle(vx, vy - 8, vx + 7, vy + 6, vx - 7, vy + 6, COL_BG);
  tft.fillTriangle(vx, vy - 6, vx + 5, vy + 5, vx - 5, vy + 5, COL_WHITE);

  // Thong so ETA & ti le khung mini-map
  tft.setTextSize(1);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(4, mapY0 + 3);
  tft.print(etaStr.substring(0, 5));
  tft.setTextColor(COL_MUTED);
  tft.setCursor(96, mapY0 + 3);
  tft.print(String(mapScaleM) + "m");

  // 3. Thanh thong so duoi cung (y=132..160)
  tft.fillRect(0, 132, 128, 28, COL_PANEL);
  tft.drawFastHLine(0, 132, 128, COL_DIVIDER);
  tft.drawFastVLine(42, 136, 20, COL_DIVIDER);
  tft.drawFastVLine(86, 136, 20, COL_DIVIDER);

  tft.setTextSize(1);
  tft.setTextColor(COL_AMBER);
  tft.setCursor(4, 142);
  tft.print(String(speedKmh) + "km/h");

  tft.setTextColor(COL_WHITE);
  tft.setCursor(46, 142);
  tft.print(remDist.substring(0, 6));

  tft.setTextColor(COL_CYAN);
  tft.setCursor(90, 142);
  tft.print(remTime.substring(0, 6));
}

void renderTftLandscape() {
  // 160x128 Ngang — Che do doc thong bao Google Maps
  tft.fillScreen(COL_BG);
  tft.setTextWrap(false);

  if (!navActive) {
    tft.setTextSize(2);
    tft.setTextColor(COL_WHITE);
    tft.setCursor(32, 50);
    tft.print(clockStr);
    if (speedKmh > 0) {
      tft.setTextSize(1);
      tft.setTextColor(COL_AMBER);
      tft.setCursor(58, 76);
      tft.print(String(speedKmh) + " km/h");
    }
    return;
  }

  tft.fillRect(0, 0, 160, 18, COL_COBALT);
  tft.setTextSize(1);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(6, 5);
  tft.print(clockStr);
  tft.setCursor(124, 5);
  tft.print(etaStr.substring(0, 5));

  tft.fillRoundRect(4, 22, 56, 68, 6, COL_PANEL);
  drawNavArrow(8, 32, 48, maneuver, rbExit, arrowColorFor(maneuver));

  tft.setTextSize(2);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(66, 24);
  tft.print(nextDist.substring(0, 7));

  tft.setTextSize(2);
  tft.setTextColor(COL_CYAN);
  tft.setCursor(66, 48);
  tft.print(streetName.substring(0, 8));

  tft.fillRoundRect(66, 76, 88, 7, 2, COL_PANEL);
  int barW = map(constrain(progressPct, 0, 100), 0, 100, 0, 86);
  if (barW > 0) tft.fillRoundRect(67, 77, barW, 5, 2, COL_COBALT);

  tft.fillRect(0, 94, 160, 34, COL_PANEL);
  tft.drawFastHLine(0, 94, 160, COL_DIVIDER);
  tft.drawFastVLine(53, 98, 26, COL_DIVIDER);
  tft.drawFastVLine(107, 98, 26, COL_DIVIDER);

  tft.setTextSize(1);
  tft.setTextColor(COL_AMBER);
  tft.setCursor(6, 107);
  tft.print(String(speedKmh) + " km/h");

  tft.setTextColor(COL_WHITE);
  tft.setCursor(58, 107);
  tft.print(remDist.substring(0, 7));

  tft.setTextColor(COL_CYAN);
  tft.setCursor(112, 107);
  tft.print(remTime.substring(0, 7));
}

void updateLandscapeClockOnly() {
  tft.fillRect(4, 3, 60, 12, COL_COBALT);
  tft.setTextSize(1);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(6, 5);
  tft.print(clockStr);
}

void renderDisplay() {
  if (isPortraitMode) {
    renderTftPortrait();
  } else {
    renderTftLandscape();
  }
}

void setup() {
  Serial.begin(115200);
  SPI.begin(TFT_SCK, -1, TFT_MOSI, TFT_CS);
  // Neu man hinh bi lech mau (do <-> xanh), doi INITR_BLACKTAB thanh INITR_GREENTAB hoac INITR_REDTAB
  tft.initR(INITR_BLACKTAB);
  tft.setRotation(0); // Mac dinh doc 128x160 (OSM Mini-Map)
  renderDisplay();
  initBle();
}

void loop() {
  processPendingBleData();

  if (tickLocalClock()) {
    if (!navActive) {
      needRedraw = true;
    } else if (!isPortraitMode) {
      updateLandscapeClockOnly(); // Khong ve lai ca man hinh, tranh chop nhay
    }
  }

  if (needRedraw) {
    needRedraw = false;
    renderDisplay();
  } else if (isPortraitMode && navActive && (int)streetName.length() * 12 > 88) {
    unsigned long now = millis();
    if (now - lastMarqueeMillis >= 65UL) {
      lastMarqueeMillis = now;
      marqueeOffsetPx += 2;
      drawPortraitStreetMarquee();
    }
  }
  delay(15);
}
        """.trimIndent()
    }
}
