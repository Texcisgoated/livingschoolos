param(
  [ValidateSet('MAIN_SENSOR','ELEGOO_MOTOR')][string]$Board = 'ELEGOO_MOTOR',
  [string]$Sketch = "$PSScriptRoot\..\firmware\ping_pong_diagnostic",
  [string]$AdbSerial = ''
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path "$PSScriptRoot\..").Path
$out = Join-Path $repo "firmware\artifacts\$Board"
New-Item -ItemType Directory -Force $out | Out-Null
$cli = Get-Command arduino-cli -ErrorAction SilentlyContinue
if (-not $cli) { throw 'arduino-cli is not installed; no compilation was attempted.' }
& $cli.Source compile --fqbn arduino:avr:uno --output-dir $out $Sketch
if ($LASTEXITCODE -ne 0) { throw 'Arduino CLI compilation failed.' }
$hex = Get-ChildItem $out -Filter '*.hex' | Select-Object -First 1
if (-not $hex) { throw 'Compilation produced no HEX artifact.' }
$hash = (Get-FileHash $hex.FullName -Algorithm SHA256).Hash
@{ board=$Board; artifact=$hex.Name; sha256=$hash; compiled_utc=(Get-Date).ToUniversalTime().ToString('o'); upload_performed=$false } |
  ConvertTo-Json | Set-Content (Join-Path $out 'manifest.json') -Encoding UTF8
if ($AdbSerial) {
  adb -s $AdbSerial push $hex.FullName "/sdcard/Download/$($hex.Name)"
  if ($LASTEXITCODE -ne 0) { throw 'ADB artifact transfer failed.' }
  Write-Host "Transferred artifact only. No bootloader or flash command was executed."
}
Write-Host "Prepared $($hex.FullName) SHA-256=$hash"
