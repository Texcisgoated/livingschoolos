/*
 * @Descripttion: 
 * @version: 
 * @Author: Elegoo
 * @Date: 2023-10-11
 * @LastEditors: Changhua
 * @LastEditTime: 2023-10-23
 */
//#include <EEPROM.h>
#include "CameraWebServer_AP.h"
#include <WiFi.h>
#include "esp_camera.h"
#include <ArduinoJson.h>
#include "credentials.h"
WiFiServer server(100);

#define RXD2 3
#define TXD2 40
#define MADHATTER_UART_DIAGNOSTIC 1
CameraWebServer_AP CameraWebServerAP;
extern void startCameraServer();
bool cameraServerStarted = false;

bool WA_en = false;

static bool isAllowedDiagnosticRequest(const String &frame)
{
  // Parse JSON and match the integer command ID exactly. Substring matching
  // would incorrectly accept values such as N=10 when N=1 is allowed.
  JsonDocument doc;
  DeserializationError error = deserializeJson(doc, frame);
  if (error || doc.overflowed()) return false;
  JsonVariant n = doc["N"];
  if (!n.is<int>()) return false;
  const int commandId = n.as<int>();
#if defined(MADHATTER_OPERATIONAL)
  return commandId == 1 || commandId == 2 || commandId == 3 ||
         commandId == 4 || commandId == 100 || commandId == 21 ||
         commandId == 22 || commandId == 23;
#else
  // N=100 is always allowed as a safety stop, even in diagnostic mode.
  return commandId == 21 || commandId == 22 || commandId == 23 || commandId == 100;
#endif
}

static bool isIntegerInRange(JsonVariant value, int minimum, int maximum)
{
  return value.is<int>() && value.as<int>() >= minimum && value.as<int>() <= maximum;
}

static bool hasValidCommandFields(const String &frame)
{
  JsonDocument doc;
  if (deserializeJson(doc, frame) || doc.overflowed()) return false;
  JsonVariant n = doc["N"];
  if (!n.is<int>()) return false;
  const int commandId = n.as<int>();
  switch (commandId) {
    case 1:
      return isIntegerInRange(doc["D1"], 0, 2) &&
             isIntegerInRange(doc["D2"], 0, 127) &&
             isIntegerInRange(doc["D3"], 0, 2);
    case 2:
    case 3:
      return isIntegerInRange(doc["D1"], 1, 4) &&
             isIntegerInRange(doc["D2"], 0, 127) &&
             (commandId == 3 || isIntegerInRange(doc["T"], 1, 60000));
    case 4:
      return isIntegerInRange(doc["D1"], 0, 127) &&
             isIntegerInRange(doc["D2"], 0, 127);
    case 21:
      return isIntegerInRange(doc["D1"], 1, 2);
    case 22:
      return isIntegerInRange(doc["D1"], 0, 2);
    case 23:
    case 100:
      return true;
    default:
      return false;
  }
}

void onWiFiEvent(WiFiEvent_t event, WiFiEventInfo_t info)
{
  switch (event) {
    case ARDUINO_EVENT_WIFI_STA_START:
      Serial.println("Wi-Fi STA started");
      break;
    case ARDUINO_EVENT_WIFI_STA_CONNECTED:
      Serial.println("Wi-Fi hotspot associated");
      break;
    case ARDUINO_EVENT_WIFI_STA_GOT_IP:
      Serial.print("DHCP IP: ");
      Serial.println(WiFi.localIP());
      break;
    case ARDUINO_EVENT_WIFI_STA_DISCONNECTED:
      Serial.print("Wi-Fi disconnected, reason=");
      Serial.println(info.wifi_sta_disconnected.reason);
      break;
    default:
      break;
  }
}

void SocketServer_Test(void)
{
  static bool ED_client = true;
  WiFiClient client = server.available(); //尝试建立客户对象
  if (client)                             //如果当前客户可用
  {
    WA_en = true;
    ED_client = true;
    Serial.println("[Client connected]");
    char readBuff[256] = {0};
    size_t readLen = 0;
    char sendBuff[256] = {0};
    size_t sendLen = 0;
    unsigned long lastHeartbeatRx = millis();
    bool data_begin = true;
    while (client.connected()) //如果客户端处于连接状态
    {
      if (client.available()) //如果有可读数据
      {
        char c = client.read();             //读取一个字节
        Serial.print(c);                    //从串口打印
        if (true == data_begin && c == '{') //接收到开始字符
        {
          data_begin = false;
        }
        if (false == data_begin && c != ' ') //去掉空格
        {
          if (readLen < sizeof(readBuff) - 1) readBuff[readLen++] = c;
          else { readLen = 0; data_begin = true; Serial.println("TCP_FRAME_OVERFLOW"); }
        }
        if (false == data_begin && c == '}') //接收到结束字符
        {
          data_begin = true;
          readBuff[readLen] = 0;
          if (strcmp(readBuff, "{Heartbeat}") == 0)
          {
            lastHeartbeatRx = millis();
            Serial.println("HEARTBEAT_RX");
          }
          else
          {
            String frame(readBuff);
            if (isAllowedDiagnosticRequest(frame) && hasValidCommandFields(frame)) {
              Serial.print("UART2 TX read-only request bytes=");
              Serial.print(readLen);
              Serial.print(" payload=");
              Serial.println(frame);
              Serial2.write((const uint8_t*)readBuff, readLen);
              Serial.print("UART2 TX complete, available=");
              Serial.println(Serial2.available());
            } else {
              Serial.print("UART2 TX rejected non-diagnostic frame: ");
              Serial.println(frame);
            }
          }
          //Serial2.print(readBuff);
          readLen = 0;
        }
      }
      while (Serial2.available())
      {
        char c = Serial2.read();
        if (sendLen < sizeof(sendBuff) - 1) sendBuff[sendLen++] = c;
        else { sendLen = 0; Serial.println("UART2_RESPONSE_OVERFLOW"); }
        if (c == '}') //接收到结束字符
        {
          client.write((const uint8_t*)sendBuff, sendLen);
          Serial.print(sendBuff); //从串口打印
          sendBuff[sendLen] = 0;
          Serial.print("UART2_RESPONSE_COMPLETE bytes=");
          Serial.print(sendLen);
          Serial.print(" payload=");
          Serial.println(sendBuff);
          sendLen = 0;
        }
      }

      static unsigned long Heartbeat_time = 0;
      if (millis() - Heartbeat_time > 1000) //心跳频率
      {
        client.print("{Heartbeat}");
        Serial.print("HEARTBEAT_TX age_ms=");
        Serial.println(millis() - lastHeartbeatRx);
        if (millis() - lastHeartbeatRx > 4000)
        {
          Serial.println("CLIENT_TIMEOUT_NO_HEARTBEAT_ECHO");
          break;
        }
        Heartbeat_time = millis();
      }
      static unsigned long Test_time = 0;
      if (millis() - Test_time > 1000) //定时检测连接设备
      {
        Test_time = millis();
        if (WiFi.status() != WL_CONNECTED) // Station link lost: stop the controller-side stream
        {
          Serial2.print("{\"N\":100}");
          break;
        }
      }
    }
    Serial2.print("{\"N\":100}");
    client.stop(); //结束当前连接:
    Serial.println("[Client disconnected]");
  }
  else
  {
    if (ED_client == true)
    {
      ED_client = false;
      Serial2.print("{\"N\":100}");
    }
  }
}
/*作用于测试架*/
void FactoryTest(void)
{
  static String readBuff;
  String sendBuff;
  if (Serial2.available())
  {
    char c = Serial2.read();
    readBuff += c;
    if (c == '}') //接收到结束字符
    {
      if (true == readBuff.equals("{BT_detection}"))
      {
        Serial2.print("{BT_OK}");
        Serial.println("Factory...");
      }
      else if (true == readBuff.equals("{WA_detection}"))
      {
        Serial2.print("{");
        Serial2.print(CameraWebServerAP.wifi_name);
        Serial2.print("}");
        Serial.println("Factory...");
      }
      readBuff = "";
    }
  }
  {
    if (WiFi.status() == WL_CONNECTED) // Station link is active
    {
      if (true == WA_en)
      {
        digitalWrite(46, LOW);
        Serial2.print("{WA_OK}");
        WA_en = false;
      }
    }
    else
    {
      //获取时间戳 timestamp
      static unsigned long Test_time;
      static bool en = true;
      if (millis() - Test_time > 100)
      {
        if (false == WA_en)
        {
          Serial2.print("{WA_NO}");
          WA_en = true;
        }
        if (en == true)
        {
          en = false;
          digitalWrite(46, HIGH);
        }
        else
        {
          en = true;
          digitalWrite(46, LOW);
        }
        Test_time = millis();
      }
    }
  }
}
void setup()
{
  Serial.begin(115200);
  WiFi.onEvent(onWiFiEvent);
  Serial.print("wifi_name:");
  Serial2.begin(9600, SERIAL_8N1, RXD2, TXD2);
  //http://192.0.2.1/control?var=framesize&val=3
  //http://192.0.2.1/Test?var=
  CameraWebServerAP.CameraWebServer_AP_Init();
  server.begin();
  cameraServerStarted = (WiFi.status() == WL_CONNECTED);
  delay(100);
  // while (Serial.read() >= 0)
  // {
  //   /*清空串口缓存...*/
  // }
  // while (Serial2.read() >= 0)
  // {
  //   /*清空串口缓存...*/
  // }
  pinMode(46, OUTPUT);
  digitalWrite(46, HIGH);
  Serial.println("Elegoo-2020...");
  Serial2.print("{Factory}");
  //ESP.restart();
  // esp_restart();
}
void loop()
{
  if (WiFi.status() != WL_CONNECTED) {
    static unsigned long lastWifiRetry = 0;
    if (millis() - lastWifiRetry >= MADHATTER_WIFI_RETRY_INTERVAL_MS) {
      lastWifiRetry = millis();
      Serial.println("Wi-Fi disconnected; retrying");
      WiFi.disconnect(false, false);
      WiFi.begin(MADHATTER_WIFI_SSID, MADHATTER_WIFI_PASSWORD);
    }
    delay(10);
#if MADHATTER_UART_DIAGNOSTIC
    if (Serial2.available()) {
      Serial.print("UART2 bytes while Wi-Fi unavailable=");
      Serial.println(Serial2.available());
    }
#endif
    return;
  }
  static bool announced = false;
  if (!cameraServerStarted) {
#if !MADHATTER_UART_DIAGNOSTIC
    startCameraServer();
#endif
    cameraServerStarted = true;
#if !MADHATTER_UART_DIAGNOSTIC
    Serial.print("Camera Ready! Use 'http://");
    Serial.print(WiFi.localIP());
    Serial.println("' to connect");
#else
    Serial.println("UART diagnostic build: HTTP camera server disabled");
#endif
  }
  if (!announced) {
    announced = true;
    Serial.print("STA IP: ");
    Serial.println(WiFi.localIP());
  }
  SocketServer_Test();
  FactoryTest();
}

/*
C:\Program Files (x86)\Arduino\hardware\espressif\arduino-esp32/tools/esptool/esptool.exe --chip esp32 --port COM6 --baud 460800 --before default_reset --after hard_reset write_flash -z --flash_mode dio --flash_freq 80m --flash_size detect 
0xe000 C:\Program Files (x86)\Arduino\hardware\espressif\arduino-esp32/tools/partitions/boot_app0.bin 
0x1000 C:\Program Files (x86)\Arduino\hardware\espressif\arduino-esp32/tools/sdk/bin/bootloader_qio_80m.bin 
0x10000 C:\Users\Faynman\Documents\Arduino\Hex/CameraWebServer_AP_20200608xxx.ino.bin 
0x8000 C:\Users\Faynman\Documents\Arduino\Hex/CameraWebServer_AP_20200608xxx.ino.partitions.bin 

flash:path
C:\Program Files (x86)\Arduino\hardware\espressif\arduino-esp32\tools\partitions\boot_app0.bin
C:\Program Files (x86)\Arduino\hardware\espressif\arduino-esp32\tools\sdk\bin\bootloader_dio_40m.bin
C:\Users\Faynman\Documents\Arduino\Hex\CameraWebServer_AP_20200608xxx.ino.partitions.bin
*/
//esptool.py-- port / dev / ttyUSB0-- baub 261216 write_flash-- flash_size = detect 0 GetChipID.ino.esp32.bin
