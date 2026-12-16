$ErrorActionPreference='Stop'
if(-not (Get-Command adb -ErrorAction SilentlyContinue)){throw 'adb not found'}
$device=(adb devices -l | Select-String 'device product:' | Select-Object -First 1).ToString().Split()[0]
if(-not $device){throw 'No authorized Android device'}
adb -s $device forward tcp:8765 tcp:8765
Write-Host "Tablet USB bridge forwarded on http://127.0.0.1:8765 (device $device)"
Invoke-RestMethod http://127.0.0.1:8765/status | ConvertTo-Json -Depth 5
