package com.example.firmware

import com.example.data.ConnectivityMode
import com.example.data.DisplayOption
import com.example.data.FirmwareConfig

/**
 * Dynamically generates a complete, ready-to-compile Arduino C++ (.ino) ESP32 firmware sketch
 * synchronized with the Android app's BLE UUIDs, dual-LED handshake, GPIO buttons, display,
 * Wi-Fi/Dual mode, and optional embedded HTTP control server.
 */
object Esp32CodeGenerator {

    fun generate(config: FirmwareConfig): String {
        val useBle = config.connectivity == ConnectivityMode.BLE_ONLY ||
            config.connectivity == ConnectivityMode.DUAL_MODE
        val useWifi = config.connectivity == ConnectivityMode.WIFI_ONLY ||
            config.connectivity == ConnectivityMode.DUAL_MODE ||
            config.enableWebServer
        val useOled = config.display == DisplayOption.OLED_SSD1306_I2C
        val useTft = config.display == DisplayOption.TFT_SPI

        val buttonStructs = config.buttons.joinToString(",\n") { btn ->
            val safeLabel = btn.label.replace("\"", "\\\"")
            val safeCmd = btn.bleCommand.replace("\"", "\\\"")
            "  { ${btn.gpioPin}, \"$safeCmd\", \"$safeLabel\", HIGH, 0 }"
        }

        val sb = StringBuilder()
        sb.appendLine("/*")
        sb.appendLine(" * Generated ESP32 Remote Firmware")
        sb.appendLine(" * Target Board : ${config.board.boardName} (${config.board.chipFamily})")
        sb.appendLine(" * Connectivity : ${config.connectivity.label}")
        sb.appendLine(" * Display      : ${config.display.label}")
        sb.appendLine(" * Web Server   : ${if (config.enableWebServer) "Enabled (Port 80)" else "Disabled"}")
        sb.appendLine(" * Dual LED     : Onboard GPIO ${config.onboardLedPin} + External Status GPIO ${config.statusLedPin}")
        sb.appendLine(" */")
        sb.appendLine()
        sb.appendLine("#include <Arduino.h>")

        if (useBle) {
            sb.appendLine("#include <BLEDevice.h>")
            sb.appendLine("#include <BLEServer.h>")
            sb.appendLine("#include <BLEUtils.h>")
            sb.appendLine("#include <BLE2902.h>")
        }
        if (useWifi) {
            sb.appendLine("#include <WiFi.h>")
            sb.appendLine("#include <WiFiUdp.h>")
        }
        if (config.enableWebServer) {
            sb.appendLine("#include <WebServer.h>")
        }
        if (useOled) {
            sb.appendLine("#include <Wire.h>")
            sb.appendLine("#include <Adafruit_GFX.h>")
            sb.appendLine("#include <Adafruit_SSD1306.h>")
        }
        if (useTft) {
            sb.appendLine("#include <SPI.h>")
            sb.appendLine("#include <TFT_eSPI.h>")
        }

        sb.appendLine()
        sb.appendLine("// ===== HARDWARE PIN DEFINITIONS =====")
        sb.appendLine("#define ONBOARD_LED_PIN   ${config.onboardLedPin}")
        sb.appendLine("#define STATUS_LED_PIN    ${config.statusLedPin}")
        sb.appendLine("#define DEBOUNCE_MS       45")
        sb.appendLine("#define BLINK_INTERVAL_MS 650")
        sb.appendLine()
        sb.appendLine("// ===== DEVICE & PROTOCOL IDENTITY =====")
        sb.appendLine("const char* DEVICE_NAME       = \"${config.deviceName.replace("\"", "")}\";")
        if (useBle) {
            sb.appendLine("#define SERVICE_UUID          \"${config.serviceUuid}\"")
            sb.appendLine("#define WRITE_CHAR_UUID       \"${config.charWriteUuid}\"")
            sb.appendLine("#define NOTIFY_CHAR_UUID      \"${config.charNotifyUuid}\"")
        }
        if (useWifi) {
            sb.appendLine("const char* WIFI_SSID         = \"${config.wifiSsid.replace("\"", "")}\";")
            sb.appendLine("const char* WIFI_PASSWORD     = \"${config.wifiPassword.replace("\"", "")}\";")
            sb.appendLine("const uint16_t UDP_PORT       = 4210;")
            sb.appendLine("WiFiUDP udp;")
        }
        if (config.enableWebServer) {
            sb.appendLine("WebServer server(80);")
        }
        if (useOled) {
            sb.appendLine("#define OLED_WIDTH 128")
            sb.appendLine("#define OLED_HEIGHT 64")
            sb.appendLine("#define OLED_SDA ${config.board.i2cSdaPin}")
            sb.appendLine("#define OLED_SCL ${config.board.i2cSclPin}")
            sb.appendLine("Adafruit_SSD1306 display(OLED_WIDTH, OLED_HEIGHT, &Wire, -1);")
        }
        if (useTft) {
            sb.appendLine("TFT_eSPI tft = TFT_eSPI();")
        }

        sb.appendLine()
        sb.appendLine("struct RemoteButton {")
        sb.appendLine("  uint8_t pin;")
        sb.appendLine("  const char* command;")
        sb.appendLine("  const char* label;")
        sb.appendLine("  bool lastState;")
        sb.appendLine("  unsigned long lastDebounceMs;")
        sb.appendLine("};")
        sb.appendLine()
        sb.appendLine("RemoteButton buttons[] = {")
        sb.appendLine(buttonStructs)
        sb.appendLine("};")
        sb.appendLine("const size_t BUTTON_COUNT = sizeof(buttons) / sizeof(buttons[0]);")
        sb.appendLine()
        sb.appendLine("// ===== LINK & LED STATE =====")
        sb.appendLine("bool deviceConnected = false;")
        sb.appendLine("bool ackConfirmed    = false;")
        sb.appendLine("bool blinkState      = false;")
        sb.appendLine("unsigned long lastBlinkMs = 0;")
        sb.appendLine()

        if (useBle) {
            sb.appendLine("BLEServer* pServer = nullptr;")
            sb.appendLine("BLECharacteristic* pNotifyChar = nullptr;")
            sb.appendLine("BLECharacteristic* pWriteChar  = nullptr;")
            sb.appendLine()
            sb.appendLine("void setBothLedsSolid(bool on) {")
            sb.appendLine("  digitalWrite(ONBOARD_LED_PIN, on ? HIGH : LOW);")
            sb.appendLine("  digitalWrite(STATUS_LED_PIN, on ? HIGH : LOW);")
            sb.appendLine("}")
            sb.appendLine()
            sb.appendLine("void updateDisplayStatus(const char* line1, const char* line2);")
            sb.appendLine()
            sb.appendLine("class RemoteServerCallbacks : public BLEServerCallbacks {")
            sb.appendLine("  void onConnect(BLEServer* server) override {")
            sb.appendLine("    deviceConnected = true;")
            sb.appendLine("    ackConfirmed = false;")
            sb.appendLine("    Serial.println(\"[BLE] Client connected, awaiting ACK_CONNECTED...\");")
            sb.appendLine("    updateDisplayStatus(\"BLE LINKED\", \"Awaiting ACK\");")
            sb.appendLine("  }")
            sb.appendLine()
            sb.appendLine("  void onDisconnect(BLEServer* server) override {")
            sb.appendLine("    deviceConnected = false;")
            sb.appendLine("    ackConfirmed = false;")
            sb.appendLine("    digitalWrite(STATUS_LED_PIN, LOW);")
            sb.appendLine("    Serial.println(\"[BLE] Client disconnected. Restarting fast advertising...\");")
            sb.appendLine("    updateDisplayStatus(\"ADVERTISING\", \"Slow blink...\");")
            sb.appendLine("    delay(150);")
            sb.appendLine("    BLEDevice::startAdvertising();")
            sb.appendLine("  }")
            sb.appendLine("};")
            sb.appendLine()
            sb.appendLine("class WriteCharCallbacks : public BLECharacteristicCallbacks {")
            sb.appendLine("  void onWrite(BLECharacteristic* pChar) override {")
            sb.appendLine("    String rxValue = pChar->getValue().c_str();")
            sb.appendLine("    rxValue.trim();")
            sb.appendLine("    if (rxValue.length() == 0) return;")
            sb.appendLine("    Serial.print(\"[BLE RX] \");")
            sb.appendLine("    Serial.println(rxValue);")
            sb.appendLine("    if (rxValue == \"ACK_CONNECTED\") {")
            sb.appendLine("      ackConfirmed = true;")
            sb.appendLine("      setBothLedsSolid(true); // BOTH LEDs SOLID ON")
            sb.appendLine("      updateDisplayStatus(\"READY\", \"BOTH LEDs ON\");")
            sb.appendLine("      Serial.println(\"[LED] ACK_CONNECTED -> GPIO 2 + Status LED SOLID ON\");")
            sb.appendLine("    } else if (rxValue == \"LED_TEST\") {")
            sb.appendLine("      setBothLedsSolid(false);")
            sb.appendLine("      delay(120);")
            sb.appendLine("      setBothLedsSolid(true);")
            sb.appendLine("      delay(120);")
            sb.appendLine("      setBothLedsSolid(false);")
            sb.appendLine("      delay(120);")
            sb.appendLine("      setBothLedsSolid(ackConfirmed);")
            sb.appendLine("    }")
            sb.appendLine("  }")
            sb.appendLine("};")
        } else {
            sb.appendLine("void setBothLedsSolid(bool on) {")
            sb.appendLine("  digitalWrite(ONBOARD_LED_PIN, on ? HIGH : LOW);")
            sb.appendLine("  digitalWrite(STATUS_LED_PIN, on ? HIGH : LOW);")
            sb.appendLine("}")
            sb.appendLine("void updateDisplayStatus(const char* line1, const char* line2);")
        }

        sb.appendLine()
        sb.appendLine("void updateDisplayStatus(const char* line1, const char* line2) {")
        if (useOled) {
            sb.appendLine("  display.clearDisplay();")
            sb.appendLine("  display.setTextSize(1);")
            sb.appendLine("  display.setTextColor(SSD1306_WHITE);")
            sb.appendLine("  display.setCursor(0, 4);")
            sb.appendLine("  display.println(DEVICE_NAME);")
            sb.appendLine("  display.drawLine(0, 16, 127, 16, SSD1306_WHITE);")
            sb.appendLine("  display.setTextSize(2);")
            sb.appendLine("  display.setCursor(0, 24);")
            sb.appendLine("  display.println(line1);")
            sb.appendLine("  display.setTextSize(1);")
            sb.appendLine("  display.setCursor(0, 48);")
            sb.appendLine("  display.println(line2);")
            sb.appendLine("  display.display();")
        } else if (useTft) {
            sb.appendLine("  tft.fillScreen(TFT_BLACK);")
            sb.appendLine("  tft.setTextColor(TFT_CYAN, TFT_BLACK);")
            sb.appendLine("  tft.setTextSize(2);")
            sb.appendLine("  tft.setCursor(8, 12);")
            sb.appendLine("  tft.println(line1);")
            sb.appendLine("  tft.setTextColor(TFT_WHITE, TFT_BLACK);")
            sb.appendLine("  tft.setTextSize(1);")
            sb.appendLine("  tft.setCursor(8, 44);")
            sb.appendLine("  tft.println(line2);")
        } else {
            sb.appendLine("  (void)line1;")
            sb.appendLine("  (void)line2;")
        }
        sb.appendLine("}")
        sb.appendLine()

        sb.appendLine("void dispatchCommand(const char* cmd) {")
        sb.appendLine("  Serial.print(\"[CMD] \");")
        sb.appendLine("  Serial.println(cmd);")
        if (useBle) {
            sb.appendLine("  if (deviceConnected && pNotifyChar != nullptr) {")
            sb.appendLine("    pNotifyChar->setValue((uint8_t*)cmd, strlen(cmd));")
            sb.appendLine("    pNotifyChar->notify();")
            sb.appendLine("  }")
        }
        if (useWifi) {
            sb.appendLine("  if (WiFi.status() == WL_CONNECTED) {")
            sb.appendLine("    udp.beginPacket(IPAddress(255, 255, 255, 255), UDP_PORT);")
            sb.appendLine("    udp.print(cmd);")
            sb.appendLine("    udp.endPacket();")
            sb.appendLine("  }")
        }
        sb.appendLine("  updateDisplayStatus(\"SENT\", cmd);")
        sb.appendLine("}")
        sb.appendLine()

        if (config.enableWebServer) {
            sb.appendLine("void setupWebServer() {")
            sb.appendLine("  server.on(\"/\", HTTP_GET, []() {")
            sb.appendLine("    String html = \"<!DOCTYPE html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>\";")
            sb.appendLine("    html += \"<style>body{background:#0b0e13;color:#f3f6fa;font-family:sans-serif;padding:20px}\";")
            sb.appendLine("    html += \"button{width:100%;padding:14px;margin:8px 0;border:none;border-radius:10px;background:#22d3ee;color:#0b0e13;font-weight:700}</style></head><body>\";")
            sb.appendLine("    html += \"<h2>\" + String(DEVICE_NAME) + \"</h2>\";")
            sb.appendLine("    html += \"<p>BLE Link: \" + String(ackConfirmed ? \"SOLID ON\" : \"ADVERTISING\") + \"</p>\";")
            sb.appendLine("    for (size_t i = 0; i < BUTTON_COUNT; i++) {")
            sb.appendLine("      html += \"<button onclick=\\\"fetch('/cmd?c=\" + String(buttons[i].command) + \"')\\\">\" + String(buttons[i].label) + \"</button>\";")
            sb.appendLine("    }")
            sb.appendLine("    html += \"</body></html>\";")
            sb.appendLine("    server.send(200, \"text/html\", html);")
            sb.appendLine("  });")
            sb.appendLine("  server.on(\"/cmd\", HTTP_GET, []() {")
            sb.appendLine("    if (server.hasArg(\"c\")) {")
            sb.appendLine("      dispatchCommand(server.arg(\"c\").c_str());")
            sb.appendLine("      server.send(200, \"application/json\", \"{\\\"ok\\\":true}\");")
            sb.appendLine("    } else {")
            sb.appendLine("      server.send(400, \"application/json\", \"{\\\"ok\\\":false}\");")
            sb.appendLine("    }")
            sb.appendLine("  });")
            sb.appendLine("  server.on(\"/status\", HTTP_GET, []() {")
            sb.appendLine("    String json = \"{\\\"connected\\\":\" + String(deviceConnected ? \"true\" : \"false\");")
            sb.appendLine("    json += \",\\\"ack\\\":\" + String(ackConfirmed ? \"true\" : \"false\") + \"}\";")
            sb.appendLine("    server.send(200, \"application/json\", json);")
            sb.appendLine("  });")
            sb.appendLine("  server.begin();")
            sb.appendLine("  Serial.println(\"[HTTP] Embedded control server started on port 80\");")
            sb.appendLine("}")
            sb.appendLine()
        }

        sb.appendLine("void setup() {")
        sb.appendLine("  Serial.begin(115200);")
        sb.appendLine("  pinMode(ONBOARD_LED_PIN, OUTPUT);")
        sb.appendLine("  pinMode(STATUS_LED_PIN, OUTPUT);")
        sb.appendLine("  setBothLedsSolid(false);")
        sb.appendLine()
        sb.appendLine("  for (size_t i = 0; i < BUTTON_COUNT; i++) {")
        sb.appendLine("    pinMode(buttons[i].pin, INPUT_PULLUP);")
        sb.appendLine("  }")

        if (useOled) {
            sb.appendLine("  Wire.begin(OLED_SDA, OLED_SCL);")
            sb.appendLine("  display.begin(SSD1306_SWITCHCAPVCC, 0x3C);")
            sb.appendLine("  updateDisplayStatus(\"BOOTING\", \"Init radio...\");")
        }
        if (useTft) {
            sb.appendLine("  tft.init();")
            sb.appendLine("  tft.setRotation(1);")
            sb.appendLine("  updateDisplayStatus(\"BOOTING\", \"Init radio...\");")
        }

        if (useBle) {
            sb.appendLine()
            sb.appendLine("  BLEDevice::init(DEVICE_NAME);")
            sb.appendLine("  pServer = BLEDevice::createServer();")
            sb.appendLine("  pServer->setCallbacks(new RemoteServerCallbacks());")
            sb.appendLine("  BLEService* pService = pServer->createService(SERVICE_UUID);")
            sb.appendLine()
            sb.appendLine("  pNotifyChar = pService->createCharacteristic(")
            sb.appendLine("    NOTIFY_CHAR_UUID,")
            sb.appendLine("    BLECharacteristic::PROPERTY_NOTIFY | BLECharacteristic::PROPERTY_READ")
            sb.appendLine("  );")
            sb.appendLine("  pNotifyChar->addDescriptor(new BLE2902());")
            sb.appendLine()
            sb.appendLine("  pWriteChar = pService->createCharacteristic(")
            sb.appendLine("    WRITE_CHAR_UUID,")
            sb.appendLine("    BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR")
            sb.appendLine("  );")
            sb.appendLine("  pWriteChar->setCallbacks(new WriteCharCallbacks());")
            sb.appendLine()
            sb.appendLine("  pService->start();")
            sb.appendLine("  BLEAdvertising* pAdv = BLEDevice::getAdvertising();")
            sb.appendLine("  pAdv->addServiceUUID(SERVICE_UUID);")
            sb.appendLine("  pAdv->setScanResponse(true);")
            sb.appendLine("  pAdv->setMinPreferred(0x06); // Fast reconnect window (7.5ms)")
            sb.appendLine("  pAdv->setMaxPreferred(0x12);")
            sb.appendLine("  BLEDevice::startAdvertising();")
            sb.appendLine("  Serial.println(\"[BLE] Advertising started. Slow blinking onboard LED.\");")
            sb.appendLine("  updateDisplayStatus(\"ADVERTISING\", \"Ready to pair\");")
        }

        if (useWifi) {
            sb.appendLine()
            sb.appendLine("  if (strlen(WIFI_SSID) > 0) {")
            sb.appendLine("    WiFi.mode(WIFI_STA);")
            sb.appendLine("    WiFi.begin(WIFI_SSID, WIFI_PASSWORD);")
            sb.appendLine("    Serial.print(\"[WiFi] Connecting\");")
            sb.appendLine("    unsigned long start = millis();")
            sb.appendLine("    while (WiFi.status() != WL_CONNECTED && millis() - start < 8000) {")
            sb.appendLine("      delay(250);")
            sb.appendLine("      Serial.print(\".\");")
            sb.appendLine("    }")
            sb.appendLine("    Serial.println(WiFi.isConnected() ? \" Connected!\" : \" Timeout (AP fallback).\");")
            sb.appendLine("  }")
            if (config.enableWebServer) {
                sb.appendLine("  if (WiFi.status() != WL_CONNECTED) {")
                sb.appendLine("    WiFi.softAP(DEVICE_NAME);")
                sb.appendLine("    Serial.print(\"[AP] IP: \"); Serial.println(WiFi.softAPIP());")
                sb.appendLine("  }")
                sb.appendLine("  setupWebServer();")
            }
        }

        sb.appendLine("}")
        sb.appendLine()
        sb.appendLine("void loop() {")
        sb.appendLine("  unsigned long now = millis();")
        sb.appendLine()
        sb.appendLine("  // LED State Machine: Slow blink while advertising, SOLID ON both LEDs once ACK_CONNECTED")
        sb.appendLine("  if (!ackConfirmed) {")
        sb.appendLine("    if (now - lastBlinkMs >= BLINK_INTERVAL_MS) {")
        sb.appendLine("      lastBlinkMs = now;")
        sb.appendLine("      blinkState = !blinkState;")
        sb.appendLine("      digitalWrite(ONBOARD_LED_PIN, blinkState ? HIGH : LOW);")
        sb.appendLine("      digitalWrite(STATUS_LED_PIN, LOW);")
        sb.appendLine("    }")
        sb.appendLine("  }")
        sb.appendLine()
        sb.appendLine("  // Debounced Push Button Polling")
        sb.appendLine("  for (size_t i = 0; i < BUTTON_COUNT; i++) {")
        sb.appendLine("    bool reading = digitalRead(buttons[i].pin);")
        sb.appendLine("    if (reading != buttons[i].lastState && (now - buttons[i].lastDebounceMs) > DEBOUNCE_MS) {")
        sb.appendLine("      buttons[i].lastDebounceMs = now;")
        sb.appendLine("      buttons[i].lastState = reading;")
        sb.appendLine("      if (reading == LOW) { // Active LOW (INPUT_PULLUP)")
        sb.appendLine("        dispatchCommand(buttons[i].command);")
        sb.appendLine("      }")
        sb.appendLine("    }")
        sb.appendLine("  }")
        if (config.enableWebServer) {
            sb.appendLine()
            sb.appendLine("  server.handleClient();")
        }
        sb.appendLine()
        sb.appendLine("  delay(5);")
        sb.appendLine("}")
        return sb.toString()
    }
}
