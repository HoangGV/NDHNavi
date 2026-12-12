package com.example.firmware

import com.example.model.HudSettings
import com.example.model.PacketFormat

enum class FirmwareTemplateMode(val label: String) {
    ST7735_NIMBLE("ESP32-C3 + TFT 1.8\" ST7735S (NimBLE)"),
    ST7735_BLEDEVICE("ESP32-C3 + TFT 1.8\" ST7735S (BLEDevice)")
}

/**
 * Generates Arduino firmware for ESP32-C3 SuperMini + 1.8" SPI TFT ST7735S
 * oriented in 160x128 landscape mode (setRotation(1)) with 16-bit RGB565 colors
 * and BLE Nordic UART Service (NUS) matching NDH Navi.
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

        val parseImpl = if (isJson) {
            """
void parseNavPacket(const String& raw) {
  StaticJsonDocument<512> doc;
  if (deserializeJson(doc, raw)) return;
  navActive   = (doc["nav"] | 0) == 1;
  maneuver    = String((const char*)(doc["m"] | "IDLE"));
  nextDist    = String((const char*)(doc["d"] | "--"));
  streetName  = String((const char*)(doc["s"] | ""));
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

void parseNavPacket(const String& raw) {
  if (!raw.startsWith("NAV|")) return;
  maneuver    = getField(raw, '|', 1);
  navActive   = (maneuver != "IDLE");
  nextDist    = getField(raw, '|', 2);
  streetName  = getField(raw, '|', 3);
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
      if (line.length() > 0) parseNavPacket(line);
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
      if (line.length() > 0) parseNavPacket(line);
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
 * NDH Navi — ESP32-C3 SuperMini + TFT 1.8" SPI ST7735S (160x128 Landscape, 16-bit RGB 65K)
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

// 16-bit RGB565 Palette (NDH Navi Cobalt #4168E1)
#define COL_BG      0x0862 // #080C15
#define COL_PANEL   0x10C5 // #121A2C
#define COL_DIVIDER 0x2189 // #25324E
#define COL_COBALT  0x435C // #4168E1
#define COL_CYAN    0x3DFB // #38BDF8
#define COL_GREEN   0x262B // #22C55E
#define COL_AMBER   0xFDE4 // #FBBF24
#define COL_WHITE   0xFFFF
#define COL_MUTED   0x8D18 // #8FA1C4

Adafruit_ST7735 tft = Adafruit_ST7735(TFT_CS, TFT_DC, TFT_RST);

String rxBuffer = "";
bool bleConnected = false;
bool navActive = false;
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

int clkHour = 0, clkMin = 0, clkSec = 0;
bool hasClockSync = false;
unsigned long lastClockMillis = 0;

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

$parseImpl

$bleCallbacksAndInit

uint16_t arrowColorFor(const String& m) {
  if (m == "AR") return COL_GREEN;
  if (m == "HL" || m == "HR" || m == "UL" || m == "UR") return COL_AMBER;
  return COL_CYAN;
}

void drawNavArrow48(int ox, int oy, const String& m, int exitNum, uint16_t col) {
  if (m == "TL" || m == "KL") {
    tft.fillRect(ox + 28, oy + 16, 8, 28, col);
    tft.fillRect(ox + 16, oy + 16, 20, 8, col);
    tft.fillTriangle(ox + 4, oy + 20, ox + 18, oy + 8, ox + 18, oy + 32, col);
  } else if (m == "TR" || m == "KR") {
    tft.fillRect(ox + 12, oy + 16, 8, 28, col);
    tft.fillRect(ox + 12, oy + 16, 20, 8, col);
    tft.fillTriangle(ox + 44, oy + 20, ox + 30, oy + 8, ox + 30, oy + 32, col);
  } else if (m == "RB") {
    tft.drawCircle(ox + 24, oy + 24, 12, col);
    tft.drawCircle(ox + 24, oy + 24, 11, col);
    tft.fillRect(ox + 21, oy + 36, 6, 10, col);
    tft.fillTriangle(ox + 24, oy + 2, ox + 16, oy + 12, ox + 32, oy + 12, col);
    if (exitNum > 0) {
      tft.setTextSize(1);
      tft.setTextColor(COL_WHITE);
      tft.setCursor(ox + 21, oy + 20);
      tft.print(exitNum);
    }
  } else if (m == "AR") {
    tft.drawCircle(ox + 24, oy + 18, 12, col);
    tft.fillCircle(ox + 24, oy + 18, 5, col);
    tft.fillTriangle(ox + 24, oy + 42, ox + 14, oy + 26, ox + 34, oy + 26, col);
  } else {
    tft.fillRect(ox + 20, oy + 16, 8, 28, col);
    tft.fillTriangle(ox + 24, oy + 2, ox + 10, oy + 18, ox + 38, oy + 18, col);
  }
}

void renderTftLandscape() {
  tft.fillScreen(COL_BG);
  tft.setTextWrap(false);

  // Top cobalt status bar (160x18)
  tft.fillRect(0, 0, 160, 18, COL_COBALT);
  tft.setTextSize(1);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(5, 5);
  tft.print(bleConnected ? "BLE:OK" : "NDH");
  tft.setCursor(56, 5);
  tft.print(clockStr);
  tft.setCursor(124, 5);
  tft.print(etaStr.substring(0, 5));

  if (!bleConnected || !navActive) {
    tft.setTextSize(2);
    tft.setTextColor(COL_WHITE);
    tft.setCursor(32, 42);
    tft.print(clockStr);

    tft.setTextSize(1);
    tft.setTextColor(COL_CYAN);
    tft.setCursor(22, 74);
    tft.print(bleConnected ? "Waiting for Maps..." : "Waiting for BLE...");

    tft.fillRect(0, 104, 160, 24, COL_PANEL);
    tft.drawFastHLine(0, 104, 160, COL_DIVIDER);
    tft.setTextColor(COL_MUTED);
    tft.setCursor(16, 112);
    tft.print("NDH NAVI  160x128 TFT");
    return;
  }

  // Left maneuver pane (56x70)
  tft.fillRoundRect(4, 22, 56, 68, 6, COL_PANEL);
  drawNavArrow48(8, 32, maneuver, rbExit, arrowColorFor(maneuver));

  // Right turn distance, street & progress
  tft.setTextSize(2);
  tft.setTextColor(COL_WHITE);
  tft.setCursor(66, 24);
  tft.print(nextDist.substring(0, 7));

  tft.setTextSize(1);
  tft.setTextColor(COL_CYAN);
  tft.setCursor(66, 46);
  tft.print(streetName.substring(0, 15));
  if (streetName.length() > 15) {
    tft.setCursor(66, 58);
    tft.print(streetName.substring(15, 30));
  }

  // Progress bar
  tft.fillRoundRect(66, 76, 88, 7, 2, COL_PANEL);
  int barW = map(constrain(progressPct, 0, 100), 0, 100, 0, 86);
  if (barW > 0) tft.fillRoundRect(67, 77, barW, 5, 2, COL_COBALT);

  // Bottom telemetry bar (y=94..128): SPEED | REMAINING | TIME
  tft.fillRect(0, 94, 160, 34, COL_PANEL);
  tft.drawFastHLine(0, 94, 160, COL_DIVIDER);
  tft.drawFastVLine(53, 98, 26, COL_DIVIDER);
  tft.drawFastVLine(107, 98, 26, COL_DIVIDER);

  tft.setTextSize(1);
  tft.setTextColor(COL_AMBER);
  tft.setCursor(6, 100);
  tft.print(String(speedKmh) + " km/h");
  tft.setTextColor(COL_MUTED);
  tft.setCursor(6, 114);
  tft.print("SPEED");

  tft.setTextColor(COL_WHITE);
  tft.setCursor(58, 100);
  tft.print(remDist.substring(0, 7));
  tft.setTextColor(COL_MUTED);
  tft.setCursor(58, 114);
  tft.print("LEFT");

  tft.setTextColor(COL_CYAN);
  tft.setCursor(112, 100);
  tft.print(remTime.substring(0, 7));
  tft.setTextColor(COL_MUTED);
  tft.setCursor(112, 114);
  tft.print("TIME");
}

void setup() {
  Serial.begin(115200);
  SPI.begin(TFT_SCK, -1, TFT_MOSI, TFT_CS);
  tft.initR(INITR_BLACKTAB);
  tft.setRotation(1); // Landscape 160x128
  renderTftLandscape();
  initBle();
}

void loop() {
  if (tickLocalClock()) {
    needRedraw = true;
  }
  if (needRedraw) {
    needRedraw = false;
    renderTftLandscape();
  }
  delay(50);
}
        """.trimIndent()
    }
}
