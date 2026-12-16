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
#include "credentials.h"
#include "tablet_control.h"
#include <freertos/FreeRTOS.h>
#include <freertos/semphr.h>
WiFiServer server(100);

#define RXD2 3
#define TXD2 40
#define MADHATTER_UART_DIAGNOSTIC 0
CameraWebServer_AP CameraWebServerAP;
extern void startCameraServer();
bool cameraServerStarted = false;
volatile unsigned long tabletLastCommandMs = 0;
volatile bool tabletCommandActive = false;
volatile unsigned long tabletGyroUpdatedMs = 0;
volatile int16_t tabletAx = 0, tabletAy = 0, tabletAz = 0;
volatile int16_t tabletGx = 0, tabletGy = 0, tabletGz = 0;
volatile unsigned long tabletGyroPollCount = 0;
volatile unsigned long tabletUartRxByteCount = 0;
static SemaphoreHandle_t tabletUartTxMutex = nullptr;

void tabletUartSend(const char *frame) {
  if (frame == nullptr) return;
  if (tabletUartTxMutex != nullptr) {
    xSemaphoreTake(tabletUartTxMutex, portMAX_DELAY);
    Serial2.print(frame);
    Serial2.flush();
    xSemaphoreGive(tabletUartTxMutex);
  } else {
    Serial2.print(frame);
    Serial2.flush();
  }
}

static int readAxis(const String &frame, const char *key) {
  String token = String("\"") + key + "\":";
  int at = frame.indexOf(token);
  if (at < 0) return 0;
  at += token.length();
  return frame.substring(at).toInt();
}

void tabletHandleUartFrame(const String &frame) {
  if (frame.indexOf("\"N\":24") < 0) return;
  tabletAx = readAxis(frame, "AX"); tabletAy = readAxis(frame, "AY"); tabletAz = readAxis(frame, "AZ");
  tabletGx = readAxis(frame, "GX"); tabletGy = readAxis(frame, "GY"); tabletGz = readAxis(frame, "GZ");
  tabletGyroUpdatedMs = millis();
}

static void pollUnoGyro() {
  static unsigned long lastPoll = 0;
  if (WiFi.status() == WL_CONNECTED && millis() - lastPoll >= 500) {
    lastPoll = millis();
    tabletGyroPollCount++;
    tabletUartSend("{\"H\":\"000000\",\"N\":24}");
  }
}

bool WA_en = false;

static bool isAllowedDiagnosticRequest(const String &frame)
{
  // Diagnostic firmware forwards only read-only sensor queries.
  return frame.indexOf("\"N\":21") >= 0 ||
         frame.indexOf("\"N\":22") >= 0 ||
         frame.indexOf("\"N\":23") >= 0;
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
    String readBuff;
    String sendBuff;
    uint8_t Heartbeat_count = 0;
    bool Heartbeat_status = false;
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
          readBuff += c;
        }
        if (false == data_begin && c == '}') //接收到结束字符
        {
          data_begin = true;
          if (true == readBuff.equals("{Heartbeat}"))
          {
            Heartbeat_status = true;
          }
          else
          {
            if (isAllowedDiagnosticRequest(readBuff)) {
              Serial.print("UART2 TX read-only request bytes=");
              Serial.print(readBuff.length());
              Serial.print(" payload=");
              Serial.println(readBuff);
              tabletUartSend(readBuff.c_str());
              Serial.print("UART2 TX complete, available=");
              Serial.println(Serial2.available());
            } else {
              Serial.print("UART2 TX rejected non-diagnostic frame: ");
              Serial.println(readBuff);
            }
          }
          //Serial2.print(readBuff);
          readBuff = "";
        }
      }
      if (Serial2.available())
      {
        char c = Serial2.read();
#if MADHATTER_UART_DIAGNOSTIC
        Serial.print("UART2 RX byte=0x");
        if ((uint8_t)c < 16) Serial.print('0');
        Serial.print((uint8_t)c, HEX);
        Serial.print(" ('");
        if (c >= 32 && c <= 126) Serial.print(c); else Serial.print('.');
        Serial.println("')");
#endif
        sendBuff += c;
        if (c == '}') //接收到结束字符
        {
          client.print(sendBuff);
          Serial.print(sendBuff); //从串口打印
          sendBuff = "";
        }
      }

      static unsigned long Heartbeat_time = 0;
      if (millis() - Heartbeat_time > 1000) //心跳频率
      {
        client.print("{Heartbeat}");
        if (true == Heartbeat_status)
        {
          Heartbeat_status = false;
          Heartbeat_count = 0;
        }
        else if (false == Heartbeat_status)
        {
          Heartbeat_count += 1;
        }
        if (Heartbeat_count > 3)
        {
          Heartbeat_count = 0;
          Heartbeat_status = false;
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
          tabletUartSend("{\"H\":\"000000\",\"N\":100}");
          break;
        }
      }
    }
    tabletUartSend("{\"H\":\"000000\",\"N\":100}");
    client.stop(); //结束当前连接:
    Serial.println("[Client disconnected]");
  }
  else
  {
    if (ED_client == true)
    {
      ED_client = false;
      tabletUartSend("{\"H\":\"000000\",\"N\":100}");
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
    tabletUartRxByteCount++;
    readBuff += c;
    if (c == '}') //接收到结束字符
    {
      if (true == readBuff.equals("{BT_detection}"))
      {
        tabletUartSend("{BT_OK}");
        Serial.println("Factory...");
      }
      else if (true == readBuff.equals("{WA_detection}"))
      {
        String wifiReply = String("{") + CameraWebServerAP.wifi_name + "}";
        tabletUartSend(wifiReply.c_str());
        Serial.println("Factory...");
      }
      tabletHandleUartFrame(readBuff);
      readBuff = "";
    }
  }
  {
    if (WiFi.status() == WL_CONNECTED) // Station link is active
    {
      if (true == WA_en)
      {
        digitalWrite(46, LOW);
        tabletUartSend("{WA_OK}");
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
          tabletUartSend("{WA_NO}");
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
  tabletUartTxMutex = xSemaphoreCreateMutex();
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
  tabletUartSend("{Factory}");
  //ESP.restart();
  // esp_restart();
}
void loop()
{
  if (tabletCommandActive &&
      millis() - tabletLastCommandMs > TABLET_COMMAND_TIMEOUT_MS) {
    tabletUartSend("{\"H\":\"000000\",\"N\":100}");
    tabletCommandActive = false;
    Serial.println("Tablet command timeout; UART stop sent");
  }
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
  pollUnoGyro();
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
