package com.example.firmware

import com.example.model.HudSettings
import com.example.model.PacketFormat

enum class FirmwareTemplateMode(val label: String) {
    CHRONOS_REPLACEMENT("Module setup_map() (NimBLE)"),
    STANDALONE("Sketch đầy đủ (BLEDevice)")
}

object Esp32FirmwareGenerator {

    fun generateSketch(
        settings: HudSettings,
        mode: FirmwareTemplateMode = FirmwareTemplateMode.CHRONOS_REPLACEMENT
    ): String {
        return when (mode) {
            FirmwareTemplateMode.CHRONOS_REPLACEMENT -> generateChronosReplacementModule(settings)
            FirmwareTemplateMode.STANDALONE -> generateStandaloneSketch(settings)
        }
    }

    fun generateChronosReplacementModule(settings: HudSettings): String {
        val isJson = settings.packetFormat == PacketFormat.JSON
        val jsonInclude = if (isJson) "#include <ArduinoJson.h>\n" else ""
        val parseImpl = if (isJson) {
            """
void parseNaviHudPacket(const String& raw) {
  StaticJsonDocument<512> doc;
  if (deserializeJson(doc, raw)) return;

  isNavigationActive = (doc["nav"] | 0) == 1;
  currentNavData.maneuver    = String((const char*)(doc["m"] | "IDLE"));
  currentNavData.nextDist    = String((const char*)(doc["d"] | "--"));
  currentNavData.street      = String((const char*)(doc["s"] | ""));
  currentNavData.remDist     = String((const char*)(doc["rd"] | "--"));
  currentNavData.travDist    = String((const char*)(doc["td"] | "0m"));
  currentNavData.remTime     = String((const char*)(doc["t"] | "--"));
  currentNavData.eta         = String((const char*)(doc["e"] | "--:--"));
  currentNavData.progressPct = doc["p"] | 0;
  currentNavData.speedKmh    = doc["v"] | 0;
  currentNavData.rbExit      = doc["rb"] | 0;
  syncClockFromString(String((const char*)(doc["clk"] | "")));
  change = true;
}
""".trimIndent()
        } else {
            """
String navGetField(const String& data, char sep, int index) {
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

void parseNaviHudPacket(const String& raw) {
  if (!raw.startsWith("NAV|")) return;
  currentNavData.maneuver    = navGetField(raw, '|', 1);
  isNavigationActive         = (currentNavData.maneuver != "IDLE");
  currentNavData.nextDist    = navGetField(raw, '|', 2);
  currentNavData.street      = navGetField(raw, '|', 3);
  currentNavData.remDist     = navGetField(raw, '|', 4);
  currentNavData.travDist    = navGetField(raw, '|', 5);
  currentNavData.remTime     = navGetField(raw, '|', 6);
  currentNavData.eta         = navGetField(raw, '|', 7);
  currentNavData.progressPct = navGetField(raw, '|', 8).toInt();
  currentNavData.speedKmh    = navGetField(raw, '|', 9).toInt();
  currentNavData.rbExit      = navGetField(raw, '|', 10).toInt();
  String clk                 = navGetField(raw, '|', 11);
  if (clk.length() >= 8) syncClockFromString(clk);
  change = true;
}
""".trimIndent()
        }

        return """
/*
 * Module setup_map() / loop_map() cho ESP32-C3 (Thay thế ChronosESP32 bằng NaviHUD)
 * Giữ nguyên: NimBLEDevice, Adafruit_SSD1306 (biến display & setup_logo() từ file chính), tên BLE "ESP32_MAP"
 * Hỗ trợ đầy đủ: Đồng hồ thời gian thực HH:mm:ss, mũi tên 48x48, khoảng cách rẽ, tên đường, quãng đường đã đi, còn lại, ETA, tốc độ
 */
#include <WiFi.h>
#include <vector>
#include <math.h>
#include <string.h>
#include <Preferences.h>
#include <NimBLEDevice.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>
$jsonInclude
#define NAVIHUD_SERVICE_UUID "${settings.serviceUuid}"
#define NAVIHUD_RX_UUID      "${settings.rxCharacteristicUuid}"
#define NAVIHUD_TX_UUID      "${settings.txCharacteristicUuid}"

struct NaviHudData {
  String maneuver = "IDLE";
  String nextDist = "--";
  String street = "";
  String remDist = "--";
  String travDist = "0m";
  String remTime = "--";
  String eta = "--:--";
  String clock = "--:--:--";
  int progressPct = 0;
  int speedKmh = 0;
  int rbExit = 0;
};

NaviHudData currentNavData;
bool change = false;
bool isNavigationActive = false;
bool isBleConnected = false;
String navRxBuffer = "";

int clkHour = 0;
int clkMin = 0;
int clkSec = 0;
bool hasClockSync = false;
unsigned long lastClockMillis = 0;

// Khai báo trước hàm từ code chính của bạn
extern Adafruit_SSD1306 display;
void setup_logo();
void updateNavigationDisplay();

void formatClockBuffer() {
  char buf[9];
  snprintf(buf, sizeof(buf), "%02d:%02d:%02d", clkHour, clkMin, clkSec);
  currentNavData.clock = String(buf);
}

void syncClockFromString(const String& clk) {
  if (clk.length() < 8 || clk.charAt(2) != ':' || clk.charAt(5) != ':') return;
  int h = clk.substring(0, 2).toInt();
  int m = clk.substring(3, 5).toInt();
  int s = clk.substring(6, 8).toInt();
  if (h < 0 || h >= 24 || m < 0 || m >= 60 || s < 0 || s >= 60) return;
  clkHour = h;
  clkMin = m;
  clkSec = s;
  hasClockSync = true;
  lastClockMillis = millis();
  formatClockBuffer();
}

bool tickLocalClock() {
  if (!hasClockSync) return false;
  unsigned long now = millis();
  if (now - lastClockMillis < 1000UL) return false;
  unsigned long elapsedSec = (now - lastClockMillis) / 1000UL;
  lastClockMillis += elapsedSec * 1000UL;
  unsigned long total = (unsigned long)clkHour * 3600UL + (unsigned long)clkMin * 60UL + (unsigned long)clkSec + elapsedSec;
  total %= 86400UL;
  clkHour = (int)(total / 3600UL);
  clkMin = (int)((total % 3600UL) / 60UL);
  clkSec = (int)(total % 60UL);
  formatClockBuffer();
  return true;
}

$parseImpl

void connectionCallback(bool state) {
  isBleConnected = state;
  if (!state) {
    isNavigationActive = false;
  }
  change = true;
}

class NaviHudServerCallbacks : public NimBLEServerCallbacks {
  // Lưu ý: Nếu dùng NimBLE-Arduino v2.x, đổi thành: onConnect(NimBLEServer* pServer, NimBLEConnInfo& connInfo)
  void onConnect(NimBLEServer* pServer) {
    connectionCallback(true);
  }
  void onDisconnect(NimBLEServer* pServer) {
    connectionCallback(false);
    NimBLEDevice::startAdvertising();
  }
};

class NaviHudRxCallbacks : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* pCharacteristic) {
    std::string val = pCharacteristic->getValue();
    if (val.empty()) return;
    navRxBuffer += String(val.c_str());
    int nl = navRxBuffer.indexOf('\n');
    while (nl != -1) {
      String line = navRxBuffer.substring(0, nl);
      line.trim();
      navRxBuffer = navRxBuffer.substring(nl + 1);
      if (line.length() > 0) {
        parseNaviHudPacket(line);
      }
      nl = navRxBuffer.indexOf('\n');
    }
  }
};

// Ve mui ten chi huong 48x48 sac net tai (ox, oy)
void drawNavArrow48(int ox, int oy, const String& m, int rbExit) {
  if (m == "TL" || m == "KL") {
    display.fillRect(ox + 28, oy + 16, 8, 28, SSD1306_WHITE);
    display.fillRect(ox + 16, oy + 16, 20, 8, SSD1306_WHITE);
    display.fillTriangle(ox + 4, oy + 20, ox + 18, oy + 8, ox + 18, oy + 32, SSD1306_WHITE);
  } else if (m == "TR" || m == "KR") {
    display.fillRect(ox + 12, oy + 16, 8, 28, SSD1306_WHITE);
    display.fillRect(ox + 12, oy + 16, 20, 8, SSD1306_WHITE);
    display.fillTriangle(ox + 44, oy + 20, ox + 30, oy + 8, ox + 30, oy + 32, SSD1306_WHITE);
  } else if (m == "SL") {
    display.fillRect(ox + 26, oy + 24, 8, 20, SSD1306_WHITE);
    display.drawLine(ox + 30, oy + 26, ox + 14, oy + 10, SSD1306_WHITE);
    display.drawLine(ox + 29, oy + 27, ox + 13, oy + 11, SSD1306_WHITE);
    display.fillTriangle(ox + 8, oy + 6, ox + 22, oy + 8, ox + 10, oy + 20, SSD1306_WHITE);
  } else if (m == "SR" || m == "MG") {
    display.fillRect(ox + 14, oy + 24, 8, 20, SSD1306_WHITE);
    display.drawLine(ox + 18, oy + 26, ox + 34, oy + 10, SSD1306_WHITE);
    display.drawLine(ox + 19, oy + 27, ox + 35, oy + 11, SSD1306_WHITE);
    display.fillTriangle(ox + 40, oy + 6, ox + 26, oy + 8, ox + 38, oy + 20, SSD1306_WHITE);
  } else if (m == "HL") {
    display.fillRect(ox + 28, oy + 10, 8, 34, SSD1306_WHITE);
    display.drawLine(ox + 30, oy + 12, ox + 12, oy + 30, SSD1306_WHITE);
    display.drawLine(ox + 31, oy + 13, ox + 13, oy + 31, SSD1306_WHITE);
    display.fillTriangle(ox + 6, oy + 36, ox + 10, oy + 20, ox + 22, oy + 32, SSD1306_WHITE);
  } else if (m == "HR") {
    display.fillRect(ox + 12, oy + 10, 8, 34, SSD1306_WHITE);
    display.drawLine(ox + 18, oy + 12, ox + 36, oy + 30, SSD1306_WHITE);
    display.drawLine(ox + 17, oy + 13, ox + 35, oy + 31, SSD1306_WHITE);
    display.fillTriangle(ox + 42, oy + 36, ox + 38, oy + 20, ox + 26, oy + 32, SSD1306_WHITE);
  } else if (m == "UL" || m == "UR") {
    display.drawCircle(ox + 24, oy + 16, 12, SSD1306_WHITE);
    display.drawCircle(ox + 24, oy + 16, 11, SSD1306_WHITE);
    display.fillRect(ox + 10, oy + 16, 28, 16, SSD1306_BLACK);
    if (m == "UL") {
      display.fillRect(ox + 32, oy + 16, 6, 26, SSD1306_WHITE);
      display.fillRect(ox + 11, oy + 16, 6, 12, SSD1306_WHITE);
      display.fillTriangle(ox + 14, oy + 36, ox + 5, oy + 24, ox + 23, oy + 24, SSD1306_WHITE);
    } else {
      display.fillRect(ox + 10, oy + 16, 6, 26, SSD1306_WHITE);
      display.fillRect(ox + 31, oy + 16, 6, 12, SSD1306_WHITE);
      display.fillTriangle(ox + 34, oy + 36, ox + 25, oy + 24, ox + 43, oy + 24, SSD1306_WHITE);
    }
  } else if (m == "RB") {
    display.drawCircle(ox + 24, oy + 24, 12, SSD1306_WHITE);
    display.drawCircle(ox + 24, oy + 24, 11, SSD1306_WHITE);
    display.fillRect(ox + 21, oy + 36, 6, 10, SSD1306_WHITE);
    display.fillTriangle(ox + 24, oy + 2, ox + 16, oy + 12, ox + 32, oy + 12, SSD1306_WHITE);
    if (rbExit > 0) {
      display.setTextSize(1);
      display.setCursor(ox + 21, oy + 20);
      display.print(rbExit);
    }
  } else if (m == "AR") {
    display.drawCircle(ox + 24, oy + 18, 12, SSD1306_WHITE);
    display.fillCircle(ox + 24, oy + 18, 5, SSD1306_WHITE);
    display.fillTriangle(ox + 24, oy + 42, ox + 14, oy + 26, ox + 34, oy + 26, SSD1306_WHITE);
  } else {
    // Straight (ST)
    display.fillRect(ox + 20, oy + 16, 8, 28, SSD1306_WHITE);
    display.fillTriangle(ox + 24, oy + 2, ox + 10, oy + 18, ox + 38, oy + 18, SSD1306_WHITE);
  }
}

void updateNavigationDisplay() {
  display.clearDisplay();
  display.setTextWrap(false);
  display.setTextColor(SSD1306_WHITE);

  if (!isNavigationActive) {
    display.setTextSize(2);
    display.setCursor(0, 0);
    display.print("MAP");
    display.setTextSize(1);
    display.setCursor(92, 4);
    display.print(isBleConnected ? "BLE:OK" : "BLE:--");

    display.setTextSize(2);
    display.setCursor(16, 24);
    display.print(currentNavData.clock);

    display.setTextSize(1);
    String msg = isBleConnected ? "Waiting for route..." : "Waiting for BLE...";
    display.setCursor(max(0, (128 - (int)msg.length() * 6) / 2), 52);
    display.print(msg);
    display.display();
    return;
  }

  drawNavArrow48(0, 0, currentNavData.maneuver, currentNavData.rbExit);

  const int tx = 52;
  const int maxCols = (128 - tx) / 6;

  display.setTextSize(1);
  display.setCursor(tx, 0);
  display.print(currentNavData.clock);

  display.setTextSize(2);
  display.setCursor(tx, 10);
  display.print(currentNavData.nextDist.substring(0, 6));

  display.setTextSize(1);
  String row3 = "L:" + currentNavData.remDist;
  display.setCursor(tx, 28);
  display.print(row3.substring(0, maxCols));

  String row4 = "D:" + currentNavData.travDist;
  display.setCursor(tx, 38);
  display.print(row4.substring(0, maxCols));

  display.drawRect(0, 48, 128, 4, SSD1306_WHITE);
  int barW = map(constrain(currentNavData.progressPct, 0, 100), 0, 100, 0, 124);
  display.fillRect(2, 49, barW, 2, SSD1306_WHITE);

  int streetCols = 128 / 6;
  if (currentNavData.speedKmh > 0) {
    String spd = String(constrain(currentNavData.speedKmh, 0, 999)) + "km/h";
    int sx = 128 - (int)spd.length() * 6;
    display.setCursor(sx, 55);
    display.print(spd);
    streetCols = (sx - 6) / 6;
  }
  display.setCursor(0, 55);
  display.print(currentNavData.street.substring(0, streetCols));

  display.display();
}

void setup_map() {
  Wire.begin(); // Nếu dùng ESP32-C3 SuperMini hãy đổi thành Wire.begin(8, 9); nếu cần

  if (!display.begin(SSD1306_SWITCHCAPVCC, 0x3C)) {
    if (!display.begin(SSD1306_SWITCHCAPVCC, 0x3D)) {
      for (;;);
    }
  }

  setup_logo();
  delay(3000);

  display.clearDisplay();
  display.setTextSize(2);
  display.setTextColor(SSD1306_WHITE);
  display.setCursor(49, 1);
  display.print("MAP");
  display.setTextSize(1);
  display.setCursor(24, 29);
  display.println("NAVI-GKT READY!");
  display.display();
  delay(1500);

  // Khởi tạo BLE NimBLE thay cho ChronosESP32
  NimBLEDevice::init("ESP32_MAP");
  NimBLEDevice::setMTU(247);

  NimBLEServer* pServer = NimBLEDevice::createServer();
  pServer->setCallbacks(new NaviHudServerCallbacks());

  NimBLEService* pService = pServer->createService(NAVIHUD_SERVICE_UUID);
  NimBLECharacteristic* pRxChar = pService->createCharacteristic(
    NAVIHUD_RX_UUID,
    NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR
  );
  pRxChar->setCallbacks(new NaviHudRxCallbacks());

  pService->createCharacteristic(
    NAVIHUD_TX_UUID,
    NIMBLE_PROPERTY::NOTIFY
  );

  pService->start();
  NimBLEAdvertising* pAdvertising = NimBLEDevice::getAdvertising();
  pAdvertising->addServiceUUID(NAVIHUD_SERVICE_UUID);
  pAdvertising->setScanResponse(true);
  pAdvertising->start();
  updateNavigationDisplay();
}

void loop_map() {
  if (tickLocalClock()) {
    change = true;
  }
  if (change) {
    updateNavigationDisplay();
    change = false;
  }
}
""".trimIndent()
    }

    fun generateStandaloneSketch(settings: HudSettings): String {
        val isJson = settings.packetFormat == PacketFormat.JSON
        val parserBlock = if (isJson) {
            "#include <ArduinoJson.h>"
        } else {
            "// Che do Pipe (NAV|...) khong can thu vien ArduinoJson"
        }

        val parseFunction = if (isJson) {
            """
void parseNavPacket(const String& raw) {
  StaticJsonDocument<512> doc;
  DeserializationError err = deserializeJson(doc, raw);
  if (err) return;

  navActive   = (doc["nav"] | 0) == 1;
  maneuver    = doc["m"] | "IDLE";
  nextDist    = doc["d"] | "--";
  streetName  = doc["s"] | "";
  remDist     = doc["rd"] | "--";
  travDist    = doc["td"] | "0m";
  remTime     = doc["t"] | "--";
  etaStr      = doc["e"] | "--:--";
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

        return """
/*
 * NaviHUD Sketch Độc Lập cho ESP32-C3 + OLED 0.96" I2C (128x64 SSD1306)
 * Thư viện cần cài: Adafruit SSD1306, Adafruit GFX Library${if (isJson) ", ArduinoJson" else ""}
 * Nối dây ESP32-C3 SuperMini -> OLED 0.96":
 *   VCC -> 3.3V | GND -> GND | SDA -> GPIO 8 | SCL -> GPIO 9
 */
#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>
$parserBlock

#define SCREEN_WIDTH 128
#define SCREEN_HEIGHT 64
#define OLED_SDA 8
#define OLED_SCL 9
#define OLED_ADDR 0x3C

#define SERVICE_UUID "${settings.serviceUuid}"
#define CHAR_RX_UUID "${settings.rxCharacteristicUuid}"
#define CHAR_TX_UUID "${settings.txCharacteristicUuid}"

Adafruit_SSD1306 display(SCREEN_WIDTH, SCREEN_HEIGHT, &Wire, -1);

String rxBuffer = "";
bool bleConnected = false;
bool navActive = false;
bool needRedraw = true;

String maneuver = "IDLE";
String nextDist = "--";
String streetName = "Waiting for Maps...";
String remDist = "--";
String travDist = "0m";
String remTime = "--";
String etaStr = "--:--";
String clockStr = "--:--:--";
int progressPct = 0;
int speedKmh = 0;
int rbExit = 0;

int clkHour = 0;
int clkMin = 0;
int clkSec = 0;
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
  clkHour = h;
  clkMin = m;
  clkSec = s;
  hasClockSync = true;
  lastClockMillis = millis();
  formatClockBuffer();
}

bool tickLocalClock() {
  if (!hasClockSync) return false;
  unsigned long now = millis();
  if (now - lastClockMillis < 1000UL) return false;
  unsigned long elapsedSec = (now - lastClockMillis) / 1000UL;
  lastClockMillis += elapsedSec * 1000UL;
  unsigned long total = (unsigned long)clkHour * 3600UL + (unsigned long)clkMin * 60UL + (unsigned long)clkSec + elapsedSec;
  total %= 86400UL;
  clkHour = (int)(total / 3600UL);
  clkMin = (int)((total % 3600UL) / 60UL);
  clkSec = (int)(total % 60UL);
  formatClockBuffer();
  return true;
}

$parseFunction

class ServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* pServer) {
    bleConnected = true;
    needRedraw = true;
  }
  void onDisconnect(BLEServer* pServer) {
    bleConnected = false;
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

void drawManeuverIcon(int ox, int oy) {
  if (maneuver == "TL" || maneuver == "KL") {
    display.fillRect(ox + 28, oy + 16, 8, 28, SSD1306_WHITE);
    display.fillRect(ox + 16, oy + 16, 20, 8, SSD1306_WHITE);
    display.fillTriangle(ox + 4, oy + 20, ox + 18, oy + 8, ox + 18, oy + 32, SSD1306_WHITE);
  } else if (maneuver == "TR" || maneuver == "KR") {
    display.fillRect(ox + 12, oy + 16, 8, 28, SSD1306_WHITE);
    display.fillRect(ox + 12, oy + 16, 20, 8, SSD1306_WHITE);
    display.fillTriangle(ox + 44, oy + 20, ox + 30, oy + 8, ox + 30, oy + 32, SSD1306_WHITE);
  } else if (maneuver == "RB") {
    display.drawCircle(ox + 24, oy + 24, 12, SSD1306_WHITE);
    display.fillRect(ox + 21, oy + 36, 6, 10, SSD1306_WHITE);
    display.fillTriangle(ox + 24, oy + 2, ox + 16, oy + 12, ox + 32, oy + 12, SSD1306_WHITE);
  } else if (maneuver == "AR") {
    display.drawCircle(ox + 24, oy + 18, 12, SSD1306_WHITE);
    display.fillCircle(ox + 24, oy + 18, 5, SSD1306_WHITE);
    display.fillTriangle(ox + 24, oy + 42, ox + 14, oy + 26, ox + 34, oy + 26, SSD1306_WHITE);
  } else {
    display.fillRect(ox + 20, oy + 16, 8, 28, SSD1306_WHITE);
    display.fillTriangle(ox + 24, oy + 2, ox + 10, oy + 18, ox + 38, oy + 18, SSD1306_WHITE);
  }
}

void renderOled() {
  display.clearDisplay();
  display.setTextWrap(false);
  display.setTextColor(SSD1306_WHITE);

  if (!bleConnected || !navActive) {
    display.setTextSize(2);
    display.setCursor(0, 0);
    display.print("MAP");
    display.setTextSize(1);
    display.setCursor(92, 4);
    display.print(bleConnected ? "BLE:OK" : "BLE:--");

    display.setTextSize(2);
    display.setCursor(16, 24);
    display.print(clockStr);

    display.setTextSize(1);
    String msg = bleConnected ? "Waiting for route..." : "Waiting for BLE...";
    display.setCursor(max(0, (128 - (int)msg.length() * 6) / 2), 52);
    display.print(msg);
    display.display();
    return;
  }

  drawManeuverIcon(0, 0);

  const int tx = 52;
  const int maxCols = (128 - tx) / 6;

  display.setTextSize(1);
  display.setCursor(tx, 0);
  display.print(clockStr);

  display.setTextSize(2);
  display.setCursor(tx, 10);
  display.print(nextDist.substring(0, 6));

  display.setTextSize(1);
  String row3 = "L:" + remDist;
  display.setCursor(tx, 28);
  display.print(row3.substring(0, maxCols));

  String row4 = "D:" + travDist;
  display.setCursor(tx, 38);
  display.print(row4.substring(0, maxCols));

  display.drawRect(0, 48, 128, 4, SSD1306_WHITE);
  int fillW = map(constrain(progressPct, 0, 100), 0, 100, 0, 124);
  display.fillRect(2, 49, fillW, 2, SSD1306_WHITE);

  int streetCols = 128 / 6;
  if (speedKmh > 0) {
    String spd = String(constrain(speedKmh, 0, 999)) + "km/h";
    int sx = 128 - (int)spd.length() * 6;
    display.setCursor(sx, 55);
    display.print(spd);
    streetCols = (sx - 6) / 6;
  }
  display.setCursor(0, 55);
  display.print(streetName.substring(0, streetCols));

  display.display();
}

void setup() {
  Serial.begin(115200);
  Wire.begin(OLED_SDA, OLED_SCL);

  if (!display.begin(SSD1306_SWITCHCAPVCC, OLED_ADDR)) {
    while (true) delay(100);
  }
  renderOled();

  BLEDevice::init("ESP32_MAP");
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

void loop() {
  if (tickLocalClock()) {
    needRedraw = true;
  }
  if (needRedraw) {
    needRedraw = false;
    renderOled();
  }
  delay(50);
}
""".trimIndent()
    }
}
