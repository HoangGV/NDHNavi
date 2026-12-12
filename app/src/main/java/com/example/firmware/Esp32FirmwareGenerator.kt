package com.example.firmware

import com.example.model.HudSettings
import com.example.model.PacketFormat

enum class FirmwareTemplateMode(val label: String) {
    ST7735_NIMBLE("ESP32-C3 + TFT 1.8\" ST7735S (NimBLE)"),
    ST7735_BLEDEVICE("ESP32-C3 + TFT 1.8\" ST7735S (BLEDevice)")
}

/**
 * Generates Arduino firmware for ESP32-C3 SuperMini + 1.8" SPI TFT ST7735S
 * supporting BOTH orientations dynamically over BLE Nordic UART Service (NUS):
 *  - Portrait 128x160 (setRotation(0), default): OSM Mini-Map with clipped viewport,
 *    non-route intersection side roads, and large marquee-scrolling street name
 *  - Landscape 160x128 (setRotation(1)): Google Maps turn-by-turn HUD (ROT|1)
 */
object Esp32FirmwareGenerator {

    fun generateSketch(
        settings: HudSettings,
        mode: FirmwareTemplateMode = FirmwareTemplateMode.ST7735_NIMBLE
    ): String {
        val isJson = settings.packetFormat == PacketFormat.JSON
        val useNimBle = mode == FirmwareTemplateMode.ST7735_NIMBLE

        val bleIncludes = if (useNimBle) {
            "#include <NimBLEDevice.h>"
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
  StaticJsonDocument<512> doc;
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
  void onConnect(NimBLEServer* pServer) {
    bleConnected = true;
    needRedraw = true;
  }
  void onDisconnect(NimBLEServer* pServer) {
    bleConnected = false;
    navActive = false;
    mapPtCount = 0;
    sideRoadCount = 0;
    needRedraw = true;
    NimBLEDevice::startAdvertising();
  }
};

class RxCallbacks : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* pChar) {
    std::string val = pChar->getValue();
    if (val.empty()) return;
    rxBuffer += String(val.c_str());
    int nl = rxBuffer.indexOf('\n');
    while (nl != -1) {
      String line = rxBuffer.substring(0, nl);
      line.trim();
      rxBuffer = rxBuffer.substring(nl + 1);
      if (line.length() > 0) handleIncomingLine(line);
      nl = rxBuffer.indexOf('\n');
    }
  }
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
  pAdv->setScanResponse(true);
  pAdv->start();
}
            """.trimIndent()
        } else {
            """
class ServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* pServer) {
    bleConnected = true;
    needRedraw = true;
  }
  void onDisconnect(BLEServer* pServer) {
    bleConnected = false;
    navActive = false;
    mapPtCount = 0;
    sideRoadCount = 0;
    needRedraw = true;
    BLEDevice::startAdvertising();
  }
};

class RxCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* pChar) {
    String chunk = pChar->getValue().c_str();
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
};

void initBle() {
  BLEDevice::init("NDH_NAVI_C3");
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
  BLEDevice::startAdvertising();
}
            """.trimIndent()
        }

        return """
/*
 * NDH Navi — ESP32-C3 SuperMini + TFT 1.8" SPI ST7735S (16-bit RGB 65K)
 * Che do mac dinh (ROT|0): Doc 128x160 — Ban do OSM Mini-Map + nhanh re phu + ten duong lon cuon ngang
 * Che do Google Maps (ROT|1): Ngang 160x128 — Thong bao re tu Google Maps
 * Thu vien: Adafruit GFX Library, Adafruit ST7735 and ST7789 Library, ${if (useNimBle) "NimBLE-Arduino" else "ESP32 BLE Arduino"}${if (isJson) ", ArduinoJson" else ""}
 * Noi day SPI ESP32-C3 SuperMini -> TFT 1.8" ST7735S:
 *   VCC -> 3.3V | GND -> GND | SCL(SCK) -> GPIO 4 | SDA(MOSI) -> GPIO 6
 *   CS  -> GPIO 7 | DC(A0) -> GPIO 2 | RES(RST) -> GPIO 3 | LED(BL) -> 3.3V
 */
#include <SPI.h>
#include <Adafruit_GFX.h>
#include <Adafruit_ST7735.h>
$bleIncludes
$jsonInclude
#define TFT_SCK  4
#define TFT_MOSI 6
#define TFT_CS   7
#define TFT_DC   2
#define TFT_RST  3

#define SERVICE_UUID "${settings.serviceUuid}"
#define CHAR_RX_UUID "${settings.rxCharacteristicUuid}"
#define CHAR_TX_UUID "${settings.txCharacteristicUuid}"

// 16-bit RGB565 Palette (#4168E1 Cobalt)
#define COL_BG       0x0862 // #080C15
#define COL_PANEL    0x10C5 // #121A2C
#define COL_DIVIDER  0x2189 // #25324E
#define COL_SIDEROAD 0x63AD // #64748B (non-route intersection branches)
#define COL_COBALT   0x435C // #4168E1
#define COL_CYAN     0x3DFB // #38BDF8
#define COL_GREEN    0x262B // #22C55E
#define COL_AMBER    0xFDE4 // #FBBF24
#define COL_WHITE    0xFFFF
#define COL_MUTED    0x8D18 // #8FA1C4

Adafruit_ST7735 tft = Adafruit_ST7735(TFT_CS, TFT_DC, TFT_RST);
GFXcanvas16 streetCanvas(90, 18); // Zero-flicker clipped LED marquee zone beside turn arrow

String rxBuffer = "";
bool bleConnected = false;
bool navActive = false;
bool isPortraitMode = true; // Default: Portrait 128x160 (OSM Mini-Map)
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

// Marquee state for large street name scrolling
int marqueeOffsetPx = 0;
unsigned long lastMarqueeMillis = 0;

// Vector Mini-Map buffer (pixel coordinates for 128x86 mini-map viewport)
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

// Cohen-Sutherland line clipping so mini-map roads NEVER overflow onto top/bottom banners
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
  while (true) {
    if (!(out0 | out1)) {
      tft.drawLine(x0, y0, x1, y1, col);
      return;
    }
    if (out0 & out1) return;
    int out = out0 ? out0 : out1;
    int x = 0, y = 0;
    if (out & 8) {
      x = x0 + (int)((long)(x1 - x0) * (ymax - y0) / (y1 - y0));
      y = ymax;
    } else if (out & 4) {
      x = x0 + (int)((long)(x1 - x0) * (ymin - y0) / (y1 - y0));
      y = ymin;
    } else if (out & 2) {
      y = y0 + (int)((long)(y1 - y0) * (xmax - x0) / (x1 - x0));
      x = xmax;
    } else {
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

$bleCallbacksAndInit

uint16_t arrowColorFor(const String& m) {
  if (m == "AR") return COL_GREEN;
  if (m == "HL" || m == "HR" || m == "UL" || m == "UR") return COL_AMBER;
  return COL_CYAN;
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
  // Large 12x16px bold LED-signboard text strictly clipped inside x=36..126, y=22..40 (never overlaps left arrow!)
  streetCanvas.fillScreen(COL_COBALT);
  streetCanvas.setTextWrap(false);
  streetCanvas.setTextSize(2);
  streetCanvas.setTextColor(COL_WHITE);
  int textWidth = streetName.length() * 12;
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
  // 128x160 Portrait — OSM Heading-Up Mini-Map Mode (Default)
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

  // 1. Top Turn Banner (0..46): Fixed left arrow | Right zone: compact distance above + LARGER LED marquee street below
  tft.fillRect(0, 0, 128, 46, COL_COBALT);
  drawNavArrow(4, 9, 28, maneuver, rbExit, COL_WHITE);
  tft.setTextSize(1);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(36, 7);
  tft.print(nextDist.substring(0, 12));
  drawPortraitStreetMarquee();

  // 2. Center Clipped Mini-Map Viewport (y=46..131, h=86)
  const int mapY0 = 46;
  const int mapH = 86;
  const int mapYMax = mapY0 + mapH - 1;
  for (int gx = 32; gx < 128; gx += 32) {
    tft.drawFastVLine(gx, mapY0, mapH, COL_PANEL);
  }
  for (int gy = mapY0 + 22; gy <= mapYMax; gy += 22) {
    tft.drawFastHLine(0, gy, 128, COL_PANEL);
  }

  // Draw non-route side roads FIRST (slate gray, strictly clipped inside mini-map)
  for (int i = 0; i < sideRoadCount; i++) {
    int x0 = sideX0[i];
    int y0 = mapY0 + sideY0[i];
    int x1 = sideX1[i];
    int y1 = mapY0 + sideY1[i];
    drawClippedLine(x0, y0, x1, y1, 0, mapY0, 127, mapYMax, COL_SIDEROAD);
    drawClippedLine(x0 + 1, y0, x1 + 1, y1, 0, mapY0, 127, mapYMax, COL_SIDEROAD);
  }

  // Draw active route polyline ON TOP (strictly clipped inside y=46..131!)
  for (int i = 0; i < mapPtCount - 1; i++) {
    int x0 = mapX[i];
    int y0 = mapY0 + mapY[i];
    int x1 = mapX[i + 1];
    int y1 = mapY0 + mapY[i + 1];
    drawClippedLine(x0, y0, x1, y1, 0, mapY0, 127, mapYMax, COL_CYAN);
    drawClippedLine(x0 + 1, y0, x1 + 1, y1, 0, mapY0, 127, mapYMax, COL_CYAN);
    drawClippedLine(x0, y0 + 1, x1, y1 + 1, 0, mapY0, 127, mapYMax, COL_COBALT);
  }

  // Upcoming turn highlight dot (only if inside mini-map bounds)
  if (turnX >= 3 && turnX <= 124 && turnY >= 3 && turnY <= mapH - 4) {
    tft.fillCircle(turnX, mapY0 + turnY, 3, COL_AMBER);
  }

  // Vehicle chevron fixed at (64, mapY0 + 62) pointing UP
  int vx = 64;
  int vy = mapY0 + 62;
  tft.fillTriangle(vx, vy - 7, vx + 6, vy + 5, vx - 6, vy + 5, COL_WHITE);

  // Subtle ETA & scale in top corners of mini-map
  tft.setTextSize(1);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(4, mapY0 + 3);
  tft.print(etaStr.substring(0, 5));
  tft.setTextColor(COL_MUTED);
  tft.setCursor(96, mapY0 + 3);
  tft.print(String(mapScaleM) + "m");

  // 3. Bottom Telemetry Strip (y=132..160)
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
  // 160x128 Landscape — Google Maps Notification Mode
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
  tft.initR(INITR_BLACKTAB);
  tft.setRotation(0); // Default Portrait 128x160 (OSM Mini-Map)
  renderDisplay();
  initBle();
}

void loop() {
  if (tickLocalClock()) {
    needRedraw = true;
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
  delay(20);
}
        """.trimIndent()
    }
}
