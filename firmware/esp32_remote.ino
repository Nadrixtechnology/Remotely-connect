/*
 * esp32_remote.ino — Zero-Touch Stealth BLE Remote Firmware for ESP32
 * Compatible with: ESP32 DevKit V1, ESP32-S3, ESP32-C3 (adjust LED/button GPIOs as needed)
 *
 * Dual-LED Status Indicator:
 *   - Disconnected / Advertising : Onboard LED (GPIO 2) blinks slowly; External LED (GPIO 4) OFF
 *   - Connected + ACK_CONNECTED  : BOTH LEDs (GPIO 2 + GPIO 4) switch SOLID ON immediately
 *
 * Protocol UUIDs (synchronized with Android BleConstants.kt):
 *   - Service UUID      : 4fafc201-1fb5-459e-8fcc-c5c9c331914b
 *   - Write Char UUID   : beb5483e-36e1-4688-b7f5-ea07361b26a8  (Android -> ESP32)
 *   - Notify Char UUID  : a8985200-513e-465c-a61e-6c260292f89e  (ESP32 -> Android)
 */

#include <Arduino.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

// ===== HARDWARE PIN DEFINITIONS =====
#define ONBOARD_LED_PIN   2     // Built-in blue LED on ESP32 DevKit V1 (use GPIO 8 on ESP32-C3)
#define STATUS_LED_PIN    4     // External confirmation status LED (active HIGH)
#define DEBOUNCE_MS       45
#define BLINK_INTERVAL_MS 650

// ===== DEVICE & BLE UUID CONFIGURATION =====
const char* DEVICE_NAME       = "ESP32-Utility-Node";
#define SERVICE_UUID          "4fafc201-1fb5-459e-8fcc-c5c9c331914b"
#define WRITE_CHAR_UUID       "beb5483e-36e1-4688-b7f5-ea07361b26a8"
#define NOTIFY_CHAR_UUID      "a8985200-513e-465c-a61e-6c260292f89e"

// ===== BUTTON MAPPINGS (Wire each button between GPIO and GND) =====
struct RemoteButton {
  uint8_t pin;
  const char* command;
  const char* label;
  bool lastState;
  unsigned long lastDebounceMs;
};

RemoteButton buttons[] = {
  { 13, "BTN_HOME",  "Priority Home", HIGH, 0 },
  { 14, "BTN_AUX",   "Quick Back",    HIGH, 0 },
  { 27, "BTN_MACRO", "Macro Trigger", HIGH, 0 }
};
const size_t BUTTON_COUNT = sizeof(buttons) / sizeof(buttons[0]);

// ===== RUNTIME STATE =====
BLEServer* pServer             = nullptr;
BLECharacteristic* pNotifyChar = nullptr;
BLECharacteristic* pWriteChar  = nullptr;

bool deviceConnected           = false;
bool ackConfirmed              = false;
bool blinkState                = false;
unsigned long lastBlinkMs      = 0;

void setBothLedsSolid(bool on) {
  digitalWrite(ONBOARD_LED_PIN, on ? HIGH : LOW);
  digitalWrite(STATUS_LED_PIN, on ? HIGH : LOW);
}

class RemoteServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* server) override {
    deviceConnected = true;
    ackConfirmed = false;
    Serial.println("[BLE] Android connected. Waiting for ACK_CONNECTED...");
  }

  void onDisconnect(BLEServer* server) override {
    deviceConnected = false;
    ackConfirmed = false;
    digitalWrite(STATUS_LED_PIN, LOW);
    Serial.println("[BLE] Disconnected. Restarting BLE advertising for zero-touch reconnect...");
    delay(150);
    BLEDevice::startAdvertising();
  }
};

class WriteCharCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* pChar) override {
    String rxValue = pChar->getValue().c_str();
    rxValue.trim();
    if (rxValue.length() == 0) return;

    Serial.print("[BLE RX] ");
    Serial.println(rxValue);

    if (rxValue == "ACK_CONNECTED") {
      ackConfirmed = true;
      setBothLedsSolid(true);
      Serial.println("[LED] ACK_CONNECTED received -> Both LEDs SOLID ON.");
    } else if (rxValue == "LED_TEST") {
      for (int i = 0; i < 3; i++) {
        setBothLedsSolid(false);
        delay(100);
        setBothLedsSolid(true);
        delay(100);
      }
      setBothLedsSolid(ackConfirmed);
    } else if (rxValue == "ACK_PING") {
      if (pNotifyChar != nullptr) {
        const char* pong = "PONG";
        pNotifyChar->setValue((uint8_t*)pong, strlen(pong));
        pNotifyChar->notify();
      }
    }
  }
};

void sendButtonCommand(const char* cmd) {
  Serial.print("[BTN] Triggered: ");
  Serial.println(cmd);
  if (deviceConnected && pNotifyChar != nullptr) {
    pNotifyChar->setValue((uint8_t*)cmd, strlen(cmd));
    pNotifyChar->notify();
  }
}

void setup() {
  Serial.begin(115200);
  pinMode(ONBOARD_LED_PIN, OUTPUT);
  pinMode(STATUS_LED_PIN, OUTPUT);
  setBothLedsSolid(false);

  for (size_t i = 0; i < BUTTON_COUNT; i++) {
    pinMode(buttons[i].pin, INPUT_PULLUP);
  }

  BLEDevice::init(DEVICE_NAME);
  pServer = BLEDevice::createServer();
  pServer->setCallbacks(new RemoteServerCallbacks());

  BLEService* pService = pServer->createService(SERVICE_UUID);

  pNotifyChar = pService->createCharacteristic(
    NOTIFY_CHAR_UUID,
    BLECharacteristic::PROPERTY_NOTIFY | BLECharacteristic::PROPERTY_READ
  );
  pNotifyChar->addDescriptor(new BLE2902());

  pWriteChar = pService->createCharacteristic(
    WRITE_CHAR_UUID,
    BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR
  );
  pWriteChar->setCallbacks(new WriteCharCallbacks());

  pService->start();

  BLEAdvertising* pAdv = BLEDevice::getAdvertising();
  pAdv->addServiceUUID(SERVICE_UUID);
  pAdv->setScanResponse(true);
  pAdv->setMinPreferred(0x06); // Fast reconnect interval (7.5ms)
  pAdv->setMaxPreferred(0x12); // 22.5ms
  BLEDevice::startAdvertising();

  Serial.println("[BOOT] ESP32 BLE Remote ready. Advertising with slow LED blink.");
}

void loop() {
  unsigned long now = millis();

  // Blink onboard LED slowly while advertising / awaiting ACK_CONNECTED
  if (!ackConfirmed) {
    if (now - lastBlinkMs >= BLINK_INTERVAL_MS) {
      lastBlinkMs = now;
      blinkState = !blinkState;
      digitalWrite(ONBOARD_LED_PIN, blinkState ? HIGH : LOW);
      digitalWrite(STATUS_LED_PIN, LOW);
    }
  }

  // Poll debounced tactile buttons (active LOW)
  for (size_t i = 0; i < BUTTON_COUNT; i++) {
    bool reading = digitalRead(buttons[i].pin);
    if (reading != buttons[i].lastState && (now - buttons[i].lastDebounceMs) > DEBOUNCE_MS) {
      buttons[i].lastDebounceMs = now;
      buttons[i].lastState = reading;
      if (reading == LOW) {
        sendButtonCommand(buttons[i].command);
      }
    }
  }

  delay(5);
}
