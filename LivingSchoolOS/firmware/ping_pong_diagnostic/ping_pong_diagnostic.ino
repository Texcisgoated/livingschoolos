// LivingSchoolOS diagnostic-only sketch.
// Do not upload without explicit approval. It does not drive motors.
// Intended for an ATmega328P board at 9600 baud.

void setup() {
  Serial.begin(9600);
  Serial.println(F("LSS-PING-DIAGNOSTIC READY"));
}

void loop() {
  if (!Serial.available()) return;
  String line = Serial.readStringUntil('\n');
  line.trim();
  if (line == "PING") Serial.println(F("PONG"));
  else if (line == "INFO") Serial.println(F("LSS-PING-DIAGNOSTIC ATMEGA328P 9600 MOTOR_OUTPUT_DISABLED"));
  else Serial.println(F("ERR UNKNOWN_COMMAND"));
}
